'use strict';
/* Lists that cannot be read (web/index.html, "what is stored"): a damaged or missing list of favourites must not delete the private copies, and the
   next save must not write over the only text there is. A page meets such a list only while it works with its own localStorage: when the store has not
   answered in time, or cannot write. So does every page here, but for one test. The other half is native: LibraryStoreTest and FavCopiesTest. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');
const { openNative, fromMenu, leave, Store } = require('../lib/native');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const FAV = 'bitik.fav.v1', RECENT = 'bitik.recent.v1', POS = 'bitik.pos.v1', BAD = '.bad';
const fav = (id, name) => ({ id, uri: `content://uz.bitik.muharrir.fav/${id}/${name}`, src: '', name, mime: 'application/pdf', size: 10, t: 1766500000000, copied: true });
const TWO = [fav('00aa', 'Maxfiy.pdf'), fav('00bb', 'Shartnoma.pdf')], GOOD = JSON.stringify(TWO), CUT = GOOD.slice(0, -40);
const seed = data => `if (!sessionStorage.getItem('seeded')) { sessionStorage.setItem('seeded', '1'); ${Object.entries(data).map(([k, v]) => `localStorage.setItem(${JSON.stringify(k)}, ${JSON.stringify(v)});`).join(' ')} }`;
const READY = `Object.defineProperty(window.BitikAndroid, 'ready', { value: () => { window.__ready = (window.__ready || 0) + 1; } });`;
const start = async (data, more = '', ready = false) => { const lib = new Store(); lib.ready = ready; const n = await openNative(browser, { lib, seed: READY + more + seed(data) }); assert.equal(lib.moved, ready); return { ...n, get: k => n.page.evaluate(k => localStorage.getItem(k), k),
  again: async () => { await n.page.reload(); await n.page.waitForTimeout(500); }, end: async () => { assert.deepEqual(n.page.errors, []); await n.page.context().close(); } }; };

test('whatever is stored, the page starts, tells the phone so, and opens a document', { timeout: 240000 }, async () => {
  const one = { uri: 'content://docs/1' }, lists = ['null', '{}', '[null]', '5', '"a"', 'true', '[5, "a", [], {}]', '{"uri":"content://docs/1"}', JSON.stringify([one]), JSON.stringify([{ ...one, id: 5, name: 5, title: {}, mime: [], size: 'a', t: 'b' }])];
  const maps = ['null', '[]', '[null]', '5', '"a"', '{"qidiruv.txt|1":null}', '{"a|1":5,"b|2":[]}', '{"a|1":{"p":"x","n":{},"t":"y"}}'], wrong = [];
  const n = await start({}), p = n.page, errs = n.page.errors;
  for (const [key, v] of [...lists.flatMap(v => [[FAV, v], [RECENT, v]]), ...maps.map(v => [POS, v])]) {
    await p.evaluate(() => { for (const k of ['fav', 'recent', 'pos']) for (const e of ['', '.bad']) localStorage.removeItem(`bitik.${k}.v1${e}`); }); await p.evaluate(([k, v]) => localStorage.setItem(k, v), [key, v]);
    if (key === POS) await p.evaluate(k => localStorage.setItem(k, JSON.stringify(['a', 'b'].map((x, i) => ({ uri: 'content://docs/' + x, name: x, size: i + 1, t: 1 })))), RECENT);          // rows that look their place up
    errs.length = 0; await n.again(); const ready = await p.evaluate(() => window.__ready || 0);
    const shown = await n.open('qidiruv.txt', { uri: 'content://docs/t', wait: false }).then(() => p.waitForFunction(() => !document.querySelector('#viewer').hidden && document.querySelector('#vbody').textContent.length > 100, null, { timeout: 3000 })).then(() => true, () => false);
    if (ready !== 1 || !shown || errs.length) wrong.push([key, v, ready, shown, errs[0]]);
  }
  assert.deepEqual(wrong, []); await n.end();
});

test('what could be read of a damaged list is still there: a favourite of it goes by its name', { timeout: 60000 }, async () => {
  const n = await start({ [FAV]: JSON.stringify([TWO[0], null, { id: 'x' }, TWO[1]]), [RECENT]: JSON.stringify([null, { uri: 'content://docs/1', name: 'Hisobot.pdf', size: 5, t: 1766500000000 }]) });
  assert.deepEqual(JSON.parse(await n.get(RECENT)).map(r => r.uri), ['content://docs/1']);
  await fromMenu(n.page, TWO[1], 'name'); await n.page.waitForSelector('.vdlg'); assert.equal(await n.page.inputValue('#fnIn'), 'Shartnoma'); await n.page.fill('#fnIn', 'Ijara'); await n.page.click('.vdlg [data-a="ok"]'); await n.page.waitForTimeout(300);
  assert.deepEqual(JSON.parse(await n.get(FAV)).map(f => [f.id, f.title]), [['00aa', undefined], ['00bb', 'Ijara']]);
  await n.end();
});

/* the star of the document on screen, in the menu: adds it (asks for a name) or takes it off; each writes the list */
const star = async page => { await page.click('#moreBtn'); await page.click('.vs-row[data-row="fav"]'); if (await page.waitForSelector('.vdlg', { timeout: 700 }).catch(() => null)) await page.click('.vdlg [data-a="ok"]'); await page.waitForTimeout(400); };
const put = (page, k, v) => page.evaluate(([k, v]) => v === null ? localStorage.removeItem(k) : localStorage.setItem(k, v), [k, v]);

