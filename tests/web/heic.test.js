'use strict';
/* A HEIC on the page: no WebView reads one, so the page asks the phone, and what comes is an ordinary photo of the viewer's. The phone is a stand-in here that answers
   with a JPEG; what the real one does is in PhonePhotosTest and tests/device/heic.test.js. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const app = require('../lib/app');
const { openNative } = require('../lib/native');
const { zip } = require('../lib/archives');

const HEIC = '../fixtures/heic/turned.heic', jpeg = name => fs.readFileSync(app.sample(name));
const CARD = /HEIC rasm formatini bu yerda körsatib bölmaydi/;
let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

/** answer(route, token): what the phone says to /__file/<token>/photo. page.asked: for which files it was asked. */
async function start(answer, opts) {
  const n = await openNative(browser, opts), asked = [];
  await n.page.route(/\/__file\/[0-9a-f]+\/photo$/, r => { const token = r.request().url().split('/').at(-2); asked.push(token); return answer(r, token); });
  return { ...n, asked, errs: () => n.page.evaluate(() => window.BitikErr.entries()) };
}
const photo = (body, size) => r => r.fulfill({ status: 200, body, headers: { 'content-type': 'image/jpeg', ...(size && { 'x-photo-size': size }) } });
const cannot = r => r.fulfill({ status: 415, body: '' });
const facts = page => page.evaluate(() => { const p = document.querySelector('#pic'), r = p.getBoundingClientRect(), v = document.querySelector('#stage'); return { tag: p.tagName, w: Math.round(r.width), h: Math.round(r.height), stage: v.clientWidth, meta: document.querySelector('#vMeta').textContent, black: document.querySelector('#viewer').classList.contains('photo') }; });

test('a HEIC is an ordinary photo of the viewer, whatever it is called; a JPEG called .heic is read as it is', async () => {
  const { page, open, asked, errs } = await start(photo(jpeg('foto-kichik.jpg'), '900x1200'));
  for (const name of ['IMG_0001.HEIC', 'IMG_0001.heif', 'telefondan.jpg']) {
    await open(HEIC, { name });
    const f = await facts(page);
    assert.match(f.meta, /900 × 1200/); assert.equal(f.tag, 'IMG'); assert.equal(f.w, f.stage, 'as wide as the screen'); assert.ok(f.black);
  }
  assert.equal(asked.length, 3);
  await page.click('#moreBtn'); await page.click('.vs-row[data-row="rot"]');
  await page.waitForFunction(() => { const r = document.querySelector('#pic').getBoundingClientRect(); return r.width > r.height; });
  await page.keyboard.press('Escape');
  await open('foto-kichik.jpg', { name: 'aslida.heic' });
  assert.match((await facts(page)).meta, /900 × 1200/);
  assert.equal(asked.length, 3, 'the phone was asked for a picture that the page can read');
  assert.deepEqual([await errs(), page.errors], [[], []]);
  await page.context().close();
});

test('of a very large one fewer pixels come: it says its own size, fits the screen and is sharp where it is enlarged', { timeout: 120000 }, async () => {
  let body = jpeg('foto-kichik.jpg'), size = '1800x2400';
  const { page, open, errs } = await start(r => photo(body, size)(r));
  await open(HEIC, { name: 'a.heic' });
  let f = await facts(page);
  assert.match(f.meta, /1800 × 2400/); assert.deepEqual([f.tag, f.w], ['IMG', f.stage], 'half the pixels, and still as wide as the screen');
  body = jpeg('foto-katta.jpg'); size = '12000x9000';
  await open(HEIC, { name: 'b.heic' });
  f = await facts(page);
  assert.match(f.meta, /12000 × 9000/); assert.deepEqual([f.tag, f.w, f.h], ['CANVAS', f.stage, Math.round(f.stage * .75)]);
  const box = await page.locator('#stage').boundingBox();
  for (let i = 0; i < 10; i++) { await page.mouse.move(box.x + 120, box.y + 160); await page.mouse.wheel(0, -120); }
  await page.waitForFunction(() => getComputedStyle(document.querySelector('.imghi')).visibility === 'visible');
  const diff = await page.evaluate(() => {
    const stage = document.querySelector('#stage'), W = stage.clientWidth, H = stage.clientHeight, w = 64, h = Math.round(64 * H / W);
    const shot = draw => { const c = document.createElement('canvas'); c.width = w; c.height = h; const g = c.getContext('2d'); draw(g); return g.getImageData(0, 0, w, h).data; };
    const pic = document.querySelector('#pic'), m = new DOMMatrix(getComputedStyle(pic).transform);
    const a = shot(g => { g.setTransform(m.a * w / W, 0, 0, m.d * h / H, m.e * w / W, m.f * h / H); g.drawImage(pic, 0, 0); }), b = shot(g => g.drawImage(document.querySelector('.imghi'), 0, 0, w, h));
    let sum = 0, n = 0; for (let i = 0; i < a.length; i++) if (b[i - i % 4 + 3]) { sum += Math.abs(a[i] - b[i]); n++; }
    return n ? sum / n : 999;
  });
  assert.ok(diff < 12, 'the sharp layer lies beside the picture: ' + diff.toFixed(1));
  assert.deepEqual([await errs(), page.errors], [[], []]);
  await page.context().close();
});

