'use strict';
/* The lists and settings are kept by the Android side; the pages go on calling localStorage, and web/store.js answers. What must hold: nothing a user has is
   lost at the change, whatever is wrong with localStorage; a page never shows or writes back something old; and without that side, or with one that
   fails, the pages work as before. The Android side is a model here (tests/lib/native.js); the real one is tested in core/data/src/test
   and on the emulator (tests/device). */
const test = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');
const { openNative, KEYS, Store } = require('../lib/native');

let browser;
test.before(async () => { app.requireBuild(); browser = await app.launch(); });
test.after(async () => { await browser.close(); });

const T = { timeout: 120000 };
const FAV = 'bitik.fav.v1', RECENT = 'bitik.recent.v1', POS = 'bitik.pos.v1', MARKS = 'bitik.store';
/** What is in localStorage itself, past the hooks of the page. */
const raw = page => page.evaluate(() => { const f = document.createElement('iframe'); document.body.appendChild(f); const s = f.contentWindow.localStorage, o = {}; for (const k of Object.keys(s)) if (k.startsWith('bitik.')) o[k] = Object.getPrototypeOf(s).getItem.call(s, k); f.remove(); return o; });
/** The page, the store and the copy in localStorage hold the same. */
async function same(n, what = '') {
  await n.page.waitForTimeout(50);
  const seen = await n.page.evaluate(keys => Object.fromEntries(keys.map(k => [k, localStorage.getItem(k)])), KEYS), copy = await raw(n.page), marks = JSON.parse(copy[MARKS]);
  for (const k of KEYS) {
    assert.equal(seen[k], n.lib.text(k), `${what}: ${k} on the page`); assert.equal(copy[k] === undefined ? null : copy[k], n.lib.text(k), `${what}: ${k} in localStorage`);
    assert.equal(marks[k][0], n.lib.data.get(k).r, `${what}: the revision of ${k}`);
  }
  return seen;
}
const ops = n => n.lib.calls.map(c => c[0]);
const labels = page => page.locator('#favList .cov-n').allTextContents();
const recents = page => page.locator('#recent .rrow').count();
const home = async page => { while (await page.evaluate(() => !document.querySelector('#viewer').hidden)) { await page.evaluate(() => window.bitikBack()); await page.waitForTimeout(250); } };
const syncLine = async page => {
  if (await page.isHidden('#settings')) await page.click('#setBtn');
  await page.click('#diagBtn');
  await page.waitForSelector('[data-sync]:not([hidden])', { timeout: 12000 });
  return page.textContent('[data-sync]');
};
const hold = async (page, sel) => { await page.locator(sel).first().dispatchEvent('contextmenu'); await page.waitForSelector('.act-sheet'); };
const rename = async (page, name) => { await hold(page, '#favList .fav-it'); await page.click('.act-sheet [data-a="ren"]'); await page.waitForSelector('.vdlg'); await page.fill('#fnIn', name); await page.click('.vdlg [data-a="ok"]'); await page.waitForTimeout(400); };
const journal = (page, w) => page.evaluate(w => BitikErr.entries().filter(o => o.w === w).map(o => [o.n, o.e, o.m]), w);

/* what a user of the version before this one has on the phone; written before the page's scripts run, once */
const fav = (id, t, title) => ({ id: 'f' + id, uri: 'content://docs/' + id, src: 'content://docs/' + id, name: `Hisobot ${id}.pdf`, mime: 'application/pdf', size: 100, t, copied: false, ...(title ? { title } : {}) });
const OLD = {
  [RECENT]: [{ uri: 'content://docs/1', name: 'Hisobot 1.pdf', mime: 'application/pdf', size: 100, t: 1766500000000 }, { uri: 'content://docs/2', name: 'rasm.jpg', mime: 'image/jpeg', size: 7, t: 1766400000000 }],
  [FAV]: [fav(1, 1766500000001, 'Yillik «hisobot» 😀'), fav(2, 1766500000000)],
  [POS]: { 'Hisobot 1.pdf|100': { t: 1766500000002, y: 0.5, x: 0, z: 1, p: 3, f: 0.25, n: 9 } }
};
const seed = (data, extra = {}) => `if (!localStorage.getItem('bitik.seeded')) { ${Object.entries({ ...data, ...extra }).map(([k, v]) => `localStorage.setItem(${JSON.stringify(k)}, ${JSON.stringify(typeof v === 'string' ? v : JSON.stringify(v))});`).join(' ')} localStorage.setItem('bitik.seeded', '1'); }`;
/* localStorage filled to the last unit, as the editor's draft can, except for what is there */
const FULL = `for (let size = 1 << 22, n = 0; size; ) { try { localStorage.setItem('bitik.doc.v' + (9 + n), 'x'.repeat(size)); n++; } catch { size >>= 1; } }`;

