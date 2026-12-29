'use strict';
/* web/viewerbars.js, the page's side of the native bars over a document, with a stand-in for the native side. What both sides have to agree on is tests/fixtures/viewer.tsv: the native
   side is held to it by :core:rules (ViewerFixtureTest), the page here. So a record there that no page ever sends, or a command that the page does not carry out, fails here. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');
const crypto = require('node:crypto');
const app = require('../lib/app');
const parser = require('../lib/parser');
const L = require('../lib/textsize');
const { openNative } = require('../lib/native');
const { tar } = require('../lib/archives');
const { oldWord } = require('../lib/oldoffice');

const ROOT = path.join(__dirname, '..', '..'), WEB = fs.readFileSync(path.join(ROOT, 'web', 'index.html'), 'utf8');
const records = fs.readFileSync(path.join(ROOT, 'tests', 'fixtures', 'viewer.tsv'), 'utf8').split('\n').filter(l => l && l[0] !== '#').map(l => l.split('\t'));
const of = kind => records.filter(r => r[0] === kind).map(r => r.slice(1));
const FACTS = Object.fromEntries(of('facts').map(([name, json]) => [name, JSON.parse(json)])), LIMIT = Object.fromEntries(of('limit').map(([k, n]) => [k, +n])), IDS = Object.fromEntries(of('ids').map(([k, ...v]) => [k, v]));
const KEYS = (() => { const w = {}; new Function('window', fs.readFileSync(path.join(ROOT, 'web', 'i18n-dict.js'), 'utf8'))(w); return new Set(Object.keys(w.BITIK_DICT.en)); })();

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const CALLS = ['nativeViewer', 'viewerFacts', 'viewerPage', 'viewerFound', 'viewerTap', 'viewerKey', 'viewerSay', 'documentIsShown', 'homeIsWanted', 'setImmersive', 'setOpenDoc', 'saveFile', 'finishView'];
const SAYS = CALLS.filter(k => k.startsWith('viewer'));
const S = n => fs.readFileSync(app.sample(n));
/** A page under the native bars. answer: what nativeViewer() says, as JavaScript. said(): what the native side has heard, [method, ...arguments]. */
async function start(answer = "'all'", opts = {}) {
  const n = await openNative(browser, { ...opts, seed: `window.__said = []; window.__heard = [];
    for (const k of ${JSON.stringify(CALLS)}) BitikAndroid[k] = (...a) => { window.__said.push([k, ...a]); window.__heard.push([k, ...a]); if (window.__onSay) window.__onSay(k, a); };
    BitikAndroid.nativeViewer = () => { ${answer === null ? '' : `return ${answer};`} };
    ${opts.seed || ''}` });
  const { page } = n; page.setDefaultTimeout(8000);
  const t = { ...n, answer,
    said: (...names) => page.evaluate(names => window.__said.filter(x => !names.length || names.includes(x[0])), names), forget: () => page.evaluate(() => { window.__said.length = 0; }),
    /** the last facts, once nothing changes any more */
    facts: async () => { await page.waitForTimeout(350); return page.evaluate(() => { const s = window.__heard.filter(x => x[0] === 'viewerFacts'); return s.length ? JSON.parse(s[s.length - 1][2]) : null; }); },
    d: () => page.evaluate(() => { const s = window.__heard.filter(x => x[0] === 'viewerFacts'); return s.length ? s[s.length - 1][1] : 0; }),
    tell: async (what, value = null, d) => page.evaluate(([d, w, v]) => window.bitikViewer(d, w, v), [d === undefined ? await t.d() : d, what, value]),
    give: async (name, data, more = {}) => {
      await page.evaluate(([name, b64, more]) => { const u = Uint8Array.from(atob(b64), c => c.charCodeAt(0)); window.bitikIncoming(JSON.stringify({ url: URL.createObjectURL(new Blob([u])), name, size: u.length, uri: 'content://test/' + name, token: 'token-' + name, ...more })); }, [name, Buffer.from(data).toString('base64'), more]);
      if (more.wait !== false) await t.drawn();
    },
    drawn: () => page.waitForFunction(() => { const v = document.querySelector('#vbody'); return v.firstChild && !v.querySelector('.loading') && !document.querySelector('#viewer').hidden; }, null, { timeout: 30000 }),
    until: (f, ...a) => page.waitForFunction(f, ...a),
    /** Everything that was said, by the rules that hold for every message. */
    end: async () => {
      const all = await page.evaluate(() => window.__heard); let d = 0, no = 0, shown = 0;
      for (const [k, ...a] of all) {
        if (k === 'viewerFacts') { assert.ok(a[0] >= d, 'd never goes back'); d = a[0]; checkFacts(JSON.parse(a[1])); }
        else if (k === 'viewerSay') { assert.equal(a[0], ++no, 'one after the other'); assert.ok(KEYS.has(a[1]), 'not in the dictionary: ' + a[1]); assert.ok(['', 'undo'].includes(a[3])); assert.ok(a[4] >= LIMIT.toastMsMin && a[4] <= LIMIT.toastMsMax); assert.equal(typeof a[5], 'boolean'); sameWords(a[1], JSON.parse(a[2])); }
        else if (SAYS.includes(k)) assert.equal(a[0], d, k + ' is about the document that is shown');
        else if (k === 'documentIsShown') { assert.ok(d > shown || d === shown && d > 0, 'the facts come first'); shown = d; }
      }
      assert.deepEqual(page.errors, []); await page.context().close();
    } };
  return t;
}
const sameWords = (key, vars) => assert.deepEqual(Object.keys(vars).sort(), [...key.matchAll(/\{(\w+)\}/g)].map(m => m[1]).sort(), key);
function checkFacts(f) {
  assert.deepEqual(Object.keys(f), Object.keys(FACTS.pdf), 'every field, every time, in this order');
  assert.ok(IDS.look.includes(f.look) && IDS.fam.includes(f.fam) && IDS.edit.includes(f.edit));
  assert.deepEqual(f.rows, IDS.rows.filter(r => f.rows.includes(r)), 'in the order of the menu, nothing else'); assert.ok(f.on.every(r => ['night', 'fav'].includes(r) && f.rows.includes(r)));
  for (const p of f.meta) if (typeof p !== 'string') { assert.ok(KEYS.has(p[0]), 'not in the dictionary: ' + p[0]); assert.equal(p.length, 2); sameWords(...p); } else assert.ok(!KEYS.has(p) || p === 'PDF', 'this one is translated: ' + p);
  if (f.foot && f.foot.seg) assert.ok(f.foot.seg.every(([id, on]) => IDS.seg.includes(id) && typeof on === 'boolean')); else if (f.foot) assert.ok(f.foot.tabs[f.foot.at] !== undefined);
  if (f.read) assert.ok(IDS.mode.includes(f.read.mode) && IDS.size.includes(String(f.read.size)) && (f.read.preview === 0 || IDS.size.includes(String(f.read.preview))));
  const p = f.place; assert.ok(IDS.place.includes(p.is));
  if (p.is === 'card' || p.is === 'media') {
    assert.deepEqual(Object.keys(p), ['is', 'says', 'size', 'acts']); assert.ok(p.says.length); assert.deepEqual(p.acts, IDS.acts.filter(a => p.acts.includes(a)), 'in their order');
    for (const m of p.says) { assert.ok(Array.isArray(m) && KEYS.has(m[0]), 'not in the dictionary: ' + m); sameWords(...m); }
  } else assert.deepEqual(Object.keys(p), ['is']);
  if (f.ask) assert.ok(IDS.q.includes(f.ask.q) && (f.ask.of === '' || IDS.of.includes(f.ask.of)));
}
/** What is left of facts when the names, sizes and numbers of this very file are taken out. */
const shape = f => ({ ...f, token: f.token && 'T', name: 'N', title: f.title && 'N', pages: Math.min(f.pages, 1), ask: f.ask && { ...f.ask, no: 1 },
  foot: f.foot && f.foot.tabs ? { tabs: f.foot.tabs.map(() => 'N'), at: f.foot.at } : f.foot,
  place: f.place.size ? { ...f.place, size: 'SIZE', says: f.place.says.map(([k, v]) => [k, Object.keys(v)]) } : f.place,
  meta: f.meta.map(p => typeof p === 'string' ? p.replace(/^[\d,]+ (B|KB|MB|GB)$/, 'SIZE').replace(/^\d+ × \d+$/, 'DIMS').replace(/^(UTF-8|UTF-16|Windows-1251)$/, 'ENC') : [p[0], Object.fromEntries(Object.entries(p[1]).map(([k, v]) => [k, typeof v]))]) });
