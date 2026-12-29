'use strict';
/* The page under a native home page (Front.kt): it has a document on it or nothing, and says which. What the
   Android side makes of that is in FrontTest and, on a phone, in tests/device/native.test.js. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const FAV = { id: 'f1', uri: 'content://test.files/a.txt', src: 'content://test.files/a.txt', name: 'a.txt', mime: 'text/plain', size: 5, t: 1700000000000, copied: false };
const bridge = `window.__calls = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => typeof k !== 'string' || k === 'storeOpen' ? undefined : (...a) => { window.__calls.push([k, ...a]); } });
  if (!localStorage.getItem('bitik.fav.v1')) localStorage.setItem('bitik.fav.v1', ${JSON.stringify(JSON.stringify([FAV]))});`;
const start = () => app.open(browser, 'index.html', { seed: bridge });
const FRONT = ['documentIsShown', 'homeIsWanted'];
const front = page => page.evaluate(names => window.__calls.filter(c => names.includes(c[0])), FRONT);
const open = page => page.evaluate(f => window.bitikIncoming(JSON.stringify({ url: 'data:text/plain,salom', name: f.name, mime: f.mime, size: 5, uri: f.uri, token: '0123456789abcdef' })), FAV).then(() => page.waitForTimeout(600));
const back = page => page.evaluate(() => window.bitikBack());
const seen = page => page.evaluate(() => ({ viewer: !document.querySelector('#viewer').hidden, text: document.body.innerText.trim() }));

test('a document is reported when it is there and when it is closed, and without one the page is empty', { timeout: 60000 }, async () => {
  const page = await start();
  assert.deepEqual(await seen(page), { viewer: false, text: '' });
  assert.deepEqual(await front(page), [], 'nothing before something was asked for');
  assert.equal(await page.evaluate(() => window.__calls.filter(c => c[0] === 'ready').length), 1);
  await open(page);
  assert.deepEqual(await front(page), [['documentIsShown']]);
  assert.equal(await back(page), true);
  assert.deepEqual(await front(page), [['documentIsShown'], ['homeIsWanted', '']]);
  assert.deepEqual(await seen(page), { viewer: false, text: '' });
  assert.equal(await page.evaluate(() => JSON.parse(localStorage.getItem('bitik.recent.v1'))[0].name), 'a.txt', 'the file is among the recent ones all the same');
  assert.equal(await back(page), false, 'and there is nothing left for Back');
  assert.deepEqual(page.errors, []);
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
  // undone in the document already: the home page must not offer it once more
  await page.evaluate(f => localStorage.setItem('bitik.fav.v1', JSON.stringify([f])), FAV);
  await open(page);
  await page.click('#moreBtn'); await page.getByText('Tanlanganlardan olib taşlaş').click(); await page.getByText('Qaytariş', { exact: true }).click();
  await back(page);
  assert.equal((await front(page)).pop()[1], '');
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

test('while a favourite is being made the page is not idle, although its document is closed', { timeout: 60000 }, async () => {
  const page = await start();
  const idle = () => page.evaluate(() => window.bitikIdle());
  await page.evaluate(() => localStorage.removeItem('bitik.fav.v1'));
  await open(page);
  await page.click('#moreBtn'); await page.getByText('Tanlanganlarga qöşiş').click(); await page.getByText('Saqlaş', { exact: true }).click();
  const asked = await page.waitForFunction(() => window.__calls.find(c => c[0] === 'favAdd')).then(h => h.jsonValue());
  await back(page);
  assert.equal((await seen(page)).viewer, false);
  assert.equal(await idle(), false, 'given up now, the copy would be on no list');
  await page.evaluate(id => window.bitikCb(id, JSON.stringify({ uri: 'content://uz.bitik.muharrir.fav/x1/a.txt', name: 'a.txt', copied: true })), asked[2]);
  await page.waitForTimeout(100);
  assert.equal(await idle(), true);
  assert.equal(await page.evaluate(() => JSON.parse(localStorage.getItem('bitik.fav.v1')).length), 1);
  await page.context().close();
});

test('the picture of a favourite that the native home page has just taken off is not this page\'s to delete; a page that another app opened tidies up', { timeout: 60000 }, async () => {
  for (const external of [false, true]) {
    const page = await start();
    await page.evaluate(() => localStorage.setItem('bitik.thumbs.v1', JSON.stringify({ 'gone.pdf|5': { id: '0123456789abcdef01234567', t: Date.now(), k: 'c', w: 9, h: 9 } })));
    await page.reload(); await page.waitForTimeout(500); assert.ok(await page.evaluate(() => localStorage.getItem('bitik.thumbs.v1')), 'before it is known where the page is');
    await page.evaluate(([f, external]) => window.bitikIncoming(JSON.stringify({ url: 'data:text/plain,salom', name: f.name, mime: f.mime, size: 5, uri: f.uri, token: '0123456789abcdef', external })), [FAV, external]); await page.waitForTimeout(600);
    assert.equal(await page.evaluate(() => !!localStorage.getItem('bitik.thumbs.v1')), !external, 'no home page is there beside it');
    await page.context().close();
  }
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

/* The first PDF after a start took a second longer than on the web home page, which had loaded and drawn things by then (tests/device/start-time.js: "Recent PDF tapped"). */
test('while the native home page rests the page gets ready for a PDF: pdf.js and one worker for one document, no file read, nothing left on the screen', { timeout: 90000 }, async () => {
  const PDF = { ...FAV, id: 'f2', uri: 'content://test.files/q.pdf', src: 'content://test.files/q.pdf', name: 'q.pdf', mime: 'application/pdf' };
  const pdf = 'data:application/pdf;base64,' + fs.readFileSync(path.join(__dirname, '../.samples', 'qidiruv.pdf')).toString('base64');
  const workers = `{ const W = window.Worker; window.__workers = []; window.Worker = class extends W { constructor(u, o) { super(u, o); this.is = { url: String(u), ended: false }; window.__workers.push(this.is); } terminate() { this.is.ended = true; super.terminate(); } }; }`;
  const begin = async favs => {
    const page = await app.open(browser, 'index.html', { seed: `localStorage.setItem('bitik.fav.v1', ${JSON.stringify(JSON.stringify(favs))}); ${workers}` + bridge });
    page.asked = []; page.on('request', r => page.asked.push(r.url().replace(/^.*\/(?=[^/]+$)/, '').slice(0, 40)));
    return page;
  };
  const warm = async page => { await page.evaluate(() => window.bitikWarmUp()); await page.waitForTimeout(700); return page.evaluate(() => ({ workers: window.__workers.map(w => w.ended), sheets: document.querySelectorAll('.screen').length })); };
  const show = page => page.evaluate(([f, url]) => window.bitikIncoming(JSON.stringify({ url, name: f.name, mime: f.mime, size: 2400, uri: f.uri, token: '0123456789abcdef' })), [PDF, pdf]);

  let page = await begin([PDF]); const screens = await page.evaluate(() => document.querySelectorAll('.screen').length);
  assert.deepEqual(await warm(page), { workers: [false], sheets: screens }, 'one worker, and the empty sheet is gone');
  assert.deepEqual(page.asked.filter(u => /pdf/.test(u)).sort(), ['pdf.min.js', 'pdf.worker.min.js'], 'nothing else is loaded');
  assert.deepEqual(await front(page), [], 'the home page hears nothing of it'); assert.equal(await page.evaluate(() => window.bitikIdle()), true, 'and it can still be given up');
  assert.deepEqual((await warm(page)).workers, [false], 'asked twice, it is ready already');
  await show(page); await page.waitForSelector('.pdfpage canvas');
  assert.deepEqual(await page.evaluate(() => window.__workers.length), 1, 'the document takes the worker that is there');
  assert.deepEqual((await warm(page)).workers, [false], 'nothing is made ready behind a document');
  await back(page); await page.waitForTimeout(500);
  assert.deepEqual((await warm(page)).workers, [true, false], 'the next one gets a new worker, that of a closed document has ended');
  await page.evaluate(() => window.bitikCoolDown());
  assert.deepEqual((await page.evaluate(() => window.__workers.map(w => w.ended))), [true, true], 'the phone needs its memory');
  await show(page); await page.waitForSelector('.pdfpage canvas'); assert.deepEqual(page.errors, []);
  await page.evaluate(() => window.bitikCoolDown()); assert.equal(await page.evaluate(() => window.__workers.at(-1).ended), false, 'not the worker of an open document');
  await page.context().close();

  page = await begin([FAV]);
  assert.deepEqual((await warm(page)).workers, [], 'no PDF in the lists'); assert.deepEqual(page.asked.filter(u => /pdf/.test(u)), []);
  await show(page); await page.waitForSelector('.pdfpage canvas'); assert.deepEqual(page.errors, [], 'a PDF opens without it as ever');
  await page.context().close();

  page = await begin([PDF]);
  await page.evaluate(() => { window.bitikWarmUp(); window.bitikCoolDown(); }); await page.waitForTimeout(700);
  assert.deepEqual(await page.evaluate(() => [!!window.pdfjsLib, window.__workers.length]), [true, 0], 'memory was short while pdf.js was still loading');
  assert.deepEqual((await warm(page)).workers, [false], 'and when it is asked for again, it comes');
  await page.context().close();
});
