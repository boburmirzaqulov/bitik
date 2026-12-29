'use strict';
/* Turning: photos and PDF pages turn 90° to the left per tap on "Çapga buriş" in the ⋮ menu (the menu stays open for
   the next tap) and the turn is remembered per file; Word turns the phone screen sideways instead (its text reflows),
   with a switch in the same menu, through the Android bridge. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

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
/* taps "Çapga buriş" n times in the ⋮ menu, which stays open between the taps, then closes it */
async function turnLeft(page, n = 1) {
  if (!await page.locator('.vsheet-back.open').count()) await page.click('#moreBtn');
  for (let i = 0; i < n; i++) {
    await page.click('.vs-row[data-row="rot"]');
    assert.equal(await page.locator('.vsheet-back.open').count(), 1, 'the menu should stay open after a turn');
  }
  await page.keyboard.press('Escape');
  await page.waitForFunction(() => !document.querySelector('.vsheet-back'));
  await page.waitForTimeout(200);
}
const shownShape = page => page.evaluate(() => { const r = document.querySelector('#pic').getBoundingClientRect(); return r.width > r.height ? 'wide' : 'tall'; });

test('photo: each tap in the menu turns it 90° left; the header keeps the real size', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await openPhoto(page, 'foto-katta.jpg');
  assert.equal(await page.locator('#rotL, #rotR').count(), 0, 'no turn buttons outside the menu');
  assert.equal(await page.locator('#vfoot').isVisible(), false, 'a photo has no footer');
  assert.deepEqual([await redOnScreen(page), await shownShape(page)], ['tl', 'wide']);
  await turnLeft(page);
  assert.deepEqual([await redOnScreen(page), await shownShape(page)], ['bl', 'tall'], 'a quarter turn left');
  await turnLeft(page);
  assert.deepEqual([await redOnScreen(page), await shownShape(page)], ['br', 'wide'], 'half turn');
  await turnLeft(page, 2);
  assert.deepEqual([await redOnScreen(page), await shownShape(page)], ['tl', 'wide'], 'all the way round');
  await turnLeft(page, 3);
  assert.deepEqual([await redOnScreen(page), await shownShape(page)], ['tr', 'tall'], 'three quarters left');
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
    await turnLeft(page, turns);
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
  await turnLeft(page);
  await page.evaluate(() => window.bitikBack());
  await openPhoto(page, 'foto-katta.jpg');
  await page.waitForTimeout(600);
  assert.equal(await redOnScreen(page), 'bl', 'the turn was not remembered');
  await page.reload(); await page.waitForTimeout(600);
  await openPhoto(page, 'foto-katta.jpg'); await page.waitForTimeout(600);
  assert.equal(await redOnScreen(page), 'bl', 'the turn was not remembered after a restart');
  // turned back to the start, nothing is kept
  await turnLeft(page, 3);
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
  await turnLeft(page); await page.waitForTimeout(1000);
  // turned pages are shorter, so the last one may not reach the top: it must at least be on screen
  assert.ok(await page.evaluate(() => { const p = document.querySelector('.pdfpage[data-p="3"]').getBoundingClientRect(), v = document.querySelector('#vbody').getBoundingClientRect(); return p.top < v.bottom - 40 && p.bottom > v.top + 40; }), 'the view left page 3');
  await page.evaluate(() => { document.querySelector('#vbody').scrollTop = 0; }); await page.waitForTimeout(800);
  assert.deepEqual(await shape(), { box: 'wide', canvas: 'wide' }, 'page 1 was not drawn turned');
  await turnLeft(page, 3); await page.waitForTimeout(1000);
  assert.deepEqual(await shape(), { box: 'tall', canvas: 'tall' });
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('PDF: a page that is not drawn yet says so, from the moment the loading sign goes; a drawn one and one that cannot be drawn do not', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  // every change of the viewer is looked at: what is on the first sheet, and does anything turn on it?
  await page.evaluate(() => {
    window.__seen = [];
    const look = () => { const p = document.querySelector('.pdfpage'); if (p) window.__seen.push([!!p.querySelector('canvas'), [...p.querySelectorAll('.spin')].some(x => x.getClientRects().length > 0)]); };
    new MutationObserver(look).observe(document.querySelector('#vbody'), { childList: true, subtree: true, attributes: true, attributeFilter: ['class'] });
  });
  await app.openFile(page, 'qidiruv.pdf'); await page.waitForFunction(() => document.querySelector('.pdfpage canvas')); await page.waitForTimeout(300);
  const seen = await page.evaluate(() => window.__seen);
  assert.deepEqual(seen[0], [false, true], 'the sheet comes before it is drawn, and something turns on it'); assert.deepEqual(seen.at(-1), [true, false]);
  assert.ok(seen.every(([drawn, turns]) => drawn !== turns), 'a blank sheet without a sign, or a sign over a drawn one: ' + JSON.stringify(seen));
  // let go when it is far away, and drawn again
  const waits = () => page.evaluate(() => [...document.querySelectorAll('.pdfpage')].map(p => [!!p.querySelector('canvas'), !!p.querySelector('.spin')]));
  await turnLeft(page); await page.waitForTimeout(1000); assert.ok((await waits()).every(([drawn, w]) => drawn !== w), 'after turning');
  // a page whose drawing fails stays blank: nothing more will come
  await page.evaluate(() => { CanvasRenderingContext2D.prototype.transform = CanvasRenderingContext2D.prototype.save = () => { throw new Error('no drawing'); }; });
  await turnLeft(page); await page.waitForTimeout(1000); assert.deepEqual((await waits())[0], [false, false]);
  await page.context().close();
});

