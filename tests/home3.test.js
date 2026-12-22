'use strict';
/* The home page layout: header, the search that is always there, the favourites shelf (covers, sideways scroll,
   "Hammasi · N"), file pictures from the thumbnail module (window.BitikThumbs, stubbed here) and the Settings switch
   that turns them off, recent files as one card a day, the floating buttons, focus order, and the type tiles' contrast. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('./lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const DAY = 864e5;
const BRIDGE = `window.__calls = []; window.__events = [];
  for (const ev of ['bitik:thumbs']) document.addEventListener(ev, e => window.__events.push([ev, JSON.parse(JSON.stringify(e.detail))]));
  window.BitikAndroid = new Proxy({}, { get: (t, k) => (...a) => {
    window.__calls.push([k, ...a]);
    if (k === 'favCheck') setTimeout(() => window.bitikCb(a[1], JSON.stringify(JSON.parse(a[0]).map(() => true))), 5);
    return k === 'openUri' ? '' : undefined;
  } });`;
/* A stand-in for the thumbnail module: pictures for the keys in window.__thumbs (name|size -> address), '' otherwise;
   every key asked for is recorded. */
/* The stand-in takes the real module's place: the page's own thumbs.js assigns window.BitikThumbs when it loads, and
   that assignment is swallowed. The other methods are the hooks the page calls (start, shown, starred, lists saved). */
const standIn = src => `{ const stub = { src: ${src}, key: e => e.name + '|' + (e.size || 0), info: () => null, init() {}, shown() {}, faved() {}, sync() {}, clear() {} };
  Object.defineProperty(window, 'BitikThumbs', { configurable: true, get: () => stub, set: () => {} }); }`;
