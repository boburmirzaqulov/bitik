'use strict';
/* Home screen lists: favourites and recent files (with a stand-in for the Android bridge). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('./lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const URI = n => 'content://com.android.providers.downloads.documents/document/' + n;
/* four recent files; three favourites, the first of which is also the recent file "Shartnoma.docx" */
const SEED = `if (!localStorage.getItem('seeded')) { localStorage.setItem('seeded', '1'); const now = Date.now(), u = n => ${JSON.stringify(URI(''))} + n;
  localStorage.setItem('bitik.recent.v1', JSON.stringify([['Hisobot.xlsx', 1], ['Shartnoma.docx', 2], ['Taqdimot.pptx', 3], ['Buyruq.pdf', 4]].map(([name, n]) => ({ uri: u(n), name, mime: '', size: 40000 * n, t: now - n * 3600e3 }))));
  localStorage.setItem('bitik.fav.v1', JSON.stringify([{ id: 'f1', uri: u(2), name: 'Shartnoma.docx', size: 80000, t: now }, { id: 'f2', uri: u(9), name: 'Pasport.pdf', size: 5000, t: now }, { id: 'f3', uri: u(8), name: 'Jadval.xlsx', size: 7000, t: now }])); }`;
const names = (page, list) => page.evaluate(s => [...document.querySelectorAll(s + ' li .nm b')].map(x => x.textContent), list);
const row = (page, list, name) => page.locator(list + ' li', { hasText: name });
const stored = (page, key) => page.evaluate(k => JSON.parse(localStorage.getItem(k) || '[]').map(x => x.name), key);

test('recent: X removes the row with an animation and updates storage', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { bridge: true, seed: SEED });
  await row(page, '#recent', 'Taqdimot.pptx').locator('[data-del]').click();
  // while the animation runs the row is still there, fading and not clickable
  const mid = await page.evaluate(() => { const li = [...document.querySelectorAll('#recent li')].find(l => l.textContent.includes('Taqdimot')); return li ? { animations: li.getAnimations().length, pointer: li.style.pointerEvents } : null; });
  assert.ok(mid && mid.animations >= 1 && mid.pointer === 'none', 'the row was removed without an animation: ' + JSON.stringify(mid));
  await page.waitForTimeout(700);
  assert.deepEqual(await names(page, '#recent'), ['Hisobot.xlsx', 'Shartnoma.docx', 'Buyruq.pdf']);
  assert.deepEqual(await stored(page, 'bitik.recent.v1'), ['Hisobot.xlsx', 'Shartnoma.docx', 'Buyruq.pdf']);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('recent: two quick X taps remove exactly those two files', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { bridge: true, seed: SEED });
  await row(page, '#recent', 'Hisobot.xlsx').locator('[data-del]').click();
  await row(page, '#recent', 'Buyruq.pdf').locator('[data-del]').click();
  await page.waitForTimeout(1000);
  assert.deepEqual(await names(page, '#recent'), ['Shartnoma.docx', 'Taqdimot.pptx']);
  await page.context().close();
});

test('favourites: removing the star animates the row out; undo brings it back', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { bridge: true, seed: SEED });
  await row(page, '#favList', 'Pasport.pdf').locator('[data-unfav]').click();
  await page.waitForTimeout(700);
  assert.deepEqual(await names(page, '#favList'), ['Shartnoma.docx', 'Jadval.xlsx']);
  await page.getByText('Qaytariş', { exact: true }).first().click();
  await page.waitForTimeout(400);
  assert.deepEqual(await names(page, '#favList'), ['Shartnoma.docx', 'Pasport.pdf', 'Jadval.xlsx']);
  // removing the star on the recent-files row removes the favourite as well
  await row(page, '#recent', 'Shartnoma.docx').locator('[data-fav]').click();
  await page.waitForTimeout(700);
  assert.deepEqual(await names(page, '#favList'), ['Pasport.pdf', 'Jadval.xlsx']);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('lists: with "reduce motion" the row disappears at once', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { bridge: true, seed: SEED, reducedMotion: true });
  await row(page, '#recent', 'Taqdimot.pptx').locator('[data-del]').click();
  await page.waitForTimeout(60);
  assert.deepEqual(await names(page, '#recent'), ['Hisobot.xlsx', 'Shartnoma.docx', 'Buyruq.pdf']);
  await page.context().close();
});

test('favourites starred in another Bitik screen appear on the open home screen', { timeout: 60000 }, async () => {
  // two pages of one context = the main screen and the screen a file from another app is opened in
  const main = await app.open(browser, 'index.html', { bridge: true });
  assert.deepEqual(await names(main, '#favList'), []);
  const other = await app.open(browser, 'index.html', { context: main.context() });
  await other.evaluate(u => localStorage.setItem('bitik.fav.v1', JSON.stringify([{ id: 'a1', uri: u, name: 'Telegramdan.pdf', mime: 'application/pdf', size: 12345, t: Date.now(), copied: true }])), 'content://uz.bitik.muharrir.fav/a1');
  await main.waitForTimeout(600);
  assert.deepEqual(await names(main, '#favList'), ['Telegramdan.pdf'], 'the storage event did not refresh the list');
  // the native side also calls bitikResume() when the screen returns to the front
  await main.evaluate(() => { const l = JSON.parse(localStorage.getItem('bitik.fav.v1')); l.push({ id: 'b2', uri: 'content://uz.bitik.muharrir.fav/b2', name: 'Ikkinchi.docx', size: 1, t: Date.now(), copied: true }); localStorage.setItem('bitik.fav.v1', JSON.stringify(l)); window.bitikResume(); });
  await main.waitForTimeout(400);
  assert.deepEqual(await names(main, '#favList'), ['Telegramdan.pdf', 'Ikkinchi.docx']);
  await main.context().close();
});
