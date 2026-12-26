'use strict';
/* The home page and Settings: recent files by day with where reading stopped, the favourites shelf and its
   "Hammasi" grid, starring from the hold sheet, first run, search, Settings (theme, night reading, keep awake,
   language, Back), and the theme on the editor page. Details of the shelf, pictures and layout: home3.test.js. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const DAY = 864e5;
const U = n => 'content://com.android.providers.downloads.documents/document/' + n;
/* Records every bridge call. openUri answers like the phone for the files above (the same uri back, with a token);
   favAdd keeps a lasting reference (the same uri); favCheck says every favourite can be opened. */
const BRIDGE = `window.__calls = []; window.__events = [];
  for (const ev of ['bitik:theme', 'bitik:night']) document.addEventListener(ev, e => window.__events.push([ev, JSON.parse(JSON.stringify(e.detail))]));
  window.BitikAndroid = new Proxy({}, { get: (t, k) => (...a) => {
    window.__calls.push([k, ...a]);
    if (k === 'openUri') { const r = JSON.parse(localStorage.getItem('bitik.recent.v1') || '[]').find(x => x.uri === a[0]); return r ? JSON.stringify({ url: '/__file/0123456789abcdef', token: 'tk' + r.uri.slice(-2), uri: r.uri, name: r.name, mime: '', size: r.size }) : ''; }
    if (k === 'favAdd') { const r = JSON.parse(localStorage.getItem('bitik.recent.v1')).find(x => 'tk' + x.uri.slice(-2) === a[0]); setTimeout(() => window.bitikCb(a[1], JSON.stringify({ uri: r.uri, name: r.name, size: r.size })), 5); }
    if (k === 'favCheck') setTimeout(() => window.bitikCb(a[1], JSON.stringify(JSON.parse(a[0]).map(() => true))), 5);
    return undefined;
  } });`;
/* recent files over a year: today, yesterday, three days ago, ten days ago, last year; one from Telegram (never listed).
   "Now" is today's noon, so a run just after midnight still puts the first three on today. */
const NOON = () => new Date().setHours(12, 0, 0, 0);
const recents = now => [
  ['Ariza.docx', 1, 0.01, 300000], ['Ijara.pdf', 2, 0.02, 2200000], ['Surat.jpg', 3, 0.03, 2202010],
  ['Hisobot.xlsx', 4, 1], ['Arxiv.zip', 5, 3], ['Taqdimot.pptx', 6, 10], ['Eski.txt', 7, 400]
].map(([name, n, d, size]) => ({ uri: U(n), name, mime: '', size: size || 1000 * n, t: now - d * DAY }));
const seed = (opts = {}) => `if (!localStorage.getItem('seeded')) { localStorage.setItem('seeded', '1'); const now = new Date().setHours(12, 0, 0, 0);
  const list = ${JSON.stringify(recents(0))}.map(x => ({ ...x, t: now + x.t }));
  list.splice(1, 0, { uri: 'content://org.telegram.messenger.provider/media/x.pdf', name: 'Telegramdan.pdf', size: 5, t: now });
  localStorage.setItem('bitik.recent.v1', JSON.stringify(list.slice(0, ${opts.recent == null ? 99 : opts.recent})));
  localStorage.setItem('bitik.fav.v1', JSON.stringify(${JSON.stringify(Array.from({ length: opts.fav || 0 }, (_, i) => ({ id: 'f' + i, uri: 'content://uz.bitik.muharrir.fav/' + i, name: 'Tanlangan ' + (i + 1) + '.pdf', size: 10, t: 0 })))}));
  localStorage.setItem('bitik.pos.v1', JSON.stringify({ 'Ijara.pdf|2200000': { t: now, y: .5, x: 0, z: 1, p: 6, f: .3 }, 'Ariza.docx|300000': { t: now, y: .42, x: 0, z: 1 } }));
  ${opts.extra || ''} }`;
const open = (opts = {}) => app.open(browser, 'index.html', { seed: BRIDGE + seed(opts), ...opts.page });
const groups = page => page.$$eval('#recent .rgrp', gs => gs.map(g => [g.querySelector('h2').textContent, [...g.querySelectorAll('.rn')].map(x => x.textContent)]));
const visible = (page, sel) => page.isVisible(sel);
const calls = (page, k) => page.evaluate(k => window.__calls.filter(c => c[0] === k).map(c => c.slice(1)), k);