test('the first save after damage keeps the text, once and bounded; until it is healed', { timeout: 120000 }, async () => {
  const pos = '{"Hisobot.pdf|5":{"t":1,"y":0.5', rec = '[{"uri":"content://docs/1","name":"Hisobot.pdf"', key = FAV + BAD;
  const n = await start({ [FAV]: CUT, [RECENT]: rec, [POS]: pos }), p = n.page, uris = async () => JSON.parse(await n.get(FAV)).map(x => x.uri);
  assert.equal(await n.get(RECENT + BAD), rec, 'the list of recent files is written at every start');
  assert.equal(await n.get(FAV), CUT, 'nothing was saved yet');
  await n.open('qidiruv.pdf', { uri: 'content://docs/pdf' }); await p.waitForTimeout(800); await star(p);
  assert.equal(await n.get(key), CUT); assert.deepEqual(await uris(), ['content://docs/pdf']);
  await p.evaluate(() => { document.querySelector('#vbody').scrollTop = 900; }); await p.waitForTimeout(700);
  assert.equal(await n.get(POS + BAD), pos); assert.equal(Object.keys(JSON.parse(await n.get(POS))).length, 1);
  // the journal has codes and numbers
  const j = await p.evaluate(() => JSON.stringify(BitikErr.entries())); for (const w of ['fav.load', 'recent.load', 'pos.load']) assert.ok(j.includes(w), w);
  assert.match(j, new RegExp(`length ${CUT.length}, records -1`)); assert.doesNotMatch(j, /Hisobot|Maxfiy|content:|muharrir|JSON/);
  await n.again();
  // damaged again: the longer text is the better one, up to 1 MB
  await n.open('qidiruv.pdf', { uri: 'content://docs/pdf' });
  await put(p, FAV, '[{'); await star(p); assert.equal(await n.get(key), CUT); assert.deepEqual(await uris(), ['content://docs/pdf']);
  await put(p, FAV, '[' + 'x'.repeat(2 ** 20)); await star(p); assert.equal((await n.get(key)).length, 2 ** 19);
  // a healthy list is only written, also the first one there ever was
  for (const v of [null, '[]', GOOD]) { await put(p, key, null); await put(p, FAV, v); await star(p); assert.equal(await n.get(key), null); assert.equal((await uris()).length, v === GOOD ? 3 : 1); }
  await n.end();
});

test('a damaged list whose text cannot be kept is not written over', { timeout: 60000 }, async () => {
  const n = await start({ [FAV]: CUT });
  await n.page.evaluate(() => { const set = Storage.prototype.setItem; Storage.prototype.setItem = function (k, v) { if (/\.bad$/.test(k)) throw new DOMException('full', 'QuotaExceededError'); return set.call(this, k, v); }; });
  await n.open('qidiruv.txt'); await star(n.page);
  assert.equal(await n.get(FAV), CUT); assert.equal(await n.get(FAV + BAD), null); await n.end();
});

/* what the phone is asked to delete; and a bridge whose favAdd makes a private copy, as for a file from Telegram */
const REMOVES = `window.__removes = []; Object.defineProperty(window.BitikAndroid, 'favRemove', { value: u => { window.__removes.push(u); } });`;
const COPIES = `Object.defineProperty(window.BitikAndroid, 'favAdd', { value: (t, id) => setTimeout(() => window.bitikCb(id, JSON.stringify({ uri: 'content://uz.bitik.muharrir.fav/00ee/a.txt', name: 'a.txt', mime: 'text/plain', size: 5, copied: true })), 5) });`;
const FULL = key => `{ const set = Storage.prototype.setItem; Storage.prototype.setItem = function (k, v) { if (window.__full && k === '${key}') throw new DOMException('full', 'QuotaExceededError'); return set.call(this, k, v); }; }`;
const removes = p => p.evaluate(() => window.__removes), toastOf = p => p.evaluate(() => { const t = document.querySelector('.toast'); return t && !t.hidden ? t.textContent : ''; });
const unstar = async (p, id) => { await leave(p); await fromMenu(p, TWO.find(f => f.id === id), 'fav'); await p.waitForTimeout(300); };
const id = u => u.split('/')[3], GONE = 'bitik.fav.gone';

