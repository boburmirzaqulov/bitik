'use strict';
/* Archives that are locked with a password (web/rarworker.js, the archive part of web/index.html): what opens, and what is said when
   something does not. "Wrong password" may be said only of a wrong password.
   The archives: files by WinRAR in fixtures/rar/, the rest written by lib/archives.js, whose own judge is UnRAR (see there). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('crypto');
const cp = require('child_process');
const zlib = require('zlib');
const fs = require('fs');
const path = require('path');
const app = require('../lib/app');
const L = require('../lib/textsize');
const { rar5, rar4, lz4, lz5, name4, zip, sevenZip, tar, crc32 } = require('../lib/archives');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const PW = 'Sirli so‘z 42', LONG = 'uzun parol: ' + 'öşçğ 0123456789 '.repeat(3);
const ASK = /Arxiv parol bilan himoyalangan/, WRONG = /Parol notöğri\. Qayta/, UNSURE = /Parol notöğri yoki arxiv buzilgan/, UNABLE = /Parol notöğri yoki Bitik arxiv içidagini oça olmaydi/, OTHER = /paroli boşqa/;
const CIPHER = /şifrini oça olmaydi/, METHOD = /usulda siqilgan/, SPLIT = /davomi arxivning boşqa qismida/, DAMAGED = /Bu fayl arxiv içida buzilgan/, BROKEN = /Arxiv buzilgan/, MULTI = /Köp qismli RAR/, BIG = /Fayl juda katta/;
const fixture = f => fs.readFileSync(path.join(__dirname, '../fixtures/rar', f));
const NUMBERS = Array.from({ length: 512 }, (_, i) => String(i).padStart(3, '0') + '\n').join('');          // what rarfile's sample files hold

const files = (pw, more) => [{ name: 'salom.txt', data: 'salom dunyo', pw, ...more }, { name: 'papka/ikki.txt', data: 'ikkinçi fayl\n'.repeat(400), pw, ...more }];
const idle = async page => { await page.waitForFunction(() => !document.querySelector('#vbody .loading'), null, { timeout: 30000 }); await page.waitForTimeout(60); };
async function give(page, name, buffer) { await page.setInputFiles('#fileIn', { name, mimeType: 'application/octet-stream', buffer }); await page.waitForTimeout(80); await idle(page); }
async function start(name, buffer, opts) { const page = await app.open(browser, 'index.html', opts); await give(page, name, buffer); return page; }
const enter = async (page, pw) => { await page.fill('#pwIn', pw); await page.click('#pwForm button'); await page.waitForTimeout(50); await idle(page); };
const tap = async (page, name) => { await page.locator('.arc-list li', { hasText: name }).first().click(); await page.waitForTimeout(80); await idle(page); };
const back = async page => { const r = await page.evaluate(() => window.bitikBack()); await page.waitForTimeout(80); await idle(page); return r; };
const toast = page => page.evaluate(() => { const t = document.querySelector('.toast'); return t && !t.hidden ? t.textContent : ''; });
const asks = page => page.locator('#pwForm').count();
const names = page => page.locator('.arc-list b').allTextContents();
/* the content on screen without the viewer's own trimming of blanks */
const shows = async (page, name, text) => { await tap(page, name); assert.equal(await app.text(page), text.replace(/\s+/g, ' ').trim(), name); await back(page); };
const quiet = page => assert.deepEqual(page.errors.filter(e => /^error/.test(e) || /Content Security/.test(e)), []);

test('RAR by WinRAR itself: a wrong password is called wrong, the right one opens every file', { timeout: 180000 }, async () => {
  for (const f of ['rar5-psw.rar', 'rar5-psw-blake.rar', 'rar5-hpsw.rar']) {
    const page = await start(f, fixture(f));
    assert.match(await app.text(page), ASK, f); assert.equal((await names(page)).length, 0, f + ': names shown before the password');
    await enter(page, 'password1'); assert.match(await app.text(page), WRONG, f);
    await enter(page, 'password');
    assert.deepEqual(await names(page), ['stest1.txt', 'stest2.txt'], f);
    await shows(page, 'stest1.txt', NUMBERS);          // packed
    await shows(page, 'stest2.txt', NUMBERS);          // stored
    quiet(page); await page.context().close();
  }
  const page = await start('rar3.rar', fixture('rar3-comment-psw.rar'));
  assert.match(await app.text(page), ASK);
  await enter(page, 'password'); assert.deepEqual(await names(page), ['file1.txt', 'file2.txt']);
  await page.context().close();
});

test('RAR5 and RAR4, files or names locked: list, folders, open, back', { timeout: 240000 }, async () => {
  for (const [kind, make] of [['RAR5', rar5], ['RAR4', rar4]]) for (const headerPw of [undefined, PW]) {
    const what = kind + (headerPw ? ' with locked names' : '');
    const page = await start('a.rar', make(files(PW), { headerPw }));
    assert.match(await app.text(page), ASK, what);
    await enter(page, 'xato'); assert.match(await app.text(page), kind === 'RAR5' ? WRONG : UNSURE, what);
    await enter(page, PW); assert.deepEqual(await names(page), ['papka', 'salom.txt'], what); assert.equal(await toast(page), '', what);
    await shows(page, 'salom.txt', 'salom dunyo');
    await tap(page, 'papka'); await shows(page, 'ikki.txt', 'ikkinçi fayl\n'.repeat(400));
    assert.deepEqual(await names(page), ['ikki.txt'], 'Back returns to the folder, without asking again');
    await back(page); assert.deepEqual(await names(page), ['papka', 'salom.txt']);
    await back(page); assert.equal(await page.locator('#viewer').isHidden(), true);
    quiet(page); await page.context().close();
  }
});

test('packed files, also "solid" ones, come out as they went in', { timeout: 180000 }, async () => {
  const solid = fixture('rar5-solid.rar'), four = fixture('rar3-seektest.rar');
  const bins = [[68, 377], [489, 25], [558, 42], [644, 25]].map(([at, n], i) => ({ name: 'b' + (i + 1) + '.zzz', size: 4096, packed: solid.subarray(at, at + n), method: 5, solid: i > 0, dict: 3, crc: [2115220166, 4050038731, 2679186393, 281296596][i], pw: PW }));
  const sums = async (page, buf) => {          // of every file, as the viewer would get it: the page has no other way to show such bytes
    const got = []; await page.exposeFunction('__got', b64 => { got.push(crypto.createHash('sha256').update(Buffer.from(b64, 'base64')).digest('hex')); });
    await page.evaluate(() => { const make = URL.createObjectURL; URL.createObjectURL = b => { if (b.size === 4096) { const r = new FileReader(); r.onload = () => window.__got(r.result.split(',')[1]); r.readAsDataURL(b); } return make.call(URL, b); }; });
    await give(page, 's.rar', buf); if (await asks(page)) await enter(page, PW);
    for (let i = 1; i <= 4; i++) { await tap(page, 'b' + i); assert.equal(await toast(page), '', 'file ' + i); await back(page); }
    await page.waitForTimeout(200); return got;
  };
  const one = await app.open(browser, 'index.html'), locked = await sums(one, rar5(bins, { solid: true })); await one.context().close();
  const two = await app.open(browser, 'index.html'), open = await sums(two, rar5(bins.map(b => ({ ...b, pw: undefined })), { solid: true })); await two.context().close();
  assert.equal(locked.length, 4); assert.equal(new Set(locked).size, 4); assert.deepEqual(locked, open, 'not what comes out of the same archive without a password');

  const page = await start('p.rar', rar4([{ name: 'son.txt', data: NUMBERS, packed: four.subarray(64, 154), method: 5, dict: 1, pw: PW }]));
  await enter(page, 'xato'); assert.match(await app.text(page), UNABLE);
  await enter(page, PW); await shows(page, 'son.txt', NUMBERS);
  await page.context().close();
});

test('without a password: a file that did not come out as it was packed is not opened', { timeout: 240000 }, async () => {
  const flip = b => { const c = Buffer.from(b); c[c.length >> 1] ^= 1; return c; }, text = 'salom dunyo\n'.repeat(40);
  // damaged: the others open, and the list stays
  const BLAKE = 'f8d5013bf498223235c65ffed46e1e35c70345d33fb57121426654d8d8afdbb4';          // BLAKE2sp of the text, by Python's hashlib
  for (const [make, more] of [[rar5, {}], [rar5, { blake: BLAKE }], [rar4, {}]]) {
    const page = await start('d.rar', make([{ name: 'buzuq.txt', data: text, spoil: flip, ...more }, { name: 'papka/butun.txt', data: text, ...more }, { name: '1.txt', data: 'bir' }, { name: 'bosh.txt', data: '' }]));
    assert.equal(await asks(page), 0);
    await tap(page, 'buzuq.txt'); assert.match(await toast(page), DAMAGED, make.name); assert.equal(await page.textContent('#vName'), 'd.rar');
    await shows(page, '1.txt', 'bir'); await tap(page, 'papka'); await shows(page, 'butun.txt', text); await back(page);
    await tap(page, 'bosh.txt'); assert.equal(await page.textContent('#vName'), 'bosh.txt', 'an empty file is no damaged one');
    quiet(page); await page.context().close();
  }
  // packed, RAR4: up to the window of 4 MB, and a file that goes on after it
  const M = 2 ** 20, small = lz4(4 * M, 4 * M), large = lz4(5 * M, 4 * M);
  const entry = (name, z, more) => ({ name, data: z.data, packed: z.packed, method: 3, dict: 6, ...more });
  const page = await start('k.rar', rar4([entry('butun.zzz', small), entry('katta.zzz', large), entry('buzuq.zzz', lz4(50000, 4000), { spoil: flip }), { name: 'saqlangan.zzz', data: large.data.subarray(1) }]));
  await page.evaluate(() => { const make = URL.createObjectURL; URL.createObjectURL = b => { window.__blob = b; return make.call(URL, b); }; });
  const sum = async () => page.evaluate(async () => { const h = new Uint8Array(await crypto.subtle.digest('SHA-256', await window.__blob.arrayBuffer())); return Array.from(h, x => x.toString(16).padStart(2, '0')).join(''); });
  const sha = b => crypto.createHash('sha256').update(b).digest('hex');
  await tap(page, 'butun.zzz'); assert.equal(await page.textContent('#vName'), 'butun.zzz'); assert.equal(await sum(), sha(small.data)); await back(page);
  await tap(page, 'saqlangan.zzz'); assert.equal(await sum(), sha(large.data.subarray(1)), 'only stored: its size does not matter'); await back(page);
  await tap(page, 'katta.zzz'); assert.equal(await toast(page), ''); assert.equal(await sum(), sha(large.data)); await back(page);
  await tap(page, 'buzuq.zzz'); assert.match(await toast(page), DAMAGED);
  quiet(page); await page.context().close();
  // the end of the file is in another part
  const part = await start('v.rar', rar4([{ name: 'salom.txt', data: 'salom' }, { name: 'davomi.txt', data: 'boshi', splitAfter: true, size: 9 }], { volume: true }));
  await shows(part, 'salom.txt', 'salom'); await tap(part, 'davomi.txt'); assert.match(await toast(part), SPLIT); assert.equal(await part.textContent('#vName'), 'v.rar');
  await part.context().close();
});

test('without a password: Back while a file is unpacked ends the work, and nothing starts again', { timeout: 60000 }, async () => {
  const MADE = `{ const W = window.Worker; window.__made = window.__on = 0; window.Worker = class extends W { constructor(u, ...o) { super(u, ...o); if (/rarworker/.test(u)) { window.__made++; window.__on++; this.mine = true; } } terminate() { if (this.mine) { window.__on--; this.mine = false; } super.terminate(); } }; }`;
  const data = Buffer.alloc(24 * 2 ** 20, 'bitik'), stored = rar4([{ name: 'katta.zzz', data }]), made = page => page.evaluate(() => [window.__made, window.__on]);
  // by the worker alone; packed, so that it takes a while; and an archive with something else in place of its end, which is left to libarchive
  for (const [what, buf, least] of [['stored', stored, 1], ['packed', rar4([{ name: 'katta.zzz', ...lz4(24 * 2 ** 20, 4 * 2 ** 20), method: 3 }]), 1], ['by libarchive', Buffer.concat([stored.subarray(0, -7), Buffer.alloc(40)]), 1]]) {
    const page = await start('k.rar', buf, { seed: MADE }), before = (await made(page))[0]; assert.ok(before >= least, what);
    await tap(page, 'katta.zzz'); assert.equal(await page.textContent('#vName'), 'katta.zzz', what); if (/lib/.test(what)) assert.equal((await made(page))[0], before + 1, 'a file that is opened is compared'); await back(page);
    const [had] = await made(page), started = had + (/lib/.test(what) ? 0 : 1);
    await page.evaluate(() => { document.querySelector('.arc-list li').click(); return new Promise(ok => setTimeout(() => { window.__busy = !!document.querySelector('#vbody .loading'); window.bitikBack(); ok(); }, 5)); });
    assert.equal(await page.evaluate(() => window.__busy), true, 'it was unpacked already: the test proves nothing');
    await page.waitForTimeout(2500); assert.deepEqual(await made(page), [started, 0], what); assert.equal(await page.locator('#viewer').isHidden(), true);
    quiet(page); await page.context().close();
  }
});

/* What the viewer gets of a file: the page has no other way to show such bytes. */
const WATCH = `{ const make = URL.createObjectURL; URL.createObjectURL = b => { window.__blob = b; return make.call(URL, b); }; }`;
const got = page => page.evaluate(async () => { const h = new Uint8Array(await crypto.subtle.digest('SHA-256', await window.__blob.arrayBuffer())); return Array.from(h, x => x.toString(16).padStart(2, '0')).join(''); });
const sha256 = b => crypto.createHash('sha256').update(b).digest('hex');
const crcOf = page => page.evaluate(async () => { let c = -1; for (const x of new Uint8Array(await window.__blob.arrayBuffer())) { c ^= x; for (let k = 0; k < 8; k++) c = c & 1 ? c >>> 1 ^ 0xEDB88320 : c >>> 1; } return ~c >>> 0; });

