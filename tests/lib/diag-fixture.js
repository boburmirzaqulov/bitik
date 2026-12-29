'use strict';
/* The text of the Diagnostika sheet, written down for the Kotlin side: this runs the functions of the web sheet that was there before it (diagText, sizeText,
   syncText of tests/parity/reference/index.html) over made-up phones and journals; DiagnosticsTest of :feature:home must give the same texts.
     node tests/lib/diag-fixture.js      writes tests/fixtures/diag.tsv again
   One record per line, fields separated by tabs, escaped as in rules.tsv (rules-fixture.js). First the entries of a journal ("entry", with
   the journal's name), then what is made of them ("text"), and by itself the line about the copy of the data ("copy"). */
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const cut = require('./page-source');
const reference = require('./reference');
const { esc, inZone, LANGS } = require('./rules-fixture');
const ROOT = path.join(__dirname, '..', '..');
const FILE = path.join(ROOT, 'tests', 'fixtures', 'diag.tsv');
const sources = () => ({ ...Object.fromEntries(['index.html', 'i18n-dict.js', 'i18n-core.js'].map(f => [f, fs.readFileSync(path.join(ROOT, 'web', f), 'utf8')])), 'reference/index.html': reference.read('index.html') });

/** The page's functions on this phone; what a phone says is changed through the object that is given. */
function load(src, phone) {
  const old = cut.kept(src['index.html'], src['reference/index.html']);
  class Now extends Date { constructor(...a) { if (a.length) super(...a); else super(phone.now); } static now() { return phone.now; } }
  const ctx = { navigator: { language: 'uz', userAgent: '' }, localStorage: { getItem: () => phone.lang, setItem() {} }, Date: Now,
    document: { readyState: 'loading', addEventListener() {}, createElement: () => ({}), head: { appendChild() {} }, documentElement: {} } };
  ctx.window = ctx; ctx.addEventListener = () => {}; vm.createContext(ctx);
  vm.runInContext(src['i18n-dict.js'] + '\n' + src['i18n-core.js'], ctx);
  Object.defineProperties(ctx, { innerWidth: { get: () => phone.width }, innerHeight: { get: () => phone.height }, devicePixelRatio: { get: () => phone.density } });
  ctx.BitikErr = { entries: () => phone.page };
  ctx.BitikTheme = { isDark: () => phone.dark, get mode() { return phone.theme; } };
  ctx.BitikText = { get scale() { return phone.scale; }, get phone() { return phone.phoneScale; } };
  ctx.NATIVE = { diagInfo: () => JSON.stringify({ ...phone.info, journal: phone.android }) };
  vm.runInContext(['const T = window.I18N.T, logErr = (where, e) => { throw e; };', old.block('function diagText('), old.block('function sizeText('), old.block('function syncText('), 'window.api = { diagText, syncText };'].join('\n'), ctx);
  return ctx.api;
}