test('the first start after the update: everything is handed over in the first call, and is there from the first picture on', T, async () => {
  // every frame from the first one on: is "open your first file" on the screen?
  const WATCH = `window.__frames = []; requestAnimationFrame(function f() { const e = document.querySelector('#hFirst'); window.__frames.push(!!e && e.getClientRects().length > 0); if (window.__frames.length < 60) requestAnimationFrame(f); });`;
  const n = await openNative(browser, { seed: seed(OLD, { 'bitik.theme': 'dark', 'boshqa.kalit': 'x', 'bitik.doc.v1': 'xat' }) + WATCH });
  assert.equal(n.lib.calls[0][0], 'open', 'the hand-over comes before any other call'); assert.equal(ops(n).filter(o => o === 'open').length, 1);
  const said = JSON.parse(n.lib.calls[0][1]);
  assert.equal(said.lang, 'en-US'); assert.deepEqual(said.bad, {}); assert.deepEqual(said.values[FAV], [0, JSON.stringify(OLD[FAV])]);
  assert.deepEqual(Object.keys(said.values).sort(), [FAV, RECENT, POS, 'bitik.lang', 'bitik.theme'].sort(), 'only what is there, only the store\'s own keys: neither the draft nor anything else');
  assert.deepEqual(await labels(n.page), ['Yillik «hisobot» 😀', 'Hisobot 2']); assert.equal(await recents(n.page), 2);
  const frames = await n.page.evaluate(() => window.__frames); assert.ok(frames.length > 5 && !frames.includes(true), 'for a moment Home said that there are no files: ' + frames);
  await same(n); assert.equal(await n.page.evaluate(() => document.documentElement.dataset.theme), 'dark');
  assert.equal(await syncLine(n.page), 'Maʼlumotlar nusxasi mos: tanlanganlar 2, sönggi fayllar 2, öqiş joylari 1, boşqalar 2');
  // the next start knows the revisions, and what holds is the store's word whatever stands in localStorage without one
  await n.page.evaluate(() => { const f = document.createElement('iframe'); document.body.appendChild(f); f.contentWindow.localStorage.setItem('bitik.fav.v1', '[]'); });
  n.lib.calls.length = 0; await n.page.reload(); await n.page.waitForTimeout(500);
  const again = JSON.parse(n.lib.calls[0][1]).values; assert.ok(again[RECENT][0] > 0); assert.deepEqual(again[FAV], [0, '[]'], 'a text of no known revision');
  assert.equal((await labels(n.page)).length, 2); await same(n);
  assert.deepEqual(n.page.errors, []);
  await n.page.context().close();
});