test('"solid" RAR4: every file is in the list and opens, in any order, locked or not', { timeout: 240000 }, async () => {
  const MARKS = `window.__marks = []; { const P = Worker.prototype.postMessage; Worker.prototype.postMessage = function(m, ...o) { if (m && m.op === 'take') window.__marks.push(!!m.mark); return P.call(this, m, ...o); }; }`;
  // by RAR itself: LZ, and PPMd with LZ and filters in between
  let page = await start('s.rar', fixture('rar4-solid-ppmd.rar'), { seed: WATCH + MARKS });
  assert.deepEqual(await names(page), ['code.bin', 'empty.bin', 'exact64k.txt', 'noise.bin', 'samples.raw', 'text.txt', 'tiny.txt']); assert.equal(await toast(page), '');
  for (const name of ['samples.raw', 'noise.bin', 'text.txt', 'tiny.txt', 'code.bin']) {
    await tap(page, name); assert.equal(await toast(page), '', name); assert.equal(await page.textContent('#vName'), name); assert.equal(await crcOf(page), SOLID[name], name); await back(page);
  }
  assert.deepEqual(await page.evaluate(() => window.__marks), [false, true, true, true, true], 'it does not go on where it was'); quiet(page); await page.context().close();
  page = await start('s.rar', fixture('rar4-solid.rar'), { seed: WATCH }); assert.equal((await names(page)).length, 7);
  for (const name of ['tiny.txt', 'code.bin']) { await tap(page, name); assert.equal(await page.textContent('#vName'), name); assert.equal(await crcOf(page), SOLID[name], name); await back(page); }
  await page.context().close();
  for (const f of ['rar4-solid-psw.rar', 'rar4-solid-hpsw.rar']) {
    page = await start(f, fixture(f)); await enter(page, 'xato'); assert.match(await app.text(page), /Parol notöğri/, f);
    await enter(page, 'password'); assert.deepEqual(await names(page), ['a.txt', 'b.txt', 'c.txt', 'd.txt'], f);
    for (const x of ['d', 'b', 'c', 'a']) await shows(page, x + '.txt', `This is from ${x}.txt`);
    quiet(page); await page.context().close();
  }
  // more than the window, and only what goes before the file is locked: its password is asked for, once
  const M = 2 ** 20; let all = Buffer.alloc(0); const made = [];
  for (const [name, size, more] of [['1.zzz', 3 * M, { pw: PW, salt: '1' }], ['2.zzz', 5 * M, { pw: PW, salt: '2' }], ['3.zzz', 9000, {}]]) { const z = lz4(size, 4 * M, name, { before: all }); all = Buffer.concat([all, z.data]); made.push({ name, data: z.data, packed: z.packed, method: 3, dict: 6, solid: made.length > 0, ...more }); }
  page = await start('q.rar', rar4(made, { solid: true }), { seed: WATCH }); assert.equal((await names(page)).length, 3);
  await tap(page, '3.zzz'); assert.match(await app.text(page), ASK); await enter(page, PW);
  for (const k of [2, 1, 0, 2]) { if (k !== 2 || await page.textContent('#vName') === 'q.rar') await tap(page, made[k].name); assert.equal(await page.textContent('#vName'), made[k].name); assert.equal(await got(page), sha256(made[k].data)); await back(page); }
  quiet(page); await page.context().close();
});
const WINDOW1 = { 'first.bin': 3962949447, 'grow.bin': 11661501, 'shrink.bin': 281172164 }, WINDOW2 = { 'a.txt': 669847834, 'b.txt': 2315906412 };
/* the checksums in that archive; the other one holds the same files */
const SOLID = Object.fromEntries(['rar4-solid-ppmd.rar'].flatMap(f => { const b = fixture(f), out = []; for (let p = 7; b[p + 2] !== 0x7b && p < b.length;) { const file = b[p + 2] === 0x74, n = b.readUInt16LE(p + 5); if (file) out.push([b.toString('latin1', p + 32, p + 32 + b.readUInt16LE(p + 26)).split('\0')[0].split('\\').pop(), b.readUInt32LE(p + 16)]); p += n + (file ? b.readUInt32LE(p + 7) : 0); } return out; }));

test('RAR4, packed: more than 4 MB by RAR itself, locked and not, PPMd and the filters', { timeout: 240000 }, async () => {
  let page = await start('k.rar', fixture('rar4-lz-20mb.rar'), { seed: WATCH });
  await page.locator('.arc-list li').first().click(); await page.waitForFunction(() => window.__blob && window.__blob.size === 20131111, null, { timeout: 30000 }); assert.equal(await crcOf(page), fixture('rar4-lz-20mb.rar').readUInt32LE(20 + 16)); await page.context().close();
  const large = lz4(9 * 2 ** 20 + 3, 4 * 2 ** 20);
  page = await start('k.rar', rar4([{ name: 'katta.zzz', data: large.data, packed: large.packed, method: 3, dict: 6, pw: PW }]), { seed: WATCH });
  await enter(page, 'xato'); assert.match(await app.text(page), UNABLE); await enter(page, PW);
  await tap(page, 'katta.zzz'); assert.equal(await page.textContent('#vName'), 'katta.zzz'); assert.equal(await got(page), sha256(large.data)); quiet(page); await page.context().close();
  page = await start('f.rar', fixture('rar4-filters.rar')); for (const n of await names(page)) { await tap(page, n); assert.equal(await toast(page), '', n); assert.equal(await page.textContent('#vName'), n); await back(page); }
  await tap(page, 'ppmd-nusxa.txt'); assert.match(await app.text(page), /PPMd ichidagi nusxalar .*davomi yana$/); await page.context().close();
});

test('RAR5, packed: a solid archive opens in any order and goes on where it was; a window that changes its size; one that never came to an end', { timeout: 240000 }, async () => {
  const MARKS = `window.__marks = []; { const P = Worker.prototype.postMessage; Worker.prototype.postMessage = function(m, ...o) { if (m && m.op === 'take') window.__marks.push(!!m.mark); return P.call(this, m, ...o); }; }`;
  const LIB = `window.__lib = 0; { const W = window.Worker; window.Worker = class extends W { constructor(u, ...o) { super(u, ...o); if (/worker-bundle/.test(u)) window.__lib++; } }; }`;
  const each = async (f, order, sums, seed) => {
    const page = await start('s.rar', fixture(f), { seed });
    for (const name of order) { await tap(page, name); assert.equal(await toast(page), '', f + ': ' + name); assert.equal(await page.textContent('#vName'), name); assert.equal(await crcOf(page), sums[name], f + ': ' + name); await back(page); }
    assert.equal(await page.evaluate(() => window.__lib), 0, 'libarchive has no part in it'); quiet(page); return page;
  };
  let page = await each('rar5-solid-best.rar', ['samples.raw', 'noise.bin', 'text.txt', 'tiny.txt', 'code.bin'], SOLID, WATCH + LIB + MARKS);          // the same files as in the RAR4 archives
  assert.deepEqual(await page.evaluate(() => window.__marks), [false, true, true, true, true], 'it does not go on where it was'); await page.context().close();
  // libarchive called these damaged. The checksums are those in the archives
  for (const [f, order, sums] of [['rar5-window-history.rar', ['shrink.bin', 'first.bin', 'grow.bin', 'shrink.bin'], WINDOW1], ['rar5-window-shrink.rar', ['b.txt', 'a.txt', 'b.txt'], WINDOW2]]) await (await each(f, order, sums, WATCH + LIB)).context().close();
  page = await start('a.rar', fixture('rar5-loop-bug.rar')); await page.locator('.arc-list li').first().click();
  await page.waitForFunction(() => /buzilgan/.test((document.querySelector('.toast') || {}).textContent), null, { timeout: 5000 }); quiet(page); await page.context().close();
  // locked, with a password for each file, and more than the window
  const M = 2 ** 20; let all = Buffer.alloc(0); const made = [];
  for (const [name, size, dict, more] of [['1.zzz', 9 * M, 4, { pw: PW, salt: '1' }], ['2.zzz', 5 * M, 0, { pw: PW, salt: '2' }], ['3.zzz', 9000, 5, {}]]) { const z = lz5(size, 2 * M, name, { before: all }); all = Buffer.concat([all, z.data]); made.push({ name, data: z.data, packed: z.packed, method: 3, dict, solid: made.length > 0, ...more }); }
  page = await start('q.rar', rar5(made, { solid: true }), { seed: WATCH }); await tap(page, '3.zzz'); assert.match(await app.text(page), ASK); await enter(page, PW);
  for (const k of [2, 1, 0, 2]) { if (k !== 2 || await page.textContent('#vName') === 'q.rar') await tap(page, made[k].name); assert.equal(await page.textContent('#vName'), made[k].name); assert.equal(await got(page), sha256(made[k].data)); await back(page); }
  quiet(page); await page.context().close();
  // with something else in place of its end it is left to libarchive, which does go round for ever: Back ends that, and the next file opens
  page = await start('l.rar', Buffer.concat([fixture('rar5-loop-bug.rar').subarray(0, -7), Buffer.alloc(4), Buffer.from([3, 9, 0, 0])]), { seed: LIBS });
  await page.locator('.arc-list li').first().click(); await page.waitForTimeout(3000); assert.equal(await page.evaluate(() => !!document.querySelector('#vbody .loading') && window.__libs), 1, 'it came to an end: the test proves nothing');
  await page.evaluate(() => { window.bitikBack(); }); assert.equal(await page.evaluate(() => window.__libs), 0, 'it goes on after Back');
  await give(page, 'y.rar', rar5(files())); await shows(page, 'salom.txt', 'salom dunyo'); quiet(page); await page.context().close();
});

test('a later part of an archive under another name: it is said what it is; a damaged header that only looks so is not believed', { timeout: 120000 }, async () => {
  const x = [{ name: 'davomi.txt', data: 'davomi', splitBefore: true }], five = more => rar5(files(more.pw), { volume: true, volumeNo: 1, ...more });
  const flip = (b, at) => { const c = Buffer.from(b); c[at] ^= 1; return c; }, four = rar4(files(), { volume: true, later: true }), begun = rar4(x, { volume: true });
  for (const [what, buf, says] of [['RAR5', five({}), MULTI], ['RAR5, locked files', five({ pw: PW }), MULTI], ['RAR4', four, MULTI], ['RAR4, locked files', rar4(files(PW), { volume: true, later: true }), MULTI],
    ['RAR4 that begins in the middle of a file', begun, MULTI], ['RAR4, the header of the archive damaged', flip(four, 7), null], ['RAR4, the header of the file damaged', flip(begun, 20), null], ['the first part', rar4(files(), { volume: true }), null], ['RAR5, the first part', rar5(files(), { volume: true }), null]]) {
    const page = await start('x.rar', buf), text = await app.text(page); if (says) assert.match(text, says, what); else assert.doesNotMatch(text, MULTI, what); quiet(page); await page.context().close();
  }
});

test('two files of one name: both are in the list, and each opens its own content', { timeout: 180000 }, async () => {
  const rows = page => page.locator('.arc-list li'), open = async (page, n) => { await rows(page).nth(n).click(); await page.waitForTimeout(80); await idle(page); };
  const two = pw => [{ name: 'papka/bir.txt', data: 'birinchi', pw }, { name: 'papka/bir.txt', data: 'ikkinchisi uzunroq', pw }, { name: 'uch.txt', data: 'uchinchi' }];
  for (const make of [rar5, rar4]) for (const pw of [undefined, PW]) {
    const page = await start('2.rar', make(two(pw))); await tap(page, 'papka'); assert.deepEqual(await names(page), ['bir.txt', 'bir.txt']);
    if (pw) { await open(page, 1); await enter(page, pw); assert.equal(await app.text(page), 'ikkinchisi uzunroq', 'after the password'); await back(page); }
    for (const [n, text] of [[0, 'birinchi'], [1, 'ikkinchisi uzunroq'], [0, 'birinchi']]) { await open(page, n); assert.equal(await app.text(page), text, make.name); await back(page); }
    quiet(page); await page.context().close();
  }
  // versions of one file are told apart by their number, as RAR does it
  const page = await start('v.rar', rar5([{ name: 'bir.txt', data: 'eski', old: 1 }, { name: 'bir.txt', data: 'yangi' }]));
  assert.deepEqual((await names(page)).sort(), ['bir.txt', 'bir.txt;1']); await shows(page, 'bir.txt;1', 'eski'); await page.context().close();
});

test('an archive that is left to libarchive: what came out is compared with the entry of its name', { timeout: 120000 }, async () => {
  // something else in place of the end: the headers cannot be read to it. Of the same size: one without a checksum (RAR5), and one that is damaged
  const flip = b => { const c = Buffer.from(b); c[1] ^= 1; return c; }, same = n => 'o\'n besh harf' + n, junk = make => b => Buffer.concat([b.subarray(0, make === rar5 ? -8 : -7), make === rar5 ? block5(b) : Buffer.alloc(40)]);
  const block5 = () => { const h = Buffer.from([3, 9, 0, 0]), b = Buffer.alloc(8); b.writeUInt32LE((crc32(h) ^ 1) >>> 0); h.copy(b, 4); return b; };          // a block with a wrong checksum
  for (const make of [rar5, rar4]) {
    const more = make === rar5 ? [{ name: 'belgisiz.txt', data: same(3), noCrc: true }] : [];
    const page = await start('l.rar', junk(make)(make([{ name: 'butun.txt', data: same(1) }, { name: 'buzuq.txt', data: same(2), spoil: flip }, ...more]))); await page.waitForTimeout(100);
    assert.equal((await names(page)).length, 2 + more.length, make.name); await shows(page, 'butun.txt', same(1));
    await tap(page, 'buzuq.txt'); assert.match(await toast(page), DAMAGED, make.name); assert.equal(await page.textContent('#vName'), 'l.rar');
    if (more.length) await shows(page, 'belgisiz.txt', same(3)); await page.context().close();
  }
});

test('RAR5 made from a stream, which does not say how long the file is: it opens, stored or packed', { timeout: 60000 }, async () => {
  const flip = b => { const c = Buffer.from(b); c[3] ^= 1; return c; }, solid = fixture('rar5-solid.rar');
  const page = await start('u.rar', rar5([{ name: 'oqim.txt', data: 'uzunligi aytilmagan', unsized: true }, { name: 'buzuq.txt', data: 'uzunligi aytilmagan', unsized: true, spoil: flip }, { name: 'oddiy.txt', data: 'oddiy' },
    { name: 'siqilgan.zzz', size: 4096, packed: solid.subarray(68, 445), method: 5, dict: 3, crc: 2115220166, unsized: true }]), { seed: WATCH });
  assert.equal((await names(page)).length, 4); await shows(page, 'oqim.txt', 'uzunligi aytilmagan'); await shows(page, 'oddiy.txt', 'oddiy');
  await tap(page, 'buzuq.txt'); assert.match(await toast(page), DAMAGED);
  await tap(page, 'siqilgan.zzz'); assert.equal(await page.textContent('#vName'), 'siqilgan.zzz'); assert.equal(await crcOf(page), 2115220166); await back(page);
  quiet(page); await page.context().close();
});