const UZ_DAYS = ['Yakşanba', 'Duşanba', 'Seşanba', 'Çorşanba', 'Payşanba', 'Juma', 'Şanba'];
const UZ_MONTHS = ['yanvar', 'fevral', 'mart', 'aprel', 'may', 'iyun', 'iyul', 'avgust', 'sentabr', 'oktabr', 'noyabr', 'dekabr'];

test('recent files are grouped by day: today, yesterday, the weekday, then the date; Telegram files stay out', { timeout: 60000 }, async () => {
  const page = await open();
  const now = new Date(), at = d => new Date(NOON() - d * DAY);
  const ten = at(10), old = at(400);
  const g = await groups(page);
  assert.deepEqual(g, [
    ['Bugun', ['Ariza.docx', 'Ijara.pdf', 'Surat.jpg']],
    ['Keça', ['Hisobot.xlsx']],
    [UZ_DAYS[at(3).getDay()], ['Arxiv.zip']],
    [ten.getFullYear() === now.getFullYear() ? `${ten.getDate()}-${UZ_MONTHS[ten.getMonth()]}` : `${ten.getFullYear()}-yil ${ten.getDate()}-${UZ_MONTHS[ten.getMonth()]}`, ['Taqdimot.pptx']],
    [`${old.getFullYear()}-yil ${old.getDate()}-${UZ_MONTHS[old.getMonth()]}`, ['Eski.txt']]
  ]);
  assert.ok(!(await page.textContent('#recent')).includes('Telegramdan'), 'a Telegram temp file is listed');
  // every row is one button named by the file: a type tile (hidden from screen readers), name, meta line, the time; no star toggle
  const r = await page.$eval('#recent .rrow', li => ({ btns: li.querySelectorAll('button').length, label: li.querySelector('.rmain').getAttribute('aria-labelledby'), tag: li.querySelector('.ft').getAttribute('aria-hidden'), time: li.querySelector('.rr').textContent }));
  assert.deepEqual(r, { btns: 1, label: 'rn0', tag: 'true', time: new Date(NOON() - 0.01 * DAY).toTimeString().slice(0, 5) });
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('the meta line: type and where reading stopped (bitik.pos.v1), otherwise type and size', { timeout: 60000 }, async () => {
  const page = await open({ extra: `const p = JSON.parse(localStorage.getItem('bitik.pos.v1')); p['Hisobot.xlsx|4000'] = { t: now, y: .5, x: 0, z: 1 }; localStorage.setItem('bitik.pos.v1', JSON.stringify(p));` });
  const meta = await page.$$eval('#recent .rrow', ls => Object.fromEntries(ls.map(l => [l.querySelector('.rn').textContent, l.querySelector('.rm').textContent])));
  assert.equal(meta['Ijara.pdf'], 'PDF · 7-betda qolgansiz');
  assert.equal(meta['Ariza.docx'], 'Word · 42% öqilgan');
  assert.equal(meta['Surat.jpg'], 'Rasm · 2,1 MB');
  assert.equal(meta['Hisobot.xlsx'], 'Excel · 3,9 KB', 'a sheet\'s scroll is not "reading"');
  assert.equal(meta['Arxiv.zip'], 'Arxiv · 4,9 KB');
  // when the viewer also knows the page count, it is shown
  await page.evaluate(() => { const p = JSON.parse(localStorage.getItem('bitik.pos.v1')); p['Ijara.pdf|2200000'].n = 12; localStorage.setItem('bitik.pos.v1', JSON.stringify(p)); window.bitikResume(); });
  await page.waitForTimeout(200);
  assert.equal(await page.locator('#recent .rrow', { hasText: 'Ijara.pdf' }).locator('.rm').textContent(), 'PDF · 7 / 12-betda qolgansiz');
  await page.context().close();
});

test('favourites: a shelf only when there are some; more than 4: "Hammasi · N" wraps the same covers into a grid and back', { timeout: 60000 }, async () => {
  let page = await open({ fav: 0 });
  assert.equal(await visible(page, '#favSec'), false, 'an empty favourites section is shown');
  await page.context().close();

  page = await open({ fav: 4 });
  assert.equal(await page.locator('#favList .cov').count(), 4);
  assert.equal(await visible(page, '#favMore'), false, '"Hammasi" with only 4 favourites');
  await page.context().close();

  page = await open({ fav: 6 });
  const covers = () => page.$$eval('#favList .cov-n', x => x.map(e => e.textContent));
  const rows = () => page.$$eval('#favList>li', ls => new Set(ls.map(l => Math.round(l.getBoundingClientRect().top))).size);
  assert.deepEqual(await covers(), ['Tanlangan 1', 'Tanlangan 2', 'Tanlangan 3', 'Tanlangan 4', 'Tanlangan 5', 'Tanlangan 6']);
  assert.equal(await rows(), 1, 'the strip is not one row');
  const more = page.locator('#favMore');
  assert.equal(await more.textContent(), 'Hammasi · 6');
  assert.equal(await more.getAttribute('aria-expanded'), 'false');
  await more.click();
  assert.equal((await covers()).length, 6);
  assert.ok(await rows() >= 2, 'the covers did not wrap into a grid');
  assert.equal(await page.$eval('#favList', u => u.scrollWidth <= u.clientWidth), true, 'the grid still scrolls sideways');
  assert.equal(await more.textContent(), 'Kamroq körsatiş');
  assert.equal(await more.getAttribute('aria-expanded'), 'true');
  await page.evaluate(() => I18N.setLang('en'));
  assert.equal(await more.textContent(), 'Show fewer', 'the toggle did not follow the language');
  await more.click();
  assert.equal(await rows(), 1);
  assert.equal(await more.textContent(), 'All · 6');
  await page.context().close();
});

test('the hold sheet of a recent row adds the file to favourites through the phone (a cover and a star appear), and takes it out again', { timeout: 60000 }, async () => {
  const page = await open();
  const row = page.locator('#recent .rrow', { hasText: 'Surat.jpg' });
  assert.equal(await row.locator('.rs').count(), 0);
  await row.locator('.rmain').dispatchEvent('contextmenu');
  await page.locator('.act-sheet button', { hasText: 'Tanlanganlarga qöşiş' }).click();
  // it asks what to call the favourite, the file's name filled in: one tap keeps it
  assert.equal(await page.inputValue('#fnIn'), 'Surat');
  await page.click('.vdlg [data-a="ok"]');
  await page.waitForTimeout(300);
  assert.deepEqual((await calls(page, 'openUri')).map(c => c[0]), [U(3)]);
  assert.deepEqual((await calls(page, 'favAdd')).map(c => c[0]), ['tk/3']);
  assert.deepEqual(await page.$$eval('#favList .cov-n', x => x.map(e => e.textContent)), ['Surat']);
  assert.equal(await row.locator('.rs').count(), 1, 'no star on the row of a favourite');
  assert.equal(await row.locator('.rs').getAttribute('aria-label'), 'Tanlangan');
  assert.match(await row.locator('.rmain').getAttribute('aria-describedby'), /rr\d+/, 'the star and time do not describe the row');
  await row.locator('.rmain').dispatchEvent('contextmenu');
  await page.locator('.act-sheet button', { hasText: 'Tanlanganlardan olib taşlaş' }).click();
  await page.waitForTimeout(700);
  assert.equal(await visible(page, '#favSec'), false);
  assert.equal(await row.locator('.rs').count(), 0);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a touch hold opens the sheet once and does not open the file', { timeout: 60000 }, async () => {
  const page = await open({ page: { touch: true } });
  const b = await page.locator('#recent .rmain').first().boundingBox();
  const cdp = await page.context().newCDPSession(page);
  const pt = [{ x: b.x + 60, y: b.y + b.height / 2, id: 1 }];
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: pt });
  await page.waitForTimeout(900);
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
  await page.waitForTimeout(300);
  assert.equal(await page.locator('.act-sheet').count(), 1);
  assert.equal(await visible(page, '#viewer'), false);
  assert.deepEqual(await calls(page, 'openUri'), [], 'the hold also opened the file');
  assert.ok((await calls(page, 'haptic')).length >= 1, 'no haptic tick');
  // Back closes it; a plain tap still opens the file
  assert.equal(await page.evaluate(() => window.bitikBack()), true);
  assert.equal(await page.locator('.act-sheet').count(), 0);
  await page.locator('#recent .rmain').first().tap();
  await page.waitForTimeout(300);
  assert.deepEqual((await calls(page, 'openUri')).map(c => c[0]), [U(1)]);
  await page.context().close();
});

