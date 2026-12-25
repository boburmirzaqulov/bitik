/* Opens RAR archives, locked with a password or not: RAR5 and RAR4 (RAR 2.9 to 4.x), files or file names encrypted.

   This worker reads the headers itself, decrypts one entry when it is asked for, and has the file at once when it was only stored. What RAR4
   packed is unpacked by rarunpack.js. For what RAR5 packed a small RAR without encryption is written, with that entry in it, which libarchive
   then unpacks; what came out goes back here. In the end every file is compared with the checksum in the archive, and one that differs is not
   given out: libarchive hands out encrypted and damaged bytes without a word, and it knows a file only by its name, of which there can be two.
   An archive whose headers cannot be read to the end here is left to libarchive, and only what came out is compared.

   In:  { id, op, … }   Out: { id, ok: answer } or { id, error: code }
     look  { blob, heads, fits }  { kind, heads }   kind: 'plain' (no RAR we know, or its headers are not as they should be: for libarchive), 'names' or 'files' (these are
                         locked), 'open' (there is a list to show without a password: nothing is locked, or not all).
                         heads: what was read, for the next worker of the same archive, which then need not read the headers again
     open  { password }  { files: [{ path, size, date, i }], cut, check }   cut: the archive stops before its end; check: an entry that has to come out right before the password can
                         be believed (the archive holds nothing to check it against), or -1
                         without a password: the list, where the names are open. With { i }: the password for that one file. With { sure }: it was
                         right before (the worker is new), as the file { by } showed; then no list comes back. The answer's `sure`: the archive itself has shown that the password is right
     take  { i, mark, not }  { blob } the file, or { mini, pw, more } an archive whose LAST entry is the file, packed, decrypted with pw; then ask:
                         mark: of an answer before this one. In a "solid" archive it lets the unpacking go on after that file, and not from the beginning
     check { i, blob, pw }  { blob } the same file, if it is whole. Without a blob: libarchive could not unpack it; { unable }: it says it does not know how
                         Where the archive does not say which of its passwords a file has, those that are known are tried one by one. `more`: there
                         are others, so if this one was not right ask take again with it in `not`. { trial }: only the one that was entered last.
                         Both answer `fits`, which password opened what: the page gives that to the next worker with `look` and has no other use for it
     whole { blob, path }  null: this file, which libarchive took out of an archive, is in the archive with this checksum, or nothing tells
   Codes: 'password wrong' (known to be wrong), 'password unsure' (wrong, or the archive is damaged), 'password unable' (wrong, or damaged, or packed
   in a way we cannot unpack: nothing tells which), 'password needed', 'password other' (this one file has another), 'encrypt method', 'arc method' (a way of packing), 'arc damaged', 'arc split' (goes on in another part), 'multivol', 'toobig'.
   An error is never anything else, so no name and no password can get into a log.

   The archive may be hostile: every length is checked against what is there before it is used, each step through the headers moves
   forward, and the number of entries, the rounds of the key derivation and the size of a file are bound. The page stops this worker when the
   reader goes back, which ends whatever it is doing. Formats: https://www.rarlab.com/technote.htm (RAR5); RAR 3 has no published
   description, its key derivation and packed names are as every open reader has them. */
'use strict';
const ENTRY_MAX = 300 * 1024 * 1024;      // = ENTRY_LIMIT of index.html
const ENTRIES_MAX = 100000, BLOCKS_MAX = 400000, HEADER_MAX = 2 * 1024 * 1024;      // a file can have blocks of its own (rights, streams); the last is RAR5's own limit
const PASSWORD_MAX = 127;                 // RAR cuts a longer one, and so did the one who locked the archive
const LG2_MAX = 20;                       // WinRAR writes 2^15 rounds. The format allows 2^24: a minute and more on a phone, for each try
const TRY_ROUNDS = 2 ** 21;               // for trying one password on entries that were encrypted at different times
const CHUNK = 4 * 1024 * 1024;            // a multiple of 512, see blake2sp

const fail = code => { throw new Error(code); };
const subtle = self.crypto && self.crypto.subtle;
const files = new FileReaderSync();
const bytes = (from, to) => new Uint8Array(files.readAsArrayBuffer(A.blob.slice(from, to)));
const join = parts => { let n = 0; for (const p of parts) n += p.length; const r = new Uint8Array(n); n = 0; for (const p of parts) { r.set(p, n); n += p.length; } return r; };
const equal = (a, b) => a.length === b.length && a.every((x, i) => x === b[i]);
const le32 = n => [n & 255, n >>> 8 & 255, n >>> 16 & 255, n >>> 24];

let A = null;                             // the open archive

/* ---------- checksums ---------- */
const CRC = (() => {
  const t = [new Uint32Array(256), new Uint32Array(256), new Uint32Array(256), new Uint32Array(256)];
  for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? (c >>> 1) ^ 0xEDB88320 : c >>> 1; t[0][n] = c; }
  for (let n = 0; n < 256; n++) for (let k = 1; k < 4; k++) t[k][n] = t[0][t[k - 1][n] & 255] ^ (t[k - 1][n] >>> 8);
  return t;
})();
function crcStep(c, b) {
  const [t0, t1, t2, t3] = CRC, n = b.length - 3; let i = 0;
  for (; i < n; i += 4) { c ^= b[i] | b[i + 1] << 8 | b[i + 2] << 16 | b[i + 3] << 24; c = t3[c & 255] ^ t2[c >>> 8 & 255] ^ t1[c >>> 16 & 255] ^ t0[c >>> 24]; }
  for (; i < b.length; i++) c = t0[(c ^ b[i]) & 255] ^ (c >>> 8);
  return c;
}
const crc32 = b => ~crcStep(-1, b) >>> 0;