test('adding, renaming, removing and restoring a favourite; opening files; the reading position; every setting', T, async () => {
  const n = await openNative(browser, { viewport: { width: 360, height: 740 } }), p = n.page, at = k => JSON.parse(n.lib.text(k));
  const key = await n.open('qidiruv.pdf', { uri: 'content://docs/pdf' });
  assert.equal(at(RECENT)[0].name, 'qidiruv.pdf');
  await p.waitForTimeout(800);
  await p.evaluate(() => { document.querySelector('#vbody').scrollTop = 900; }); await p.waitForTimeout(700);
  assert.ok(at(POS)[key].y > 0);
  await p.click('#moreBtn'); await p.click('.vs-row[data-row="fav"]'); await p.waitForSelector('.vdlg');
  await p.fill('#fnIn', 'Ijara şartnomasi'); await p.click('.vdlg [data-a="ok"]'); await p.waitForTimeout(400);
  assert.equal(at(FAV)[0].title, 'Ijara şartnomasi'); await same(n, 'starred');
  await home(p); await rename(p, 'Yangi nom'); assert.equal(at(FAV)[0].title, 'Yangi nom');
  await n.open('qidiruv.txt', { uri: 'content://docs/txt' });
  assert.deepEqual(at(RECENT).map(r => r.name), ['qidiruv.txt', 'qidiruv.pdf']);
  await home(p);
  await hold(p, '#favList .fav-it'); await p.click('.act-sheet [data-a="unfav"]'); await p.waitForTimeout(500);
  assert.deepEqual(at(FAV), []); await same(n, 'removed');
  await p.click('.toast button'); await p.waitForTimeout(300);
  assert.equal(at(FAV)[0].title, 'Yangi nom');
  await hold(p, '#recent .rmain'); await p.click('.act-sheet [data-a="del"]'); await p.waitForTimeout(900);
  assert.equal(at(RECENT).length, 1); await same(n, 'taken off the list');
  await p.click('#setBtn');
  for (const [act, k, want] of [['#nightSw', 'bitik.night', '1'], ['#awakeSw', 'bitik.awake', '1'], ['#thumbSw', 'bitik.thumbs', '0'], ['[data-theme-opt="dark"]', 'bitik.theme', 'dark'], ['#nightSw', 'bitik.night', '0']]) {
    await p.click(act); assert.equal(n.lib.text(k), want, k);
  }
  await p.evaluate(() => I18N.setLang('ru')); assert.equal(n.lib.text('bitik.lang'), 'ru');
  await same(n, 'settings'); assert.equal(ops(n).filter(o => o === 'open').length, 1);
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('a full localStorage: the page shows and writes what the store has, and the old copy never comes back', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD) }), p = n.page;
  await p.evaluate(FULL);
  await n.lib.put(FAV, JSON.stringify([...Array.from({ length: 9 }, (_, i) => fav(10 + i, 1766500000100 + i)), fav(1, 1766500000001, 'Yillik «hisobot» 😀')]));          // "2" was taken off, nine came
  await p.waitForTimeout(200);
  assert.equal((await labels(p)).length, 10, 'the page was told');
  const before = await raw(p); assert.equal(JSON.parse(before[FAV]).length, 2, 'it was not full: this test would prove nothing');
  const m = JSON.parse(before[MARKS])[FAV]; assert.ok(m[0] < n.lib.data.get(FAV).r, 'a revision without its text');
  await rename(p, 'Töla'); assert.equal(JSON.parse(n.lib.text(FAV))[0].title, 'Töla', 'a write that does not fit into localStorage is no failure');
  assert.equal(await p.locator('.toast').filter({ hasText: 'saqlab bölmadi' }).count(), 0);
  n.lib.calls.length = 0; const wants = n.lib.text(FAV);
  await p.reload(); await p.waitForTimeout(500);
  const said = JSON.parse(n.lib.calls[0][1]).values[FAV]; assert.equal(JSON.parse(said[1]).length, 2); assert.ok(said[0] < n.lib.data.get(FAV).r);
  assert.equal(n.lib.text(FAV), wants, 'what was taken off stays off'); assert.equal((await labels(p)).length, 10); assert.equal((await labels(p))[0], 'Töla');
  // room again: the copy catches up
  await p.evaluate(() => { for (const k of Object.keys(localStorage)) if (/^bitik\.doc\.v/.test(k)) localStorage.removeItem(k); });
  await p.reload(); await p.waitForTimeout(500); await same(n);
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('two pages at once, and a stale one: it takes one favourite off while another is renamed elsewhere', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD) }), p = n.page, ctx = p.context();
  const q = (await openNative(browser, { context: ctx, lib: n.lib })).page;
  assert.deepEqual(await labels(q), await labels(p));
  // q has not heard yet (the message is under way) that the first one has another name now
  const real = n.lib.tell; n.lib.tell = async () => {};
  await n.lib.put(FAV, JSON.stringify([fav(1, 1766500000001, 'Native nom'), fav(2, 1766500000000)]));
  await q.evaluate(k => { window.__heard = []; addEventListener('storage', e => { if (e.key === k) window.__heard.push(e.newValue); }); }, FAV);
  await q.locator('#favList .fav-it').nth(1).dispatchEvent('contextmenu'); await q.click('.act-sheet [data-a="unfav"]'); await q.waitForTimeout(700);
  assert.deepEqual(JSON.parse(n.lib.text(FAV)).map(x => x.title), ['Native nom'], 'one name, one removal: both count');
  assert.deepEqual(await labels(q), ['Native nom'], 'and the page hears what it did not know, from the answer to its own write');
  assert.deepEqual(await q.evaluate(() => window.__heard), [n.lib.text(FAV)], 'also what does not draw itself again after that write');
  assert.equal((await labels(p)).length, 2);
  n.lib.tell = real; await n.lib.tell([FAV]); await p.waitForTimeout(200);
  assert.deepEqual(await labels(p), ['Native nom']);
  // a message that was long on its way: it carries no value, and an older revision changes nothing
  const calls = n.lib.calls.length;
  await q.evaluate(k => BitikStore.changed({ [k]: 1 }), FAV); assert.equal(n.lib.calls.length, calls); assert.deepEqual(await labels(q), ['Native nom']);
  // the first page undoes and stars again, and the other one follows; so do the theme and the language
  await rename(p, 'Birinçi'); await q.waitForTimeout(200); assert.deepEqual(await labels(q), ['Birinçi']);
  await p.evaluate(() => { BitikTheme.set('dark'); I18N.setLang('en'); }); await q.waitForTimeout(200);
  assert.deepEqual(await q.evaluate(() => [document.documentElement.dataset.theme, I18N.lang, document.documentElement.lang]), ['dark', 'en', 'en']);
  await n.lib.put('bitik.lang', 'uz'); await p.waitForTimeout(200); assert.deepEqual([await p.evaluate(() => I18N.lang), await q.evaluate(() => I18N.lang)], ['uz', 'uz']);
  await same({ page: p, lib: n.lib });
  assert.deepEqual([...p.errors, ...q.errors], []);
  await ctx.close();
});

