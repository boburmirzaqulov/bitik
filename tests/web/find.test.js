'use strict';
/* Find in document: the first row of the ⋮ menu sheet opens a bar; hits are counted, marked and scrolled to; the document is not changed. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

async function openWithFind(file, wait) {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, file, wait);
  await page.click('#moreBtn');
  const first = page.locator('.vs-row').first();
  assert.equal((await first.textContent()).trim(), 'Hujjatdan qidiriş', 'find is not the first menu item');
  await first.click();
  assert.equal(await page.locator('#findBar').isVisible(), true);
  assert.equal(await page.evaluate(() => document.activeElement.id), 'findIn', 'the search field should have the focus');
  await page.waitForFunction(() => !document.querySelector('.vsheet-back'), null, { timeout: 2000 });          // the menu closed
  return page;
}
async function find(page, q) { await page.fill('#findIn', q); await page.waitForTimeout(900); return (await page.textContent('#findCnt')).trim(); }
const marks = page => page.evaluate(() => ({ all: CSS.highlights.has('bk-find') ? CSS.highlights.get('bk-find').size : 0, cur: CSS.highlights.has('bk-find-cur') ? CSS.highlights.get('bk-find-cur').size : 0 }));
const scrollTop = page => page.evaluate(() => document.querySelector('#vbody').scrollTop);

test('Word: counts, marks and scrolls to hits; next/previous wrap around', { timeout: 120000 }, async () => {
  const page = await openWithFind('qidiruv.docx');
  const before = await page.evaluate(() => document.querySelector('#vbody').innerHTML);
  assert.equal(await find(page, 'kelishuv'), '1 / 3');
  assert.deepEqual(await marks(page), { all: 3, cur: 1 });
  assert.ok(await scrollTop(page) > 100, 'the view did not scroll to the first hit');
  await page.click('#findNext'); await page.click('#findNext');
  assert.equal((await page.textContent('#findCnt')).trim(), '3 / 3');
  await page.click('#findNext');
  assert.equal((await page.textContent('#findCnt')).trim(), '1 / 3', 'next did not wrap to the first hit');
  await page.click('#findPrev');
  assert.equal((await page.textContent('#findCnt')).trim(), '3 / 3', 'previous did not wrap to the last hit');
  await page.press('#findIn', 'Enter');
  assert.equal((await page.textContent('#findCnt')).trim(), '1 / 3', 'Enter did not go to the next hit');
  assert.equal(await page.evaluate(() => document.querySelector('#vbody').innerHTML), before, 'searching changed the document');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('Word: a word stored in two pieces is found; nothing found is shown as 0', { timeout: 120000 }, async () => {
  const page = await openWithFind('qidiruv.docx');
  assert.equal(await find(page, 'hisobot'), '1 / 1');
  assert.equal(await find(page, 'HISOBOT 2026'), '1 / 1');
  assert.equal(await find(page, 'yoqnarsa'), '0');
  assert.equal(await page.evaluate(() => document.querySelector('#findBar').classList.contains('none')), true);
  assert.deepEqual(await marks(page), { all: 0, cur: 0 });
  assert.equal(await find(page, 'qarori band'), '0', 'a hit must not run from one paragraph into the next');
  await page.context().close();
});

test('Word: old and new Uzbek spelling find each other, whatever apostrophe is typed', { timeout: 120000 }, async () => {
  const page = await openWithFind('qidiruv.docx');
  for (const q of ['shahar', 'şahar', 'özbek', "o'zbek", 'oʻzbek', 'o‘zbek', 'çöl', "cho'l"]) assert.equal(await find(page, q), '1 / 2', 'query: ' + q);
  await page.context().close();
});

test('closing the bar (button, Escape, Back) removes the marks', { timeout: 120000 }, async () => {
  const page = await openWithFind('qidiruv.docx');
  await find(page, 'kelishuv');
  await page.click('#findClose');
  assert.equal(await page.locator('#findBar').isVisible(), false);
  assert.deepEqual(await marks(page), { all: 0, cur: 0 });
  // Back closes the bar first and leaves the document open
  await page.keyboard.press('Control+f');
  assert.equal(await page.locator('#findBar').isVisible(), true, 'Ctrl+F did not open the bar');
  assert.equal(await page.evaluate(() => window.bitikBack()), true);
  assert.equal(await page.locator('#findBar').isVisible(), false);
  assert.equal(await page.locator('#viewer').isVisible(), true, 'Back closed the document instead of the find bar');
  await page.keyboard.press('Control+f'); await page.press('#findIn', 'Escape');
  assert.equal(await page.locator('#findBar').isVisible(), false);
  await page.context().close();
});

test('PDF: hits are found on later pages, painted over the page and scrolled to', { timeout: 120000 }, async () => {
  const page = await openWithFind('qidiruv.pdf');
  assert.equal(await find(page, 'kelishuv'), '1 / 2');
  const st = await page.evaluate(() => ({ marks: document.querySelectorAll('.pdfhl i').length, cur: document.querySelectorAll('.pdfhl i.cur').length, onPage: [...document.querySelectorAll('.pdfhl')].map(l => l.parentElement.dataset.p), label: document.querySelector('#pgLbl').textContent }));
  assert.deepEqual({ marks: st.marks, cur: st.cur, onPage: st.onPage }, { marks: 2, cur: 1, onPage: ['3'] });
  assert.equal(st.label, '3 / 3', 'the view did not move to page 3');
  // the mark sits on the word: its box is inside the page and roughly word-sized
  const box = await page.evaluate(() => { const m = document.querySelector('.pdfhl i.cur').getBoundingClientRect(), p = document.querySelector('.pdfpage[data-p="3"]').getBoundingClientRect(); return { inside: m.left >= p.left && m.right <= p.right && m.top >= p.top && m.bottom <= p.bottom, w: m.width / p.width, h: m.height / p.height }; });
  assert.ok(box.inside && box.w > 0.04 && box.w < 0.2 && box.h > 0.008 && box.h < 0.04, 'mark box: ' + JSON.stringify(box));
  assert.equal(await find(page, 'birinchi sahifa'), '1 / 1');
  assert.equal(await page.evaluate(() => document.querySelector('.pdfhl').parentElement.dataset.p), '1');
  await page.click('#findClose');
  assert.equal(await page.locator('.pdfhl').count(), 0, 'marks stayed after closing');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('PDF without text (a scan): says so instead of a silent 0', { timeout: 120000 }, async () => {
  const page = await openWithFind('skaner.pdf');
  assert.equal(await find(page, 'matn'), '0');
  assert.match(await app.text(page, 'body'), /skanerlangan/);
  await page.context().close();
});

test('text file and Excel sheet: found and brought into view', { timeout: 120000 }, async () => {
  let page = await openWithFind('qidiruv.txt', 2000);
  assert.equal(await find(page, 'kelishuv'), '1 / 2');
  assert.ok(await scrollTop(page) > 1000, 'the long text did not scroll to the hit');
  assert.equal(await find(page, '150'), '1 / 1', 'line numbers must not be searched');
  await page.context().close();

  page = await openWithFind('normal.xlsx', 3000);
  assert.equal(await find(page, 'olma'), '1 / 1');
  assert.equal(await find(page, '12000'), '1 / 1');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('find is not offered where there is no text to search', { timeout: 120000 }, async () => {
  for (const file of ['evil.svg', 'evil.html']) {
    const page = await app.open(browser, 'index.html');
    await app.openFile(page, file, 2500);
    await page.click('#moreBtn');
    await page.waitForSelector('.vsheet-back.open');
    const items = (await page.locator('.vs-row').allTextContents()).map(s => s.trim());
    assert.ok(items.includes('Fayl haqida'), file + ': the menu did not open: ' + items);
    assert.ok(!items.includes('Hujjatdan qidiriş'), file + ': find was offered: ' + items);
    await page.context().close();
  }
});

test('matching rules: same-length folding, no overlaps, both alphabets', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html');
  const r = await page.evaluate(() => { const { foldText, findAll } = window.__bitikViewer; const src = 'Oʻzbek OʼZBEK o‘zbek İSTANBUL ' + String.fromCharCode(160) + 'x';
    return { sameLength: foldText(src).length === src.length, folded: foldText('Oʻzbek OʼZBEK'), overlaps: findAll('aaaa', 'aa'), both: findAll(foldText('shahar şahar'), 'shahar'), none: findAll('abc', 'x') }; });
  assert.equal(r.sameLength, true);
  assert.equal(r.folded, "o'zbek o'zbek");
  assert.deepEqual(r.overlaps, [[0, 2], [2, 4]]);
  assert.deepEqual(r.both, [[0, 6], [7, 12]]);
  assert.deepEqual(r.none, []);
  await page.context().close();
});