/* Each sign is a layer that turns for ever: with one on every sheet of a book the processor of a phone would never rest while it is read. */
test('PDF: of a long document only the sheets about to be drawn have the sign, and at rest none has', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await page.evaluate(() => {
    window.__most = 0;
    new MutationObserver(() => { window.__most = Math.max(window.__most, document.querySelectorAll('.pdfpage .spin').length); }).observe(document.querySelector('#vbody'), { childList: true, subtree: true });
  });
  await app.openFile(page, 'kitob.pdf');
  const rests = () => page.waitForFunction(() => document.querySelector('.pdfpage canvas') && !document.querySelector('.pdfpage .spin') && !document.getAnimations().some(a => a.animationName === 'sp'), null, { timeout: 20000 });
  await rests(); assert.equal(await page.evaluate(() => document.querySelectorAll('.pdfpage').length), 300);
  await page.evaluate(() => { const v = document.querySelector('#vbody'); v.scrollTop = v.scrollHeight / 2; }); await page.waitForTimeout(400); await rests();
  await turnLeft(page); await page.waitForTimeout(400); await rests();
  const most = await page.evaluate(() => window.__most); assert.ok(most >= 1 && most <= 24, `${most} signs at once`);
  await page.context().close();
});

test('PDF: search marks turn with the page', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.pdf');
  await turnLeft(page); await page.waitForTimeout(800);
  await page.click('#moreBtn'); await page.click('.vs-row[data-row="find"]');
  await page.fill('#findIn', 'birinchi sahifa'); await page.waitForTimeout(1000);
  assert.equal((await page.textContent('#findCnt')).trim(), '1 / 1');
  // page 1 turned left: the first line of text now runs up the left side, starting near the bottom
  const box = await page.evaluate(() => { const m = document.querySelector('.pdfhl i.cur').getBoundingClientRect(), p = document.querySelector('.pdfpage[data-p="1"]').getBoundingClientRect(); return { inside: m.left >= p.left && m.right <= p.right && m.top >= p.top && m.bottom <= p.bottom, upright: m.height > m.width * 3, left: (m.left + m.right) / 2 < p.left + p.width * 0.3, low: (m.top + m.bottom) / 2 > p.top + p.height / 2 }; });
  assert.deepEqual(box, { inside: true, upright: true, left: true, low: true });
  await page.context().close();
});

test('PDF: the turn is remembered with the place', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.pdf');
  await turnLeft(page); await page.waitForTimeout(600);
  await page.evaluate(() => window.bitikBack());
  await app.openFile(page, 'qidiruv.pdf');
  const r = await page.evaluate(() => { const p = document.querySelector('.pdfpage').getBoundingClientRect(); return p.width > p.height; });
  assert.equal(r, true, 'the PDF opened unturned');
  await page.context().close();
});

const RECORDING_BRIDGE = `window.__calls = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => ${app.GONE} ? undefined : (...a) => { window.__calls.push([k, ...a]); return k === 'openUri' ? '' : undefined; } });`;

const rows = page => page.evaluate(() => [...document.querySelectorAll('.vs-row')].map(b => b.dataset.row));
test('Word: the menu switch turns the phone screen sideways and gives it back when the document closes', { timeout: 120000 }, async () => {
  let page = await app.open(browser, 'index.html');          // in a browser (no Android side) there is no switch
  await app.openFile(page, 'qidiruv.docx');
  await page.click('#moreBtn');
  const plain = await rows(page);
  assert.ok(!plain.includes('land'), 'no landscape switch without the Android side: ' + plain);
  assert.ok(!plain.includes('rot'), 'Word pages are not turned one by one');
  assert.equal(await page.locator('#vfoot').isVisible(), false, 'Word has no footer');
  await page.context().close();

  page = await app.open(browser, 'index.html', { seed: RECORDING_BRIDGE });
  await app.openFile(page, 'qidiruv.docx');
  await page.click('#moreBtn');
  const sw = page.locator('.vs-row[data-row="land"]');
  assert.equal(await sw.getAttribute('role'), 'switch');
  assert.equal(await sw.getAttribute('aria-checked'), 'false');
  await sw.click();
  assert.equal(await sw.getAttribute('aria-checked'), 'true', 'the switch did not turn on');
  assert.equal(await page.locator('.vsheet-back.open').count(), 1, 'the menu stays open after the switch');
  await sw.click();
  assert.equal(await sw.getAttribute('aria-checked'), 'false');
  await sw.click();
  await page.keyboard.press('Escape');
  await page.click('#moreBtn');
  assert.equal(await page.locator('.vs-row[data-row="land"]').getAttribute('aria-checked'), 'true', 'the menu should show the screen is sideways');
  await page.evaluate(() => window.bitikBack());          // closes the menu
  await page.evaluate(() => window.bitikBack());
  const calls = await page.evaluate(() => window.__calls.filter(c => c[0] === 'setLandscape').map(c => c[1]));
  assert.deepEqual(calls, [true, false, true, false], 'closing the document must give the screen back');
  await page.context().close();
});

test('text files get no turning in the menu', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: RECORDING_BRIDGE });
  await app.openFile(page, 'qidiruv.txt', 2000);
  await page.click('#moreBtn');
  const r = await rows(page);
  assert.ok(!r.includes('rot') && !r.includes('land'), 'rows: ' + r);
  await page.context().close();
});