test('a change that the store refuses: the user is told, and the page keeps what holds', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD) }), p = n.page;
  n.lib.refuse = true;
  await rename(p, 'Boşqa');
  assert.match(await p.textContent('.toast'), /saqlab bölmadi/); assert.equal((await labels(p))[0], 'Yillik «hisobot» 😀');
  assert.equal(JSON.parse(await p.evaluate(k => localStorage.getItem(k), FAV))[0].title, 'Yillik «hisobot» 😀');
  n.lib.refuse = false; await rename(p, 'Boşqa'); assert.equal((await labels(p))[0], 'Boşqa'); await same(n);
  assert.deepEqual(await p.evaluate(() => { try { localStorage.setItem('bitik.fav.v1', '[{'); return 'taken'; } catch (e) { return e.name; } }), 'Refused');
  await p.context().close();
});

test('a store that is not ready: the page starts from its own localStorage, and follows when it is there', T, async () => {
  const { Store } = require('../lib/native'), lib = new Store(); lib.ready = false; lib.navigator = '';
  const n = await openNative(browser, { lib, seed: seed(OLD, { 'bitik.lang': 'ru' }) }), p = n.page;
  assert.equal((await labels(p)).length, 2); assert.equal(await p.evaluate(() => I18N.lang), 'ru');
  assert.equal(await syncLine(p), 'Не удалось проверить копию данных'); await p.click('[data-a="close"]'); await p.click('#setBack');
  await rename(p, 'Kutmasdan');
  assert.equal(JSON.parse((await raw(p))[FAV])[0].title, 'Kutmasdan', 'kept here'); assert.deepEqual(lib.calls.filter(c => c[0] === 'set' && c[1] === FAV).map(c => [JSON.parse(c[2])[0].title, JSON.parse(c[3])[0].title]), [['Yillik «hisobot» 😀', 'Kutmasdan']], 'and passed on as a difference');
  // the database opened after all, and knows of a file that this page's copy has not
  lib.ready = true; lib.moved = true;
  await lib.put(FAV, JSON.stringify([fav(3, 1766500000009, 'Faqat omborda'), fav(1, 1766500000001, 'Kutmasdan'), fav(2, 1766500000000)])); await lib.tell(KEYS); await p.waitForTimeout(300);
  assert.deepEqual(await labels(p), ['Faqat omborda', 'Kutmasdan', 'Hisobot 2']);
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('a store that is not ready before the process ends: what was written meanwhile is there at the next start', T, async () => {
  const day = [fav(3, 1766500000009, 'Yangi')], star = l => { const k = 'bitik.fav.v1', now = JSON.parse(localStorage.getItem(k) || '[]'); localStorage.setItem(k, JSON.stringify([...l, ...now])); };
  // [what the store has, what is written]: a list that is there, and the very first favourite
  for (const [what, data] of [['a list', OLD], ['no list yet', { [RECENT]: OLD[RECENT] }]]) {
    const n = await openNative(browser, { seed: seed(data) }), p = n.page, had = JSON.parse(n.lib.text(FAV) || '[]'), start = async () => { n.lib.calls.length = 0; await p.reload(); await p.waitForTimeout(500); };
    await same(n, what);
    // killed before the change was done: the store never hears of it, or this test would prove nothing
    const real = n.lib.handle; n.lib.ready = false; n.lib.handle = function(page, op, ...a) { if (op === 'set') { this.calls.push([op, ...a]); return ''; } return real.call(this, page, op, ...a); };
    await start(); assert.equal(await p.evaluate(k => localStorage.getItem(k), FAV), n.lib.text(FAV), what);
    await p.evaluate(star, day); await p.evaluate(() => { localStorage.setItem('bitik.night', '1'); localStorage.setItem('bitik.night', '0'); localStorage.setItem('bitik.night', '0'); });
    assert.equal(ops(n).filter(o => o === 'set').length, 3, 'what changes nothing is no change'); assert.equal(n.lib.data.get(FAV).r, 1);
    // and so for a whole second session
    await start(); assert.deepEqual((await labels(p))[0], 'Yangi'); await p.evaluate(star, [fav(4, 1766500000010, 'Yana')]);
    n.lib.handle = real; n.lib.ready = true; await start();
    assert.ok(JSON.parse(n.lib.calls[0][1]).values[FAV][0] > 0, `${what}: the revision it was made from`);
    assert.deepEqual(JSON.parse(n.lib.text(FAV)).map(f => f.uri).sort(), ['content://docs/3', 'content://docs/4', ...had.map(f => f.uri)].sort(), what);
    assert.equal(n.lib.text('bitik.night'), '0', what); await same(n, what); assert.deepEqual(p.errors, []);
    await p.context().close();
  }
});

test('two pages while the store is not ready, and the process ends: what each of them wrote is there at the next start', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD) }), p = n.page, ctx = p.context(); await same(n);
  const real = n.lib.handle; n.lib.ready = false; n.lib.handle = function(page, op, ...a) { return op === 'set' ? '' : real.call(this, page, op, ...a); };
  await p.reload(); await p.waitForTimeout(500);
  const q = (await openNative(browser, { context: ctx, lib: n.lib })).page;
  // in turn, each page after the other has written another key (a new record: the stand-in does not merge names, the real store does)
  await p.evaluate(x => { const k = 'bitik.fav.v1'; localStorage.setItem(k, JSON.stringify([x, ...JSON.parse(localStorage.getItem(k))])); }, fav(3, 1766500000009, 'Birinçi oynada')); await q.evaluate(() => BitikTheme.set('dark')); await p.evaluate(() => localStorage.setItem('bitik.night', '1'));
  assert.equal(JSON.parse(n.lib.text(FAV)).length, 2, 'the store has heard of nothing');
  await q.close(); n.lib.handle = real; n.lib.ready = true; await p.reload(); await p.waitForTimeout(500);
  assert.equal((await labels(p)).length, 3); assert.equal((await labels(p))[0], 'Birinçi oynada'); assert.deepEqual(['bitik.theme', 'bitik.night'].map(k => n.lib.text(k)), ['dark', '1']);
  await same(n); assert.deepEqual([...p.errors, ...q.errors], []);
  await ctx.close();
});

