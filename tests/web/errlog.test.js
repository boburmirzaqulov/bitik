'use strict';
/* The error journal (web/errlog.js) and the "Diagnostika" sheet: errors are kept, capped and scrubbed of anything
   personal, the journal itself never throws, and the user can read, copy and clear it. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const KEY = 'bitik.errlog.v1';
const journal = page => page.evaluate(() => BitikErr.entries());
/* Diagnostika is a row in Settings */
const openDiag = async page => { await page.click('#setBtn'); await page.click('#diagBtn'); };
const raw = page => page.evaluate(k => { BitikErr.entries(); return localStorage.getItem(k) || ''; }, KEY);          // entries() writes what is pending

/* records every bridge call; diagInfo answers like the Android side, diagClear empties its journal */
const BRIDGE = `window.__calls = [];
  window.__diag = { app: '9.9.9', code: 99, android: '14', sdk: 34, maker: 'samsung', model: 'SM-A515F', webview: 'com.google.android.webview', webviewVersion: '131.0.6778.135', locale: 'uz-UZ',
    journal: [{ t: Date.now() - 60000, l: Date.now() - 30000, n: 2, p: 'android', k: 'caught', w: 'favAdd', e: 'java.io.IOException', m: 'no stream', s: 'at uz.bitik.muharrir.MainActivity$Bridge.lambda$favAdd$0(MainActivity.java:840)', x: '', v: '9.9.9' }] };
  window.BitikAndroid = new Proxy({}, { get: (t, k) => (...a) => {
    window.__calls.push([k, ...a]);
    if (k === 'openUri') return ''; if (k === 'hasNewHome') return true;
    if (k === 'diagInfo') return JSON.stringify(window.__diag);
    if (k === 'diagClear') window.__diag.journal = [];
    return undefined;
  } });`;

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

