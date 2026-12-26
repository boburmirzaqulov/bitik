'use strict';
/* Changing the language switches the page in place, in one step: no reload (which flashed a blank screen and
   showed the Uzbek text for a moment), the Uzbek source comes back exactly, and the document is never touched. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const RECORDING_BRIDGE = `window.__calls = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => (...a) => { window.__calls.push([k, ...a]); return k === 'openUri' ? '' : (k === 'favCheck' ? setTimeout(() => window.bitikCb(a[1], JSON.stringify(JSON.parse(a[0]).map(() => true))), 5) : undefined); } });
  if (!localStorage.getItem('seeded')) { localStorage.setItem('seeded', '1'); const now = new Date().setHours(12, 0, 0, 0);          // noon: one file today, whatever the time
    localStorage.setItem('bitik.recent.v1', JSON.stringify([{ uri: 'content://x/1', name: 'Hisobot.xlsx', mime: '', size: 40000, t: now - 3600e3 }, { uri: 'content://x/2', name: 'Shartnoma.docx', mime: '', size: 80000, t: now - 30 * 86400e3 }])); }`;
/* picks a language from the menu and reads the page in the same step: a reload or a later translation pass would not be seen.
   The editor has its own language button; on the home page the picker hangs off Settings › language. */
const switchTo = (page, name) => page.evaluate(n => {
  const own = document.querySelector('.bk-langbtn');
  if (own) own.click();
  else { if (document.querySelector('#settings').hidden) document.querySelector('#setBtn').click(); document.querySelector('#langRow').click(); }
  const item = [...document.querySelectorAll('.bk-langmenu button')].find(b => b.textContent.trim() === n);
  item.click();
  const shown = own ? document.querySelector('.bk-langbtn') : document.querySelector('#langVal');
  return { body: document.body.innerText, btn: shown.textContent.trim(), lang: document.documentElement.lang };
}, name);

test('home: the language changes in place, without a reload, and every language round-trips to the same Uzbek', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: RECORDING_BRIDGE });
  await page.waitForTimeout(400);
  await page.evaluate(() => { window.__stillHere = 1; });
  assert.match(await page.evaluate(() => document.body.innerText), /Fayl oçiş/);
  await page.click('#setBtn');
  const uz = await page.evaluate(() => document.body.innerText);
  assert.match(uz, /Sozlamalar/);

  let r = await switchTo(page, 'English');
  assert.match(r.body, /Settings/, 'not English in the same step');
  assert.match(r.body, /App language/);
  assert.doesNotMatch(r.body, /Sozlamalar|Ilova tili|Körinişi/, 'Uzbek text left over');
  assert.deepEqual([r.btn, r.lang], ['English', 'en']);
  await page.evaluate(() => window.bitikBack());          // the home page behind Settings changed too
  const home = await page.evaluate(() => document.body.innerText);
  assert.match(home, /Open a file/); assert.match(home, /Today/);
  assert.doesNotMatch(home, /Fayl oçiş|Yangi|Bugun/, 'Uzbek text left over on the home page');
  r = await switchTo(page, 'Русский');
  assert.match(r.body, /Настройки/);
  assert.doesNotMatch(r.body, /Settings/, 'English text left over');
  r = await switchTo(page, 'Ўзбекча');
  assert.match(r.body, /Созламалар/);
  r = await switchTo(page, 'Qaraqalpaqsha');
  r = await switchTo(page, 'Özbekça');
  assert.equal(r.body, uz, 'the Uzbek text did not come back exactly');

  assert.equal(await page.evaluate(() => window.__stillHere), 1, 'the page was reloaded');
  assert.equal(await page.evaluate(() => localStorage.getItem('bitik.lang')), 'uz');
  assert.deepEqual(await page.evaluate(() => window.__calls.filter(c => c[0] === 'storeSet' && c[1] === 'bitik.lang').map(c => c[3]).slice(-5)), ['en', 'ru', 'uzc', 'kaa', 'uz'], 'Android was not told');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('home: lists built in code (dates, sizes) follow the new language', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: RECORDING_BRIDGE });
  await page.waitForTimeout(400);
  const recent = () => page.evaluate(() => document.querySelector('#recent').innerText);
  const months = ['yanvar', 'fevral', 'mart', 'aprel', 'may', 'iyun', 'iyul', 'avgust', 'sentabr', 'oktabr', 'noyabr', 'dekabr'];
  assert.match(await recent(), /Hisobot\.xlsx/);
  await switchTo(page, 'English');
  const en = await recent();
  assert.ok(!months.some(m => en.includes(m.slice(0, 3) + ' ') || en.includes('-' + m.slice(0, 3))), 'an Uzbek month stayed in the list: ' + en);
  assert.match(en, /today|Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec/);
  await page.context().close();
});

test('a file opened after the switch is shown in the new language, also after switching back to Uzbek', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await page.waitForTimeout(400);
  await switchTo(page, 'English');
  await app.openFile(page, 'qidiruv.pdf');
  assert.match(await page.textContent('#vMeta'), /3 pages/);
  await page.evaluate(() => window.bitikBack());
  await switchTo(page, 'Özbekça');
  await app.openFile(page, 'qidiruv.pdf');
  assert.match(await page.textContent('#vMeta'), /3 sahifa/);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('editor: the interface switches in place, the document text is not touched', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'editor.html');
  await page.waitForTimeout(500);
  await page.evaluate(() => { window.__stillHere = 1; const d = document.querySelector('#doc'); d.innerHTML = '<p>Fayl oçiş — bu hujjat matni, tarjima qilinmaydi.</p>'; d.dispatchEvent(new Event('input', { bubbles: true })); });
  const docBefore = await page.evaluate(() => document.querySelector('#doc').innerHTML);
  const title = () => page.evaluate(() => document.querySelector('#title').value);
  assert.equal(await title(), 'Nomsiz hujjat');
  const r = await switchTo(page, 'Русский');
  assert.equal(r.lang, 'ru');
  assert.match(r.body, /Главная|Вставка|Файл/);
  assert.equal(await page.evaluate(() => document.querySelector('#doc').innerHTML), docBefore, 'the document text was changed');
  assert.equal(await title(), 'Документ без названия', 'the default title did not follow the language');
  await switchTo(page, 'Özbekça');
  assert.equal(await title(), 'Nomsiz hujjat');
  assert.equal(await page.evaluate(() => window.__stillHere), 1, 'the editor was reloaded');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});