const like = (is, name, what = name) => { assert.ok(FACTS[name], 'no such record: ' + name); used.add(name); assert.deepEqual(shape(is), shape(FACTS[name]), what); };
const used = new Set();

const table = 'ism;soni\nolma;5\nnok;6\n';
/** A workbook of these sheets, by the library that reads it. */
function book(...names) { const X = require(path.join(app.ASSETS, 'xlsx.full.min.js')), wb = X.utils.book_new(); for (const n of names) X.utils.book_append_sheet(wb, X.utils.aoa_to_sheet([['ism', 'soni'], ['olma', 5], ['nok', 6]]), n); return X.write(wb, { type: 'buffer', bookType: 'xlsx' }); }
const FAV = 'content://test.files/document/doc', favs = title => `if (!localStorage.getItem('bitik.fav.v1')) localStorage.setItem('bitik.fav.v1', ${JSON.stringify(JSON.stringify([{ id: 'f1', uri: FAV, src: '', name: 'a.docx', mime: '', size: 1, t: 1, title }]))});`;
const edit = async (t, v) => { await t.page.click('td[data-a="B2"]'); await t.page.fill('#cellIn', v); await t.page.click('#cellOk'); };
const top = t => t.page.evaluate(() => { const p = document.querySelectorAll('.pdfpage,.src,.docx p')[0]; return p.getBoundingClientRect().top; });

test('no native bars: the page is as it was, whatever the native side answers', { timeout: 120000 }, async () => {
  for (const answer of [null, 'false', "''", "'none'", "'ALL'", 'true', '(() => { throw new Error("x"); })()']) {
    const t = await start(answer), { page } = t; await t.open('qidiruv.pdf');
    assert.equal(await page.evaluate(() => typeof window.bitikViewer), 'undefined', answer);
    assert.deepEqual(await t.said(...SAYS), [], answer);
    assert.deepEqual(await page.evaluate(() => ({ bar: getComputedStyle(document.querySelector('.v-top')).visibility, pill: document.querySelector('#pgLbl').textContent, menu: document.querySelector('#moreBtn').getAttribute('aria-expanded') })), { bar: 'visible', pill: '1 / 3', menu: 'false' });
    await page.click('#moreBtn'); assert.equal(await page.locator('.vs-row').count(), 7); await page.keyboard.press('Escape');
    await page.keyboard.press('Control+f'); assert.ok(await page.isVisible('#findIn')); await page.context().close();
  }
});


test('the facts of every kind of document are those of viewer.tsv', { timeout: 240000 }, async () => {
  const t = await start(), { page } = t;
  // the first of a document comes before the native side shows the page, and is complete
  await t.open('qidiruv.pdf'); const s = await t.said(), first = s.findIndex(x => x[0] === 'viewerFacts'); assert.ok(first >= 0 && first < s.findIndex(x => x[0] === 'documentIsShown'));
  like(JSON.parse(s[first][2]), 'pdf, loading'); like(await t.facts(), 'pdf'); assert.equal((await t.facts()).name, 'qidiruv.pdf');
  assert.deepEqual((await t.tell('facts')).map(r => r[0]), JSON.parse(of('about')[0][0]).map(r => r[0]));
  await t.give('eski.doc', oldWord('bir\nikki\nuch')); like(await t.facts(), 'doc');

  await t.give('hisob.xlsx', book('Yanvar', 'Fevral')); assert.equal((await t.facts()).edit, 'cells'); await t.tell('row', 'edit'); await edit(t, '7'); await t.tell('tab', 1);
  like(await t.facts(), 'sheet'); assert.deepEqual((await t.facts()).foot, { tabs: ['Yanvar', 'Fevral'], at: 1 });
  const keep = async () => { const { ask } = await t.facts(); await t.tell('answer', { no: ask.no, value: 'keep' }); assert.equal((await t.facts()).ask, null); return ask.no; };
  await t.tell('leave'); like(await t.facts(), 'sheet, unsaved'); const one = await keep();
  await page.click('#editDone'); like(await t.facts(), 'sheet, unsaved again'); assert.equal(await keep(), one + 1, 'each question has a number');
  const d = await t.d(); await t.give('yangi.txt', 'yangi', { wait: false }); like(await t.facts(), 'sheet, another file'); assert.equal(await t.d(), d, 'until the answer the table is the open document'); await keep();
  await page.click('td[data-a="B2"]'); await page.fill('#cellIn', '=SUM('); await t.tell('leave'); like(await t.facts(), 'sheet, half a formula');
  const { ask } = await t.facts(); await t.tell('answer', { no: ask.no, value: 'drop' }); like(await t.facts(), 'sheet, unsaved after the formula'); assert.equal((await t.facts()).ask.no, ask.no + 1);
  await t.tell('answer', { no: ask.no + 1, value: 'drop' }); assert.ok(await page.isHidden('#viewer'));

  await t.open('data.json'); like(await t.facts(), 'json');
  await t.give('voqealar.ndjson', '{"a":1}\n{"a":2}\n'); await t.tell('foot', 'raw'); await t.tell('foot', 'wrap'); like(await t.facts(), 'ndjson'); assert.equal((await t.facts()).tag, 'NDJSO');
  await t.give('sahifa.html', '<p>salom</p>'); like(await t.facts(), 'html'); await t.tell('foot', 'src'); like(await t.facts(), 'html, its source');
  await t.give('royxat.csv', table); like(await t.facts(), 'csv');
  await t.open('taqdimot.pptx'); like(await t.facts(), 'pptx'); await t.open('xat.rtf'); like(await t.facts(), 'rtf');
  await t.open('parol.pdf'); like(await t.facts(), 'pdf, its password is asked for');
  await t.open('buzuq.docx'); like(await t.facts(), 'docx that could not be opened'); page.errors.length = 0;          // the library says on the console what it could not read
  await t.give('rasm.heic', 'bu rasm emas'); like(await t.facts(), 'photo that could not be opened');
  await t.give('reja.mpp', Buffer.from([0, 1, 2, 0])); like(await t.facts(), 'project plan');
  await t.give('katta.xlsx', 'x', { size: 500 * 1024 * 1024 }); like(await t.facts(), 'file too large'); page.errors.length = 0;
  // the phone's player is there from here on: until now this native side had none
  await page.evaluate(() => { window.__played = []; BitikAndroid.playMedia = token => { window.__played.push(token); return true; }; });
  await t.give('yozuv.mp3', 'bu ovoz emas'); like(await t.facts(), 'sound that is not played here'); assert.deepEqual(await page.evaluate(() => window.__played), []);
  await t.give('kino.mp4', 'x'); like(await t.facts(), "video for the phone's player"); assert.deepEqual(await page.evaluate(() => window.__played), ['token-kino.mp4'], 'and it plays at once');
  await t.open('foto-kichik.jpg'); like(await t.facts(), 'photo');
  await t.tell('full', true); await t.open('arxiv.zip'); like(await t.facts(), 'archive');
  const before = await t.d(); await page.getByText('readme.txt', { exact: true }).click(); await t.until(() => document.querySelector('.src')); like(await t.facts(), 'entry'); assert.ok(await t.d() > before);
  const inside = await t.d(); await t.tell('leave'); await t.until(() => document.querySelector('.arc-list')); like(await t.facts(), 'archive', 'back in the archive'); assert.ok(await t.d() > inside, 'a new number there too');
  // back in the list, the card that was there is nobody's place any more
  await t.give('aralash.tar', tar([{ name: 'belgi.bin', data: Buffer.from([0, 1, 2, 0, 255, 0, 7, 8]) }])); await t.tell('full', false); await page.click('.arc-list li'); await page.waitForSelector('.info-card'); like(await t.facts(), 'entry that is not shown');
  for (const [html, is] of [['<div class="loading"></div>', 'open'], ['<form class="pw"></form>', 'password'], ['<div class="gut"></div>', 'doc']]) { await page.evaluate(h => { document.querySelector('#vbody').innerHTML = h; }, html); assert.deepEqual((await t.facts()).place, { is }); }
  await t.tell('leave'); await t.until(() => document.querySelector('.arc-list')); assert.deepEqual((await t.facts()).place, { is: 'list' });
  await t.end();

  const u = await start("'all'", { touch: true, colorScheme: 'dark', seed: favs('Ijara') + `localStorage.setItem('bitik.night', '1');` });
  await u.open('oqish.docx', { name: 'Şartnoma.docx', uri: FAV }); await u.tell('read', { step: 1 }); await u.tell('read', { mode: 'page' }); like(await u.facts(), 'docx'); assert.equal((await u.facts()).title, 'Ijara'); assert.equal((await u.facts()).read.size, 115);
  await u.tell('read', { mode: 'read' }); await u.open('uzun.docx', { name: 'Şartnoma.docx', uri: FAV }); await u.facts();
  await app.pinch(u.page, 210, 400, 120, 160, { release: false }); const long = await u.facts(); like({ ...long, meta: [...long.meta, ['{n} sahifa', { n: 7 }]] }, 'docx, pinched');          // the long sample is one section, so it has no number of pages
  assert.equal((await u.facts()).read.preview, 130);
  await app.liftFingers(u.page); await u.until(() => JSON.parse(window.__heard.filter(x => x[0] === 'viewerFacts').pop()[2]).read.size === 130); assert.deepEqual((await u.facts()).read, { mode: 'read', size: 130, modes: true, busy: false, preview: 0 });
  assert.ok((await u.said('viewerFacts')).some(x => JSON.parse(x[2]).read && JSON.parse(x[2]).read.busy), 'a long document says that it is being laid out');
  await u.end();
  assert.deepEqual(Object.keys(FACTS).filter(k => !used.has(k)), [], 'records that no page sends');
});