test('a store that took the change after all, or refused it: its word stands at the next start', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD) }), p = n.page;
  n.lib.ready = false; await p.reload(); await p.waitForTimeout(300);
  await p.evaluate(k => { const l = JSON.parse(localStorage.getItem(k)); l[0].title = 'Kutmasdan'; localStorage.setItem(k, JSON.stringify(l)); }, FAV);
  assert.equal(JSON.parse(n.lib.text(FAV))[0].title, 'Kutmasdan'); const r = n.lib.data.get(FAV).r;
  await n.lib.put(FAV, JSON.stringify([fav(1, 1766500000001, 'Kutmasdan')]));          // later "2" was taken off elsewhere
  n.lib.refuse = true; await p.evaluate(() => localStorage.setItem('bitik.theme', 'dark')); n.lib.refuse = false;
  n.lib.ready = true; await p.reload(); await p.waitForTimeout(500);
  assert.deepEqual(await labels(p), ['Kutmasdan'], 'what was taken off does not come back'); assert.equal(n.lib.data.get(FAV).r, r + 1); assert.equal(n.lib.text('bitik.theme'), null);
  await same(n);
  // it became the source while this page was there, took one change with an answer, and never heard of the next one
  n.lib.ready = false; await p.reload(); await p.waitForTimeout(300); n.lib.ready = true;
  const real = n.lib.handle, size = t => p.evaluate(t => localStorage.setItem('bitik.readsize', t), t), tell = n.lib.tell; n.lib.tell = async () => {};
  await size('115'); n.lib.handle = function(page, op, ...a) { return op === 'set' ? '' : real.call(this, page, op, ...a); }; await size('130'); assert.equal(n.lib.text('bitik.readsize'), '115');
  n.lib.handle = real; await p.reload(); await p.waitForTimeout(500); assert.equal(n.lib.text('bitik.readsize'), '130'); await same(n);
  // a text of which nobody knows how old it is does not become a known one by being changed: the store's word stands
  await p.evaluate(() => { const f = document.createElement('iframe'); document.body.appendChild(f); f.contentWindow.localStorage.removeItem('bitik.store'); });
  n.lib.ready = false; n.lib.handle = function(page, op, ...a) { return op === 'set' ? '' : real.call(this, page, op, ...a); }; await p.reload(); await p.waitForTimeout(300); await size('85');
  n.lib.handle = real; n.lib.ready = true; n.lib.tell = tell; n.lib.calls.length = 0; await p.reload(); await p.waitForTimeout(500);
  assert.deepEqual(JSON.parse(n.lib.calls[0][1]).values['bitik.readsize'], [0, '85']); assert.equal(n.lib.text('bitik.readsize'), '130');
  await same(n); assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('a bridge that throws: the app works as before, what it wrote is not lost, and the journal hears of it once, without any content', T, async () => {
  const THROWS = `for (const m of ['storeOpen', 'storeSet', 'storeRemove', 'storeGet', 'storeState']) { const real = window.BitikAndroid[m]; Object.defineProperty(window.BitikAndroid, m, { value: (...a) => { if (sessionStorage.getItem('ok')) return real(...a); throw new Error('Java exception about Hisobot.pdf'); } }); }`;
  const n = await openNative(browser, { seed: THROWS + seed(OLD) }), p = n.page;
  assert.equal(n.lib.calls.length, 0, 'the stand-in did not throw: this test would prove nothing');
  assert.equal((await labels(p))[0], 'Yillik «hisobot» 😀'); assert.equal(await recents(p), 2);
  await p.click('#setBtn'); await p.click('#nightSw'); await p.click('#awakeSw');
  assert.equal((await raw(p))['bitik.night'], '1');
  assert.equal(await syncLine(p), 'Maʼlumotlar nusxasini tekşirib bölmadi'); await p.click('[data-a="close"]');
  assert.deepEqual(await journal(p, 'bridge.store'), [[1, 'Error', '']], 'once, and the kind of the error only');
  // it works, then breaks while the page is there: what is written then is known to be newer at the next start
  await p.evaluate(() => sessionStorage.setItem('ok', '1')); await p.reload(); await p.waitForTimeout(500); await same(n);
  await p.evaluate(() => sessionStorage.removeItem('ok'));
  await rename(p, 'Uzilganda'); assert.equal((await labels(p))[0], 'Uzilganda'); assert.equal(JSON.parse(n.lib.text(FAV))[0].title, 'Yillik «hisobot» 😀');
  await p.evaluate(() => sessionStorage.setItem('ok', '1')); n.lib.calls.length = 0; await p.reload(); await p.waitForTimeout(500);
  assert.equal(JSON.parse(n.lib.calls[0][1]).values[FAV][0], 1, 'the revision it was made from');
  assert.equal(n.lib.data.get(FAV).r, 2, 'the store looked at it'); await same(n);
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('damaged lists: the damaged text and the one put beside it are handed over, and the page shows what is left', T, async () => {
  const cut = JSON.stringify(OLD[FAV]).slice(0, -30), n = await openNative(browser, { seed: seed(OLD, { [RECENT]: '[null,' + JSON.stringify(OLD[RECENT][0]) + ']', [FAV + '.bad']: cut }) }), p = n.page;
  const said = JSON.parse(n.lib.calls[0][1]); assert.equal(said.bad[FAV], cut); assert.match(said.values[RECENT][1], /^\[null,/);
  assert.ok(!(FAV + '.bad' in await raw(p)), 'the store has it now'); assert.equal(await recents(p), 1);
  await same(n); assert.deepEqual(p.errors, []);
  await p.context().close();
  // cut inside the third record: two are whole. The same texts as in PageStoreTest, where the real store answers them
  const three = JSON.stringify([fav(1, 1766500000003, 'Bir'), fav(2, 1766500000002, 'Ikki'), fav(3, 1766500000001, 'Uç')]).slice(0, -20);
  for (const [how, extra] of [['the list itself', { [FAV]: three }], ['[] beside it', { [FAV]: '[]', [FAV + '.bad']: three }]]) {
    const m = await openNative(browser, { seed: seed({ [RECENT]: OLD[RECENT] }, extra) }), q = m.page;
    assert.deepEqual(await labels(q), ['Bir', 'Ikki'], how); await same(m, how);
    await rename(q, 'Boşqa'); await q.reload(); await q.waitForTimeout(500); assert.deepEqual(await labels(q), ['Boşqa', 'Ikki'], how);
    assert.ok(!(FAV + '.bad' in await raw(q))); await same(m, how); assert.deepEqual(q.errors, []);
    await q.context().close();
  }
});

test('what the pages may do with localStorage works as before', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD) }), p = n.page;
  const r = await p.evaluate(() => {
    const out = [];
    localStorage.setItem('bitik.readsize', 115); out.push(localStorage.getItem('bitik.readsize'));          // coerced to a string, as ever
    localStorage.setItem('boshqa', 'x'); sessionStorage.setItem('bitik.theme', 'dark'); out.push(sessionStorage.getItem('bitik.theme'), localStorage.getItem('bitik.theme')); sessionStorage.removeItem('bitik.theme'); localStorage.setItem('bitik.yangi', 'x'); out.push(localStorage.getItem('bitik.yangi'));
    out.push(localStorage.setItem('bitik.read', 'z'), localStorage.removeItem('bitik.read'), localStorage.getItem('bitik.read'), Storage.prototype.setItem.length, Storage.prototype.getItem.length);
    for (const bad of [() => localStorage.setItem('bitik.awake'), () => localStorage.getItem(), () => Storage.prototype.setItem.call({}, 'bitik.awake', '1'), () => Storage.prototype.getItem.call({}, 'bitik.awake'), () => localStorage.setItem('bitik.doc.v1', 'x'.repeat(6e6))]) { try { bad(); out.push('no error'); } catch (e) { out.push(e.name); } }
    return out;
  });
  assert.deepEqual(r, ['115', 'dark', null, 'x', undefined, undefined, null, 2, 1, 'TypeError', 'TypeError', 'TypeError', 'TypeError', 'QuotaExceededError']);
  assert.ok(!n.lib.calls.some(c => /boshqa|bitik\.(yangi|awake|doc)/.test(c[1]) || c[1] === 'bitik.theme'), 'a call for a key that is none of the store\'s business');
  await same(n);
  await p.evaluate(() => { sessionStorage.setItem('x', 'x'); sessionStorage.clear(); }); await same(n);
  await p.evaluate(() => localStorage.clear()); assert.ok(KEYS.every(k => n.lib.text(k) === null || n.lib.text(k) === '[]' || n.lib.text(k) === '{}')); assert.equal(await p.evaluate(() => localStorage.getItem('boshqa')), null);
  await p.context().close();
});

