'use strict';
/* web/rarunpack.js, which unpacks what RAR 2.9 to 4.x packed, without a browser: files that RAR itself packed, the filters, the window, solid
   archives, and packed bytes that were changed. That the app opens such archives is in archive-password.test.js.
   The judge is the checksum that is in the archive; the archives that RAR did not make were opened with UnRAR when they were made. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const { lz4, crc32 } = require('./lib/archives');

/* what the worker has and node has not, or not at once: a Blob that is read without waiting */
class Bytes { constructor(b) { this.b = b; this.size = b.length; } slice(a, z) { return new Bytes(this.b.subarray(a, z)); } }
const context = vm.createContext({ self: {}, FileReaderSync: class { readAsArrayBuffer(x) { return Uint8Array.from(x.b).buffer; } } });
vm.runInContext(fs.readFileSync(path.join(__dirname, '../web/rarunpack.js'), 'utf8'), context);
const rarUnpacker = context.self.rarUnpacker;

/* the files of a RAR4 archive that is as it should be */
function entries(b) {
  const out = [];
  for (let p = 7; p < b.length && b[p + 2] !== 0x7b;) {
    const type = b[p + 2], flags = b.readUInt16LE(p + 3), head = b.readUInt16LE(p + 5), pack = type === 0x74 || flags & 0x8000 ? b.readUInt32LE(p + 7) : 0;
    if (type === 0x74 && b[p + 25] > 0x30) out.push({ name: b.toString('latin1', p + 32, p + 32 + b.readUInt16LE(p + 26)).split('\0')[0], size: b.readUInt32LE(p + 11), crc: b.readUInt32LE(p + 16), solid: !!(flags & 16), packed: b.subarray(p + head, p + head + pack) });
    p += head + pack;
  }
  return out;
}
const fixture = f => entries(fs.readFileSync(path.join(__dirname, 'fixtures/rar', f)));
function unpack(u, e, opts) { const parts = []; u.file(new Bytes(e.packed), e.size, { solid: e.solid, max: 2 ** 20, out: b => parts.push(Buffer.from(b)), ...opts }); return Buffer.concat(parts); }
const whole = (u, e, what) => { const d = unpack(u, e); assert.equal(d.length, e.size, what); assert.equal(crc32(d), e.crc, what); return d; };
const code = (name, f) => assert.throws(f, e => e.message === name);

test('archives by RAR itself: LZ, PPMd, both in one file, solid ones, a file of 20 MB', () => {
  for (const [f, n] of [['rar3-seektest.rar', 1], ['rar4-ppmd.rar', 3], ['rar4-solid.rar', 7], ['rar4-solid-ppmd.rar', 7], ['rar4-lz-20mb.rar', 1]]) {
    const all = fixture(f), u = rarUnpacker(); assert.equal(all.length, n, f);
    for (const e of all) whole(u, e, f + ': ' + e.name);
  }
});

test('the six filters of RAR, in LZ and in PPMd, two for the same bytes, and the copies of PPMd', () => {
  const all = fixture('rar4-filters.rar'); assert.equal(all.length, 14);
  for (const e of all) whole(rarUnpacker(), e, e.name);
});

test('copies from 4 MB back wherever the window begins again; a solid archive goes on from any file of it', () => {
  const M = 2 ** 20, one = lz4(13 * M + 5, 4 * M); assert.ok(unpack(rarUnpacker(), { ...one, size: one.data.length }).equals(one.data));
  let all = Buffer.alloc(0); const files = [];
  for (const [size, opts] of [[3 * M + 7, { keeps: true }], [2 * M + 1, { kept: true }], [5000], [5 * M], [10, { keeps: true }], [70000, { kept: true }]]) {
    const z = lz4(size, 4 * M, 's' + files.length, { before: all, ...opts }); all = Buffer.concat([all, z.data]); files.push({ ...z, size, solid: files.length > 0 });
  }
  const u = rarUnpacker(); files.forEach((e, i) => assert.ok(unpack(u, e).equals(e.data), 'file ' + i));
  for (const last of files.keys()) { const v = rarUnpacker(); files.slice(0, last).forEach(e => v.file(new Bytes(e.packed), e.size, { solid: e.solid })); assert.ok(unpack(v, files[last]).equals(files[last].data), 'only gone past, up to ' + last); }
  // the same in pieces: what one worker leaves is what the next one goes on with
  for (const set of [files.map(e => ({ ...e, crc: crc32(e.data) })), fixture('rar4-solid.rar'), fixture('rar4-solid-ppmd.rar')]) {
    let state = null; for (const e of set) { const v = rarUnpacker(state); whole(v, e, e.name); state = structuredClone(v.state()); assert.ok(state); }
  }
  const lone = rarUnpacker(); code('arc damaged', () => unpack(lone, files[5]));          // without the tables and the bytes of those before it
});

