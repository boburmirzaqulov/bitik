'use strict';
/* Home page pictures (web/thumbs.js): covers of favourite documents, small pictures of photos in the recent list.
   What is made (and what never is), what it looks like (decoded from the bytes the page handed to the Android side),
   the storage protocol with that side, deletion, the setting, failure paths and main-thread cost.
   The Android side is the stand-in of lib/native.js, which applies MainActivity's checks to every picture. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const app = require('./lib/app');
const { openNative } = require('./lib/native');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const EVENTS = "window.__thumbEv = []; document.addEventListener('bitik:thumb', e => window.__thumbEv.push(e.detail && e.detail.key));";
const uriOf = name => 'content://test.files/document/' + Buffer.from(name).toString('hex');
const keyOf = name => name + '|' + fs.statSync(app.sample(name)).size;
const favJs = names => `localStorage.setItem('bitik.fav.v1', ${JSON.stringify(JSON.stringify(names.map((n, i) => ({ id: 'f' + i, uri: uriOf(n), src: '', name: n, mime: '', size: fs.statSync(app.sample(n)).size, t: 1, copied: false }))))});`;
/** a page with the stand-in Android side; favs: sample names already starred before the app starts */
async function start({ favs = [], seed = '', ...opts } = {}) {
  const n = await openNative(browser, { ...opts, seed: EVENTS + `if (!sessionStorage.getItem('seeded')) { sessionStorage.setItem('seeded', '1'); ${favs.length ? favJs(favs) : ''} ${seed} }` });
  n.consoleText = [];
  n.page.on('console', m => n.consoleText.push(m.text()));
  n.openAs = (file, o = {}) => n.open(file, { uri: uriOf(file), ...o });
  return n;
}
const src = (page, key) => page.evaluate(k => window.BitikThumbs.src(k), key);
const waitPic = (page, key, timeout = 15000) => page.waitForFunction(k => window.BitikThumbs.src(k), key, { timeout });
const puts = calls => calls.filter(c => c[0] === 'put');
/* The stored picture, decoded: size, format, brightness, and where its dark / red / blue pixels are (4 bands from the top,
   and the four quarters for red). */
const look = (page, key) => page.evaluate(async k => {
  const u = window.BitikThumbs.src(k); if (!u) return null;
  const b = await (await fetch(u)).blob(), bm = await createImageBitmap(b), w = bm.width, h = bm.height;
  const c = document.createElement('canvas'); c.width = w; c.height = h; const g = c.getContext('2d'); g.drawImage(bm, 0, 0);
  const d = g.getImageData(0, 0, w, h).data, dark = [0, 0, 0, 0], blue = [0, 0, 0, 0], red = { tl: 0, tr: 0, bl: 0, br: 0 };
  let sum = 0, sq = 0;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const i = (y * w + x) * 4, l = d[i] * 0.299 + d[i + 1] * 0.587 + d[i + 2] * 0.114, band = Math.min(3, Math.floor(y / h * 4));
    sum += l; sq += l * l;
    if (l < 180) dark[band]++;
    if (d[i + 2] > 150 && d[i] < 90) blue[band]++;
    if (d[i] - Math.max(d[i + 1], d[i + 2]) > 50) red[(y < h / 2 ? 't' : 'b') + (x < w / 2 ? 'l' : 'r')]++;
  }
  const n = w * h, mean = sum / n;
  return { url: u, type: b.type, bytes: b.size, w, h, mean, std: Math.sqrt(sq / n - mean * mean), dark, blue, red };
}, key);
const redCorner = l => Object.entries(l.red).sort((a, b) => b[1] - a[1])[0][0];
const errs = async page => page.evaluate(() => window.BitikErr ? window.BitikErr.entries() : []);