test('the language: what the user chose, else what the Android side makes of the phone\'s', T, async () => {
  for (const [phone, want] of [['uz-Cyrl-UZ', 'uzc'], ['uz-UZ', 'uz'], ['ru-RU', 'ru'], ['de-DE', 'uz']]) {
    const n = await openNative(browser, { seed: `localStorage.removeItem('bitik.lang'); Object.defineProperty(navigator, 'language', { get: () => '${phone}' });` });
    assert.equal(JSON.parse(n.lib.calls[0][1]).lang, phone); assert.equal(await n.page.evaluate(() => I18N.lang), want, phone); assert.equal(n.lib.text('bitik.lang'), null, 'that is no choice');
    await n.page.context().close();
  }
  // its word goes before the page's own guess
  const n = await openNative(browser, { seed: `localStorage.removeItem('bitik.lang'); { const real = window.BitikAndroid.storeOpen; Object.defineProperty(window.BitikAndroid, 'storeOpen', { value: s => JSON.stringify({ ...JSON.parse(real(s)), lang: 'kaa' }) }); }` });
  assert.equal(await n.page.evaluate(() => I18N.lang), 'kaa'); await n.page.context().close();
});

/* A phone in Uzbek Cyrillic: the page hears "uz-UZ", and the Android side alone knows whether Bitik is new there (Install.kt) */
test('the language the Android side decides is the page\'s from its first picture on, in the editor and the licences too', T, async () => {
  const lib = new Store(); lib.speaks = 'uzc';
  // every frame: a word of the interface in Latin letters, where it would be in Cyrillic ones
  const WATCH = `window.__latin = []; window.__frames = 0; (function f() { window.__frames++; const e = document.body, t = e ? e.innerText : ''; const m = t.match(/Fayl oçiş|Sozlamalar|Litsenziyalar|Saqlaş|Yangi hujjat/); if (m) window.__latin.push(m[0]); if (window.__frames < 90) requestAnimationFrame(f); })();`;
  const n = await openNative(browser, { lib, seed: `localStorage.removeItem('bitik.lang'); Object.defineProperty(navigator, 'language', { get: () => 'uz-UZ' });` + WATCH }), p = n.page;
  for (const [url, word] of [['', /Файл очиш/], ['', /Файл очиш/], ['editor.html', /./], ['licenses.html', /./]]) {
    if (url) await p.goto(app.BASE + url); else await p.reload();
    await p.waitForFunction(() => window.__frames > 40);
    const s = await p.evaluate(() => [document.documentElement.lang, window.__latin, document.body.innerText, localStorage.getItem('bitik.lang')]);
    assert.deepEqual([s[0], s[1], s[3]], ['uz-Cyrl', [], null], url || 'home'); assert.match(s[2], word); assert.match(s[2], /[а-яўқғҳ]{4}/i, url);
  }
  assert.deepEqual(p.errors, []); await p.context().close();
});