/* BLAKE2sp (RFC 7693, eight interleaved BLAKE2s and one over their results): WinRAR's "-htb" */
const B2IV = [0x6A09E667, 0xBB67AE85, 0x3C6EF372, 0xA54FF53A, 0x510E527F, 0x9B05688C, 0x1F83D9AB, 0x5BE0CD19];
const SIGMA = ['0123456789ABCDEF', 'EA489FD61C02B753', 'B8C052FDAE367194', '7931DCBE265A40F8', '905724AFE1BC683D', '2C6A0B834D75FE19', 'C51FED4A0763928B', 'DB7EC13950F4862A', '6FE9B308C2D714A5', 'A2847615FB9E3CD0']
  .map(r => Array.from(r, x => parseInt(x, 16)));
function b2new(depth) { const h = Int32Array.from(B2IV); h[0] ^= 0x02080020; return { h, n: 0, node: depth << 16 | 32 << 24 }; }
function b2block(s, block, last, lastNode) {            // block: up to 64 bytes
  const m = new Int32Array(16), v = new Int32Array(16), h = s.h;
  for (let i = 0; i < block.length; i++) m[i >> 2] |= block[i] << (i & 3) * 8;
  s.n += block.length;
  v.set(h); v.set(B2IV, 8); v[12] ^= s.n; v[13] ^= s.n / 4294967296; if (last) v[14] = ~v[14]; if (lastNode) v[15] = ~v[15];
  const g = (a, b, c, d, x, y) => {
    v[a] += v[b] + x; let t = v[d] ^ v[a]; v[d] = t >>> 16 | t << 16; v[c] += v[d]; t = v[b] ^ v[c]; v[b] = t >>> 12 | t << 20;
    v[a] += v[b] + y; t = v[d] ^ v[a]; v[d] = t >>> 8 | t << 24; v[c] += v[d]; t = v[b] ^ v[c]; v[b] = t >>> 7 | t << 25;
  };
  for (const r of SIGMA) {
    g(0, 4, 8, 12, m[r[0]], m[r[1]]); g(1, 5, 9, 13, m[r[2]], m[r[3]]); g(2, 6, 10, 14, m[r[4]], m[r[5]]); g(3, 7, 11, 15, m[r[6]], m[r[7]]);
    g(0, 5, 10, 15, m[r[8]], m[r[9]]); g(1, 6, 11, 12, m[r[10]], m[r[11]]); g(2, 7, 8, 13, m[r[12]], m[r[13]]); g(3, 4, 9, 14, m[r[14]], m[r[15]]);
  }
  for (let i = 0; i < 8; i++) h[i] ^= v[i] ^ v[i + 8];
}
function blake2sp(size) {                               // fed with pieces whose length is a multiple of 512, but for the last one
  const leaves = Array.from({ length: 8 }, (_, i) => { const s = b2new(0); s.h[2] ^= i; s.h[3] ^= s.node; return s; });
  const total = Math.ceil(size / 64); let at = 0;
  return {
    step(b) { for (let i = 0; i < b.length; i += 64, at++) b2block(leaves[at & 7], b.subarray(i, i + 64), at + 8 >= total, (at & 7) === 7 && at + 8 >= total); },
    end() {
      const root = b2new(1); root.h[3] ^= root.node;
      leaves.forEach((s, i) => { if (i >= total) b2block(s, new Uint8Array(0), true, i === 7); });
      const all = join(leaves.map(s => new Uint8Array(s.h.buffer)));
      for (let i = 0; i < 4; i++) b2block(root, all.subarray(i * 64, i * 64 + 64), i === 3, i === 3);
      return new Uint8Array(root.h.buffer);
    }
  };
}

/* ---------- keys ---------- */
/* SHA-1 as RAR 3 has it: a piece longer than what fills the block being collected is read in place, and the reading leaves the
   expanded words in it. The derivation feeds the same bytes again and again, so with a password of 29 letters or more the
   result is not SHA-1's. That is why the browser's own cannot be used. */
