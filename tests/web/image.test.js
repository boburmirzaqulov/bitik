'use strict';
/* Big camera photos: shown as a screen-sized canvas (a full-size <img> froze phones on every pinch), turned the way
   the photo's EXIF note says, sharp when zoomed in, and nothing left running when the photo is closed. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

async function openPhoto(file) {
  const page = await app.open(browser, 'index.html');
  await page.setInputFiles('#fileIn', app.sample(file));
  await page.waitForFunction(() => document.querySelector('#stage') && !document.querySelector('#vbody .loading'), null, { timeout: 60000 });
  await page.waitForTimeout(300);
  return page;
}
/* Where the red corner box is in what the screen copy shows: 'tl', 'tr', 'bl' or 'br'. Read from the canvas itself. */
const redCorner = page => page.evaluate(() => {
  const src = document.querySelector('#pic'), w = 200, h = Math.round(200 * src.height / src.width);
  const c = document.createElement('canvas'); c.width = w; c.height = h;
  const g = c.getContext('2d'); g.drawImage(src, 0, 0, w, h);
  const d = g.getImageData(0, 0, w, h).data, hits = { tl: 0, tr: 0, bl: 0, br: 0 };
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const i = (y * w + x) * 4; if (d[i] > 170 && d[i + 1] < 90 && d[i + 2] < 90) hits[(y < h / 2 ? 't' : 'b') + (x < w / 2 ? 'l' : 'r')]++; }
  return Object.entries(hits).sort((a, b) => b[1] - a[1])[0][0];
});
const hiVisible = page => page.evaluate(() => { const hi = document.querySelector('.imghi'); return !!hi && getComputedStyle(hi).visibility === 'visible'; });

test('a big photo is shown as a screen-sized canvas, with its real size in the header', { timeout: 120000 }, async () => {
  const page = await openPhoto('foto-katta.jpg');
  const st = await page.evaluate(() => { const p = document.querySelector('#pic'); return { tag: p.tagName, w: p.width, h: p.height }; });
  assert.equal(st.tag, 'CANVAS', 'a 27 MP photo must not be painted as a full-size <img>');
  assert.ok(Math.max(st.w, st.h) <= 4096 && st.w * st.h < 6e6, 'screen copy too big: ' + st.w + 'x' + st.h);
  assert.ok(Math.abs(st.w / st.h - 6000 / 4500) < 0.01, 'aspect ratio changed');
  assert.match(await page.textContent('#vMeta'), /6000 × 4500/);
  assert.equal(await redCorner(page), 'tl');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a photo with an EXIF rotation note is shown turned, like the phone gallery shows it', { timeout: 120000 }, async () => {
  const page = await openPhoto('foto-burilgan.jpg');
  const st = await page.evaluate(() => { const p = document.querySelector('#pic'); return { tag: p.tagName, portrait: p.height > p.width }; });
  assert.deepEqual(st, { tag: 'CANVAS', portrait: true });
  assert.match(await page.textContent('#vMeta'), /4500 × 6000/);
  // EXIF 6 = turn 90° clockwise: the box stored top-left appears top-right
  assert.equal(await redCorner(page), 'tr', 'the screen copy is not turned the way the photo says');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('zoomed in, the part on screen is redrawn sharp and lines up with the screen copy', { timeout: 120000 }, async () => {
  for (const file of ['foto-katta.jpg', 'foto-burilgan.jpg']) {
    const page = await openPhoto(file);
    const box = await page.locator('#stage').boundingBox();
    assert.equal(await hiVisible(page), false, 'nothing to sharpen at the start');
    for (let i = 0; i < 10; i++) { await page.mouse.move(box.x + 120, box.y + 160); await page.mouse.wheel(0, -120); }
    await page.waitForTimeout(700);
    assert.equal(await hiVisible(page), true, file + ': the sharp layer did not appear after zooming in');
    // the sharp layer and the screen copy show the same picture: compare them small
    const diff = await page.evaluate(() => {
      const stage = document.querySelector('#stage'), W = stage.clientWidth, H = stage.clientHeight, w = 64, h = Math.round(64 * H / W);
      const shot = draw => { const c = document.createElement('canvas'); c.width = w; c.height = h; const g = c.getContext('2d'); draw(g); return g.getImageData(0, 0, w, h).data; };
      const pic = document.querySelector('#pic'), m = new DOMMatrix(getComputedStyle(pic).transform);
      const a = shot(g => { g.setTransform(m.a * w / W, 0, 0, m.d * h / H, m.e * w / W, m.f * h / H); g.drawImage(pic, 0, 0); });
      const b = shot(g => g.drawImage(document.querySelector('.imghi'), 0, 0, w, h));
      let sum = 0, n = 0; for (let i = 0; i < a.length; i += 4) if (b[i + 3] > 0) { sum += Math.abs(a[i] - b[i]) + Math.abs(a[i + 1] - b[i + 1]) + Math.abs(a[i + 2] - b[i + 2]); n += 3; }
      return n ? sum / n : 999;
    });
    assert.ok(diff < 12, file + ': the sharp layer does not line up with the screen copy (mean difference ' + diff.toFixed(1) + ')');
    // while the picture moves the sharp layer is hidden, and it comes back once it stops
    await page.mouse.move(box.x + 200, box.y + 300); await page.mouse.down(); await page.mouse.move(box.x + 180, box.y + 280); await page.mouse.move(box.x + 150, box.y + 250);   // the first move only marks the start
    assert.equal(await hiVisible(page), false, 'the sharp layer stayed during a drag');
    await page.mouse.up(); await page.waitForTimeout(600);
    assert.equal(await hiVisible(page), true);
    assert.deepEqual(page.errors, []);
    await page.context().close();
  }
});

test('closing a photo while it is still being prepared leaves nothing behind', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await page.setInputFiles('#fileIn', app.sample('foto-katta.jpg'));
  await page.waitForTimeout(80);
  await page.evaluate(() => window.bitikBack());
  await page.waitForTimeout(2500);
  assert.equal(await page.locator('#viewer').isHidden(), true);
  assert.equal(await page.locator('#stage').count(), 0, 'the photo appeared after it was closed');
  // the next file opens normally
  await page.setInputFiles('#fileIn', app.sample('qidiruv.txt'));
  await page.waitForTimeout(1500);
  assert.match(await app.text(page), /Qator 1/);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('small pictures, SVG and pictures inside an archive still open', { timeout: 120000 }, async () => {
  let page = await app.open(browser, 'index.html');
  await app.openFile(page, 'evil.svg', 2000);
  assert.equal(await page.evaluate(() => document.querySelector('#pic').tagName), 'IMG');
  await page.context().close();

  page = await app.open(browser, 'index.html');
  await app.openFile(page, 'rasmlar.zip', 2500);
  await page.getByText('foto-burilgan.jpg', { exact: true }).first().click();
  await page.waitForFunction(() => document.querySelector('#stage') && !document.querySelector('#vbody .loading'), null, { timeout: 60000 });
  await page.waitForTimeout(300);
  assert.equal(await page.evaluate(() => document.querySelector('#pic').tagName), 'CANVAS', 'a big photo inside an archive must take the canvas path too');
  assert.equal(await redCorner(page), 'tr');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});