test('sheet: opens from Settings, shows both journals and the device, copies, clears and closes on Back; Back again leaves Settings', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: BRIDGE });
  await page.evaluate(() => logErr('sheet.test', new Error('visible in sheet')));
  await openDiag(page);
  await page.waitForTimeout(150);
  assert.ok(await page.isVisible('.dlg.diag'));
  const txt = await page.textContent('.diag-text');
  for (const want of ['Bitik 9.9.9 (99)', 'Android 14 (API 34) · samsung SM-A515F', 'WebView com.google.android.webview 131.0.6778.135', 'Page errors: 1', 'sheet.test', 'Error: visible in sheet', 'Android errors: 1', 'java.io.IOException: no stream', '×2'])
    assert.ok(txt.includes(want), 'missing "' + want + '" in:\n' + txt);
  assert.equal(await page.isVisible('.diag-empty'), false);
  const note = await page.textContent('.diag-note');
  assert.match(note, /heç qayerga özi yuborilmaydi/);

  await page.click('[data-a="copy"]');
  const copied = await page.evaluate(() => window.__calls.filter(c => c[0] === 'copy').map(c => c[1]));
  assert.deepEqual(copied, [txt]);
  assert.match(await page.textContent('.toast'), /Nusxa olindi/);

  await page.click('[data-a="clear"]');
  assert.ok(await page.evaluate(() => window.__calls.some(c => c[0] === 'diagClear')), 'the Android journal was not cleared');
  assert.deepEqual(await journal(page), []);
  assert.ok(await page.isVisible('.diag-empty'), 'no plain "no errors" line');
  const after = await page.textContent('.diag-text');
  assert.match(after, /Page errors: 0/); assert.match(after, /Android 14/, 'device info should stay');

  assert.equal(await page.evaluate(() => window.bitikBack()), true);
  assert.equal(await page.$('.dlg.diag'), null, 'Back did not close the sheet');
  assert.ok(await page.isVisible('#diagBtn'), 'Settings stay under the sheet');
  assert.equal(await page.evaluate(() => window.bitikBack()), true, 'the second Back leaves Settings');
  assert.ok(await page.isVisible('#openBtn'), 'not back on the home page');
  assert.equal(await page.evaluate(() => window.bitikBack()), false);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('sheet: without the Android side it still shows the app and browser, and says plainly there are no errors', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await openDiag(page);
  const txt = await page.textContent('.diag-text');
  assert.match(txt, /^Bitik \d/); assert.match(txt, /WebView: Chrome/); assert.match(txt, /Page errors: 0/);
  assert.ok(!/Android errors/.test(txt));
  assert.ok(await page.isVisible('.diag-empty'));
  // the browser clipboard is the fallback
  await page.context().grantPermissions(['clipboard-read', 'clipboard-write'], { origin: app.BASE.slice(0, -1) });
  await page.click('[data-a="copy"]');
  await page.waitForTimeout(150);
  assert.equal(await page.evaluate(() => navigator.clipboard.readText()), txt);
  await page.click('[data-a="close"]');
  assert.equal(await page.$('.dlg.diag'), null);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('sheet: follows a language change; the Settings rows that lead to it stay tidy at 360 px in every language, light and dark', { timeout: 90000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: BRIDGE });
  await openDiag(page);
  await page.evaluate(() => I18N.setLang('en'));
  const en = await page.innerText('.dlg.diag');
  for (const want of ['Diagnostics', 'This text is never sent anywhere', 'Copy', 'Clear', 'Close', 'UI en']) assert.ok(en.includes(want), 'missing "' + want + '":\n' + en);
  assert.ok(!/Nusxalaş|Tozalaş|Diagnostika/.test(en), 'Uzbek left over');
  await page.evaluate(() => I18N.setLang('ru'));
  const ru = await page.innerText('.dlg.diag');
  assert.match(ru, /Диагностика/); assert.match(ru, /Копировать/); assert.match(ru, /Очистить/);
  await page.evaluate(() => window.bitikBack());

  await page.setViewportSize({ width: 360, height: 740 });          // Back closed the sheet: Settings are on screen
  for (const scheme of ['light', 'dark']) {
    await page.emulateMedia({ colorScheme: scheme });
    for (const lang of ['uz', 'uzc', 'kaa', 'ru', 'en']) {
      await page.evaluate(l => I18N.setLang(l), lang);
      const r = await page.evaluate(() => {
        const rows = [...document.querySelectorAll('#settings .s-row, #settings .s-sw, #settings .s-ver')];
        return rows.map(x => { const r = x.getBoundingClientRect(); return { t: x.textContent.trim(), w: x.scrollWidth > x.clientWidth + 1, h: r.height, inside: r.left >= 0 && r.right <= innerWidth }; });
      });
      for (const it of r) { assert.equal(it.w, false, lang + ': "' + it.t + '" overflows'); assert.ok(it.inside, lang + ': "' + it.t + '" sticks out'); assert.ok(it.h >= 44 || /Bitik/.test(it.t), lang + ': "' + it.t + '" is a small target'); }
      if (process.env.BITIK_SHOTS) await page.screenshot({ path: `${process.env.BITIK_SHOTS}/settings-${scheme}-${lang}.png` });
    }
    await page.click('#diagBtn');
    const box = await page.evaluate(() => { const d = document.querySelector('.dlg.diag').getBoundingClientRect(), b = [...document.querySelectorAll('.diag-acts .btn')].map(x => x.getBoundingClientRect()); return { d: [d.left, d.right, d.top, d.bottom], b: b.map(x => [x.left, x.right, x.bottom]) }; });
    for (const b of box.b) assert.ok(b[0] >= box.d[0] && b[1] <= box.d[1] && b[2] <= box.d[3] && box.d[3] <= 740, 'a button is outside the sheet');
    if (process.env.BITIK_SHOTS) await page.screenshot({ path: `${process.env.BITIK_SHOTS}/sheet-${scheme}.png` });
    await page.evaluate(() => window.bitikBack());
  }
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('editor: errors on the editor page are recorded too, and shown on the home page', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'editor.html');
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
  await openDiag(page);
  const txt = await page.textContent('.diag-text');
  assert.match(txt, /editor · window · error/); assert.match(txt, /Error: editor-boom/);
  await page.context().close();
});