class Sha1 {
  constructor() { this.h = Int32Array.of(0x67452301, 0xEFCDAB89, 0x98BADCFE, 0x10325476, 0xC3D2E1F0); this.buf = new Uint8Array(64); this.n = 0; this.w = new Int32Array(80); }
  block(b, p) {
    const w = this.w, h = this.h;
    for (let i = 0; i < 16; i++, p += 4) w[i] = b[p] << 24 | b[p + 1] << 16 | b[p + 2] << 8 | b[p + 3];
    for (let i = 16; i < 80; i++) { const x = w[i - 3] ^ w[i - 8] ^ w[i - 14] ^ w[i - 16]; w[i] = x << 1 | x >>> 31; }
    let a = h[0], c1 = h[1], c = h[2], d = h[3], e = h[4];
    for (let i = 0; i < 80; i++) {
      const f = i < 20 ? (c1 & c | ~c1 & d) + 0x5A827999 : i < 40 ? (c1 ^ c ^ d) + 0x6ED9EBA1 : i < 60 ? (c1 & c | c1 & d | c & d) - 0x70E44324 : (c1 ^ c ^ d) - 0x359D3E2A;
      const t = (a << 5 | a >>> 27) + f + e + w[i] | 0;
      e = d; d = c; c = c1 << 30 | c1 >>> 2; c1 = a; a = t;
    }
    h[0] += a; h[1] += c1; h[2] += c; h[3] += d; h[4] += e;
  }
  update(b) {
    let at = this.n & 63, i = 0; this.n += b.length;
    if (at + b.length < 64) { this.buf.set(b, at); return; }
    this.buf.set(b.subarray(0, i = 64 - at), at); this.block(this.buf, 0);
    for (; i + 64 <= b.length; i += 64) {
      this.block(b, i);
      for (let k = 0; k < 16; k++) { const x = this.w[64 + k]; b[i + k * 4] = x; b[i + k * 4 + 1] = x >>> 8; b[i + k * 4 + 2] = x >>> 16; b[i + k * 4 + 3] = x >>> 24; }
    }
    this.buf.set(b.subarray(i));
  }
  digest() {                                            // of what came so far; more can follow
    const s = new Sha1(), at = this.n & 63, end = new Uint8Array(at < 56 ? 64 - at : 128 - at), bits = this.n * 8;
    s.h.set(this.h); s.buf.set(this.buf); s.n = this.n;
    end[0] = 128; new DataView(end.buffer).setUint32(end.length - 8, bits / 4294967296); new DataView(end.buffer).setUint32(end.length - 4, bits);
    s.update(end);
    return s.h;
  }
}
function rar3key(password, salt) {
  const seed = new Uint8Array(password.length * 2 + salt.length), count = new Uint8Array(3), iv = new Uint8Array(16), sha = new Sha1();
  for (let i = 0; i < password.length; i++) { const c = password.charCodeAt(i); seed[i * 2] = c; seed[i * 2 + 1] = c >> 8; }
  seed.set(salt, password.length * 2);
  for (let i = 0; i < 0x40000; i++) {
    sha.update(seed); count[0] = i; count[1] = i >> 8; count[2] = i >> 16; sha.update(count);
    if (!(i & 0x3fff)) iv[i >> 14] = sha.digest()[4];
  }
  const h = sha.digest(), key = new Uint8Array(16);
  for (let i = 0; i < 16; i++) key[i] = h[i >> 2] >>> (i & 3) * 8;
  return { key, iv };
}
const aesKey = raw => subtle.importKey('raw', raw, 'AES-CBC', false, ['encrypt', 'decrypt']);
/* c: { salt, lg2 (RAR5 only) } -> { aes, iv (RAR4), mac, check (RAR5) }. The same salt is used for many entries: kept. */
function keyOf(password, c) {
  const id = password.length + ':' + password + ':' + c.salt + ':' + c.lg2;
  if (!A.keys.has(id)) {
    if (A.keys.size > 64) A.keys.clear();
    A.keys.set(id, (async () => {
      if (!c.lg2) { const k = rar3key(password, c.salt); return { aes: await aesKey(k.key), iv: k.iv }; }
      const base = await subtle.importKey('raw', new TextEncoder().encode(password), 'PBKDF2', false, ['deriveBits']);
      const [key, mac, long] = await Promise.all([0, 16, 32].map(more => subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt: c.salt, iterations: 2 ** c.lg2 + more }, base, 256)));
      const check = new Uint8Array(8); new Uint8Array(long).forEach((x, i) => { check[i & 7] ^= x; });
      return { aes: await aesKey(key), mac: await subtle.importKey('raw', mac, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']), check };
    })());
  }
  return A.keys.get(id);
}
/* RAR fills the last block with anything; the browser accepts only its own padding (PKCS #7). So a block that is that padding, encrypted
   after the last one, is added first. b: whole blocks. */
async function decrypt(aes, iv, b) {
  const pad = await subtle.encrypt({ name: 'AES-CBC', iv: b.subarray(-16) }, aes, new Uint8Array(0));
  return new Uint8Array(await subtle.decrypt({ name: 'AES-CBC', iv }, aes, join([b, new Uint8Array(pad)])));
}

/* ---------- reading headers ---------- */
/* Fields one after another; one that is not all there ends the reading. */
class Fields {
  constructor(b, p = 0) { this.b = b; this.p = p; }
  take(n) { if (n > this.b.length - this.p) fail('arc damaged'); this.p += n; return this.b.subarray(this.p - n, this.p); }
  u8() { return this.take(1)[0]; }
  u16() { const b = this.take(2); return b[0] | b[1] << 8; }
  u32() { const b = this.take(4); return (b[0] | b[1] << 8 | b[2] << 16 | b[3] << 24) >>> 0; }
  vint() { let r = 0, m = 1; for (let i = 0; i < 10; i++, m *= 128) { const c = this.u8(); r += (c & 127) * m; if (c < 128) { if (r > Number.MAX_SAFE_INTEGER) break; return r; } } return fail('arc damaged'); }
  sub(n) { return new Fields(this.take(n)); }
  get left() { return this.b.length - this.p; }
}
/* up to n bytes at pos; headers that lie close together are read from the phone at once */
function peek(pos, n) {
  const w = A.win;
  if (!w || pos < w.at || pos + n > w.at + w.b.length) A.win = { at: pos, b: bytes(pos, pos + Math.max(n, w && pos > w.at + w.b.length + 65536 ? 4096 : 65536)) };
  return A.win.b.subarray(pos - A.win.at, pos - A.win.at + n);
}
/* One header at pos, decrypted if the names are locked -> { h: from its first byte to its last, end }, or null where the file ends.
   sizeOf(first bytes): how long it says it is. */