test('some files locked, some not: the list first, the password with the first locked file; names in Cyrillic; links to a file', { timeout: 180000 }, async () => {
  for (const make of [rar5, rar4]) {
    const page = await start('m.rar', make([{ name: 'bosh.txt', data: '', pw: PW }, { name: 'ochiq.txt', data: 'ochiq fayl' }, ...files(PW)]));
    assert.equal(await asks(page), 0); assert.equal((await names(page)).length, 4);
    await shows(page, 'ochiq.txt', 'ochiq fayl');
    await tap(page, 'salom.txt'); assert.match(await app.text(page), ASK); assert.doesNotMatch(await app.text(page), /notöğri|boşqa/);
    await enter(page, 'xato'); assert.match(await app.text(page), /Parol notöğri/);
    await back(page); assert.equal((await names(page)).length, 4, 'Back from the question returns to the list');
    await tap(page, 'salom.txt'); await enter(page, PW); assert.equal(await app.text(page), 'salom dunyo', 'the file that was tapped opens'); await back(page);
    await tap(page, 'papka'); await shows(page, 'ikki.txt', 'ikkinçi fayl\n'.repeat(400)); await back(page);          // the same password: not asked for again
    await tap(page, 'bosh.txt'); assert.equal(await toast(page), ''); assert.equal(await page.textContent('#vName'), 'bosh.txt');
    quiet(page); await page.context().close();
  }
  for (const make of [rar5, rar4]) {          // all of them locked: there is nothing to see first, and an empty file proves nothing
    const page = await start('e.rar', make([{ name: 'bosh.txt', data: '', pw: PW }, ...files(PW)]));
    assert.equal(await asks(page), 1); await enter(page, 'xato'); assert.match(await app.text(page), /Parol notöğri/);
    await enter(page, PW); await shows(page, 'salom.txt', 'salom dunyo'); await page.context().close();
  }
  let page = await start('k.rar', rar4([{ name: name4('Ўзбек ҳужжат.txt', Buffer.from('_____ ______.txt')), unicode: true, data: 'nomi kirill', pw: PW }]));
  await enter(page, PW); await shows(page, 'Ўзбек ҳужжат.txt', 'nomi kirill'); await page.context().close();
  page = await start('l.rar', rar5([{ name: 'Ўзбек.txt', data: 'bir marta', pw: PW }, { name: 'nusxa.txt', size: 9, link: [5, 'Ўзбек.txt'] }, { name: 'yol', link: [1, '../../etc'] }]));
  await enter(page, PW); assert.deepEqual(await names(page), ['nusxa.txt', 'Ўзбек.txt']); await shows(page, 'nusxa.txt', 'bir marta'); await page.context().close();
});

test('some files under an encryption that Bitik cannot open: the others open, and such a file says why it does not', { timeout: 180000 }, async () => {
  const open = [{ name: 'ochiq.txt', data: 'ochiq fayl' }, { name: 'papka/ochiq2.txt', data: 'ikkinchi ochiq fayl' }];
  for (const [what, buf] of [['RAR 2', rar4([...files(PW, { version: 20 }), ...open.map(e => ({ ...e, version: 20 }))])], ['2^24 rounds', rar5([open[0], ...files(PW, { claim: 24 }), open[1]])]]) {
    const page = await start('m.rar', buf);
    assert.equal(await asks(page), 0, what); assert.deepEqual(await names(page), ['papka', 'ochiq.txt', 'salom.txt'], what);
    await shows(page, 'ochiq.txt', 'ochiq fayl');
    await tap(page, 'salom.txt'); assert.match(await toast(page), CIPHER, what); assert.equal(await asks(page), 0, what + ': no password can help'); assert.equal(await page.textContent('#vName'), 'm.rar');
    await tap(page, 'papka'); await shows(page, 'ochiq2.txt', 'ikkinchi ochiq fayl'); await tap(page, 'ikki.txt'); assert.match(await toast(page), CIPHER, what);
    assert.deepEqual(await page.evaluate(() => BitikErr.entries()), [], 'no fault of the app'); quiet(page); await page.context().close();
  }
  // beside one that a password does open: only that one is asked about
  let page = await start('u.rar', rar4([...open, { name: 'eski.txt', data: 'eski', version: 20, pw: PW }, { name: 'yangi.txt', data: 'yangi', pw: PW }]));
  await tap(page, 'eski.txt'); assert.match(await toast(page), CIPHER); await tap(page, 'yangi.txt'); await enter(page, PW); assert.equal(await app.text(page), 'yangi');
  await back(page); await tap(page, 'eski.txt'); assert.match(await toast(page), CIPHER); await page.context().close();
  // packed by RAR 2: libarchive takes it for damage, which it need not be. A stored one that is damaged is
  const flip = b => { const c = Buffer.from(b); c[0] ^= 1; return c; }, four = fixture('rar3-seektest.rar');
  page = await start('p.rar', rar4([{ name: 'siqilgan.txt', data: 'x'.repeat(2048), packed: crypto.createHash('shake256', { outputLength: 90 }).update('rar 2').digest(), method: 5, version: 20 }, { name: 'buzuq.txt', data: 'buzuq', version: 20, spoil: flip }, { name: 'son.txt', data: NUMBERS, packed: four.subarray(64, 154), method: 5, dict: 1 }, ...files(PW, { version: 20 })]));
  await tap(page, 'siqilgan.txt'); assert.match(await toast(page), METHOD); await tap(page, 'buzuq.txt'); assert.match(await toast(page), DAMAGED);
  await shows(page, 'son.txt', NUMBERS); await page.context().close();
  // nothing in it is open, but for an empty file: as before, the reason and no list
  page = await start('e.rar', rar4([{ name: 'bosh.txt', data: '' }, ...files(PW, { version: 20 })]));
  assert.match(await app.text(page), CIPHER); assert.equal(await asks(page), 0); assert.equal((await names(page)).length, 0); await page.context().close();
});

test('passwords in Cyrillic and in the new Uzbek letters, and one of more than 28 letters in RAR4', { timeout: 120000 }, async () => {
  for (const pw of ['Пароль ўқғҳ', 'öşçğ ʻ 😀']) for (const make of [rar5, rar4]) {
    const page = await start('c.rar', make(files(pw), { headerPw: pw }));
    await enter(page, pw); await shows(page, 'salom.txt', 'salom dunyo'); await page.context().close();
  }
  // RAR uses the first 127 characters: whoever locked the archive with 140 can open it with 140
  const long = 'q'.repeat(140), five = await start('q.rar', rar5(files(long.slice(0, 127)), { headerPw: long.slice(0, 127) }));
  await enter(five, long); await shows(five, 'salom.txt', 'salom dunyo'); await five.context().close();
  const page = await start('u.rar', fixture('rar4-long-password.rar'));
  await enter(page, LONG); await shows(page, 'uzun.txt', 'uzun parol bilan'); await page.context().close();
});

test('a right password is never called wrong: damaged files, no check value, a damaged check value', { timeout: 240000 }, async () => {
  const flip = b => { const c = Buffer.from(b); c[c.length >> 1] ^= 1; return c; };
  // stored: the checksum says it. The whole file stays in the list, the others open
  let page = await start('d.rar', rar5([{ name: 'buzuq.txt', data: 'x'.repeat(100), pw: PW, spoil: flip }, ...files(PW)]));
  await enter(page, PW); await tap(page, 'buzuq.txt');
  assert.match(await toast(page), DAMAGED); assert.equal(await asks(page), 0);
  await shows(page, 'salom.txt', 'salom dunyo'); await page.context().close();
  // packed: what comes out of it is not the file, or nothing does
  const four = fixture('rar3-seektest.rar'), five = fixture('rar5-solid.rar');
  page = await start('d.rar', rar5([{ name: 'buzuq.txt', size: 4096, packed: five.subarray(68, 445), method: 5, dict: 3, pw: PW, spoil: flip }]));
  await enter(page, PW); await tap(page, 'buzuq.txt'); assert.match(await toast(page), DAMAGED); await page.context().close();
  // RAR4 says nothing about the password: one damaged file must not lock the archive, and where nothing else is there, both are named
  page = await start('d.rar', rar4([{ name: 'a.txt', data: 'kichik', pw: PW, spoil: flip }, ...files(PW)]));
  await enter(page, PW); await shows(page, 'salom.txt', 'salom dunyo');
  await tap(page, 'a.txt'); assert.match(await app.text(page), UNSURE, 'the same salt as a file that this password opened, which proves nothing'); await back(page);
  await shows(page, 'salom.txt', 'salom dunyo'); await page.context().close();
  page = await start('d.rar', rar4([{ name: 'a.txt', data: 'uzunroq matn, kattaroq fayl', pw: PW, spoil: flip, salt: '2' }, { name: 'b.txt', data: 'b', pw: PW }]));
  await enter(page, PW); await tap(page, 'a.txt'); assert.match(await app.text(page), UNSURE, 'another salt');
  await back(page); assert.equal((await names(page)).length, 2);
  await page.context().close();
  page = await start('d.rar', rar4([{ name: 'son.txt', data: NUMBERS, packed: four.subarray(64, 154), method: 5, dict: 1, pw: PW, spoil: flip }]));
  await enter(page, PW); assert.match(await app.text(page), UNABLE); await page.context().close();
  // RAR5 without a check value, or with one that is damaged itself
  for (const check of [false, 'broken']) for (const mac of [true, false]) {
    page = await start('n.rar', rar5(files(PW, { check, mac })));
    await enter(page, 'xato'); assert.match(await app.text(page), UNSURE, 'check ' + check);
    await enter(page, PW); await shows(page, 'salom.txt', 'salom dunyo'); await page.context().close();
  }
  page = await start('n.rar', rar5(files(PW), { headerPw: PW, check: false }));
  await enter(page, 'xato'); assert.match(await app.text(page), UNSURE);
  await enter(page, PW); await shows(page, 'salom.txt', 'salom dunyo'); await page.context().close();
});

test('many wrong passwords on small packed files: none is taken for right', { timeout: 300000 }, async () => {
  /* Random bytes for a packed file: that is what a wrong password makes of any. Some of them unpack to a whole file. The same bytes
     are also a damaged file, or one packed in an unknown way, whose password is right: what is said has to be true of it too. */
  const noise = n => crypto.createHash('shake256', { outputLength: n }).update('k' + n).digest();
  const one = (make, size, n, more) => make([{ name: 'a.txt', data: 'x'.repeat(size), packed: noise(n), method: 3, dict: 1, pw: 'togri', ...more }]);
  for (const [what, buf] of [['RAR4, 60 bytes', one(rar4, 60, 48)], ['RAR4, 1000 bytes', one(rar4, 1000, 500)], ['RAR5, no check value', one(rar5, 60, 48, { check: false, lg2: 4 })], ['RAR5, a damaged one', one(rar5, 1000, 500, { check: 'broken', lg2: 4 })]]) {
    const page = await start('w.rar', buf);
    for (let k = 0; k < 40; k++) { await enter(page, 'xato' + k); assert.match(await app.text(page), UNABLE, what + ': password ' + k); }
    await enter(page, 'togri'); assert.match(await app.text(page), UNABLE, what);
    quiet(page); await page.context().close();
  }
});

test('more passwords in one archive than can be tried: a wrong one is not taken for right', { timeout: 120000 }, async () => {
  const many = Array.from({ length: 70 }, (_, i) => ({ name: i + '.txt', data: 'fayl ' + i, pw: i ? 'p' + i : PW, salt: 's' + i }));
  const page = await start('t.rar', rar5(many));
  await enter(page, 'xato'); assert.match(await app.text(page), UNSURE);          // not "wrong": not all of them were asked
  await enter(page, PW); await shows(page, '0.txt', 'fayl 0');
  await tap(page, '69.txt'); assert.match(await app.text(page), OTHER); await enter(page, 'p69'); assert.equal(await app.text(page), 'fayl 69');
  await page.context().close();
});

test('cut off, one part of several, too large, unknown ways: each is called what it is', { timeout: 240000 }, async () => {
  const cut = (b, n) => b.subarray(0, b.length - n);
  let page = await start('t.rar', cut(rar5(files(PW)), 900));
  await enter(page, PW); assert.match(await toast(page), /Arxiv töliq emas/); await shows(page, 'salom.txt', 'salom dunyo');
  await tap(page, 'papka'); await tap(page, 'ikki.txt'); assert.match(await toast(page), DAMAGED); await page.context().close();
  page = await start('t.rar', rar5(files(PW), { headerPw: PW }).subarray(0, 100));
  await enter(page, PW); assert.match(await app.text(page), BROKEN); await page.context().close();

  for (const make of [rar5, rar4]) {
    page = await start('v.rar', make([...files(PW), { name: 'davomi.txt', data: 'boshi', splitAfter: true, pw: PW }], { volume: true }));
    await enter(page, PW); await shows(page, 'salom.txt', 'salom dunyo');
    await tap(page, 'davomi.txt'); assert.match(await toast(page), SPLIT); await page.context().close();
  }
  page = await start('v.rar', rar5(files(PW), { volume: true, volumeNo: 2, headerPw: PW }));
  await enter(page, PW); assert.match(await app.text(page), MULTI); await page.context().close();

  page = await start('b.rar', rar5([{ name: 'katta.bin', data: 'x', size: 301 * 2 ** 20, pw: PW }, ...files(PW)]));
  await enter(page, PW); await tap(page, 'katta.bin'); assert.match(await toast(page), BIG); await page.context().close();
  page = await start('b.rar', rar5([{ name: 'yolgon.txt', data: 'x', size: 200 * 2 ** 20, pw: PW }, { name: 'uzoq.txt', data: 'x', packSize: 2 ** 40, pw: PW }], { noEnd: true }));
  await enter(page, PW); await tap(page, 'yolgon.txt'); assert.match(await toast(page), DAMAGED);
  await tap(page, 'uzoq.txt'); assert.match(await toast(page), DAMAGED); await page.context().close();

  page = await start('w.rar', rar5([{ name: 'rar7.txt', data: 'x', version: 1, method: 3, pw: PW }, ...files(PW)]));
  await enter(page, PW); await tap(page, 'rar7.txt'); assert.match(await toast(page), METHOD); await page.context().close();
  const model = { name: 'model.txt', data: 'x'.repeat(50), packed: Buffer.from([0xA5, 200, 1, 2, 3, 4, 5, 6]), method: 3 };          // PPMd with 201 MB of memory: more than RAR writes
  page = await start('w.rar', rar4([model, ...files(PW)])); await tap(page, 'model.txt'); assert.match(await toast(page), METHOD); await page.context().close();
  page = await start('w.rar', rar4([{ ...model, pw: PW }, ...files(PW)]));          // locked, it can as well be what a wrong password makes of it
  await enter(page, PW); await tap(page, 'model.txt'); assert.match(await app.text(page), UNABLE); await back(page); await shows(page, 'salom.txt', 'salom dunyo'); await page.context().close();
  // no password can help with these: none is asked for
  for (const [what, name, buf] of [['RAR 2 encryption', 'e.rar', rar4(files(PW, { version: 20 }))], ['7-Zip', 'e.7z', fixture('parol.7z')],
    ['2^24 rounds', 'e.rar', rar5(files(PW, { claim: 24 }))], ['2^255 rounds, names', 'e.rar', rar5(files(PW), { headerPw: PW, claim: 255 })]]) {
    const t = Date.now(); page = await start(name, buf);
    assert.match(await app.text(page), CIPHER, what); assert.equal(await asks(page), 0, what); assert.ok(Date.now() - t < 8000, what + ' kept the phone busy'); await page.context().close();
  }
});

