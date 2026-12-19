'use strict';
/* Turning: photos and PDF pages turn by 90° (left/right buttons in the footer) and the turn is remembered per file;
   Word turns the phone screen sideways instead (its text reflows), through the Android bridge. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('./lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

async function openPhoto(page, file) {
  await page.setInputFiles('#fileIn', app.sample(file));
  await page.waitForFunction(() => document.querySelector('#stage') && !document.querySelector('#vbody .loading'), null, { timeout: 60000 });
  await page.waitForTimeout(300);
}
/* Where the red corner box of the sample photo is on screen: 'tl', 'tr', 'bl' or 'br' of the picture as shown. */
const redOnScreen = page => page.evaluate(() => {
  const pic = document.querySelector('#pic'), w = 160, h = Math.round(160 * pic.height / pic.width);
  const c = document.createElement('canvas'); c.width = w; c.height = h; const g = c.getContext('2d'); g.drawImage(pic, 0, 0, w, h);
  const d = g.getImageData(0, 0, w, h).data; let sx = 0, sy = 0, n = 0;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const i = (y * w + x) * 4; if (d[i] > 170 && d[i + 1] < 90 && d[i + 2] < 90) { sx += x; sy += y; n++; } }
  const m = new DOMMatrix(getComputedStyle(pic).transform), ew = pic.width, eh = pic.height;     // canvas element px = its pixels
  const at = (x, y) => m.transformPoint(new DOMPoint(x, y));
  const red = at(sx / n * ew / w, sy / n * eh / h), cs = [at(0, 0), at(ew, 0), at(0, eh), at(ew, eh)];
  const minX = Math.min(...cs.map(p => p.x)), maxX = Math.max(...cs.map(p => p.x)), minY = Math.min(...cs.map(p => p.y)), maxY = Math.max(...cs.map(p => p.y));
  return (red.y < (minY + maxY) / 2 ? 't' : 'b') + (red.x < (minX + maxX) / 2 ? 'l' : 'r');
});
const shownShape = page => page.evaluate(() => { const r = document.querySelector('#pic').getBoundingClientRect(); return r.width > r.height ? 'wide' : 'tall'; });

test('photo: the footer buttons turn it 90° left and right; the header keeps the real size', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await openPhoto(page, 'foto-katta.jpg');
  assert.equal(await page.locator('#vfoot #rotL, #vfoot #rotR').count(), 2);
  assert.deepEqual([await redOnScreen(page), await shownShape(page)], ['tl', 'wide']);
  await page.click('#rotR'); await page.waitForTimeout(200);
  assert.deepEqual([await redOnScreen(page), await shownShape(page)], ['tr', 'tall'], 'right turn');
  await page.click('#rotR'); await page.waitForTimeout(200);
  assert.deepEqual([await redOnScreen(page), await shownShape(page)], ['br', 'wide'], 'half turn');
  await page.click('#rotL'); await page.click('#rotL'); await page.click('#rotL'); await page.waitForTimeout(200);
  assert.deepEqual([await redOnScreen(page), await shownShape(page)], ['bl', 'tall'], 'left turn');
  // the turned picture fits the screen
  const fits = await page.evaluate(() => { const r = document.querySelector('#pic').getBoundingClientRect(), s = document.querySelector('#stage').getBoundingClientRect(); return r.left >= s.left - 1 && r.right <= s.right + 1 && r.top >= s.top - 1 && r.bottom <= s.bottom + 1; });
  assert.equal(fits, true);
  assert.match(await page.textContent('#vMeta'), /6000 × 4500/);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('photo: turned and zoomed in, the sharp layer lines up with the screen copy', { timeout: 120000 }, async () => {
  for (const turns of [1, 2, 3]) {
    const page = await app.open(browser, 'index.html');
    await openPhoto(page, 'foto-burilgan.jpg');
    for (let i = 0; i < turns; i++) await page.click('#rotR');
    const box = await page.locator('#stage').boundingBox();
    for (let i = 0; i < 10; i++) { await page.mouse.move(box.x + 150, box.y + 200); await page.mouse.wheel(0, -120); }
    await page.waitForTimeout(700);
    assert.equal(await page.evaluate(() => getComputedStyle(document.querySelector('.imghi')).visibility), 'visible');
    const diff = await page.evaluate(() => {
      const stage = document.querySelector('#stage'), W = stage.clientWidth, H = stage.clientHeight, w = 64, h = Math.round(64 * H / W);
      const shot = draw => { const c = document.createElement('canvas'); c.width = w; c.height = h; const g = c.getContext('2d'); draw(g); return g.getImageData(0, 0, w, h).data; };
      const pic = document.querySelector('#pic'), m = new DOMMatrix(getComputedStyle(pic).transform);
      const a = shot(g => { g.setTransform(m.a * w / W, m.b * h / H, m.c * w / W, m.d * h / H, m.e * w / W, m.f * h / H); g.drawImage(pic, 0, 0); });
      const b = shot(g => g.drawImage(document.querySelector('.imghi'), 0, 0, w, h));
      let sum = 0, n = 0; for (let i = 0; i < a.length; i += 4) if (b[i + 3] > 0) { sum += Math.abs(a[i] - b[i]) + Math.abs(a[i + 1] - b[i + 1]) + Math.abs(a[i + 2] - b[i + 2]); n += 3; }
      return n ? sum / n : 999;
    });
    assert.ok(diff < 12, `${turns * 90}°: the sharp layer does not line up (mean difference ${diff.toFixed(1)})`);
    assert.deepEqual(page.errors, []);
    await page.context().close();
  }
});

test('photo: the turn is remembered for the file, also after a restart', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await openPhoto(page, 'foto-katta.jpg');
  await page.click('#rotR');
  await page.evaluate(() => window.bitikBack());
  await openPhoto(page, 'foto-katta.jpg');
  await page.waitForTimeout(600);
  assert.equal(await redOnScreen(page), 'tr', 'the turn was not remembered');
  await page.reload(); await page.waitForTimeout(600);
  await openPhoto(page, 'foto-katta.jpg'); await page.waitForTimeout(600);
  assert.equal(await redOnScreen(page), 'tr', 'the turn was not remembered after a restart');
  // turned back to the start, nothing is kept
  await page.click('#rotL'); await page.waitForTimeout(200);
  assert.deepEqual(await page.evaluate(() => JSON.parse(localStorage.getItem('bitik.pos.v1') || '{}')), {});
  await page.context().close();
});

