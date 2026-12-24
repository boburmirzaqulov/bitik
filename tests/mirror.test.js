'use strict';
/* The native copy of localStorage (web/mirror.js): the lists and settings the pages store arrive on the Android side
   unchanged, at once or by the next page start at the latest, and nothing else does; and the pages behave the same when that side fails or is not there.
   The Android side is a model here (tests/lib/native.js); the real one is tested in core/data/src/test and on the
   emulator (tests/device/smoke.test.js). */
const test = require('node:test');
const assert = require('node:assert/strict');
const app = require('./lib/app');
const { openNative, COPIED } = require('./lib/native');

let browser;
test.before(async () => { app.requireBuild(); browser = await app.launch(); });
test.after(async () => { await browser.close(); });

const T = { timeout: 120000 };
const FAV = 'bitik.fav.v1', RECENT = 'bitik.recent.v1', POS = 'bitik.pos.v1';
const stored = page => page.evaluate(() => Object.fromEntries(Object.keys(localStorage).filter(k => k.startsWith('bitik.')).sort().map(k => [k, localStorage.getItem(k)])));
const copied = n => Object.fromEntries([...n.mirror.data].sort((a, b) => a[0] < b[0] ? -1 : 1));
const wanted = s => Object.fromEntries(Object.entries(s).filter(([k]) => COPIED.includes(k)));
/** The copy holds exactly what the page stored under the keys that are copied; `keys` must be among it, so that the comparison cannot be of nothing. */
async function same(n, keys, what = '') {
  await n.page.waitForTimeout(50);
  const s = wanted(await stored(n.page));
  for (const k of keys) assert.ok(k in s, `${what}: the page itself has no ${k}: ${Object.keys(s)}`);
  assert.deepEqual(copied(n), s, what);
  return s;
}
const kinds = n => n.mirror.calls.map(c => c[0]);
const home = async page => { while (await page.evaluate(() => !document.querySelector('#viewer').hidden)) { await page.evaluate(() => window.bitikBack()); await page.waitForTimeout(250); } };
const syncLine = async page => {
  if (await page.isHidden('#settings')) await page.click('#setBtn');
  await page.click('#diagBtn');
  await page.waitForSelector('[data-sync]:not([hidden])', { timeout: 12000 });
  const s = await page.textContent('[data-sync]');
  return s;
};
const hold = async (page, sel) => { await page.locator(sel).first().dispatchEvent('contextmenu'); await page.waitForSelector('.act-sheet'); };

/* what a user of the version before this one has on the phone; written before the page's scripts run, once */
const OLD = {
  [RECENT]: [{ uri: 'content://docs/1', name: 'Hisobot.pdf', mime: 'application/pdf', size: 100, t: 1766500000000 }, { uri: 'content://docs/2', name: 'rasm.jpg', mime: 'image/jpeg', size: 7, t: 1766400000000 }],
  [FAV]: [{ id: 'f1', uri: 'content://docs/1', src: 'content://docs/1', name: 'Hisobot.pdf', mime: 'application/pdf', size: 100, t: 1766500000001, copied: false, title: 'Yillik «hisobot» 😀' }],
  [POS]: { 'Hisobot.pdf|100': { t: 1766500000002, y: 0.5, x: 0, z: 1, p: 3, f: 0.25, n: 9 } }
};
const seed = (data, extra = {}) => `if (!localStorage.getItem('bitik.seeded')) { ${Object.entries({ ...data, ...extra }).map(([k, v]) => `localStorage.setItem(${JSON.stringify(k)}, ${JSON.stringify(typeof v === 'string' ? v : JSON.stringify(v))});`).join(' ')} localStorage.setItem('bitik.seeded', '1'); }`;