test('nonsense in the headers ends the reading, not the app', { timeout: 240000 }, async () => {
  const base = [rar5(files(PW)), rar4(files(PW)), rar5(files(PW), { headerPw: PW }), rar4(files(PW), { headerPw: PW })];
  const page = await app.open(browser, 'index.html');
  let seed = 7; const rnd = n => { seed = (seed * 1103515245 + 12345) % 2147483648; return seed % n; };
  for (let k = 0; k < 60; k++) {
    const b = Buffer.from(base[k % 4]); for (let i = 0; i < 1 + k % 5; i++) b[(k % 3 ? 8 : 7) + rnd(120)] = rnd(256);
    await give(page, 'x.rar', b);
    if (await asks(page)) await enter(page, PW);
    if (await page.locator('.arc-list li[data-file]').count()) { await page.locator('.arc-list li[data-file]').first().click(); await page.waitForTimeout(30); await idle(page); }
    const t = await app.text(page); assert.ok(t.length || await page.textContent('#vName'), 'nothing on the screen');
    for (let i = 0; i < 4 && await page.locator('#viewer').isVisible(); i++) await back(page);
  }
  quiet(page); await page.context().close();
});

test('files under two passwords: the second is asked for when its file is opened', { timeout: 120000 }, async () => {
  const page = await start('2.rar', rar5([...files(PW), { name: 'boshqa.txt', data: 'boshqa parol', pw: 'ikkinchi', salt: '2' }]));
  await enter(page, 'ikkinchi'); assert.equal((await names(page)).length, 3, 'a password that fits one of the files is right');
  await shows(page, 'boshqa.txt', 'boshqa parol');
  await tap(page, 'salom.txt'); assert.match(await app.text(page), OTHER);
  await enter(page, 'xato'); assert.match(await app.text(page), WRONG);
  await enter(page, PW); assert.equal(await app.text(page), 'salom dunyo'); await back(page);
  await shows(page, 'salom.txt', 'salom dunyo'); await shows(page, 'boshqa.txt', 'boshqa parol');          // both are kept while the archive is open
  await page.context().close();
});

test('two passwords where the archive does not say which file has which: the second is asked for once, and no file comes out of a wrong one', { timeout: 300000 }, async () => {
  const flip = b => { const c = Buffer.from(b); c[c.length >> 1] ^= 1; return c; }, TWO = 'ikkinchi';
  const text = Buffer.from(NUMBERS), four = fixture('rar3-seektest.rar'), five = fixture('rar5-solid.rar');
  const packed4 = { data: text, packed: four.subarray(64, 154), method: 5, dict: 1 }, packed5 = { size: 4096, packed: five.subarray(68, 445), method: 5, dict: 3, crc: 2115220166 };
  /* Every file with a salt of its own, so nothing but trying tells; "teng" shares one with "b2", which says nothing either */
  const set = (packed, more) => [{ name: 'a1.txt', data: 'a1', pw: PW, salt: 'a1' }, { name: 'a2.txt', data: 'birinchi parol ostida', pw: PW, salt: 'a2' },
    { name: 'b1.txt', data: 'ikkinchi parol ostida, bir', pw: TWO, salt: 'b1' }, { name: 'b2.txt', data: 'ikkinchi parol ostida, ikki', pw: TWO, salt: 'b2' }, { name: 'b3.zzz', ...packed, pw: TWO, salt: 'b3' }, { name: 'a3.zzz', ...packed, pw: PW, salt: 'a3' },
    { name: 'teng.txt', data: 'b2 bilan birga yopilgan, buzilgan', pw: TWO, salt: 'b2', spoil: flip }, { name: 'buzuq.txt', data: 'alohida yopilgan va buzilgan', pw: TWO, salt: 'x', spoil: flip }, { name: 'uch.txt', data: 'uchinchi', pw: 'uchinchi', salt: 'c' }].map(e => ({ ...e, ...more }));
  for (const [what, buf] of [['RAR4', rar4(set(packed4))], ['RAR4, some files open', rar4([{ name: 'ochiq.txt', data: 'ochiq' }, ...set(packed4)])], ['RAR5, no check value', rar5(set(packed5, { check: false, lg2: 4 }))]]) {
    const page = await start('2.rar', buf), mixed = /open/.test(what);
    if (mixed) await tap(page, 'a1.txt'); await enter(page, PW); if (mixed) { assert.equal(await app.text(page), 'a1', what); await back(page); }
    const opens = async (name, body) => {
      await tap(page, name); assert.equal(await asks(page), 0, what + ': asked again for ' + name); assert.equal(await toast(page), '', what + ': ' + name);
      assert.equal(await page.textContent('#vName'), name, what); if (body) assert.equal(await app.text(page), body, what); await back(page);
    };
    await opens('a2.txt', 'birinchi parol ostida'); await opens('a3.zzz');
    await tap(page, 'b1.txt'); assert.match(await app.text(page), UNSURE, what); assert.equal(await asks(page), 1);
    await enter(page, 'xato'); assert.match(await app.text(page), UNSURE, what);
    await enter(page, TWO); assert.equal(await app.text(page), 'ikkinchi parol ostida, bir', what); await back(page);          // each Back starts the worker anew
    await opens('b2.txt', 'ikkinchi parol ostida, ikki'); await opens('b3.zzz'); await opens('a2.txt', 'birinchi parol ostida'); await opens('a3.zzz'); await opens('b1.txt', 'ikkinchi parol ostida, bir');
    // damaged: nothing tells that from another password, so both are named and the right password is not called wrong; Back ends the asking, and the rest opens as before
    for (const x of ['teng.txt', 'buzuq.txt']) { await tap(page, x); assert.match(await app.text(page), UNSURE, what); await enter(page, TWO); assert.match(await app.text(page), UNSURE, what); await back(page); assert.equal((await names(page)).length, mixed ? 10 : 9, what); }
    await tap(page, 'uch.txt'); assert.match(await app.text(page), UNSURE, what); await enter(page, TWO); assert.match(await app.text(page), UNSURE, what); await enter(page, 'uchinchi'); assert.equal(await app.text(page), 'uchinchi', what); await back(page);
    await opens('b3.zzz'); await opens('a2.txt', 'birinchi parol ostida'); await opens('uch.txt', 'uchinchi'); if (mixed) await opens('ochiq.txt', 'ochiq');
    quiet(page); await page.context().close();
  }
});

test('one salt, two passwords: a healthy file is not called damaged, its password is asked for', { timeout: 240000 }, async () => {
  const flip = b => { const c = Buffer.from(b); c[c.length >> 1] ^= 1; return c; }, TWO = 'ikkinchi', DATA = 'ikkinchi parol ostida';
  const set = more => [{ name: 'ochiq.txt', data: 'ochiq' }, { name: 'bir.txt', data: 'birinchi parol ostida', pw: PW }, { name: 'ikki.txt', data: DATA, pw: TWO }, { name: 'yana.txt', data: DATA, pw: TWO }, { name: 'buzuq.txt', data: DATA, pw: TWO, spoil: flip }].map(e => ({ ...e, ...more, salt: 's' }));
  for (const [what, buf, asked, bad] of [['RAR5', rar5(set({})), OTHER, null], ['RAR5, no check value', rar5(set({ check: false, lg2: 4 })), UNSURE, UNSURE], ['RAR4', rar4(set({})), UNSURE, UNSURE]]) {
    const page = await start('tuz.rar', buf);
    await tap(page, 'bir.txt'); await enter(page, PW); assert.equal(await app.text(page), 'birinchi parol ostida', what); await back(page);
    await tap(page, 'ikki.txt'); assert.match(await app.text(page), asked, what); assert.equal(await toast(page), '', what);
    await enter(page, TWO); assert.equal(await app.text(page), DATA, what); await back(page);
    await shows(page, 'yana.txt', DATA); await shows(page, 'bir.txt', 'birinchi parol ostida');          // both are known now, also to the next worker
    await tap(page, 'buzuq.txt');
    if (bad) { assert.match(await app.text(page), bad, what); await enter(page, TWO); assert.match(await app.text(page), bad, what); await back(page); }
    else assert.match(await toast(page), DAMAGED, what);          // here the archive says that the password is right
    assert.equal(await asks(page), 0, what); assert.equal((await names(page)).length, 5, what);
    await shows(page, 'ikki.txt', DATA); await shows(page, 'ochiq.txt', 'ochiq'); quiet(page); await page.context().close();
  }
  const page = await start('tuz.rar', fixture('rar5-same-salt.rar'));          // by RAR itself
  await tap(page, 'b.txt'); await enter(page, 'password'); assert.equal(await app.text(page), 'This is from b.txt'); await back(page);
  await tap(page, 'd.txt'); assert.match(await app.text(page), OTHER); await enter(page, 'xato'); assert.match(await app.text(page), WRONG); await back(page);
  await shows(page, 'a.txt', 'This is from a.txt'); await shows(page, 'b.txt', 'This is from b.txt'); await page.context().close();
});

test('"solid": a few bytes that declare hundreds of files of 300 MB before the one that is tapped', { timeout: 60000 }, async () => {
  const z = lz4(5000, 3000), large = n => Array.from({ length: n }, (_, i) => ({ name: `oldin${i}.zzz`, packed: z.packed, data: z.data, size: 300 * 2 ** 20, method: 3, dict: 6, solid: i > 0 }));
  for (const make of [rar4, rar5]) for (const [n, says] of [[1, DAMAGED], [500, /çiqarib bölmadi/]]) {          // the first is tried, and is not what it says
    const page = await start('s.rar', make([...large(n), { name: 'songgi.zzz', packed: z.packed, data: z.data, method: 3, dict: 6, solid: true }], { solid: true }));
    await tap(page, 'songgi.zzz'); assert.match(await toast(page), says, `${make.name}, ${n}`); assert.equal((await names(page)).length, n + 1); quiet(page); await page.context().close();
  }
});

test('ZIP: ZipCrypto and AES as before; the password is tried on a file that is locked', { timeout: 180000 }, async () => {
  for (const enc of ['zipcrypto', 'aes']) for (const first of [[], [{ name: 'ochiq.txt', data: 'ochiq' }], [{ name: 'bosh.txt', data: '' }]]) {
    const page = await start('z.zip', zip([...first, ...files(PW, { enc })])), what = enc + ' ' + (first[0] || {}).name;
    assert.match(await app.text(page), ASK, what);
    await enter(page, 'xato'); assert.match(await app.text(page), WRONG, what);
    await enter(page, PW); await shows(page, 'salom.txt', 'salom dunyo');
    quiet(page); await page.context().close();
  }
});

test('ZIP with two passwords: a file under the other one is said not to come out, and no right password is called wrong', { timeout: 120000 }, async () => {
  for (const enc of ['zipcrypto', 'aes']) {
    const page = await start('ikki.zip', zip([{ name: 'a.txt', data: 'birinchi', enc, pw: PW }, { name: 'g.txt', data: 'ikkinchi parol bilan yopilgan fayl', enc, pw: 'boshqa' }]));
    await enter(page, PW); await shows(page, 'a.txt', 'birinchi');
    await tap(page, 'g.txt');
    assert.equal(await asks(page), 0, enc + ': asked for a password that would be tried on another file');
    assert.equal(await toast(page), 'Bu faylni arxivdan çiqarib bölmadi.', enc); assert.deepEqual(await names(page), ['a.txt', 'g.txt'], enc);
    await shows(page, 'a.txt', 'birinchi'); quiet(page); await page.context().close();
  }
});

test('ZIP: a damaged file is not opened, the others are; also without a password', { timeout: 300000 }, async () => {
  const flip = b => { const c = Buffer.from(b); c[c.length >> 1] ^= 1; return c; }, text = i => ('salom dunyo ' + i + '\n').repeat(60), GENERAL = 'Bu faylni arxivdan çiqarib bölmadi.';
  const ends = { enc: 'aes', spoil: b => { const c = Buffer.from(b); c[c.length - 1] ^= 1; return c; } };          // the code itself, at the very end
  for (const [what, enc, bad, opts] of [['stored', {}], ['packed', { deflate: true }], ['checksum after the file', { stream: true }], ['ZIP64, a program in front', { deflate: true }, {}, { big: true, before: Buffer.alloc(5000, 'MZ') }],
    ['old encryption', { enc: 'zipcrypto' }], ['old encryption, packed', { enc: 'zipcrypto', deflate: true, stream: true }], ['AES, a program in front', { enc: 'aes' }, {}, { before: Buffer.alloc(5000, 'MZ') }], ['AES, packed, ZIP64', { enc: 'aes', deflate: true }, {}, { big: true }], ['AES with a checksum', { enc: 'aes', ae: 1 }], ['AES, only its code', { enc: 'aes' }, ends]]) {
    const page = await start('d.zip', zip([{ name: 'a.txt', data: 'butun', ...enc, pw: PW }, { name: 'buzuq.txt', data: text(1), spoil: flip, ...enc, ...bad, pw: PW }, { name: 'papka/butun.txt', data: text(2), ...enc, pw: PW }, { name: 'bosh.txt', data: '' }], opts));
    if (enc.enc) { assert.equal(await asks(page), 1, what); await enter(page, PW); }
    assert.equal(await asks(page), 0, what); await tap(page, 'buzuq.txt'); assert.match(await toast(page), DAMAGED, what); assert.equal(await page.textContent('#vName'), 'd.zip', what);
    await shows(page, 'a.txt', 'butun'); await tap(page, 'papka'); await shows(page, 'butun.txt', text(2)); await back(page);
    await tap(page, 'bosh.txt'); assert.equal(await page.textContent('#vName'), 'bosh.txt', what + ': an empty file is no damaged one'); await back(page);
    assert.deepEqual(await page.evaluate(() => BitikErr.entries().map(e => e.m)), ['arc damaged'], what); quiet(page); await page.context().close();
  }
  // the smallest file is the one a password is tried on: when that is damaged, the password is not called wrong and the others open
  for (const enc of ['zipcrypto', 'aes']) {
    let page = await start('k.zip', zip([{ name: 'a.txt', data: 'kichik buzuq', enc, pw: PW, spoil: enc === 'aes' ? ends.spoil : b => { const c = Buffer.from(b); c[c.length - 1] ^= 1; return c; } }, ...files(PW, { enc })]));
    await enter(page, 'xato'); assert.match(await app.text(page), /Parol notöğri/, enc); await enter(page, PW); assert.equal(await asks(page), 0, enc);
    await tap(page, 'a.txt'); assert.match(await toast(page), DAMAGED, enc); await shows(page, 'salom.txt', 'salom dunyo'); await page.context().close();
    // it is all there is: AES knows its password; in the old encryption one wrong password in 256 looks right, so both are named
    page = await start('y.zip', zip([{ name: 'a.txt', data: text(3), enc, pw: PW, spoil: flip }])); await enter(page, PW);
    if (enc === 'aes') { await tap(page, 'a.txt'); assert.match(await toast(page), DAMAGED); } else assert.match(await app.text(page), UNSURE);
    await page.context().close();
  }
  // a wrong password that the old encryption takes for right: nothing is shown, and the file is not called damaged
  for (const deflate of [false, true]) {
    const one = zip([{ name: 'ochiq.txt', data: 'ochiq' }, { name: 'a.txt', data: text(4), enc: 'zipcrypto', pw: PW, deflate }]), page = await start('w.zip', one); let k = 0;
    for (; k < 3000 && await asks(page); k++) await page.evaluate(async pw => { document.querySelector('#pwIn').value = pw; document.querySelector('#pwForm button').click(); await new Promise(ok => { const t = setInterval(() => { if (!document.querySelector('#vbody .loading')) { clearInterval(t); ok(); } }, 4); }); }, 'x' + k);
    assert.equal(await asks(page), 0, 'no such password in ' + k); await tap(page, 'a.txt'); assert.equal(await toast(page), GENERAL); await shows(page, 'ochiq.txt', 'ochiq'); await page.context().close();
  }
});

