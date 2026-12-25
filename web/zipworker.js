/* Is a file that came out of a ZIP the one that was packed? JSZip (archives that are not locked) does not compare the checksum unless it
   may unpack everything at once, and libarchive (locked ones) compares it only when it is read past the end of the file, which its wrapper
   does not do: a damaged file would be shown without a word. So the page asks here, about one file, after that has come out.

   In:   { op: 'check', blob, path, file, password }   blob: the archive. path: as the page lists the file. file: what came out,
         or null when it could not be unpacked: then `whole` is false, and the question is what is known of its encryption
         Out: { ok: { whole, locked, weak } }   whole: true (a checksum says so), false (every one that could be its own says no) or null (nothing
         that can be trusted tells: the file is shown as if nobody had asked). locked: it is encrypted; weak: in the old way, where one wrong password
         in 256 looks right, so that "damaged" may as well mean "wrong password"
         { op: 'locked', blob }   Out: { ok: [name, …] } the encrypted files, the smallest first
   An error is { error: true } and nothing else: no name and no password can get into a log. The page starts this worker for each question and
   stops it when the archive leaves the screen.

   What is trusted: the directory at the end of the archive, as every unpacker reads it (it has the checksum also where the file itself is
   followed by it). A checksum of 0 is none: some writers leave the field empty. A file whose checksum is another than in the directory but the one
   in front of the file itself is whole: then it is the directory that is wrong. In AES encryption (WinZip) an authentication code over the
   encrypted bytes takes the place of the checksum (AE-2) or stands beside it (AE-1).
   The archive may be hostile: every length is checked against what is there, and each step through the directory moves forward.
   Format: https://pkware.cachefly.net/webdocs/casestudies/APPNOTE.TXT, https://www.winzip.com/en/support/aes-encryption/ */
'use strict';
const CHUNK = 4 * 1024 * 1024, DIR_MAX = 128 * 1024 * 1024;
const CODES_MAX = 8, LOCALS_MAX = 64, CODES_BYTES = 300 * 1024 * 1024;          // how many entries are looked at behind the directory for one question, see check()
const files = new FileReaderSync();
const bytes = (blob, from, to) => new Uint8Array(files.readAsArrayBuffer(blob.slice(from, to)));
const view = b => new DataView(b.buffer, b.byteOffset, b.byteLength);
const u64 = (v, p) => v.getUint32(p, true) + v.getUint32(p + 4, true) * 4294967296;
const equal = (a, b) => a.length === b.length && a.every((x, i) => x === b[i]);
const decodeName = b => { try { return new TextDecoder('utf-8', { fatal: true }).decode(b); } catch (e) { return new TextDecoder('ibm866').decode(b); } };      // as index.html reads them

