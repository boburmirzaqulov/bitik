'use strict';
/* A file reopens where it was left: page, scroll position, zoom and (Excel) the sheet. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

/* page: the floating page counter (PDF); zoom: the zoom HUD's text, which always holds the current zoom */
const state = page => page.evaluate(() => { const v = document.querySelector('#vbody'), sw = document.querySelector('#sw'), z = document.querySelector('#zHud'), pg = document.querySelector('#pgLbl'), tab = document.querySelector('#stabs button[aria-pressed="true"]');
  return { top: Math.round((sw || v).scrollTop), page: pg ? pg.textContent : '', zoom: z ? z.textContent : '', sheet: tab ? tab.textContent : '' }; });
const scrollTo = (page, y) => page.evaluate(y => { (document.querySelector('#sw') || document.querySelector('#vbody')).scrollTop = y; }, y);
const back = page => page.evaluate(() => window.bitikBack());
const saved = page => page.evaluate(() => JSON.parse(localStorage.getItem('bitik.pos.v1') || '{}'));
const near = (a, b, tol, what) => assert.ok(Math.abs(a - b) <= tol, `${what}: ${a} is not near ${b}`);

test('PDF: reopens on the same page at the same place, also after the app was restarted', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.pdf');
  const y = await page.evaluate(() => { const v = document.querySelector('#vbody'); const p = document.querySelector('.pdfpage[data-p="3"]'); v.scrollTop += p.getBoundingClientRect().top - v.getBoundingClientRect().top + 120; return Math.round(v.scrollTop); });
  await page.waitForTimeout(600);
  assert.equal((await state(page)).page, '3 / 3');
  await back(page);
  assert.equal(await page.locator('#viewer').isHidden(), true);
  await app.openFile(page, 'qidiruv.pdf');
  let st = await state(page);
  assert.equal(st.page, '3 / 3'); near(st.top, y, 4, 'scroll position after reopening');
  await page.reload(); await page.waitForTimeout(700);          // the app was closed and started again
  await app.openFile(page, 'qidiruv.pdf');
  st = await state(page);
  assert.equal(st.page, '3 / 3'); near(st.top, y, 4, 'scroll position after a restart');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('PDF: zoom is remembered together with the page', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.pdf');
  await page.keyboard.press('+'); await page.keyboard.press('+');
  await page.evaluate(() => { const v = document.querySelector('#vbody'); const p = document.querySelector('.pdfpage[data-p="2"]'); v.scrollTop += p.getBoundingClientRect().top - v.getBoundingClientRect().top + 60; });
  await page.waitForTimeout(600);
  const before = await state(page);
  assert.equal(before.zoom, '156%');
  await back(page);
  await app.openFile(page, 'qidiruv.pdf');
  const st = await state(page);
  assert.equal(st.zoom, '156%'); assert.equal(st.page, before.page); near(st.top, before.top, 6, 'scroll position at 156%');
  assert.ok(Math.abs(await page.evaluate(() => window.__bitikViewer.zoom()) - 1.5625) < 0.001, 'the document itself is not at 156%');
  await page.context().close();
});

test('Word and text files reopen at the place they were closed', { timeout: 120000 }, async () => {
  for (const [file, y] of [['qidiruv.docx', 300], ['qidiruv.txt', 2500]]) {
    const page = await app.open(browser, 'index.html');
    await app.openFile(page, file);
    await scrollTo(page, y); await page.waitForTimeout(600);
    const before = (await state(page)).top; near(before, y, 5, file + ' scrolled');
    await back(page);
    await app.openFile(page, file);
    near((await state(page)).top, before, 6, file + ' after reopening');
    assert.deepEqual(page.errors, []);
    await page.context().close();
  }
});

test('closing right after scrolling still keeps the place', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.txt');
  await scrollTo(page, 1800);
  await back(page);                                   // before the delayed save has run
  await app.openFile(page, 'qidiruv.txt');
  near((await state(page)).top, 1800, 6, 'position saved on close');
  await page.context().close();
});

test('Excel: the sheet and the place in it are remembered', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'kop-varaq.xlsx', 3000);
  await page.locator('#stabs button', { hasText: 'Fevral' }).click(); await page.waitForTimeout(400);
  await scrollTo(page, 1500); await page.waitForTimeout(600);
  const before = await state(page);
  assert.equal(before.sheet, 'Fevral'); near(before.top, 1500, 5, 'sheet scrolled');
  await back(page);
  await app.openFile(page, 'kop-varaq.xlsx', 3000);
  const st = await state(page);
  assert.equal(st.sheet, 'Fevral'); near(st.top, before.top, 8, 'place in the sheet');
  assert.ok((await app.text(page)).includes('Fevral'), 'the second sheet is not shown');
  await page.context().close();
});

test('a file left at the very start stores nothing; another file starts at the top', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.txt');
  await scrollTo(page, 900); await page.waitForTimeout(600);
  assert.equal(Object.keys(await saved(page)).length, 1);
  await scrollTo(page, 0); await page.waitForTimeout(600);
  assert.deepEqual(await saved(page), {}, 'a position at the start should not be kept');
  await scrollTo(page, 900); await page.waitForTimeout(600);
  await back(page);
  await app.openFile(page, 'qidiruv.docx');
  assert.equal((await state(page)).top, 0, 'a different file must open at the top');
  await page.context().close();
});

test('the reader can scroll away while the place is being restored', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.txt');
  await scrollTo(page, 2500); await page.waitForTimeout(600);
  await back(page);
  await page.setInputFiles('#fileIn', app.sample('qidiruv.txt'));
  await page.waitForFunction(() => document.querySelector('#vbody').scrollTop > 2000, null, { timeout: 10000 });
  await page.mouse.move(200, 400); await page.mouse.wheel(0, -1200);          // scroll up at once
  await page.waitForTimeout(1800);
  assert.ok((await state(page)).top < 1500, 'the view was pulled back to the stored place after the reader scrolled');
  await page.context().close();
});