test('never more than the archive says; a size that it does not say', () => {
  const z = lz4(300000, 200000), e = { packed: z.packed, size: 300000 };
  const less = unpack(rarUnpacker(), { ...e, size: 1000 }); assert.equal(less.length, 1000); assert.ok(less.equals(z.data.subarray(0, 1000)));
  code('arc damaged', () => unpack(rarUnpacker(), { ...e, size: 300001 })); code('arc damaged', () => unpack(rarUnpacker(), { ...e, packed: z.packed.subarray(0, z.packed.length >> 1) }));
  assert.ok(unpack(rarUnpacker(), { ...e, size: null }).equals(z.data)); code('toobig', () => unpack(rarUnpacker(), { ...e, size: null }, { max: 299999 }));
  assert.ok(unpack(rarUnpacker(), { ...e, packed: Buffer.concat([z.packed, Buffer.alloc(15, 7)]) }).equals(z.data), 'what the encryption adds to fill its last block');
  code('arc method', () => unpack(rarUnpacker(), { size: 100, packed: Buffer.from([0xA5, 200, 1, 2, 3, 4, 5, 6]) }));          // a model of 201 MB: RAR stops at 128
  code('arc damaged', () => unpack(rarUnpacker(), { size: 100, packed: Buffer.alloc(0) }));
});

test('filters that do nothing are counted: PPMd writes thousands of them into one byte', () => {
  // a filter with a program of one byte, then the same for a block of no length again and again: 600 000 times in 901 bytes. Then "A" and the end
  const many = Buffer.concat([Buffer.from('af000204dc0ce52b0fb82da6e2', 'hex'), Buffer.alloc(881), Buffer.from('f8da47ed675e00', 'hex')]);
  code('arc damaged', () => unpack(rarUnpacker(), { packed: many, size: 1 })); code('arc damaged', () => rarUnpacker().file(new Bytes(many), 1, {}));          // {}: only gone past
  const some = Buffer.from('rwACBNwM5SsPuC2m4oUBSNkK8AA=', 'base64'); assert.equal(unpack(rarUnpacker(), { packed: some, size: 1 }).toString(), 'A');          // 1000 of them do no harm
  // 300 000 in each file of a chain: too many in the second one, or a few hundred bytes a file would buy as much time again and again
  const half = new Bytes(Buffer.concat([Buffer.from('af000204dc0ce52b0fb82da6e2', 'hex'), Buffer.alloc(439), Buffer.from('02e055f499ad9200', 'hex')])), u = rarUnpacker();
  assert.equal(u.file(half, 1, {}), 1); code('arc damaged', () => u.file(half, 1, { solid: true }));
});

test('packed bytes that were changed: an error or as many bytes as there should be, and soon', { timeout: 120000 }, () => {
  let seed = 11; const rnd = n => { seed = (Math.imul(seed, 1103515245) + 12345) >>> 0; return (seed >>> 8) % n; };
  const small = [...fixture('rar4-filters.rar'), ...fixture('rar3-seektest.rar'), ...fixture('rar4-ppmd.rar').slice(0, 2), { packed: lz4(6000, 5000).packed, size: 6000 }], long = fixture('rar4-lz-20mb.rar')[0];
  let bad = 0, came = 0, slowest = 0; const seen = new Set();
  const one = (e, packed) => {
    const t = process.hrtime.bigint(); let n = 0;
    try { rarUnpacker().file(new Bytes(packed), e.size, { out: b => { n += b.length; assert.ok(n <= e.size, 'more than the archive says'); } }); assert.equal(n, e.size); came++; }
    catch (err) { assert.match(err.message, /^arc (damaged|method)$/, err.stack); seen.add(err.message); bad++; }
    slowest = Math.max(slowest, Number(process.hrtime.bigint() - t) / 1e6);
  };
  for (let k = 0; k < 4000; k++) {
    const e = small[k % small.length], b = Buffer.from(e.packed);
    if (k % 7 === 6) one(e, b.subarray(0, rnd(b.length)));
    else { for (let i = 1 + rnd(4); i; i--) b[k % 3 ? rnd(b.length) : rnd(Math.min(b.length, 200))] = rnd(256); one(e, b); }
  }
  for (let k = 0; k < 20; k++) { const b = Buffer.from(long.packed); b[rnd(b.length)] ^= 1 << rnd(8); one(long, b); }
  for (let k = 0; k < 1000; k++) { const b = Buffer.alloc(40 + rnd(400)); for (let i = 0; i < b.length; i++) b[i] = rnd(256); if (k & 1) { b[0] = 0xA0 | rnd(32); b[1] = rnd(8); } one({ size: 1 + rnd(100000) }, b); }
  assert.ok(bad > 1000 && came > 100, `${bad} errors, ${came} files: one of the two is not tried`); assert.deepEqual([...seen].sort(), ['arc damaged', 'arc method']);
  assert.ok(slowest < 5000, `${slowest} ms for one file`);
});
