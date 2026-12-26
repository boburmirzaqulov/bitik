'use strict';
/* Writes the archives that tests/web/archive-password.test.js opens: RAR5, RAR4 (the format of RAR 3 and 4) and ZIP, with and without a
   password, whole and broken on purpose. There is no free program that writes RAR, so the containers are put together here. The
   cryptography is node's own (OpenSSL), not the browser's, and what this file writes was opened with UnRAR and 7-Zip when it was made
   (npm: node-unrar-js, 7z-wasm; `node tests/lib/archives.js <folder>` writes a set to try, password "password"). Files made by the real WinRAR are in tests/fixtures/rar/.

   An entry: { name, data, pw, … }. A compressed one brings its packed bytes (`packed`) and its RAR method; `data` is then what
   comes out (or `size` and `crc`, where that is not at hand). `spoil(bytes)` changes the stored bytes after they were encrypted. */
const crypto = require('crypto');
const zlib = require('zlib');

const crc32 = b => zlib.crc32 ? zlib.crc32(b) >>> 0 : (() => { let c = ~0; for (const x of b) { c ^= x; for (let k = 0; k < 8; k++) c = c & 1 ? (c >>> 1) ^ 0xEDB88320 : c >>> 1; } return ~c >>> 0; })();
const u16 = n => { const b = Buffer.alloc(2); b.writeUInt16LE(n); return b; };
const u32 = n => { const b = Buffer.alloc(4); b.writeUInt32LE(n >>> 0); return b; };
const vint = n => { const out = []; do { const low = n % 128; n = Math.floor(n / 128); out.push(n ? low | 128 : low); } while (n); return Buffer.from(out); };
const pad16 = b => Buffer.concat([b, Buffer.alloc((16 - b.length % 16) % 16)]);
const aes = (name, key, iv, data) => { const c = crypto.createCipheriv(name, key, iv); c.setAutoPadding(false); return Buffer.concat([c.update(pad16(data)), c.final()]); };
const same = b => b;
/* the "random" bytes of a sample are the same in every run */
const seeded = (tag, n) => crypto.createHash('sha256').update('bitik ' + tag).digest().subarray(0, n);

