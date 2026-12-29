'use strict';
/* What is chosen on a native screen (the home page, Settings) or in another Bitik screen reaches the pages: the theme, night reading, "keep the screen on", the list of favourites. The
   native side writes it into the store, and web/store.js tells an open page with a storage event; here another page of the same browser does it. A page that is opened later reads it. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

/* records every bridge call */
const BRIDGE = `window.__calls = []; window.__events = [];
  for (const ev of ['bitik:theme', 'bitik:night']) document.addEventListener(ev, e => window.__events.push([ev, JSON.parse(JSON.stringify(e.detail))]));
  window.BitikAndroid = new Proxy({}, { get: (t, k) => typeof k !== 'string' || k === 'storeOpen' ? undefined : (...a) => { window.__calls.push([k, ...a]); return undefined; } });`;
const calls = (page, k) => page.evaluate(k => window.__calls.filter(c => c[0] === k).map(c => c.slice(1)), k);
const back = page => page.evaluate(() => window.bitikBack());
/** The page, and the other screen that writes. */
async function two(name = 'index.html', seed = '') {
  const page = await app.open(browser, name, { seed: BRIDGE + seed }), other = await page.context().newPage(); await other.goto(app.BASE + 'licenses.html');
  return { page, put: async (k, v) => { await other.evaluate(([k, v]) => localStorage.setItem(k, v), [k, v]); await page.waitForTimeout(150); } };
}

test('theme: an open page takes the choice at once, and the bars of the phone with it; a page that starts has it before the first paint', { timeout: 60000 }, async () => {
  const { page, put } = await two(); await page.emulateMedia({ colorScheme: 'light' });
  const state = () => page.evaluate(() => ({ attr: document.documentElement.getAttribute('data-theme'), bg: getComputedStyle(document.body).backgroundColor }));
  assert.deepEqual(await state(), { attr: null, bg: 'rgb(228, 232, 230)' });
  await put('bitik.theme', 'dark');
  assert.deepEqual(await state(), { attr: 'dark', bg: 'rgb(17, 24, 22)' });
  assert.deepEqual((await calls(page, 'setBars')).pop(), ['#111816', '#111816'], 'the bars did not follow');
  assert.deepEqual(await page.evaluate(() => window.__events.filter(e => e[0] === 'bitik:theme').map(e => e[1])), [{ theme: 'dark', dark: true }]);
  // the light choice wins over a dark phone; "System" follows the phone again
  await page.emulateMedia({ colorScheme: 'dark' }); await put('bitik.theme', 'light');
  assert.deepEqual(await state(), { attr: 'light', bg: 'rgb(228, 232, 230)' }); assert.deepEqual((await calls(page, 'setBars')).pop(), ['#E4E8E6', '#E4E8E6']);
  await put('bitik.theme', 'system'); assert.deepEqual(await state(), { attr: null, bg: 'rgb(17, 24, 22)' }); assert.equal(await page.evaluate(() => window.BitikTheme.isDark()), true);
  await put('bitik.theme', 'dark'); await page.emulateMedia({ colorScheme: 'light' });
  await page.addInitScript(() => { new MutationObserver((ms, o) => { if (document.body) { window.__atBody = document.documentElement.getAttribute('data-theme'); o.disconnect(); } }).observe(document, { childList: true, subtree: true }); });
  await page.reload(); await page.waitForTimeout(300);
  assert.equal(await page.evaluate(() => window.__atBody), 'dark', 'the theme came after the page started to draw'); assert.equal((await state()).bg, 'rgb(17, 24, 22)');
  assert.deepEqual((await calls(page, 'setTheme'))[0], ['dark'], 'the phone was not told at start');
  assert.deepEqual(page.errors, []); await page.context().close();
});