test('first start with data from before: all of it is sent at once, and Diagnostika says the copy is in step', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD, { 'bitik.theme': 'dark', 'boshqa.kalit': 'x' }) });
  assert.equal(n.mirror.calls[0][0], 'snapshot', 'the snapshot comes before any other call');
  assert.equal(n.mirror.calls[0].length, 2);
  const first = JSON.parse(n.mirror.calls[0][1]);
  assert.deepEqual(JSON.parse(first[FAV]), OLD[FAV]); assert.deepEqual(JSON.parse(first[RECENT]), OLD[RECENT]); assert.deepEqual(JSON.parse(first[POS]), OLD[POS]);
  assert.ok(!('boshqa.kalit' in first), 'only the app\'s own keys');
  const s = await same(n, [RECENT, FAV, POS, 'bitik.theme', 'bitik.lang']);
  const others = Object.keys(s).length - 3;
  assert.equal(await syncLine(n.page), `Maʼlumotlar nusxasi mos: tanlanganlar 1, sönggi fayllar 2, öqiş joylari 1, boşqalar ${others}`);
  assert.deepEqual(n.page.errors, []);
  await n.page.context().close();
});

test('adding, renaming, removing and restoring a favourite; opening files; the reading position', T, async () => {
  const n = await openNative(browser, { viewport: { width: 360, height: 740 } }), p = n.page;
  const key = await n.open('qidiruv.pdf', { uri: 'content://docs/pdf' });
  assert.equal(JSON.parse((await same(n, [RECENT], 'a file was opened'))[RECENT])[0].name, 'qidiruv.pdf');
  await p.waitForTimeout(800);
  await p.evaluate(() => { document.querySelector('#vbody').scrollTop = 900; }); await p.waitForTimeout(700);
  assert.ok(JSON.parse((await same(n, [POS], 'scrolled'))[POS])[key].y > 0);
  await p.click('#moreBtn'); await p.click('.vs-row[data-row="fav"]'); await p.waitForSelector('.vdlg');
  await p.fill('#fnIn', 'Ijara şartnomasi'); await p.click('.vdlg [data-a="ok"]'); await p.waitForTimeout(400);
  assert.equal(JSON.parse((await same(n, [FAV], 'starred'))[FAV])[0].title, 'Ijara şartnomasi');
  await home(p);
  await hold(p, '#favList .fav-it'); await p.click('.act-sheet [data-a="ren"]'); await p.waitForSelector('.vdlg');
  await p.fill('#fnIn', 'Yangi nom'); await p.click('.vdlg [data-a="ok"]'); await p.waitForTimeout(400);
  assert.equal(JSON.parse((await same(n, [FAV], 'renamed'))[FAV])[0].title, 'Yangi nom');
  await n.open('qidiruv.txt', { uri: 'content://docs/txt' });
  assert.deepEqual(JSON.parse((await same(n, [RECENT], 'a second file'))[RECENT]).map(r => r.name), ['qidiruv.txt', 'qidiruv.pdf']);
  await home(p);
  await hold(p, '#favList .fav-it'); await p.click('.act-sheet [data-a="unfav"]'); await p.waitForTimeout(500);
  assert.equal((await same(n, [FAV], 'removed'))[FAV], '[]');
  await p.click('.toast button'); await p.waitForTimeout(300);
  assert.equal(JSON.parse((await same(n, [FAV], 'undone'))[FAV])[0].title, 'Yangi nom');
  await hold(p, '#recent .rmain'); await p.click('.act-sheet [data-a="del"]'); await p.waitForTimeout(900);
  assert.equal(JSON.parse((await same(n, [RECENT], 'taken off the list'))[RECENT]).length, 1);
  assert.equal(kinds(n).filter(k => k === 'snapshot').length, 1, 'one page start, one snapshot: the rest came key by key');
  assert.match(await syncLine(p), /^Maʼlumotlar nusxasi mos: tanlanganlar 1, sönggi fayllar 1, öqiş joylari 1, /);
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('settings: every switch, the theme and the language', T, async () => {
  const n = await openNative(browser), p = n.page;
  await p.click('#setBtn');
  const seen = [];
  for (const [act, key, want] of [['#nightSw', 'bitik.night', '1'], ['#awakeSw', 'bitik.awake', '1'], ['#thumbSw', 'bitik.thumbs', '0'], ['[data-theme-opt="dark"]', 'bitik.theme', 'dark'], ['#nightSw', 'bitik.night', '0']]) {
    await p.click(act);
    assert.equal((await same(n, [key], key))[key], want);
    seen.push(key);
  }
  await p.evaluate(() => I18N.setLang('ru'));
  assert.equal((await same(n, seen, 'language'))['bitik.lang'], 'ru');
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('removing a key and clearing everything; sessionStorage and foreign keys stay out; writes behave as before', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD) }), p = n.page;
  const r = await p.evaluate(() => {
    const out = [];
    localStorage.setItem('bitik.readsize', 115); out.push(localStorage.getItem('bitik.readsize'));          // coerced to a string, as ever
    localStorage.setItem('boshqa', 'x'); sessionStorage.setItem('bitik.theme', 'dark'); sessionStorage.removeItem('bitik.theme'); localStorage.setItem('bitik.yangi', 'x');
    out.push(localStorage.setItem('bitik.read', 'z'), localStorage.removeItem('bitik.read'), Storage.prototype.setItem.length);
    for (const bad of [() => localStorage.setItem('bitik.awake'), () => Storage.prototype.setItem.call({}, 'bitik.awake', '1'), () => localStorage.setItem('bitik.night', 'x'.repeat(6e6))]) { try { bad(); out.push('no error'); } catch (e) { out.push(e.name); } }
    return out;
  });
  assert.deepEqual(r, ['115', undefined, undefined, 2, 'TypeError', 'TypeError', 'QuotaExceededError']);
  const s = await same(n, [FAV, 'bitik.readsize']);
  assert.ok(!('bitik.read' in s) && !('bitik.night' in s) && !('bitik.awake' in s));
  assert.ok(!n.mirror.calls.some(c => /boshqa|bitik\.(theme|yangi|night|awake)/.test(c[1])), 'a call for a key that is none of the copy\'s business');
  assert.deepEqual(n.mirror.calls.filter(c => c[1] === 'bitik.read').map(c => c[0]), ['set', 'remove']);
  await p.evaluate(() => { localStorage.clear(); sessionStorage.setItem('bitik.theme', 'x'); sessionStorage.clear(); });
  await p.waitForTimeout(50);
  assert.deepEqual(copied(n), {}); assert.deepEqual(await stored(p), {});
  assert.deepEqual(n.mirror.calls.at(-1), ['snapshot', '{}']);
  await p.context().close();
});

