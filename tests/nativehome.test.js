'use strict';
/* The page under a native home page (HomeLook.kt, Front.kt): it has a document on it or nothing, says which, and never shows its own home page. What the
   Android side makes of that is in FrontTest and, on a phone, in tests/device/smoke.test.js. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('./lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const FAV = { id: 'f1', uri: 'content://test.files/a.txt', src: 'content://test.files/a.txt', name: 'a.txt', mime: 'text/plain', size: 5, t: 1700000000000, copied: false };
const bridge = native => `window.__calls = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => typeof k !== 'string' || k === 'storeOpen' ? undefined : (...a) => { window.__calls.push([k, ...a]);
  return k === 'nativeHome' ? ${native} : undefined; } });
  if (!localStorage.getItem('bitik.fav.v1')) localStorage.setItem('bitik.fav.v1', ${JSON.stringify(JSON.stringify([FAV]))});`;
const start = (native = true) => app.open(browser, 'index.html', { seed: bridge(native) });
const FRONT = ['documentIsShown', 'homeIsWanted'];
const front = page => page.evaluate(names => window.__calls.filter(c => names.includes(c[0])), FRONT);
const open = page => page.evaluate(f => window.bitikIncoming(JSON.stringify({ url: 'data:text/plain,salom', name: f.name, mime: f.mime, size: 5, uri: f.uri, token: '0123456789abcdef' })), FAV).then(() => page.waitForTimeout(600));
const back = page => page.evaluate(() => window.bitikBack());
const seen = page => page.evaluate(() => ({ home: !document.querySelector('#home').hidden, viewer: !document.querySelector('#viewer').hidden, rows: document.querySelectorAll('#recent li, #favList li').length }));

test('a document is reported when it is there and when it is closed, and there is never a home page', { timeout: 60000 }, async () => {
  const page = await start();
  assert.deepEqual(await seen(page), { home: false, viewer: false, rows: 0 });
  assert.deepEqual(await front(page), [], 'nothing before something was asked for');
  assert.equal(await page.evaluate(() => window.__calls.filter(c => c[0] === 'ready').length), 1);
  await open(page);
  assert.deepEqual(await front(page), [['documentIsShown']]);
  assert.equal(await back(page), true);
  assert.deepEqual(await front(page), [['documentIsShown'], ['homeIsWanted', '']]);
  assert.deepEqual(await seen(page), { home: false, viewer: false, rows: 0 });
  assert.equal(await page.evaluate(() => JSON.parse(localStorage.getItem('bitik.recent.v1'))[0].name), 'a.txt', 'the file is among the recent ones all the same');
  assert.equal(await back(page), false, 'and there is nothing left for Back');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('with its own home page the page tells nobody, and shows it', { timeout: 60000 }, async () => {
  const page = await start(false);
  assert.equal((await seen(page)).home, true);
  await open(page); await back(page);
  assert.deepEqual(await front(page), []);
  assert.deepEqual(await seen(page), { home: true, viewer: false, rows: 2 });
  await page.context().close();
});

test('"Qaytariş" goes along to the home page, once, with the time that is left', { timeout: 60000 }, async () => {
  const page = await start();
  await open(page);
  await page.click('#moreBtn'); await page.getByText('Tanlanganlardan olib taşlaş').click();
  await page.waitForTimeout(1000);
  assert.equal(await page.evaluate(() => document.querySelector('.toast').hidden), false, 'the page offers it while the document is open');
  await back(page);
  const [, [, said]] = await front(page), u = JSON.parse(said);
  assert.deepEqual(JSON.parse(u.r), FAV); assert.equal(u.i, 0);
  assert.ok(u.left > 1500 && u.left < 4100, String(u.left));
  assert.equal(await page.evaluate(() => document.querySelector('.toast').hidden), true, 'not in two places');
  await open(page); await back(page);
  assert.equal((await front(page)).pop()[1], '', 'the next document has nothing to undo');
  await page.context().close();
});

test('what was opened too late is closed again without the folder it came from; an idle page says so', { timeout: 60000 }, async () => {
  const page = await start();
  const idle = () => page.evaluate(() => window.bitikIdle());
  assert.equal(await idle(), true);
  await page.evaluate(f => window.bitikIncoming(JSON.stringify({ url: 'data:text/plain,salom', name: f.name, mime: f.mime, size: 5, uri: f.uri, token: '0123456789abcdef', fromPicker: true, pickerAt: 'content://x' })), FAV);
  assert.equal(await idle(), false);
  await page.evaluate(() => window.bitikHome());
  assert.equal(await idle(), true); assert.equal((await seen(page)).viewer, false);
  assert.equal(await page.evaluate(() => window.__calls.filter(c => c[0] === 'pickFileAt').length), 0);
  await page.context().close();
});

test('the page hands its error journal over: what is there at the start, each new one, and that it was cleared', { timeout: 60000 }, async () => {
  const page = await start();
  const kept = () => page.evaluate(() => window.__calls.filter(c => c[0] === 'diagKeep').map(c => JSON.parse(c[1])));
  assert.deepEqual(await kept(), [[]]);
  await page.evaluate(() => { try { null.x; } catch (e) { logErr('sinov', e); } });
  const [e] = (await kept()).pop();
  assert.equal(e.w, 'sinov');
  // Journal.PAGE_FRAME: what the Android side takes for a frame of our own scripts; anything else it scrubs once more
  const FRAME = /^at (?:[\w.$<>[\] ]{1,80} \()?(?:[\w-]{1,40}\/){0,3}[\w.-]{1,40}\.(?:html|m?js)(?::\d{1,7}){0,2}\)?$/;
  await page.evaluate(() => { const err = new Error('x'); err.stack = 'Error: x\n    at async Object.render (https://appassets.androidplatform.net/index.html:1023:5)\n    at https://appassets.androidplatform.net/pdfjs/pdf.min.js:1:9'; logErr('sinov2', err); });
  await page.waitForTimeout(1200);
  const frames = (await kept()).pop().find(x => x.w === 'sinov2').s.split('\n');
  assert.equal(frames.length, 2); for (const f of frames) assert.match(f, FRAME);
  await page.evaluate(() => window.BitikErr.clear());
  assert.deepEqual((await kept()).pop(), []);
  await page.context().close();
});
