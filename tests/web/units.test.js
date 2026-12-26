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

test('every test file here is in the "test" script of tests/package.json, which alone says what runs', () => {
  const script = JSON.parse(read('tests/package.json')).scripts.test.split(' ').filter(x => x.endsWith('.test.js'));
  const files = ['web', 'parity'].flatMap(d => fs.readdirSync(path.join(ROOT, 'tests', d)).filter(f => f.endsWith('.test.js')).map(f => `${d}/${f}`));
  assert.ok(files.length > 30, `only ${files.length} test files found`);
  assert.deepEqual(files.filter(f => !script.includes(f)), [], 'never run: add them to the script');
  assert.equal(new Set(script).size, script.length, 'named twice');
});