test('PDF: pages turn, are drawn again turned, and the view stays on the same page', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.pdf');
  const shape = () => page.evaluate(() => [...document.querySelectorAll('.pdfpage')].map(p => { const c = p.querySelector('canvas'), r = p.getBoundingClientRect(); return { box: r.width > r.height ? 'wide' : 'tall', canvas: c ? (c.width > c.height ? 'wide' : 'tall') : null }; })[0]);
  assert.deepEqual(await shape(), { box: 'tall', canvas: 'tall' });
  await page.evaluate(() => { const v = document.querySelector('#vbody'), p = document.querySelector('.pdfpage[data-p="3"]'); v.scrollTop += p.getBoundingClientRect().top - v.getBoundingClientRect().top + 20; });
  await page.waitForTimeout(500);
  await page.click('#rotR'); await page.waitForTimeout(1200);
  // turned pages are shorter, so the last one may not reach the top: it must at least be on screen
  assert.ok(await page.evaluate(() => { const p = document.querySelector('.pdfpage[data-p="3"]').getBoundingClientRect(), v = document.querySelector('#vbody').getBoundingClientRect(); return p.top < v.bottom - 40 && p.bottom > v.top + 40; }), 'the view left page 3');
  await page.evaluate(() => { document.querySelector('#vbody').scrollTop = 0; }); await page.waitForTimeout(800);
  assert.deepEqual(await shape(), { box: 'wide', canvas: 'wide' }, 'page 1 was not drawn turned');
  await page.click('#rotL'); await page.waitForTimeout(1000);
  assert.deepEqual(await shape(), { box: 'tall', canvas: 'tall' });
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('PDF: search marks turn with the page', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.pdf');
  await page.click('#rotR'); await page.waitForTimeout(800);
  await page.click('#moreBtn'); await page.locator('.menu button').first().click();
  await page.fill('#findIn', 'birinchi sahifa'); await page.waitForTimeout(1000);
  assert.equal((await page.textContent('#findCnt')).trim(), '1 / 1');
  // page 1 turned right: the line of text now runs down the right side of the page
  const box = await page.evaluate(() => { const m = document.querySelector('.pdfhl i.cur').getBoundingClientRect(), p = document.querySelector('.pdfpage[data-p="1"]').getBoundingClientRect(); return { inside: m.left >= p.left && m.right <= p.right && m.top >= p.top && m.bottom <= p.bottom, upright: m.height > m.width * 3, right: (m.left + m.right) / 2 > (p.left + p.right) / 2, nearTop: m.top - p.top < p.height * 0.6 }; });
  assert.deepEqual(box, { inside: true, upright: true, right: true, nearTop: true });
  await page.context().close();
});

test('PDF: the turn is remembered with the place', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.pdf');
  await page.click('#rotR'); await page.waitForTimeout(600);
  await page.evaluate(() => window.bitikBack());
  await app.openFile(page, 'qidiruv.pdf');
  const r = await page.evaluate(() => { const p = document.querySelector('.pdfpage').getBoundingClientRect(); return p.width > p.height; });
  assert.equal(r, true, 'the PDF opened unturned');
  await page.context().close();
});

const RECORDING_BRIDGE = `window.__calls = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => (...a) => { window.__calls.push([k, ...a]); return k === 'openUri' ? '' : undefined; } });`;

test('Word: the button turns the phone screen sideways and gives it back when the document closes', { timeout: 120000 }, async () => {
  let page = await app.open(browser, 'index.html');          // in a browser (no Android side) there is no button
  await app.openFile(page, 'qidiruv.docx');
  assert.equal(await page.locator('#landBtn').count(), 0);
  assert.equal(await page.locator('#vfoot #rotR').count(), 0, 'Word pages are not turned one by one');
  await page.context().close();

  page = await app.open(browser, 'index.html', { seed: RECORDING_BRIDGE });
  await app.openFile(page, 'qidiruv.docx');
  await page.click('#landBtn');
  assert.equal(await page.getAttribute('#landBtn', 'aria-pressed'), 'true');
  await page.click('#landBtn');
  await page.click('#landBtn');
  await page.evaluate(() => window.bitikBack());
  const calls = await page.evaluate(() => window.__calls.filter(c => c[0] === 'setLandscape').map(c => c[1]));
  assert.deepEqual(calls, [true, false, true, false], 'closing the document must give the screen back');
  await page.context().close();
});

test('text files get no turn buttons', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.txt', 2000);
  assert.equal(await page.locator('#rotL, #rotR, #landBtn').count(), 0);
  await page.context().close();
});