/* ---------- RAR5: https://www.rarlab.com/technote.htm ---------- */
const cache5 = new Map();
function keys5(pw, salt, lg2) {
  const id = [pw, salt.toString('hex'), lg2].join();
  if (!cache5.has(id)) {
    const n = 2 ** lg2, d = add => crypto.pbkdf2Sync(Buffer.from(pw, 'utf8'), salt, n + add, 32, 'sha256');
    const long = d(32), check = Buffer.alloc(8); long.forEach((x, i) => { check[i % 8] ^= x; });
    cache5.set(id, { key: d(0), mac: d(16), check: Buffer.concat([check, crypto.createHash('sha256').update(check).digest().subarray(0, 4)]) });
  }
  return cache5.get(id);
}
const mac5 = (mac, crc) => { let r = 0; crypto.createHmac('sha256', mac).update(u32(crc)).digest().forEach((x, i) => { r ^= x << (i % 4 * 8); }); return r >>> 0; };
function block5(type, flags, body, extra = Buffer.alloc(0), size = 0) {
  const inner = Buffer.concat([vint(type), vint(flags | (extra.length ? 1 : 0) | (size ? 2 : 0)), ...(extra.length ? [vint(extra.length)] : []), ...(size ? [vint(size)] : []), body, extra]);
  const h = Buffer.concat([vint(inner.length), inner]);
  return Buffer.concat([u32(crc32(h)), h]);
}
const record5 = (type, body) => { const b = Buffer.concat([vint(type), body]); return Buffer.concat([vint(b.length), b]); };
/* opts: headerPw, lg2, volume, volumeNo, solid, claim (another KDF count in the header than the one used), check: false */
function rar5(entries, opts = {}) {
  const out = [Buffer.from('526172211a070100', 'hex')], lg2 = opts.lg2 || 15;
  let hk = null, n = 0;
  if (opts.headerPw != null) {
    const salt = seeded('header salt', 16); hk = keys5(opts.headerPw, salt, lg2);
    out.push(block5(4, 0, Buffer.concat([vint(0), vint(opts.check === false ? 0 : 1), Buffer.from([opts.claim || lg2]), salt, ...(opts.check === false ? [] : [hk.check])])));
  }
  const put = h => { if (!hk) return out.push(h); const iv = seeded('header iv ' + n++, 16); out.push(iv, aes('aes-256-cbc', hk.key, iv, h)); };
  put(block5(1, 0, Buffer.concat([vint((opts.volume ? 1 : 0) | (opts.volumeNo ? 2 : 0) | (opts.solid ? 4 : 0)), ...(opts.volumeNo ? [vint(opts.volumeNo)] : [])])));
  entries.forEach((e, i) => {
    const data = Buffer.from(e.data || ''), size = e.size == null ? data.length : e.size, records = [];
    let packed = Buffer.from(e.packed || data), crc = e.crc == null ? crc32(data) : e.crc;
    if (e.pw != null) {
      const salt = seeded('salt ' + (e.salt || ''), 16), iv = seeded('iv ' + i, 16), l = e.lg2 || lg2, k = keys5(e.pw, salt, l);
      packed = aes('aes-256-cbc', k.key, iv, packed);
      if (e.mac !== false) crc = mac5(k.mac, crc);
      const check = Buffer.from(k.check); if (e.check === 'broken') check[9] ^= 1;
      records.push(record5(1, Buffer.concat([vint(0), vint((e.check === false ? 0 : 1) | (e.mac === false ? 0 : 2)), Buffer.from([e.claim || l]), salt, iv, ...(e.check === false ? [] : [check])])));
    }
    if (e.blake) records.push(record5(2, Buffer.concat([vint(0), Buffer.from(e.blake, 'hex')])));          // instead of the CRC, as WinRAR does it
    if (e.old) records.push(record5(4, Buffer.concat([vint(0), vint(e.old)])));
    if (e.link) records.push(record5(5, Buffer.concat([vint(e.link[0]), vint(0), vint(Buffer.byteLength(e.link[1])), Buffer.from(e.link[1])])));
    packed = (e.spoil || same)(packed);
    const name = Buffer.from(e.name, 'utf8');
    put(block5(e.service ? 3 : 2, (e.splitBefore ? 8 : 0) | (e.splitAfter ? 16 : 0), Buffer.concat([
      vint((e.dir ? 1 : 0) | 2 | (e.blake || e.noCrc ? 0 : 4) | (e.unsized ? 8 : 0)), vint(e.unsized ? 0 : size), vint(0o100644), u32(1767225600), ...(e.blake || e.noCrc ? [] : [u32(crc)]),
      vint((e.version || 0) | (e.solid ? 64 : 0) | ((e.method || 0) << 7) | ((e.dict || 0) << 10)), vint(1), vint(name.length), name]), Buffer.concat(records), e.packSize || packed.length));
    out.push(packed);
  });
  if (!opts.noEnd) put(block5(5, 0, vint(0)));
  return Buffer.concat(out);
}