test('what was lost on the way is noticed in Diagnostika, and the next page start mends it', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD) }), p = n.page;
  n.mirror.drop = () => true;                                            // the process dies before the queue is worked off
  await p.evaluate(f => { const l = JSON.parse(localStorage.getItem(f)); l[0].title = 'boşqa'; l.push({ ...l[0], id: 'f2' }); localStorage.setItem(f, JSON.stringify(l)); localStorage.setItem('bitik.night', '1'); }, FAV);
  n.mirror.failures = 3;
  const line = await syncLine(p);
  assert.match(line, /^Maʼlumotlar nusxasi farq qiladi \(2\): tanlanganlar 1 \/ 2, sönggi fayllar 2 \/ 2, öqiş joylari 1 \/ 1, boşqalar (\d+) \/ (\d+); xatolar 3$/);
  assert.ok(!/Hisobot|content:/.test(line), 'counts only');
  await p.click('[data-a="close"]');
  // the same number of records with another content is a difference too
  n.mirror.drop = () => false;
  await p.evaluate(() => localStorage.setItem('bitik.night', '1'));
  n.mirror.data.set(FAV, JSON.stringify([{ id: 'a' }, { id: 'b' }]));
  assert.match(await syncLine(p), /farq qiladi \(1\): tanlanganlar 2 \/ 2/);
  n.mirror.data.set('bitik.fullHint', '1');                              // a removal that was lost
  await p.reload(); await p.waitForTimeout(500);
  await same(n, [FAV, 'bitik.night']);
  assert.match(await syncLine(p), /^Maʼlumotlar nusxasi mos: tanlanganlar 2,/);
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('a bridge that throws: the app works as before, and the journal hears of it once, without any content', T, async () => {
  const THROWS = `for (const m of ['mirrorSnapshot', 'mirrorSet', 'mirrorRemove', 'mirrorState']) Object.defineProperty(window.BitikAndroid, m, { value: () => { throw new Error('Java exception about Hisobot.pdf'); } });`;
  const n = await openNative(browser, { seed: THROWS + seed(OLD) }), p = n.page;
  assert.equal(n.mirror.calls.length, 0, 'the stand-in did not throw: this test would prove nothing');
  assert.equal(await p.textContent('#favList .cov-n'), 'Yillik «hisobot» 😀');
  assert.equal(await p.locator('#recent .rrow').count(), 2);
  await p.click('#setBtn'); await p.click('#nightSw'); await p.click('#awakeSw');
  assert.equal(await p.getAttribute('#nightSw', 'aria-checked'), 'true');
  assert.equal((await stored(p))['bitik.night'], '1');
  await p.click('#setBack');
  await n.open('qidiruv.txt', { uri: 'content://docs/txt' });
  assert.equal(JSON.parse((await stored(p))[RECENT])[0].name, 'qidiruv.txt');
  await home(p);
  await p.waitForTimeout(2500);                                          // the journal is itself stored: no endless loop of failing and recording
  const j = await p.evaluate(() => BitikErr.entries());
  const mine = j.filter(o => o.w === 'bridge.mirror');
  assert.equal(mine.length, 1, JSON.stringify(j));
  assert.deepEqual([mine[0].n, mine[0].e, mine[0].m], [2, 'Error', ''], 'once for each of the two page starts of openNative, and the kind of the error only');
  assert.equal(await syncLine(p), 'Maʼlumotlar nusxasini tekşirib bölmadi');
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('an Android side that never answers: Diagnostika opens at once and says so later', T, async () => {
  const n = await openNative(browser), p = n.page;
  n.mirror.silent = true;
  await p.click('#setBtn'); await p.click('#diagBtn');
  assert.ok(await p.isVisible('.diag-text')); assert.ok(await p.isHidden('[data-sync]'), 'nothing is said before it is known');
  await p.waitForSelector('[data-sync]:not([hidden])', { timeout: 12000 });
  assert.equal(await p.textContent('[data-sync]'), 'Maʼlumotlar nusxasini tekşirib bölmadi');
  await p.evaluate(() => { for (let i = 0; i < 40; i++) window.bitikCb('cb' + i, '{"stores":{}}'); });          // an answer after all: nobody waits for it any longer
  assert.equal(await p.textContent('[data-sync]'), 'Maʼlumotlar nusxasini tekşirib bölmadi');
  await p.context().close();
});

test('a plain browser: nothing is hooked, nothing is shown', T, async () => {
  const p = await app.open(browser, 'index.html', { seed: 'window.__set = Storage.prototype.setItem;' });
  assert.deepEqual(await p.evaluate(() => [typeof window.BitikMirror, Storage.prototype.setItem === window.__set, !!document.querySelector('script[src="mirror.js"]')]), ['undefined', true, true]);
  await p.click('#setBtn'); await p.click('#nightSw'); await p.click('#diagBtn');
  assert.equal((await stored(p))['bitik.night'], '1');
  assert.ok(await p.isHidden('[data-sync]'));
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('the editor page: it sends a snapshot of its own; its draft and the error journal never leave the page', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD) }), p = n.page;
  await p.goto(app.BASE + 'editor.html'); await p.waitForTimeout(700);
  assert.equal(kinds(n).filter(k => k === 'snapshot').length, 2, 'one for each page');
  const from = n.mirror.calls.length;
  await p.fill('#title', 'Mening xatim'); await p.waitForTimeout(600);
  await p.evaluate(() => { logErr('sinov', new Error('x')); BitikErr.entries(); window.bitikFlush(); I18N.setLang('ru'); });
  const s = await stored(p);
  assert.match(s['bitik.doc.v1'], /Mening xatim/); assert.match(s['bitik.errlog.v1'], /sinov/);          // both are there to be sent by mistake
  await same(n, [FAV, 'bitik.lang']);
  assert.deepEqual(n.mirror.calls.slice(from), [['set', 'bitik.lang', 'ru']]);
  await p.goto(app.BASE + 'index.html'); await p.waitForTimeout(500);
  assert.ok(!JSON.stringify(n.mirror.calls).includes('Mening xatim') && !JSON.stringify(n.mirror.calls).includes('sinov'));
  await p.evaluate(() => I18N.setLang('uz'));
  assert.match(await syncLine(p), /^Maʼlumotlar nusxasi mos: tanlanganlar 1, sönggi fayllar 2, öqiş joylari 1, boşqalar 1$/);
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('a value of more than 1 MB does not cross the bridge: it leaves the copy and counts as one failure', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD) }), p = n.page;
  const max = await p.evaluate(() => BitikMirror.max);
  await p.evaluate(([k, l]) => localStorage.setItem(k, JSON.stringify(['x'.repeat(l - 4)])), [FAV, max]);          // just short enough
  assert.equal((await same(n, [FAV]))[FAV].length, max);
  await p.evaluate(([k, l]) => { for (let i = 0; i < 3; i++) localStorage.setItem(k, JSON.stringify(['x'.repeat(l - 3 + i)])); }, [FAV, max]);
  await p.waitForTimeout(50);
  assert.ok(!n.mirror.data.has(FAV), 'an old text in the copy would be a wrong one');
  assert.ok(n.mirror.calls.every(c => c.every(a => a.length < max + 100)));
  assert.match(await syncLine(p), /farq qiladi \(1\): tanlanganlar 0 \/ 1, .*; xatolar 1$/);
  assert.deepEqual(await p.evaluate(() => BitikErr.entries().filter(o => o.w === 'bridge.mirror').map(o => [o.n, o.e, o.m])), [[1, 'RangeError', '']]);
  await p.click('[data-a="close"]');
  await p.evaluate(k => localStorage.setItem(k, '[]'), FAV);
  await same(n, [FAV]);
  assert.match(await syncLine(p), /^Maʼlumotlar nusxasi mos: tanlanganlar 0,/);
  await p.context().close();
});

