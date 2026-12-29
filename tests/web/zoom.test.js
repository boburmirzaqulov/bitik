'use strict';
/* Zooming out stops where the file is as wide as the screen. A pinch may pull past that with resistance (gaps
   show at the sides); when the fingers let go, the file springs back to the screen width with a short tick.
   There are no zoom buttons: pinch, double tap, ctrl+wheel and the + − 0 keys zoom, and a HUD shows the percentage
   for a moment (its text always holds the current zoom, 100% = as wide as the screen). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const RECORDING_BRIDGE = `window.__calls = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => ${app.GONE} ? undefined : (...a) => { window.__calls.push([k, ...a]); return k === 'openUri' ? '' : undefined; } });`;
const ticks = page => page.evaluate(() => window.__calls.filter(c => c[0] === 'haptic').length);
/* how wide the file is compared with the screen, and the zoom */
const fill = (page, sel) => page.evaluate(s => { const v = document.querySelector('#vbody'), el = document.querySelector(s); return +(el.getBoundingClientRect().width / v.clientWidth).toFixed(3); }, sel);
const zoomOf = page => page.evaluate(() => document.querySelector('#zHud').textContent.trim());
const hudShown = page => page.evaluate(() => document.querySelector('#zHud').classList.contains('show'));
async function middle(page) { const b = await page.locator('#vbody').boundingBox(); return [b.x + b.width / 2, b.y + b.height / 2]; }

test('PDF: a pinch can pull the page smaller (with resistance), letting go springs it back to the screen width with a tick', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html', { touch: true, seed: RECORDING_BRIDGE });
  await app.openFile(page, 'qidiruv.pdf');
  const full = await fill(page, '.pdfpage');
  assert.ok(full > 0.9 && full <= 1.01, 'the page should start as wide as the screen: ' + full);
  assert.equal(await zoomOf(page), '100%');
  const [x, y] = await middle(page);
  await app.pinch(page, x, y, 300, 90, { release: false });          // fingers to less than a third
  await page.waitForTimeout(150);
  const pulled = await fill(page, '.pdfpage');
  assert.ok(pulled < full * 0.9, 'while pinching, the page should get smaller than the screen: ' + pulled);
  assert.ok(pulled > full * 0.5, 'the pull should meet resistance, not follow the fingers all the way: ' + pulled);
  assert.equal(await hudShown(page), true, 'the zoom HUD should show while pinching');
  assert.notEqual(await zoomOf(page), '100%', 'the HUD should follow the pinch');
  await app.liftFingers(page);
  await page.waitForTimeout(500);
  assert.ok(Math.abs((await fill(page, '.pdfpage')) - full) < 0.01, 'the page did not spring back to the screen width');
  assert.equal(await zoomOf(page), '100%');
  assert.equal(await ticks(page), 1, 'one short tick when it springs back');
  await page.waitForTimeout(1000);
  assert.equal(await hudShown(page), false, 'the HUD should fade once zooming stops');
  // zooming in and back to the edge: no tick, nothing to spring back
  await app.pinch(page, x, y, 100, 260);
  await page.waitForTimeout(400);
  assert.notEqual(await zoomOf(page), '100%');
  assert.equal(await ticks(page), 1);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('PDF: the − key and ctrl+wheel stop at the screen width; + zooms in, 0 goes back; no zoom buttons', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.pdf');
  assert.equal(await page.locator('#zIn, #zOut, #zLbl, #vfoot button').count(), 0, 'zoom buttons should be gone');
  assert.equal(await hudShown(page), false, 'no HUD before zooming');
  for (let i = 0; i < 4; i++) await page.keyboard.press('-');
  assert.equal(await zoomOf(page), '100%', 'the − key went below the screen width');
  assert.equal(await page.evaluate(() => window.__bitikViewer.zoom()), 1);
  await page.keyboard.press('+'); await page.keyboard.press('+');
  assert.equal(await zoomOf(page), '156%');
  assert.equal(await hudShown(page), true, 'the HUD shows the keyboard zoom');
  assert.ok(Math.abs(await page.evaluate(() => window.__bitikViewer.zoom()) - 1.5625) < 0.001, 'the HUD tells the real zoom');
  await page.keyboard.press('0');
  assert.equal(await zoomOf(page), '100%', '0 goes back to the screen width');
  await page.keyboard.press('+'); await page.keyboard.press('+');
  const [x, y] = await middle(page);
  await page.mouse.move(x, y);
  await page.keyboard.down('Control'); for (let i = 0; i < 12; i++) await page.mouse.wheel(0, 120); await page.keyboard.up('Control');
  await page.waitForTimeout(400);
  assert.equal(await zoomOf(page), '100%', 'ctrl+wheel went below the screen width');
  await page.context().close();
});

