'use strict';
/* Checks that need no browser: the dictionary, the transliteration rules and the link classifier. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const ROOT = path.join(__dirname, '..', '..');
const read = f => fs.readFileSync(path.join(ROOT, f), 'utf8');

function loadI18n(lang) {
  const ctx = { addEventListener() {}, navigator: { language: 'uz' }, localStorage: { getItem: () => lang, setItem() {} },
    document: { readyState: 'loading', addEventListener() {}, createElement: () => ({}), head: { appendChild() {} }, documentElement: {} } };
  ctx.window = ctx; vm.createContext(ctx);
  vm.runInContext(read('web/i18n-dict.js') + '\n' + read('web/i18n-core.js'), ctx);
  return ctx;
}
const rows = () => { const src = read('web/i18n-dict.js'); return JSON.parse(JSON.stringify(vm.runInNewContext(src.slice(src.indexOf('const R = ') + 10, src.indexOf('];\nconst D') + 1)))); };   // plain arrays of this realm

test('dictionary: every row has Uzbek, English, Russian and Karakalpak text', () => {
  for (const r of rows()) {
    assert.equal(r.length, 4, 'row: ' + r[0]);
    assert.ok(r.every(x => typeof x === 'string' && x.trim()), 'empty translation in: ' + r[0]);
  }
});

test('dictionary: {placeholders} survive in every translation', () => {
  const ph = s => (s.match(/\{\w+\}/g) || []).sort().join();
  for (const r of rows()) for (const t of r.slice(1)) assert.equal(ph(t), ph(r[0]), 'placeholders differ in: ' + r[0]);
});

test('dictionary: Uzbek source text uses the 2026 alphabet only', () => {
  const OLD = /[OoGg]ʻ|sh|ch/i;      // o', g', sh, ch of the previous alphabet
  const allowed = s => s.replace(/Publisher|Shift|oʻ → ö, gʻ → ğ, sh → ş, ch → ç/g, '');
  const bad = rows().map(r => r[0]).filter(k => OLD.test(allowed(k)));
  assert.deepEqual(bad, []);
});

test('dictionary: no duplicate source strings', () => {
  const seen = new Set(), dup = [];
  for (const r of rows()) { if (seen.has(r[0])) dup.push(r[0]); seen.add(r[0]); }
  assert.deepEqual(dup, []);
});

test('interface: Uzbek Cyrillic is generated from the new alphabet', () => {
  const { T } = loadI18n('uzc');
  assert.equal(T('Sönggi fayllar'), 'Сўнгги файллар');
  assert.equal(T('Oçiş'), 'Очиш');
  assert.equal(T('{n} ta fayl', { n: 3 }), '3 та файл');
});

test('interface: English singular forms', () => {
  const { T } = loadI18n('en');
  assert.equal(T('{n} ta fayl', { n: 1 }), '1 file');
  assert.equal(T('{n} ta fayl', { n: 3 }), '3 files');
});

test('editor: transliteration between the old alphabet, the new one and Cyrillic', () => {
  const s = read('web/editor-src.html');
  const code = s.slice(s.indexOf('/* ---------- transliteration'), s.indexOf('function textNodesForOp(){'));
  const F = vm.runInNewContext(code + ';({ lat2cyr, cyr2lat, toNewAlpha, toOldAlpha, fixApos })');
  const OLD = 'Oʻzbekiston, SHAHAR, Choʻl, togʻ', NEW = 'Özbekiston, ŞAHAR, Çöl, toğ', CYR = 'Ўзбекистон, ШАҲАР, Чўл, тоғ';
  assert.equal(F.toNewAlpha(OLD), NEW);
  assert.equal(F.toOldAlpha(NEW), OLD);
  assert.equal(F.lat2cyr(OLD), CYR);
  assert.equal(F.lat2cyr(NEW), CYR);
  assert.equal(F.cyr2lat(CYR), NEW);
  // in the new alphabet "sh" is two letters (Ishoq), which the old one writes with the tutuq sign
  assert.equal(F.lat2cyr('Özbek Ishoq'), 'Ўзбек Исҳоқ');
  assert.equal(F.toOldAlpha('Özbek Ishoq'), 'Oʻzbek Isʼhoq');
  assert.equal(F.toNewAlpha("tog', o'qituvchi, 'o' quote"), "toğ, öqituvçi, 'o' quote");
  assert.equal(F.fixApos("o'zbek ma'lumot"), 'özbek maʼlumot');
});

test('safe.js: link classification', () => {
  const ctx = { location: { href: 'https://appassets.androidplatform.net/index.html', origin: 'https://appassets.androidplatform.net', assign() {} }, URL,
    MutationObserver: function () { return { observe() {} }; }, addEventListener() {},
    Element: function () {}, Node: function () {}, DocumentFragment: function () {}, Document: function () {}, document: { documentElement: {}, head: {} } };
  const g = () => ({ get() {} });
  Object.defineProperties(ctx.Node.prototype, { nodeType: g(), isConnected: g() }); Object.defineProperties(ctx.Element.prototype, { attributes: g(), localName: g() });
  ctx.window = ctx; vm.createContext(ctx); vm.runInContext(read('web/safe.js'), ctx);
  const c = ctx.BitikSafe.classify;
  const expected = { 'javascript:x': 'bad', 'java\tscript:x': 'bad', ' JaVaScRiPt:x': 'bad', ['java' + String.fromCharCode(0xad) + 'script:x']: 'bad',   /* soft hyphen inside the scheme */ 'vbscript:x': 'bad', 'data:text/html,x': 'bad',
    'intent://x#Intent;end': 'bad', 'file:///etc/hosts': 'bad', 'content://x/y': 'bad',
    'https://ok.uz/a': 'ext', 'http://ok.uz': 'ext', 'mailto:a@b.c': 'ext', 'tel:+998901234567': 'ext', 'https://appassets.androidplatform.net:444/index.html': 'ext',
    '#top': 'hash', 'licenses.html': 'self', '': 'self', 'editor.html?open=data:text/html,x': 'self', '/__file/0123456789abcdef': 'self' };
  for (const [url, kind] of Object.entries(expected)) assert.equal(c(url), kind, JSON.stringify(url));
});