test('ZIP: a file that is whole opens, whatever the program that wrote the archive made of its checksums', { timeout: 240000 }, async () => {
  const text = 'butun fayl matni\n'.repeat(30), wrong = 0x12345678;
  for (const [what, e, opts] of [['checksum after the file, as macOS has it', { stream: true, deflate: true }], ['no checksum in the directory', { dirCrc: 0 }], ['a wrong one in the directory, the right one in front of the file', { dirCrc: wrong }], ['a wrong one in front', { localCrc: wrong }],
    ['AES with nothing but its code', { enc: 'aes' }], ['AES, a checksum where there should be none', { enc: 'aes', dirCrc: wrong }], ['AES with a checksum', { enc: 'aes', ae: 1, deflate: true }], ['AES said to have one, which is empty', { enc: 'aes', ae: 1, dirCrc: 0, localCrc: 0 }], ['old encryption, checksum after the file', { enc: 'zipcrypto', stream: true }], ['ZIP64', { deflate: true, stream: true }, { big: true }], ['a program in front', {}, { before: Buffer.alloc(70000, 'MZ') }]]) {
    const page = await start('b.zip', zip([{ name: 'bosh.txt', data: '', ...(e.stream ? { stream: true } : {}) }, { name: 'butun.txt', data: text, pw: PW, ...e }, { name: '__MACOSX/._butun.txt', data: 'mac', stream: true }], opts));
    if (e.enc) await enter(page, PW); await shows(page, 'butun.txt', text); await tap(page, 'bosh.txt'); assert.equal(await page.textContent('#vName'), 'bosh.txt', what); quiet(page); await page.context().close();
  }
  // one name twice, and names that are not in UTF-8: the checksum that belongs to the file is found
  const twice = more => zip([{ name: 'ikki.txt', data: 'birinchisi', ...more }, { name: 'ikki.txt', data: 'ikkinchi!!', ...more }, { name: 'x.txt', data: 'boshqa', ...more }]);
  for (const more of [{}, { enc: 'aes', pw: PW }, { enc: 'zipcrypto', pw: PW }]) {
    const page = await start('t.zip', twice(more)); if (more.enc) await enter(page, PW); await tap(page, 'ikki.txt'); assert.match(await app.text(page), /^(birinchisi|ikkinchi!!)$/); await page.context().close();
  }
  for (const enc of [undefined, 'zipcrypto', 'aes']) {
    const page = await start('n.zip', zip([{ name: Buffer.from([0x93, 0xa7, 0xa1, 0x2e, 0x74, 0x78, 0x74]), data: 'nomi eski kodda', enc, pw: PW }, { name: 'x.txt', data: 'x', enc, pw: PW }])); if (enc) await enter(page, PW);
    await page.locator('.arc-list li').nth(0).click(); await idle(page); const first = await app.text(page); await back(page); await page.locator('.arc-list li').nth(1).click(); await idle(page);
    assert.deepEqual([first, await app.text(page)].sort(), ['nomi eski kodda', 'x'], enc); await page.context().close();
  }
});

test('7z compares its checksums itself: a damaged file is called so; one that a tar ends in the middle of too', { timeout: 120000 }, async () => {
  const flip = b => { const c = Buffer.from(b); c[c.length >> 1] ^= 1; return c; }, set = ['a', 'b', 'c'].map(n => ({ name: n + '.txt', data: (n + ' fayl matni\n').repeat(50) }));
  let page = await start('s.7z', sevenZip(set, { spoil: flip }));
  await tap(page, 'b.txt'); assert.match(await toast(page), DAMAGED); await shows(page, 'a.txt', set[0].data); await shows(page, 'c.txt', set[2].data); await page.context().close();
  page = await start('s.7z', sevenZip(set)); await shows(page, 'b.txt', set[1].data); await page.context().close();
  page = await start('kesik.tar', tar(set).subarray(0, 512 * 4 + 200)); await shows(page, 'a.txt', set[0].data); await tap(page, 'b.txt'); assert.match(await toast(page), DAMAGED, 'cut off in the middle of a file'); await page.context().close();
});

/* bzip2 and xz are written by Python, which makes the samples too */
const python = (code, b) => cp.execFileSync('python3', ['-I', '-c', 'import sys, bz2, lzma\nd = sys.stdin.buffer.read()\nsys.stdout.buffer.write(' + code + ')'], { input: b, maxBuffer: 2 ** 26 });
const bz2 = b => python('bz2.compress(d)', b), xz = b => python('lzma.compress(d, preset=0)', b), gz = (b, o) => zlib.gzipSync(b, o);
const BAD = 'Arxiv buzilgan: uni oçib bölmaydi.', NONE = /Arxivni oçib bölmadi: fayl buzilgan yoki bu arxiv turi/, EMPTY = /Arxiv böş/, CUT = /Arxiv töliq emas/;

test('.tar.gz: its checksum is compared before it is listed; what is healthy opens as before', { timeout: 240000 }, async () => {
  const set = ['a', 'b'].map(n => ({ name: n + '.txt', data: (n + ' fayl matni\n').repeat(50) })), t = tar(set), plain = gz(t, { level: 0 });
  // one byte of a file: gzip knows, tar and libarchive do not
  const bad = Buffer.from(plain); bad[bad.indexOf('b fayl')] ^= 1;
  let page = await start('x.tar.gz', bad); assert.ok((await app.text(page)).includes(BAD)); assert.equal((await names(page)).filter(n => /txt/.test(n)).length, 0);
  assert.equal(await page.textContent('#vName'), 'x.tar.gz'); assert.deepEqual(await page.evaluate(() => BitikErr.entries().map(e => e.m)), ['arc damaged']); await page.context().close();
  const old = `delete window.DecompressionStream;`;
  for (const [what, buf, seed] of [['one gzip', gz(t)], ['several in a row', Buffer.concat([gz(t.subarray(0, 700)), gz(t.subarray(700))])], ['zeros after it', Buffer.concat([gz(t), Buffer.alloc(4096)])], ['something after it', Buffer.concat([gz(t), Buffer.from('axlat')])], ['an old WebView', gz(t), old]]) {
    page = await start('x.tar.gz', buf, { seed }); assert.deepEqual(await names(page), ['a.txt', 'b.txt'], what); assert.equal(await toast(page), '', what); assert.equal(await page.textContent('#vName'), 'x.tar.gz', what);
    await tap(page, 'b.txt'); assert.equal(await app.text(page), set[1].data.replace(/\s+/g, ' ').trim(), what); assert.match(await page.textContent('#vMeta'), /x\.tar\.gz/, what);
    await back(page); assert.deepEqual(await names(page), ['a.txt', 'b.txt'], what); await back(page); assert.equal(await page.locator('#viewer').isHidden(), true, what); quiet(page); await page.context().close();
  }
  // after Android stopped the app: the file in it again, and Back to the list
  page = await app.open(browser, 'index.html', { seed: PHONE.replace('maxfiy.rar', 'x.tar.gz') }); await page.route(/\/__file\//, r => r.fulfill({ status: 200, body: gz(t) }));
  assert.equal(await page.evaluate(() => window.bitikRestore(JSON.stringify({ uri: 'content://t/1', path: ['b.txt'] }))), 'opened'); await page.waitForFunction(() => document.querySelector('#vName').textContent === 'b.txt');
  assert.equal(await page.evaluate(() => window.__calls.filter(c => c[0] === 'setOpenDoc').pop()[2]), '["b.txt"]'); await back(page); assert.deepEqual(await names(page), ['a.txt', 'b.txt']); await page.context().close();
});

test('an archive that cannot be listed is not called empty, and one without its end is said to be cut', { timeout: 240000 }, async () => {
  const noise = n => crypto.createHash('shake256', { outputLength: 600000 }).update(n).digest('hex'), t = tar([{ name: 'a.txt', data: 'butun' }, { name: 'b.txt', data: noise('b') }, { name: 'c.txt', data: noise('c') }]);
  const cut = (b, part) => b.subarray(0, Math.floor(b.length * part)), one = { gz: gz(t), bz2: bz2(t), xz: xz(t) };
  for (const [ext, b] of Object.entries(one)) {
    let page = await start('x.tar.' + ext, b); assert.deepEqual(await names(page), ['a.txt', 'b.txt', 'c.txt'], ext); assert.equal(await toast(page), '', ext); await page.context().close();
    page = await start('x.tar.' + ext, cut(b, .7)); assert.match(await toast(page), CUT, ext); assert.ok((await names(page)).includes('a.txt'), ext); await shows(page, 'a.txt', 'butun'); await page.context().close();
    page = await start('x.tar.' + ext, b.subarray(0, 150)); assert.match(await app.text(page), NONE, ext + ': nothing could be read'); assert.doesNotMatch(await app.text(page), EMPTY); await page.context().close();
  }
  for (const [name, b] of [['x.tar', noise('x')], ['x.tar.bz2', Buffer.from(one.bz2).fill(7, 40, 4000)], ['x.7z', sevenZip([{ name: 'a.txt', data: 'a' }]).subarray(0, -5)]]) {
    const page = await start(name, Buffer.from(b)); assert.match(await app.text(page), NONE, name); await page.context().close();
  }
  // nothing in it, or only a folder: that is no fault. And the end of a tar that some programs leave out is not missed
  const zeros = Buffer.alloc(10240), folder = tar([{ name: 'papka/', dir: true }]);
  for (const [name, b] of [['x.tar', zeros], ['x.tar.gz', gz(zeros)], ['x.tar.bz2', bz2(zeros)], ['x.tar.xz', xz(zeros)], ['x.7z', Buffer.from('377abcaf271c00048d9bd50f0000000000000000000000000000000000000000', 'hex')], ['x.zip', zip([])], ['p.tar', folder], ['p.tar.gz', gz(folder)], ['p.tar.bz2', bz2(folder)], ['p.tar.xz', xz(folder)]]) {
    const page = await start(name, b); assert.match(await app.text(page), EMPTY, name); assert.equal(await toast(page), '', name); await page.context().close();
  }
  const page = await start('x.tar', t.subarray(0, -1024)); assert.equal((await names(page)).length, 3); assert.equal(await toast(page), ''); await page.context().close();
});

test('an empty archive of any kind is no fault, and a RAR of which nothing can be read is not called empty', { timeout: 120000 }, async () => {
  const cab = Buffer.alloc(36); cab.write('MSCF'); cab.writeUInt32LE(36, 8); cab.writeUInt32LE(36, 16); cab.writeUInt16LE(0x103, 24);          // no folder and no file
  const iso = Buffer.alloc(18 * 2048); iso.fill(0x90, 0, 512); [1, 255].forEach((t, i) => { iso[(16 + i) * 2048] = t; iso.write('CD001\x01', (16 + i) * 2048 + 1, 'latin1'); });          // starts like a disk, as those for a USB stick do
  const noise = Buffer.from('axlat '.repeat(9000)), some = Buffer.from(cab); some[28] = 1;
  const rar = [rar5, rar4].map(make => make([{ name: 'a.txt', data: 'a' }])), after = [8, 7];
  for (const [name, b, what] of [['x.cab', cab, EMPTY], ['x.iso', iso, EMPTY], ['x.lzh', Buffer.alloc(1), EMPTY], ['x.cab', some, NONE], ['x.cab', noise, NONE], ['x.iso', noise, NONE], ['x.lzh', noise, NONE], ['x.rar', noise, NONE],
    ...rar.map((b, i) => ['x.rar', Buffer.concat([b.subarray(0, after[i]), noise]), NONE]), ...rar.map((b, i) => ['x.rar', b.subarray(0, after[i] + 5), NONE]), ['x.rar', rar5([]), EMPTY], ['x.rar', rar4([]), EMPTY]]) {
    const page = await start(name, b), label = name + ' ' + b.length + ' ' + b.subarray(0, 12).toString('hex'); assert.match(await app.text(page), what, label); quiet(page); await page.context().close();
  }
});

test('.gz and .tgz: several gzips in a row, or something after them, open; a damaged or cut one does not', { timeout: 240000 }, async () => {
  const noise = crypto.createHash('shake256', { outputLength: 300000 }).update('gz').digest('base64'), magic = Buffer.from('1f8b08'.repeat(40) + '1f8b', 'hex'), junk = [Buffer.alloc(1), Buffer.alloc(5000), Buffer.from('axlat '.repeat(30)), Buffer.from([0x1f, 0x8b, 9]), Buffer.from([0x1f])];
  // what gives the place of the next gzip away stands in the first one too, stored as it is; and pieces that are longer than one step
  const parts = [Buffer.concat([Buffer.from('boş '), magic]), Buffer.alloc(0), Buffer.from(noise), Buffer.from('oxiri')], many = parts.map((b, i) => gz(b, { level: i ? 6 : 0 })), all = Buffer.concat(parts);
  const blocks = Array.from({ length: 300 }, (_, i) => 'qator ' + i + '\n'), sum = b => crypto.createHash('sha256').update(b).digest('hex');
  const page = await app.open(browser, 'index.html');
  await page.evaluate(() => { const make = URL.createObjectURL; URL.createObjectURL = b => { window.__blob = b; return make.call(URL, b); }; });
  const opens = async (what, buf, want) => {
    await page.evaluate(() => { window.__blob = null; }); await give(page, 'x.txt.gz', buf); assert.equal(await page.textContent('#vName'), 'x.txt', what); assert.match(await page.textContent('#vMeta'), /x\.txt\.gz/, what);
    assert.equal(await page.evaluate(async () => { const h = await crypto.subtle.digest('SHA-256', await window.__blob.arrayBuffer()); return Array.from(new Uint8Array(h), x => x.toString(16).padStart(2, '0')).join(''); }), sum(want), what);
    await back(page); assert.equal(await page.locator('#viewer').isHidden(), true, what);
  };
  await opens('one', many[2], parts[2]); await opens('several', Buffer.concat(many), all); await opens('300 in a row', Buffer.concat(blocks.map(b => gz(b))), Buffer.from(blocks.join('')));
  for (const j of junk) { await opens('one and ' + j.length + ' bytes', Buffer.concat([many[2], j]), parts[2]); await opens('several and ' + j.length + ' bytes', Buffer.concat([...many, j]), all); }
  // a checksum of one of them, and an end that is missing
  const flip = (b, at) => { const c = Buffer.from(b); c[c.length + at] ^= 1; return c; };
  for (const [what, buf] of [['the first', [flip(many[0], -8), many[2]]], ['the last', [many[0], flip(many[3], -8)]], ['cut', [many[0], many[2].subarray(0, -9)]], ['one, and zeros', [flip(many[2], -8), Buffer.alloc(600)]]]) {
    await give(page, 'x.txt.gz', Buffer.concat(buf)); assert.match(await app.text(page), NONE, what); assert.equal(await page.textContent('#vName'), 'x.txt.gz', what); await back(page);
  }
  // together they are too large, though no one of them is
  const big = gz(Buffer.alloc(160 * 2 ** 20)); await give(page, 'x.txt.gz', Buffer.concat([big, big])); assert.match(await app.text(page), /Fayl juda katta/); await back(page);
  // Back while it is unpacked
  await page.setInputFiles('#fileIn', { name: 'x.txt.gz', mimeType: 'application/gzip', buffer: Buffer.concat(Array(20000).fill(gz('a'))) }); await page.waitForTimeout(150); assert.equal(await page.locator('#vbody .loading').count(), 1);
  await page.evaluate(() => { window.bitikBack(); }); await page.waitForTimeout(1500); assert.equal(await page.locator('#viewer').isHidden(), true); quiet(page); await page.context().close();
  // .tgz is .tar.gz
  const t = tar([{ name: 'a.txt', data: 'a matni' }, { name: 'b.txt', data: noise }]);
  for (const [what, b] of [['one', gz(t)], ['several', Buffer.concat([gz(t.subarray(0, 700)), gz(t.subarray(700))])], ['something after it', Buffer.concat([gz(t), Buffer.from('axlat')])]]) {
    const p = await start('x.tgz', b); assert.deepEqual(await names(p), ['a.txt', 'b.txt'], what); assert.equal(await p.textContent('#vName'), 'x.tgz', what); assert.equal(await toast(p), '', what); await shows(p, 'a.txt', 'a matni');
    await back(p); assert.equal(await p.locator('#viewer').isHidden(), true, what); quiet(p); await p.context().close();
  }
  const bad = gz(t, { level: 0 }); bad[bad.indexOf('a matni')] ^= 1; const p = await start('x.tgz', bad); assert.ok((await app.text(p)).includes(BAD)); await p.context().close();
});

test('.gz: too large is too large also where the unpacked bytes are read more slowly than they come', { timeout: 90000 }, async () => {
  // as on a slow phone: the last piece is written long before what came out of it has been read and counted
  const SLOW = `{ const read = ReadableStreamDefaultReader.prototype.read; let n = 0; ReadableStreamDefaultReader.prototype.read = function (...a) { return ++n % 16 ? read.apply(this, a) : new Promise(ok => setTimeout(ok, 8)).then(() => read.apply(this, a)); }; }`;
  const big = gz(Buffer.alloc(160 * 2 ** 20)), page = await start('x.txt.gz', Buffer.concat([big, big]), { seed: SLOW });
  assert.match(await app.text(page), /Fayl juda katta/); assert.equal(await page.textContent('#vName'), 'x.txt.gz'); quiet(page); await page.context().close();
});

test('a tar of links alone is a whole one with no files in it', { timeout: 60000 }, async () => {
  const page = await start('l.tar', tar([{ name: 'havola', link: 'boshqa.txt' }, { name: 'yana', link: 'x' }]));
  assert.match(await app.text(page), /Arxiv böş/); quiet(page); await page.context().close();
});

test('.tgz: the place that 3.12.2 kept for a file in it is found', { timeout: 60000 }, async () => {
  const text = Array.from({ length: 3000 }, (_, i) => 'qator ' + i).join('\n'), key = 'x.tar/kitob.txt|' + text.length;
  const page = await start('x.tgz', gz(tar([{ name: 'kitob.txt', data: text }])));
  await tap(page, 'kitob.txt'); await page.evaluate(() => { document.querySelector('#vbody').scrollTop = 9000; }); await page.waitForTimeout(600); await back(page);
  const kept = await page.evaluate(() => JSON.parse(localStorage.getItem('bitik.pos.v1') || '{}'));
  assert.deepEqual(Object.keys(kept), [key], 'the key of 3.12.2: an update keeps the places');
  await tap(page, 'kitob.txt'); const top = await page.evaluate(() => document.querySelector('#vbody').scrollTop); assert.ok(Math.abs(top - 9000) < 6, String(top));
  quiet(page); await page.context().close();
});

test('.tgz after Android stopped the app: the file in it again, and Back to the list', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: PHONE.replace('maxfiy.rar', 'x.tgz') }), b = gz(tar([{ name: 'a.txt', data: 'a' }, { name: 'b.txt', data: 'b' }])); await page.route(/\/__file\//, r => r.fulfill({ status: 200, body: b }));
  assert.equal(await page.evaluate(() => window.bitikRestore(JSON.stringify({ uri: 'content://t/1', path: ['b.txt'] }))), 'opened'); await page.waitForFunction(() => document.querySelector('#vName').textContent === 'b.txt', null, { timeout: 15000 });
  await back(page); assert.deepEqual(await names(page), ['a.txt', 'b.txt']); await page.context().close();
});

