'use strict';
/* Home screen lists: favourites and recent files (with a stand-in for the Android bridge): removing a file through
   its press-and-hold sheet, the animations, undo, and lists refreshed by another Bitik screen. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('./lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const URI = n => 'content://com.android.providers.downloads.documents/document/' + n;
/* four recent files (today at noon, so a run just after midnight keeps them on one day); three favourites, the first of
   which is also the recent file "Shartnoma.docx" */
const SEED = `if (!localStorage.getItem('seeded')) { localStorage.setItem('seeded', '1'); const now = new Date().setHours(12, 0, 0, 0), u = n => ${JSON.stringify(URI(''))} + n;
  localStorage.setItem('bitik.recent.v1', JSON.stringify([['Hisobot.xlsx', 1], ['Shartnoma.docx', 2], ['Taqdimot.pptx', 3], ['Buyruq.pdf', 4]].map(([name, n]) => ({ uri: u(n), name, mime: '', size: 40000 * n, t: now - n * 60e3 }))));
  localStorage.setItem('bitik.fav.v1', JSON.stringify([{ id: 'f1', uri: u(2), name: 'Shartnoma.docx', size: 80000, t: now }, { id: 'f2', uri: u(9), name: 'Pasport.pdf', size: 5000, t: now }, { id: 'f3', uri: u(8), name: 'Jadval.xlsx', size: 7000, t: now }])); }`;
const names = (page, list) => page.evaluate(s => [...document.querySelectorAll(s === '#favList' ? '#favList .cov-n' : '#recent .rn')].map(x => x.textContent), list);
const row = (page, name) => page.locator('#recent .rrow', { hasText: name });
const card = (page, name) => page.locator('#favList .cov', { hasText: name });
const stored = (page, key) => page.evaluate(k => JSON.parse(localStorage.getItem(k) || '[]').map(x => x.name), key);
/* a long press with the mouse (the page times it; a touch hold works the same way) */
async function hold(page, loc) {
  const b = await loc.boundingBox();
  await page.mouse.move(b.x + b.width / 3, b.y + b.height / 2);
  await page.mouse.down(); await page.waitForTimeout(650); await page.mouse.up();
  await page.waitForTimeout(100);
}
const sheetAction = (page, label) => page.locator('.act-sheet button', { hasText: label }).click();

test('recent: press and hold opens the sheet (the file does not open); "Röyxatdan öçiriş" animates the row out and updates storage', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { bridge: true, seed: SEED });
  await hold(page, row(page, 'Taqdimot.pptx').locator('.rmain'));
  assert.ok(await page.isVisible('.act-sheet'), 'no action sheet after a long press');
  assert.equal(await page.textContent('.act-sheet h2'), 'Taqdimot.pptx');
  assert.equal(await page.isVisible('#viewer'), false, 'the file was opened as well');
  assert.equal(await page.$('.toast:not([hidden])'), null, 'the hold also ran a tap (the bridge would have said the file is gone)');
  await sheetAction(page, 'Röyxatdan öçiriş');
  // while the animation runs the row is still there, fading and not clickable
  const mid = await page.evaluate(() => { const li = [...document.querySelectorAll('#recent .rrow')].find(l => l.textContent.includes('Taqdimot')); return li ? { animations: li.getAnimations().length, pointer: li.style.pointerEvents } : null; });
  assert.ok(mid && mid.animations >= 1 && mid.pointer === 'none', 'the row was removed without an animation: ' + JSON.stringify(mid));
  await page.waitForTimeout(700);
  assert.equal(await page.$('.act-sheet'), null);
  assert.deepEqual(await names(page, '#recent'), ['Hisobot.xlsx', 'Shartnoma.docx', 'Buyruq.pdf']);
  assert.deepEqual(await stored(page, 'bitik.recent.v1'), ['Hisobot.xlsx', 'Shartnoma.docx', 'Buyruq.pdf']);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('recent: the context-menu key opens the same sheet; the focus moves to the next row after removing; Escape closes it', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { bridge: true, seed: SEED });
  await row(page, 'Shartnoma.docx').locator('.rmain').focus();
  await page.keyboard.press('ContextMenu');
  await page.waitForTimeout(100);
  assert.ok(await page.isVisible('.act-sheet'), 'the context-menu key did not open the sheet');
  assert.equal(await page.evaluate(() => document.activeElement.closest('.act-sheet') !== null), true, 'the focus is not in the sheet');
  // the file is a favourite: the sheet offers to unstar it
  assert.deepEqual(await page.$$eval('.act-sheet button', bs => bs.map(b => b.textContent.trim())), ['Tanlanganlardan olib taşlaş', 'Röyxatdan öçiriş', 'Bekor qiliş']);
  await page.keyboard.press('Escape');
  assert.equal(await page.$('.act-sheet'), null);
  assert.equal(await page.evaluate(() => document.activeElement.closest('.rrow').querySelector('.rn').textContent), 'Shartnoma.docx', 'the focus did not return to the row');
  await page.keyboard.press('Shift+F10');
  await page.waitForTimeout(100);
  await sheetAction(page, 'Röyxatdan öçiriş');
  await page.waitForTimeout(700);
  assert.deepEqual(await names(page, '#recent'), ['Hisobot.xlsx', 'Taqdimot.pptx', 'Buyruq.pdf']);
  assert.equal(await page.evaluate(() => document.activeElement.closest('.rrow') && document.activeElement.closest('.rrow').querySelector('.rn').textContent), 'Taqdimot.pptx', 'the focus was lost');
  await page.context().close();
});