test('what is too long is cut by the page, and never in the middle of a character', { timeout: 60000 }, async () => {
  const t = await start("'none'"), smile = '😀';
  const cut = await t.page.evaluate(smile => {
    const said = [], me = { no: 0 }, long = n => 'x'.repeat(n - 1) + smile + 'y', facts = { look: 'bar', token: 't'.repeat(301), full: false, tag: 'ABCDEFG', fam: 'pdf', name: long(300), title: long(300), meta: [long(100), { key: 'k', vars: { a: long(300), b: 5, c: 1, d: 2, e: 3 } }, ...Array(20).fill('z')],
      edit: '', rows: ['info', 'share', 'save', 'find'], on: ['land', 'fav'], pages: 5e6, place: { is: 'card', says: Array(9).fill({ key: 'k', vars: { a: long(300) } }), size: long(100), acts: ['share'] }, foot: { tabs: Array(1200).fill(long(100)), at: 1100 }, read: null };
    const b = window.BitikViewerBars({ nativeViewer: () => 'parts', viewerFacts: (d, j) => said.push(JSON.parse(j)), viewerSay: (...a) => said.push(a) }, { doc: () => me, facts: () => facts, log() {}, about: () => Array(50).fill([long(100), long(300)]) });
    b.opened(me); const about = window.bitikViewer(me.no, 'facts', null); b.closed(); b.say({ key: 'k', vars: { s: long(300) } }); return { f: said[0], about, say: JSON.parse(said[1][2]) };
  }, smile);
  const { f } = cut, whole = (s, max) => { assert.equal(s.length, max - 1, 'one less than half a character'); assert.match(s, /^x+$/); };
  whole(f.name, LIMIT.name); whole(f.title, LIMIT.title); whole(f.meta[0], LIMIT.piece); whole(f.meta[1][1].a, LIMIT.value); whole(f.foot.tabs[0], LIMIT.sheet); whole(f.place.size, LIMIT.piece); whole(f.place.says[0][1].a, LIMIT.value); assert.equal(f.place.says.length, LIMIT.says); whole(cut.about[0][0], LIMIT.aboutName); whole(cut.about[0][1], LIMIT.aboutValue); whole(cut.say.s, LIMIT.value);
  assert.deepEqual([f.meta.length, Object.keys(f.meta[1][1]).length, f.foot.tabs.length, f.foot.at, f.tag.length, f.pages, cut.about.length, f.token], [LIMIT.meta, LIMIT.values, LIMIT.sheets, LIMIT.sheets - 1, LIMIT.tag, LIMIT.pages, LIMIT.about, '']);
  assert.deepEqual([f.rows, f.on], [['find', 'save'], ['land', 'fav']]);
  await t.page.context().close();
});

/* What a card says was a finished sentence; now it is keys, and the reader must not see a difference. The words are those of 3.15.0. */
test('the page\'s own card says what it said, in every language, also when that changes while it is open', { timeout: 90000 }, async () => {
  const t = await start("'none'"), { page } = t, D = (() => { const w = {}; new Function('window', fs.readFileSync(path.join(ROOT, 'web', 'i18n-dict.js'), 'utf8'))(w); return w.BITIK_DICT; })();
  const says = () => page.evaluate(() => { const p = document.querySelector('.info-card p'); return p.innerText.split('\n'); }), into = async l => { await page.evaluate(l => window.I18N.setLang(l), l); await page.waitForTimeout(80); };
  const both = 'Bu turdagi faylni içida körsatib bölmaydi — uni Microsoft ilovasida oçing.', large = 'Fayl juda katta ({s}): uni içida oçiş uçun telefon xotirasi yetmaydi. «Boşqa ilovada oçiş»ni tanlang.';
  for (const [name, more, words] of [
    ['a.mpp', {}, d => d('Project rejasi') + '. ' + d(both)], ['b.pub', {}, d => d('Publisher naşri') + '. ' + d(both)], ['c.bin', {}, d => d('Bu turdagi faylni içida körsatib bölmaydi.')],
    ['d.xlsx', { size: 500 * 1024 * 1024 }, d => d(large).replace('{s}', '500 MB')], ['e.zip', {}, d => d('Arxivni oçib bölmadi: fayl buzilgan yoki bu arxiv turi qöllab-quvvatlanmaydi.')],
    ['f.mp3', {}, d => d('Bu audio yoki videoni içki pleyer öqiy olmadi.')], ['g.heic', {}, d => d('HEIC rasm formatini bu yerda körsatib bölmaydi. «Boşqa ilovada oçiş»ni tanlang.')], ['h.png', {}, d => d('Rasmni oçib bölmadi.')],
  ]) {
    await into('uz'); await t.give(name, Buffer.from([0, 1, 2, 0]), more); await page.waitForSelector('.info-card');
    const size = more.size ? '500 MB' : '4 B'; assert.deepEqual(await says(), [words(k => k), size], name);
    for (const l of ['ru', 'en', 'kaa']) { await into(l); assert.deepEqual(await says(), [words(k => D[l][k]), size], `${name}, ${l}`); }
    await into('uzc'); assert.match((await says())[0], /[а-я]{4}/, name); assert.doesNotMatch((await says())[0], /[şçöğ]/, name);
  }
  page.errors.length = 0; await page.context().close();
});