async function header(pos, least, sizeOf) {
  if (pos >= A.size) return null;
  let at = pos, open = b => b;
  if (A.names) {
    if (A.v5) { const iv = peek(pos, 16).slice(); at += 16; open = b => decrypt(A.names.aes, iv, b); }
    else { const salt = peek(pos, 8).slice(); if (salt.length < 8) return null; const k = await keyOf(A.namesPw, { salt }); at += 8; open = b => decrypt(k.aes, k.iv, b); }
  }
  const step = A.names ? 16 : 1, whole = n => Math.ceil(n / step) * step;
  let b = peek(at, 512); b = b.slice(0, b.length - b.length % step);
  if (b.length < least) return null;
  let h = await open(b);
  const n = sizeOf(h);
  if (n < least || n > HEADER_MAX) fail('arc damaged');
  if (n > h.length) { b = peek(at, whole(n)).slice(); if (b.length < whole(n)) return null; h = await open(b); }
  return { h: h.subarray(0, n), end: at + whole(n) };
}
const decodeName = b => { try { return new TextDecoder('utf-8', { fatal: true }).decode(b); } catch (e) { return new TextDecoder('ibm866').decode(b); } };      // as index.html reads the names in a ZIP

/* ---------- RAR5 ---------- */
const head5 = pos => header(pos, 7, h => { const f = new Fields(h, 4), n = f.vint(); return n + f.p; });
function crypt5(f) {                                    // the part that the encryption of names and of a file have in common
  const c = { ok: f.vint() === 0 }, flags = f.vint();
  c.lg2 = f.u8(); c.salt = f.take(16).slice(); c.keyed = !!(flags & 2);
  c.ok = c.ok && c.lg2 > 0 && c.lg2 <= LG2_MAX;
  return [c, flags];
}
/* the check value has a checksum of its own: a damaged one must not call a right password wrong */
async function goodCheck(b) { return equal(new Uint8Array(await subtle.digest('SHA-256', b.subarray(0, 8))).subarray(0, 4), b.subarray(8, 12)) ? b.slice(0, 8) : null; }
/* Both walks answer whether the archive is all there: true at its end mark, false where the file stops before it. */
async function walk5(onFile) {
  for (let pos = A.start, blocks = 0; ;) {
    if (++blocks > BLOCKS_MAX) fail('toobig');
    const first = !!A.names && pos === A.start, bad = first && !A.namesSure ? 'password unsure' : 'arc damaged';      // the header that shows whether the password is right
    let r = null;
    try { r = await head5(pos); } catch (e) { fail(bad); }
    if (!r) { if (first) fail(bad); return false; }
    const f = new Fields(r.h), crc = f.u32();
    if (crc32(r.h.subarray(4)) !== crc) fail(bad);
    f.vint();
    const type = f.vint(), flags = f.vint(), extra = flags & 1 ? f.vint() : 0, size = flags & 2 ? f.vint() : 0;
    if (extra > f.left) fail('arc damaged');
    if (type === 4 && !A.names) {
      const [c, cf] = crypt5(f);
      A.lock = c; c.check = cf & 1 && subtle ? await goodCheck(f.take(12)) : null; A.start = r.end;
      return;
    }
    if (type === 5) return true;
    if (type === 1) { const af = f.vint(); if (af & 2 && f.vint() > 0) fail('multivol'); }
    if (type === 2) {
      const ff = f.vint(), e = { size: f.vint(), pack: size, at: r.end, crypt: null };
      f.vint(); if (ff & 2) e.date = f.u32() * 1000; if (ff & 4) e.crc = f.u32();
      const pack = f.vint(), dir = ff & 1; f.vint();
      e.version = pack & 63; e.solid = !!(pack & 64); e.method = pack >>> 7 & 7; e.dict = pack >>> 10 & 15;
      e.path = decodeName(f.take(f.vint())); e.split = !!(flags & 24); if (ff & 8) e.size = null;      // packed from a stream: its size was not known yet
      const x = new Fields(r.h, r.h.length - extra); let hidden = false;
      while (x.left > 1) {
        const rec = x.sub(x.vint()); if (!rec.b.length) break;
        const t = rec.vint();
        if (t === 1) { const [c, cf] = crypt5(rec); if (c.ok) { c.iv = rec.take(16).slice(); if (cf & 1) c.raw = rec.take(12).slice(); } e.crypt = c; }
        else if (t === 2) { if (rec.vint() === 0) e.blake = rec.take(32).slice(); }
        else if (t === 3) { const tf = rec.vint(); if (tf & 2) e.date = tf & 1 ? rec.u32() * 1000 : (rec.u32() + rec.u32() * 4294967296) / 1e4 - 11644473600000; }
        else if (t === 4) { rec.vint(); const n = rec.vint(); if (n) e.path += ';' + n; }          // an older version of the file, named as RAR names it
        else if (t === 5) { const kind = rec.vint(); rec.vint(); if (kind === 4 || kind === 5) e.link = decodeName(rec.take(rec.vint())); else hidden = true; }      // a symbolic link is not a file to open
      }
      if (!dir && !hidden && onFile(e)) return;
    }
    if (r.end + size <= pos || r.end + size > Number.MAX_SAFE_INTEGER) fail('arc damaged');
    pos = r.end + size;
  }
}
const vint = n => { const r = []; do { const low = n % 128; n = Math.floor(n / 128); r.push(n ? low | 128 : low); } while (n); return r; };
function block5(type, size, body) {
  const inner = [...vint(type), ...vint(size ? 2 : 0), ...(size ? vint(size) : []), ...body], h = Uint8Array.from([...vint(inner.length), ...inner]);
  return join([Uint8Array.from(le32(crc32(h))), h]);
}
/* 0x81A4: an ordinary file. libarchive lists nothing else as one. */
const mini5 = (es, data) => [Uint8Array.of(82, 97, 114, 33, 26, 7, 1, 0), block5(1, 0, [es.length > 1 ? 4 : 0]),
  ...es.flatMap((e, k) => [block5(2, data[k].size, [0, ...vint(e.size), ...vint(0x81A4), ...vint(e.version | (k ? 64 : 0) | e.method << 7 | e.dict << 10), 1, ...nameOf(k)]), data[k]]), block5(5, 0, [0])];