/* ---------- RAR4 (RAR 2.9 to 4.x) ---------- */
const cache4 = new Map();
function keys4(pw, salt) {
  if (pw.length > 28) throw new Error('RAR 3 derives the key of a longer password in a way of its own, which this writer does not know');
  const id = pw + salt.toString('hex');
  if (!cache4.has(id)) {
    const seed = Buffer.concat([Buffer.from(pw, 'utf16le'), salt]), h = crypto.createHash('sha1'), iv = Buffer.alloc(16);
    for (let i = 0; i < 0x40000; i++) { h.update(seed); h.update(Buffer.from([i & 255, i >> 8 & 255, i >> 16])); if (i % 0x4000 === 0) iv[i / 0x4000] = h.copy().digest()[19]; }
    cache4.set(id, { key: h.digest().subarray(0, 16).swap32(), iv });
  }
  return cache4.get(id);
}
function block4(type, flags, body, size) {
  const h = Buffer.concat([Buffer.from([type]), u16(flags | (size != null ? 0x8000 : 0)), u16(7 + body.length), body]);
  return Buffer.concat([u16(crc32(h) & 0xffff), h]);
}
/* opts: headerPw, volume, later (not its first part), solid */
function rar4(entries, opts = {}) {
  const out = [Buffer.from('526172211a0700', 'hex')];
  let n = 0;
  const put = h => {
    if (opts.headerPw == null) return out.push(h);
    const salt = seeded('header salt ' + (opts.salts ? n++ : ''), 8), k = keys4(opts.headerPw, salt); out.push(salt, aes('aes-128-cbc', k.key, k.iv, h));
  };
  out.push(block4(0x73, (opts.volume ? opts.later ? 0x11 : 0x101 : 0) | (opts.solid ? 8 : 0) | (opts.headerPw != null ? 0x80 : 0), Buffer.alloc(6)));
  entries.forEach((e, i) => {
    const data = Buffer.from(e.data || ''), size = e.size == null ? data.length : e.size, salt = seeded('salt ' + (e.salt || ''), 8);
    let packed = Buffer.from(e.packed || data);
    if (e.pw != null) { const k = keys4(e.pw, salt); packed = aes('aes-128-cbc', k.key, k.iv, packed); }
    packed = (e.spoil || same)(packed);
    const name = Buffer.isBuffer(e.name) ? e.name : Buffer.from(e.name, 'latin1'), pack = e.packSize || packed.length;
    put(block4(0x74, (e.splitBefore ? 1 : 0) | (e.splitAfter ? 2 : 0) | (e.pw != null ? 0x404 : 0) | (e.solid ? 0x10 : 0) | (e.dir ? 0xe0 : (e.dict || 0) << 5) | (e.unicode ? 0x200 : 0), Buffer.concat([
      u32(pack), u32(size), Buffer.from([3]), u32(crc32(data)), u32((2026 - 1980) << 25 | 1 << 21 | 1 << 16 | 12 << 11), Buffer.from([e.version || 29, 0x30 + (e.method || 0)]), u16(name.length), u32(0o100644), name,
      ...(e.pw != null ? [salt] : [])]), pack));
    out.push(packed);
  });
  put(block4(0x7b, 0x4000, Buffer.alloc(0)));
  return Buffer.concat(out);
}
/* What RAR 3 and 4 pack a file into ("LZ", no filters), as far as a test needs it: seeded literals first, then copies from up to `far` bytes
   back, `size` bytes in all. It is not a compressor: it makes up the packed stream and what has to come out of it side by side.
   The codes of a table differ by one bit at most, and none is left unused: libarchive refuses a table with a gap.
   before: in a "solid" archive, what came out of the files before this one: copies come from there too. keeps: the file ends saying that the next one
   goes on with its tables, which then is written with `kept`. */
