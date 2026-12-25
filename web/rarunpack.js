/* Unpacks what RAR packed: RAR5 (LZ with a window of up to 4 GB, four filters), and RAR 2.9 to 4.x, "RAR4" (LZ with a window of 4 MB, PPMd variant H,
   six filters). Runs in rarworker.js.

   Bitik's libarchive is not used for these. Of RAR4 it refuses "solid" archives, where a file is packed as the continuation of the one before,
   gives out wrong bytes each time its window of 4 MB begins again, and does not know the filters inside PPMd blocks. Of RAR5 it refuses a solid
   archive whose window changes its size and files that do not say how long they are, can go round for ever, and cannot go on in the middle.

     const u = rarUnpacker(state);                            // state: what a finished one gave, or nothing
     u.file(data, size, { solid, max, out, total, dict });     // the next file of the archive; answers how many bytes came out.
                                                              // data: Blob of its packed bytes; size: of what comes out, or null when the archive
                                                              // does not say it; max: how much may come out then
                                                              // out(bytes): gets the file in pieces, which are only valid during the call; none: the file
                                                              // is only gone past, for the sake of the one after it
                                                              // total: at least so much comes out of all calls together (for the size of the window)
                                                              // dict: RAR5, and the size of its window in bytes
     u.state()                                                // everything the next file needs, as typed arrays and numbers. The unpacker is used up

   Errors: 'arc damaged', 'arc method' (packed in a way this file does not know), 'toobig'. Nothing here compares a checksum: the caller does.

   The packed bytes may be hostile. What bounds the work: every step takes bits from the data or makes a byte of a file whose size is known,
   the data may be read a few bytes past its end and no further, and tables, filters and the memory of the model have limits of their own.

   The formats have no published description of this part. Written after libarchive's readers (BSD) and 7-Zip's Ppmd7.c (public domain), see
   licenses.html; nothing is taken from UnRAR, whose licence is not a free one. */
