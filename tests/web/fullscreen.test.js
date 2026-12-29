'use strict';
/* Full screen reading: one tap on the document hides the bars (and asks Android to hide the status and navigation
   bars), another tap brings them back. Double taps, drags, links and list rows keep doing what they did. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const RECORDING_BRIDGE = `window.__calls = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => ${app.GONE} ? undefined : (...a) => { window.__calls.push([k, ...a]); return k === 'openUri' ? '' : undefined; } });`;
const immersiveCalls = page => page.evaluate(() => window.__calls.filter(c => c[0] === 'setImmersive').map(c => c[1]));
const bars = page => page.evaluate(() => ({ top: getComputedStyle(document.querySelector('.v-top')).display !== 'none', foot: !document.querySelector('#vfoot').hidden && getComputedStyle(document.querySelector('#vfoot')).display !== 'none' }));
async function tapMiddle(page) {
  const b = await page.locator('#vbody').boundingBox();
  await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2);
  await page.waitForTimeout(500);
}

test('one tap hides the bars, another brings them back; the text stays in place', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: RECORDING_BRIDGE });
  await app.openFile(page, 'qidiruv.docx');
  // in the middle of the document (at its very end the text has to move down to fill the screen)
  await page.evaluate(() => { document.querySelector('#vbody').scrollTop = 200; }); await page.waitForTimeout(300);
  assert.deepEqual(await bars(page), { top: true, foot: false }, 'Word has a top bar and no footer');
  const marker = () => page.evaluate(() => { const r = document.createRange(), w = document.createTreeWalker(document.querySelector('#vbody'), NodeFilter.SHOW_TEXT); let n; while ((n = w.nextNode())) if (n.nodeValue.includes('Band 30.')) { r.selectNodeContents(n); return Math.round(r.getBoundingClientRect().top); } return null; });
  const before = await marker();
  await tapMiddle(page);
  assert.deepEqual(await bars(page), { top: false, foot: false }, 'the bars did not hide');
  assert.ok(Math.abs((await marker()) - before) <= 2, 'the text jumped when the bars hid');
  assert.match(await app.text(page, 'body'), /yana bir marta bosing/, 'the first time, a hint says how to come back');
  await tapMiddle(page);
  assert.deepEqual(await bars(page), { top: true, foot: false }, 'the bar did not come back');
  assert.ok(Math.abs((await marker()) - before) <= 2, 'the text jumped when the bars came back');
  assert.deepEqual(await immersiveCalls(page), [true, false], 'Android was not asked to hide and show its bars');
  // a viewer with a footer (text: wrap, copy) hides and brings back both
  await page.evaluate(() => window.bitikBack());
  await app.openFile(page, 'qidiruv.txt', 2000);
  assert.deepEqual(await bars(page), { top: true, foot: true });
  await tapMiddle(page);
  assert.deepEqual(await bars(page), { top: false, foot: false }, 'the footer did not hide');
  const gap = await page.evaluate(() => { const v = document.querySelector('#vbody').getBoundingClientRect(); return [Math.round(v.top), Math.round(innerHeight - v.bottom)]; });
  assert.deepEqual(gap, [0, 0], 'full screen left empty space above or below the document');
  await tapMiddle(page);
  assert.deepEqual(await bars(page), { top: true, foot: true });
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a double tap zooms and a drag scrolls, neither toggles full screen', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: RECORDING_BRIDGE });
  await app.openFile(page, 'foto-katta.jpg', 4000);
  const b = await page.locator('#vbody').boundingBox(), cx = b.x + b.width / 2, cy = b.y + b.height / 2;
  await page.mouse.click(cx, cy); await page.waitForTimeout(80); await page.mouse.click(cx, cy);
  await page.waitForTimeout(600);
  assert.deepEqual(await bars(page), { top: true, foot: false }, 'a double tap toggled full screen');          // a photo has its floating buttons and no footer
  await page.mouse.move(cx, cy); await page.mouse.down(); await page.mouse.move(cx - 40, cy - 60, { steps: 5 }); await page.mouse.up();
  await page.waitForTimeout(600);
  assert.deepEqual(await bars(page), { top: true, foot: false }, 'a drag toggled full screen');
  assert.deepEqual(await immersiveCalls(page), []);
  await page.context().close();
});

test('a zoomed photo keeps its zoom and spot when the bars hide', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'foto-katta.jpg', 4000);
  const b = await page.locator('#vbody').boundingBox();
  for (let i = 0; i < 6; i++) { await page.mouse.move(b.x + 120, b.y + 200); await page.mouse.wheel(0, -120); }
  await page.waitForTimeout(400);
  // the photo point under the screen point (120, 300) before and after
  const under = () => page.evaluate(([x, y]) => { const pic = document.querySelector('#pic'), m = new DOMMatrix(getComputedStyle(pic).transform), st = document.querySelector('#stage').getBoundingClientRect(); const p = m.inverse().transformPoint(new DOMPoint(x - st.left, y - st.top)); return { x: Math.round(p.x), y: Math.round(p.y), scale: +m.a.toFixed(4) }; }, [b.x + 120, b.y + 300]);
  const before = await under();
  await tapMiddle(page);
  assert.deepEqual(await bars(page), { top: false, foot: false });
  const afterFull = await under();
  assert.equal(afterFull.scale, before.scale, 'the zoom was reset');
  assert.ok(Math.abs(afterFull.x - before.x) <= 3 && Math.abs(afterFull.y - before.y) <= 3, `the picture moved: ${JSON.stringify(before)} -> ${JSON.stringify(afterFull)}`);
  await page.context().close();
});

test('taps on archive rows open them and do not toggle full screen', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'arxiv.zip', 2500);
  await page.getByText('ichki', { exact: true }).first().click();
  await page.waitForTimeout(700);
  assert.ok((await app.text(page)).includes('evil.docx'), 'the folder did not open');
  assert.deepEqual(await bars(page), { top: true, foot: false });
  await page.context().close();
});

test('Back leaves full screen first and keeps the document open; closing the document always leaves it', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: RECORDING_BRIDGE });
  await app.openFile(page, 'qidiruv.pdf');
  await tapMiddle(page);
  assert.deepEqual(await bars(page), { top: false, foot: false });
  assert.equal(await page.evaluate(() => window.bitikBack()), true);
  assert.deepEqual(await bars(page), { top: true, foot: false }, 'Back did not bring the bar back');          // a PDF has no footer
  assert.equal(await page.locator('#viewer').isVisible(), true, 'Back closed the document');
  await tapMiddle(page);
  await page.evaluate(() => window.bitikBack()); await page.evaluate(() => window.bitikBack());
  assert.equal(await page.locator('#viewer').isHidden(), true);
  assert.deepEqual(await immersiveCalls(page), [true, false, true, false]);
  // the next document opens with its bars
  await app.openFile(page, 'qidiruv.txt', 2000);
  assert.deepEqual((await bars(page)).top, true);
  await page.context().close();
});

test('no toggle while searching or editing', { timeout: 120000 }, async () => {
  let page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.docx');
  await page.keyboard.press('Control+f');
  await tapMiddle(page);
  assert.deepEqual(await bars(page), { top: true, foot: false }, 'full screen came on while the find bar was open');
  assert.equal(await page.locator('#findBar').isVisible(), true);
  await page.context().close();

  page = await app.open(browser, 'index.html');
  await app.openFile(page, 'normal.xlsx', 3000);
  await page.locator('#editBtn, #editLbl').first().click(); await page.waitForTimeout(400);
  await tapMiddle(page);
  assert.equal((await bars(page)).top, true, 'full screen came on while editing a sheet');
  await page.context().close();
});