/* The device tests run on emulators alone, in English: a word that the dictionary has not ends a scenario there, minutes into the run. */
test('device tests: every word of the app that they look for is in the dictionary, in each language', () => {
  const d = require('../device/lib/device'), dir = path.join(ROOT, 'tests', 'device'), known = new Set(rows().map(r => r[0]));
  const files = [...fs.readdirSync(dir), ...fs.readdirSync(path.join(dir, 'lib')).map(f => 'lib/' + f)].filter(f => f.endsWith('.js'));
  const words = files.flatMap(f => [...fs.readFileSync(path.join(dir, f), 'utf8').matchAll(/\b(?:ui|menu|chooses|chooseText)\('((?:[^'\\]|\\.)*)'/g)].map(m => m[1]));
  assert.ok(words.length > 100, 'only ' + words.length);
  assert.deepEqual([...new Set(words)].filter(w => !known.has(w) && !/^\d+%$/.test(w)), []);
  assert.throws(() => d.ui('150%', 'en-US'), /no en translation/, 'a per cent is not among them: chooseText must not ask for it');
});

test('device tests: chooseText finds the row, the size and the way back, in the language of any emulator', async () => {
  const d = require('../device/lib/device'), real = { ...d }, { pages } = require('../device/lib/nativehome');
  try {
    for (const locale of ['en-US', 'ru-RU', 'kaa-UZ', 'uz-UZ']) {
      const ui = uz => real.ui(uz, locale), tapped = [];
      let chosen = 'Telefondagidek', open = false;
      const said = c => c.endsWith('%') ? c : ui(c) + ' · 150%', large = () => chosen === '200%' ? 90 : 50;
      const node = (text, top, high) => `<node text="${text}" package="${d.PKG}" bounds="[40,${top}][1000,${top + high}]" />`;
      const screen = () => new d.Screen(`<hierarchy><node package="${d.PKG}" bounds="[0,0][1080,2400]" />` + node(ui('Sozlamalar'), 100, large()) + node(ui('Ilova tili'), 300, 60) + node(ui('Yozuv kattaligi'), 500, 60) + node(said(chosen), 500, 60)
        + (open ? ['Telefondagidek', '100%', '115%', '130%', '150%', '175%', '200%'].map((c, i) => node(said(c), 700 + 120 * i, 100)).join('') : '') + '</hierarchy>');
      Object.assign(d, {
        sleep: async () => {}, back: () => { assert.ok(open, 'Back with nothing to close'); open = false; },
        waitScreen: async (what, ok) => { const s = screen(); assert.ok(ok(s), `${locale}: ${what} is not what is there: ${s}`); return s; },
        tap: (s, n) => { tapped.push(n.text); if (n.bounds[1] === 500) open = true; else { assert.ok(open && n.bounds[1] >= 700, 'tapped beside the menu: ' + n.text); chosen = ['Telefondagidek', '100%', '115%', '130%', '150%', '175%', '200%'][(n.bounds[1] - 700) / 120]; } },
      });
      const p = pages(locale);
      for (const [size, high] of [['200%', 90], ['130%', 50], ['130%', 50], ['Telefondagidek', 50], ['150%', 50]]) { assert.equal(await p.chooseText(size), high); assert.equal(chosen, size, locale); assert.equal(open, false); }
      assert.equal(tapped.length, 10);
    }
  } finally { Object.assign(d, real); }
});