test('a favourite that was taken off before the app was left: its copy goes at the next start', { timeout: 240000 }, async () => {
  for (const ready of [true, false]) {
    const n = await start({ [FAV]: GOOD }, REMOVES, ready), p = n.page;
    await unstar(p, '00aa'); assert.deepEqual(await removes(p), []); assert.equal(await n.get(GONE), '["00aa"]', 'ids only'); await n.again();
    assert.deepEqual(await removes(p), [], 'another screen may still offer to undo it');
    if (ready) assert.equal(n.lib.text(GONE), '["00aa"]', 'or the native side would set it aside for a month');
    await p.waitForTimeout(6500); assert.deepEqual((await removes(p)).map(id), ['00aa']); assert.equal(await n.get(GONE), null);
    await n.again(); await p.waitForTimeout(6500); assert.deepEqual(await removes(p), []);
    // undone, or named again by the list, or taken off while the app stays: once or not at all
    await unstar(p, '00bb'); assert.match(await n.get(GONE), /00bb/); await p.click('.toast button'); await p.waitForTimeout(300); assert.equal(await n.get(GONE), null);
    await put(p, GONE, '["00bb"]'); await n.again(); await p.waitForTimeout(6500); assert.deepEqual(await removes(p), []); assert.equal(await n.get(GONE), null);
    await unstar(p, '00bb'); await p.waitForTimeout(6000); assert.deepEqual((await removes(p)).map(id), ['00bb']); assert.equal(await n.get(GONE), null);
    if (ready) { assert.equal(n.lib.text(GONE), null); await n.end(); continue; }
    // a list that cannot be read may name it: wait
    await put(p, GONE, '["00aa"]'); await put(p, FAV, CUT); await n.again(); await p.waitForTimeout(6500); assert.deepEqual(await removes(p), []); assert.equal(await n.get(GONE), '["00aa"]');
    for (const odd of ['null', '{', '5', '[null, 5, "../x", "a/b", ""]']) { await put(p, GONE, odd); await put(p, FAV, '[]'); await n.again(); assert.equal(await p.evaluate(() => window.__ready), 1, odd); }
    await p.waitForTimeout(6500); assert.deepEqual(await removes(p), []); await n.end();
  }
});

test('a list that could not be saved: nothing is deleted, and nobody says it is done', { timeout: 120000 }, async () => {
  const n = await start({ [FAV]: GOOD }, REMOVES + COPIES + FULL(FAV)), p = n.page;
  await p.evaluate(() => { window.__full = true; }); await unstar(p, '00aa');
  assert.doesNotMatch(await toastOf(p), /olib taşlandi/); assert.match(await toastOf(p), /bölmadi/); assert.equal(await n.get(GONE), null);
  await p.waitForTimeout(6500); assert.deepEqual(await removes(p), []); assert.deepEqual(JSON.parse(await n.get(FAV)).map(f => f.id), ['00aa', '00bb']);
  // an undo that cannot be saved keeps the copy, and says so
  await p.evaluate(() => { window.__full = false; }); await unstar(p, '00aa'); await p.evaluate(() => { window.__full = true; }); await p.click('.toast button'); await p.waitForTimeout(300);
  assert.match(await toastOf(p), /bölmadi/);
  await p.waitForTimeout(6500); assert.deepEqual(await removes(p), []);
  // a new star: the copy that was just made is on no list
  await n.open('qidiruv.txt'); await star(p); assert.match(await toastOf(p), /Tanlanganlarga qöşib bölmadi/); assert.deepEqual((await removes(p)).map(id), ['00ee']); assert.equal(JSON.parse(await n.get(FAV)).length, 1);
  await n.end();
});

test('a removal that cannot be written down is still finished while the app stays', { timeout: 60000 }, async () => {
  const n = await start({ [FAV]: GOOD }, REMOVES + FULL(GONE)), p = n.page; await p.evaluate(() => { window.__full = true; });
  await unstar(p, '00aa'); assert.match(await toastOf(p), /olib taşlandi/); assert.equal(await n.get(GONE), null); await p.click('.toast button');
  await p.waitForTimeout(6000); assert.deepEqual(await removes(p), [], 'undone');
  await unstar(p, '00aa'); await p.waitForTimeout(6000); assert.deepEqual((await removes(p)).map(id), ['00aa']); await n.end();
});

test('a star that cannot be saved does not delete a copy that the list has', { timeout: 60000 }, async () => {
  const own = { ...fav('00ee', 'a.txt'), src: 'x' }, n = await start({ [FAV]: JSON.stringify([own]) }, REMOVES + COPIES + FULL(FAV)), p = n.page;
  await n.open('qidiruv.txt'); await p.evaluate(() => { window.__full = true; }); await star(p); assert.match(await toastOf(p), /bölmadi/); assert.deepEqual(await removes(p), []); await n.end();
});