test('recent: two quick removals remove exactly those two files; the last file of a day takes its heading with it', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { bridge: true, seed: SEED + `;(() => { const l = JSON.parse(localStorage.getItem('bitik.recent.v1')); l[3].t -= 3 * 864e5; localStorage.setItem('bitik.recent.v1', JSON.stringify(l)); })()` });
  assert.equal(await page.locator('#recent .rgrp').count(), 2);
  for (const n of ['Hisobot.xlsx', 'Buyruq.pdf']) {
    await row(page, n).locator('.rmain').dispatchEvent('contextmenu');
    await sheetAction(page, 'Röyxatdan öçiriş');
  }
  await page.waitForTimeout(1000);
  assert.deepEqual(await names(page, '#recent'), ['Shartnoma.docx', 'Taqdimot.pptx']);
  assert.equal(await page.locator('#recent .rgrp').count(), 1, 'an empty day heading stayed');
  await page.context().close();
});

test('favourites: removing a cover from its sheet animates it out of the strip; undo brings it back; the sheet of a recent row unstars too', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { bridge: true, seed: SEED });
  assert.deepEqual(await names(page, '#favList'), ['Shartnoma.docx', 'Pasport.pdf', 'Jadval.xlsx']);
  await hold(page, card(page, 'Pasport.pdf'));
  assert.deepEqual(await page.$$eval('.act-sheet button', bs => bs.map(b => b.textContent.trim())), ['Tanlanganlardan olib taşlaş', 'Bekor qiliş']);
  await sheetAction(page, 'Tanlanganlardan olib taşlaş');
  // the cover fades while its column closes (the strip scrolls sideways: its width goes, not its height)
  const mid = await page.evaluate(() => { const li = [...document.querySelectorAll('#favList>li')].find(l => l.textContent.includes('Pasport')); return li ? { animations: li.getAnimations().length, pointer: li.style.pointerEvents } : null; });
  assert.ok(mid && mid.animations >= 1 && mid.pointer === 'none', 'the cover was removed without an animation: ' + JSON.stringify(mid));
  await page.waitForTimeout(700);
  assert.deepEqual(await names(page, '#favList'), ['Shartnoma.docx', 'Jadval.xlsx']);
  await page.getByText('Qaytariş', { exact: true }).first().click();
  await page.waitForTimeout(400);
  assert.deepEqual(await names(page, '#favList'), ['Shartnoma.docx', 'Pasport.pdf', 'Jadval.xlsx']);
  // the recent row of a favourite carries a small star (not a button); its hold sheet unstars it
  assert.equal(await row(page, 'Shartnoma.docx').locator('.rs').count(), 1);
  assert.equal(await page.locator('#recent button[aria-pressed], #recent .rstar').count(), 0, 'a star toggle is back on the rows');
  await row(page, 'Shartnoma.docx').locator('.rmain').dispatchEvent('contextmenu');
  await sheetAction(page, 'Tanlanganlardan olib taşlaş');
  await page.waitForTimeout(700);
  assert.deepEqual(await names(page, '#favList'), ['Pasport.pdf', 'Jadval.xlsx']);
  assert.equal(await row(page, 'Shartnoma.docx').locator('.rs').count(), 0, 'the star stayed on the row');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('lists: with "reduce motion" the row and the cover disappear at once', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { bridge: true, seed: SEED, reducedMotion: true });
  await row(page, 'Taqdimot.pptx').locator('.rmain').dispatchEvent('contextmenu');
  await sheetAction(page, 'Röyxatdan öçiriş');
  await page.waitForTimeout(60);
  assert.deepEqual(await names(page, '#recent'), ['Hisobot.xlsx', 'Shartnoma.docx', 'Buyruq.pdf']);
  await card(page, 'Jadval.xlsx').dispatchEvent('contextmenu');
  await sheetAction(page, 'Tanlanganlardan olib taşlaş');
  await page.waitForTimeout(60);
  assert.deepEqual(await names(page, '#favList'), ['Shartnoma.docx', 'Pasport.pdf']);
  await page.context().close();
});

test('favourites starred in another Bitik screen appear on the open home screen', { timeout: 60000 }, async () => {
  // two pages of one context = the main screen and the screen a file from another app is opened in
  const main = await app.open(browser, 'index.html', { bridge: true });
  assert.deepEqual(await names(main, '#favList'), []);
  assert.ok(await main.isVisible('#hFirst'), 'first run: the welcome is shown');
  const other = await app.open(browser, 'index.html', { context: main.context() });
  await other.evaluate(u => localStorage.setItem('bitik.fav.v1', JSON.stringify([{ id: 'a1', uri: u, name: 'Telegramdan.pdf', mime: 'application/pdf', size: 12345, t: Date.now(), copied: true }])), 'content://uz.bitik.muharrir.fav/a1');
  await main.waitForTimeout(600);
  assert.deepEqual(await names(main, '#favList'), ['Telegramdan.pdf'], 'the storage event did not refresh the list');
  assert.equal(await main.isVisible('#hFirst'), false, 'the welcome stayed over the favourites');
  // the native side also calls bitikResume() when the screen returns to the front
  await main.evaluate(() => { const l = JSON.parse(localStorage.getItem('bitik.fav.v1')); l.push({ id: 'b2', uri: 'content://uz.bitik.muharrir.fav/b2', name: 'Ikkinchi.docx', size: 1, t: Date.now(), copied: true }); localStorage.setItem('bitik.fav.v1', JSON.stringify(l)); window.bitikResume(); });
  await main.waitForTimeout(400);
  assert.deepEqual(await names(main, '#favList'), ['Telegramdan.pdf', 'Ikkinchi.docx']);
  await main.context().close();
});