test('the editor and the licences ask the store too; the draft and the error journal never leave the page', T, async () => {
  const n = await openNative(browser, { seed: seed(OLD) }), p = n.page;
  await p.goto(app.BASE + 'editor.html'); await p.waitForTimeout(700);
  assert.equal(ops(n).filter(o => o === 'open').length, 2, 'one for each page');
  await p.fill('#title', 'Mening xatim'); await p.waitForTimeout(600);
  await p.evaluate(() => { logErr('sinov', new Error('x')); BitikErr.entries(); window.bitikFlush(); I18N.setLang('ru'); });
  const s = await raw(p); assert.match(s['bitik.doc.v1'], /Mening xatim/); assert.match(s['bitik.errlog.v1'], /sinov/);          // both are there to be sent by mistake
  // changed on a native screen while no page was there, and localStorage did not hear of it
  n.lib.data.set('bitik.theme', { r: 9, t: 'dark' }); n.lib.data.set('bitik.lang', { r: 9, t: 'en' });
  const themes = []; await p.exposeFunction('__theme', m => themes.push(m)); await p.addInitScript(`{ const b = window.BitikAndroid; if (b) Object.defineProperty(b, 'setTheme', { value: m => window.__theme(m) }); }`);
  await p.goto(app.BASE + 'licenses.html'); await p.waitForTimeout(500);
  assert.deepEqual(await p.evaluate(() => [document.documentElement.dataset.theme, document.documentElement.lang]), ['dark', 'en']); assert.ok(themes.length && themes.every(m => m === 'dark'), 'the old theme was written back: ' + themes);
  assert.equal(n.lib.text('bitik.lang'), 'en');
  assert.ok(!JSON.stringify(n.lib.calls).includes('Mening xatim') && !JSON.stringify(n.lib.calls).includes('sinov'));
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('a plain browser: nothing is hooked, nothing is shown', T, async () => {
  const p = await app.open(browser, 'index.html', { seed: 'window.__set = Storage.prototype.setItem; window.__get = Storage.prototype.getItem;' });
  assert.deepEqual(await p.evaluate(() => [typeof window.BitikStore, Storage.prototype.setItem === window.__set, Storage.prototype.getItem === window.__get, !!document.querySelector('script[src="store.js"]')]), ['undefined', true, true, true]);
  await p.click('#setBtn'); await p.click('#nightSw'); await p.click('#diagBtn');
  assert.equal(await p.evaluate(() => localStorage.getItem('bitik.night')), '1'); assert.ok(await p.isHidden('[data-sync]'));
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('Diagnostika: agreement, difference and no answer; every language, the copied text, tidy on a small phone', T, async () => {
  const n = await openNative(browser, { viewport: { width: 360, height: 740 }, seed: seed(OLD) + `Object.defineProperty(window.BitikAndroid, 'copy', { value: t => { window.__copied = t; } });` }), p = n.page;
  await syncLine(p);
  const lines = new Set();
  for (const [lang, want] of [['uz', /nusxasi mos: tanlanganlar 2, /], ['uzc', /^Маълумотлар нусхаси мос: танланганлар 2, /], ['kaa', /nusqası sáykes: saylanǵanlar 2, /], ['ru', /^Копия данных совпадает: избранное 2, /], ['en', /^The copy of your data is in step: favourites 2, recent files 2, reading positions 1, other \d+$/]]) {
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
  await p.click('[data-a="close"]'); await p.evaluate(() => I18N.setLang('uz'));
  n.lib.onState = a => ({ ...a, differ: 2, failures: 3, favs: [2, 1] });
  assert.equal(await syncLine(p), 'Maʼlumotlar nusxasi farq qiladi (2): tanlanganlar 1 / 2, sönggi fayllar 2 / 2, öqiş joylari 1 / 1, boşqalar 1 / 1; xatolar 3'); await p.click('[data-a="close"]');
  n.lib.silent = true; await p.click('#diagBtn');
  assert.ok(await p.isVisible('.diag-text')); assert.ok(await p.isHidden('[data-sync]'), 'nothing is said before it is known');
  await p.waitForSelector('[data-sync]:not([hidden])', { timeout: 12000 });
  assert.equal(await p.textContent('[data-sync]'), 'Maʼlumotlar nusxasini tekşirib bölmadi');
  await p.evaluate(() => { for (const id of window.__asked) window.bitikCb(id, '{"favs":[1,1]}'); });          // an answer after all: nobody waits for it any longer
  assert.equal(await p.textContent('[data-sync]'), 'Maʼlumotlar nusxasini tekşirib bölmadi');
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

/* the same pairs as in core/data/src/test (DigestTest.kt): the two sides must agree on the fingerprint */
test('the fingerprint is the one the native side computes', T, async () => {
  const n = await openNative(browser);
  assert.deepEqual(await n.page.evaluate(() => ['', 'bitik', 'Özbekça 😀 \ud83d'].map(BitikStore.digest)), ['811c9dc51b873593', 'b2c7c6506bd65e32', '4f753861773403cf']);
  await n.page.context().close();
});