function lz4(size, far, tag = 'lz', { before = Buffer.alloc(0), kept, keeps } = {}) {
  const LEN = [], DIST = [];                              // [first value, extra bits]
  for (let i = 0, base = 0; i < 28; i++) { const bits = i < 8 ? 0 : (i >> 2) - 1; LEN.push([base, bits]); base += 1 << bits; }
  for (let i = 0, base = 0; i < 60; i++) { const bits = i < 4 ? 0 : i < 36 ? (i >> 1) - 1 : i < 48 ? 16 : 18; DIST.push([base, bits]); base += 1 << bits; }
  const out = []; let acc = 0, held = 0;
  const put = (value, bits) => { for (let k = bits - 1; k >= 0; k--) { acc = acc << 1 | value >>> k & 1; if (++held === 8) { out.push(acc); acc = held = 0; } } };
  const spare = n => 2 ** Math.ceil(Math.log2(n)) - n, sym = (n, i) => i < spare(n) ? put(i, Math.ceil(Math.log2(n)) - 1) : put(i + spare(n), Math.ceil(Math.log2(n)));          // symbol i of n
  const code = (table, value) => { let i = table.length - 1; while (table[i][0] > value) i--; return i; };
  const used = [4, 5, 6, 8, 9];                           // the lengths of the codes below, which are written in a code of their own
  if (!kept) {
    put(0, 2);                                            // LZ, with tables of its own
    for (let i = 0; i < 20; i++) put(used.includes(i) ? i < 8 ? 2 : 3 : 0, 4);
    for (const n of [299, 60, 17, 28]) for (let i = 0; i < n; i++) sym(5, used.indexOf(Math.ceil(Math.log2(n)) - (i < spare(n) ? 1 : 0)));
  }
  const start = before.length, data = Buffer.concat([before, Buffer.alloc(size)]), noise = crypto.createHash('shake256', { outputLength: 1024 + Math.ceil(size / 200) * 8 }).update('bitik ' + tag).digest();
  let at = start, from = 1024;
  for (; at < 1024; at++) { data[at] = noise[at]; sym(299, noise[at]); }
  while (at < data.length) {
    const back = 1 + noise.readUInt32LE(from) % Math.min(at, far), more = (back >= 0x2000) + (back >= 0x40000); from += 4;
    const n = Math.min(200, data.length - at), l = n - 3 - more, d = back - 1;
    if (l < 0) { data[at] = 65; sym(299, 65); at++; continue; }
    const i = code(LEN, l), k = code(DIST, d), [base, bits] = DIST[k], rest = d - base;
    sym(299, 271 + i); put(l - LEN[i][0], LEN[i][1]); sym(60, k);
    if (k > 9) { put(rest >>> 4, bits - 4); sym(17, rest & 15); } else put(rest, bits);
    for (let j = 0; j < n; j++, at++) data[at] = data[at - back];
  }
  sym(299, 256); put(keeps ? 0 : 1, 2); put(0, 7);          // the end of the file, and what fills the last byte
  return { data: data.subarray(start), packed: Buffer.from(out) };
}
/* The same for RAR5: copies from up to `far` bytes back, also with the four distances and the length that were used last. A block for every `block` bytes;
   only the first of them has tables, and with `kept` none has: the file goes on with those of the file before it in a "solid" archive.
   head: what the file begins with, written byte by byte; noise when it is not given.
   last, lastLen: those of the file before in a "solid" archive, as they are in what this answers. filters: { at, size, kind, channels }, in the order of `at`. The data that is answered is what is there before them. */