test('Word: springs back to the screen width', { timeout: 120000 }, async () => {
  // page mode: on a phone-wide screen Word opens in reading mode, where a pinch changes the text size (reading.test.js)
  const page = await app.open(browser, 'index.html', { touch: true, seed: RECORDING_BRIDGE + "localStorage.setItem('bitik.read', 'page');" });
  await app.openFile(page, 'qidiruv.docx');
  const full = await fill(page, '#vbody section.docx');
  const [x, y] = await middle(page);
  await app.pinch(page, x, y, 300, 100, { release: false });
  await page.waitForTimeout(150);
  assert.ok((await fill(page, '#vbody section.docx')) < full * 0.9, 'the pinch did not pull the page smaller');
  await app.liftFingers(page);
  await page.waitForTimeout(500);
  assert.ok(Math.abs((await fill(page, '#vbody section.docx')) - full) < 0.01, 'the page did not spring back');
  assert.equal(await ticks(page), 1);
  await page.context().close();
});

test('a sheet wider than the screen may zoom out until it fits, not further', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html', { touch: true, seed: RECORDING_BRIDGE });
  await app.openFile(page, 'keng.xlsx', 3000);
  const w = () => page.evaluate(() => { const sw = document.querySelector('#sw'), t = sw.querySelector('table'); return +(t.getBoundingClientRect().width / sw.clientWidth).toFixed(3); });
  assert.ok((await w()) > 1.5, 'the sample sheet should be wider than the screen');
  const b = await page.locator('#sw').boundingBox();
  await app.pinch(page, b.x + b.width / 2, b.y + 200, 320, 40);
  await page.waitForTimeout(600);
  const after = await w();
  // Small text rounds to whole pixels, so a sheet can't always hit the screen width exactly (CI's fonts land ~10% off).
  // What matters: no wide empty strip beside it, and it really did shrink from 5× the screen to about 1×.
  assert.ok(after >= 0.97 && after <= 1.15, 'after zooming out the sheet should be about as wide as the screen: ' + after);
  assert.equal(await ticks(page), 1);
  await page.context().close();
});

test('photo: pinched smaller than the screen fit, it springs back with a tick', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html', { touch: true, seed: RECORDING_BRIDGE });
  await page.setInputFiles('#fileIn', app.sample('foto-katta.jpg'));
  await page.waitForFunction(() => document.querySelector('#stage') && !document.querySelector('#vbody .loading'), null, { timeout: 60000 });
  await page.waitForTimeout(300);
  const width = () => page.evaluate(() => Math.round(document.querySelector('#pic').getBoundingClientRect().width));
  const fitW = await width();
  const [x, y] = await middle(page);
  await app.pinch(page, x, y, 300, 90, { release: false });
  await page.waitForTimeout(150);
  const pulled = await width();
  assert.ok(pulled < fitW * 0.9 && pulled > fitW * 0.5, `the photo should shrink with resistance: ${pulled} of ${fitW}`);
  assert.equal(await hudShown(page), true, 'the zoom HUD should show while pinching the photo');
  const hud = parseInt(await zoomOf(page), 10);
  assert.ok(Math.abs(hud - pulled / fitW * 100) <= 1.5, `the HUD should tell the photo's zoom: ${hud}% for ${pulled} of ${fitW}`);
  await app.liftFingers(page);
  await page.waitForTimeout(500);
  assert.ok(Math.abs((await width()) - fitW) <= 1, 'the photo did not spring back to the screen fit');
  assert.equal(await zoomOf(page), '100%');
  assert.equal(await ticks(page), 1);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});