/* ---------- checksums ---------- */
const CRC = (() => {
  const t = [new Uint32Array(256), new Uint32Array(256), new Uint32Array(256), new Uint32Array(256)];
  for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? (c >>> 1) ^ 0xEDB88320 : c >>> 1; t[0][n] = c; }
  for (let n = 0; n < 256; n++) for (let k = 1; k < 4; k++) t[k][n] = t[0][t[k - 1][n] & 255] ^ (t[k - 1][n] >>> 8);
  return t;
})();
function crcOf(blob) {
  const [t0, t1, t2, t3] = CRC; let c = -1;
  for (let at = 0; at < blob.size; at += CHUNK) {
    const b = bytes(blob, at, at + CHUNK), n = b.length - 3; let i = 0;
    for (; i < n; i += 4) { c ^= b[i] | b[i + 1] << 8 | b[i + 2] << 16 | b[i + 3] << 24; c = t3[c & 255] ^ t2[c >>> 8 & 255] ^ t1[c >>> 16 & 255] ^ t0[c >>> 24]; }
    for (; i < b.length; i++) c = t0[(c ^ b[i]) & 255] ^ (c >>> 8);
  }
  return ~c >>> 0;
}
/* The browser's own SHA-1 wants everything at once: for a file of 300 MB that is 300 MB more memory. */
class Sha1 {
  constructor() { this.h = Int32Array.of(0x67452301, 0xEFCDAB89, 0x98BADCFE, 0x10325476, 0xC3D2E1F0); this.w = new Int32Array(80); this.rest = new Uint8Array(0); this.n = 0; }
  update(b) {
    this.n += b.length;
    if (this.rest.length) { const j = new Uint8Array(this.rest.length + b.length); j.set(this.rest); j.set(b, this.rest.length); b = j; }
    const w = this.w; let [h0, h1, h2, h3, h4] = this.h, p = 0;
    for (; p + 64 <= b.length; p += 64) {
      for (let i = 0, q = p; i < 16; i++, q += 4) w[i] = b[q] << 24 | b[q + 1] << 16 | b[q + 2] << 8 | b[q + 3];
      for (let i = 16; i < 80; i++) { const x = w[i - 3] ^ w[i - 8] ^ w[i - 14] ^ w[i - 16]; w[i] = x << 1 | x >>> 31; }
      let a = h0, r = h1, c = h2, d = h3, e = h4;
      for (let i = 0; i < 80; i++) {
        const f = i < 20 ? (r & c | ~r & d) + 0x5A827999 : i < 40 ? (r ^ c ^ d) + 0x6ED9EBA1 : i < 60 ? (r & c | r & d | c & d) - 0x70E44324 : (r ^ c ^ d) - 0x359D3E2A;
        const t = (a << 5 | a >>> 27) + f + e + w[i] | 0;
        e = d; d = c; c = r << 30 | r >>> 2; r = a; a = t;
      }
      h0 = h0 + a | 0; h1 = h1 + r | 0; h2 = h2 + c | 0; h3 = h3 + d | 0; h4 = h4 + e | 0;
    }
    this.h.set([h0, h1, h2, h3, h4]); this.rest = b.slice(p);
    return this;
  }
  digest() {
    const at = this.rest.length, bits = this.n * 8, end = new Uint8Array(at < 56 ? 64 - at : 128 - at), v = view(end);
    end[0] = 128; v.setUint32(end.length - 8, bits / 4294967296); v.setUint32(end.length - 4, bits);
    this.update(end);
    const out = new Uint8Array(20); this.h.forEach((x, i) => view(out).setInt32(i * 4, x)); return out;
  }
}

/* ---------- the directory ---------- */
function directory(blob) {
  const at = Math.max(0, blob.size - 65557), tail = bytes(blob, at, blob.size), t = view(tail), out = [];
  let p = tail.length - 22; while (p >= 0 && t.getUint32(p, true) !== 0x06054b50) p--;
  if (p < 0) return out;
  let size = t.getUint32(p + 12, true), from = t.getUint32(p + 16, true), end = at + p;
  if ((size === 0xffffffff || from === 0xffffffff || t.getUint16(p + 10, true) === 0xffff) && p >= 20 && t.getUint32(p - 20, true) === 0x07064b50) {      // ZIP64
    for (const z of [u64(t, p - 12), end - 76]) {          // where it says it is, or right before: something may stand in front of the archive
      const b = z >= 0 && z + 56 <= blob.size ? bytes(blob, z, z + 56) : tail.subarray(0, 0);
      if (b.length === 56 && view(b).getUint32(0, true) === 0x06064b50) { size = u64(view(b), 40); from = u64(view(b), 48); end = z; break; }
    }
  }
  /* What stands in front of the archive (a program that unpacks it) may not be counted in its offsets: the directory ends where its end mark begins. */
  const starts = b => b.length === 4 && view(b).getUint32(0, true) === 0x02014b50, real = end - size;
  if (size > DIR_MAX) return out;
  const shift = real >= 0 && starts(bytes(blob, real, real + 4)) ? real - from : 0, dir = bytes(blob, from + shift, from + shift + size), d = view(dir);
  for (p = 0; p + 46 <= dir.length && d.getUint32(p, true) === 0x02014b50;) {
    const n = d.getUint16(p + 28, true), x = p + 46 + n, more = x + d.getUint16(p + 30, true);
    if (more > dir.length) break;
    const e = { flags: d.getUint16(p + 8, true), method: d.getUint16(p + 10, true), crc: d.getUint32(p + 16, true), pack: d.getUint32(p + 20, true), size: d.getUint32(p + 24, true), at: d.getUint32(p + 42, true), aes: null, name: dir.subarray(p + 46, x) };
    for (let q = x; q + 4 <= more;) {
      const id = d.getUint16(q, true), stop = q + 4 + d.getUint16(q + 2, true); let r = q + 4;
      if (stop > more) break;
      if (id === 1) for (const k of ['size', 'pack', 'at']) if (e[k] === 0xffffffff && r + 8 <= stop) { e[k] = u64(d, r); r += 8; }
      if (id === 0x9901 && stop - r >= 7) e.aes = { version: d.getUint16(r, true), salt: [0, 8, 12, 16][d.getUint8(r + 4)] };
      q = stop;
    }
    e.at += shift; out.push(e);
    p = more + d.getUint16(p + 32, true);
  }
  return out;
}
/* what stands in front of the file itself: its checksum (0 where that follows the file) and where its bytes begin; or null */
function local(blob, e) {
  const b = bytes(blob, e.at, e.at + 30); if (b.length < 30 || view(b).getUint32(0, true) !== 0x04034b50) return null;
  return { crc: view(b).getUint32(14, true), data: e.at + 30 + view(b).getUint16(26, true) + view(b).getUint16(28, true) };
}

