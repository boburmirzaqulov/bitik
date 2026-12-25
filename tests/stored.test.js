'use strict';
/* Lists that cannot be read (web/index.html, "what is stored"): a damaged or missing list of favourites must not delete the private copies, and the
   next save must not write over the only text there is. The other half is native: FavCopiesTest and MirrorStoreTest. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('./lib/app');
const { openNative } = require('./lib/native');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const FAV = 'bitik.fav.v1', RECENT = 'bitik.recent.v1', POS = 'bitik.pos.v1', BAD = '.bad';
const fav = (id, name) => ({ id, uri: `content://uz.bitik.muharrir.fav/${id}/${name}`, src: '', name, mime: 'application/pdf', size: 10, t: 1766500000000, copied: true });
const TWO = [fav('00aa', 'Maxfiy.pdf'), fav('00bb', 'Shartnoma.pdf')], GOOD = JSON.stringify(TWO), CUT = GOOD.slice(0, -40);
const seed = data => `Object.defineProperty(window.BitikAndroid, 'favPrune', { value: json => { (window.__prunes = window.__prunes || []).push(json); } });
  if (!sessionStorage.getItem('seeded')) { sessionStorage.setItem('seeded', '1'); ${Object.entries(data).map(([k, v]) => `localStorage.setItem(${JSON.stringify(k)}, ${JSON.stringify(v)});`).join(' ')} }`;
const READY = `Object.defineProperty(window.BitikAndroid, 'ready', { value: () => { window.__ready = (window.__ready || 0) + 1; } });`;
const start = async (data, more = '') => { const n = await openNative(browser, { seed: READY + more + seed(data) }); return { ...n, prunes: () => n.page.evaluate(() => window.__prunes || []), get: k => n.page.evaluate(k => localStorage.getItem(k), k),
  again: async () => { await n.page.reload(); await n.page.waitForTimeout(500); }, end: async () => { assert.deepEqual(n.page.errors, []); await n.page.context().close(); } }; };

test('private copies: only a list that was read and is whole may say which ones nobody needs', { timeout: 120000 }, async () => {
  for (const [what, data] of [['no list', {}], ['cut off', { [FAV]: CUT }], ['empty text', { [FAV]: '' }], ['an object', { [FAV]: '{}' }], ['null', { [FAV]: 'null' }],
    ['an entry without an address', { [FAV]: JSON.stringify([...TWO, { id: 'x', name: 'a.pdf' }]) }], ['an entry that is nothing', { [FAV]: JSON.stringify([...TWO, null]) }], ['an address that is a number', { [FAV]: JSON.stringify([{ ...TWO[0], uri: 5 }]) }]]) {
    const n = await start(data); assert.deepEqual(await n.prunes(), [], what); await n.end();
  }
  for (const list of [TWO, []]) { const n = await start({ [FAV]: JSON.stringify(list) }); assert.deepEqual(await n.prunes(), [JSON.stringify(list.map(x => x.uri))]); await n.end(); }
});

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

test('what could be read of a damaged list is shown', { timeout: 60000 }, async () => {
  const n = await start({ [FAV]: JSON.stringify([TWO[0], null, { id: 'x' }, TWO[1]]), [RECENT]: JSON.stringify([null, { uri: 'content://docs/1', name: 'Hisobot.pdf', size: 5, t: 1766500000000 }]) });
  assert.deepEqual(await n.page.$$eval('#favList li', l => l.map(x => x.dataset.id)), ['00aa', '00bb']); assert.equal(await n.page.locator('#recent .rmain').count(), 1);
  await n.end();
});

/* the star of the document on screen, in the menu: adds it (asks for a name) or takes it off; each writes the list */
const star = async page => { await page.click('#moreBtn'); await page.click('.vs-row[data-row="fav"]'); if (await page.waitForSelector('.vdlg', { timeout: 700 }).catch(() => null)) await page.click('.vdlg [data-a="ok"]'); await page.waitForTimeout(400); };
const put = (page, k, v) => page.evaluate(([k, v]) => v === null ? localStorage.removeItem(k) : localStorage.setItem(k, v), [k, v]);

test('the first save after damage keeps the text, once and bounded; until it is healed nothing is pruned', { timeout: 120000 }, async () => {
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
  await n.again(); assert.deepEqual(await n.prunes(), [], 'the new list does not know the copies of the old one');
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
const unstar = async (p, id) => { await p.locator(`#favList li[data-id="${id}"] .fav-it`).dispatchEvent('contextmenu'); await p.waitForSelector('.act-sheet'); await p.click('.act-sheet [data-a="unfav"]'); await p.waitForTimeout(300); };
const id = u => u.split('/')[3], GONE = 'bitik.fav.gone';

test('a favourite that was taken off before the app was left: its copy goes at the next start', { timeout: 120000 }, async () => {
  const n = await start({ [FAV]: GOOD }, REMOVES), p = n.page;
  await unstar(p, '00aa'); assert.deepEqual(await removes(p), []); assert.doesNotMatch(await n.get(GONE), /Maxfiy|content/, 'ids only'); await n.again();
  // the native side must not set it aside for a month meanwhile
  assert.deepEqual((await n.prunes()).map(j => JSON.parse(j).map(id).sort()), [['00aa', '00bb']]); assert.deepEqual(await removes(p), [], 'another screen may still offer to undo it');
  await p.waitForTimeout(6500); assert.deepEqual((await removes(p)).map(id), ['00aa']); assert.equal(await n.get(GONE), null);
  await n.again(); await p.waitForTimeout(6500); assert.deepEqual(await removes(p), []); assert.deepEqual((await n.prunes()).map(j => JSON.parse(j).map(id)), [['00bb']]);
  // undone, or named again by the list, or taken off while the app stays: once or not at all
  await unstar(p, '00bb'); assert.match(await n.get(GONE), /00bb/); await p.click('.toast button'); await p.waitForTimeout(300); assert.equal(await n.get(GONE), null);
  await put(p, GONE, '["00bb"]'); await n.again(); await p.waitForTimeout(6500); assert.deepEqual(await removes(p), []); assert.equal(await n.get(GONE), null);
  await unstar(p, '00bb'); await p.waitForTimeout(6000); assert.deepEqual((await removes(p)).map(id), ['00bb']); assert.equal(await n.get(GONE), null);
  // a list that cannot be read may name it: wait
  await put(p, GONE, '["00aa"]'); await put(p, FAV, CUT); await n.again(); await p.waitForTimeout(6500); assert.deepEqual(await removes(p), []); assert.equal(await n.get(GONE), '["00aa"]');
  for (const odd of ['null', '{', '5', '[null, 5, "../x", "a/b", ""]']) { await put(p, GONE, odd); await put(p, FAV, '[]'); await n.again(); assert.equal(await p.evaluate(() => window.__ready), 1, odd); }
  await p.waitForTimeout(6500); assert.deepEqual(await removes(p), []); await n.end();
});

test('a list that could not be saved: nothing is deleted, and nobody says it is done', { timeout: 120000 }, async () => {
  const n = await start({ [FAV]: GOOD }, REMOVES + COPIES + FULL(FAV)), p = n.page;
  await p.evaluate(() => { window.__full = true; }); await unstar(p, '00aa');
  assert.doesNotMatch(await toastOf(p), /olib taşlandi/); assert.match(await toastOf(p), /bölmadi/); assert.equal(await n.get(GONE), null);
  await p.waitForTimeout(6500); assert.deepEqual(await removes(p), []); assert.deepEqual(await p.$$eval('#favList li', l => l.map(x => x.dataset.id)), ['00aa', '00bb']);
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