'use strict';
self.rarUnpacker = saved => {
  /* The window. RAR4 looks back 4 MB, RAR5 as far as the archive says, up to 4 GB: here LOOK_MAX at most, and a file that does look back further is
     'arc method'. What an archive only declares costs nothing: the window is never larger than what comes out. */
  const LOOK4 = 0x400000, LOOK_MAX = 0x10000000;
  const ROOM = 0x400000, STEP = 0x200000, SPARE = 4352;       // see make(). SPARE: a match runs past the end of a piece by 4100 bytes at most
  const MODEL_MAX = 128;                    // MB for PPMd. RAR itself goes up to 128; the format could ask for 256
  const FILTER4_MAX = 0x40000, FILTER_MAX = 0x400000;      // the longest block of a filter: the memory of RAR4's virtual machine; RAR5
  const WORK_MAX = 0x1000000;               // what filters may do before anything comes out, in bytes
  const KEPT_MAX = 0x4000000;               // of the window for the next worker, and half of it for the memory of PPMd
  const PROGRAMS_MAX = 1024, FILTERS_MAX = 8192;      // of different programs, and of filters that wait for their bytes
  const damaged = () => { throw new Error('arc damaged'); }, unknown = () => { throw new Error('arc method'); };

  /* ---------- the packed bytes ---------- */
  const PIECE = 0x100000, OVER = 32;        // OVER: how far a file may be read past its end, where zeros are
  const inp = new Uint8Array(PIECE + 64), reader = new FileReaderSync();
  let data = null, dataAt = 0;              // what of the Blob is in inp already
  let ip = 0, end = 0, held = 0, bits = 0;  // inp[ip] is the next byte; `bits` bits of those before it are still in `held`
  let limit = 0, blockEnd = 0;              // RAR5: where its block ends, counted from the beginning of inp in bits and in bytes
  function more() {                         // called when less than 32 bytes are left
    const left = Math.max(end - ip, 0);
    if (dataAt >= data.size) { if (ip >= end + OVER) damaged(); return; }
    inp.copyWithin(0, ip, end); limit -= ip * 8; blockEnd -= ip;
    const b = new Uint8Array(reader.readAsArrayBuffer(data.slice(dataAt, dataAt + PIECE - left)));
    inp.set(b, left); dataAt += b.length; end = left + b.length; ip = 0; inp.fill(0, end, end + 64);
  }
  function read(n) {                        // up to 16 bits
    if (bits < n) { if (ip + 32 > end) more(); held = held << 16 | inp[ip] << 8 | inp[ip + 1]; ip += 2; bits += 16; }
    bits -= n; return held >>> bits & (1 << n) - 1;
  }
  const align = () => { bits -= bits & 7; };
  const toBytes = () => { ip -= bits >> 3; bits = 0; };      // PPMd takes whole bytes

  /* ---------- the window: what came out, before the filters ----------
     A ring: win[0] to win[ring - 1], and SPARE bytes for a match that runs past the end. Places in what came out are counted from the first file of
     the chain on, over all of them ("solid" files are one stream); win[0] is the place `base`. */
  let win = new Uint8Array(0), ring = 0, base = 0, p = 0;      // win[p] is the next byte
  let look = 0, declared = 0, oldest = 0;   // how far back a match may reach; how far the archive says; the first byte that is still there
  let from = 0, given = 0, due = 0;         // where the file begins, up to where it was given to out(), and where that is to be done again
  let out = null, waiting = [], work = 0, made = 0;      // work: of the filters, made: bytes of the files before this one. Both go on from file to file
  const here = () => base + p;
  /* Room for `size` more bytes: for all of them, or for what can be looked back at and ROOM more. That is enough for what has not been given out: STEP
     bytes and the block of one filter that waits for its end. */
  function make(size) {
    const kept = Math.min(here() - oldest, look), n = Math.min(kept + size + 1 + SPARE, Math.max(look, FILTER_MAX) + ROOM);
    if (ring >= n) return;
    const w = new Uint8Array(n + SPARE); let at = 0; each(here() - kept, here(), b => { w.set(b, at); at += b.length; });
    base = oldest = here() - kept; p = kept; win = w; ring = n;
  }
  /* the bytes from place a to place b, in one piece or in two */
  function each(a, b, take) {
    if (a < base) { const s = a - base + ring, n = Math.min(b - a, base - a); if (n > 0) take(win.subarray(s, s + n)); a += n; }
    if (a < b) take(win.subarray(a - base, b - base));
  }
  function piece(a, b) { const r = new Uint8Array(b - a); let at = 0; each(a, b, x => { r.set(x, at); at += x.length; }); return r; }
  const give = (a, b) => { if (out && a < b) each(a, b, out); };
  /* Gives out what is there, through the filters that begin in it. A filter whose bytes are not all there waits. */
  function flush() {
    const now = here(); let n = 0, to = now; due = now + STEP;
    for (; n < waiting.length; n++) {
      const f = waiting[n], at = from + f.at;
      if (at < given) continue;             // it begins in what has been given out: no archive has that
      if (at + f.size > now) { to = Math.min(at, now); break; }
      give(given, at);
      let b = f.run(piece(at, at + f.size), f);
      while (n + 1 < waiting.length && waiting[n + 1].at === f.at && waiting[n + 1].size === f.size) { n++; b = waiting[n].run(b, waiting[n]); }
      out(b); given = at + f.size;
    }
    waiting.splice(0, n); give(given, to); given = to;
  }
  function turn() { win.copyWithin(0, ring, p); base += ring; p -= ring; }      // the ring is full: from its beginning again
  function copy(dist, len) {
    if (dist > look || dist > here() - oldest) { if (dist <= here() && declared > LOOK_MAX) unknown(); damaged(); }
    let s = p - dist;
    if (s < 0) { s += ring; if (s + len > ring) { for (; len; len--) { win[p++] = win[s++]; if (s === ring) s = 0; } return; } }
    if (dist >= len && len > 48) { win.copyWithin(p, s, s + len); p += len; return; }
    for (const e = s + len; s < e;) win[p++] = win[s++];
  }

  /* ---------- filters: they put back what RAR changed in programs, pictures and sound to pack them better ----------
     In RAR4 a filter is a program for RAR's own virtual machine. RAR writes only the first six below, always the same bytes, so they are known by
     their length and checksum. RAR5 has numbers for four. b: the bytes; f.reg: the registers; f.at: where in the file it begins. */
  const channels = f => { const n = f.reg[0]; if (!n || n > 1024) damaged(); return n; };
  function delta(b, f) {
    const r = new Uint8Array(b.length), n = channels(f);
    for (let c = 0, s = 0; c < n; c++) for (let i = c, last = 0; i < r.length; i += n) r[i] = last = last - b[s++] & 255;
    return r;
  }
  const calls = (both, mask) => (b, f) => {      // x86: the target of a call, written as a place in the file, is counted from the call again
    for (let i = 0; i < b.length - 4;) {
      const op = b[i++]; if (op !== 0xE8 && !(both && op === 0xE9)) continue;
      const at = mask ? f.at + i & mask : f.at + i, to = b[i] | b[i + 1] << 8 | b[i + 2] << 16 | b[i + 3] << 24;
      if (to < 0 ? to + at >= 0 : to < 0x1000000) { const v = to < 0 ? to + 0x1000000 : to - at; b[i] = v; b[i + 1] = v >> 8; b[i + 2] = v >> 16; b[i + 3] = v >> 24; }
      i += 4;
    }
    return b;
  };
  /* IA-64: 16 bytes hold three instructions of 41 bits after 5 bits that say of what kind they are. A call (4 bits, 5) has 20 bits of target. */
  const BRANCHES = [4, 4, 6, 6, 0, 0, 7, 7, 4, 4, 0, 0, 4, 4, 0, 0];      // for the kinds 16 to 31: in which of the three a branch can be
  function itanium(b, f) {
    for (let at = 0, no = f.at >>> 4; at < b.length - 21; at += 16, no++) {
      const kind = (b[at] & 31) - 16; if (kind < 0) continue;
      for (let k = 0; k < 3; k++) if (BRANCHES[kind] >> k & 1) {
        const bit = 5 + 41 * k, op = bit + 37, t = at + (bit + 13 >> 3), sh = bit + 13 & 7;
        if (((b[at + (op >> 3)] | b[at + (op >> 3) + 1] << 8) >> (op & 7) & 15) !== 5) continue;
        const v = b[t] | b[t + 1] << 8 | b[t + 2] << 16 | b[t + 3] << 24, m = 0xFFFFF << sh, w = v & ~m | ((v >>> sh) - no << sh) & m;
        b[t] = w; b[t + 1] = w >> 8; b[t + 2] = w >> 16; b[t + 3] = w >> 24;
      }
    }
    return b;
  }
  function rgb(b, f) {                      // each colour is guessed from its neighbours, as in PNG's "Paeth"
    const r = new Uint8Array(b.length), line = f.reg[0], first = f.reg[1]; let s = 0;
    if (line < 3 || first > 2) damaged();
    for (let c = 0; c < 3; c++) for (let i = c, left = 0; i < r.length; i += 3) {
      if (i >= line) {
        const up = r[i - line + 3], corner = r[i - line], a = Math.abs(up - corner), d = Math.abs(left - corner), e = Math.abs(left + up - 2 * corner);
        if (a > d || a > e) left = d <= e ? up : corner;
      }
      r[i] = left = left - b[s++] & 255;
    }
    for (let i = first; i < r.length - 2; i += 3) { r[i] += r[i + 1]; r[i + 2] += r[i + 1]; }
    return r;
  }
  function audio(b, f) {                    // each value is guessed from the ones before it, with weights that follow the errors
    const r = new Uint8Array(b.length), n = channels(f);
    for (let c = 0, s = 0; c < n; c++) {
      let last = 0, step = 0, d0 = 0, d1 = 0, d2 = 0, w0 = 0, w1 = 0, w2 = 0; const err = new Int32Array(7);
      for (let i = c, k = 0; i < r.length; i += n, k++) {
        d2 = d1; d1 = step - d0; d0 = step;
        const x = b[s++] << 24 >> 24, v = (8 * last + w0 * d0 + w1 * d1 + w2 * d2 >> 3) - x & 255, e = x << 3;
        err[0] += Math.abs(e); err[1] += Math.abs(e - d0); err[2] += Math.abs(e + d0); err[3] += Math.abs(e - d1); err[4] += Math.abs(e + d1); err[5] += Math.abs(e - d2); err[6] += Math.abs(e + d2);
        step = v - last << 24 >> 24; r[i] = last = v;
        if (k & 31) continue;
        let m = 0; for (let j = 1; j < 7; j++) if (err[j] < err[m]) m = j;
        err.fill(0);
        if (m === 1 && w0 >= -16) w0--; else if (m === 2 && w0 < 16) w0++; else if (m === 3 && w1 >= -16) w1--; else if (m === 4 && w1 < 16) w1++; else if (m === 5 && w2 >= -16) w2--; else if (m === 6 && w2 < 16) w2++;
      }
    }
    return r;
  }
  function arm(b, f) {                      // the same for ARM's BL, which counts in instructions of 4 bytes
    for (let i = 0; i < b.length - 3; i += 4) if (b[i + 3] === 0xEB) { const v = (b[i] | b[i + 1] << 8 | b[i + 2] << 16) - Math.floor((f.at + i) / 4); b[i] = v; b[i + 1] = v >> 8; b[i + 2] = v >> 16; }
    return b;
  }
  const FILTERS5 = [delta, calls(false, 0xFFFFFF), calls(true, 0xFFFFFF), arm];
  const KNOWN = { '53:ad576887': calls(false), '57:3cd7e57e': calls(true), '120:3769893f': itanium, '29:e06077d': delta, '149:1c2c5dc8': rgb, '216:bc85e701': audio };

  let programs = [], program = 0;           // { id: of KNOWN, size: of its last block }; which one was used last
  function crc32(b) { let c = -1; for (const x of b) { c ^= x; for (let k = 0; k < 8; k++) c = c & 1 ? c >>> 1 ^ 0xEDB88320 : c >>> 1; } return ~c >>> 0; }
  /* next: gives the bytes of one filter in the packed data, from LZ or from PPMd */
  function filter(next) {
    const flags = next(), least = (flags & 7) + 1, n = least === 7 ? next() + 7 : least === 8 ? next() << 8 | next() : least;
    const code = new Uint8Array(n); for (let i = 0; i < n; i++) code[i] = next();
    let at = 0; const size = n * 8;
    const take = k => { let v = 0; if (at + k > size) damaged(); for (; k; k--, at++) v = v << 1 | code[at >> 3] >> 7 - (at & 7) & 1; return v >>> 0; };
    const number = () => { const kind = take(2); if (kind === 0) return take(4); if (kind === 2) return take(16); if (kind === 3) return take(32); const v = take(8); return v >= 16 ? v : (0xFFFFFF00 | v << 4 | take(4)) >>> 0; };
    if (flags & 0x80) { program = number(); if (program) program--; else { programs = []; waiting = []; } }
    if (program > programs.length || program >= PROGRAMS_MAX) damaged();
    const fresh = program === programs.length, start = here() - from + number() + (flags & 0x40 ? 258 : 0);
    const len = flags & 0x20 ? number() : fresh ? 0 : programs[program].size;
    if (len > FILTER4_MAX) damaged();
    const reg = [0, 0, 0, 0, len, 0, 0];
    if (flags & 0x10) { const mask = take(7); for (let i = 0; i < 7; i++) if (mask >> i & 1) reg[i] = number(); }
    if (fresh) {
      const k = number(); if (!k || k > 0x10000) damaged();
      const b = new Uint8Array(k); let x = 0; for (let i = 0; i < k; i++) { b[i] = take(8); if (i) x ^= b[i]; }
      if (x !== b[0]) damaged();
      programs.push({ id: k + ':' + crc32(b).toString(16) });
    }
    programs[program].size = len;           // what may follow, data for the program, is not used by any of the known ones
    labour(n + len);
    if (!len || !out) return;
    const run = KNOWN[programs[program].id]; if (!run || reg[4] !== len) unknown();
    wait({ at: start, size: len, reg, run });
  }
  /* A filter takes work without a byte coming out, and PPMd can write thousands of them into one byte: they are all counted, also those that do
     nothing and those of a file that is only gone past. RAR uses one or two for the same bytes, and they stand before their bytes. */
  function labour(n) { work += 32 + n; if (work > 4 * (made + here() - from) + WORK_MAX * (v5 ? 4 : 1)) damaged(); }
  function wait(f) { if (waiting.length >= FILTERS_MAX) damaged(); waiting.push(f); }

  /* ---------- LZ, RAR4 ---------- */
  const LENGTHS = 299 + 60 + 17 + 28;       // the lengths of the codes: literals and matches, distances, their low bits, lengths of repeated matches
  const LEN = new Uint16Array(28), LEN_BITS = new Uint8Array(28), DIST = new Uint32Array(60), DIST_BITS = new Uint8Array(60);
  for (let i = 0, base = 0; i < 28; i++) { LEN[i] = base; LEN_BITS[i] = i < 8 ? 0 : (i >> 2) - 1; base += 1 << LEN_BITS[i]; }
  for (let i = 0, base = 0; i < 60; i++) { DIST[i] = base; DIST_BITS[i] = i < 4 ? 0 : i < 36 ? (i >> 1) - 1 : i < 48 ? 16 : 18; base += 1 << DIST_BITS[i]; }
  const SHORT = [0, 4, 8, 16, 32, 64, 128, 192], SHORT_BITS = [2, 2, 3, 4, 5, 6, 6, 6];
  /* A code of up to 15 bits. quick: for each beginning of `fast` bits the symbol and its length (sym << 4 | length), 0 where the code is longer or
     there is none; then the length is found by comparing with the first code that is too large for it. */
  class Code {
    constructor(n, fast) { this.n = n; this.fast = fast; this.quick = new Uint16Array(1 << fast); this.limit = new Int32Array(17); this.first = new Int32Array(17); this.sym = new Uint16Array(n); }
    set(lens, at) {
      const count = new Uint16Array(16), { limit, first, sym, quick, fast, n } = this;
      for (let i = 0; i < n; i++) count[lens[at + i]]++;
      count[0] = 0; quick.fill(0);
      let code = 0, k = 0; const next = new Uint16Array(17), place = new Uint16Array(17);
      for (let l = 1; l <= 15; l++) { next[l] = code; place[l] = k; first[l] = k - code; code += count[l]; k += count[l]; if (code > 1 << l) damaged(); limit[l] = code << 15 - l; code <<= 1; }
      for (let i = 0; i < n; i++) {
        const l = lens[at + i]; if (!l) continue;
        sym[place[l]++] = i; const c = next[l]++;
        if (l <= fast) quick.fill(i << 4 | l, c << fast - l, c + 1 << fast - l);
      }
    }
    /* 15 bits of the data -> symbol << 4 | length, or 0: no code begins so */
    slow(v) { const { limit, first, sym, fast } = this; for (let l = fast + 1; l <= 15; l++) if (v < limit[l]) return sym[first[l] + (v >> 15 - l)] << 4 | l; return 0; }
  }
  const codes = [new Code(299, 11), new Code(60, 9), new Code(17, 8), new Code(28, 8)], short = new Code(20, 7);
  let lens = new Uint8Array(LENGTHS), tables = false;      // tables: the ones that were read last are for the next file too
  let dists = [0, 0, 0, 0], lastDist = 0, lastLen = 0, low = 0, lows = 0;
  let model = false;                        // the bytes that follow are PPMd's
  function symbol(c) {
    if (bits < 15) { if (ip + 32 > end) more(); held = held << 16 | inp[ip] << 8 | inp[ip + 1]; ip += 2; bits += 16; }
    const v = held >>> bits - 15 & 0x7FFF, e = c.quick[v >> 15 - c.fast] || c.slow(v); if (!e) damaged();
    bits -= e & 15; return e >> 4;
  }
  function header() {
    align();
    model = !!read(1); tables = false;
    if (model) return startModel(read(7));
    low = lows = 0;
    if (!read(1)) lens.fill(0);
    const own = new Uint8Array(20);
    for (let i = 0; i < 20;) { const l = read(4); if (l !== 15) { own[i++] = l; continue; } const n = read(4); if (n) i += n + 2; else own[i++] = 15; }
    short.set(own, 0);
    for (let i = 0; i < LENGTHS;) {
      const s = symbol(short);
      if (s < 16) { lens[i] = lens[i] + s & 15; i++; continue; }
      const n = Math.min(i + (s & 1 ? read(7) + 11 : read(3) + 3), LENGTHS);
      if (s < 18 && !i) damaged();
      lens.fill(s < 18 ? lens[i - 1] : 0, i, n); i = n;
    }
    setCodes(); tables = true;
  }
  function setCodes() { for (let k = 0, at = 0; k < 4; at += codes[k++].n) codes[k].set(lens, at); }
  /* One block, up to `stop` in the window. Answers true at the end of the file, false where a new block begins or the window is full. */
  function lz(stop) {
    const [main, far, lowCode, rep] = codes, quick = main.quick, w = win;
    for (;;) {
      if (p > stop) return false;
      // literals make up most of what there is: with the state in local variables
      let q = p, h = held, n = bits, i = ip, e = 0; const last = end - 32;
      while (q <= stop && i < last) {
        if (n < 15) { h = h << 16 | inp[i] << 8 | inp[i + 1]; i += 2; n += 16; }
        const v = h >>> n - 15 & 0x7FFF; e = quick[v >> 4] || main.slow(v); n -= e & 15;
        if (e >= 4096 || !e) break;
        w[q++] = e >> 4; e = 0;
      }
      p = q; held = h; bits = n; ip = i;
      if (!e) { if (p > stop) return false; e = symbol(main) << 4; if (e < 4096) { w[p++] = e >> 4; continue; } }
      const s = e >> 4;
      let dist, len;
      if (s >= 271) {
        len = LEN[s - 271] + 3; if (s >= 279) len += read(LEN_BITS[s - 271]);
        const d = symbol(far), extra = DIST_BITS[d]; dist = DIST[d] + 1;
        if (d > 9) {
          if (extra > 4) dist += read(extra - 4) << 4;
          if (lows) lows--; else { const l = symbol(lowCode); if (l === 16) lows = 15; else low = l; }
          dist += low;
        } else if (extra) dist += read(extra);
        if (dist >= 0x2000) len += dist >= 0x40000 ? 2 : 1;
        dists[3] = dists[2]; dists[2] = dists[1]; dists[1] = dists[0]; dists[0] = dist;
      } else if (s >= 263) {
        dist = SHORT[s - 263] + 1 + read(SHORT_BITS[s - 263]); len = 2;
        dists[3] = dists[2]; dists[2] = dists[1]; dists[1] = dists[0]; dists[0] = dist;
      } else if (s >= 259) {
        const k = s - 259, l = symbol(rep); len = LEN[l] + 2; if (l >= 8) len += read(LEN_BITS[l]);
        dist = dists[k]; for (let j = k; j; j--) dists[j] = dists[j - 1]; dists[0] = dist;
      } else if (s === 258) { if (!lastLen) continue; dist = lastDist; len = lastLen; }
      else if (s === 257) { filter(() => read(8)); continue; }
      else {                                // the end of a block: 1, a new one follows; 01, of the file, and the next begins with tables; 00, of the file
        if (read(1)) { header(); return false; }
        tables = !read(1); return true;
      }
      if (!dist) damaged();
      lastDist = dist; lastLen = len; copy(dist, len);
    }
  }

  /* ---------- LZ, RAR5 ----------
     The same idea with other codes. The data is a row of blocks, each with its size in front, so a block ends at a bit that is known, not with a symbol. */
  const LENGTHS5 = 306 + 64 + 16 + 44, codes5 = [new Code(306, 11), new Code(64, 9), new Code(16, 7), new Code(44, 8)];
  let lens5 = new Uint8Array(LENGTHS5), lastBlock = false;
  function setCodes5() { for (let k = 0, at = 0; k < 4; at += codes5[k++].n) codes5[k].set(lens5, at); }
  /* the next block. true: there is none */
  function header5() {
    align(); toBytes(); if (ip + 32 > end) more();
    if (end - ip < 3) return true;
    const flags = inp[ip], n = (flags >> 3 & 3) + 1, size = inp[ip + 2] | (n > 1 ? inp[ip + 3] << 8 : 0) | (n > 2 ? inp[ip + 4] << 16 : 0);
    if (n > 3 || (0x5A ^ flags ^ size ^ size >> 8 ^ size >> 16) & 255 ^ inp[ip + 1]) damaged();
    ip += 2 + n; blockEnd = ip + size; limit = (blockEnd - 1) * 8 + (flags & 7) + 1; lastBlock = !!(flags & 64);
    if (!(flags & 128)) return tables ? false : damaged();
    tables = false;
    const own = new Uint8Array(20);
    for (let i = 0; i < 20;) { const l = read(4); if (l !== 15) { own[i++] = l; continue; } const k = read(4); if (k) i += k + 2; else own[i++] = 15; }
    short.set(own, 0);
    for (let i = 0; i < LENGTHS5;) {
      const s = symbol(short); if (s < 16) { lens5[i++] = s; continue; }
      const k = Math.min(i + (s & 1 ? read(7) + 11 : read(3) + 3), LENGTHS5); if (s < 18 && !i) damaged();
      lens5.fill(s < 18 ? lens5[i - 1] : 0, i, k); i = k;
    }
    setCodes5(); tables = true; return false;
  }
  function length5(s) { if (s < 8) return s + 2; const n = (s >> 2) - 1; return 2 + ((4 | s & 3) << n) + (n ? read(n) : 0); }
  function filter5() {
    const number = () => { let v = 0; for (let n = read(2) + 1, k = 0; k < n; k++) v += read(8) * 2 ** (8 * k); return v; };
    const at = here() - from + number(), size = number(), kind = read(3), reg = [kind ? 0 : read(5) + 1];
    if (size > FILTER_MAX) damaged();
    labour(size); if (!size || !out) return;
    wait({ at, size, reg, run: FILTERS5[kind] || unknown() });
  }
  /* The blocks, up to `stop` in the window. Answers true at the end of the file */
  function lz5(stop) {
    const [main, far, lowCode, rep] = codes5, quick = main.quick, w = win;
    for (;;) {
      if (p > stop) return false;
      let q = p, h = held, n = bits, i = ip, e = 0; const last = end - 32, until = limit;
      while (q <= stop && i < last && i * 8 - n < until) {
        if (n < 15) { h = h << 16 | inp[i] << 8 | inp[i + 1]; i += 2; n += 16; }
        const v = h >>> n - 15 & 0x7FFF; e = quick[v >> 4] || main.slow(v); n -= e & 15;
        if (e >= 4096 || !e) break;
        w[q++] = e >> 4; e = 0;
      }
      p = q; held = h; bits = n; ip = i;
      if (!e) {
        if (p > stop) return false;
        if (ip * 8 - bits >= limit) { if (ip * 8 - bits > blockEnd * 8) damaged(); if (lastBlock || header5()) return true; continue; }
        e = symbol(main) << 4; if (e < 4096) { w[p++] = e >> 4; continue; }
      }
      const s = e >> 4; let dist, len;
      if (s >= 262) {
        len = length5(s - 262); const d = symbol(far);
        if (d < 4) dist = d + 1;
        else {
          const n = (d >> 1) - 1; dist = 1 + (2 | d & 1) * 2 ** n;
          if (n < 4) dist += read(n); else { if (n > 20) dist += read(n - 20) * 0x100000; if (n > 4) dist += read(Math.min(n - 4, 16)) * 16; dist += symbol(lowCode); }
        }
        if (dist > 0x100) len += dist > 0x40000 ? 3 : dist > 0x2000 ? 2 : 1;
        dists[3] = dists[2]; dists[2] = dists[1]; dists[1] = dists[0]; dists[0] = dist;
      } else if (s >= 258) {
        const k = s - 258; dist = dists[k]; for (let j = k; j; j--) dists[j] = dists[j - 1]; dists[0] = dist;
        len = length5(symbol(rep));
      } else if (s === 257) { if (!lastLen) continue; dist = dists[0]; len = lastLen; }
      else { filter5(); continue; }
      if (!dist) damaged();
      lastLen = len; copy(dist, len);
    }
  }

  /* ---------- PPMd, variant H (Dmitry Shkarin), after Ppmd7.c of 7-Zip (Igor Pavlov); both in the public domain ----------
     The model lives in one piece of memory, addressed by byte offsets, in units of 12 bytes; 0 is "none".
       context  u16 number of symbols, u16 sum of their frequencies, u32 where they are, u32 the shorter context. With one symbol, that one stands
                in place of the sum and the address
       symbol   u8 symbol, u8 frequency, u32 what follows it (as two u16): a context, or a place in the text at the beginning of the memory
     What goes wrong cannot leave it broken: it only depends on the symbols that came out. */
  const UNIT = 12, KINDS = 38, MAX_FREQ = 124, BASE = 4;
  const unitsOf = new Uint8Array(KINDS), kindOf = new Uint8Array(129), nsKind = new Uint8Array(257), nsBin = new Uint8Array(257);
  for (let i = 0, k = 0; i < KINDS; i++) { for (let n = i >= 12 ? 4 : (i >> 2) + 1; n; n--) kindOf[++k] = i; unitsOf[i] = k; }
  for (let i = 1, m = 0, k = 1, step = 1; i <= 256; i++) { nsBin[i] = i < 3 ? (i - 1) * 2 : i < 12 ? 4 : 6; if (i <= 3) { nsKind[i] = m++; if (i === 3) { m = 3; k = 1; step = 1; } } else { nsKind[i] = m; if (!--k) { m++; k = ++step; } } }
  const FIRST_ESC = [0x3CDD, 0x1F3F, 0x59BF, 0x48F3, 0x64A1, 0x5ABC, 0x6632, 0x6051], ESC = [25, 14, 9, 7, 5, 5, 4, 4, 4, 3, 3, 3, 2, 2, 2, 2];
  let u8 = null, u16 = null, u32 = null, memory = 0;      // memory: bytes of the model; the arrays can be longer
  let free = new Uint32Array(KINDS), bin = new Uint16Array(128 * 64), see = new Uint16Array(26 * 16), seeShift = new Uint8Array(26 * 16), seeCount = new Uint8Array(26 * 16);
  const NO_SEE = 25 * 16;                   // for a context with all 256 symbols
  let text = 0, units = 0, lo = 0, hi = 0, glue = 0, order = 0, fall = 0, run = 0, firstRun = 0, success = 0, escFreq = 0, highBits = 0;
  let minC = 0, maxC = 0, found = 0, escape = 2, alive = false;
  const coder = new Uint32Array(3);         // low, code, range
  const masked = new Uint8Array(256), left = new Uint32Array(256); let mask = 0;

  function startModel(flags) {
    align(); toBytes();
    if (flags & 32) {
      const mb = byte() + 1, o = (flags & 31) + 1; if (mb > MODEL_MAX) unknown(); if (o === 1) damaged();
      if (flags & 64) escape = byte();
      memory = mb << 20; order = o > 16 ? 16 + (o - 16) * 3 : o;
      if (!u8 || u8.length < memory + 16) { u8 = u16 = u32 = null; const b = new ArrayBuffer(memory + 16); u8 = new Uint8Array(b); u16 = new Uint16Array(b); u32 = new Uint32Array(b); }
      restart(); alive = true;
    } else { if (flags & 64) escape = byte(); if (!alive) damaged(); }
    coder[0] = 0; coder[2] = 0xFFFFFFFF; let c = 0; for (let i = 0; i < 4; i++) c = c << 8 | byte(); coder[1] = c;
  }
  function byte() { if (ip + 32 > end) more(); return inp[ip++]; }
  const next = s => u16[(s >> 1) + 1] | u16[(s >> 1) + 2] << 16;
  const setNext = (s, v) => { u16[(s >> 1) + 1] = v; u16[(s >> 1) + 2] = v >>> 16; };
  function swap(a, b) { const x = u16[a >> 1], y = u16[(a >> 1) + 1], z = u16[(a >> 1) + 2]; move(a, b); u16[b >> 1] = x; u16[(b >> 1) + 1] = y; u16[(b >> 1) + 2] = z; }
  function move(to, s) { to >>= 1; s >>= 1; u16[to] = u16[s]; u16[to + 1] = u16[s + 1]; u16[to + 2] = u16[s + 2]; }
  /* the symbol of a context with several: it is there, or the model would not have come here */
  function find(c, sym) { let s = u32[(c >> 2) + 1]; const e = s + u16[c >> 1] * 6; for (; u8[s] !== sym; s += 6) if (s >= e) damaged(); return s; }

  function restart() {
    free.fill(0); text = BASE; hi = BASE + memory; lo = units = hi - Math.floor(memory / 8 / UNIT) * 7 * UNIT; glue = 0;
    fall = order; run = firstRun = -Math.min(order, 12) - 1; success = 0;
    minC = maxC = hi -= UNIT; found = lo; lo += 128 * UNIT;
    u16[minC >> 1] = 256; u16[(minC >> 1) + 1] = 257; u32[(minC >> 2) + 1] = found; u32[(minC >> 2) + 2] = 0;
    for (let i = 0, s = found; i < 256; i++, s += 6) { u8[s] = i; u8[s + 1] = 1; setNext(s, 0); }
    for (let i = 0; i < 128; i++) for (let k = 0; k < 64; k++) bin[i << 6 | k] = 16384 - Math.floor(FIRST_ESC[k & 7] / (i + 2));
    for (let i = 0; i < 25; i++) for (let k = 0; k < 16; k++) see[i << 4 | k] = 5 * i + 10 << 3;
    seeShift.fill(3); seeCount.fill(4); seeShift.fill(7, NO_SEE); mask = 0; masked.fill(0);
  }
  /* free blocks, one list for each of the 38 sizes */
  function insert(at, kind) { u32[at >> 2] = free[kind]; free[kind] = at; }
  function remove(kind) { const at = free[kind]; free[kind] = u32[at >> 2]; return at; }
  function split(at, n) {                   // n units that are free
    let kind = kindOf[n]; if (unitsOf[kind] !== n) { const k = unitsOf[--kind]; insert(at + k * UNIT, kindOf[n - k]); }
    insert(at, kind);
  }
  /* puts free blocks that lie side by side together again. A free block has 0 in its first u16, which nothing in use has; then its size and the next */
  function join() {
    let head = 0; glue = 255;
    if (lo !== hi) u16[lo >> 1] = 1;
    for (let k = 0; k < KINDS; k++) { let n = free[k]; free[k] = 0; while (n) { const after = u32[n >> 2]; u16[n >> 1] = 0; u16[(n >> 1) + 1] = unitsOf[k]; u32[(n >> 2) + 1] = head; head = n; n = after; } }
    for (let n = head, before = 0; n;) {
      let size = u16[(n >> 1) + 1]; const after = u32[(n >> 2) + 1];
      if (!size) { if (before) u32[(before >> 2) + 1] = after; else head = after; n = after; continue; }
      for (;;) { const o = n + size * UNIT; if (u16[o >> 1]) break; const more = size + u16[(o >> 1) + 1]; if (more >= 0x10000) break; size = more; u16[(n >> 1) + 1] = size; u16[(o >> 1) + 1] = 0; }
      before = n; n = after;
    }
    for (let n = head; n;) {
      let size = u16[(n >> 1) + 1], at = n; n = u32[(n >> 2) + 1];
      if (!size) continue;
      for (; size > 128; size -= 128, at += 128 * UNIT) insert(at, KINDS - 1);
      split(at, size);
    }
  }
  function rare(kind) {
    if (!glue) { join(); if (free[kind]) return remove(kind); }
    for (let i = kind + 1; i < KINDS; i++) if (free[i]) { const at = remove(i); split(at + unitsOf[kind] * UNIT, unitsOf[i] - unitsOf[kind]); return at; }
    const n = unitsOf[kind] * UNIT; glue--;
    return units - text > n ? units -= n : 0;
  }
  function alloc(kind) {
    if (free[kind]) return remove(kind);
    const n = unitsOf[kind] * UNIT; if (n <= hi - lo) { lo += n; return lo - n; }
    return rare(kind);
  }
  const path = new Uint32Array(64);
  /* the contexts that the symbol just found leads to. 0: the memory is full */
  function successors(skip) {
    const sym = u8[found], up = next(found); let c = minC, n = 0;
    if (!skip) path[n++] = found;
    while (u32[(c >> 2) + 2]) {
      c = u32[(c >> 2) + 2];
      const s = u16[c >> 1] !== 1 ? find(c, sym) : c + 2, to = next(s);
      if (to !== up) { c = to; if (!n) return c; break; }
      path[n++] = s;
    }
    const newSym = u8[up]; let freq;
    if (u16[c >> 1] === 1) freq = u8[c + 3];
    else {
      const cf = u8[find(c, newSym) + 1] - 1, s0 = u16[(c >> 1) + 1] - u16[c >> 1] - cf;
      freq = 1 + (2 * cf <= s0 ? +(5 * cf > s0) : Math.floor((2 * cf + 3 * s0 - 1) / (2 * s0)));
    }
    while (n) {
      const c1 = hi !== lo ? hi -= UNIT : free[0] ? remove(0) : rare(0); if (!c1) return 0;
      u16[c1 >> 1] = 1; u8[c1 + 2] = newSym; u8[c1 + 3] = freq; setNext(c1 + 2, up + 1); u32[(c1 >> 2) + 2] = c;
      setNext(path[--n], c1); c = c1;
    }
    return c;
  }
  function update() {
    const sym = u8[found], freq = u8[found + 1]; let after = next(found), c;
    if (freq < MAX_FREQ / 4 && (c = u32[(minC >> 2) + 2])) {
      if (u16[c >> 1] === 1) { if (u8[c + 3] < 32) u8[c + 3]++; }
      else {
        let s = find(c, sym);
        if (s !== u32[(c >> 2) + 1] && u8[s + 1] >= u8[s - 5]) { swap(s, s - 6); s -= 6; }
        if (u8[s + 1] < MAX_FREQ - 9) { u8[s + 1] += 2; u16[(c >> 1) + 1] += 2; }
      }
    }
    if (!fall) { minC = maxC = successors(true); if (!minC) return restart(); setNext(found, minC); return; }
    u8[text++] = sym; let to = text;
    if (text >= units) return restart();
    if (after) {
      if (after <= to) { after = successors(false); if (!after) return restart(); }
      if (!--fall) { to = after; if (maxC !== minC) text--; }
    } else { setNext(found, to); after = minC; }
    const ns = u16[minC >> 1], s0 = u16[(minC >> 1) + 1] - ns - (u8[found + 1] - 1);
    for (c = maxC; c !== minC; c = u32[(c >> 2) + 2]) {
      const n = u16[c >> 1], h = c >> 1;
      if (n !== 1) {
        if (!(n & 1)) {
          const k = kindOf[n >> 1];
          if (k !== kindOf[(n >> 1) + 1]) {
            const at = alloc(k + 1), old = u32[(c >> 2) + 1]; if (!at) return restart();
            u32.copyWithin(at >> 2, old >> 2, old + n * 6 >> 2); insert(old, k); u32[(c >> 2) + 1] = at;
          }
        }
        u16[h + 1] += (2 * n < ns ? 1 : 0) + (4 * n <= ns && u16[h + 1] <= 8 * n ? 2 : 0);
      } else {
        const s = alloc(0); if (!s) return restart();
        move(s, c + 2); u32[(c >> 2) + 1] = s;
        const f = u8[s + 1] = u8[s + 1] < MAX_FREQ / 4 - 1 ? u8[s + 1] * 2 : MAX_FREQ - 4;
        u16[h + 1] = f + escFreq + (ns > 3 ? 1 : 0);
      }
      const sum = u16[h + 1], cf = 2 * u8[found + 1] * (sum + 6), sf = s0 + sum; let f;
      if (cf < 6 * sf) { f = 1 + (cf > sf ? 1 : 0) + (cf >= 4 * sf ? 1 : 0); u16[h + 1] = sum + 3; }
      else { f = 4 + (cf >= 9 * sf ? 1 : 0) + (cf >= 12 * sf ? 1 : 0) + (cf >= 15 * sf ? 1 : 0); u16[h + 1] = sum + f; }
      const s = u32[(c >> 2) + 1] + n * 6; setNext(s, to); u8[s] = sym; u8[s + 1] = f; u16[h] = n + 1;
    }
    maxC = minC = after;
  }
  function rescale() {
    const c = minC, stats = u32[(c >> 2) + 1], ns = u16[c >> 1], add = fall ? 1 : 0; let s = found;
    { const a = u16[s >> 1], b = u16[(s >> 1) + 1], d = u16[(s >> 1) + 2]; for (; s !== stats; s -= 6) move(s, s - 6); u16[s >> 1] = a; u16[(s >> 1) + 1] = b; u16[(s >> 1) + 2] = d; }
    let esc = u16[(c >> 1) + 1] - u8[s + 1], sum = u8[s + 1] = u8[s + 1] + 4 + add >> 1;
    for (let i = ns - 1; i; i--) {
      s += 6; esc -= u8[s + 1]; const f = u8[s + 1] = u8[s + 1] + add >> 1; sum += f;
      if (f > u8[s - 5]) {
        const a = u16[s >> 1], b = u16[(s >> 1) + 1], d = u16[(s >> 1) + 2]; let t = s;
        do { move(t, t - 6); t -= 6; } while (t !== stats && f > u8[t - 5]);
        u16[t >> 1] = a; u16[(t >> 1) + 1] = b; u16[(t >> 1) + 2] = d;
      }
    }
    if (!u8[s + 1]) {
      let i = 0; do { i++; s -= 6; } while (!u8[s + 1]);
      esc += i; const n = ns - i, n0 = ns + 1 >> 1, n1 = n + 1 >> 1; u16[c >> 1] = n;
      if (n === 1) {
        let f = u8[stats + 1]; do { f -= f >> 1; esc >>= 1; } while (esc > 1);
        const a = u16[stats >> 1] & 255, b = next(stats); insert(stats, kindOf[n0]);
        found = c + 2; u8[found] = a; u8[found + 1] = f; setNext(found, b); return;
      }
      if (n0 !== n1) {
        const k0 = kindOf[n0], k1 = kindOf[n1];
        if (k0 !== k1) {
          if (free[k1]) { const at = remove(k1); u32.copyWithin(at >> 2, stats >> 2, (stats >> 2) + n1 * 3); insert(stats, k0); u32[(c >> 2) + 1] = at; }
          else split(stats + unitsOf[k1] * UNIT, unitsOf[k0] - unitsOf[k1]);
        }
      }
    }
    u16[(c >> 1) + 1] = sum + esc - (esc >> 1); found = u32[(c >> 2) + 1];
  }
  const goOn = () => { const c = next(found); if (!fall && c > text) minC = maxC = c; else update(); };
  /* the range coder: RAR's has no carry */
  function threshold(total) { const r = coder[2] = coder[2] / total >>> 0; return (coder[1] - coder[0] >>> 0) / r >>> 0; }
  function decode(start, size) {
    let l = coder[0] + start * coder[2] >>> 0, r = coder[2] * size >>> 0, c = coder[1];
    for (;;) {
      if (((l ^ l + r) >>> 0) >= 0x1000000) { if (r >= 0x8000) break; r = -l & 0x7FFF; }
      if (ip + 32 > end) more();
      c = (c << 8 | inp[ip++]) >>> 0; r = r << 8 >>> 0; l = l << 8 >>> 0;
    }
    coder[0] = l; coder[1] = c; coder[2] = r;
  }
  function modelSymbol() {
    let c = minC, ns = u16[c >> 1];
    if (ns !== 1) {
      let s = u32[(c >> 2) + 1], sum = u16[(c >> 1) + 1], f = u8[s + 1]; const count = threshold(sum);
      if (count < f) {
        decode(0, f); found = s; const sym = u8[s];
        success = 2 * f > sum ? 1 : 0; run += success; u16[(c >> 1) + 1] = sum + 4; u8[s + 1] = f + 4;
        if (f + 4 > MAX_FREQ) rescale();
        goOn(); return sym;
      }
      success = 0; let high = f;
      for (let i = ns - 1; i; i--) {
        s += 6; f = u8[s + 1]; high += f;
        if (high > count) {
          decode(high - f, f); const sym = u8[s]; u8[s + 1] = f + 4; u16[(c >> 1) + 1] = sum + 4;
          if (f + 4 > u8[s - 5]) { swap(s, s - 6); s -= 6; found = s; if (f + 4 > MAX_FREQ) rescale(); } else found = s;
          goOn(); return sym;
        }
      }
      if (count >= sum) damaged();
      highBits = u8[found] < 0x40 ? 0 : 8; decode(high, sum - high);
      if (++mask > 255) { mask = 1; masked.fill(0); }
      for (let i = ns; i; i--, s -= 6) masked[u8[s]] = mask;
    } else {
      const s = c + 2, sym = u8[s], f = u8[s + 1];
      highBits = u8[found] < 0x40 ? 0 : 8;
      const at = f - 1 << 6 | success + nsBin[u16[u32[(c >> 2) + 2] >> 1]] + highBits + (sym < 0x40 ? 0 : 16) + (run >>> 26 & 32), prob = bin[at], mean = prob + 32 >> 7;
      if (threshold(16384) < prob) {
        decode(0, prob); bin[at] = prob + 128 - mean; found = s; if (f < 128) u8[s + 1] = f + 1; success = 1; run++;
        goOn(); return sym;
      }
      decode(prob, 16384 - prob); bin[at] = prob - mean; escFreq = ESC[prob - mean >> 10]; success = 0;
      if (++mask > 255) { mask = 1; masked.fill(0); }
      masked[sym] = mask;
    }
    for (;;) {
      const gone = ns;
      do { fall++; c = minC = u32[(c >> 2) + 2]; if (!c) damaged(); ns = u16[c >> 1]; } while (ns === gone);
      let high = 0, n = 0; const count = ns - gone, stats = u32[(c >> 2) + 1];
      for (let s = stats; n < count; s += 6) if (masked[u8[s]] !== mask) { high += u8[s + 1]; left[n++] = s; }
      let at = NO_SEE, esc = 1; const sum = u16[(c >> 1) + 1];
      if (ns !== 256) {
        at = nsKind[count] << 4 | (count < u16[u32[(c >> 2) + 2] >> 1] - ns ? 1 : 0) + (sum < 11 * ns ? 2 : 0) + (gone > count ? 4 : 0) + highBits;
        esc = see[at] >> seeShift[at]; see[at] -= esc; if (!esc) esc = 1;
      }
      const total = high + esc, want = threshold(total);
      if (want < high) {
        let k = 0, h = u8[left[0] + 1]; while (h <= want) h += u8[left[++k] + 1];
        const s = left[k], f = u8[s + 1]; decode(h - f, f);
        if (seeShift[at] < 7 && !--seeCount[at]) { see[at] <<= 1; seeCount[at] = 3 << seeShift[at]++; }
        found = s; const sym = u8[s]; u16[(c >> 1) + 1] = sum + 4; u8[s + 1] = f + 4;
        if (f + 4 > MAX_FREQ) rescale();
        run = firstRun; update(); return sym;
      }
      if (want >= total) damaged();
      decode(high, esc); if (at !== NO_SEE) see[at] += total;
      for (let i = 0; i < n; i++) masked[u8[left[i]]] = mask;
    }
  }
  /* the same as lz(), for a block packed by the model */
  function ppm(stop) {
    while (p <= stop) {
      const s = modelSymbol(); if (s !== escape) { win[p++] = s; continue; }
      const op = modelSymbol();
      if (op === 0) { header(); return false; }
      if (op === 2) return true;            // the next file begins with a header
      if (op === 3) filter(modelSymbol);
      else if (op === 4) { const a = modelSymbol(), b = modelSymbol(), c = modelSymbol(); copy((a << 16 | b << 8 | c) + 2, modelSymbol() + 32); }
      else if (op === 5) copy(1, modelSymbol() + 4);
      else win[p++] = s;
    }
    return false;
  }

  /* ---------- files ---------- */
  if (saved) {
    ({ win, look, declared, programs, program, lens, lens5, tables, dists, lastDist, lastLen, low, lows, escape, alive } = saved);
    ring = p = win.length; base = oldest = saved.at - p;
    if (tables) { if (saved.v5) setCodes5(); else setCodes(); }
    if (alive) { ({ u8, memory, free, bin, see, seeShift, seeCount } = saved); u16 = new Uint16Array(u8.buffer); u32 = new Uint32Array(u8.buffer);
      [text, units, lo, hi, glue, order, fall, run, firstRun, success, escFreq, highBits, minC, maxC, found] = saved.numbers; }
  }
  let sound = true, v5 = !!saved && saved.v5;
  return {
    file(blob, size, opts) {
      if (opts.solid && (!sound || v5 !== !!opts.dict)) damaged();
      v5 = !!opts.dict;
      if (!opts.solid) {
        p = base = oldest = look = declared = 0; programs = []; program = 0; lens.fill(0); tables = model = alive = false; dists = [0, 0, 0, 0]; lastDist = lastLen = 0; escape = 2;
      }
      oldest = Math.max(oldest, here() - look);                 // a larger window does not bring back what the smaller one had dropped
      declared = Math.max(declared, opts.dict || LOOK4); look = Math.min(declared, LOOK_MAX);      // never smaller than for the file before
      data = blob; dataAt = ip = end = held = bits = 0; waiting = []; out = opts.out || null;
      const known = size != null, max = known ? size : opts.max; sound = false;
      make(known ? Math.max(max, opts.total || 0) : max);
      from = given = here(); due = from + STEP; const to = from + max;
      try {
        let done = false; if (v5) done = header5(); else if (!opts.solid || !tables) header(); else model = false;
        while (!done) {
          if (here() > to) { if (!known) throw new Error('toobig'); break; }      // before anything is given out
          if (here() >= due) flush();
          if (p >= ring) turn();
          const stop = Math.min(to - base, due - 1 - base, ring - 1);
          done = v5 ? lz5(stop) : model ? ppm(stop) : lz(stop);
        }
        if (!known && here() > to) throw new Error('toobig');
        sound = true;
      } catch (e) { if (!known || here() < to) throw e; }      // all of it is there: what is wrong comes after it
      if (known && here() > to) p = to - base;                  // never more than the archive says
      if (known && here() < to) damaged();
      flush(); if (given < here()) damaged();
      made += here() - from; return here() - from;
    },
    /* Nothing when it cannot go on, or when that would keep too much memory for it. */
    state() {
      const kept = Math.min(here() - oldest, look);
      if (!sound || kept > KEPT_MAX || alive && u8.length > KEPT_MAX / 2 + 16) return null;
      sound = false;
      return { v5, win: piece(here() - kept, here()), at: here(), look, declared, programs, program, lens, lens5, tables, dists, lastDist, lastLen, low, lows, escape, alive,
        ...(alive ? { u8, memory, free, bin, see, seeShift, seeCount, numbers: [text, units, lo, hi, glue, order, fall, run, firstRun, success, escFreq, highBits, minC, maxC, found] } : {}) };
    }
  };
};