test('Diagnostika: the line in every language, in the copied text, and tidy on a small phone', T, async () => {
  const n = await openNative(browser, { viewport: { width: 360, height: 740 }, seed: seed(OLD) + `Object.defineProperty(window.BitikAndroid, 'copy', { value: t => { window.__copied = t; } });` }), p = n.page;
  await syncLine(p);
  const lines = new Set();
  for (const [lang, want] of [['uz', /nusxasi mos: tanlanganlar 1, /], ['uzc', /^Маълумотлар нусхаси мос: танланганлар 1, /], ['kaa', /nusqası sáykes: saylanǵanlar 1, /], ['ru', /^Копия данных совпадает: избранное 1, /], ['en', /^The copy of your data is in step: favourites 1, recent files 2, reading positions 1, other \d+$/]]) {
    await p.evaluate(l => I18N.setLang(l), lang);
    const s = await p.textContent('[data-sync]');
    assert.match(s, want); lines.add(s);
    assert.ok(await p.evaluate(() => { const e = document.querySelector('[data-sync]').getBoundingClientRect(), b = document.querySelector('.diag-acts').getBoundingClientRect(); return e.left >= 0 && e.right <= innerWidth && b.bottom <= innerHeight; }), lang);
  }
  assert.equal(lines.size, 5);
  await p.click('[data-a="copy"]');
  const text = await p.evaluate(() => window.__copied);
  assert.ok(text.endsWith(await p.textContent('[data-sync]')) && text.startsWith(await p.textContent('.diag-text')));
  assert.ok(!/Hisobot|Yillik|content:/.test(text), 'a name in the text to hand over');
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

/* the same pairs as in core/data/src/test (FoldingAndDigestTest.kt): the two sides must agree on the fingerprint */
test('the fingerprint is the one the native side computes', T, async () => {
  const n = await openNative(browser);
  assert.deepEqual(await n.page.evaluate(() => ['', 'bitik', 'Özbekça 😀 \ud83d'].map(BitikMirror.digest)), ['811c9dc51b873593', 'b2c7c6506bd65e32', '4f753861773403cf']);
  await n.page.context().close();
});
