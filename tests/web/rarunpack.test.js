'use strict';
/* web/rarunpack.js, which unpacks what RAR packed in its formats RAR4 and RAR5, without a browser: files that RAR itself packed, the filters, the
   window, solid archives, and packed bytes that were changed. That the app opens such archives is in archive-password.test.js.
   The judge is the checksum that is in the archive; the archives that RAR did not make were opened with UnRAR when they were made. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const { lz4, lz5, crc32 } = require('../lib/archives');

/* what the worker has and node has not, or not at once: a Blob that is read without waiting */
class Bytes { constructor(b) { this.b = b; this.size = b.length; } slice(a, z) { return new Bytes(this.b.subarray(a, z)); } }
const context = vm.createContext({ self: {}, FileReaderSync: class { readAsArrayBuffer(x) { return Uint8Array.from(x.b).buffer; } } });
vm.runInContext(fs.readFileSync(path.join(__dirname, '../../web/rarunpack.js'), 'utf8'), context);
const rarUnpacker = context.self.rarUnpacker, M = 2 ** 20;

/* the files of an archive that is as it should be, those that are packed */
function entries(b) {
  const out = [];
  if (b[6] === 1) {                                       // RAR5
    let p = 8; const number = () => { let v = 0; for (let m = 1; ; m *= 128) { const c = b[p++]; v += (c & 127) * m; if (c < 128) return v; } };
    while (p < b.length) {
      p += 4; const n = number(), head = p, type = number(), flags = number(); if (flags & 1) number(); const pack = flags & 2 ? number() : 0;
      if (type === 2) {
        const has = number(), size = number(); number(); if (has & 2) p += 4; const crc = has & 4 ? b.readUInt32LE(p) : null; if (has & 4) p += 4;
        const how = number(); number(); const long = number();
        if (how >> 7 & 7) out.push({ name: b.toString('utf8', p, p + long), size, crc, solid: !!(how & 64), dict: 0x20000 * 2 ** (how >> 10 & 15), packed: b.subarray(head + n, head + n + pack) });
      }
      p = head + n + pack;
    }
    return out;
  }
  for (let p = 7; p < b.length && b[p + 2] !== 0x7b;) {
    const type = b[p + 2], flags = b.readUInt16LE(p + 3), head = b.readUInt16LE(p + 5), pack = type === 0x74 || flags & 0x8000 ? b.readUInt32LE(p + 7) : 0;
    if (type === 0x74 && b[p + 25] > 0x30) out.push({ name: b.toString('latin1', p + 32, p + 32 + b.readUInt16LE(p + 26)).split('\0')[0], size: b.readUInt32LE(p + 11), crc: b.readUInt32LE(p + 16), solid: !!(flags & 16), packed: b.subarray(p + head, p + head + pack) });
    p += head + pack;
  }
  return out;
}
const fixture = f => entries(fs.readFileSync(path.join(__dirname, '../fixtures/rar', f)));
function unpack(u, e, opts) { const parts = []; u.file(new Bytes(e.packed), e.size, { solid: e.solid, dict: e.dict, max: 2 ** 20, out: b => parts.push(Buffer.from(b)), ...opts }); return Buffer.concat(parts); }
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
  const one = lz4(13 * M + 5, 4 * M); assert.ok(unpack(rarUnpacker(), { ...one, size: one.data.length }).equals(one.data));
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

/* ---------- RAR5 ---------- */
test('RAR5 by RAR itself: a solid archive with filters, a file of 64 MB; and solid ones whose window changes its size', () => {
  for (const [f, n] of [['rar5-solid.rar', 4], ['rar5-solid-best.rar', 7], ['rar5-large.rar', 1], ['rar5-window-history.rar', 3], ['rar5-window-shrink.rar', 2]]) {
    const all = fixture(f), u = rarUnpacker(); assert.equal(all.length, n, f);
    for (const e of all) whole(u, e, f + ': ' + e.name);
    let state = null; for (const e of all) { const v = rarUnpacker(state); whole(v, e, f + ', in pieces: ' + e.name); state = structuredClone(v.state()); assert.ok(state); }
    const last = all.length - 1, w = rarUnpacker(); all.slice(0, last).forEach(e => w.file(new Bytes(e.packed), e.size, { solid: e.solid, dict: e.dict })); whole(w, all[last], f + ', only gone past');
  }
});