test('every key that the page can send is in the dictionary, and no finished sentence is sent', () => {
  const js = /<script>([^]*?)<\/script>/.exec(WEB)[1], calls = parser.calls(js), at = new Map(), noKey = [];
  for (const [name, line, texts, made] of calls) if (['K', 'toast', 'arcToast'].includes(name)) {
    for (const k of texts) at.set(k, line);
    if (made && name !== 'toast' && name !== 'arcToast') noKey.push(js.split('\n')[line - 1].trim().slice(0, 14));
  }
  assert.deepEqual(noKey, ['const metaOf =', 'VIEW.office = '], 'a key is written where it is used; the only other ones are the kinds of files, below');
  assert.ok(at.size > 30, 'only ' + at.size); assert.deepEqual([...at].filter(([k]) => !KEYS.has(k)), []);
  assert.deepEqual([...js.replace(/\$\{[^{}]*\}/g, '').matchAll(/\b(?:toast|setMeta)\((?:me, )?(?:T\(|`[^`]*[a-zöğşç]{4})/g)].map(m => m[0]), [], 'K(key, values), so that the native side can say it in its own language');
  const FAMILIES = [.../const FAM = \{([^]*?)\n\};/.exec(js)[1].matchAll(/name:'([^']+)'/g)].map(m => m[1]); assert.equal(FAMILIES.length, 10);
  const OFFICE = [.../const OFFICE_NAMES = \{([^]*?)\};/.exec(js)[1].matchAll(/:'([^']+)'/g)].map(m => m[1]); assert.ok(OFFICE.length > 15); assert.deepEqual(OFFICE.filter(n => !KEYS.has(n)), []);
  assert.deepEqual([...js.matchAll(/viewUnknown\(me, (?!K\(|\.\.\.says\)\{|errorText\(|\/HEIC\/\.test\(e\.message\) \? K\()/g)].map(m => js.slice(m.index, m.index + 60)), [], 'a card is told keys');
  assert.deepEqual(FAMILIES.filter(n => !KEYS.has(n)), ['Word', 'Excel', 'PowerPoint', 'PDF'].filter(n => !KEYS.has(n)));
});

test('every command of viewer.tsv is carried out, and one for another document does nothing', { timeout: 240000 }, async () => {
  const t = await start("'all'", { seed: favs('Ijara') }), { page } = t, done = [];
  const all = of('tell'), get = (what, n = 0) => { const r = all.filter(x => x[0] === what)[n]; assert.ok(r, what); done.push(r); return r; };
  // the text of the record is run past the policy of the page, which has no eval: evaluateJavascript goes the same way
  const cdp = await page.context().newCDPSession(page), js = async s => { const { result, exceptionDetails } = await cdp.send('Runtime.evaluate', { expression: s, returnByValue: true }); assert.ok(!exceptionDetails, s); return result.value; };
  const go = async (what, n = 0, d) => js(get(what, n)[1].replace('1700000000001', String(d || await t.d())));
  const text = Array.from({ length: 400 }, (_, i) => 'qator ' + i + (i === 300 ? ' "qaror" \u2028\\' : '')).join('\n');

  await t.open('qidiruv.pdf'); const old = await t.d(); await t.open('kitob.pdf'); const f = await t.facts(); await t.forget();
  const state = () => page.evaluate(() => [document.querySelector('#viewer').className, document.querySelector('#findBar').hidden, document.querySelector('#vbody').scrollTop, localStorage.getItem('bitik.fav.v1'), document.querySelector('#vName').textContent, document.querySelector('#zHud').textContent]);
  const was = await state();
  for (const r of all) if (!['room', 'undo'].includes(r[0])) assert.equal(await js(r[1].replace('1700000000001', String(old))), false, r[0] + ' for the document before');
  assert.equal(await t.tell('nothing'), false); assert.equal(await t.tell('__proto__'), false);
  assert.deepEqual(await state(), was); await page.waitForTimeout(300); assert.deepEqual(await t.said(...SAYS), []);

  assert.equal(await go('full'), true); assert.equal((await t.facts()).full, true); await t.tell('full', false);
  assert.ok(f.pages >= 12); assert.equal(await go('page'), true); await t.until(() => window.__said.some(x => x[0] === 'viewerPage' && x[2] === 12));
  await go('row'); assert.equal(await page.evaluate(() => { const r = document.querySelector('.pdfpage').getBoundingClientRect(); return r.width > r.height; }), true, 'turned');
  await go('zoom'); assert.equal(await page.evaluate(() => window.__bitikViewer.zoom()), 1); await t.tell('zoom', 1); assert.equal(await page.evaluate(() => window.__bitikViewer.zoom()), 1.25);
  assert.equal((await go('facts'))[0][1], 'kitob.pdf');
  await go('room'); await go('night'); assert.equal(await page.evaluate(() => localStorage.getItem('bitik.night')), '1'); await t.tell('night', false); assert.equal(await page.evaluate(() => localStorage.getItem('bitik.night')), '0');

  await go('name', 0); await t.until(() => window.__said.some(x => x[0] === 'viewerSay' && x[2] === 'Tanlanganlarga qöşildi')); assert.deepEqual([(await t.facts()).title, (await t.facts()).on], ['Ijara', ['fav']]);
  await go('name', 1); assert.deepEqual([(await t.facts()).title, (await t.facts()).rows.includes('name')], ['', true]);
  await t.tell('row', 'unfav'); assert.ok(!(await t.facts()).on.includes('fav')); const before = await page.evaluate(() => localStorage.getItem('bitik.fav.v1'));
  await t.tell('name', { as: 'rename', text: 'Qaytmasin' }); assert.equal(await page.evaluate(() => localStorage.getItem('bitik.fav.v1')), before, 'a favourite that is gone does not come back with a new name');
  const [, no, , , action] = (await t.said('viewerSay')).pop(); assert.equal(action, 'undo');
  assert.equal(await js(get('undo')[1].replace(',8)', `,${no + 50})`)), false, 'no such toast'); assert.equal(await js(all.find(r => r[0] === 'undo')[1].replace(',8)', `,${no})`)), true); assert.ok((await t.facts()).on.includes('fav'));

  await t.give('uzun.txt', text); await go('find'); await t.until(() => window.__said.some(x => x[0] === 'viewerFound' && x[3] === 'done')); assert.deepEqual((await t.said('viewerFound')).pop().slice(2), [4, 'done', 1, 1]);
  await go('step'); await go('findEnd'); assert.ok(await page.evaluate(() => document.querySelector('#findBar').hidden));
  await t.open('data.json'); await t.tell('foot', 'raw'); await go('foot'); assert.deepEqual((await t.facts()).foot.seg[0], ['pretty', true]);
  await t.give('uch.xlsx', book('A', 'B', 'C')); await go('tab'); assert.equal((await t.facts()).foot.at, 2);
  await t.open('oqish.docx'); await go('read', 0); assert.equal((await t.facts()).read.mode, 'page'); await t.tell('read', { mode: 'read' }); await t.facts(); await go('read', 1); assert.equal((await t.facts()).read.size, 115);
  await t.give('a.csv', table); await t.tell('row', 'edit'); await edit(t, '9'); await t.tell('leave'); const { ask } = await t.facts();
  await js(get('answer')[1].replace('1700000000001', String(await t.d())).replace('"no":3', `"no":${ask.no}`)); assert.equal((await t.facts()).ask, null); assert.equal(await page.textContent('td[data-a="B2"]'), '9');
  await t.open('qidiruv.pdf', { wait: false }); const q = (await t.facts()).ask; await t.tell('answer', { no: q.no, value: 'drop' }); await t.drawn();
  await go('leave'); assert.ok(await page.isHidden('#viewer')); assert.equal((await t.said()).pop()[0], 'homeIsWanted');
  assert.deepEqual(all.filter(r => !done.includes(r)).map(r => r[0]), [], 'commands that were not tried');
  await t.end();
});

test('a question: only its own number and answers count, and it is taken back when nobody needs it any more', { timeout: 120000 }, async () => {
  const t = await start(), { page } = t; await t.give('a.csv', table); await t.tell('row', 'edit'); assert.equal((await t.facts()).edit, 'save'); await edit(t, '7');
  const cell = () => page.evaluate(() => { const c = document.querySelector('td[data-a="B2"]'); return c && c.textContent; }), asked = async () => (await t.facts()).ask;
  await t.tell('leave'); let q = await asked(); assert.equal(await page.locator('.dlg-back').count(), 0, 'the window is native');
  await t.tell('answer', { no: q.no + 1, value: 'drop' }); await t.tell('answer', { no: q.no, value: 'edit' }); await t.tell('answer', { no: q.no, value: 'constructor' }); assert.deepEqual(await asked(), q); assert.equal(await cell(), '7');
  assert.equal(await page.evaluate(() => window.bitikBack()), true); assert.equal(await asked(), null, 'Back is "Bekor qiliş"'); assert.equal(await cell(), '7');
  await t.tell('answer', { no: q.no, value: 'drop' }); assert.equal(await cell(), '7', 'an old number');
  // saved while the question about the next file is there: it is answered by that
  await t.tell('row', 'edit'); await t.until(() => window.__said.some(x => x[0] === 'saveFile')); await t.give('yangi.txt', 'yangi', { wait: false }); q = await asked(); assert.equal(q.of, 'open');
  await page.evaluate(() => window.bitikSaved(true, 'a.csv')); await t.drawn(); const f = await t.facts(); assert.deepEqual([f.name, f.ask], ['yangi.txt', null]);
  assert.deepEqual((await t.said('viewerSay')).pop().slice(2, 4), ['«{s}» saqlandi', '{"s":"a.csv"}']);
  // "save" writes, and what was wanted follows when it is written
  await t.give('b.csv', table); await t.tell('row', 'edit'); await edit(t, '8'); await t.forget(); await t.tell('leave'); q = await asked(); await t.tell('answer', { no: q.no, value: 'save' }); assert.equal(await asked(), null);
  await t.until(() => window.__said.some(x => x[0] === 'saveFile')); assert.ok(await page.isVisible('#viewer')); await page.evaluate(() => window.bitikSaved(true, 'b.csv')); assert.ok(await page.isHidden('#viewer'));
  // "Tahrirlaş": the cell has the keyboard; Home takes a question back
  await t.give('c.csv', table); await t.tell('row', 'edit'); await page.click('td[data-a="B2"]'); await page.fill('#cellIn', '=1+'); await t.tell('leave'); q = await asked(); assert.deepEqual([q.q, q.of], ['formula', '']);
  await page.evaluate(() => document.activeElement.blur()); await t.tell('answer', { no: q.no, value: 'edit' }); assert.deepEqual(await page.evaluate(() => [document.activeElement.id, document.activeElement.value]), ['cellIn', '=1+']);
  await t.tell('leave'); assert.ok(await asked()); await page.evaluate(() => window.bitikHome()); assert.equal(await asked(), null); assert.ok(await page.isVisible('#viewer'));
  await t.end();
});

test('toasts: each with a number, a key and its values; "Qaytariş" works over the next document, not after Home has it', { timeout: 90000 }, async () => {
  const t = await start("'all'", { seed: favs('Ijara'), lang: 'ru' }), { page } = t, titles = () => page.evaluate(() => JSON.parse(localStorage.getItem('bitik.fav.v1')).map(f => f.title));
  await t.open('qidiruv.pdf', { uri: FAV }); await t.tell('row', 'unfav'); const s = (await t.said('viewerSay')).pop(); assert.deepEqual(s.slice(2), ['Tanlanganlardan olib taşlandi', '{}', 'undo', 5000, false]);
  assert.equal(await page.locator('.toast').count(), 0, 'none of its own'); assert.deepEqual(await titles(), []);
  await t.open('data.json'); assert.equal(await t.tell('undo', s[1], 0), true); assert.deepEqual(await titles(), ['Ijara']); assert.equal(await t.tell('undo', s[1], 0), false, 'once');
  await t.open('qidiruv.pdf', { uri: FAV }); await t.tell('row', 'unfav'); const last = (await t.said('viewerSay')).pop()[1]; await t.tell('leave'); assert.match((await t.said('homeIsWanted')).pop()[1], /Ijara/);
  assert.equal(await t.tell('undo', last, 0), false); assert.deepEqual(await titles(), []); await t.end();
});

test('only the windows are native: the page keeps its bars, and holds a toast until the document is drawn', { timeout: 120000 }, async () => {
  const t = await start("'parts'"), { page } = t; const noise = () => crypto.randomBytes(300000).toString('hex'), gz = zlib.gzipSync(tar([{ name: 'a.txt', data: 'butun' }, { name: 'b.txt', data: noise() }, { name: 'c.txt', data: noise() }]));
  await page.evaluate(() => { window.__onSay = (k) => { if (k === 'viewerSay') window.__list = !!document.querySelector('.arc-list'); }; });
  await t.give('x.tar.gz', gz.subarray(0, Math.floor(gz.length * .7)), { external: true }); await t.until(() => window.__said.some(x => x[0] === 'viewerSay')); const s = await t.said('viewerSay');
  assert.deepEqual(s.map(x => x.slice(1)), [[1, 'Arxiv töliq emas: ayrim fayllar yöq yoki oçilmasligi mumkin.', '{}', '', 6000, true]]); assert.equal(await page.evaluate(() => window.__list), true, 'the list was there first');
  await t.open('qidiruv.pdf'); assert.equal(await page.evaluate(() => getComputedStyle(document.querySelector('.v-top')).visibility), 'visible'); assert.equal(await page.getAttribute('#moreBtn', 'aria-expanded'), null);
  await t.forget(); await page.click('#moreBtn'); await page.evaluate(() => { document.querySelector('#vbody').scrollTop = 900; }); await page.waitForSelector('.pgpill.show'); await page.click('#pgPill');
  assert.deepEqual((await t.said('viewerKey')).map(x => x[2]), ['menu', 'page']); assert.equal(await page.locator('.vsheet,.dlg-back').count(), 0); assert.equal(await page.textContent('#pgLbl'), `${(await t.said('viewerPage')).pop()[2]} / 3`);
  // its own find bar, by the native menu or the keyboard; the commands of the other mode do nothing
  await t.tell('row', 'find'); assert.ok(await page.isVisible('#findIn')); await page.fill('#findIn', 'salom'); await page.waitForTimeout(400); assert.deepEqual(await t.said('viewerFound'), []); await page.keyboard.press('Escape'); assert.ok(await page.isHidden('#findBar'));
  assert.deepEqual((await t.said('viewerKey')).map(x => x[2]), ['menu', 'page'], 'this Escape has closed the find bar and is not Back');
  await page.keyboard.press('Control+f'); assert.ok(await page.isVisible('#findIn')); await page.keyboard.press('Escape');
  for (const [w, v] of [['find', { seq: 1, text: 'a' }], ['step', 1], ['findEnd', null], ['room', { top: 90, find: 90, foot: 0, read: 0 }]]) assert.equal(await t.tell(w, v), false, w);
  assert.ok(await page.isHidden('#findBar')); assert.ok(await page.evaluate(() => document.querySelector('.v-top').offsetHeight < 80));
  // full screen: the native side is asked, for a window of its own may be open; the system bars are the page's as ever
  await t.forget(); await page.mouse.click(210, 500); await t.until(() => window.__said.some(x => x[0] === 'viewerTap')); assert.deepEqual(await t.said('setImmersive'), []); await t.tell('full', true); assert.deepEqual((await t.said('setImmersive')).map(x => x[1]), [true]);
  await t.end();
});

/* files are read only when __go() is called, once __wait is there */
const SLOW = `(() => { const f = window.fetch; window.fetch = async (...a) => { const r = await f(...a); if (window.__wait) await window.__wait; return r; }; })();`;
const slowly = t => t.page.evaluate(() => { window.__wait = new Promise(ok => { window.__go = () => { window.__wait = null; ok(); }; }); });
const COPY = 'content://uz.bitik.muharrir.fav/nusxa-1/a.txt', copied = { id: 'f1', uri: COPY, src: FAV, name: 'a.txt', mime: '', size: 1, t: 1, title: 'Ijara', copied: true };

test('only the windows are native: what answers a tap in one of them does not wait for the document, and "Qaytariş" ends before the private copy does', { timeout: 60000 }, async () => {
  const t = await start("'parts'", { seed: SLOW + `if (!localStorage.getItem('bitik.fav.v1')) localStorage.setItem('bitik.fav.v1', ${JSON.stringify(JSON.stringify([copied]))}); window.__gone = []; BitikAndroid.favRemove = u => { window.__gone.push([u, performance.now()]); };` }), { page } = t;
  const keys = async () => (await t.said('viewerSay')).map(x => x[2]), favourites = () => page.evaluate(() => JSON.parse(localStorage.getItem('bitik.fav.v1')).map(f => f.title)), opening = () => page.locator('#vbody .loading').count();
  const HINT = 'Panellarni qaytariş uçun ekranga yana bir marta bosing.', GONE = 'Tanlanganlardan olib taşlandi';
  await slowly(t); await t.open('qidiruv.pdf', { uri: FAV, wait: false }); await t.until(() => window.__said.some(x => x[0] === 'viewerFacts'));
  await t.tell('full', true); assert.deepEqual(await keys(), [], 'nothing native was used yet: it waits');
  assert.equal(await t.tell('row', 'unfav', (await t.d()) - 1), false); assert.deepEqual(await keys(), [], 'a command for another document');
  await t.tell('row', 'unfav'); assert.deepEqual(await keys(), [HINT, GONE], 'at once, and what waited goes first'); assert.equal(await opening(), 1); const [, no, , , action] = (await t.said('viewerSay'))[1]; assert.equal(action, 'undo');
  assert.equal(await t.tell('undo', no, 0), true); assert.deepEqual(await favourites(), ['Ijara']); assert.deepEqual(await page.evaluate(() => window.__gone), []);
  await t.tell('row', 'unfav'); const last = (await t.said('viewerSay')).pop()[1]; await t.until(() => window.__gone.length); assert.equal(await page.evaluate(() => window.__gone[0][0]), COPY.replace('a.txt', 'x'));
  assert.equal(await t.tell('undo', last, 0), false, 'its copy is deleted'); assert.deepEqual(await favourites(), []); assert.equal(await opening(), 1);
  await page.evaluate(() => window.__go()); await t.drawn(); await page.waitForTimeout(600); assert.equal((await keys()).length, 3, 'nothing is said twice');
  // a name given in the native window is answered at once too
  await slowly(t); await t.forget(); await t.open('kitob.pdf', { wait: false }); await t.until(() => window.__said.some(x => x[0] === 'viewerFacts')); await t.tell('name', { as: 'add', text: 'Kitob' });
  await t.until(() => window.__said.some(x => x[0] === 'viewerSay')); assert.equal(await opening(), 1); await page.evaluate(() => window.__go()); await t.drawn(); await t.end();

  // whoever says it: one with an undo does not wait, and takes those before it along
  const u = await start("'none'"), said = await u.page.evaluate(() => {
    const said = [], me = { no: 0 }, facts = { look: 'bar', token: '', full: false, tag: '', fam: 'pdf', name: 'a', title: '', meta: [], edit: '', rows: [], on: [], pages: 0, foot: null, read: null, place: { is: 'open' } };
    const b = window.BitikViewerBars({ nativeViewer: () => 'parts', viewerFacts() {}, viewerSay: (no, key) => said.push(no + key) }, { doc: () => me, facts: () => facts, log() {} });
    b.opened(me); b.say('a'); b.say('b'); const before = said.length; b.say('c', () => {}, 5000); b.say('d'); return [before, ...said];
  });
  assert.deepEqual(said, [0, '1a', '2b', '3c', '4d']); await u.page.context().close();
});

/* Whatever the window hears of as an error is written into the user's journal (Diagnostika). */
const ERRORS = `window.__errors = []; addEventListener('error', e => { window.__errors.push(e.message); });`;
const quiet = async (t, what) => { await t.page.waitForTimeout(150); assert.deepEqual(await t.page.evaluate(() => [window.__errors, BitikErr.entries()]), [[], []], what); };
const height = (t, s) => t.page.evaluate(s => document.querySelector(s).getBoundingClientRect().height, s);

test('a strip that appears has the height of its bar at once, and the journal hears nothing of it', { timeout: 120000 }, async () => {
  const t = await start("'all'", { touch: true, viewport: { width: 320, height: 640 }, seed: L.seed(1) + ERRORS }), { page } = t, room = (top, find) => t.tell('room', { top, find, foot: 0, read: 0 }, 0);
  await room(80, 90); await t.open('kitob.pdf'); await quiet(t, 'the first document'); assert.equal(await height(t, '.v-top'), 80);
  await t.tell('find', { seq: 1, text: '' }); await quiet(t, 'find'); assert.equal(await height(t, '#findBar'), 90);
  await t.tell('full', true); await room(84, 94); await t.tell('full', false); await quiet(t, 'full screen'); assert.deepEqual([await height(t, '.v-top'), await height(t, '#findBar')], [84, 94]);
  await t.tell('findEnd'); await t.tell('full', true); await room(88, 98); await page.evaluate(() => window.bitikBack()); await quiet(t, 'full screen, left with Back'); assert.equal(await height(t, '.v-top'), 88);
  await t.open('foto-kichik.jpg'); await room(92, 98); await quiet(t, 'a photo'); await t.open('data.json'); await quiet(t, 'after a photo'); assert.equal(await height(t, '.v-top'), 92);
  await t.open('foto-kichik.jpg'); await room(96, 98); await t.give('rasm.heic', 'bu rasm emas'); await quiet(t, 'a photo that is none'); assert.equal(await height(t, '.v-top'), 96);
  await t.open('data.json'); await L.setPhone(page, 2); await quiet(t, 'larger text'); assert.equal(await height(t, '.v-top'), 96, 'until the native side has measured again');
  // the page's own find bar becomes higher with a long number, also when it was as high as the native one until then; so does it on a narrower screen
  await room(0, 0); await L.setPhone(page, 1); await L.setPhone(page, 2); await t.tell('find', { seq: 2, text: '' }); const own = await height(t, '#findBar'); await room(0, own + .5); await page.setViewportSize({ width: 240, height: 640 });
  await page.evaluate(() => { document.querySelector('#findCnt').textContent = '100000 / 100000+'; }); await quiet(t, 'a long number of finds'); assert.equal(await height(t, '#findBar'), own);
  assert.ok(await page.evaluate(() => { const f = document.querySelector('#findBar'), h = f.style.height; f.style.height = ''; const free = f.getBoundingClientRect().height; f.style.height = h; return free; }) > own + 1, 'it would have been higher');
  await t.end();
});

test('letters of another size: the strips follow, and a document at its very top stays there', { timeout: 60000 }, async () => {
  const t = await start("'all'", { touch: true, seed: L.seed(1) + ERRORS }), { page } = t, room = top => t.tell('room', { top, find: 0, foot: 0, read: 0 }, 0), at = () => page.evaluate(() => document.querySelector('#vbody').scrollTop);
  await t.open('kitob.pdf'); await page.waitForTimeout(300); const h = await height(t, '.v-top'), gap = await top(t) - h; assert.equal(await at(), 0);
  await room(h + 30); assert.equal(await height(t, '.v-top'), h + 30); assert.equal(await at(), 0); assert.ok(Math.abs(await top(t) - gap - h - 30) <= 1, 'the first line is under the bar, not behind it');
  await room(h - 20); assert.equal(await at(), 0); await room(0); assert.equal(await height(t, '.v-top'), h - 20);
  await L.setPhone(page, 2); const large = await height(t, '.v-top'); assert.ok(large > h - 19, 'the height of its own: ' + large); assert.equal(await page.evaluate(() => document.querySelector('.v-top').style.height), ''); assert.equal(await at(), 0);
  // in the middle of it the text stays where it is on the screen
  await page.evaluate(() => { document.querySelector('#vbody').scrollTop = 700; }); await page.waitForTimeout(300); const was = await top(t); await room(large + 25); assert.ok(Math.abs(await top(t) - was) <= 1); assert.equal(await at(), 725);
  // null says nothing: what was measured still holds
  assert.equal(await t.tell('room', null, 0), true); await t.open('data.json'); assert.equal(await height(t, '.v-top'), large + 25); await quiet(t); await t.end();
});

test('full screen and the room under the native bars: the text stays where it is', { timeout: 120000 }, async () => {
  const t = await start(), { page } = t; await t.open('kitob.pdf'); await page.evaluate(() => { document.querySelector('#vbody').scrollTop = 1500; }); await page.waitForTimeout(300);
  const strip = s => page.evaluate(s => document.querySelector(s).getBoundingClientRect().height, s), at = await top(t), h = await strip('.v-top');
  assert.ok(h > 40, 'an empty strip as high as the bar'); assert.deepEqual(await page.evaluate(() => ['.v-top', '#backBtn', '#moreBtn'].map(s => getComputedStyle(document.querySelector(s)).visibility)), ['hidden', 'hidden', 'hidden']); assert.equal(await page.locator('.pgwrap').count(), 0);
  const same = async (what) => assert.ok(Math.abs(await top(t) - at) <= 1, what + ': ' + (await top(t) - at));
  await t.forget(); await page.mouse.click(210, 500); await page.waitForTimeout(200); assert.deepEqual(await t.said('viewerTap'), [], 'not before a second tap could have come'); await t.until(() => window.__said.some(x => x[0] === 'viewerTap')); assert.equal((await t.facts()).full, false, 'the native side decides');
  await t.tell('full', true); await same('full'); assert.equal((await t.facts()).full, true); assert.deepEqual(await t.said('setImmersive'), []); assert.deepEqual((await t.said('viewerSay')).map(x => x[2]), ['Panellarni qaytariş uçun ekranga yana bir marta bosing.']);
  await t.tell('full', false); await same('back');
  const room = (top, find = 0) => t.tell('room', { top, find, foot: 0, read: 0 }, 0);
  await room(h + .8); assert.equal(await strip('.v-top'), h, 'less than a pixel is not worth a movement'); await room(0); assert.equal(await strip('.v-top'), h, 'nothing is said of it');
  await room(h + 20, 90); assert.equal(await strip('.v-top'), h + 20); await same('a higher bar'); await t.tell('find', { seq: 1, text: '' }); await page.waitForTimeout(100); assert.equal(await strip('#findBar'), 90); await t.tell('findEnd');
  await t.open('foto-kichik.jpg'); await page.waitForTimeout(200); assert.ok(await page.evaluate(() => document.querySelector('.imgstage').getBoundingClientRect().top === document.querySelector('#viewer').getBoundingClientRect().top), 'no room over a photo');
  await t.open('data.json'); assert.equal(await strip('.v-top'), h + 20, 'what was measured holds for the next document');
  await t.end();
});

test('find: the word comes from outside, each answer has the number of the last question', { timeout: 120000 }, async () => {
  const t = await start(), { page } = t; await t.open('qidiruv.pdf'); const found = async () => { await page.waitForTimeout(500); return (await t.said('viewerFound')).map(x => x.slice(2)); };
  await page.keyboard.press('Control+f'); assert.deepEqual((await t.said('viewerKey')).pop()[2], 'find'); assert.ok(await page.evaluate(() => document.querySelector('#findBar').hidden), 'the native side opens it');
  await t.tell('find', { seq: 7, text: '' }); assert.deepEqual(await found(), [], 'nothing to look for'); assert.equal(await page.evaluate(() => document.querySelector('#findBar').hidden), false); assert.notEqual(await page.evaluate(() => document.activeElement.id), 'findIn');
  await t.tell('find', { seq: 8, text: 'kelishuv' }); const a = await found(), [, , , all] = a[a.length - 1]; assert.ok(all > 1); assert.equal(a[0][1], 'busy'); assert.ok(a.every(x => x[0] === 8)); assert.deepEqual(a.pop(), [8, 'done', 1, all]);
  await t.tell('step', -1); assert.deepEqual((await found()).pop(), [8, 'done', all, all]); await t.tell('step', 1); assert.deepEqual((await found()).pop(), [8, 'done', 1, all]);
  await t.tell('find', { seq: 9, text: 'bunday söz yöq' }); assert.deepEqual((await found()).pop(), [9, 'done', 0, 0]);
  // the text is another one: the page looks again by itself
  await t.open('data.json'); await t.tell('find', { seq: 10, text: '{' }); await found(); await t.forget(); await t.tell('foot', 'raw'); const again = await found(); assert.ok(again.length >= 1 && again.every(x => x[0] === 10), JSON.stringify(again));
  await t.open('oqish.docx'); assert.equal(await page.evaluate(() => document.querySelector('#findBar').hidden), true, 'closed in a new document');
  await t.forget(); await page.keyboard.press('Escape'); assert.deepEqual((await t.said('viewerKey')).map(x => x[2]), ['escape']); await t.open('skaner.pdf'); await t.tell('find', { seq: 11, text: 'a' }); await found(); assert.match((await t.said('viewerSay')).pop()[2], /skanerlangan/);
  await t.end();
});

test('the number of the page: a number, also for turning and searching, and the sign stays while pages move', { timeout: 60000 }, async () => {
  const t = await start(), { page } = t; await t.open('kitob.pdf'); assert.deepEqual((await t.said('viewerPage')).map(x => x.slice(2)), [[1, true]]);
  await t.tell('page', 5); assert.equal((await t.said('viewerPage')).pop()[2], 5); await t.tell('page', 0); await t.tell('page', 9999); await t.tell('page', null); assert.equal((await t.said('viewerPage')).pop()[2], 5);
  await t.tell('row', 'rot'); await page.waitForTimeout(400); assert.equal((await t.said('viewerPage')).pop()[2], 5, 'turned, and still on that page');
  await page.waitForTimeout(400); await t.forget(); for (let i = 0; i < 12; i++) { await page.evaluate(() => { document.querySelector('#vbody').scrollTop += 2; }); await page.waitForTimeout(60); }
  await page.waitForTimeout(400); const n = (await t.said('viewerPage')).length; assert.ok(n >= 2 && n <= 6, 'again now and then, not with every step: ' + n);
  // From rest: the last word of before may have been said 300 ms after the last step, and holds the next one back as long again. And each step is waited for until the page has heard of it: a busy
  // machine draws no frame in 60 ms, and two steps before one frame are one.
  await page.waitForTimeout(700); await t.forget(); await page.evaluate(async () => {
    const box = document.querySelector('#vbody'), frame = () => new Promise(requestAnimationFrame);
    for (let i = 0; i < 2; i++) { const heard = new Promise(r => box.addEventListener('scroll', r, { once: true })); box.scrollTop += 2; await heard; await frame(); await frame(); }
  }); await page.waitForTimeout(500);
  assert.equal((await t.said('viewerPage')).length, 2, 'the last step is said too: the sign goes a while after that'); await t.end();
});

test('facts: once in a frame at most, not at all when nothing has changed, and also when there are no frames', { timeout: 60000 }, async () => {
  const t = await start(), { page } = t; await t.open('data.json'); await t.facts(); await t.forget(); const d = await t.d();
  await page.evaluate(d => { for (const x of ['raw', 'wrap', 'pretty', 'raw']) window.bitikViewer(d, 'foot', x); window.bitikViewer(d, 'full', true); }, d); await page.waitForTimeout(400); assert.equal((await t.said('viewerFacts')).length, 1);
  await page.evaluate(d => { window.bitikViewer(d, 'full', false); window.bitikViewer(d, 'full', true); }, d); await page.waitForTimeout(400); assert.equal((await t.said('viewerFacts')).length, 1, 'the same as before');
  await page.evaluate(d => { window.requestAnimationFrame = () => 0; window.bitikViewer(d, 'full', false); }, d); await page.waitForTimeout(400); assert.equal((await t.said('viewerFacts')).length, 2, 'the app is out of sight');
  await t.end();
});

test('facts: also after a change of the theme and of night reading, whoever has changed it', { timeout: 60000 }, async () => {
  const t = await start("'all'", { colorScheme: 'light' }), { page } = t, night = async () => { const f = await t.facts(); return [f.rows.includes('night'), f.on.includes('night')]; };
  await t.open('kitob.pdf'); assert.deepEqual(await night(), [false, false]);
  await page.emulateMedia({ colorScheme: 'dark' }); assert.deepEqual(await night(), [true, false]);
  await page.evaluate(() => document.dispatchEvent(new CustomEvent('bitik:night', { detail: { on: true } }))); assert.deepEqual(await night(), [true, true]);
  await page.emulateMedia({ colorScheme: 'light' }); assert.deepEqual(await night(), [false, false]); await t.end();
});

test('keys and taps that are not for the native side', { timeout: 60000 }, async () => {
  const t = await start(), { page } = t; await t.give('a.csv', table); await t.tell('row', 'edit'); await page.click('td[data-a="B2"]'); await page.fill('#cellIn', '7'); await t.forget();
  await page.keyboard.press('Escape'); assert.ok(await page.isHidden('#cellIn'), 'it leaves the cell'); assert.deepEqual(await t.said('viewerKey'), []); await page.waitForTimeout(100); await page.keyboard.press('Escape'); assert.deepEqual((await t.said('viewerKey')).map(x => x[2]), ['escape'], 'and only the next one is Back');
  await page.keyboard.up('Escape'); await t.forget(); for (let i = 0; i < 4; i++) await page.keyboard.down('Escape'); await page.keyboard.up('Escape');
  assert.deepEqual((await t.said('viewerKey')).map(x => x[2]), ['escape'], 'held, it closes one thing');
  // "Hujjatdan qidiriş" is the native side's own there
  await t.open('kitob.pdf'); await t.forget(); await t.tell('row', 'find'); assert.deepEqual(await t.said('viewerKey'), []); assert.ok(await page.isHidden('#findBar'));
  // a tap waits 320 ms for a second one: by then another document may be here
  await page.mouse.click(210, 500); await t.give('b.txt', 'salom'); await page.waitForTimeout(500); assert.deepEqual(await t.said('viewerTap'), []); await page.mouse.click(210, 500); await page.waitForTimeout(500); assert.equal((await t.said('viewerTap')).length, 1);
  await t.end();
});

test('a document that was left says nothing about the next one', { timeout: 60000 }, async () => {
  const t = await start(), { page } = t; await t.open('kitob.pdf', { wait: false }); await t.give('a.txt', 'salom'); const f = await t.facts(); assert.equal(f.name, 'a.txt');
  const d = await t.d(), of = (await page.evaluate(() => window.__heard)).filter(x => x[0].startsWith('viewer')); assert.ok(of.filter(x => x[1] === d).every(x => x[0] !== 'viewerPage')); assert.ok(d - of[0][1] === 1 && of[0][1] > Date.now() - 60000 && of[0][1] <= Date.now(), 'the numbers begin with the clock');
  await page.evaluate(() => window.bitikBack()); await t.forget(); await page.waitForTimeout(400); assert.deepEqual(await t.said(...SAYS), []); assert.equal(await t.tell('full', true, d), false, 'closed'); await t.end();
});

test('the bar at the bottom and the reading buttons are native too: the page leaves them their room and shows none of its own', { timeout: 60000 }, async () => {
  const t = await start("'all'", { seed: ERRORS }), { page } = t, foot = () => page.evaluate(() => { const f = document.querySelector('#vfoot'); return [getComputedStyle(f).visibility, f.getBoundingClientRect().height]; });
  const room = (foot, read = 0) => t.tell('room', { top: 0, find: 0, foot, read }, 0), end = () => page.evaluate(() => document.querySelector('#vbody > .zwrap').style.marginBottom);
  await t.open('data.json'); const [seen, own] = await foot(); assert.equal(seen, 'hidden'); assert.ok(own > 30);
  await room(own + .8); assert.equal((await foot())[1], own, 'less than a pixel is not worth a movement'); await room(own + 30); assert.deepEqual(await foot(), ['hidden', own + 30]);
  // the next document begins without it: under a workbook there is another bar, and until that one is measured the height is the page's own
  await room(0); await t.give('ikki.xlsx', book('A', 'B')); const [, tabs] = await foot(); assert.ok(tabs > 30 && tabs < own + 20, `${tabs}, and ${own} under a text`);
  await room(tabs + 9); assert.equal((await foot())[1], tabs + 9); await room(0); assert.equal((await foot())[1], tabs, 'nothing is left of what was said before');
  await room(tabs + 9); await t.give('ikki.xlsx', book('A', 'B')); assert.equal((await foot())[1], tabs, 'also when the native side has not said so yet');
  await t.give('bitta.xlsx', book('A')); await room(tabs + 9); assert.equal((await foot())[1], 0, 'one sheet: no bar and no room');
  await room(0, 24); await t.open('oqish.docx'); await page.waitForTimeout(300); assert.ok(await page.isHidden('.rdpill')); assert.equal(await end(), '24px'); await room(0, 0); assert.equal(await end(), '');
  await quiet(t, 'the journal'); await t.end();
});

test('a file from another app has the bar at the bottom and the reading buttons of the page', { timeout: 60000 }, async () => {
  const t = await start("'parts'"), { page } = t; await t.open('data.json'); await page.click('#vfoot [data-m="raw"]'); assert.deepEqual((await t.facts()).foot.seg[1], ['raw', true]);
  const own = await height(t, '#vfoot'); assert.equal(await t.tell('room', { top: 90, find: 90, foot: 90, read: 90 }, 0), false); assert.equal(await height(t, '#vfoot'), own);
  await t.open('oqish.docx'); await page.click('.rdaa'); assert.ok(await page.isVisible('#rdSize')); await t.end();
});

test('night reading while the page keeps the settings itself: the command does what its own switch did', { timeout: 60000 }, async () => {
  for (const answer of ["'all'", "'parts'"]) {
    const t = await start(answer, { seed: "localStorage.setItem('bitik.theme', 'dark');" }), { page } = t, isNight = () => page.evaluate(() => document.querySelector('#viewer').classList.contains('night'));
    await t.open('qidiruv.docx'); assert.ok((await t.facts()).rows.includes('night')); assert.equal(await isNight(), false);
    await t.tell('night', true); assert.equal(await isNight(), true); assert.deepEqual((await t.facts()).on, ['night'], 'the switch in the native menu follows');
    await t.tell('night', false); assert.equal(await isNight(), false); assert.deepEqual((await t.facts()).on, []); await t.end();
  }
});

test('a name does not turn the direction of writing, and the file keeps it', { timeout: 60000 }, async () => {
  const name = 'hisob\u202Efdp.txt', t = await start("'none'"), { page } = t; await t.open('qidiruv.txt', { name }); assert.equal(await page.textContent('#vName'), 'hisobfdp.txt'); await page.evaluate(() => window.bitikBack());
  assert.equal(await page.evaluate(() => JSON.parse(localStorage.getItem('bitik.recent.v1'))[0].name), name); await page.context().close();
});

test('nor does one in an archive, on the card of a file that cannot be shown, on a player or in "Fayl haqida"; the file in the archive still opens', { timeout: 60000 }, async () => {
  const R = '\u202E', wav = Buffer.concat([Buffer.from('RIFF'), Buffer.from([36, 0, 0, 0]), Buffer.from('WAVEfmt '), Buffer.from([16, 0, 0, 0, 1, 0, 1, 0, 0x40, 0x1f, 0, 0, 0x40, 0x1f, 0, 0, 1, 0, 8, 0]), Buffer.from('data'), Buffer.from([0, 0, 0, 0])]);
  const t = await start("'none'"), { page } = t, texts = s => page.locator(s).allTextContents(), body = () => page.textContent('#vbody'), clean = async () => assert.ok(!(await page.evaluate(() => document.body.innerText)).includes('\u202E'));
  await t.give(`x${R}rat.tar`, tar([{ name: `pap${R}ka/hisob${R}fdp.txt`, data: 'butun' }, { name: `pap${R}ka/k${R}m.zzz`, data: Buffer.from([0, 1, 2, 0, 255]) }]));
  assert.deepEqual(await texts('.arc-list b'), ['papka']); assert.deepEqual(await texts('.crumbs button'), ['xrat.tar']); await page.click('.arc-list li');
  assert.deepEqual(await texts('.crumbs button'), ['xrat.tar', 'papka']); assert.deepEqual((await texts('.arc-list b')).sort(), ['hisobfdp.txt', 'km.zzz']); await clean();
  await page.getByText('hisobfdp.txt', { exact: true }).click(); await t.until(() => document.querySelector('.src')); assert.match(await body(), /butun/); assert.match(await page.textContent('#vMeta'), /xrat\.tar/); await clean();
  await page.click('#moreBtn'); await page.click('.vs-row[data-row="info"]'); assert.equal((await texts('.vd-facts dd'))[0], 'hisobfdp.txt'); await page.keyboard.press('Escape'); await page.evaluate(() => window.bitikBack());
  await page.getByText('km.zzz', { exact: true }).click(); await page.waitForSelector('.info-card'); assert.equal(await page.textContent('.info-card b'), 'km.zzz'); await clean();
  // it is saved under the name that it has
  await page.evaluate(() => { window.__names = []; BitikAndroid.saveFile = (...a) => window.__names.push(...a); }); await page.click('.info-card .btn.primary'); await t.until(() => window.__names.length); assert.ok((await page.evaluate(() => window.__names)).includes(`k${R}m.zzz`));
  await t.give(`ov${R}oz.wav`, wav); assert.equal(await page.textContent('.audio-card b, .info-card b'), 'ovoz.wav');
  await page.evaluate(() => { BitikAndroid.playMedia = () => {}; }); await t.give(`ki${R}no.mp4`, 'x'); assert.equal(await page.textContent('.audio-card b'), 'kino.mp4');
  await t.give('varaq.xlsx', book(`Yan${R}var`, 'Fevral')); assert.deepEqual(await texts('#stabs button'), ['Yanvar', 'Fevral']); await page.click('#stabs button:nth-child(2)'); assert.ok(await page.isVisible('td[data-a="B2"]')); await clean();
  await page.evaluate(n => window.bitikSaved(true, n), `a${R}b.csv`); assert.equal(await page.textContent('.toast'), '«ab.csv» saqlandi'); await page.context().close();
});
