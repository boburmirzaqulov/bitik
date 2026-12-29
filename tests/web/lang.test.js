'use strict';
/* Changing the language switches the page in place, in one step: no reload (which flashed a blank screen and
   showed the Uzbek text for a moment), the Uzbek source comes back exactly, and the document is never touched. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const RECORDING_BRIDGE = `window.__calls = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => ${app.GONE} ? undefined : (...a) => { window.__calls.push([k, ...a]); } });`;
/* what native Settings do to an open page: store.js takes the language over and says so with a storage event. The body is read in the same step: a reload or a later translation pass
   would not be seen */
const switchTo = (page, lang) => page.evaluate(l => { localStorage.setItem('bitik.lang', l); window.dispatchEvent(new StorageEvent('storage', { key: 'bitik.lang', newValue: l })); return { body: document.body.innerText, lang: document.documentElement.lang }; }, lang);
/* the editor has its own button: the menu of languages */
const pick = (page, name) => page.evaluate(n => {
  document.querySelector('.bk-langbtn').click(); [...document.querySelectorAll('.bk-langmenu button')].find(b => b.textContent.trim() === n).click();
  return { body: document.body.innerText, lang: document.documentElement.lang };
}, name);

test('an open document: the language changes in place, without a reload, and every language round-trips to the same Uzbek', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: RECORDING_BRIDGE });
  await app.openFile(page, 'qidiruv.docx', 2500); await page.evaluate(() => { window.__stillHere = 1; });
  const doc = () => page.evaluate(() => document.querySelector('#vbody').innerHTML), was = await doc();
  await page.click('#moreBtn'); await page.waitForSelector('.vsheet');
  const uz = await page.evaluate(() => document.body.innerText); assert.match(uz, /Tahrirlaş/); assert.match(uz, /Fayl haqida/);
  let r = await switchTo(page, 'en');
  assert.match(r.body, /Edit/, 'not English in the same step'); assert.match(r.body, /File info/); assert.doesNotMatch(r.body, /Tahrirlaş|Fayl haqida/, 'Uzbek text left over'); assert.equal(r.lang, 'en');
  r = await switchTo(page, 'ru'); assert.match(r.body, /О файле/); assert.doesNotMatch(r.body, /File info/, 'English text left over');
  r = await switchTo(page, 'uzc'); assert.match(r.body, /Таҳрирлаш/); assert.equal(r.lang, 'uz-Cyrl');
  await switchTo(page, 'kaa'); r = await switchTo(page, 'uz');
  assert.equal(r.body, uz, 'the Uzbek text did not come back exactly'); assert.equal(await doc(), was, 'the document was touched');
  assert.equal(await page.evaluate(() => window.__stillHere), 1, 'the page was reloaded');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a file opened after the switch is shown in the new language, also after switching back to Uzbek', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await page.waitForTimeout(400);
  await switchTo(page, 'en');
  await app.openFile(page, 'qidiruv.pdf');
  assert.match(await page.textContent('#vMeta'), /3 pages/);
  await page.evaluate(() => window.bitikBack());
  await switchTo(page, 'uz');
  await app.openFile(page, 'qidiruv.pdf');
  assert.match(await page.textContent('#vMeta'), /3 sahifa/);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('editor: the interface switches in place, the document text is not touched', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'editor.html', { seed: RECORDING_BRIDGE });
  await page.waitForTimeout(500);
  await page.evaluate(() => { window.__stillHere = 1; const d = document.querySelector('#doc'); d.innerHTML = '<p>Fayl oçiş — bu hujjat matni, tarjima qilinmaydi.</p>'; d.dispatchEvent(new Event('input', { bubbles: true })); });
  const docBefore = await page.evaluate(() => document.querySelector('#doc').innerHTML);
  const title = () => page.evaluate(() => document.querySelector('#title').value);
  assert.equal(await title(), 'Nomsiz hujjat');
  const r = await pick(page, 'Русский');
  assert.equal(r.lang, 'ru');
  assert.match(r.body, /Главная|Вставка|Файл/);
  assert.equal(await page.evaluate(() => document.querySelector('#doc').innerHTML), docBefore, 'the document text was changed');
  assert.equal(await title(), 'Документ без названия', 'the default title did not follow the language');
  await pick(page, 'Özbekça');
  assert.equal(await title(), 'Nomsiz hujjat');
  assert.deepEqual(await page.evaluate(() => window.__calls.filter(c => c[0] === 'storeSet' && c[1] === 'bitik.lang').map(c => c[3])), ['ru', 'uz'], 'Android was not told');
  assert.equal(await page.evaluate(() => window.__stillHere), 1, 'the editor was reloaded');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});
