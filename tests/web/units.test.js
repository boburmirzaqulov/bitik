'use strict';
/* Checks that need no browser: the dictionary, the transliteration rules and the link classifier. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('../lib/app');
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
  assert.equal(T('Tanlanganlar'), 'Танланганлар');
  assert.equal(T('Qöşiş'), 'Қўшиш');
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

/* A scenario that is skipped looks like one that went well. */
test('device tests: HEIC is skipped only where Android has no decoder at all, and never on CI', () => {
  const { canUnpack } = require('../device/lib/heic'), none = 'DecodeException; hevc: none', phone = { sdk: 35, ci: false }, ci = { sdk: 35, ci: true };
  for (const at of [phone, ci]) assert.equal(canUnpack('480x640; hevc: c2.android.hevc.decoder c2.goldfish.hevc.decoder', at), true);
  assert.equal(canUnpack(none, phone), false); assert.equal(canUnpack(none, { sdk: 30, ci: true }), false);
  assert.throws(() => canUnpack(none, ci), /API 35/);
  for (const other of ['DecodeException; hevc: c2.android.hevc.decoder', 'FileNotFoundException; hevc: none', 'OutOfMemoryError; hevc: none', '640x480; hevc: c2.android.hevc.decoder', '', undefined])
    for (const at of [phone, ci]) assert.throws(() => canUnpack(other, at), /could not try/, String(other));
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

test('device tests: every text of the Android side that they look for is there in five languages', () => {
  const d = require('../device/lib/device'), dir = path.join(ROOT, 'tests', 'device');
  const keys = fs.readdirSync(dir).filter(f => f.endsWith('.js')).flatMap(f => [...fs.readFileSync(path.join(dir, f), 'utf8').matchAll(/\bphoneWord\('(\w+)'/g)].map(m => m[1]));
  assert.ok(keys.length > 0);
  for (const k of keys) assert.equal(new Set(['uz-UZ', 'uz-Cyrl-UZ', 'kaa', 'ru-RU', 'en-US'].map(l => d.phoneWord(k, l))).size, 5, k);
  assert.match(d.phoneWord('player_error', 'en-US'), /^The phone's player couldn't open this video/);
  assert.throws(() => d.phoneWord('gone', 'en-US'), /not in I18n/);
});

/* A stand-in for adb: what each call of "install" does is in the list, one word for one call; "hang" is an adb that never comes back. */
/* They ask the page itself for some things (upgrade.test.js, start-time.js). When the web home page went, they still asked for what had gone with it. */
const goneFrom = source => {
  const web = fs.readdirSync(path.join(ROOT, 'web')).filter(f => /\.(js|html)$/.test(f)).map(f => fs.readFileSync(path.join(ROOT, 'web', f), 'utf8')).join('\n'), found = re => [...source.matchAll(re)].map(m => m[1]);
  return [...found(/BitikAndroid\.(\w+)/g), ...found(/\bask\('(\w+)'/g)].filter(m => !app.METHODS.includes(m))
    .concat(found(/querySelector(?:All)?\('#([\w-]+)/g).filter(i => !web.includes(`id="${i}"`)), found(/window\.([bB]itik\w+)/g).filter(g => g !== 'BitikAndroid' && !web.includes(`window.${g}`)));
};
test('device tests: what they ask of the page and of the bridge is there', () => {
  const dir = path.join(ROOT, 'tests', 'device'), files = ['', 'lib'].flatMap(d => fs.readdirSync(path.join(dir, d)).filter(f => f.endsWith('.js')).map(f => path.join(dir, d, f)));
  assert.ok(app.METHODS.length > 30 && files.length > 6);
  assert.deepEqual(files.flatMap(f => goneFrom(fs.readFileSync(f, 'utf8')).map(x => path.basename(f) + ': ' + x)), []);
  assert.deepEqual(goneFrom("window.BitikAndroid.storeState('x'); ask('favCheck'); document.querySelector('#hFirst'); window.bitikGone(); window.bitikCb(1)"), ['storeState', 'favCheck', 'hFirst', 'bitikGone']);
});

test('device tests: an install that hangs or finds the emulator offline is begun again; one that Android refuses is not', () => {
  const d = require('../device/lib/device'), os = require('os'), dir = fs.mkdtempSync(path.join(os.tmpdir(), 'bitik-adb-')), was = process.env.PATH, log = console.log, calls = path.join(dir, 'calls');
  fs.writeFileSync(path.join(dir, 'adb'), `#!/bin/sh
echo "$*" >> '${calls}'
next() { w=$(head -n 1 "$1"); sed -i 1d "$1"; echo "$w"; }
case "$1" in
  install) case "$(next '${dir}/install')" in
    ok) echo Success;; hang) exec sleep 20;; offline) echo 'adb: device offline' >&2; exit 1;;
    *) echo 'adb: failed to install x.apk: Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]' >&2; exit 1;; esac;;
  shell) [ "$(next '${dir}/shell')" = dead ] && exec sleep 20; echo there;;
esac
`, { mode: 0o755 });
  const run = (install, shell = []) => {
    fs.writeFileSync(path.join(dir, 'install'), install.join('\n') + '\n'); fs.writeFileSync(path.join(dir, 'shell'), shell.join('\n') + '\n'); fs.writeFileSync(calls, '');
    const said = []; let error = null; console.log = l => said.push(l);
    try { d.install('/some/where/x.apk', { limit: 400, wait: 1200 }); } catch (e) { error = e.message; } finally { console.log = log; }
    const all = fs.readFileSync(calls, 'utf8').trim().split('\n'); return { error, said, tries: all.filter(c => c === 'install -r /some/where/x.apk').length, again: all.includes('reconnect') };
  };
  try {
    process.env.PATH = dir + path.delimiter + was;
    assert.deepEqual(run(['ok']), { error: null, said: [], tries: 1, again: false });
    assert.deepEqual(run(['hang', 'ok']), { error: null, said: ['# adb: an install did not arrive (x.apk: no end within 0.4 s), once more'], tries: 2, again: false });
    let r = run(['offline', 'hang', 'ok'], ['dead', 'there']); assert.deepEqual([r.error, r.tries, r.again, r.said.length], [null, 3, true, 3]);
    r = run(['hang', 'hang', 'hang', 'ok']); assert.deepEqual([r.error, r.tries], ['adb install -r x.apk: no end within 0.4 s, three times', 3]);
    r = run(['refused', 'ok']); assert.match(r.error, /INSTALL_FAILED_INSUFFICIENT_STORAGE/); assert.deepEqual([r.tries, r.said], [1, []]);
    r = run(['offline', 'refused', 'ok']); assert.match(r.error, /INSTALL_FAILED/); assert.equal(r.tries, 2);
  } finally { process.env.PATH = was; fs.rmSync(dir, { recursive: true, force: true }); }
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

/* The proof that an update keeps everything stands on this sentence (upgrade.test.js). */
test('device tests: inStep reads the numbers of the sentence that nothing differs, and takes no other one', async () => {
  const d = require('../device/lib/device'), real = { ...d }, { pages } = require('../device/lib/nativehome'), T = (key, vars, l) => loadI18n(l).I18N.T(key, vars);
  const SAME = 'Maʼlumotlar nusxasi mos: tanlanganlar {f}, sönggi fayllar {r}, öqiş joylari {p}, boşqalar {o}', OTHER = 'Maʼlumotlar nusxasi farq qiladi ({d}): tanlanganlar {f}, sönggi fayllar {r}, öqiş joylari {p}, boşqalar {o}; xatolar {e}';
  try {
    for (const [locale, l] of [['en-US', 'en'], ['ru', 'ru'], ['kaa-UZ', 'kaa'], ['uz-UZ', 'uz']]) for (const [line, good] of [[T(SAME, { f: 13, r: 40, p: 8, o: 5 }, l), true], [T(OTHER, { d: 1, f: '12 / 13', r: '40 / 40', p: '8 / 8', o: '5 / 5', e: 0 }, l), false]]) {
      const ui = uz => real.ui(uz, locale), at = ['home']; let n = 0;
      const says = { home: [ui('Fayl oçiş'), ui('Sozlamalar')], settings: [ui('Ilova tili'), ui('Diagnostika')], sheet: [ui('Ilova tili'), ui('Diagnostika'), 'Android 15 (API 35)', line] };
      const screen = () => new d.Screen(`<hierarchy><node package="${d.PKG}" bounds="[0,0][1080,2400]" />${says[at[0]].map((t, i) => `<node text="${t}" package="${d.PKG}" bounds="[40,${100 + 90 * i}][1000,${160 + 90 * i}]" />`).join('')}</hierarchy>`);
      Object.assign(d, { back: () => at.shift(), tap: () => at.unshift(++n === 1 ? 'settings' : 'sheet'), waitScreen: async (what, ok) => { const s = screen(); if (!ok(s)) throw new Error(what); return s; } });
      if (good) { assert.deepEqual(await pages(locale).inStep(), { f: 13, r: 40, p: 8, o: 5 }, locale); assert.deepEqual(at, ['home']); }
      else await assert.rejects(pages(locale).inStep(), /in step/, locale);
    }
  } finally { Object.assign(d, real); }
});