function lz5(size, far, tag = 'lz', { before = Buffer.alloc(0), kept, filters = [], block = 0x20000, head, last = [0, 0, 0, 0], lastLen = 0 } = {}) {
  const packed = []; let out = [], acc = 0, held = 0;
  const put = (value, bits) => { for (let k = bits - 1; k >= 0; k--) { acc = acc << 1 | Math.floor(value / 2 ** k) & 1; if (++held === 8) { out.push(acc); acc = held = 0; } } };
  const spare = n => 2 ** Math.ceil(Math.log2(n)) - n, sym = (n, i) => i < spare(n) ? put(i, Math.ceil(Math.log2(n)) - 1) : put(i + spare(n), Math.ceil(Math.log2(n)));
  const end = last => {
    const used = held || 8; if (held) put(0, 8 - held);
    const n = out.length, bytes = n < 256 ? 1 : n < 65536 ? 2 : 3, flags = used - 1 | bytes - 1 << 3 | (last ? 64 : 0) | (packed.length || kept ? 0 : 128);
    packed.push(Buffer.from([flags, (0x5A ^ flags ^ n ^ n >> 8 ^ n >> 16) & 255, n & 255, n >> 8 & 255, n >> 16].slice(0, 2 + bytes)), Buffer.from(out)); out = [];
  };
  if (!kept) {                                            // the lengths of the codes below, which are written in a code of their own
    for (let i = 0; i < 20; i++) put({ 3: 2, 4: 2, 5: 3, 0: 4, 1: 4, 6: 4, 8: 4, 9: 4 }[i] || 0, 4);
    const own = new Map([[3, [0, 2]], [4, [1, 2]], [5, [4, 3]], [0, [10, 4]], [1, [11, 4]], [6, [12, 4]], [8, [13, 4]], [9, [14, 4]]]);
    for (const n of [306, 64, 16, 44]) for (let i = 0; i < n; i++) put(...own.get(Math.ceil(Math.log2(n)) - (i < spare(n) ? 1 : 0)));
  }
  const start = before.length, data = Buffer.concat([before, Buffer.alloc(size)]), noise = crypto.createHash('shake256', { outputLength: 1024 + Math.ceil(size / 200 + 8) * 8 }).update('bitik ' + tag).digest();
  const length = v => { v -= 2; if (v < 8) return [v, 0, 0]; let b = 1; while (v >= 8 << b) b++; return [4 * (b + 1) + (v >> b) - 4, v & (1 << b) - 1, b]; };
  const number = v => { const n = v < 256 ? 1 : v < 65536 ? 2 : v < 2 ** 24 ? 3 : 4; put(n - 1, 2); for (let k = 0; k < n; k++) put(v >>> 8 * k & 255, 8); };
  const first = head || noise.subarray(start, 1024), todo = filters.slice(); last = last.slice(); let at = start, from = 1024, blockAt = at;
  const literal = v => { data[at++] = v; sym(306, v); };
  while (at < data.length) {
    if (at - blockAt >= block) { end(false); blockAt = at; }
    while (todo.length && todo[0].at <= at - start + 4096) { const f = todo.shift(); sym(306, 256); number(f.at - (at - start)); number(f.size); put(f.kind, 3); if (!f.kind) put(f.channels - 1, 5); }
    if (at - start < first.length) { literal(first[at - start]); continue; }
    const pick = noise[from + 4] & 15, r = noise.readUInt32LE(from), n = Math.min(noise[from + 5] ? 200 : 4096, data.length - at); from += 8;
    let back = 1 + r % Math.min(at, far), len = n; const old = pick < 4 && last[pick] && last[pick] <= Math.min(at, far);
    if (pick === 5 && lastLen && lastLen <= n && last[0]) { sym(306, 257); back = last[0]; len = lastLen; }
    else if (old && n > 1) { sym(306, 258 + pick); back = last[pick]; last.splice(pick, 1); last.unshift(back); const [s, v, b] = length(n); sym(44, s); put(v, b); }
    else {
      const more = (back > 0x100) + (back > 0x2000) + (back > 0x40000); if (n - more < 2) { literal(65); continue; }
      const [s, v, b] = length(n - more); sym(306, 262 + s); put(v, b);
      const d = back - 1; if (d < 4) sym(64, d); else { const k = Math.floor(Math.log2(d)) - 1, rest = d - (2 + (Math.floor(d / 2 ** k) & 1)) * 2 ** k; sym(64, 2 * k + 2 + (Math.floor(d / 2 ** k) & 1)); if (k < 4) put(rest, k); else { put(Math.floor(rest / 16), k - 4); sym(16, rest & 15); } }
      last.pop(); last.unshift(back);
    }
    lastLen = len; for (let j = 0; j < len; j++, at++) data[at] = data[at - back];
  }
  end(true);
  return { data: data.subarray(start), packed: Buffer.concat(packed), last, lastLen };
}
/* A name in the packed UTF-16 of RAR 3 beside its form in a code page. Only the opcode that spells out both bytes is used. */
function name4(name, plain) {
  const w = Buffer.from(name, 'utf16le'), out = [0];
  for (let i = 0; i < name.length; i += 4) { const part = [...w.subarray(i * 2, i * 2 + 8)], n = part.length / 2; let f = 0; for (let k = 0; k < n; k++) f |= 2 << (6 - 2 * k); out.push(f, ...part); }
  return Buffer.concat([plain, Buffer.from([0]), Buffer.from(out)]);
}