/* The checksums below are of what UnRAR made of the same archives. */
test('RAR5: the four filters, also after 16 MB, where the places of calls begin at 0 again; copies from 64 MB back', () => {
  const code = Buffer.alloc(8000); for (let i = 0; i < 8000; i++) code[i] = i * 7 >> 3;
  for (let i = 3; i + 8 < 8000; i += 12) { code[i] = [0xE8, 0xE9, 0xEB][i % 36 / 12 | 0]; code.writeInt32LE(i % 5 ? i * 37 % 0x1000000 : -(i % 3000) - 1, i + 1); }
  for (let i = 0; i < 7996; i += 20) code[i + 3] = 0xEB;
  const filters = [{ at: M - 5, size: 2 * M, kind: 0, channels: 4 }, { at: 17 * M + 3, size: M, kind: 1 }, { at: 18 * M + 9, size: M + 1, kind: 2 }, { at: 19 * M + 100, size: M - 200, kind: 3 }];
  const z = lz5(20 * M, 4 * M, 'lz', { head: code, filters }), d = unpack(rarUnpacker(), { packed: z.packed, size: 20 * M, dict: 4 * M });
  assert.equal(crc32(d), 1755696042); for (const f of filters) assert.ok(!d.subarray(f.at, f.at + f.size).equals(z.data.subarray(f.at, f.at + f.size)), 'a filter without work: ' + f.kind);
  const far = lz5(90 * M, 64 * M); assert.ok(unpack(rarUnpacker(), { packed: far.packed, size: 90 * M, dict: 64 * M }).equals(far.data));
});

test('what the next file needs is handed over up to 64 MB of window, and not at all above that', () => {
  for (const [size, there] of [[60 * M, true], [70 * M, false]]) {
    const z = lz5(size, 4 * M, 'katta'), u = rarUnpacker();
    assert.equal(u.file(new Bytes(z.packed), size, { dict: 128 * M }), size); assert.equal(!!u.state(), there, size / M + ' MB: the page would keep it for the next worker');
  }
});

test('RAR5, solid: a window that grows and shrinks, from any file of it on; what a smaller window dropped does not come back', () => {
  let before = Buffer.alloc(0); const files = [];
  for (const [size, back, dict, opts] of [[3 * M + 7, 2 * M, 2 * M], [9 * M, 2 * M, 2 * M, { kept: true }], [2 * M + 1, 2 * M, 8 * M, { kept: true }], [5000, 4 * M, M / 8], [17 * M, 4 * M, 8 * M], [10, 5, 8 * M, { kept: true }]]) {
    const { last, lastLen } = files[files.length - 1] || {}, z = lz5(size, back, 'c' + files.length, { before, last, lastLen, ...opts }); before = Buffer.concat([before, z.data]); files.push({ ...z, size, dict, solid: files.length > 0 });
  }
  assert.deepEqual(files.map(e => crc32(e.data)), [1206862132, 2809650179, 1514209425, 74072382, 1038871849, 2609236449], 'not the archive that UnRAR opened');
  const u = rarUnpacker(); files.forEach((e, i) => assert.ok(unpack(u, e).equals(e.data), 'file ' + i));
  let state = null; files.forEach((e, i) => { const v = rarUnpacker(state); assert.ok(unpack(v, e).equals(e.data), 'in pieces, file ' + i); state = structuredClone(v.state()); assert.ok(state.win.length <= state.look); });
  for (const last of files.keys()) { const v = rarUnpacker(); files.slice(0, last).forEach(e => v.file(new Bytes(e.packed), e.size, { solid: e.solid, dict: e.dict })); assert.ok(unpack(v, files[last]).equals(files[last].data), 'only gone past, up to ' + last); }
  // the first file had 2 MB; the second one has more, and looks back further than that at once
  const one = lz5(20 * M, 2 * M, 'x'), two = lz5(3 * M, 16 * M, 'y', { before: one.data }), v = rarUnpacker();
  unpack(v, { packed: one.packed, size: 20 * M, dict: 2 * M }); code('arc damaged', () => unpack(v, { packed: two.packed, size: 3 * M, dict: 64 * M, solid: true }));
  const lone = rarUnpacker(); code('arc damaged', () => unpack(lone, files[5]));          // without the tables of those before it
});