const nameOf = k => { const s = String(k); return [s.length, ...Array.from(s, x => x.charCodeAt(0))]; };      // our own names: what the archive calls them does not matter here

/* ---------- RAR4 ---------- */
const head4 = pos => header(pos, 7, h => h[5] | h[6] << 8);
function name4(b, unicode) {
  const z = b.indexOf(0), plain = z < 0 ? b : b.subarray(0, z);
  if (!unicode || z < 0) return decodeName(plain);
  const f = new Fields(b, z + 1), out = []; let flags = 0, bits = 0;
  if (!f.left) return decodeName(plain);
  const high = f.u8() << 8;
  while (f.left && out.length < 2048) {
    if (!bits) { flags = f.u8(); bits = 8; if (!f.left) break; }
    bits -= 2;
    const op = flags >> bits & 3;
    if (op === 0) out.push(f.u8());
    else if (op === 1) out.push(f.u8() | high);
    else if (op === 2) out.push(f.u16());
    else {
      let n = f.u8(); const fix = n & 128 ? f.u8() : -1;
      for (n = (n & 127) + 2; n > 0 && out.length < plain.length; n--) { const c = plain[out.length]; out.push(fix < 0 ? c : c + fix & 255 | high); }
    }
  }
  return out.map(c => String.fromCharCode(c)).join('');
}
async function walk4(onFile) {
  let any = false;                                      // a file was seen
  for (let pos = A.start, blocks = 0; ;) {
    if (++blocks > BLOCKS_MAX) fail('toobig');
    const first = !!A.names && pos === A.start, bad = first ? 'password unsure' : 'arc damaged';
    let r = null;
    try { r = await head4(pos); } catch (e) { fail(bad); }
    if (!r) { if (first) fail(bad); return pos === A.size; }      // an old RAR writes no end mark
    const f = new Fields(r.h), crc = f.u16(), type = f.u8(), flags = f.u16(); f.u16();
    if (A.names && (crc32(r.h.subarray(2)) & 0xffff) !== crc) fail(bad);
    let size = 0;
    if (type === 0x73) {
      if ((flags & 0x11) === 0x11 && !(flags & 0x100)) fail('multivol');
      if (flags & 0x80 && !A.names) { A.lock = { ok: true }; A.start = r.end; return; }
    } else if (type === 0x74 || type === 0x7a) {
      const e = { pack: f.u32(), size: f.u32(), crypt: null }, os = f.u8(); e.crc = f.u32();
      const t = f.u32(); e.date = new Date(1980 + (t >>> 25), (t >>> 21 & 15) - 1, t >>> 16 & 31, t >>> 11 & 31, t >>> 5 & 63, (t & 31) * 2).getTime();
      e.version = f.u8(); e.method = f.u8() - 0x30; const n = f.u16(), attr = f.u32();
      if (flags & 0x100) { e.pack += f.u32() * 4294967296; e.size += f.u32() * 4294967296; } else if (e.size === 0xFFFFFFFF) e.size = null;      // as above
      const name = f.take(n); e.split = !!(flags & 3); e.solid = !!(flags & 16); e.dict = flags >> 5 & 7; e.at = r.end;
      if (flags & 4) e.crypt = { ok: e.version >= 29, salt: flags & 0x400 ? f.take(8).slice() : new Uint8Array(0) };
      size = e.pack;
      if (type === 0x74) {
        if (!any && flags & 1) fail('multivol');        // it begins in the middle of a file: not the first part
        any = true;
        const dir = e.dict === 7 || e.version < 20 && attr & 16, link = os === 3 && (attr & 0xF000) === 0xA000;
        if (!dir && !link) { e.path = name4(name, flags & 0x200).replace(/\\/g, '/'); if (onFile(e)) return; }
      }
    } else if (type === 0x7b) return true;
    else if (type < 0x72 || type > 0x7b) fail('arc damaged');
    else if (flags & 0x8000) size = f.u32();
    if (r.end + size > Number.MAX_SAFE_INTEGER) fail('arc damaged');
    pos = r.end + size;
  }
}