const THUMBS = `window.__asked = []; window.__thumbs = {}; ` + standIn(`k => { window.__asked.push(k); return window.__thumbs[k] || ''; }`);
const PIC = c => `data:image/svg+xml,${encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" width="86" height="112"><rect width="86" height="112" fill="${c}"/></svg>`)}`;
/* recent files today and yesterday (around noon, so the day does not depend on when the test runs) and favourites */
const RECENT = [['Ariza.docx', 2000, 0], ['Surat.jpg', 3000, 0.05], ['Ijara.pdf', 4000, 0.1], ['Hisobot.xlsx', 5000, 1], ['Rasm2.png', 6000, 1.1], ['Arxiv.zip', 7000, 1.2]];
const seed = ({ fav = 5, recent = RECENT.length, extra = '' } = {}) => `if (!localStorage.getItem('seeded')) { localStorage.setItem('seeded', '1'); const now = new Date().setHours(12, 0, 0, 0);
  localStorage.setItem('bitik.recent.v1', JSON.stringify(${JSON.stringify(RECENT)}.slice(0, ${recent}).map(([name, size, d], i) => ({ uri: 'content://x/' + i, name, mime: '', size, t: now - d * ${DAY} }))));
  const favs = [['Ijara.pdf', 4000], ['Hisobot.xlsx', 5000], ['Surat.jpg', 3000]];
  localStorage.setItem('bitik.fav.v1', JSON.stringify(Array.from({ length: ${fav} }, (_, i) => i < 3 ? { id: 'f' + i, uri: 'content://x/' + [2, 3, 1][i], name: favs[i][0], size: favs[i][1], t: 0 } : { id: 'f' + i, uri: 'content://uz.bitik.muharrir.fav/' + i, name: 'Tanlangan ' + (i + 1) + '.pdf', size: 10 + i, t: 0 })));
  ${extra} }`;
const open = (o = {}) => app.open(browser, 'index.html', { seed: BRIDGE + (o.thumbs ? THUMBS : '') + seed(o), viewport: o.viewport, dark: o.dark, reducedMotion: o.reducedMotion });
const visible = (page, sel) => page.isVisible(sel);

test('header: the logo, "Bitik" as a large title and the settings button; no search button', { timeout: 60000 }, async () => {
  const page = await open();
  const h = await page.$eval('#homePane header', h => ({ logo: Math.round(h.querySelector('.h-logo').getBoundingClientRect().width), title: h.querySelector('h1').textContent, size: getComputedStyle(h.querySelector('h1')).fontSize, weight: getComputedStyle(h.querySelector('h1')).fontWeight, buttons: [...h.querySelectorAll('button')].map(b => b.id) }));
  assert.deepEqual(h, { logo: 40, title: 'Bitik', size: '30px', weight: '700', buttons: ['setBtn'] });
  assert.equal(await page.locator('#searchBtn').count(), 0);
  const set = await page.locator('#setBtn').boundingBox();
  assert.ok(set.width >= 44 && set.height >= 44, 'the settings button is too small');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('keyboard: the focus goes header → search → shelf → list → floating buttons', { timeout: 60000 }, async () => {
  const page = await open({ fav: 5 });
  await page.evaluate(() => document.activeElement && document.activeElement.blur());
  const seen = [];
  for (let i = 0; i < 3 + 5 + RECENT.length + 2; i++) {
    await page.keyboard.press('Tab');
    seen.push(await page.evaluate(() => { const a = document.activeElement; return a.id || (a.classList.contains('cov') ? 'cov' : a.classList.contains('rmain') ? 'row' : a.tagName); }));
  }
  assert.deepEqual(seen, ['setBtn', 'hq', 'favMore', 'cov', 'cov', 'cov', 'cov', 'cov', ...RECENT.map(() => 'row'), 'newBtn', 'openBtn']);
  // every control has a name; the covers are named by the file
  assert.equal(await page.locator('#favList').getByRole('button', { name: 'Ijara.pdf', exact: true }).count(), 1);
  assert.equal(await page.locator('#recent').getByRole('button', { name: 'Ariza.docx', exact: true }).count(), 1);
  assert.equal(await page.getAttribute('#newBtn', 'aria-label'), 'Yangi hujjat yoziş');
  assert.equal(await page.textContent('#openBtn'), 'Fayl oçiş');
  await page.context().close();
});

test('search: the field is always under the header; the buttons step aside for the keyboard; matches as rows; Back lets the keyboard go', { timeout: 60000 }, async () => {
  const page = await open({ viewport: { width: 360, height: 420 } });          // about the room above a phone keyboard
  const f = await page.locator('.h-field').boundingBox(), hdr = await page.locator('#homePane header').boundingBox();
  assert.ok(Math.abs(f.height - 44) <= 1 && f.y >= hdr.y + hdr.height, 'not a 44 px field under the header: ' + JSON.stringify(f));
  assert.equal(await page.$eval('#hMain', m => m.scrollTop = 200), 200);
  assert.ok(await visible(page, '#hq'), 'the field scrolled away with the list');
  await page.$eval('#hMain', m => { m.scrollTop = 0; });
  await page.click('.h-qi');          // the whole field is the target, the magnifier too
  assert.equal(await page.evaluate(() => document.activeElement.id), 'hq');
  await page.evaluate(() => document.activeElement.blur());
  // the focus alone: the buttons go, the lists stay where they are (nothing moves under the finger or the keyboard focus)
  const y0 = await page.locator('#recent .rmain').first().boundingBox();
  await page.click('#hq');
  assert.equal(await visible(page, '#hFab'), false);
  assert.deepEqual(await page.locator('#recent .rmain').first().boundingBox(), y0);
  assert.equal(await page.locator('#favList .cov').count(), 5);
  // some text: the matching favourites as rows (not a 190 px shelf above the keyboard)
  await page.keyboard.type('a');
  assert.equal(await page.locator('#favList .cov').count(), 0);
  assert.deepEqual(await page.$$eval('#favList .rn', x => x.map(e => e.textContent)), ['Ijara.pdf', 'Surat.jpg', 'Tanlangan 4.pdf', 'Tanlangan 5.pdf']);
  assert.ok(await page.$eval('#favList .rrow', l => l.getBoundingClientRect().height) < 64);
  // Tab goes to X, then to the first match, which stays put
  await page.keyboard.press('Tab');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'hqClear');
  await page.keyboard.press('Tab');
  await page.waitForTimeout(400);
  assert.equal(await page.evaluate(() => document.activeElement.closest('#favList .rrow') && document.activeElement.textContent.includes('Ijara.pdf')), true, 'the focus was lost');
  assert.equal(await visible(page, '#hFab'), false, 'the buttons came back over the results');
  await page.click('#hq');
  assert.equal(await page.evaluate(() => window.bitikBack()), true, 'Back did not clear the field');
  assert.notEqual(await page.evaluate(() => document.activeElement.id), 'hq', 'the keyboard stayed');
  assert.equal(await page.inputValue('#hq'), '');
  assert.equal(await page.locator('#favList .cov').count(), 5, 'the shelf did not come back');
  assert.ok(await visible(page, '#hFab'));
  // the focus without text: Back only lets the keyboard go
  await page.click('#hq');
  assert.equal(await page.evaluate(() => window.bitikBack()), true);
  assert.notEqual(await page.evaluate(() => document.activeElement.id), 'hq');
  assert.equal(await page.evaluate(() => window.bitikBack()), false);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('shelf: covers in a strip that scrolls sideways with snapping and no scrollbar, the next one peeking in, names on two lines', { timeout: 60000 }, async () => {
  for (const [w, h] of [[360, 740], [412, 915]]) {
    const page = await open({ fav: 7, viewport: { width: w, height: h } });
    const r = await page.$eval('#favList', ul => {
      const cs = getComputedStyle(ul), W = document.documentElement.clientWidth, lis = [...ul.children].map(l => l.getBoundingClientRect());
      const pg = ul.querySelector('.cov-pg').getBoundingClientRect();
      return { ox: cs.overflowX, snap: cs.scrollSnapType, sb: cs.scrollbarWidth, scrolls: ul.scrollWidth > ul.clientWidth, noBar: ul.offsetHeight - ul.clientHeight, rows: new Set(lis.map(b => Math.round(b.top))).size,
        peek: lis.some(b => b.left < W - 16 && b.right > W), pg: [Math.round(pg.width), Math.round(pg.height)], lines: parseFloat(getComputedStyle(ul.querySelector('.cov-n')).webkitLineClamp) };
    });
    assert.equal(r.ox, 'auto'); assert.match(r.snap, /^x mandatory/); assert.equal(r.sb, 'none'); assert.equal(r.noBar, 0, 'a scrollbar takes room');
    assert.ok(r.scrolls, w + ': 7 covers do not overflow the strip');
    assert.equal(r.rows, 1);
    assert.ok(r.peek, w + ': no cover peeks in at the right edge');
    assert.ok(r.pg[0] >= 84 && r.pg[0] <= 100 && Math.abs(r.pg[1] - r.pg[0] * 112 / 86) <= 1.5, w + ': cover size ' + r.pg);
    assert.equal(r.lines, 2);
    // a sideways scroll moves the strip, not the page
    await page.$eval('#favList', ul => { ul.scrollLeft = 150; });
    await page.waitForTimeout(400);
    assert.ok(await page.$eval('#favList', ul => ul.scrollLeft) > 0);
    assert.equal(await page.evaluate(() => document.documentElement.scrollLeft + document.querySelector('#hMain').scrollLeft), 0);
    await page.context().close();
  }
  // one favourite: a cover, no "Hammasi"
  const page = await open({ fav: 1 });
  assert.equal(await page.locator('#favList .cov').count(), 1);
  assert.equal(await visible(page, '#favMore'), false);
  // a tap opens it through the phone
  await page.click('#favList .cov');
  assert.deepEqual(await page.evaluate(() => window.__calls.filter(c => c[0] === 'openUri').map(c => c[1])), ['content://x/2']);
  await page.context().close();
});

test('shelf: 30 favourites, "Hammasi · 30" opens a grid of all of them in place and folds it back', { timeout: 60000 }, async () => {
  const page = await open({ fav: 30, viewport: { width: 360, height: 740 } });
  assert.equal(await page.textContent('#favMore'), 'Hammasi · 30');
  assert.equal(await page.locator('#favList .cov').count(), 30);
  await page.click('#favMore');
  const g = await page.$eval('#favList', ul => { const W = document.documentElement.clientWidth, b = [...ul.children].map(l => l.getBoundingClientRect()); return { cols: new Set(b.map(x => Math.round(x.left))).size, out: b.filter(x => x.right > W || x.left < 0).length, scrolls: ul.scrollWidth > ul.clientWidth }; });
  assert.deepEqual(g, { cols: 3, out: 0, scrolls: false });
  await page.$eval('#hMain', m => { m.scrollTop = m.scrollHeight; });
  await page.click('#favMore');
  assert.equal(await page.getAttribute('#favMore', 'aria-expanded'), 'false');
  const top = await page.$eval('#favMore', b => b.getBoundingClientRect().top);
  assert.ok(top >= 0 && top < 740, 'folding the grid lost the shelf off screen');
  await page.context().close();
});

test('pictures: a cover shows BitikThumbs.src(name|size) or a generic sheet; image rows use it too; bitik:thumb updates just that file; a broken picture falls back', { timeout: 60000 }, async () => {
  const page = await open({ thumbs: true, fav: 4, extra: `window.__thumbs = { 'Ijara.pdf|4000': ${JSON.stringify(PIC('#c33'))}, 'Surat.jpg|3000': ${JSON.stringify(PIC('#3c3'))}, 'Hisobot.xlsx|5000': '' };` });
  await page.waitForTimeout(200);
  const covers = () => page.$$eval('#favList .cov', bs => bs.map(b => { const pg = b.querySelector('.cov-pg'), img = pg.querySelector('img'); return [b.querySelector('.cov-n').textContent, img ? 'img' : 'generic', getComputedStyle(pg.querySelector('.cov-chip')).display]; }));
  assert.deepEqual(await covers(), [['Ijara.pdf', 'img', 'block'], ['Hisobot.xlsx', 'generic', 'none'], ['Surat.jpg', 'img', 'block'], ['Tanlangan 4.pdf', 'generic', 'none']]);
  const img = await page.$eval('#favList .cov-pg img', i => ({ alt: i.getAttribute('alt'), loading: i.loading, decoding: i.decoding, fit: getComputedStyle(i).objectFit, at: getComputedStyle(i).objectPosition, w: i.getBoundingClientRect().width }));
  assert.deepEqual({ ...img, w: img.w > 80 }, { alt: '', loading: 'lazy', decoding: 'async', fit: 'cover', at: '50% 0%', w: true });
  // the generic cover: the type in a big soft tag
  assert.equal(await page.$eval('#favList li:nth-child(2) .cov-gen b', b => b.textContent), 'XLSX');
  // recent rows: only pictures show a picture (a PDF's page is the shelf's business)
  const tiles = () => page.$$eval('#recent .rrow', ls => Object.fromEntries(ls.map(l => [l.querySelector('.rn').textContent, l.querySelector('.ft img') ? 'img' : l.querySelector('.ft').textContent])));
  assert.deepEqual(await tiles(), { 'Ariza.docx': 'DOCX', 'Surat.jpg': 'img', 'Ijara.pdf': 'PDF', 'Hisobot.xlsx': 'XLSX', 'Rasm2.png': 'PNG', 'Arxiv.zip': 'ZIP' });
  assert.ok((await page.evaluate(() => window.__asked)).includes('Rasm2.png|6000'), 'the key is not name|size');
  // a picture appears: only that file's cover or tile changes, the others keep their nodes
  await page.evaluate(() => { window.__keep = document.querySelector('#favList .cov-pg img'); window.__row = document.querySelector('#recent .rrow'); });
  await page.evaluate(p => { window.__thumbs['Rasm2.png|6000'] = p; window.__thumbs['Hisobot.xlsx|5000'] = p; document.dispatchEvent(new CustomEvent('bitik:thumb', { detail: { key: 'Rasm2.png|6000' } })); }, PIC('#33c'));
  assert.equal((await tiles())['Rasm2.png'], 'img');
  assert.equal((await covers())[1][1], 'generic', 'a cover changed without its event');
  assert.equal(await page.evaluate(() => window.__keep.isConnected && window.__row === document.querySelector('#recent .rrow')), true, 'the lists were built again');
  await page.evaluate(() => document.dispatchEvent(new CustomEvent('bitik:thumb', { detail: { key: 'Hisobot.xlsx|5000' } })));
  assert.equal((await covers())[1][1], 'img');
  // a picture that cannot be loaded: the generic cover comes back
  await page.evaluate(() => { window.__thumbs['Ijara.pdf|4000'] = '/__thumb/missing.jpg'; document.dispatchEvent(new CustomEvent('bitik:thumb', { detail: { key: 'Ijara.pdf|4000' } })); });
  await page.waitForTimeout(500);
  assert.deepEqual((await covers())[0], ['Ijara.pdf', 'generic', 'none']);
  // nothing at all for unknown keys or bad events
  await page.evaluate(() => { document.dispatchEvent(new CustomEvent('bitik:thumb', { detail: { key: 'nope|1' } })); document.dispatchEvent(new CustomEvent('bitik:thumb')); });
  assert.deepEqual(page.errors.filter(e => !/missing\.jpg|404/.test(e)), []);
  await page.context().close();
});

test('pictures: without the thumbnail module, or when it throws, every cover is generic and nothing breaks', { timeout: 60000 }, async () => {
  let page = await open({ fav: 3 });
  assert.equal(await page.locator('#homePane img').count(), 0);
  assert.equal(await page.locator('#favList .cov-gen').count(), 3);
  await page.context().close();
  page = await app.open(browser, 'index.html', { seed: BRIDGE + standIn('() => { throw new Error("boom"); }') + seed({ fav: 3 }) });
  assert.equal(await page.locator('#favList .cov').count(), 3);
  assert.equal(await page.locator('#homePane img').count(), 0);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('Settings › "Fayl körinişlari": on by default, kept as bitik.thumbs, announced, and the home page turns generic and back', { timeout: 60000 }, async () => {
  const page = await open({ thumbs: true, fav: 3, extra: `window.__thumbs = { 'Ijara.pdf|4000': ${JSON.stringify(PIC('#c33'))}, 'Surat.jpg|3000': ${JSON.stringify(PIC('#3c3'))} };` });
  await page.waitForTimeout(200);
  const imgs = () => page.locator('#homePane img').count();
  assert.equal(await imgs(), 3, 'two covers and one recent picture');
  await page.click('#setBtn');
  const sw = page.locator('#thumbSw');
  assert.equal(await sw.getAttribute('role'), 'switch');
  assert.equal(await sw.getAttribute('aria-checked'), 'true');
  assert.equal(await page.evaluate(() => localStorage.getItem('bitik.thumbs')), null);
  assert.match(await sw.innerText(), /Fayl körinişlari\s+Tanlanganlar va rasmlarning kiçik surati/);
  // in the "Körinişi" group, with the other two switches
  assert.equal(await page.$eval('#thumbSw', b => b.parentNode === document.querySelector('#awakeSw').parentNode), true);
  await sw.click();
  assert.equal(await sw.getAttribute('aria-checked'), 'false');
  assert.equal(await page.evaluate(() => localStorage.getItem('bitik.thumbs')), '0');
  assert.equal(await imgs(), 0, 'pictures stayed after turning them off');
  assert.equal(await page.locator('#favList .cov-gen').count(), 3);
  const asked = await page.evaluate(() => window.__asked.length);
  await page.keyboard.press('Space');
  assert.equal(await page.evaluate(() => localStorage.getItem('bitik.thumbs')), '1');
  assert.equal(await imgs(), 3);
  assert.deepEqual(await page.evaluate(() => window.__events), [['bitik:thumbs', { on: false }], ['bitik:thumbs', { on: true }]]);
  // off survives a restart, and the module is not even asked
  await sw.click();
  await page.reload(); await page.waitForTimeout(400);
  assert.equal(await imgs(), 0);
  assert.equal(await page.evaluate(() => window.__asked.length), 0);
  assert.ok(asked > 0);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('recent files: one card a day, rows split by hairlines, ~56 px; the time on the right; a small star only on favourites', { timeout: 60000 }, async () => {
  const page = await open({ fav: 3 });
  const g = await page.$$eval('#recent .rgrp', gs => gs.map(g => {
    const ul = g.querySelector('.rlist'), lis = [...ul.children];
    return { cards: g.querySelectorAll('.rlist').length, bg: getComputedStyle(ul).backgroundColor, radius: getComputedStyle(ul).borderTopLeftRadius, lines: lis.map(l => getComputedStyle(l).borderTopWidth),
      h: lis.map(l => Math.round(l.getBoundingClientRect().height)), rows: lis.map(l => [l.querySelector('.rn').textContent, l.querySelector('.rr').textContent, !!l.querySelector('.rs')]) };
  }));
  const t = d => new Date(new Date().setHours(12, 0, 0, 0) - d * DAY).toTimeString().slice(0, 5);
  assert.equal(g.length, 2);
  for (const x of g) { assert.equal(x.cards, 1); assert.equal(x.bg, 'rgb(248, 249, 248)'); assert.equal(x.radius, '14px'); assert.ok(x.h.every(h => h >= 56 && h <= 60), 'row height ' + x.h); }
  assert.deepEqual(g.map(x => x.lines), [['0px', '1px', '1px'], ['0px', '1px', '1px']]);
  assert.deepEqual(g.map(x => x.rows), [[['Ariza.docx', t(0), false], ['Surat.jpg', t(0.05), true], ['Ijara.pdf', t(0.1), true]], [['Hisobot.xlsx', t(1), true], ['Rasm2.png', t(1.1), false], ['Arxiv.zip', t(1.2), false]]]);
  assert.match(t(0), /^\d\d:\d\d$/);
  // the star is a picture, not a button
  assert.deepEqual(await page.$eval('#recent .rs', s => [s.tagName, s.getAttribute('role'), s.getAttribute('aria-label'), s.closest('button').classList.contains('rmain')]), ['SPAN', 'img', 'Tanlangan', true]);
  assert.equal(await page.locator('#recent button').count(), RECENT.length, 'more than one button per row');
  await page.context().close();
});

test('floating buttons: bottom right, no bar behind them; the last row scrolls fully clear of them', { timeout: 60000 }, async () => {
  const page = await open({ fav: 3, viewport: { width: 360, height: 740 }, extra: `localStorage.setItem('bitik.recent.v1', JSON.stringify(Array.from({ length: 40 }, (_, i) => ({ uri: 'content://y/' + i, name: 'Fayl ' + i + '.pdf', size: i, t: now - i * 0.3 * ${DAY} }))));` });
  const r = await page.evaluate(() => {
    const o = document.querySelector('#openBtn').getBoundingClientRect(), n = document.querySelector('#newBtn').getBoundingClientRect(), fab = document.querySelector('#hFab');
    return { o: [Math.round(o.right), Math.round(o.bottom), o.height], n: [n.width, n.height, Math.round(n.right) < Math.round(o.left)], bg: getComputedStyle(fab).backgroundColor, border: getComputedStyle(fab).borderTopWidth, round: getComputedStyle(document.querySelector('#newBtn')).borderRadius };
  });
  assert.deepEqual(r, { o: [344, 720, 52], n: [52, 52, true], bg: 'rgba(0, 0, 0, 0)', border: '0px', round: '26px' });
  await page.$eval('#hMain', m => { m.scrollTop = m.scrollHeight; });
  const last = await page.$eval('#recent .rrow:last-of-type', l => { const rows = document.querySelectorAll('#recent .rrow'); return rows[rows.length - 1].getBoundingClientRect().bottom; });
  const top = await page.$eval('#hFab', f => f.getBoundingClientRect().top);
  assert.ok(last <= top, `the last row (bottom ${last}) stays under the buttons (top ${top})`);
  // the buttons do their jobs
  await page.click('#newBtn');
  await page.waitForURL(/editor\.html/);
  await page.context().close();
});

test('language: the home page is built again in place, pictures and all', { timeout: 60000 }, async () => {
  const page = await open({ thumbs: true, fav: 5, extra: `window.__thumbs = { 'Ijara.pdf|4000': ${JSON.stringify(PIC('#c33'))} };` });
  await page.waitForTimeout(200);
  for (const [l, all, star, ph] of [['en', 'All · 5', 'Favourite', 'Search by file name'], ['ru', 'Все · 5', 'В избранном', 'Поиск по имени файла'], ['uzc', 'Ҳаммаси · 5', 'Танланган', 'Файл номи бўйича қидириш'], ['kaa', 'Barlıǵı · 5', 'Saylanǵan', 'Fayl atı boyınsha izlew'], ['uz', 'Hammasi · 5', 'Tanlangan', 'Fayl nomi böyiça qidiriş']]) {
    await page.evaluate(x => I18N.setLang(x), l);
    assert.equal(await page.textContent('#favMore'), all, l);
    assert.equal(await page.getAttribute('#recent .rs', 'aria-label'), star, l);
    assert.equal(await page.getAttribute('#hq', 'placeholder'), ph, l);
    assert.equal(await page.locator('#favList .cov-pg img').count(), 1, l + ': the picture is gone');
    assert.deepEqual(await page.$$eval('#favList .cov-n', x => x.slice(0, 2).map(e => e.textContent)), ['Ijara.pdf', 'Hisobot.xlsx'], l + ': file names were translated');
  }
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('type tiles and cover chips: letters at least 4.5:1 on their tint, light and dark', { timeout: 90000 }, async () => {
  const names = ['a.docx', 'a.xlsx', 'a.pptx', 'a.pdf', 'a.txt', 'a.png', 'a.mp4', 'a.mp3', 'a.zip', 'a.xyz'];
  for (const dark of [false, true]) {
    const page = await app.open(browser, 'index.html', { dark, seed: BRIDGE + `if (!localStorage.getItem('seeded')) { localStorage.setItem('seeded', '1');
      localStorage.setItem('bitik.recent.v1', JSON.stringify(${JSON.stringify(names)}.map((name, i) => ({ uri: 'content://z/' + i, name, size: i, t: Date.now() }))));
      localStorage.setItem('bitik.fav.v1', JSON.stringify(${JSON.stringify(names)}.map((name, i) => ({ id: 'f' + i, uri: 'content://z/' + i, name, size: i, t: 0 })))); }` });
    const r = await page.evaluate(() => {
      const lum = c => { const v = c.match(/[\d.]+/g).slice(0, 3).map(x => x / 255).map(x => x <= 0.03928 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4); return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2]; };
      const cr = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
      const els = [...document.querySelectorAll('#recent .ft, #favList .cov-gen b, #favList .cov-chip')];
      return els.map(e => { const cs = getComputedStyle(e); return [e.textContent, cr(cs.color, cs.backgroundColor), cs.backgroundColor]; });
    });
    assert.equal(r.length, names.length * 3);
    const low = r.filter(([, c]) => c < 4.5).map(([t, c]) => t + ' ' + c.toFixed(2));
    assert.deepEqual(low, [], (dark ? 'dark' : 'light') + ': low contrast');
    assert.ok(new Set(r.map(x => x[2])).size >= 8, 'the types are not told apart by their tint');
    await page.context().close();
  }
});
