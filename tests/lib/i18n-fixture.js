'use strict';
/* What the web side answers, written down for the Kotlin side. This runs the real web/i18n-dict.js and
   web/i18n-core.js; core/i18n (FixtureTest.kt) must give the same answers.
     node tests/lib/i18n-fixture.js      writes tests/fixtures/i18n.tsv again
   One record per line, fields separated by tabs; \t \n \\ are escaped, \N is null. The first field says what it is. */
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const ROOT = path.join(__dirname, '..', '..');
const FILE = path.join(ROOT, 'tests', 'fixtures', 'i18n.tsv');
const sources = () => ['web/i18n-dict.js', 'web/i18n-core.js'].map(f => fs.readFileSync(path.join(ROOT, f), 'utf8'));

function load([dict, core], saved, locale) {
  const ctx = { navigator: { language: locale === null ? undefined : locale }, localStorage: { getItem: () => saved, setItem() {} },
    document: { readyState: 'loading', addEventListener() {}, createElement: () => ({}), head: { appendChild() {} }, documentElement: {} } };
  ctx.window = ctx; vm.createContext(ctx);
  vm.runInContext(dict + '\n' + core, ctx);
  return ctx;
}

/* A list that is written inside a regular expression of the web side: a name added there must reach the fixture too. */
function listIn(core, re) {
  const m = re.exec(core); if (!m) throw new Error('not found in web/i18n-core.js any more, tests/lib/i18n-fixture.js needs a look: ' + re);
  return m[1].split('|');
}
/* Every pair of the characters the transliteration has a rule for (apostrophes, y/o/a/u/e, capitals, and what ends
   a word), so that no combination of two rules is left out. */
const RULED = [...'oOgGyYaeEutTşŞ', ...'ʻʼ\'‘’`', ...'0_.{}- жÉı'];
const CYRILLIC_INPUTS = [
  '', ' ', 'a', 'A', 'e', 'E', 'Ishoq', 'ISHOQ', 'Oçiş', 'OÇIŞ', 'şahar', 'Çoy', 'Özbekiston', 'ĞALABA', 'wifi', 'cent',
  'oʻzbek', 'Oʻzbek', 'o‘zbek', 'o’zbek', "o'zbek", 'gʻoz', 'Gʻoz', 'G‘OZ', "g'oz", 'oʻe', "oʻ'a", 'oʻ', 'g‘',
  'yoz', 'yaxşi', 'yulduz', 'yetti', 'Yoz', 'YOZ', 'yOZ', 'Yaxşi', 'Yulduz', 'Yetti', 'yyo', 'yöq', 'yoʻq', 'may', 'yilyo',
  'ekran', 'Ekran', 'kema', 'poema', 'aeroport', "a'e", 'eski e', 'yee', 'elektr energiya',
  'maʼlumot', "ma'lumot", 'ma‘lumot', 'ma’no', 'maʻno', "'qöştirnoq'", "san'at'", "o''z", 'sunʼiy', 'aʼ', 'ʼa', 'a`b', '«Bitik»ni',
  'Word fayli', 'word', 'WORD', 'Wordga', 'Bitikda', 'PDF', 'Pdf', 'PDFni', 'A4', 'Aa', 'mm', 'MM', 'Ctrl+S', 'JSON yozuv', 'MP4 video', 'OneNote daftari',
  'New', 'Newton', "Word's", 'WordʼExcel', 'Times New Roman', 'PT Serif', 'B', 'BÖ', 'AB', 'Öz', 'İstanbul', 'ıssıq', 'été',
  '.docx fayl', '.doc.', 'fayl.pdf', 'fayl.PDF', '.toolong', '.a', '.ab', '.abcde', '.abcdef', '.docX', '.doc_', '.docö', '.mp4', 'gap.keyin gap', 'gap. Keyin', '...ab', 'part1.rar', '1.5 mm',
  '{n} ta', '{n}-sahifa', '{nom', '{}', '{n o}', '{{n}}', '{ö}', '{n_1}ta', 'a{n}e', '{n}e', '{a{b}c}', 'e{e}e',
  'Файл', 'Сақлаш', 'Файл oçiş', 'жe', 'Ўзбек ва lotin', '№ 5', '10 MB', '12-dekabr', 'e-poçta', 'e_poçta', '😀 kulgi', 'a\tb\nc', '\\n'
];
/* [text, { name: value }]: numbers go in as numbers */
const FILLS = [
  ['{n} ta fayl', {}], ['{n} ta fayl', { n: null }], ['{n} ta fayl', { x: 1 }], ['{n} ta fayl', { n: 0 }], ['{n} ta fayl', { n: '' }], ['{n} ta fayl', { n: false }],
  ['{n} ta fayl', { n: 2.0 }], ['{n} ta fayl', { n: 2.5 }], ['{n} ta fayl', { n: 0.1 }], ['{n} ta fayl', { n: 0.0001 }], ['{n} ta fayl', { n: -0.5 }], ['{n} ta fayl', { n: 12345678 }], ['{n} ta fayl', { n: 12345678.25 }],
  ['{n} ta fayl', { n: 11 }], ['{n} ta fayl', { n: 21 }], ['{n} ta fayl', { n: '2,1' }], ['{n} ta fayl', { n: '1.1' }], ['{n} ta fayl', { n: '(1' }],
  ['«{s}» saqlandi', { s: '{n}' }], ['«{s}» saqlandi', { s: '$1 $& \\ {s}' }], ['«{s}» saqlandi', { s: 'oçiş' }], ['«{s}» saqlandi', { s: '1 files.zip' }],
  // not in the dictionary
  ['Yöq söz {n} e', { n: 7 }], ['Yöq söz {n} e', {}], ['{s}{s}{t}', { s: 'a', t: 'b' }], ['{a{b}c}', { b: 'x', a: 'y' }], ['{ö} {} {n o}', { 'ö': 'x', n: 'y' }], ['', { n: 1 }],
  ...['1 pages', '1 page', '11 pages', '1 pagesize', '1 pages_', '1 pagesö', '1 pages, 1 rows · 1 slides', '1  pages', 'a1 pages', '0.1 pages', ',1 pages', '-1 pages', '1 1 pages', '1 Pages',
    '1 JSON records', '1 records', '1 JSON pages', '1 files 1 sheets 1 words 1 characters 1 paragraphs 1 columns', '1 pages1 pages', '1 pages\n1 pages', '1 '].map(s => [s, {}])
];
const PICKS = [[null, null], ['', ''], ['', 'ru'], ['UZ', 'ru'], ['de', 'en-US'], ['uz-Cyrl', 'uz'], [' uz', 'ru'], ['uz', 'ru-RU'], ['uzc', 'en'], ['kaa', 'en'], ['ru', 'en'], ['en', 'ru'],
  ...['uz', 'uz-UZ', 'uz-Latn-UZ', 'uz-Cyrl', 'uz-Cyrl-UZ', 'UZ-CYRL-uz', 'uz_Cyrl_UZ', 'uz-Arab-AF', 'kaa', 'kaa-UZ', 'kaa-Cyrl', 'KAA', 'ka-GE', 'ru', 'ru-RU', 'RU', 'r', 'en', 'en-GB', 'EN-us', 'eng', 'kk-KZ', 'tr-TR', 'zz', '-ru'].map(l => [null, l])];