/* ---------- what the page asks for ---------- */
const walk = onFile => (A.v5 ? walk5 : walk4)(onFile);
/* The files of the archive -> { files, all }. all: it is all there. bad: why the reading stopped, after the files that are listed. */
async function list() {
  const r = { files: [], all: false, bad: null }; let packed = false;
  try {
    r.all = await walk(e => {
      if (r.files.length >= ENTRIES_MAX) fail('toobig');
      e.solid = e.solid && packed; if (e.method && e.pack) packed = true;          // the first packed file continues nothing, though it can have the mark
      r.files.push(e);
    });
  } catch (e) { r.bad = e.message; }
  return r;
}
async function look(blob, heads, fits) {
  A = { blob, size: blob.size, keys: new Map(), start: 8, v5: true, proven: [], fits: new Set(fits), guess: null, files: [], heads: null };
  const s = peek(0, 8);
  if (s.length < 8 || String.fromCharCode(...s.subarray(0, 6)) !== 'Rar!\x1a\x07' || (s[6] === 1 ? s[7] !== 0 : s[6] !== 0)) return { kind: 'plain' };
  if (s[6] === 0) { A.v5 = false; A.start = 7; }
  const h = heads || await list();
  if (A.lock) return h.bad ? fail(h.bad) : A.lock.ok ? { kind: 'names' } : fail('encrypt method');      // no use in asking for a password
  const locked = h.files.some(e => e.crypt && e.crypt.ok), unable = h.files.some(e => e.crypt && !e.crypt.ok), free = h.files.some(e => !e.crypt && e.size !== 0 && e.link == null);
  A.heads = h; A.files = h.files;
  // libarchive reads the headers in its own way: what cannot be read here is left to it, unless it is known to be locked
  if (!locked && !unable) return h.bad || !h.all && !h.files.length ? { kind: 'plain' } : { kind: 'open', heads: h };
  if (free) return { kind: 'open', heads: h };                          // there is something to see: a file that cannot be decrypted says so itself
  return locked ? { kind: 'files', heads: h } : fail('encrypt method');
}
/* true or false where the archive says whether the password is right, null where it does not */
async function matches(password, c) {
  if (!A.v5) return null;
  if (c.raw) { c.check = await goodCheck(c.raw); c.raw = null; }
  return c.check ? equal(c.check, (await keyOf(password, c)).check) : null;
}
/* i: the one entry this password is for (it has another than the rest); without it, the whole archive */
async function open(password, i, sure, by) {
  if (password) password = password.slice(0, PASSWORD_MAX);
  if (!subtle) fail('encrypt method');
  if (i != null) {
    const e = lockOf(target(A.files[i])), m = e && await matches(password, e.crypt);
    if (m === false) fail('password wrong');
    if (e) { e.own = password; if (m || sure) proved(password, e); }
    return { files: null, sure: m, check: m ? [] : [i] };
  }
  A.proven = []; A.guess = password;
  if (A.lock) {
    const m = await matches(password, A.lock);
    if (m === false) fail('password wrong');
    A.names = A.v5 ? await keyOf(password, A.lock) : {}; A.namesSure = m; A.namesPw = password; A.win = null;
  }
  const { files: found, all, bad } = !A.lock && A.heads || await list();
  if (bad && (!found.length || /multivol|toobig/.test(bad))) fail(bad);      // damaged further on: what stands before that is shown
  if (!all && !found.length) fail('arc damaged');
  A.files = found; found.forEach(e => { e.own = null; });
  const names = sure ? null : found.map((e, k) => ({ path: e.path, size: e.size, date: e.date, i: k }));
  if (A.lock) { A.proven.push(password); return { files: names, cut: !all, sure: true, check: [] }; }      // it opened the names: it is right
  if (password == null) return { files: names, cut: !all, sure: false, check: [] };
  if (sure) proved(password, A.files[by]);
  const usable = A.files.filter(e => e.crypt && e.crypt.ok);
  /* Files that were added at different times can have different passwords: one that fits any of them opens the archive. */
  const tried = new Map(); let rounds = 0, unknown = false, refused = false;
  for (const e of usable) {
    const c = e.crypt, id = c.salt + ':' + c.lg2 + ':' + (c.raw || c.check);
    if (tried.has(id)) { c.check = tried.get(id).check; c.raw = null; continue; }
    if (rounds && rounds + 2 ** c.lg2 > TRY_ROUNDS) { unknown = true; break; }
    tried.set(id, c); rounds += A.v5 ? 2 ** c.lg2 : 0;
    const m = await matches(password, c);
    if (m) { A.proven.push(password); return { files: names, cut: !all, sure: true, check: [] }; }
    if (m === false) refused = true;
    if (m === null) { unknown = true; if (!A.v5) break; }
  }
  if (usable.length && !unknown) fail('password wrong');
  /* Nothing to compare the password with. The smallest files that can be unpacked have to come out whole; three, for one of them may be damaged. */
  const check = usable.filter(e => !e.crypt.check && !e.crypt.raw && shows(e)).sort((a, b) => a.pack - b.pack).slice(0, 3).map(e => A.files.indexOf(e));
  if (refused && !check.length) fail('password unsure');      // some of them refused it, and not all were asked
  return { files: names, cut: !all, sure: false, check };
}
/* The password is right: e showed it. That proves nothing about any other file, not even about one with the same salt: RAR can use a salt again
   for files that are added with another password. There it is only the likeliest one. */
const fit = (password, e) => e.at + ':' + password, likely = (password, e) => 'salt ' + e.crypt.salt + ':' + password;
function proved(password, e) { if (!A.proven.includes(password)) A.proven.push(password); if (e && e.crypt) A.fits.add(fit(password, e)).add(likely(password, e)); }
/* Can this file show that a password is right? Not when it cannot be opened with any, nor when it has no checksum. */
const shows = e => e.size && e.size <= ENTRY_MAX && !e.split && e.at + e.pack <= A.size && !(e.pack % 16) && (e.crc != null || e.blake)
  && (e.method ? !e.solid && e.method <= 5 && e.version <= (A.v5 ? 0 : 36) : e.pack >= e.size);
/* a hard link or a second copy of the same file: RAR keeps only the name of the first */
function target(e) { if (!e) fail('arc damaged'); return e.link == null ? e : A.files.find(x => x.link == null && x.path === e.link) || fail('arc damaged'); }
/* The passwords this entry may have, the likeliest first; only one where the archive says which, or where this very file came out with it. RAR4
   never says it: each has to be tried there, or every file under the second password would be asked about again. */