/* ---------- the data ---------- */
const T0 = 1773311400000;          // 12 March 2026, 15:30 in Tashkent
const INFO = { app: '3.14.0', code: 57, android: '15', sdk: 35, maker: 'Google', model: 'Pixel 8', webview: 'com.google.android.webview', webviewVersion: '143.0.7499.34', locale: 'uz-UZ' };
const PHONE = { lang: 'uz', now: T0, zone: 'Asia/Tashkent', info: INFO, width: 412, height: 892, density: 2.625, dark: false, theme: 'system', scale: 1, phoneScale: 1 };
const ENTRIES = [
  { t: T0 - 9e7, l: T0 - 9e7, n: 1, p: 'index', k: 'caught', w: 'pdf.open', e: 'TypeError', m: 'x is not a function', s: 'at f (index.html:12:3)\nat pdfjs/pdf.min.js:1:9', x: 'pdf .pdf 1-10 MB', v: '3.13.0' },
  { t: T0 - 5e6, l: T0 - 1000, n: 12, p: 'index', k: 'error', w: 'window', e: 'Error', m: '', s: '', x: '', v: '3.14.0' },
  { t: T0 - 1, l: T0 - 1, n: 2, p: 'editor', k: 'rejection', w: 'promise', e: '', m: 'message\nof two lines', s: 'at one\n\nat three', x: 'docx', v: '' }
];
const NATIVE_ENTRIES = [
  { t: T0 - 36e5, l: T0 - 36e5, n: 1, p: 'MainActivity', k: 'crash', w: 'renderer', e: 'RenderProcessGone', m: 'didCrash=false', s: 'at uz.bitik.muharrir.MainActivity.open(MainActivity.java:469)', x: 'docx .docx 100 KB-1 MB', v: '3.14.0' },
  { t: 0, l: undefined, n: 3 },                  // an entry of which hardly anything is left; the page's times without a number are not among those it reads
  { t: 8.64e15 + 1, n: undefined, w: 'clock' }
];
const JOURNALS = { none: [], page: ENTRIES, android: NATIVE_ENTRIES, one: [ENTRIES[1]] };
const TEXTS = [
  [{}, 'none', 'none'], [{}, 'page', 'android'], [{}, 'one', 'none'], [{ dark: true, theme: 'dark' }, 'none', 'one'], [{ dark: true }, 'none', 'none'], [{ theme: 'light' }, 'none', 'none'],
  // Android 7 names no WebView; a maker that says nothing
  [{ info: { ...INFO, android: '7.0', sdk: 24, maker: '', model: '', webview: undefined, webviewVersion: undefined } }, 'none', 'none'], [{ info: { ...INFO, webviewVersion: undefined, code: undefined, maker: '' } }, 'none', 'none'],
  ...[1, 1.5, 2, 2.75, 3.25, 2.8125, 1.3312500715255737, 2.625, 3.5].map(density => [{ density, width: 394, height: 790 }, 'none', 'none']),
  ...[[1.3, 1.3], [2, 2], [1.15, 1.15], [.85, .85], [1, 1.3], [1.5, 2], [1.005, 1]].map(([scale, phoneScale]) => [{ scale, phoneScale }, 'none', 'none']),
  ...['America/New_York', 'Asia/Kathmandu', 'America/St_Johns', 'UTC', 'Australia/Lord_Howe'].map(zone => [{ zone }, 'page', 'none']),
  [{ zone: 'America/New_York', now: T0 + 1e10 }, 'none', 'none'],          // another half of the year, another offset
  ...LANGS.map(lang => [{ lang, scale: 1.3, phoneScale: 2 }, 'one', 'none'])
];
const COPIES = [
  null, { same: true, differ: 0, failures: 0, favs: [3, 3], recents: [40, 40], places: [12, 12], other: [5, 5] }, { same: false, differ: 2, failures: 1, favs: [3, 2], recents: [40, 40], places: [0, 150], other: [5, 6] },
  { same: false, differ: 1, failures: 0, favs: [1234, 1234], recents: [1, 1], places: [1, 1], other: [1, 0] }, { same: true, differ: 0, failures: 4, favs: [1, 1], recents: [1, 1], places: [0, 0], other: [0, 0] }
];

function build(src = sources()) {
  const out = [], add = (...fields) => out.push(fields.map(esc).join('\t')), phone = { ...PHONE }, api = {};
  for (const [name, list] of Object.entries(JOURNALS)) for (const o of list) add('entry', name, o.t, o.l, o.n, o.p, o.w, o.k, o.x, o.v, o.e, o.m, o.s);
  // the language is asked once, when the page is loaded
  const page = lang => { phone.lang = lang; return api[lang] || (api[lang] = load(src, phone)); };
  for (const [change, js, android] of TEXTS) {
    const p = { ...PHONE, ...change }, i = p.info, f = page(p.lang); Object.assign(phone, p, { page: JOURNALS[js], android: JOURNALS[android] });
    inZone(p.zone, () => {
      const r = f.diagText(); if (r.count !== JOURNALS[js].length + JOURNALS[android].length) throw new Error('the page has not counted the entries');
      add('text', p.lang, p.zone, p.now, i.app, i.code, i.android, i.sdk, i.maker, i.model, i.webview, i.webviewVersion, i.locale, p.width, p.height, p.density, +p.dark, p.theme, p.scale, p.phoneScale, js, android, r.text);
    });
  }
  for (const lang of LANGS) for (const c of COPIES) add('copy', lang, ...(c ? [c.differ, c.failures, ...c.favs, ...c.recents, ...c.places, ...c.other] : Array(10).fill(null)), page(lang).syncText(c));
  return out.join('\n') + '\n';
}

module.exports = { FILE, sources, build };
if (require.main === module) { fs.writeFileSync(FILE, build()); console.log('written: ' + path.relative(process.cwd(), FILE)); }