const esc = v => v === null ? '\\N' : String(v).replace(/\\/g, '\\\\').replace(/\t/g, '\\t').replace(/\n/g, '\\n').replace(/\r/g, '\\r');

function build(src = sources()) {
  const codes = ['uz', 'uzc', 'kaa', 'ru', 'en'], web = codes.map(c => load(src, c, 'uz')), out = [];
  const add = (...fields) => out.push(fields.map(esc).join('\t'));
  web.forEach((w, i) => { if (w.I18N.lang !== codes[i]) throw new Error('the web side did not take the language ' + codes[i]); });
  for (const l of web[0].I18N.langs) add('lang', l.code, l.name, l.short, l.html);

  const keys = Object.keys(web[0].BITIK_DICT.en);
  for (const k of keys) add('word', k, ...web.map(w => w.T(k)));
  const type = v => v === null ? 'null' : typeof v;
  const fill = (s, vars) => add('fill', s, ...web.map(w => w.T(s, vars)), ...Object.entries(vars).flatMap(([n, v]) => [n, type(v), v]));
  // every text with placeholders, once with a number that has a singular and once with words
  for (const k of keys) {
    const names = [...new Set((k.match(/\{\w+\}/g) || []).map(m => m.slice(1, -1)))]; if (!names.length) continue;
    fill(k, Object.fromEntries(names.map(n => [n, 1])));
    fill(k, Object.fromEntries(names.map((n, i) => [n, 'Şe' + i])));
  }
  for (const [s, vars] of FILLS) fill(s, vars);
  for (const noun of listIn(src[1], /1 \((page\|[^)]*)\)s\\b/)) { fill(`1 ${noun}s`, {}); fill(`1 ${noun}s.`, {}); }

  const cyr = s => add('cyrillic', s, web[0].I18N.cyrUI(s));
  const letters = Array.from({ length: 0x10000 }, (_, i) => String.fromCharCode(i)).filter(c => web[0].I18N.cyrUI('b' + c) !== 'б' + c);
  add('letters', letters.join(''));          // these change and nothing else does
  letters.forEach(c => cyr(c + ' b' + c + ' ' + c + 'b'));
  for (const name of listIn(src[1], /KEEP = \/\^\((\w[^)]*)\)\$\//)) for (const s of [name, name + 'ni', name + ' ' + name.toLowerCase()]) cyr(s);
  for (const a of RULED) for (const c of 'b ') cyr(RULED.map(b => c + a + b + 'b').join('|'));
  CYRILLIC_INPUTS.forEach(cyr);

  for (const [saved, locale] of PICKS) add('pick', saved, locale, load(src, saved, locale).I18N.lang);
  for (let m = 1; m <= 12; m++) for (const [y, d] of [[2026, m], [1999, 32 - Math.max(m, 4)]]) {
    const date = new Date(y, m - 1, d, 12);
    web.forEach((w, i) => add('date', y, m, d, codes[i], w.I18N.longDate(date), w.I18N.dayMonth(date), w.I18N.shortDate(date), w.I18N.shortDate(date, true)));
  }
  return out.join('\n') + '\n';
}

module.exports = { FILE, sources, build, load };
if (require.main === module) { fs.mkdirSync(path.dirname(FILE), { recursive: true }); fs.writeFileSync(FILE, build()); console.log('written: ' + path.relative(process.cwd(), FILE)); }