/* ---------- ZIP: ZipCrypto (PKWARE's own) and AES-256 (WinZip's AE-2), stored entries ---------- */
function zipCrypto(data, pw, check) {
  const T = new Uint32Array(256).map((_, n) => { for (let k = 0; k < 8; k++) n = n & 1 ? (n >>> 1) ^ 0xEDB88320 : n >>> 1; return n >>> 0; });
  const k = [0x12345678, 0x23456789, 0x34567890], step = (c, b) => (c >>> 8) ^ T[(c ^ b) & 255];
  const feed = b => { k[0] = step(k[0], b); k[1] = (Math.imul((k[1] + (k[0] & 255)) >>> 0, 134775813) + 1) >>> 0; k[2] = step(k[2], k[1] >>> 24); };
  for (const b of Buffer.from(pw)) feed(b);
  const head = Buffer.from(seeded('zip', 12)); head[11] = check;
  return Buffer.from([...head, ...data].map(b => { const t = (k[2] | 2) & 0xffff, x = b ^ (Math.imul(t, t ^ 1) >>> 8 & 255); feed(b); return x; }));
}
function zipAes(data, pw) {
  const salt = seeded('zip', 16), d = crypto.pbkdf2Sync(pw, salt, 1000, 66, 'sha1'), n = Math.ceil(data.length / 16), ctr = Buffer.alloc(n * 16);
  for (let i = 0; i < n; i++) ctr.writeUInt32LE(i + 1, i * 16);
  const stream = n ? aes('aes-256-ecb', d.subarray(0, 32), null, ctr) : ctr, enc = Buffer.from(data.map((x, i) => x ^ stream[i]));
  return Buffer.concat([salt, d.subarray(64), enc, crypto.createHmac('sha1', d.subarray(32, 64)).update(enc).digest().subarray(0, 10)]);
}
/* an entry's enc: 'zipcrypto', 'aes' or nothing. deflate: packed. ae: 1 for AES with a checksum beside the code. stream: sizes and checksum follow the
   file, as macOS and everything that writes into a pipe has them. dirCrc, localCrc: another checksum in the directory, in front of the file.
   said: the length it gives, true or not. ownExtra: an extra field in front of the file alone.
   opts: before: bytes in front of the archive; big: ZIP64, every number where that puts it */
function zip(entries, opts = {}) {
  const files = [], dir = [], u64 = n => Buffer.concat([u32(n % 2 ** 32), u32(n / 2 ** 32)]); let at = 0;
  for (const e of entries) {
    const data = Buffer.from(e.data || ''), said = e.said == null ? data.length : e.said, name = Buffer.from(e.name), crc = crc32(data), isAes = e.enc === 'aes', packed = e.deflate ? zlib.deflateRawSync(data) : data, m = e.deflate ? 8 : 0, time = 12 << 11;
    const body = (e.spoil || same)(isAes ? zipAes(packed, e.pw) : e.enc ? zipCrypto(packed, e.pw, e.stream ? time >> 8 : crc >>> 24) : packed);
    const extra = isAes ? Buffer.from([1, 0x99, 7, 0, e.ae || 2, 0, 65, 69, 3, m, 0]) : Buffer.alloc(0), inFront = Buffer.concat([extra, e.ownExtra || Buffer.alloc(0)]), own = isAes && e.ae !== 1 ? 0 : crc;
    const head = (sum, pack, size, x) => Buffer.concat([u16(isAes ? 51 : opts.big ? 45 : 20), u16((e.enc ? 1 : 0) | (e.stream ? 8 : 0) | (Buffer.isBuffer(e.name) ? 0 : 0x800)), u16(isAes ? 99 : m), u16(time), u16((2026 - 1980) << 9 | 1 << 5 | 1), u32(sum), u32(pack), u32(size), u16(name.length), u16(x.length)]);
    const front = e.stream ? head(0, 0, 0, inFront) : head(e.localCrc == null ? own : e.localCrc, body.length, said, inFront), after = e.stream ? Buffer.concat([u32(0x08074b50), u32(own), u32(body.length), u32(said)]) : Buffer.alloc(0);
    const far = opts.big ? Buffer.concat([u16(1), u16(24), u64(said), u64(body.length), u64(at), extra]) : extra, sum = e.dirCrc == null ? own : e.dirCrc;
    files.push(u32(0x04034b50), front, name, inFront, body, after);
    dir.push(u32(0x02014b50), u16(0x314), opts.big ? head(sum, 0xffffffff, 0xffffffff, far) : head(sum, body.length, said, extra), Buffer.alloc(6), u32(0), u32(opts.big ? 0xffffffff : at), name, far);
    at += 4 + front.length + name.length + inFront.length + body.length + after.length;
  }
  const d = Buffer.concat(dir), n = entries.length;
  const big = opts.big ? [u32(0x06064b50), u64(44), u16(45), u16(45), u32(0), u32(0), u64(n), u64(n), u64(d.length), u64(at), u32(0x07064b50), u32(0), u64(at + d.length), u32(1)] : [];
  return Buffer.concat([opts.before || Buffer.alloc(0), ...files, d, ...big, u32(0x06054b50), Buffer.alloc(4), u16(opts.big ? 0xffff : n), u16(opts.big ? 0xffff : n), u32(opts.big ? 0xffffffff : d.length), u32(opts.big ? 0xffffffff : at), u16(0)]);
}

