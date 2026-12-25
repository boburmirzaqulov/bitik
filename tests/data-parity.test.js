'use strict';
/* The native store (:core:data) must read the page's data as the page does: the same keys, the same fingerprint, the
   same file key ("name|size"), the same lists and the same search results. This file runs the page's own functions,
   cut out of web/index.html and web/mirror.js, over a set of awkward data, and compares what they answer with the
   committed core/data/src/test/resources/web-parity.json, which WebParityTest.kt holds the Kotlin side to.
   Fails when the page has changed: look at the difference, then write the file again with
       BITIK_UPDATE=1 node --test tests/data-parity.test.js
   and make the Kotlin side follow. Needs no browser. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const ROOT = path.join(__dirname, '..');
const FIXTURE = path.join(ROOT, 'core/data/src/test/resources/web-parity.json');
const page = fs.readFileSync(path.join(ROOT, 'web/index.html'), 'utf8');

class Storage {
  constructor() { this.m = new Map(); }
  getItem(k) { return this.m.has(String(k)) ? this.m.get(String(k)) : null; }
  setItem(k, v) { this.m.set(String(k), String(v)); }
  removeItem(k) { this.m.delete(String(k)); }
  clear() { this.m.clear(); }
}

/** A one-line definition of the page, by how the line starts; exactly one line must. */
function line(start) {
  const l = page.split('\n').filter(x => x.startsWith(start));
  assert.equal(l.length, 1, `web/index.html: ${l.length} lines start with "${start}"`);
  return l[0];
}
/** A function of several lines: up to the closing brace at the start of a line. */
function block(start) {
  const i = page.indexOf('\n' + start); assert.ok(i >= 0 && page.indexOf('\n' + start, i + 1) < 0, `web/index.html: "${start}" is not there exactly once`);
  return page.slice(i + 1, page.indexOf('\n}\n', i) + 2);
}
function loadPage() {
  const ctx = { localStorage: new Storage(), logErr(where, e) { throw e; } };
  vm.createContext(ctx);
  vm.runInContext([line('const BAD ='), block('function stored('), line('const RKEY ='), line('const TEMP_SOURCE ='), line('const isTempFile ='), line('const loadRecent ='), line('const FKEY ='), line('const loadFav ='), line('const favOf ='),
    line('const NBSP ='), block('function foldText('), line("let homeQ = "), line('const nameHit ='), line('const extOf ='), line('const posKey ='), line('const thumbKey ='),
    // the field's handler and the filters of renderFav() and renderRecent(): checked below to be still written like this
    `var api = { posKey, thumbKey, extOf, foldText, isTempFile,
      favs(q) { homeQ = foldText(q.trim()); return loadFav().filter(r => nameHit(r.name, r.title)); },
      recents(q) { homeQ = foldText(q.trim()); return loadRecent().filter(r => { const fv = favOf(r), title = (fv && fv.title) || ''; return !(homeQ && !nameHit(r.name, title)); }); } };`].join('\n'), ctx);
  return { api: ctx.api, storage: ctx.localStorage };
}
function loadMirror() {
  const document = { readyState: 'complete', addEventListener() {} }, localStorage = new Storage();
  const ctx = { document, localStorage, Storage, setTimeout, BitikAndroid: { mirrorSnapshot() {}, mirrorSet() {}, mirrorRemove() {} } };
  ctx.window = ctx; vm.createContext(ctx);
  vm.runInContext(fs.readFileSync(path.join(ROOT, 'web/mirror.js'), 'utf8'), ctx);
  return ctx.BitikMirror;
}

