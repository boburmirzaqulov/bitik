'use strict';
/* The error journal (web/errlog.js): errors are kept, capped and scrubbed of anything personal, the journal itself never throws, and it is handed to the
   native side, whose Diagnostika shows it (DiagnosticsTest in :feature:home; clearing it: nativehome.test.js). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const KEY = 'bitik.errlog.v1';
const journal = page => page.evaluate(() => BitikErr.entries());
const raw = page => page.evaluate(k => { BitikErr.entries(); return localStorage.getItem(k) || ''; }, KEY);          // entries() writes what is pending

/* records every bridge call */
const BRIDGE = `window.__calls = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => typeof k !== 'string' || k === 'storeOpen' ? undefined : (...a) => { window.__calls.push([k, ...a]); } });`;

test('journal: an uncaught error and an unhandled rejection are kept, still reach the console, and survive a reload', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await page.evaluate(() => { setTimeout(() => { throw new TypeError('boom-uncaught'); }); Promise.reject(new RangeError('boom-rejected')); });
  await page.waitForTimeout(300);
  let j = await journal(page);
  const un = j.find(o => o.m === 'boom-uncaught'), rj = j.find(o => o.m === 'boom-rejected');
  assert.ok(un, 'uncaught error missing: ' + JSON.stringify(j));
  assert.deepEqual([un.e, un.k, un.w, un.p, un.n], ['TypeError', 'error', 'window', 'index', 1]);
  assert.match(un.s, /^at /, 'no stack frames');
  assert.ok(rj, 'unhandled rejection missing');
  assert.deepEqual([rj.e, rj.k], ['RangeError', 'rejection']);
  assert.ok(page.errors.some(e => /boom-uncaught/.test(e)), 'the error was hidden from the console');

  await page.reload(); await page.waitForTimeout(400);
  j = await journal(page);
  assert.ok(j.some(o => o.m === 'boom-uncaught') && j.some(o => o.m === 'boom-rejected'), 'lost on reload');
  await page.context().close();
});

test('journal: a ring of 50, repeats counted not stored, sizes capped', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await page.evaluate(() => {
    for (let i = 0; i < 80; i++) logErr('cap.test', new Error('distinct ' + i));
    for (let i = 0; i < 500; i++) logErr('loop', new Error('same'));
    logErr('long', new Error('x'.repeat(5000)));
  });
  const j = await journal(page);
  assert.equal(j.length, 50);
  assert.ok(j.some(o => o.m === 'distinct 79') && !j.some(o => o.m === 'distinct 0'), 'the oldest should go first');
  const loop = j.filter(o => o.w === 'loop');
  assert.equal(loop.length, 1); assert.equal(loop[0].n, 500);
  assert.ok(j.find(o => o.w === 'long').m.length <= 300);
  assert.ok((await raw(page)).length <= 40000);
  // one error in a tight loop must not mean one storage write per error
  const writes = await page.evaluate(k => {
    let n = 0; const orig = Storage.prototype.setItem;
    Storage.prototype.setItem = function (key) { if (key === k) n++; return orig.apply(this, arguments); };
    for (let i = 0; i < 1000; i++) logErr('flood', new Error('flood'));
    Storage.prototype.setItem = orig;
    return n;
  }, KEY);
  assert.ok(writes <= 2, writes + ' writes for one repeated error');
  await page.context().close();
});

test('journal: never throws (hostile errors, full storage, broken data)', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html');
  const out = await page.evaluate(k => {
    const res = [];
    const hostile = { get message() { throw new Error('getter'); }, get stack() { throw new Error('getter'); }, get name() { throw new Error('getter'); } };
    const orig = Storage.prototype.setItem;
    Storage.prototype.setItem = function (key) { if (key === k) throw new DOMException('full', 'QuotaExceededError'); return orig.apply(this, arguments); };
    try {
      logErr('hostile', hostile); logErr('quota', new Error('quota')); logErr(); logErr(null, null); logErr('str', 'a plain string');
      logErr('obj', { secretField: 'Maxfiy' }); logErr('ev', new Event('error')); logErr('sym', Symbol('s'));
      BitikErr.entries(); res.push('ok');
    } catch (e) { res.push('threw: ' + e.message); }
    Storage.prototype.setItem = orig;
    localStorage.setItem(k, '{broken');
    try { logErr('after', new Error('after broken')); res.push(BitikErr.entries().map(o => o.w).join()); } catch (e) { res.push('threw'); }
    return res;
  }, KEY);
  assert.equal(out[0], 'ok');
  assert.equal(out[1], 'after');
  const j = await journal(page);
  assert.ok(!JSON.stringify(j).includes('Maxfiy'), 'an object was stringified into the journal');
  await page.context().close();
});