/* ---------- 7z: all files in one stream, as 7-Zip does it. coder: its id and properties, with `pack` for the stream (none: only stored) ---------- */
function sevenZip(entries, { coder = [0x01, 0x00], pack = same, spoil = same } = {}) {
  const num = n => n < 128 ? [n] : n < 16384 ? [128 | n >> 8, n & 255] : [255, ...u32(n), ...u32(n / 2 ** 32)];
  const datas = entries.map(e => Buffer.from(e.data)), all = Buffer.concat(datas), packed = spoil(Buffer.from(pack(all)));
  const names = Buffer.concat(entries.map(e => Buffer.from(e.name + '\0', 'utf16le')));
  const head = Buffer.from([1, 4, 6, 0, 1, 9, ...num(packed.length), 0, 7, 11, 1, 0, 1, ...coder, 12, ...num(all.length), 0,
    8, 13, ...num(datas.length), ...(datas.length > 1 ? [9, ...datas.slice(0, -1).flatMap(d => num(d.length))] : []), 10, 1, ...datas.flatMap(d => [...u32(crc32(d))]), 0, 0,
    5, ...num(datas.length), 17, ...num(names.length + 1), 0, ...names, 0, 0]);
  const start = Buffer.concat([u32(packed.length), u32(0), u32(head.length), u32(0), u32(crc32(head))]);
  return Buffer.concat([Buffer.from('377abcaf271c0004', 'hex'), u32(crc32(start)), start, packed, head]);
}
/* tar (ustar): it has a checksum of each header and none of what is in a file */
function tar(entries) {
  return Buffer.concat([...entries.flatMap(e => {
    const data = Buffer.from(e.data || ''), h = Buffer.alloc(512), oct = (n, at, len) => h.write(n.toString(8).padStart(len - 1, '0'), at);
    h.write(e.name, 0); oct(0o644, 100, 8); oct(0, 108, 8); oct(0, 116, 8); oct(data.length, 124, 12); oct(1767225600, 136, 12); h.write('        0', 148); h.write('ustar\0' + '00', 257); if (e.dir) h[156] = 53; if (e.link) { h[156] = 50; h.write(e.link, 157); }
    oct(h.reduce((x, y) => x + y, 0), 148, 7); h[155] = 32;
    return [h, (e.spoil || same)(data), Buffer.alloc((512 - data.length % 512) % 512)];
  }), Buffer.alloc(1024)]);
}

module.exports = { rar5, rar4, lz4, lz5, name4, zip, sevenZip, tar, keys4, crc32 };

if (require.main === module) {
  const fs = require('fs'), path = require('path'), dir = process.argv[2], pw = 'password';
  if (!dir) { console.error('usage: node tests/lib/archives.js <folder>'); process.exit(1); }
  const set = [{ name: 'salom.txt', data: 'salom dunyo', pw }, { name: 'papka/ikki.txt', data: 'ikkinçi fayl\n'.repeat(400), pw }];
  const write = (n, b) => fs.writeFileSync(path.join(dir, n), b);
  fs.mkdirSync(dir, { recursive: true });
  for (const [n, f] of [['rar5', rar5], ['rar4', rar4]]) { write(n + '-files.rar', f(set)); write(n + '-names.rar', f(set, { headerPw: pw })); }
  for (const enc of ['zipcrypto', 'aes']) write(enc + '.zip', zip(set.map(e => ({ ...e, enc }))));
}