/* What libarchive's worker may answer about a hostile file, whichever kind it is: its answers are changed on their way, as Comlink sends them. */
const ANSWER = change => `{ const add = MessagePort.prototype.addEventListener; MessagePort.prototype.addEventListener = function (type, f, ...o) { return add.call(this, type, type !== 'message' ? f : function (e) {
  const v = e.data && e.data.value; if (v && typeof v === 'object') { const list = Array.isArray(v) ? v : [v]; list.forEach(x => { if (x && typeof x === 'object' && 'path' in x) (${change})(x); }); } return f.call(this, e); }, ...o); }; }`;
test('libarchive: entries that are neither file nor folder are not an empty archive, and memory of the worker is never a file', { timeout: 120000 }, async () => {
  const t = tar([{ name: 'a.txt', data: 'a matni' }]);
  let page = await start('x.tar', t, { seed: ANSWER('x => { x.type = undefined; }') }); assert.match(await app.text(page), NONE); assert.doesNotMatch(await app.text(page), EMPTY); await page.context().close();
  for (const [what, change] of [['a size below zero', 'x => { x.size = -5; }'], ['more than there is', 'x => { if (x.fileData) x.fileData = new Uint8Array(4096); }']]) {
    page = await start('x.tar', t, { seed: ANSWER(change) }); assert.deepEqual(await names(page), ['a.txt'], what); await tap(page, 'a.txt'); assert.equal(await page.textContent('#vName'), 'x.tar', what); assert.notEqual(await toast(page), '', what); await page.context().close();
  }
});

test('libarchive: two files of one name each open their own content, or say that they cannot; an entry without a name is no error', { timeout: 120000 }, async () => {
  const open = async (page, n) => { await page.locator('.arc-list li').nth(n).click(); await page.waitForTimeout(80); await idle(page); };
  for (const [name, make] of [['x.tar', tar], ['x.7z', sevenZip]]) {
    const page = await start(name, make([{ name: 'bir.txt', data: 'eski' }, { name: 'ikki.txt', data: 'boşqa' }, { name: 'bir.txt', data: 'yangi, uzunroq' }])); assert.deepEqual(await names(page), ['bir.txt', 'bir.txt', 'ikki.txt'], name);
    for (const [n, text] of [[0, 'eski'], [1, 'yangi, uzunroq'], [2, 'boşqa']]) { await open(page, n); assert.equal(await app.text(page), text, name); await back(page); }
    quiet(page); await page.context().close();
  }
  // too much to unpack all of it for one file: its row says so, and what the first holds is not shown for it
  let page = await start('x.tar.gz', gz(tar([{ name: 'bir.txt', data: 'eski' }, { name: 'katta.bin', data: Buffer.alloc(65 * 2 ** 20) }, { name: 'bir.txt', data: 'yanh' }])));
  await open(page, 0); assert.equal(await app.text(page), 'eski'); await back(page); await open(page, 1); assert.equal(await page.textContent('#vName'), 'x.tar.gz'); assert.notEqual(await toast(page), ''); await page.context().close();
  page = await start('x.tar', tar([{ name: '', data: 'nomsiz' }, { name: 'a.txt', data: 'a' }])); assert.ok((await names(page)).includes('a.txt')); await shows(page, 'a.txt', 'a'); quiet(page); await page.context().close();
});

test('ZIP: a directory that names one file many times does not keep the comparison busy, and what is left out is not refused', { timeout: 120000 }, async () => {
  /* zipworker.js by itself, with a reader that counts what is read. */
  const vm = require('vm'), code = fs.readFileSync(path.join(app.ASSETS || path.join(__dirname, '../../assets'), 'zipworker.js'), 'utf8');
  const check = async (buf, one) => {
    let read = 0, done; const answer = new Promise(ok => { done = ok; }), blob = b => ({ size: b.length, b, slice: (x, y) => blob(b.subarray(x, y)) }), self = { crypto: crypto.webcrypto, postMessage: m => done(m) };
    class FileReaderSync { readAsArrayBuffer(x) { read += x.size; return new Uint8Array(x.b).buffer; } }
    const box = { self, FileReaderSync, TextEncoder, TextDecoder, crypto: crypto.webcrypto, postMessage: self.postMessage, console }; vm.createContext(box); vm.runInContext(code, box);
    (self.onmessage || box.onmessage)({ data: { op: 'check', blob: blob(buf), path: one.name, file: blob(Buffer.from(one.data)), password: PW } });
    const r = await answer; assert.ok(!r.error, r.error); return { whole: r.ok.whole, read };
  };
  const data = Buffer.alloc(2 ** 20, 'abc'), one = { name: 'a.bin', data, enc: 'aes', pw: PW }, z = zip([one]), end = z.length - 22, from = z.readUInt32LE(end + 16);
  const many = (b, n) => { const e = b.length - 22, at = b.readUInt32LE(e + 16), t = Buffer.from(b.subarray(e)); t.writeUInt16LE(n, 8); t.writeUInt16LE(n, 10); t.writeUInt32LE(n * (e - at), 12); return Buffer.concat([b.subarray(0, at), ...Array(n).fill(b.subarray(at, e)), t]); };
  const flip = b => { const c = Buffer.from(b); c[5000] ^= 1; return c; }, bad = zip([{ ...one, spoil: flip }]);
  for (const [what, b, whole] of [['whole', z, true], ['damaged', bad, false]]) { const r = await check(many(b, 200), one); assert.equal(r.whole, whole, what); assert.ok(r.read < 4 * data.length, what + ': ' + r.read + ' bytes read'); }
  // many places, each with a file of its own: the first that fits ends it; and past the bound nobody knows
  let r = await check(zip(Array(30).fill(one)), one); assert.equal(r.whole, true); assert.ok(r.read < 4 * data.length, r.read + ' bytes read');
  r = await check(zip([...Array(30).fill({ ...one, spoil: flip }), one]), one); assert.notEqual(r.whole, false, 'a whole file refused for the bound'); assert.ok(r.read < 12 * data.length, r.read + ' bytes read');
  // the same without AES, where the directory has a wrong checksum and the file itself the right one
  const crc = { name: 'a.bin', data: 'matn', dirCrc: 5 }; r = await check(zip([...Array(200).fill({ ...crc, localCrc: 6 }), crc]), crc); assert.notEqual(r.whole, false); assert.ok(r.read < 100000, r.read + ' bytes read');
  assert.equal((await check(zip([{ ...crc, localCrc: 6 }]), crc)).whole, false);
  // and in the app
  const page = await start('x.zip', many(z, 200)); await enter(page, PW); assert.ok((await names(page)).includes('a.bin')); assert.equal(from > 0, true); quiet(page); await page.context().close();
});

test('ZIP: the comparison does not hold the page up, ends with Back, and leaves no worker behind', { timeout: 240000 }, async () => {
  const COUNT = `{ const W = window.Worker; window.__made = 0; window.__sums = 0; window.Worker = class extends W { constructor(u, ...o) { super(u, ...o); if (/zipworker/.test(u)) { window.__made++; window.__sums++; this.mine = true; } }
    terminate() { if (this.mine) { window.__sums--; this.mine = false; } super.terminate(); } }; }`;
  const data = Buffer.alloc(96 * 2 ** 20 + 3); for (let i = 0; i < data.length - 4; i += 4096) data.writeUInt32LE(i * 2654435761 % 2 ** 32, i);
  for (const enc of [undefined, 'aes']) {
    const file = path.join(app.sample('.'), 'katta-sinov.zip'); fs.writeFileSync(file, zip([{ name: 'katta.zzz', data, enc, pw: PW }, { name: 'a.txt', data: 'a', enc, pw: PW }]));
    const page = await app.open(browser, 'index.html', { seed: COUNT }), on = () => page.evaluate(() => window.__sums);
    try {
      await page.setInputFiles('#fileIn', file); await page.waitForSelector(enc ? '#pwIn' : '.arc-list', { timeout: 60000 }); if (enc) await enter(page, PW);
      assert.equal(await on(), 0); const made = await page.evaluate(() => window.__made); if (!enc) assert.equal(made, 0, 'nothing is compared before a file is opened');
      // Back while it is compared
      await page.locator('.arc-list li', { hasText: 'katta' }).click(); await page.waitForFunction(() => window.__sums === 1, null, { timeout: 60000, polling: 5 });
      await page.evaluate(() => { window.bitikBack(); }); assert.equal(await on(), 0); assert.equal(await page.locator('#viewer').isHidden(), true);
      await page.waitForTimeout(1500); assert.equal(await on(), 0); assert.equal(await page.locator('#viewer').isHidden(), true, 'the file came after all');
      // the whole way; the page goes on
      await page.setInputFiles('#fileIn', file); await page.waitForSelector(enc ? '#pwIn' : '.arc-list', { timeout: 60000 }); if (enc) await enter(page, PW);
      await page.locator('.arc-list li', { hasText: 'katta' }).click(); await page.waitForFunction(() => window.__sums === 1, null, { timeout: 60000, polling: 5 });
      await page.evaluate(() => { window.__gap = 0; let at = performance.now(); setInterval(() => { const n = performance.now(); if (window.__sums) window.__gap = Math.max(window.__gap, n - at); at = n; }, 10); });
      await page.waitForFunction(() => document.querySelector('#vName').textContent === 'katta.zzz', null, { timeout: 60000 });
      const gap = await page.evaluate(() => window.__gap); assert.ok(gap < 500, 'the page stood still for ' + gap + ' ms'); assert.equal(await on(), 0); quiet(page);
    } finally { await page.context().close(); fs.unlinkSync(file); }
  }
});

test('a "solid" mark on the first packed file, after files that are only stored or empty', { timeout: 120000 }, async () => {
  const solid = fixture('rar5-solid.rar'), packed = { name: 'birinchi.zzz', size: 4096, packed: solid.subarray(68, 445), method: 5, solid: true, dict: 3, crc: 2115220166, pw: PW };
  for (const first of [{ name: 'rasm.txt', data: 'saqlangan', pw: PW }, { name: 'bosh.txt', data: '', pw: PW }]) {
    const page = await start('s.rar', rar5([first, packed], { solid: true }));
    await enter(page, PW); await tap(page, 'birinchi'); assert.equal(await toast(page), '', first.name); assert.equal(await page.textContent('#vName'), 'birinchi.zzz');
    await page.context().close();
  }
});