test('journal: no file names, tokens, content URIs, paths or quoted text', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html');
  // a file that fails to open: recorded with its kind, extension and size, but not its name
  await page.setInputFiles('#fileIn', { name: 'Maxfiy hisobot 2026.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.4 this is not really a pdf') });
  await page.waitForTimeout(2500);
  await page.evaluate(() => {
    const e = new Error('cannot read content://com.android.providers.downloads.documents/document/42 via /__file/0123456789abcdef from /storage/emulated/0/Download/Pasport nusxa.pdf: Unexpected token, "Bu hujjat matni" is not valid JSON; also Hisobot-2026.xlsx, Maxfiy hisobot 2026.pdf and data:text/plain;base64,QUJD');
    e.stack = 'Error: x\n    at render (https://appassets.androidplatform.net/index.html:1023:5)\n    at https://appassets.androidplatform.net/editor.html?open=%2F__file%2F0123456789abcdef&name=Shartnoma.docx:5:1\n'
      + '    at x (https://appassets.androidplatform.net/__file/0123456789abcdef:1:1)\n    at y (blob:https://appassets.androidplatform.net/8e6f0c1d-uuid:1:2)\n    at z (https://appassets.androidplatform.net/pdfjs/pdf.min.js:1:999)';
    logErr('scrub.test', e, { name: 'Leak.pdf', text: 'typed by the user', kind: 'pdf', ext: 'pdf', size: 5 * 1048576 });
    try { JSON.parse('Yashirin {"matn": 1}'); } catch (err) { logErr('json.test', err); }          // the message quotes the input
    setTimeout(() => { throw new Error('global error about Maxfiy hisobot 2026.pdf'); });
  });
  await page.waitForTimeout(300);
  const s = await raw(page);
  for (const bad of ['Maxfiy', 'hisobot 2026', 'content://com', '0123456789abcdef', 'Pasport', 'storage/emulated', 'Bu hujjat matni', 'Hisobot-2026', 'Shartnoma', 'Leak', 'typed by', 'QUJD', '8e6f0c1d', 'Yashirin'])
    assert.ok(!s.includes(bad), 'journal holds "' + bad + '": ' + s);
  const j = JSON.parse(s);
  const open = j.find(o => o.w === 'viewer.open');
  assert.ok(open, 'the failed file was not recorded');
  assert.equal(open.x, 'pdf .pdf <100 KB');
  const t = j.find(o => o.w === 'scrub.test');
  assert.equal(t.x, 'pdf .pdf 1-10 MB');
  assert.match(t.m, /content:…/); assert.match(t.m, /<file>\.xlsx/);
  assert.match(t.s, /at render \(index\.html:1023:5\)/);
  assert.match(t.s, /pdfjs\/pdf\.min\.js:1:999/);
  assert.ok(j.some(o => o.w === 'window' && /global error about <name>/.test(o.m)), 'the open file\'s name was not hidden in a global error');
  await page.context().close();
});

test('editor: errors on the editor page are recorded too, and the page behind the native home page hands them over', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'editor.html', { seed: BRIDGE });
  await page.fill('#title', 'Mening maxfiy xatim');          // typed by the user: never in the journal
  await page.evaluate(k => {
    setTimeout(() => { throw new Error('editor-boom'); });
    setTimeout(() => { throw new Error('saving Mening maxfiy xatim failed'); });
    // the draft cannot be stored (storage full): the editor says nothing visible, the journal keeps it
    const orig = Storage.prototype.setItem;
    Storage.prototype.setItem = function (key) { if (key === 'bitik.doc.v1') throw new DOMException('full', 'QuotaExceededError'); return orig.apply(this, arguments); };
    window.bitikFlush();
    Storage.prototype.setItem = orig;
  }, KEY);
  await page.waitForTimeout(300);
  const j = await journal(page);
  const boom = j.find(o => o.m === 'editor-boom');
  assert.ok(boom && boom.p === 'editor' && boom.k === 'error', JSON.stringify(j));
  const p = j.find(o => o.w === 'editor.persist');
  assert.ok(p && p.e === 'QuotaExceededError', 'the failed draft save was not recorded');
  assert.ok(!JSON.stringify(j).includes('maxfiy xatim'), 'the document title reached the journal');
  assert.ok(j.some(o => o.m === 'saving <name> failed'));

  await page.goto(app.BASE + 'index.html'); await page.waitForTimeout(500);
  const handed = await page.evaluate(() => JSON.parse(window.__calls.filter(c => c[0] === 'diagKeep').pop()[1]));
  assert.ok(handed.some(o => o.p === 'editor' && o.w === 'window' && o.m === 'editor-boom'), JSON.stringify(handed));
  await page.context().close();
});