/* ---------- the data ---------- */
const NAMES = ['a.pdf', 'Hisobot 2026.PDF', 'arxiv.tar.gz', 'nom', 'a.', '.env', 'a.çç', 'a.b c', 'a.7z', '', 'Oʻzbek O‘g’il`´ ŞAHAR', 'ҲИСОБОТ Ü', 'İSTANBUL ΣΑΣ', 'a\u00a0b', 'ẞ ŉ ǰ', '𐐀 😀', 'kesik \ud83d', 'e\u0301 \u00c9'];
const SIZES = ['0', '-0', '1', '123456', '-1', '1000.0', '1e3', '1.5', '1e-7', '"123"', '"0"', '""', '"abc"', 'true', 'false', 'null', '[]', '[5]', '{}', '12345678901234567890', '9007199254740991', '9007199254740993', '1e21', '1E400'];
const RECENTS = [
  { uri: 'content://org.telegram.messenger.provider/media/1.pdf', name: 'tg.pdf' }, { uri: 'CONTENT://Org.TELEGRAM.x/2', name: 'katta.pdf' }, { uri: 'content://uz.bitik.muharrir.fav/00/a.pdf', name: 'nusxa.pdf' },
  { uri: 'content://org.challegram/3', name: 'tgx.pdf' }, { uri: 'content://org.nekogram.x/4', name: 'neko.pdf' }, { uri: 'content://it.nekox/5', name: 'nekox.pdf' }, { uri: 'content://org.telegram.plus.messenger/6', name: 'plus.pdf' },
  { uri: 'content://docs/telegram/7', name: 'papka telegram.pdf' }, { uri: 'file:///telegram/8', name: 'fayl.pdf' }, { uri: 'content://uz.bitik.muharrir/9', name: 'boshqa provayder.pdf' }, { uri: ' content://org.telegram/10', name: 'boşliq.pdf' },
  { uri: 'content://d/1', name: '2_5287.pdf' }, { uri: 'content://d/2', name: '100%_YANGI Oʻquv reja.docx' }, { uri: 'content://d/3', name: 'ҲИСОБОТ.xlsx' }, { uri: 'content://d/4', name: 'oxirgi\u001cbelgi.txt' }, { uri: 'content://d/1', name: 'takror.pdf' }
];
/* content://d/1 is three favourites: only the first one's title counts; d/2's first favourite has no title at all */
const FAVS = [
  { id: 'a', uri: 'copy/a', src: 'content://d/1', name: '2_5287.pdf', title: 'Ijara ŞARTNOMASI' }, { id: 'b', uri: 'content://d/1', src: '', name: '2_5287.pdf', title: 'Ikkinçi nom' }, { id: 'c', uri: 'content://d/2', name: 'reja.docx' },
  { id: 'd', uri: 'x', src: 'content://d/2', name: 'reja.docx', title: 'Keyingi reja' }, { id: 'e', uri: 'content://d/3', name: 'ҲИСОБОТ.xlsx', title: '' }, { id: 'f', uri: 'y', src: 'content://org.telegram.messenger.provider/media/1.pdf', name: 'tg.pdf', title: 'Telegramdan' }
];
const QUERIES = ['', '   ', ' şartnoma ', 'ikkinçi', 'keyingi', '5287', "o'QUV", 'ҳисоб', '%_', '%', '_', 'yöq', 'telegram', 'pdf', '\ufeffpdf\ufeff', '\u00a0pdf\u3000', '\u001cpdf', 'pdf\u001f', 'oxirgi\u001c', '\u0085pdf', '\u2028pdf', '\u200bpdf', 'PDF', 'nom'];
const TEXTS = ['', 'bitik', 'Özbekça 😀 \ud83d', '\u0000\uffff\ufeff', 'x'.repeat(5000)];

function answers() {
  const { api, storage } = loadPage(), mirror = loadMirror(), uris = l => Array.from(l, r => r.uri);          // arrays of this realm
  storage.setItem('bitik.recent.v1', JSON.stringify(RECENTS)); storage.setItem('bitik.fav.v1', JSON.stringify(FAVS));
  const fileKeys = [...SIZES.map(s => `{"uri":"u","name":"a.pdf","size":${s}}`), '{"uri":"u","name":"a.pdf"}', '{"uri":"u","size":1}', ...NAMES.map(n => JSON.stringify({ uri: 'u', name: n, size: 7 }))];
  return {
    about: 'Made by tests/data-parity.test.js from the page\'s own functions: do not edit by hand',
    keys: Array.from(mirror.keys), max: mirror.max,
    digests: TEXTS.map(t => [t, mirror.digest(t)]),
    fileKeys: fileKeys.map(raw => { const r = JSON.parse(raw), k = api.posKey(r); assert.equal(api.thumbKey(r), k); return [raw, k]; }),
    folds: NAMES.map(n => [n, api.foldText(n)]),
    extensions: NAMES.map(n => [n, api.extOf(n)]),
    recents: JSON.stringify(RECENTS), favourites: JSON.stringify(FAVS),
    searches: QUERIES.map(q => ({ query: q, recents: uris(api.recents(q)), favourites: uris(api.favs(q)) }))
  };
}

test('the page still filters its lists the way this file does', () => {
  for (const s of ["homeQ = foldText(hq.value.trim());", 'list = rows ? all.filter(r => nameHit(r.name, r.title)) : all', "const fv = favOf(r), title = (fv && fv.title) || '';", 'if (homeQ && !nameHit(r.name, title)) return;', 'const list = loadRecent(), pos = loadPos()'])
    assert.equal(page.split(s).length, 2, 'not there exactly once: ' + s);
});

test('the answers of the page are the ones the native side is tested against', () => {
  const now = answers();
  // the data must be able to show a difference
  const by = q => now.searches.find(s => s.query === q);
  assert.deepEqual(by('ikkinçi').recents, [], 'only the first favourite of a file gives it a title');
  assert.equal(by('').recents.length, RECENTS.length - 7, 'the seven temporary files are not shown');
  assert.notDeepEqual(by('\u001cpdf').recents, by('pdf').recents); assert.deepEqual(by('\ufeffpdf\ufeff').recents, by('pdf').recents);
  if (process.env.BITIK_UPDATE) { fs.mkdirSync(path.dirname(FIXTURE), { recursive: true }); fs.writeFileSync(FIXTURE, JSON.stringify(now, null, 1) + '\n'); }
  assert.deepEqual(JSON.parse(fs.readFileSync(FIXTURE, 'utf8')), JSON.parse(JSON.stringify(now)), 'the page answers differently now: see the top of this file');
});