test('thousands of folders in one name: the archive opens, locked or not', { timeout: 120000 }, async () => {
  const deep = 'a/'.repeat(6000) + 'chuqur.txt';
  for (const opts of [{}, { headerPw: PW }]) {
    const page = await start('d.rar', rar5([{ name: deep, data: 'tubida', pw: PW }, ...files(PW)], opts));
    await enter(page, PW); assert.deepEqual(await names(page), ['a', 'papka', 'salom.txt']);
    for (let i = 0; i < 128; i++) await page.locator('.arc-list li[data-dir]').first().click();
    await page.locator('.arc-list li[data-file]').click(); await page.waitForTimeout(80); await idle(page);
    assert.equal(await app.text(page), 'tubida'); quiet(page); await page.context().close();
  }
  const page = await start('d.zip', zip([{ name: 'a/'.repeat(6000) + 'chuqur.txt', data: 'tubida' }, { name: 'salom.txt', data: 'salom' }]));
  assert.deepEqual(await names(page), ['a', 'salom.txt']); await page.context().close();
});

/* Every answer of a worker comes late, so that another file can be opened in between. */
const LATE = `{ const W = window.Worker; window.Worker = class extends W { set onmessage(f) { super.onmessage = e => setTimeout(() => f(e), 500); }
  addEventListener(t, f, ...o) { super.addEventListener(t, t === 'message' ? e => setTimeout(() => f(e), 500) : f, ...o); } }; }`;
test('another file opened while an archive is being read, or a password tried, stays on the screen', { timeout: 180000 }, async () => {
  const txt = { name: 'yangi.txt', mimeType: 'text/plain', buffer: Buffer.from('yangi fayl matni') };
  for (const [what, name, buf, pw] of [['plain RAR', 'eski.rar', rar5(files())], ['mixed RAR', 'eski.rar', rar5([{ name: 'ochiq.txt', data: 'ochiq' }, ...files(PW)])], ['locked RAR', 'eski.rar', rar5(files(PW))],
    ['tar', 'eski.tar', fs.readFileSync(app.sample('arxiv.tar'))], ['a password for RAR', 'eski.rar', rar5(files(PW)), PW], ['a password for ZIP', 'eski.zip', zip(files(PW, { enc: 'aes' })), PW]]) {
    const page = await app.open(browser, 'index.html', { seed: LATE });
    await page.setInputFiles('#fileIn', { name, mimeType: 'application/octet-stream', buffer: buf });
    if (pw) { await page.waitForSelector('#pwIn', { timeout: 20000 }); await page.fill('#pwIn', pw); await page.click('#pwForm button'); }
    for (const wait of [200, 700]) {
      await page.waitForTimeout(wait); await page.setInputFiles('#fileIn', txt);
      await page.waitForTimeout(3500);
      assert.equal(await page.textContent('#vName'), 'yangi.txt', what); assert.equal(await app.text(page), 'yangi fayl matni', what);
      assert.equal(await page.evaluate(() => window.bitikBack()), true); assert.equal(await page.locator('#viewer').isHidden(), true, what + ': Back leads home, not into the old archive');
      if (pw) break;
      await page.setInputFiles('#fileIn', { name, mimeType: 'application/octet-stream', buffer: buf });
    }
    quiet(page); await page.context().close();
  }
});

test('the worker never outlives the archive on the screen, and endless headers do not keep it busy', { timeout: 180000 }, async () => {
  /* Counted by what the page asks for: the browser itself gives a busy worker two more seconds before it ends it. */
  const COUNT = `{ const W = window.Worker; window.__on = 0; window.Worker = class extends W { constructor(u, ...o) { super(u, ...o); if (/rarworker/.test(u)) { window.__on++; this.mine = true; } }
    terminate() { if (this.mine) { window.__on--; this.mine = false; } super.terminate(); } }; }`;
  const running = page => page.evaluate(() => window.__on), none = async (page, what) => { await page.waitForTimeout(150); assert.equal(await running(page), 0, what); };
  // Back while the headers are read: many empty blocks after the main header
  const base = rar5(files(PW)), at = 8 + 8, block = Buffer.from([0, 0, 0, 0, 2, 6, 4]); block.writeUInt32LE(crc32(block.subarray(4)));
  const slow = n => Buffer.concat([base.subarray(0, at), Buffer.alloc(7 * n, block), base.subarray(at)]);
  let page = await app.open(browser, 'index.html', { seed: LATE + COUNT });
  await page.setInputFiles('#fileIn', { name: 's.rar', mimeType: 'application/octet-stream', buffer: slow(300000) });
  await page.waitForFunction(() => document.querySelector('#vbody .loading')); await page.waitForTimeout(100);
  assert.equal(await running(page), 1, 'nothing to stop: the test proves nothing');
  await page.evaluate(() => window.bitikBack()); await none(page, 'Back while the headers are read'); await page.context().close();
  // a few of them do no harm; more than any archive has are not read to the end
  page = await start('n.rar', slow(1000)); await enter(page, PW); await shows(page, 'salom.txt', 'salom dunyo'); await page.context().close();
  const locked = rar5(files(PW)), end = locked.length - 8; page = await start('n.rar', Buffer.concat([locked.subarray(0, end), Buffer.alloc(7 * 450000, block)]));
  await enter(page, PW); assert.match(await app.text(page), BIG); await page.context().close();
  // the list again after a file, a question to the worker, then Back
  const flip = b => { const c = Buffer.from(b); c[0] ^= 1; return c; };
  page = await start('b.rar', rar5([{ name: 'buzuq.txt', data: 'x'.repeat(40), pw: PW, spoil: flip }, ...files(PW)]), { seed: COUNT });
  await enter(page, PW); await tap(page, 'salom.txt'); await none(page, 'while a file is on the screen'); await back(page);
  await tap(page, 'buzuq.txt'); assert.equal(await running(page), 1);
  await back(page); assert.equal(await page.locator('#viewer').isHidden(), true); await none(page, 'after the archive was closed');
  await page.context().close();
});

/* libarchive's workers, counted by what the page asks for (as above). They hold a copy of the archive each: one that is left open stays until the app is closed. */
const LIBS = `{ const W = window.Worker; window.__libs = 0; window.__most = 0; window.Worker = class extends W { constructor(u, ...o) { super(u, ...o); if (/worker-bundle/.test(u)) { this.mine = true; window.__most = Math.max(window.__most, ++window.__libs); } }
  terminate() { if (this.mine) { window.__libs--; this.mine = false; } super.terminate(); } }; }`;
test('libarchive keeps an archive no longer than its list can come back to the screen', { timeout: 240000 }, async () => {
  const txt = { name: 'yangi.txt', mimeType: 'text/plain', buffer: Buffer.from('yangi fayl matni') };
  const locked = zip(files(PW, { enc: 'aes' })), tar = fs.readFileSync(app.sample('arxiv.tar'));
  const flip = b => { const c = Buffer.from(b); c[c.length >> 1] ^= 1; return c; };
  const libs = async (page, n, what) => { await page.waitForTimeout(100); assert.equal(await page.evaluate(() => window.__libs), n, what); };
  const home = async page => { while (await page.locator('#viewer').isVisible()) await back(page); };
  const page = await app.open(browser, 'index.html', { seed: LIBS });
  await give(page, 'z.zip', locked); await libs(page, 0, 'at the question there is no list yet');
  for (const pw of ['xato', 'xato 2', 'xato 3']) { await enter(page, pw); assert.match(await app.text(page), WRONG); await libs(page, 0, 'after a wrong password'); }
  await enter(page, PW); await libs(page, 1, 'the list is there');
  await tap(page, 'salom.txt'); await libs(page, 1, 'a file out of it is shown'); await back(page);
  await tap(page, 'papka'); await shows(page, 'ikki.txt', 'ikkinçi fayl\n'.repeat(400));          // the list still unpacks
  await home(page); await libs(page, 0, 'Back from the list');
  await give(page, 'z.zip', locked); await enter(page, 'xato'); await home(page); await libs(page, 0, 'Back from the question');
  // another file: over the list, over a file out of it, and an archive in an archive
  await give(page, 'z.zip', locked); await enter(page, PW); await page.setInputFiles('#fileIn', txt); await idle(page); await libs(page, 0, 'another file over the list');
  await give(page, 'z.zip', locked); await enter(page, PW); await tap(page, 'salom.txt'); await page.setInputFiles('#fileIn', txt); await idle(page); await libs(page, 0, 'another file over a file out of it'); await home(page);
  await give(page, 't.zip', zip([{ name: 'ich.tar', data: tar, enc: 'aes', pw: PW }])); await enter(page, PW); await tap(page, 'ich.tar'); await libs(page, 2, 'an archive in an archive');
  await back(page); await libs(page, 1, 'Back from the inner one'); await tap(page, 'ich.tar'); await tap(page, 'data.json'); await libs(page, 2, 'a file out of the inner one'); await home(page); await libs(page, 0, 'Back from both');
  // not locked, damaged, and one that cannot be opened at all
  await give(page, 'a.tar', tar); await libs(page, 1, 'tar'); await tap(page, 'data.json'); await back(page); await tap(page, 'data.json'); assert.match(await app.text(page), /"a": 1/); await home(page); await libs(page, 0, 'tar, closed');
  await give(page, 'r.rar', rar5(files())); await shows(page, 'salom.txt', 'salom dunyo'); await home(page); await libs(page, 0, 'RAR without a password');
  await give(page, 'p.rar', fixture('rar5-psw.rar')); await enter(page, 'password'); await tap(page, 'stest1.txt'); await libs(page, 0, 'a locked RAR: only while a file is unpacked'); await home(page);
  await give(page, 'b.zip', zip([{ name: 'buzuq.txt', data: 'x'.repeat(100), enc: 'aes', pw: PW, spoil: flip }])); await enter(page, PW); await tap(page, 'buzuq.txt'); await home(page); await libs(page, 0, 'a damaged file');
  await give(page, 'b.7z', Buffer.concat([fixture('parol.7z').subarray(0, 40), Buffer.alloc(300, 7)])); await home(page); await libs(page, 0, 'a damaged archive');
  await give(page, 'e.7z', fixture('parol.7z')); assert.match(await app.text(page), CIPHER); await libs(page, 0, 'one that Bitik cannot decrypt');
  assert.equal(await page.evaluate(() => window.__most), 2); quiet(page); await page.context().close();
  // Back and another file while libarchive is at work: it ends at once, and does not wait for the answer
  for (const leave of [p => p.evaluate(() => { window.bitikBack(); }), p => p.setInputFiles('#fileIn', txt)]) for (const [name, buf, pw] of [['s.tar', tar], ['s.zip', locked, PW]]) {
    const slow = await app.open(browser, 'index.html', { seed: LATE + LIBS });
    await slow.setInputFiles('#fileIn', { name, mimeType: 'application/octet-stream', buffer: buf });
    if (pw) { await slow.waitForSelector('#pwIn', { timeout: 20000 }); await slow.fill('#pwIn', pw); await slow.click('#pwForm button'); }
    await slow.waitForFunction(() => window.__libs === 1); await leave(slow); await libs(slow, 0, name + ': left while it was being read');
    await slow.waitForTimeout(2500); await libs(slow, 0, name + ': and nothing starts it again'); quiet(slow); await slow.context().close();
  }
});

test('ZIP: a file that is larger than the directory says is stopped where it passes that, and Back stops any', { timeout: 240000 }, async () => {
  /* What comes out is counted where it is made: each 16 KB is an array of its own in JSZip's inflate. */
  const COUNT = `window.__made = 0; window.Uint8Array = new Proxy(window.Uint8Array, { construct(T, a) { if (a[0] === 16384) window.__made += 16384; return Reflect.construct(T, a); } });`, MB = 2 ** 20, made = page => page.evaluate(() => window.__made);
  const zeros = Buffer.alloc(200 * MB), page = await app.open(browser, 'index.html', { seed: COUNT });
  for (const said of [1000, 60 * MB]) {
    await give(page, 'x.zip', zip([{ name: 'katta.txt', data: zeros, deflate: true, said }, { name: 'a.txt', data: 'a matni', deflate: true }])); await page.evaluate(() => { window.__made = 0; });
    await tap(page, 'katta.txt'); assert.match(await toast(page), DAMAGED); assert.equal(await page.textContent('#vName'), 'x.zip'); await page.waitForTimeout(500);
    const n = await made(page); assert.ok(n > said * .9, 'the counter saw ' + n); assert.ok(n <= said + 17 * MB, n / MB + ' MB were unpacked of a file that says ' + said); await shows(page, 'a.txt', 'a matni'); await back(page);
  }
  // one that says less than it is, stored; and more, both ways: refused as before
  await give(page, 'x.zip', zip([{ name: 'kam.txt', data: 'matn', said: 3 }, { name: 'kop.txt', data: 'matn', said: 5 }, { name: 'siqiq.txt', data: 'matn', said: 5, deflate: true }]));
  for (const n of ['kam', 'kop', 'siqiq']) { await tap(page, n + '.txt'); assert.match(await toast(page), DAMAGED, n); assert.equal(await page.textContent('#vName'), 'x.zip', n); } await back(page);
  // Back while a healthy one is unpacked
  const slow = Buffer.from(crypto.createHash('shake256', { outputLength: 20 * MB }).update('zip').digest('hex')); await give(page, 'x.zip', zip([{ name: 'katta.zzz', data: slow, deflate: true }])); await page.evaluate(() => { window.__made = 0; });
  await page.locator('.arc-list li').first().click(); await page.waitForFunction(() => window.__made > 0, null, { polling: 5 }); await page.evaluate(() => { window.bitikBack(); }); await page.waitForTimeout(100);
  const at = await made(page); assert.ok(at < slow.length, 'it was over before Back'); await page.waitForTimeout(700); assert.equal(await made(page), at, 'it went on after Back'); assert.equal(await page.locator('#viewer').isHidden(), true); quiet(page); await page.context().close();
});

test('ZIP: whatever its length is written like, a healthy file opens as it went in', { timeout: 240000 }, async () => {
  const sum = b => crypto.createHash('sha256').update(b).digest('hex'), text = Buffer.from('qator matni\n'.repeat(1.5e6)), noise = crypto.createHash('shake256', { outputLength: 3e5 }).update('z').digest();
  const set = [text, noise, Buffer.alloc(0)].flatMap((data, i) => [{}, { deflate: true }, { stream: true }, { stream: true, deflate: true }].map((o, k) => ({ name: i + '-' + k + '.zzz', data, ...o })));
  const page = await app.open(browser, 'index.html'); await page.evaluate(() => { const make = URL.createObjectURL; URL.createObjectURL = b => { window.__blob = b; return make.call(URL, b); }; });
  for (const opts of [{}, { big: true }]) {
    await give(page, 'x.zip', zip(set, opts)); assert.equal((await names(page)).length, set.length);
    for (const e of set) {
      await tap(page, e.name); assert.equal(await page.textContent('#vName'), e.name);
      assert.equal(await page.evaluate(async () => { const h = await crypto.subtle.digest('SHA-256', await window.__blob.arrayBuffer()); return Array.from(new Uint8Array(h), x => x.toString(16).padStart(2, '0')).join(''); }), sum(e.data), e.name); await back(page);
    }
    await back(page);
  }
  quiet(page); await page.context().close();
});