test('theme: the editor and the licences page follow the choice', { timeout: 60000 }, async () => {
  const { page, put } = await two('editor.html', `if (!localStorage.getItem('seeded')) { localStorage.setItem('seeded', '1'); localStorage.setItem('bitik.theme', 'dark'); localStorage.setItem('bitik.awake', '1'); }`);
  await page.emulateMedia({ colorScheme: 'light' });
  const bg = () => page.evaluate(() => getComputedStyle(document.body).backgroundColor);
  assert.equal(await bg(), 'rgb(17, 24, 22)'); assert.deepEqual((await calls(page, 'setBars'))[0], ['#19211F', '#19211F'], 'the editor\'s bars are not dark');
  assert.deepEqual(await calls(page, 'setKeepAwake'), [[true]], 'the editor did not keep the screen on');
  await put('bitik.theme', 'light'); assert.equal(await bg(), 'rgb(228, 232, 230)'); assert.deepEqual((await calls(page, 'setBars')).pop(), ['#F8F9F8', '#F8F9F8']);
  await page.goto(app.BASE + 'licenses.html'); await page.waitForTimeout(300); assert.equal(await bg(), 'rgb(228, 232, 230)');
  await put('bitik.theme', 'dark'); assert.equal(await bg(), 'rgb(17, 24, 22)'); await page.reload(); await page.waitForTimeout(300); assert.equal(await bg(), 'rgb(17, 24, 22)');
  assert.deepEqual(page.errors, []); await page.context().close();
});

test('night reading: a dark page of an open document follows the choice', { timeout: 60000 }, async () => {
  const { page, put } = await two('index.html', `if (!localStorage.getItem('bitik.theme')) localStorage.setItem('bitik.theme', 'dark');`), night = () => page.evaluate(() => document.querySelector('#viewer').classList.contains('night'));
  await app.openFile(page, 'qidiruv.docx', 2000); assert.equal(await night(), false);
  await put('bitik.night', '1'); assert.equal(await night(), true); await put('bitik.night', '0'); assert.equal(await night(), false);
  assert.deepEqual(page.errors, []); await page.context().close();
});

test('"keep the screen on": only while a document is open, by the choice of the moment it is opened', { timeout: 90000 }, async () => {
  const { page, put } = await two(), asked = () => calls(page, 'setKeepAwake');
  assert.deepEqual(await asked(), [[false]], 'the start should let the screen sleep (back from the editor)');
  await put('bitik.awake', '1'); assert.deepEqual(await asked(), [[false]], 'kept on with no document open');
  await app.openFile(page, 'qidiruv.txt', 1500); assert.deepEqual((await asked()).pop(), [true], 'not kept on while the document is open');
  await back(page); assert.deepEqual((await asked()).pop(), [false], 'not let go when the viewer closed');
  await put('bitik.awake', '0'); const n = (await asked()).length;
  await app.openFile(page, 'qidiruv.txt', 1500); assert.equal((await asked()).length, n, 'asked to keep the screen on although the switch is off');
  assert.deepEqual(page.errors, []); await page.context().close();
});

test('favourites changed on another screen: the open document has its star and its name from them, after bitikResume() too', { timeout: 60000 }, async () => {
  const { page, put } = await two(), uri = 'content://test.files/a.txt', fav = title => ({ id: 'a1', uri, src: uri, name: 'a.txt', mime: 'text/plain', size: 5, t: 1, ...(title ? { title } : {}) });
  await page.evaluate(uri => window.bitikIncoming(JSON.stringify({ url: 'data:text/plain,salom', name: 'a.txt', mime: 'text/plain', size: 5, uri, token: '0123456789abcdef' })), uri); await page.waitForTimeout(600);
  const said = async () => { await page.click('#moreBtn'); const t = await page.textContent('.vs-row[data-row="fav"]'); await back(page); return [await page.textContent('#vName'), /olib/.test(t)]; };
  assert.deepEqual(await said(), ['a.txt', false]);
  await put('bitik.fav.v1', JSON.stringify([fav('Ijara')])); assert.deepEqual(await said(), ['Ijara', true], 'the storage event did not reach the document');
  // the native side also calls bitikResume() when the screen returns to the front
  await page.evaluate(v => { localStorage.setItem('bitik.fav.v1', v); window.bitikResume(); }, JSON.stringify([fav('Boşqa nom')])); await page.waitForTimeout(150); assert.deepEqual(await said(), ['Boşqa nom', true]);
  await put('bitik.fav.v1', '[]'); assert.deepEqual(await said(), ['a.txt', false]);
  assert.deepEqual(page.errors, []); await page.context().close();
});