test('nothing by default: src() is empty, the module is there, nothing stored', async () => {
  const { page, calls } = await start();
  assert.equal(await page.evaluate(() => typeof window.BitikThumbs.src), 'function');
  assert.equal(await src(page, 'nimadir.pdf|100'), '');
  assert.equal(await src(page, ''), '');
  assert.equal(await page.evaluate(() => window.BitikThumbs.src(undefined) + window.BitikThumbs.src('__proto__') + window.BitikThumbs.src('constructor')), '');
  assert.equal(await page.evaluate(() => localStorage.getItem('bitik.thumbs.v1')), null);
  assert.deepEqual(calls.filter(c => c[0] !== 'list'), []);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a favourite PDF gets a cover of the top of page 1 when opened; the event names the key', async () => {
  const { page, calls, openAs } = await start({ favs: ['qidiruv.pdf'] });
  const key = await openAs('qidiruv.pdf');
  await waitPic(page, key);
  const l = await look(page, key);
  assert.equal(l.type, 'image/webp');
  assert.equal(l.w, 258); assert.ok(l.h > 300 && l.h <= 336, 'height ' + l.h);
  assert.ok(l.mean > 230, 'a white page: ' + l.mean.toFixed(1));
  assert.ok(l.dark[0] > 30 && l.dark[0] > l.dark[2] + l.dark[3], 'the first lines are at the top: ' + JSON.stringify(l.dark));
  const [p] = puts(calls);
  assert.match(p[1], /^[0-9a-f]{24}$/);
  assert.ok(!p[1].includes(Buffer.from('qidiruv').toString('hex')), 'the id says nothing about the name');
  assert.equal(l.url, '/__thumb/' + p[1]);
  assert.ok(await page.evaluate(k => window.__thumbEv.includes(k), key), 'bitik:thumb with the key');
  const idx = JSON.parse(await page.evaluate(() => localStorage.getItem('bitik.thumbs.v1')));
  assert.deepEqual(Object.keys(idx), [key]);
  assert.equal(idx[key].id, p[1]);
  // opened again: the picture is there, nothing is made twice
  await page.click('#backBtn'); await openAs('qidiruv.pdf'); await page.waitForTimeout(2500);
  assert.equal(puts(calls).length, 1);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('night reading on: the cover is the true white page, not the dark screen', async () => {
  for (const file of ['qidiruv.pdf', 'muqova.docx']) {
    const { page, openAs } = await start({ favs: [file], dark: true, seed: "localStorage.setItem('bitik.night','1');" });
    const key = await openAs(file);
    assert.ok(await page.evaluate(() => document.querySelector('#viewer').classList.contains('night')), 'night reading is on');
    await waitPic(page, key);
    const l = await look(page, key);
    assert.ok(l.mean > 200, file + ': inverted cover, mean ' + l.mean.toFixed(1));
    assert.deepEqual(page.errors, []);
    await page.context().close();
  }
});

test('starring the open document from the ⋮ menu makes its cover from the first page, wherever the reader is', async () => {
  const { page, calls, openAs } = await start({ seed: "localStorage.setItem('bitik.read','page');" });
  const key = await openAs('muqova.docx');
  await page.evaluate(() => { const v = document.querySelector('#vbody'); v.scrollTop = v.scrollHeight; });
  await page.waitForTimeout(2000);
  assert.equal(puts(calls).length, 0, 'not a favourite yet: nothing');
  await page.click('#moreBtn'); await page.click('.vs-row[data-row="fav"]'); await page.click('.vdlg [data-a="ok"]');
  await waitPic(page, key);
  const l = await look(page, key);
  assert.ok(l.blue[0] + l.blue[1] > 2000, 'the picture on page 1 is in the top half: ' + JSON.stringify(l.blue));
  assert.ok(l.mean > 150);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('Word: the reading view and the page view give the same page-like cover', async () => {
  const shots = [];
  for (const mode of ['read', 'page']) {
    const { page, openAs } = await start({ favs: ['oqish.docx'], seed: `localStorage.setItem('bitik.read','${mode}');` });
    const key = await openAs('oqish.docx');
    assert.equal(await page.evaluate(() => document.querySelector('#docxHost').classList.contains('rd')), mode === 'read');
    await waitPic(page, key);
    const l = await look(page, key);
    assert.equal(l.w, 258); assert.ok(l.h >= 320, 'an A4 page, cut at the cover height: ' + l.h);
    assert.ok(l.mean > 200 && l.std > 15, 'white with text: ' + l.mean.toFixed(1) + ' ±' + l.std.toFixed(1));
    shots.push(l);
    await page.context().close();
  }
  const [a, b] = shots;
  a.dark.forEach((v, i) => assert.ok(Math.abs(v - b.dark[i]) <= Math.max(40, v * 0.1), `band ${i}: ${v} vs ${b.dark[i]}`));
});

test('sheet, text, JSON, RTF, Word-HTML and slides: a cover each, white, with content at the top', async () => {
  const files = ['keng.xlsx', 'qidiruv.txt', 'data.json', 'xat.rtf', 'lex.doc', 'taqdimot.pptx'];
  const { page, openAs } = await start({ favs: files });
  for (const f of files) {
    const key = await openAs(f);
    await waitPic(page, key);
    const l = await look(page, key);
    assert.equal(l.w, 258, f); assert.ok(l.h > 100 && l.h <= 336, f + ' height ' + l.h);
    assert.ok(l.mean > 180, f + ' mean ' + l.mean.toFixed(1));
    assert.ok(l.dark[0] > 20, f + ': nothing at the top ' + JSON.stringify(l.dark));
    await page.click('#backBtn');
  }
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a photo opened from the phone gets a small upright picture (EXIF), without a long main-thread task', async () => {
  for (const file of ['foto-burilgan.jpg', 'foto-kichik.jpg']) {
    const { page, calls, openAs } = await start();
    const key = await openAs(file);
    await page.evaluate(() => { window.__lt = []; new PerformanceObserver(l => l.getEntries().forEach(e => window.__lt.push(Math.round(e.duration)))).observe({ type: 'longtask' }); });
    await waitPic(page, key);
    await page.waitForTimeout(300);
    const l = await look(page, key);
    assert.deepEqual([l.w, l.h], [144, 192], file + ': portrait, 144 px on the short side');
    assert.equal(redCorner(l), 'tr', file + ': EXIF 6 puts the red corner top right');
    assert.equal(await page.evaluate(() => JSON.parse(localStorage.getItem('bitik.thumbs.v1'))[Object.keys(JSON.parse(localStorage.getItem('bitik.thumbs.v1')))[0]].k), 'p');
    assert.deepEqual(await page.evaluate(() => window.__lt), [], file + ': long tasks while the picture was made');
    assert.equal(puts(calls).length, 1);
    assert.deepEqual(page.errors, []);
    await page.context().close();
  }
});

test('a 6000×4500 photo: making its picture adds no long task (4× slower CPU)', async () => {
  const { page, openAs } = await start({ favs: ['foto-katta.jpg'] });
  const key = await openAs('foto-katta.jpg');
  const cdp = await page.context().newCDPSession(page);
  await page.evaluate(() => { window.__lt = []; new PerformanceObserver(l => l.getEntries().forEach(e => window.__lt.push(Math.round(e.duration)))).observe({ type: 'longtask' }); });
  await cdp.send('Emulation.setCPUThrottlingRate', { rate: 4 });
  await waitPic(page, key, 30000);
  await cdp.send('Emulation.setCPUThrottlingRate', { rate: 1 });
  const l = await look(page, key);
  assert.deepEqual([l.w, l.h], [258, 336], 'a favourite photo: the shelf cover');
  assert.deepEqual(await page.evaluate(() => window.__lt), []);
  await page.context().close();
});

test('Word cover on a 4× slower CPU: no long task while it is made', async () => {
  const { page, openAs } = await start({ favs: ['oqish.docx'] });
  const key = await openAs('oqish.docx');
  const cdp = await page.context().newCDPSession(page);
  await page.evaluate(() => { window.__lt = []; new PerformanceObserver(l => l.getEntries().forEach(e => window.__lt.push(Math.round(e.duration)))).observe({ type: 'longtask' }); });
  await cdp.send('Emulation.setCPUThrottlingRate', { rate: 4 });
  await waitPic(page, key, 30000);
  await cdp.send('Emulation.setCPUThrottlingRate', { rate: 1 });
  assert.deepEqual(await page.evaluate(() => window.__lt), []);
  await page.context().close();
});

test('nothing for documents that are not favourites, Telegram photos, or a locked PDF', async () => {
  const { page, calls, open, openAs } = await start({ favs: ['parol.pdf'] });
  const keys = [await openAs('qidiruv.pdf')];
  await page.waitForTimeout(1000);          // (a PDF replaced right after opening hits an older race in VIEW.pdf: render() after destroy)
  keys.push(await openAs('oqish.docx'), await openAs('qidiruv.txt'));
  await page.waitForTimeout(2500);
  keys.push(await open('foto-kichik.jpg', { uri: 'content://org.telegram.messenger.provider/media/x.jpg' }));
  await page.waitForTimeout(2500);
  // a password-protected favourite: unlocked on screen, but its first page never goes onto the home page
  const pk = await openAs('parol.pdf', { wait: false });
  await page.waitForSelector('#pwIn'); await page.fill('#pwIn', '1234'); await page.press('#pwIn', 'Enter');
  await page.waitForSelector('.pdfpage canvas'); await page.waitForTimeout(2500);
  await page.click('#moreBtn'); await page.waitForTimeout(400);
  assert.deepEqual(puts(calls), []);
  for (const k of [...keys, pk]) assert.equal(await src(page, k), '');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('protocol: ids are random hex, only small JPEG/WebP pictures go across, the bridge answers are checked', async () => {
  const { page, calls } = await start({ favs: ['qidiruv.pdf', 'normal.pdf'] });
  const k = keyOf('qidiruv.pdf');
  const r = await page.evaluate(async k => {
    const T = window.BitikThumbs, jpeg = async (w, h) => { const c = document.createElement('canvas'); c.width = w; c.height = h; const g = c.getContext('2d'); for (let i = 0; i < 4000; i++) { g.fillStyle = `hsl(${i * 37 % 360},80%,50%)`; g.fillRect(Math.random() * w, Math.random() * h, 3, 3); } return new Promise(r => c.toBlob(r, 'image/jpeg', 1)); };
    const small = await jpeg(60, 60), big = await jpeg(900, 900);
    return {
      text: await T._put(k, new Blob(['<svg onload=alert(1)>'], { type: 'image/jpeg' })),
      png: await T._put(k, new Blob([new Uint8Array([0x89, 0x50, 0x4E, 0x47, 1, 2, 3, 4, 5, 6, 7, 8])], { type: 'image/png' })),
      big: big.size > 80 * 1024 ? await T._put(k, big) : 'not big: ' + big.size,
      ok: await T._put(k, small),
      again: await T._put(k, small)
    };
  }, k);
  assert.deepEqual(r, { text: false, png: false, big: false, ok: true, again: true });
  const p = puts(calls);
  assert.equal(p.length, 2, 'only the two real pictures went to the phone');
  assert.ok(p.every(c => /^[0-9a-f]{24}$/.test(c[1]) && c[3].ok && c[2] <= Math.ceil(80 * 1024 / 3) * 4));
  assert.notEqual(p[0][1], p[1][1], 'a new picture, a new id');
  assert.deepEqual(calls.find(c => c[0] === 'drop'), ['drop', [p[0][1]]], 'the replaced picture is deleted');
  // the phone refuses: no picture is recorded
  const q = await start({ favs: ['normal.pdf'], quiet: false });
  await q.page.evaluate(() => { window.BitikAndroid.thumbPut = (id, b64, cb) => setTimeout(() => window.bitikCb(cb, '{"error":"fail"}'), 5); });
  const ok = await q.page.evaluate(async k => { const c = document.createElement('canvas'); c.width = c.height = 40; c.getContext('2d').fillRect(5, 5, 20, 20); return window.BitikThumbs._put(k, await new Promise(r => c.toBlob(r, 'image/jpeg'))); }, keyOf('normal.pdf'));
  assert.equal(ok, false);
  assert.equal(await src(q.page, keyOf('normal.pdf')), '');
  await q.page.context().close();
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('unstarring deletes the cover after the undo window; undo keeps it', async () => {
  const { page, calls, openAs } = await start({ favs: ['qidiruv.pdf'] });
  const key = await openAs('qidiruv.pdf');
  await waitPic(page, key);
  const id = puts(calls)[0][1];
  await page.click('#moreBtn'); await page.click('.vs-row[data-row="fav"]');          // unstar
  await page.click('.toast .tact');                                                    // Qaytariş
  await page.waitForTimeout(7000);
  assert.ok(await src(page, key), 'undo keeps the cover');
  await page.click('#moreBtn'); await page.click('.vs-row[data-row="fav"]');          // unstar for good
  await page.evaluate(() => { window.__thumbEv.length = 0; });
  await page.waitForTimeout(7000);
  assert.equal(await src(page, key), '');
  assert.ok(calls.some(c => c[0] === 'drop' && c[1].includes(id)), 'deleted on the phone');
  assert.ok(await page.evaluate(k => window.__thumbEv.includes(k), key));
  assert.equal(await page.evaluate(() => localStorage.getItem('bitik.thumbs.v1')), null);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a photo leaving the recent list (removed, or trimmed at 40) loses its picture at once', async () => {
  const { page, calls, openAs } = await start();
  const key = await openAs('foto-kichik.jpg');
  await waitPic(page, key);
  // removed from the list (what the home page's "remove" writes), announced through the data-layer hook
  await page.evaluate(() => { localStorage.setItem('bitik.recent.v1', JSON.stringify(JSON.parse(localStorage.getItem('bitik.recent.v1')).filter(r => !/foto/.test(r.name)))); window.BitikThumbs.sync(); });
  assert.equal(await src(page, key), '');
  assert.ok(await page.evaluate(k => window.__thumbEv.filter(x => x === k).length >= 2, key), 'made, then removed');
  // trimmed: 40 newer files push it out of the list when one more is opened (saveRecent's hook)
  await page.click('#backBtn');
  await openAs('foto-kichik.jpg'); await waitPic(page, key);
  await page.evaluate(() => { const l = JSON.parse(localStorage.getItem('bitik.recent.v1')); for (let i = 0; i < 39; i++) l.unshift({ uri: 'content://x/' + i, name: 'f' + i + '.txt', size: i, t: Date.now() }); localStorage.setItem('bitik.recent.v1', JSON.stringify(l)); });
  await page.click('#backBtn');
  assert.ok(await src(page, key), 'still the 40th');
  await openAs('qidiruv.txt');
  assert.equal(await src(page, key), '', 'trimmed out with its row');
  assert.ok(calls.filter(c => c[0] === 'drop').length >= 2);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('switching bitik.thumbs off deletes everything (phone included) and makes nothing new; off at start clears too', async () => {
  const { page, calls, openAs } = await start({ favs: ['qidiruv.pdf', 'normal.pdf'] });
  const k1 = await openAs('qidiruv.pdf'); await waitPic(page, k1);
  await page.click('#backBtn');
  await page.evaluate(() => { localStorage.setItem('bitik.thumbs', '0'); document.dispatchEvent(new CustomEvent('bitik:thumbs', { detail: { on: false } })); });
  assert.equal(await src(page, k1), '');
  assert.ok(calls.some(c => c[0] === 'clear'));
  assert.ok(await page.evaluate(k => window.__thumbEv.filter(x => x === k).length === 2, k1), 'made, then cleared');
  assert.equal(await page.evaluate(() => localStorage.getItem('bitik.thumbs.v1')), null);
  const n = puts(calls).length;
  const k2 = await openAs('normal.pdf'); await page.waitForTimeout(2500);
  assert.equal(puts(calls).length, n, 'nothing made while off');
  assert.equal(await src(page, k2), '');
  // off at start (e.g. switched off in another screen whose delete did not finish): cleared once more
  const s = await start({ seed: "localStorage.setItem('bitik.thumbs','0'); localStorage.setItem('bitik.thumbs.v1', JSON.stringify({ 'a.pdf|1': { id: 'aaaaaaaaaaaaaaaaaaaaaaaa', t: 1, k: 'c' } }));" });
  assert.ok(s.calls.some(c => c[0] === 'clear'));
  assert.equal(await s.page.evaluate(() => localStorage.getItem('bitik.thumbs.v1')), null);
  assert.equal(await src(s.page, 'a.pdf|1'), '');
  await s.page.context().close();
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('at most 80 pictures: the oldest goes first (also without the Android side)', async () => {
  const names = Array.from({ length: 81 }, (_, i) => 'k' + i + '.pdf');
  const fav = `localStorage.setItem('bitik.fav.v1', ${JSON.stringify(JSON.stringify(names.map((n, i) => ({ id: 'f' + i, uri: 'content://x/' + i, name: n, size: 1, t: 1 }))))});`;
  const fill = page => page.evaluate(async names => {
    const c = document.createElement('canvas'); c.width = c.height = 30; const g = c.getContext('2d'); g.fillRect(4, 4, 10, 10);
    const b = await new Promise(r => c.toBlob(r, 'image/jpeg'));
    for (const n of names) { await window.BitikThumbs._put(n + '|1', b); await new Promise(r => setTimeout(r, 2)); }
    return names.map(n => !!window.BitikThumbs.src(n + '|1'));
  }, names);
  const n = await start({ seed: fav });
  const kept = await fill(n.page);
  assert.equal(kept.filter(Boolean).length, 80); assert.equal(kept[0], false); assert.equal(kept[80], true);
  const first = puts(n.calls)[0][1];
  assert.ok(n.calls.some(c => c[0] === 'drop' && c[1].includes(first)), 'evicted on the phone too');
  assert.equal(n.store.size, 80);
  await n.page.context().close();
  const page = await app.open(browser, 'index.html', { seed: fav });          // a plain browser: object URLs for the session
  const kept2 = await fill(page);
  assert.equal(kept2.filter(Boolean).length, 80); assert.equal(kept2[0], false);
  assert.match(await src(page, 'k80.pdf|1'), /^blob:/);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('index and files out of step after a crash: missing files forgotten, old orphans deleted, a broken index tolerated', async () => {
  const pic = Buffer.from([0xFF, 0xD8, 0xFF, 0xE0, 0, 0x10, 0x4A, 0x46, 0x49, 0x46]);
  const A = 'a'.repeat(24), B = 'b'.repeat(24), C = 'c'.repeat(24), D = 'd'.repeat(24);
  const idx = { [keyOf('qidiruv.pdf')]: { id: A, t: 1, k: 'c' }, [keyOf('normal.pdf')]: { id: B, t: 1, k: 'c' } };
  const n = await openNative(browser, { seed: EVENTS + favJs(['qidiruv.pdf', 'normal.pdf']) + `localStorage.setItem('bitik.thumbs.v1', ${JSON.stringify(JSON.stringify(idx))});` });
  // (the stand-in's disk is filled before the page asks: the start-up sweep runs a moment after load)
  n.put(B, pic, 300); n.put(C, pic, 300); n.put(D, pic, 1);
  await n.page.reload(); await n.page.waitForTimeout(1000);
  assert.equal(await src(n.page, keyOf('qidiruv.pdf')), '', 'its file is gone: forgotten');
  assert.equal(await src(n.page, keyOf('normal.pdf')), '/__thumb/' + B);
  assert.ok(n.calls.some(c => c[0] === 'drop' && c[1].includes(C) && !c[1].includes(D) && !c[1].includes(B)), JSON.stringify(n.calls));
  assert.deepEqual([...n.store.keys()].sort(), [B, D]);
  // a picture whose file vanished later: the <img> simply fails and the home page shows its generic cover
  assert.equal(await n.page.evaluate(async u => (await fetch(u)).status, '/__thumb/' + A), 404);
  await n.page.context().close();
  const m = await start({ favs: ['qidiruv.pdf'], seed: "localStorage.setItem('bitik.thumbs.v1', '{broken');" });
  assert.equal(await src(m.page, keyOf('qidiruv.pdf')), '');
  const key = await m.openAs('qidiruv.pdf'); await waitPic(m.page, key);
  assert.deepEqual(m.page.errors, []);
  await m.page.context().close();
});

test('closing the viewer while a picture is being made stops it cleanly; an unanswered bridge does not hang anything', async () => {
  const { page, calls, openAs } = await start({ favs: ['uzun.docx', 'qidiruv.pdf', 'foto-kichik.jpg'] });
  // the viewer closes from inside the work: while the Word page is being turned into an image, while a photo is decoded
  await page.evaluate(() => {
    const close = () => document.querySelector('#backBtn').click();
    const ser = XMLSerializer.prototype.serializeToString;
    XMLSerializer.prototype.serializeToString = function (n) { close(); return ser.call(this, n); };
    const cib = window.createImageBitmap;
    window.createImageBitmap = function (...a) { close(); return cib.apply(this, a); };
  });
  for (const f of ['uzun.docx', 'foto-kichik.jpg']) {
    await openAs(f);
    await page.waitForFunction(() => !document.querySelector('#home').hidden, null, { timeout: 10000 });
  }
  await openAs('qidiruv.pdf'); await page.click('#backBtn');          // and before it even started (it waits for idle)
  await page.waitForTimeout(3000);
  assert.deepEqual(puts(calls), []);
  assert.deepEqual(page.errors, []);
  assert.deepEqual(await errs(page), []);
  await page.context().close();
  const q = await start({ favs: ['qidiruv.pdf'], quiet: true });
  const key = await q.openAs('qidiruv.pdf'); await q.page.waitForTimeout(3000);
  assert.equal(puts(q.calls).length, 1, 'asked once');
  assert.equal(await src(q.page, key), '', 'no answer: no picture');
  await q.page.click('#backBtn'); assert.ok(await q.page.isVisible('#home'));
  assert.deepEqual(q.page.errors, []);
  await q.page.context().close();
});

test('the error journal and the console never hold a file name', async () => {
  const files = ['qidiruv.pdf', 'muqova.docx', 'foto-kichik.jpg', 'evil.svg', 'keng.xlsx'];
  const { page, openAs, consoleText } = await start({ favs: files });
  for (const f of files) { await openAs(f); await page.waitForTimeout(2200); await page.click('#backBtn'); }
  await page.evaluate(() => { document.dispatchEvent(new CustomEvent('bitik:thumbs', { detail: { on: false } })); });
  const text = JSON.stringify(await errs(page)) + '\n' + consoleText.join('\n');
  for (const f of files) assert.ok(!text.includes(f.replace(/\..*$/, '')), f + ' appears in: ' + text.slice(0, 500));
  assert.deepEqual(page.errors, []);
  await page.context().close();
});