test('first run: the welcome with three file tiles, no search, the same floating buttons', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: BRIDGE });
  assert.ok(await visible(page, '#hFirst'));
  assert.match(await page.textContent('#hFirst h2'), /Birinçi faylni oçing/);
  assert.equal(await page.locator('#hFirst .h-tiles b').count(), 3);
  assert.equal(await visible(page, '#hSearch'), false, 'nothing to search yet');
  assert.ok(await visible(page, '#setBtn'));
  assert.ok(await visible(page, '#openBtn') && await visible(page, '#newBtn'));
  assert.equal(await visible(page, '#favSec'), false);
  assert.equal(await page.locator('#recent .rrow').count(), 0);
  // the floating buttons sit at the bottom right, big enough; the new-document button is an icon with a name
  const fab = await page.evaluate(() => { const o = document.querySelector('#openBtn').getBoundingClientRect(), n = document.querySelector('#newBtn').getBoundingClientRect(); return { bottom: Math.round(o.bottom), right: Math.round(o.right), h: o.height, nh: n.height, nw: n.width }; });
  assert.deepEqual(fab, { bottom: 840, right: 404, h: 52, nh: 52, nw: 52 });
  assert.equal(await page.getAttribute('#newBtn', 'aria-label'), 'Yangi hujjat yoziş');
  await page.evaluate(() => I18N.setLang('ru'));
  assert.match(await page.textContent('#hFirst'), /Откройте первый файл/);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('search: always there; filters favourites and recent files by name as you type; no result; clear; Escape and Back clear it', { timeout: 60000 }, async () => {
  const page = await open({ extra: `localStorage.setItem('bitik.fav.v1', JSON.stringify([{ id: 'a', uri: 'content://uz.bitik.muharrir.fav/a', name: 'Yillik hisobot.pdf', size: 1, t: 0 }, { id: 'b', uri: 'content://uz.bitik.muharrir.fav/b', name: 'Pasport.jpg', size: 1, t: 0 }]));` });
  assert.ok(await visible(page, '#hq'), 'the search field is not there');
  await page.click('#hq');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'hq', 'the field is not focused');
  assert.equal(await visible(page, '#hFab'), false, 'the floating buttons stay over the keyboard');
  assert.equal(await visible(page, '#hqClear'), false, 'a clear button with nothing to clear');
  await page.keyboard.type('HISOB');
  assert.deepEqual(await page.$$eval('#favList .rn', x => x.map(e => e.textContent)), ['Yillik hisobot.pdf'], 'favourites are not filtered (as rows)');
  assert.deepEqual(await groups(page), [['Keça', ['Hisobot.xlsx']]]);
  assert.equal(await visible(page, '#hNone'), false);
  assert.ok(await visible(page, '#hqClear'));
  await page.keyboard.type('zzz');
  assert.ok(await visible(page, '#hNone'), 'no "nothing found"');
  assert.equal(await visible(page, '#favSec'), false);
  await page.click('#hqClear');
  assert.equal(await page.inputValue('#hq'), '');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'hq', 'X should keep the field for typing');
  assert.equal(await page.locator('#recent .rrow').count(), 7);
  await page.keyboard.type('pdf');
  await page.keyboard.press('Escape');
  assert.equal(await page.inputValue('#hq'), '');
  assert.notEqual(await page.evaluate(() => document.activeElement.id), 'hq', 'Escape did not let the keyboard go');
  assert.equal(await page.locator('#recent .rrow').count(), 7, 'the filter stayed after Escape');
  assert.ok(await visible(page, '#hFab'));
  assert.ok(await page.locator('#favList .cov').count() === 2, 'the shelf did not come back');
  // Enter lets the keyboard go and keeps the results; Back clears them, then Back leaves the app
  await page.click('#hq');
  await page.keyboard.type('ijara');
  await page.keyboard.press('Enter');
  assert.notEqual(await page.evaluate(() => document.activeElement.id), 'hq');
  assert.deepEqual(await groups(page), [['Bugun', ['Ijara.pdf']]]);
  assert.equal(await visible(page, '#hFab'), false, 'the buttons came back over the results');
  assert.equal(await page.evaluate(() => window.bitikBack()), true);
  assert.equal(await page.inputValue('#hq'), '');
  assert.equal(await page.locator('#recent .rrow').count(), 7);
  assert.equal(await page.evaluate(() => window.bitikBack()), false, 'Back on the home page should leave the app');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('settings: opens from the header, Back (button, system, Escape) returns to the home page where it was', { timeout: 60000 }, async () => {
  const page = await open({ page: {} });
  await page.setViewportSize({ width: 360, height: 500 });
  await page.$eval('#hMain', m => { m.scrollTop = 150; });
  await page.click('#setBtn');
  assert.ok(await visible(page, '#settings'));
  assert.equal(await visible(page, '#homePane'), false);
  assert.equal(await page.evaluate(() => document.activeElement.id), 'setTitle');
  assert.equal(await page.evaluate(() => window.bitikBack()), true);
  assert.equal(await visible(page, '#settings'), false);
  assert.equal(await page.$eval('#hMain', m => m.scrollTop), 150, 'the list did not keep its place');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'setBtn');
  await page.click('#setBtn'); await page.click('#setBack');
  assert.ok(await visible(page, '#homePane'));
  await page.click('#setBtn'); await page.keyboard.press('Escape');
  assert.ok(await visible(page, '#homePane'));
  // the licences page returns to Settings, not to the shelf
  await page.click('#setBtn'); await page.click('#licRow');
  await page.waitForURL(/licenses\.html/);
  await page.evaluate(() => window.bitikBack());
  await page.waitForURL(/index\.html/); await page.waitForTimeout(400);
  assert.ok(await visible(page, '#settings'), 'came back to the shelf instead of Settings');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'licRow');
  await page.evaluate(() => window.bitikBack());
  await page.reload(); await page.waitForTimeout(400);
  assert.ok(await visible(page, '#homePane'), 'a later start opened Settings again');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('theme: the choice is applied to <html>, kept, announced, and the bars follow; it is there before the first paint', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: BRIDGE });
  await page.emulateMedia({ colorScheme: 'light' });
  await page.click('#setBtn');
  const state = () => page.evaluate(() => ({ attr: document.documentElement.getAttribute('data-theme'), key: localStorage.getItem('bitik.theme'), bg: getComputedStyle(document.body).backgroundColor, pressed: [...document.querySelectorAll('[data-theme-opt]')].filter(b => b.getAttribute('aria-pressed') === 'true').map(b => b.dataset.themeOpt) }));
  assert.deepEqual(await state(), { attr: null, key: null, bg: 'rgb(228, 232, 230)', pressed: ['system'] });
  await page.click('[data-theme-opt="dark"]');
  assert.deepEqual(await state(), { attr: 'dark', key: 'dark', bg: 'rgb(17, 24, 22)', pressed: ['dark'] });
  assert.deepEqual((await calls(page, 'setBars')).pop(), ['#111816', '#111816'], 'the bars did not follow');
  assert.deepEqual((await calls(page, 'setTheme')).pop(), ['dark']);
  assert.deepEqual(await page.evaluate(() => window.__events.filter(e => e[0] === 'bitik:theme').map(e => e[1])), [{ theme: 'dark', dark: true }]);
  // the light choice wins over a dark phone; "System" follows the phone again
  await page.emulateMedia({ colorScheme: 'dark' });
  await page.click('[data-theme-opt="light"]');
  assert.deepEqual(await state(), { attr: 'light', key: 'light', bg: 'rgb(228, 232, 230)', pressed: ['light'] });
  assert.deepEqual((await calls(page, 'setBars')).pop(), ['#E4E8E6', '#E4E8E6']);
  await page.click('[data-theme-opt="system"]');
  assert.deepEqual(await state(), { attr: null, key: 'system', bg: 'rgb(17, 24, 22)', pressed: ['system'] });
  assert.equal(await page.evaluate(() => window.BitikTheme.isDark()), true);
  // kept: the next start has it on <html> before the body exists (no flash of the other theme)
  await page.click('[data-theme-opt="dark"]');
  await page.emulateMedia({ colorScheme: 'light' });
  await page.addInitScript(() => { new MutationObserver((ms, o) => { if (document.body) { window.__atBody = document.documentElement.getAttribute('data-theme'); o.disconnect(); } }).observe(document, { childList: true, subtree: true }); });
  await page.reload(); await page.waitForTimeout(300);
  assert.equal(await page.evaluate(() => window.__atBody), 'dark', 'the theme came after the page started to draw');
  assert.equal(await page.evaluate(() => getComputedStyle(document.body).backgroundColor), 'rgb(17, 24, 22)');
  assert.deepEqual((await calls(page, 'setTheme'))[0], ['dark'], 'the phone was not told at start');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('theme: the editor and the licences page follow the choice', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'editor.html', { seed: BRIDGE + `if (!localStorage.getItem('seeded')) { localStorage.setItem('seeded', '1'); localStorage.setItem('bitik.theme', 'dark'); localStorage.setItem('bitik.awake', '1'); }` });
  await page.emulateMedia({ colorScheme: 'light' });
  assert.equal(await page.evaluate(() => document.documentElement.dataset.theme), 'dark');
  assert.equal(await page.evaluate(() => getComputedStyle(document.body).backgroundColor), 'rgb(17, 24, 22)');
  assert.deepEqual((await calls(page, 'setBars'))[0], ['#19211F', '#19211F'], 'the editor\'s bars are not dark');
  assert.deepEqual(await calls(page, 'setKeepAwake'), [[true]], 'the editor did not keep the screen on');
  await page.evaluate(() => BitikTheme.set('light'));
  assert.equal(await page.evaluate(() => getComputedStyle(document.body).backgroundColor), 'rgb(228, 232, 230)');
  assert.deepEqual((await calls(page, 'setBars')).pop(), ['#F8F9F8', '#F8F9F8']);
  await page.goto(app.BASE + 'licenses.html'); await page.waitForTimeout(300);
  assert.equal(await page.evaluate(() => getComputedStyle(document.body).backgroundColor), 'rgb(228, 232, 230)');
  await page.evaluate(() => localStorage.setItem('bitik.theme', 'dark')); await page.reload(); await page.waitForTimeout(300);
  assert.equal(await page.evaluate(() => getComputedStyle(document.body).backgroundColor), 'rgb(17, 24, 22)');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('night reading and keep-awake switches: stored, announced, read again; the screen is kept on only while a document is open', { timeout: 90000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: BRIDGE });
  await page.click('#setBtn');
  const sw = id => page.getAttribute(id, 'aria-checked');
  assert.deepEqual([await sw('#nightSw'), await sw('#awakeSw')], ['false', 'false']);
  assert.equal(await page.getAttribute('#nightSw', 'role'), 'switch');
  await page.click('#nightSw');
  assert.equal(await sw('#nightSw'), 'true');
  assert.equal(await page.evaluate(() => localStorage.getItem('bitik.night')), '1');
  await page.keyboard.press('Space');          // the switch has the focus: the keyboard toggles it too
  assert.equal(await page.evaluate(() => localStorage.getItem('bitik.night')), '0');
  assert.deepEqual(await page.evaluate(() => window.__events.filter(e => e[0] === 'bitik:night').map(e => e[1])), [{ on: true }, { on: false }]);
  // the viewer switches it from its menu: Settings show it
  await page.evaluate(() => { localStorage.setItem('bitik.night', '1'); document.dispatchEvent(new CustomEvent('bitik:night', { detail: { on: true } })); });
  assert.equal(await sw('#nightSw'), 'true');
  await page.evaluate(() => window.bitikBack());
  await page.evaluate(() => localStorage.setItem('bitik.night', '0'));          // changed with no event: read when Settings open
  await page.click('#setBtn');
  assert.equal(await sw('#nightSw'), 'false');

  assert.deepEqual(await calls(page, 'setKeepAwake'), [[false]], 'the start should let the screen sleep (back from the editor)');
  await page.click('#awakeSw');
  assert.equal(await page.evaluate(() => localStorage.getItem('bitik.awake')), '1');
  assert.deepEqual(await calls(page, 'setKeepAwake'), [[false]], 'kept on with no document open');
  await page.evaluate(() => window.bitikBack());
  await app.openFile(page, 'qidiruv.txt', 1500);
  assert.deepEqual((await calls(page, 'setKeepAwake')).pop(), [true], 'not kept on while the document is open');
  await page.evaluate(() => window.bitikBack());
  assert.deepEqual((await calls(page, 'setKeepAwake')).pop(), [false], 'not let go when the viewer closed');
  // switched off: a document no longer keeps it on
  await page.click('#setBtn'); await page.click('#awakeSw'); await page.evaluate(() => window.bitikBack());
  const n = (await calls(page, 'setKeepAwake')).length;
  await app.openFile(page, 'qidiruv.txt', 1500);
  assert.equal((await calls(page, 'setKeepAwake')).length, n, 'asked to keep the screen on although the switch is off');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('settings: the language row opens the picker; the whole home page and Settings follow the language', { timeout: 90000 }, async () => {
  const page = await open({ fav: 5 });
  await page.click('#setBtn');
  assert.equal(await page.textContent('#langVal'), 'Özbekça');
  await page.click('#langRow');
  assert.equal(await page.locator('.bk-langmenu button').count(), 5);
  assert.equal(await page.evaluate(() => window.bitikBack()), true, 'Back did not close the menu');
  assert.equal(await page.locator('.bk-langmenu').count(), 0);
  assert.ok(await visible(page, '#settings'), 'Back closed Settings together with the menu');
  await page.click('#langRow');
  await page.locator('.bk-langmenu button', { hasText: 'English' }).click();
  assert.deepEqual((await calls(page, 'storeSet')).pop(), ['bitik.lang', 'uz', 'en']);
  assert.equal(await page.textContent('#langVal'), 'English');
  const set = await page.innerText('#settings');
  for (const w of ['Settings', 'App language', 'Appearance', 'System', 'Light', 'Dark', 'Night reading', 'Keep the screen on', 'File previews', 'Small pictures of favourites and photos', 'About the app', 'Privacy policy', 'Licenses', 'Diagnostics', 'never goes online']) assert.ok(set.includes(w), 'missing "' + w + '"');
  await page.evaluate(() => window.bitikBack());
  const home = await page.innerText('#homePane');
  for (const w of ['Favourites', 'Today', 'Yesterday', 'Stopped at page 7', '42% read', 'Picture · 2,1 MB', 'Open a file', 'All · 5']) assert.ok(home.includes(w), 'missing "' + w + '" in\n' + home);
  assert.equal(await page.getAttribute('#setBtn', 'aria-label'), 'Settings');
  assert.equal(await page.getAttribute('#newBtn', 'aria-label'), 'Write a new document');
  assert.equal(await page.getAttribute('#hq', 'placeholder'), 'Search by file name');
  assert.equal(await page.getAttribute('#hq', 'aria-label'), 'Search by file name');
  await page.click('#hq');
  await page.keyboard.type('zz');
  assert.match(await page.innerText('#hNone'), /Nothing found/);
  await page.keyboard.press('Escape');
  await page.locator('#recent .rmain').first().dispatchEvent('contextmenu');
  assert.match(await page.innerText('.act-sheet'), /Add to favourites[\s\S]*Remove from the list[\s\S]*Cancel/);
  await page.keyboard.press('Escape');
  // and back: the Uzbek source comes back exactly
  await page.evaluate(() => I18N.setLang('ru'));
  assert.match(await page.innerText('#homePane'), /Сегодня[\s\S]*Вчера/);
  await page.evaluate(() => I18N.setLang('uz'));
  const uz = await page.innerText('#homePane');
  for (const w of ['Tanlanganlar', 'Bugun', 'Keça', 'Fayl oçiş', 'Hammasi · 5']) assert.ok(uz.includes(w), 'missing "' + w + '"');
  assert.equal(await page.getAttribute('#newBtn', 'aria-label'), 'Yangi hujjat yoziş');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('layout: 360 px, long names, 0 / 1 / 60 recent files, light and dark, large text: nothing sticks out, the buttons stay in reach', { timeout: 120000 }, async () => {
  const long = 'Juda uzun nomli fayl — 2026-yil yanvar oyi uçun buxgalteriya hisoboti va soliq deklaratsiyasi (yakuniy nusxa).docx';
  for (const [count, scheme, zoom] of [[0, 'light', 1], [1, 'dark', 1], [60, 'light', 1], [60, 'dark', 1.3]]) {
    const page = await app.open(browser, 'index.html', { seed: BRIDGE + `if (!localStorage.getItem('seeded')) { localStorage.setItem('seeded', '1'); const now = Date.now();
      localStorage.setItem('bitik.recent.v1', JSON.stringify(Array.from({ length: ${count} }, (_, i) => ({ uri: 'content://x/' + i, name: i % 3 ? 'Fayl ' + i + '.pdf' : ${JSON.stringify(long)}, size: 1000 * i, t: now - i * 0.4 * 864e5 }))));
      localStorage.setItem('bitik.fav.v1', JSON.stringify(${count} ? [{ id: 'a', uri: 'content://f/a', name: ${JSON.stringify(long)}, size: 1, t: 0 }] : [])); }` });
    await page.setViewportSize({ width: 360, height: 740 }); await page.emulateMedia({ colorScheme: scheme });
    if (zoom !== 1) await page.evaluate(z => { document.body.style.zoom = z; }, zoom);
    for (const lang of ['uz', 'ru', 'kaa']) {
      await page.evaluate(l => I18N.setLang(l), lang);
      const r = await page.evaluate(() => {
        const W = document.documentElement.clientWidth, out = [];
        // the favourites strip scrolls sideways inside itself: its covers may sit past the edge, the strip may not
        for (const el of document.querySelectorAll('#homePane *')) { if (!el.offsetParent || el.closest('.vh') || el.closest('#favList>li')) continue; const b = el.getBoundingClientRect(); if (b.width && (b.right > W + 1 || b.left < -1)) out.push(el.className || el.tagName); }          // CSS zoom: rects are on screen
        const fab = document.querySelector('#openBtn').getBoundingClientRect(), main = document.querySelector('#hMain');
        return { out: out.slice(0, 5), stored: JSON.parse(localStorage.getItem('bitik.recent.v1')).length, rows: document.querySelectorAll('#recent .rrow').length, fabBottom: Math.round(fab.bottom), pageScroll: document.documentElement.scrollWidth > W || main.scrollWidth > main.clientWidth,
          wraps: [...document.querySelectorAll('.rn,.rm,.rr,#openBtn')].filter(e => e.scrollHeight > e.clientHeight + 2 || e.getClientRects().length > 1).length, names: [...document.querySelectorAll('.cov-n')].filter(e => e.scrollHeight > e.clientHeight + 2 && getComputedStyle(e).webkitLineClamp !== '2').length, scrolls: main.scrollHeight > main.clientHeight };
      });
      const what = `${count} files, ${scheme}, zoom ${zoom}, ${lang}`;
      assert.deepEqual(r.out, [], what + ': sticks out');
      assert.equal(r.wraps, 0, what + ': a name, meta line, time or button wraps');
      assert.equal(r.names, 0, what + ': a cover name runs past its two lines');
      assert.equal(r.pageScroll, false, what + ': the page scrolls sideways');
      assert.ok(Math.abs(r.fabBottom - (740 - 20 * zoom)) <= 1, what + ': the floating buttons are not at the bottom: ' + r.fabBottom);
      if (count === 60) { assert.equal(r.rows, 40, 'the list keeps 40'); assert.ok(r.scrolls, 'the list does not scroll'); }
      if (process.env.BITIK_SHOTS) await page.screenshot({ path: `${process.env.BITIK_SHOTS}/home-${count}-${scheme}-${zoom}-${lang}.png` });
    }
    assert.deepEqual(page.errors, []);
    await page.context().close();
  }
});