test('RAR5: never more than the archive says; a size that it does not say; a window larger than ours', () => {
  const z = lz5(300000, 200000), e = { packed: z.packed, size: 300000, dict: 2 ** 32 };          // 4 GB, said only
  assert.ok(unpack(rarUnpacker(), e).equals(z.data));
  const less = unpack(rarUnpacker(), { ...e, size: 1000 }); assert.equal(less.length, 1000); assert.ok(less.equals(z.data.subarray(0, 1000)));
  code('arc damaged', () => unpack(rarUnpacker(), { ...e, size: 300001 })); code('arc damaged', () => unpack(rarUnpacker(), { ...e, packed: z.packed.subarray(0, z.packed.length >> 1) }));
  assert.ok(unpack(rarUnpacker(), { ...e, size: null }).equals(z.data)); code('toobig', () => unpack(rarUnpacker(), { ...e, size: null }, { max: 299999 }));
  assert.ok(unpack(rarUnpacker(), { ...e, packed: Buffer.concat([z.packed, Buffer.alloc(15, 7)]) }).equals(z.data), 'what the encryption adds to fill its last block');
  assert.ok(unpack(rarUnpacker(), { ...e, size: null, packed: Buffer.concat([z.packed, Buffer.alloc(15, 7)]) }).equals(z.data), 'the same without a size: the last block says that it is the last');
  const sum = Buffer.from(z.packed); sum[1] ^= 1; code('arc damaged', () => unpack(rarUnpacker(), { ...e, packed: sum }));
  code('arc damaged', () => unpack(rarUnpacker(), { size: 100, packed: Buffer.alloc(0), dict: M }));
  // the same program with 1 MB for 256: a file that does look back further is not called damaged, one that only could opens
  const source = fs.readFileSync(path.join(__dirname, '../../web/rarunpack.js'), 'utf8'), small = source.replace('LOOK_MAX = 0x10000000', 'LOOK_MAX = 0x100000'); assert.notEqual(small, source);
  const own = vm.createContext({ self: {}, FileReaderSync: context.FileReaderSync }); vm.runInContext(small, own);
  const far = lz5(9 * M, 4 * M), near = lz5(9 * M, M); code('arc method', () => unpack(own.self.rarUnpacker(), { packed: far.packed, size: 9 * M, dict: 4 * M }));
  assert.ok(unpack(own.self.rarUnpacker(), { packed: near.packed, size: 9 * M, dict: 4 * M }).equals(near.data)); code('arc damaged', () => unpack(own.self.rarUnpacker(), { packed: far.packed, size: 9 * M, dict: M }));
});

test('RAR5: an archive that libarchive goes round in for ever, and filters for the same bytes again and again', { timeout: 20000 }, () => {
  const [e] = fixture('rar5-loop-bug.rar'); code('arc damaged', () => unpack(rarUnpacker(), e));
  const many = n => ({ packed: lz5(4 * M, M, 'f', { filters: Array.from({ length: n }, () => ({ at: 0, size: 4 * M, kind: 3 })) }).packed, size: 4 * M, dict: M });
  assert.equal(unpack(rarUnpacker(), many(3)).length, 4 * M);
  for (const opts of [{}, { out: null }]) code('arc damaged', () => unpack(rarUnpacker(), many(4000), opts));
});

test('RAR5: packed bytes that were changed: an error or as many bytes as there should be, and soon', { timeout: 120000 }, () => {
  let seed = 5; const rnd = n => { seed = (Math.imul(seed, 1103515245) + 12345) >>> 0; return (seed >>> 8) % n; };
  const filters = [0, 1, 2, 3].map(kind => ({ at: 100 + kind * 1200, size: 1100, kind, channels: 3 })), made = [{ packed: lz5(6000, 5000, 'z', { filters, block: 900 }).packed, size: 6000, dict: M }, { packed: lz5(9 * M, M).packed, size: 9 * M, dict: M }];
  const all = [...fixture('rar5-window-history.rar').slice(0, 1), ...fixture('rar5-solid.rar').slice(0, 1), ...fixture('rar5-loop-bug.rar'), made[0], made[0], made[0]];
  let bad = 0, came = 0, slowest = 0; const seen = new Set();
  /* the checksum of a block's header is put right: else most changes of it would go no further than that */
  const one = (e, packed) => {
    const t = process.hrtime.bigint(); let n = 0; if (packed.length > 5) { const f = packed[0], k = (f >> 3 & 3) + 1; packed[1] = 0x5A ^ f ^ packed[2] ^ (k > 1 ? packed[3] : 0) ^ (k > 2 ? packed[4] : 0); }
    try { rarUnpacker().file(new Bytes(packed), e.size, { dict: e.dict, max: 10 * M, out: b => { n += b.length; assert.ok(e.size == null || n <= e.size, 'more than the archive says'); } }); if (e.size != null) assert.equal(n, e.size); came++; }
    catch (err) { assert.match(err.message, /^(arc (damaged|method)|toobig)$/, err.stack); seen.add(err.message); bad++; }
    slowest = Math.max(slowest, Number(process.hrtime.bigint() - t) / 1e6);
  };
  for (let k = 0; k < 6000; k++) {
    const e = { ...all[k % all.length], ...(k % 5 ? {} : { size: null }) }, b = Buffer.from(e.packed);
    if (k % 7 === 6) one(e, Buffer.from(b.subarray(0, rnd(b.length))));
    else { for (let i = 1 + rnd(4); i; i--) b[k % 3 ? rnd(b.length) : rnd(Math.min(b.length, 200))] = rnd(256); one(e, b); }
  }
  for (let k = 0; k < 20; k++) { const b = Buffer.from(made[1].packed); b[rnd(b.length)] ^= 1 << rnd(8); one(made[1], b); }
  assert.ok(bad > 1000 && came > 100, `${bad} errors, ${came} files: one of the two is not tried`); assert.ok(seen.has('arc damaged') && seen.has('arc method'));
  assert.ok(slowest < 5000, `${slowest} ms for one file`);
});