test('ZIP with a password: a file that is larger than the directory says takes no more memory than it says', { timeout: 120000 }, async () => {
  const MB = 2 ** 20, data = Buffer.alloc(200 * MB);
  for (const enc of ['zc', 'aes']) {
    const page = await start('x.zip', zip([{ name: 'katta.txt', data, deflate: true, said: 1000, enc, pw: PW }, { name: 'a.txt', data: 'a matni', enc, pw: PW }]), { seed: ANSWER('x => { if (x.fileData) window.__out = Math.max(window.__out || 0, x.fileData.length); }') });
    await enter(page, PW); await page.evaluate(() => { window.__out = 0; }); await tap(page, 'katta.txt');
    if (enc === 'zc') { assert.notEqual(await toast(page), ''); assert.equal(await page.textContent('#vName'), 'x.zip'); } else await back(page);          // AES vouches for the packed bytes alone: there its beginning is shown
    const n = await page.evaluate(() => window.__out); assert.equal(n, 1000, enc + ': ' + n + ' bytes came out'); await shows(page, 'a.txt', 'a matni'); quiet(page); await page.context().close();
  }
});

test('two files being unpacked at once: the end of one does not cut off the other, and leaving ends both', { timeout: 120000 }, async () => {
  // libarchive answers through a port of its own, which LATE does not reach
  const SLOW = `{ const add = MessagePort.prototype.addEventListener; MessagePort.prototype.addEventListener = function(t, f, ...o) { add.call(this, t, t === 'message' ? e => setTimeout(() => f(e), 400) : f, ...o); }; }`;
  const RARS = LIBS.replaceAll('worker-bundle', 'rarworker').replaceAll('__libs', '__rars').replaceAll('__most', '__mostRars').replaceAll('this.mine', 'this.rar');
  const solid = fixture('rar5-solid.rar'), flip = b => { const c = Buffer.from(b); c[0] ^= 1; return c; }, open = p => p.evaluate(() => [window.__libs, window.__rars]);
  const packed = (name, pw) => ({ name, size: 4096, packed: solid.subarray(68, 445), method: 5, dict: 3, crc: 2115220166, pw });
  const click = (p, name) => p.locator('.arc-list li', { hasText: name }).first().click(), up = p => p.evaluate(() => { window.bitikBack(); });
  // locked, not locked: one worker answers both, one after the other. With a broken header in place of the end libarchive lists and unpacks from beginning to end
  const lost = Buffer.concat([Buffer.alloc(4), Buffer.from([3, 9, 0, 0])]);
  for (const [pw, list] of [[PW, 0], [undefined, 0], [undefined, 1]]) {
    const whole = b => list ? Buffer.concat([b.subarray(0, -8), lost]) : b, page = await start('i.rar', whole(rar5([{ name: 'papka/buzuq.txt', data: 'x'.repeat(40), pw, spoil: flip }, packed('papka/katta.zzz', pw), packed('boshqa.zzz', pw)])), { seed: (list ? SLOW : LATE) + LIBS + RARS });
    if (pw) await enter(page, pw);
    await click(page, 'papka'); await click(page, 'buzuq.txt'); await up(page); await click(page, 'boshqa.zzz');
    await page.waitForFunction(() => /buzilgan/.test((document.querySelector('.toast') || {}).textContent), null, { timeout: 20000 });
    if (list) assert.equal(await page.textContent('#vName'), 'i.rar', 'the other one was there first: the test proves nothing');
    await page.waitForFunction(() => document.querySelector('#vName').textContent === 'boshqa.zzz', null, { timeout: 20000 });
    await back(page); assert.equal((await open(page))[0], list, 'the one with the list stays');
    await click(page, 'papka'); await click(page, 'katta.zzz'); await up(page); await click(page, 'boshqa.zzz');
    if (!list) assert.deepEqual(await open(page), [0, 1], 'nothing is being unpacked: the test proves nothing');
    await up(page); assert.equal(await page.locator('#viewer').isHidden(), true); assert.deepEqual(await open(page), [0, 0], 'left while they were unpacked');
    await page.waitForTimeout(1500); assert.deepEqual(await open(page), [0, 0]); quiet(page); await page.context().close();
  }
});

/* Android's side of a return: it lifts its guard against a file that brings the app down when the page says that it is done (restoreDone). */
test('Back while an archive is read on the way back into it: the page still says that it is done', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: PHONE + LATE.replaceAll('500', '60000') });
  const done = () => page.evaluate(() => window.__calls.filter(c => c[0] === 'restoreDone').length);
  await page.route(/\/__file\//, r => r.fulfill({ status: 200, body: fs.readFileSync(app.sample('arxiv.tar')) }));
  await page.evaluate(() => { window.bitikRestore(JSON.stringify({ uri: 'content://t/1', path: ['data.json'] })); });
  await page.waitForTimeout(700); assert.equal(await done(), 0, 'it was done before anybody left: the test proves nothing');
  await page.evaluate(() => { window.bitikBack(); }); await page.waitForTimeout(700);
  assert.equal(await done(), 1); await page.context().close();
});

test('a large file: right to the last byte, and the page stays responsive', { timeout: 240000 }, async () => {
  const data = Buffer.alloc(48 * 2 ** 20 + 5); for (let i = 0; i < data.length; i += 4096) data.writeUInt32LE(i * 2654435761 % 2 ** 32, i > data.length - 4 ? data.length - 4 : i);
  const file = path.join(app.sample('.'), 'katta-parol.rar'); fs.writeFileSync(file, rar5([{ name: 'katta.zzz', data, pw: PW }]));
  const page = await app.open(browser, 'index.html');
  try { await page.setInputFiles('#fileIn', file); await page.waitForSelector('#pwIn'); await enter(page, PW); } finally { fs.unlinkSync(file); }
  await page.evaluate(() => { const make = URL.createObjectURL; URL.createObjectURL = b => { window.__blob = b; return make.call(URL, b); };
    window.__gap = 0; let at = performance.now(); window.__beat = setInterval(() => { const n = performance.now(); window.__gap = Math.max(window.__gap, n - at); at = n; }, 10); });
  await page.locator('.arc-list li').first().click(); await page.waitForFunction(() => window.__blob, null, { timeout: 60000 });
  assert.ok(await page.evaluate(() => { clearInterval(window.__beat); return window.__gap; }) < 1000, 'the page stood still');
  const sum = await page.evaluate(async () => { const h = new Uint8Array(await crypto.subtle.digest('SHA-256', await window.__blob.arrayBuffer())); return Array.from(h, x => x.toString(16).padStart(2, '0')).join(''); });
  assert.equal(sum, crypto.createHash('sha256').update(data).digest('hex'));
  await page.context().close();
});

test('Back while the password is being tried closes the archive, and nothing comes after it', { timeout: 120000 }, async () => {
  const page = await start('s.rar', rar5(files(PW), { lg2: 20 }));
  await page.fill('#pwIn', PW); await page.click('#pwForm button'); await page.waitForTimeout(30);
  assert.equal(await back(page), true); assert.equal(await page.locator('#viewer').isHidden(), true);
  await page.waitForTimeout(3000); assert.equal(await page.locator('#viewer').isHidden(), true);
  await page.waitForFunction(() => true); assert.equal(page.workers().length, 0, 'the worker still runs');
  quiet(page); await page.context().close();
});

/* The phone's side: hands the archive out under a new token each time, as after a restart, and notes every call of the page. */
const PHONE = `window.__calls = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => (...a) => { window.__calls.push([k, ...a]);
  if (k === 'openUri') return JSON.stringify({ token: '00000000000000aa', url: '/__file/00000000000000aa', name: 'maxfiy.rar', mime: 'application/vnd.rar', size: 1, uri: 'content://t/1' });
  if (k === 'favCheck') setTimeout(() => window.bitikCb(a[1], JSON.stringify(JSON.parse(a[0]).map(() => true))), 5); } });`;

test('after Android stopped the app: the password again, then the file that was open; the password is kept nowhere', { timeout: 180000 }, async () => {
  let buf = rar5(files(PW), { headerPw: PW }); const page = await app.open(browser, 'index.html', { seed: PHONE }), said = [];
  page.on('console', m => said.push(m.text()));
  await page.route(/\/__file\//, r => r.fulfill({ status: 200, body: buf, headers: { 'content-type': 'application/vnd.rar' } }));
  await page.evaluate(() => window.bitikIncoming(window.BitikAndroid.openUri('content://t/1'))); await page.waitForSelector('#pwIn');
  await enter(page, 'xato parol 1'); await enter(page, PW); await tap(page, 'papka'); await tap(page, 'ikki.txt');
  const calls = await page.evaluate(() => window.__calls), last = calls.filter(c => c[0] === 'setOpenDoc').pop();
  assert.equal(last[2], '["papka/ikki.txt"]');
  const kept = () => page.evaluate(async () => { BitikErr.entries(); const dbs = indexedDB.databases ? (await indexedDB.databases()).map(d => d.name) : [];
    return JSON.stringify([{ ...localStorage }, { ...sessionStorage }, dbs, location.href, history.state, document.cookie, window.__calls, document.documentElement.outerHTML]); });
  const clean = async () => { const all = await kept() + said.join() + page.errors.join(); for (const p of [PW, 'xato parol 1', JSON.stringify(PW).slice(1, -1), Buffer.from(PW).toString('base64')]) assert.ok(!all.includes(p), 'the password was kept or sent'); };
  await clean();
  await page.reload(); await page.waitForTimeout(700);
  assert.equal(await page.evaluate(() => window.bitikRestore(JSON.stringify({ uri: 'content://t/1', path: ['papka/ikki.txt'] }))), 'opened');
  const place = () => page.evaluate(() => window.__calls.filter(c => c[0] === 'setOpenDoc').pop()[2]);
  await page.waitForSelector('#pwIn'); assert.equal(await place(), '["papka/ikki.txt"]', 'stopped again at the question, the phone still knows the place');
  await enter(page, 'xato parol 1'); assert.match(await app.text(page), WRONG);
  await enter(page, PW); await page.waitForTimeout(300);
  assert.equal(await page.textContent('#vName'), 'ikki.txt'); await back(page);
  assert.deepEqual(await names(page), ['ikki.txt'], 'Back shows the folder it is in'); await clean();
  // the same in an archive that shows its list without a password: it is asked for on the way
  buf = rar5([{ name: 'ochiq.txt', data: 'ochiq' }, ...files(PW)]); await page.reload(); await page.waitForTimeout(700);
  await page.evaluate(() => window.bitikRestore(JSON.stringify({ uri: 'content://t/1', path: ['papka/ikki.txt'] })));
  await page.waitForSelector('#pwIn'); assert.equal(await place(), '["papka/ikki.txt"]');
  await enter(page, PW); assert.equal(await page.textContent('#vName'), 'ikki.txt'); await back(page);
  await back(page); await tap(page, 'salom.txt'); await back(page); await clean();
  quiet(page); await page.context().close();
});

test('a long message about a file in an archive has the width of the screen; other toasts are as they were', { timeout: 180000 }, async () => {
  const buf = rar5([{ name: 'davomi.txt', data: 'x', pw: PW, splitAfter: true }, ...files(PW)], { volume: true });
  const box = page => page.evaluate(() => { const t = document.querySelector('.toast'), r = t.getBoundingClientRect(), s = getComputedStyle(t), g = document.createRange(); g.selectNodeContents(t);
    return { left: r.left, right: r.right, width: r.width, top: r.top, bottom: r.bottom, lines: new Set([...g.getClientRects()].map(x => Math.round(x.top))).size, over: t.scrollWidth > t.clientWidth, colours: s.color + s.backgroundColor }; });
  for (const width of [360, 420]) for (const dark of [false, true]) for (const scale of [1, 1.3, 2]) {
    const what = `${width} px, ${scale * 100} %, ${dark ? 'dark' : 'light'}`;
    const page = await L.openAt(browser, 'index.html', scale, { viewport: { width, height: 800 }, dark });
    await give(page, 'v.rar', buf); await enter(page, PW); await tap(page, 'davomi.txt'); assert.match(await toast(page), SPLIT, what);
    const b = await box(page);
    assert.ok(b.left >= 15.4 && b.right <= width - 15.4 && Math.abs(b.left - (width - b.right)) < 1, `${what}: from ${b.left} to ${b.right}`);
    assert.ok(b.width > width * .8, `${what}: ${b.width} px wide`); assert.ok(!b.over && b.top >= 0 && b.bottom <= 800, what);
    if (scale === 1) assert.ok(b.lines <= 4, `${what}: ${b.lines} lines`);
    // the next toast that is not one of these has the width it always had
    if (scale === 1) {
      await give(page, 'z.zip', zip([{ name: 'a.txt', data: 'bir', enc: 'aes', pw: PW }, { name: 'g.txt', data: 'ikkinchi parol ostida', enc: 'aes', pw: 'boshqa' }])); await enter(page, PW); await tap(page, 'g.txt');
      assert.equal(await toast(page), 'Bu faylni arxivdan çiqarib bölmadi.'); const o = await box(page); assert.ok(o.width <= width / 2 + .6, `${what}: another toast is ${o.width} px wide`);
    }
    await page.context().close();
  }
});

test('the journal says what kind of trouble it was, without a name; the messages are there in every language', { timeout: 120000 }, async () => {
  const flip = b => { const c = Buffer.from(b); c[0] ^= 1; return c; };
  const page = await start('maxfiy.rar', rar5([{ name: 'maxfiy-hujjat.txt', data: 'x'.repeat(40), pw: PW, spoil: flip }]));
  await enter(page, 'xato'); await enter(page, PW); await tap(page, 'maxfiy-hujjat.txt');
  const j = await page.evaluate(() => BitikErr.entries());
  assert.deepEqual(j.map(e => [e.w, e.m]), [['archive.extract', 'arc damaged']], 'a wrong password is no fault, a damaged file is');
  assert.ok(!/maxfiy|sirli/i.test(JSON.stringify(j))); await page.context().close();
  const v = await start('v.rar', rar5([{ name: 'b.txt', data: 'x', pw: PW, splitAfter: true }], { volume: true }), { lang: 'uzc' });
  await enter(v, PW); await tap(v, 'b.txt'); assert.match(await toast(v), /бошқа қисмида \(part2, part3…\)/, 'the parts have Latin names'); await v.context().close();
  for (const [lang, wrong, damaged] of [['en', /Wrong password\. Try/, /damaged inside the archive/], ['ru', /Неверный пароль\. Поп/, /в архиве повреждён/], ['uzc', /Парол нотўғри\. Қайта/, /архив ичида бузилган/], ['kaa', /Parol qáte\. Qayta/, /arxiv ishinde buzılǵan/]]) {
    const p = await start('a.rar', rar5([{ name: 'b.txt', data: 'x'.repeat(40), pw: PW, spoil: flip }]), { lang });
    await enter(p, 'xato'); assert.match(await app.text(p), wrong, lang);
    await enter(p, PW); await tap(p, 'b.txt'); assert.match(await toast(p), damaged, lang); await p.context().close();
  }
});