test('a phone that cannot, and an answer that is none: the card, as before, and no fault in the journal', async () => {
  let answer = cannot;
  const { page, open, asked, errs } = await start(r => answer(r));
  for (const a of [cannot, r => r.abort('failed'), photo('bu rasm emas', '900x1200'), photo(jpeg('foto-kichik.jpg'))]) {
    answer = a;
    await open(HEIC, { name: 'IMG_0001.heic' });
    assert.match(await app.text(page), CARD); assert.equal(await page.locator('#uWith').count(), 1);
    assert.equal(await page.evaluate(() => document.querySelector('#viewer').classList.contains('photo')), false, 'the ordinary bar is back');
  }
  assert.equal(asked.length, 4); assert.deepEqual([await errs(), page.errors], [[], []]);
  answer = cannot; await open(HEIC, { name: 'IMG_0001.jpg' });
  assert.match(await app.text(page), /Rasmni oçib bölmadi/);
  await page.context().close();
});

test('a phone that does not answer is given up after 45 s, and no answer is left half read: the request is dropped', async () => {
  let answer = () => {};          // never
  const { page, open, asked, errs } = await start(r => answer(r));
  const ended = []; page.on('requestfailed', r => { if (r.url().endsWith('/photo')) ended.push(r.failure().errorText); });
  await page.evaluate(() => {
    const later = window.setTimeout, get = window.fetch; window.limits = []; window.signals = [];
    window.setTimeout = (f, ms, ...a) => { if (ms < 40000) return later(f, ms, ...a); window.limits.push(ms); return later(f, 400, ...a); };
    window.fetch = (u, o) => { if (String(u).endsWith('/photo')) window.signals.push(o.signal); return get(u, o); };
  });
  await open(HEIC, { name: 'a.heic' });
  assert.match(await app.text(page), CARD); assert.equal(asked.length, 1);
  assert.deepEqual(await page.evaluate(() => window.limits), [45000]); assert.deepEqual(ended, ['net::ERR_ABORTED']);
  answer = photo(jpeg('foto-kichik.jpg'));          // without its size: not read, so the phone would go on holding it
  await open(HEIC, { name: 'b.heic' });
  assert.match(await app.text(page), CARD);
  assert.deepEqual(await page.evaluate(() => window.signals.map(s => s.aborted)), [true, true]);
  assert.deepEqual([await errs(), page.errors], [[], []]);
  await page.context().close();
});

test('left while the phone is at work: it is told so, nothing appears, and the next one opens', async () => {
  const held = [];
  const { page, open, errs } = await start(r => { held.push(r); if (held.length > 1) return photo(jpeg('foto-kichik.jpg'), '900x1200')(r); });
  const ended = []; page.on('requestfailed', r => { if (r.url().endsWith('/photo')) ended.push(r.failure().errorText); });
  await open(HEIC, { name: 'a.heic', wait: false });
  await page.waitForFunction(() => document.querySelector('#vbody .loading'));
  while (!held.length) await page.waitForTimeout(20);
  await page.evaluate(() => window.bitikBack());
  await page.waitForTimeout(300);
  assert.equal(await page.locator('#viewer').isHidden(), true); assert.deepEqual(ended, ['net::ERR_ABORTED']);
  await open(HEIC, { name: 'b.heic' });
  assert.match((await facts(page)).meta, /900 × 1200/); assert.equal(await page.locator('#stage').count(), 1);
  assert.deepEqual([await errs(), page.errors], [[], []]);
  await page.context().close();
});

test('a recent HEIC gets its small picture on the home page, one inside an archive stays the card and the phone is not asked', async () => {
  const { page, open, asked, calls } = await start(photo(jpeg('foto-kichik.jpg'), '900x1200'));
  const key = await open(HEIC, { name: 'IMG_0001.heic' });
  await page.waitForFunction(k => window.BitikThumbs.src(k), key, { timeout: 15000 });
  assert.equal(calls.filter(c => c[0] === 'put').length, 1);
  await page.evaluate(() => window.bitikBack());
  await page.setInputFiles('#fileIn', { name: 'rasmlar.zip', mimeType: 'application/zip', buffer: zip([{ name: 'ichki.heic', data: jpeg(HEIC) }, { name: 'b.txt', data: 'b' }]) });
  await page.getByText('ichki.heic', { exact: true }).click();
  await page.waitForSelector('#vbody .info-card');
  assert.match(await app.text(page), CARD); assert.equal(asked.length, 1);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});