async function wordsFor(e, trial) {
  if (trial) return [e.own == null ? A.guess : e.own];
  const all = [...A.proven].reverse(), known = [...new Set([e.own, ...all.filter(pw => A.fits.has(likely(pw, e))), ...all, A.guess])].filter(pw => pw != null), may = [];
  if (!known.length) fail('password needed');
  for (const pw of known) {
    const m = await matches(pw, e.crypt); if (m === false) continue;      // the archive's own answer comes before everything else
    if (m || A.fits.has(fit(pw, e))) return [pw];
    may.push(pw);
  }
  return may.length ? may : fail('password other');
}
/* what no password helps against */
function ready(e) {
  if (e.split) fail('arc split');
  if (e.at + e.pack > A.size) fail('arc damaged');
  if (e.crypt && !e.crypt.ok) fail('encrypt method');
  if (e.crypt && e.pack % 16) fail('arc damaged');
}
/* the packed bytes of an entry, decrypted, in pieces; as blobs, which the browser can put away on the disk */
async function open1(e, pw) {
  ready(e);
  if (!e.crypt) return [A.blob.slice(e.at, e.at + e.pack)];
  const k = await keyOf(pw, e.crypt), out = [];
  let iv = e.crypt.iv || k.iv;
  for (let at = 0; at < e.pack; at += CHUNK) { const b = bytes(e.at + at, e.at + Math.min(at + CHUNK, e.pack)); out.push(new Blob([await decrypt(k.aes, iv, b)])); iv = b.slice(-16); }
  return out;
}
/* RAR5: the packed bytes without what the encryption added to fill its last block. Going past a file in a solid archive, libarchive takes 7 bytes
   and more of that for another block and gives up. A block says how long it is and whether it is the last: flags, a checksum, 1 to 3 bytes of length. */
function trimmed(data) {
  let at = 0, from = 0, w = new Uint8Array(0);
  for (;;) {
    if (at < from || at + 5 > from + w.length) { from = at; w = new Uint8Array(files.readAsArrayBuffer(data.slice(at, at + 65536))); if (w.length < 3) return data; }
    const p = at - from, n = (w[p] >> 3 & 3) + 1, size = w[p + 2] | (n > 1 ? w[p + 3] << 8 : 0) | (n > 2 ? w[p + 4] << 16 : 0);
    at += 2 + n + size;
    if (w[p] & 64 || at >= data.size) return data.slice(0, at);
  }
}
const asFile = parts => new Blob(parts, { type: 'application/octet-stream' });
/* "solid": packed as one stream, so what goes before the file has to be unpacked first. An entry that is only stored is no part of it.
   Answers the files of that stream up to e. */
function chainOf(e) {
  const chain = [e];
  for (let k = A.files.indexOf(e); chain[chain.length - 1].solid;) { do k--; while (k >= 0 && (!A.files[k].method || !A.files[k].pack)); if (k < 0) break; chain.push(A.files[k]); }
  return chain.reverse();
}
/* the entry whose password opens e: itself, or, when only what goes before it in a "solid" archive is locked, the last one of that. Or none */
const lockOf = e => e.crypt ? e : e.method && e.solid && chainOf(e).reverse().find(x => x.crypt) || null;
/* RAR 2 and older packed in another way. */
const old = e => !A.v5 && e.method && e.version < 29;
async function take(i, mark, not = [], trial) {
  const e = target(A.files[i]);
  if (e.size > ENTRY_MAX) fail('toobig');
  if (e.size === 0) return { blob: asFile([]) };
  if (e.crypt && !e.crypt.ok) fail('encrypt method');      // before anything else that is wrong with it: no password helps
  ready(e);
  const chain = e.method ? chainOf(e) : [e], lock = lockOf(e);
  if (e.method && chain.some(x => x.method > 5 || x.version > (A.v5 ? 0 : 36) || old(x) || A.v5 && x.size == null)) fail('arc method');          // libarchive has to be told how much will come out
  const words = lock ? (await wordsFor(lock, trial)).filter(pw => !not.includes(pw)) : [null];
  if (!words.length) fail('password unsure');              // another file was opened meanwhile, and nothing is left to try
  /* the packed bytes of a file of the chain. Those before it can have another password: one that is known, or else this one */
  const open2 = async (x, pw) => {
    let all = [pw];
    if (x.crypt && x !== lock) try { all = await wordsFor(x); } catch (err) { if (err.message !== 'password needed') throw err; }
    return asFile(await open1(x, all.includes(pw) ? pw : all[0]));
  };
  if (e.method && A.v5) {
    budgetOf(chain); const data = [];
    for (const x of chain) { const d = await open2(x, words[0]); data.push(x !== e && x.crypt ? trimmed(d) : d); }
    return { mini: asFile(mini5(chain, data)), pw: words[0], more: words.length > 1 };
  }
  for (let k = 0; ; k++) {
    const pw = words[k];
    try {
      if (e.method) return await unpack(i, e, chain, k ? null : mark, pw, x => open2(x, pw));      // the first try has used up the mark
      const data = await open2(e, pw); if (data.size < e.size) fail('arc damaged');
      return await check(i, e.size == null ? data : asFile([data.slice(0, e.size)]), false, pw);
    } catch (err) { if (k + 1 >= words.length || !/^password/.test(err.message)) throw err; }
  }
}
/* How much may come out of these files in all. What goes before a file in a "solid" archive costs time and is not shown, and a few bytes of a hostile
   archive can declare any number of files of any size. So: what two of the largest files we open would take, or 64 times the packed bytes, whichever
   is more. Films and photos hardly shrink, programs and texts 2 to 20 times: a real archive goes beyond 64 only with more than 600 MB of almost nothing. */