/* ---------- one file ---------- */
/* AES: the authentication code. null when the password does not fit this file or its bytes are not all there to be judged. */
async function authentic(blob, e, password) {
  const l = local(blob, e), n = e.aes.salt; if (!l || !n || !password || !self.crypto.subtle || e.pack < n + 12) return null;
  const end = l.data + e.pack - 10, salt = bytes(blob, l.data, l.data + n), code = bytes(blob, end, end + 10); if (code.length < 10) return false;
  const base = await crypto.subtle.importKey('raw', new TextEncoder().encode(password), 'PBKDF2', false, ['deriveBits']);
  const keys = new Uint8Array(await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-1', salt, iterations: 1000 }, base, (n * 4 + 2) * 8));          // to decrypt, for the code, and 2 bytes to try the password on
  if (!equal(keys.subarray(n * 4), bytes(blob, l.data + n, l.data + n + 2))) return null;
  const pad = x => { const b = new Uint8Array(64).fill(x); for (let i = 0; i < n * 2; i++) b[i] ^= keys[n * 2 + i]; return b; };
  const inner = new Sha1().update(pad(0x36));
  for (let at = l.data + n + 2; at < end; at += CHUNK) inner.update(bytes(blob, at, Math.min(at + CHUNK, end)));
  return equal(new Sha1().update(pad(0x5c)).update(inner.digest()).digest().subarray(0, 10), code);
}
async function check({ blob, path, file, password }) {
  const none = { whole: null, locked: false, weak: false }, all = directory(blob);
  if (!file) { const mine = all.filter(e => decodeName(e.name) === path), of = mine.length ? mine : all; return { whole: false, locked: of.some(e => e.flags & 1), weak: of.some(e => e.flags & 1 && !e.aes) }; }
  if (!file.size) return none;
  const same = all.filter(e => e.size === file.size), named = same.filter(e => decodeName(e.name) === path), mine = named.length ? named : same;          // several can have one name, and a name can have been read in another way
  if (!mine.length) return none;
  let crc = null; const sum = () => crc == null ? crc = crcOf(file) : crc;
  const tells = e => e.crc && (!e.aes || e.aes.version === 1);          // has it a checksum that means something?
  const locked = mine.some(e => e.flags & 1), weak = mine.every(e => e.flags & 1 && !e.aes), answer = whole => ({ whole, locked, weak });
  if (same.some(e => tells(e) && e.crc === sum())) return answer(true);          // perhaps of another name: then it is another file of the archive, whole, that has come out
  /* Now the archive itself is read for each entry that could be this file, and in AES all of the file. A hostile directory can name one file
     100 000 times, so each place is looked at once, and no more than so many: with some left out nobody knows, which is no reason to refuse. */
  const places = new Set(); let codes = 0, packed = 0, unknown = false;
  for (const e of mine) {
    const place = e.at + ':' + e.pack; if (places.has(place)) continue;
    if (places.size >= LOCALS_MAX) { unknown = true; break; }
    places.add(place);
    const l = tells(e) && local(blob, e);
    if (l && l.crc && l.crc === sum()) return answer(true);
    if (tells(e)) continue;          // it has a checksum, and that says no
    if (!e.aes) { unknown = true; continue; }
    if (codes && (codes >= CODES_MAX || packed + e.pack > CODES_BYTES)) { unknown = true; continue; }
    codes++; packed += e.pack;
    const code = await authentic(blob, e, password);
    if (code) return answer(true);
    if (code === null) unknown = true;
  }
  return answer(unknown ? null : false);
}
const locked = ({ blob }) => directory(blob).filter(e => e.flags & 1 && e.size).sort((a, b) => a.size - b.size).map(e => decodeName(e.name));

self.onmessage = async ev => {
  try { self.postMessage({ ok: await (ev.data.op === 'locked' ? locked : check)(ev.data) }); }
  catch (e) { self.postMessage({ error: true }); }
};