function budgetOf(chain) {
  let packed = 0, size = 0; for (const x of chain) { packed += x.pack; size += x.size || 0; }
  const budget = Math.max(2 * ENTRY_MAX, 64 * packed); if (size > budget) fail('toobig');
  return budget - size;                                   // for the files that do not say how large they are
}
/* What RAR4 packed. bytesOf: gives the packed bytes of a file of the chain */
async function unpack(i, e, chain, mark, pw, bytesOf) {
  if (!self.rarUnpacker) importScripts('rarunpack.js');
  const after = mark ? chain.findIndex(x => x.at === mark.at) + 1 : 0, going = after > 0 && after < chain.length, rest = going ? chain.slice(after) : chain;
  let spare = budgetOf(rest);
  const unpacker = self.rarUnpacker(going ? mark.state : null), parts = [], room = new Uint8Array(Math.min(e.size == null ? CHUNK : e.size, CHUNK)); let used = 0;
  const out = b => {                                      // collected: a filter can give out a few bytes at a time
    if (used + b.length > room.length) { parts.push(new Blob([room.subarray(0, used)])); used = 0; }
    if (b.length > room.length) parts.push(new Blob([b])); else { room.set(b, used); used += b.length; }
  };
  try {
    let total = 0; for (const x of rest) total += x.size || 0;
    for (const x of rest) {
      const came = unpacker.file(await bytesOf(x), x.size, { solid: going || x !== chain[0], max: Math.min(ENTRY_MAX, spare), total, out: x === e ? out : null });
      total -= x.size || 0; if (x.size == null) spare -= came;
    }
  } catch (err) {
    if (!/^arc (damaged|method)$/.test(err.message)) throw err;
    return check(i, null, err.message === 'arc method', pw);
  }
  parts.push(room.subarray(0, used));
  const r = await check(i, asFile(parts), false, pw), next = A.files.slice(A.files.indexOf(e) + 1).find(x => x.method && x.pack);
  const state = next && next.solid ? unpacker.state() : null;
  return state ? { ...r, mark: { at: e.at, state } } : r;
}
function sums(blob, withCrc, withBlake) {
  let crc = -1; const b2 = withBlake ? blake2sp(blob.size) : null;
  for (let at = 0; at < blob.size; at += CHUNK) { const b = new Uint8Array(files.readAsArrayBuffer(blob.slice(at, at + CHUNK))); if (b2) b2.step(b); if (withCrc) crc = crcStep(crc, b); }
  return { crc: ~crc >>> 0, blake: b2 && b2.end() };
}
/* Is this the file that was packed? No blob: libarchive could not unpack it. */
async function check(i, blob, unable, pw) {
  const e = target(A.files[i]), lock = lockOf(e), k = e.crypt ? await keyOf(pw, e.crypt) : null;
  let good = !!blob && (e.size == null || blob.size === e.size);
  if (good) {
    const sum = sums(blob, e.crc != null, e.blake);
    const keyed = async b => e.crypt && e.crypt.keyed ? new Uint8Array(await subtle.sign('HMAC', k.mac, b)) : null;
    if (e.crc != null) {
      const own = Uint8Array.from(le32(sum.crc)), m = await keyed(own);
      if (m) { own.fill(0); m.forEach((x, n) => { own[n & 3] ^= x; }); }
      good = equal(own, Uint8Array.from(le32(e.crc)));
    }
    if (e.blake) good = good && equal(await keyed(sum.blake) || sum.blake, e.blake);
  }
  if (!good) {
    /* What a wrong password makes of a packed file can look like anything, now and then even like a whole file: it is the file's fault only
       when the password is known to be right, and that it opened another file does not make it known, whatever the salt. */
    if (lock && !(lock.crypt.check || A.lock || A.fits.has(fit(pw, lock)))) fail(e.method ? 'password unable' : 'password unsure');
    fail(unable ? 'arc method' : 'arc damaged');
  }
  if (lock && (e.crc != null || e.blake)) proved(pw, lock);
  return { blob, fits: [...A.fits] };
}

/* The same for a file that libarchive took out of an archive which cannot be read here to its end. What was read until then tells about it: the
   entry of that name, or, when the names are not read alike, any of that size. An entry without a checksum tells nothing, but it does not
   keep the others from telling. */
const plainPath = p => p.split('/').filter(Boolean).join('/');
async function whole(blob, path) {
  const open = A.files.filter(e => e.link == null && !e.crypt), fits = e => e.size == null || e.size === blob.size;
  const named = open.filter(e => plainPath(e.path) === plainPath(path || '')), same = named.length ? named : open.filter(fits), tell = same.filter(e => e.crc != null || e.blake);
  if (!tell.length) return null;
  const sum = sums(blob, tell.some(e => e.crc != null), tell.some(e => e.blake));
  if (tell.some(e => fits(e) && !e.split && (e.crc == null || e.crc === sum.crc) && (!e.blake || equal(e.blake, sum.blake)))) return null;
  if (tell.length < same.length) return null;            // it may be the one that tells nothing
  // of packed RAR4 files larger than its window of 4 MB libarchive gives out some bytes wrongly: then it is not the archive that is damaged
  return fail(same.every(e => e.split) ? 'arc split' : same.some(e => old(e) || !A.v5 && e.method && blob.size > 0x400000) ? 'arc method' : 'arc damaged');
}

const CODES = /^(password (wrong|unsure|unable|needed|other)|encrypt method|arc (method|damaged|split)|multivol|toobig)$/;
const OPS = { look: m => look(m.blob, m.heads, m.fits), open: m => open(m.password, m.i, m.sure, m.by), take: m => take(m.i, m.mark, m.not, m.trial), check: m => check(m.i, m.blob, m.unable, m.pw), whole: m => whole(m.blob, m.path) };
let line = Promise.resolve();                         // one question at a time, in the order they came
self.onmessage = ev => { line = line.then(() => answer(ev.data)); };
async function answer(m) {
  try {
    const ok = await OPS[m.op](m), s = ok && ok.mark && ok.mark.state;
    self.postMessage({ id: m.id, ok }, s ? [s.win.buffer, ...(s.u8 ? [s.u8.buffer] : [])] : []);          // these are large, and are of no more use here
  }
  catch (e) { const t = String(e && e.message); self.postMessage({ id: m.id, error: CODES.test(t) ? t : /alloc|memory|NotReadable/i.test(e && e.name + t) ? 'toobig' : 'arc damaged' }); }
}
