'use strict';
/* What the home page decides about files, written down for the Kotlin side: this runs the page's own functions, cut out
   of web/index.html and web/thumbs.js, over awkward data; :core:rules (FixtureTest.kt) must give the same answers.
   What only the web home page had (the days, the second line, the search, the rows) comes from that page as it is kept in tests/parity/reference.
     node tests/lib/rules-fixture.js      writes tests/fixtures/rules.tsv again
   One record per line, fields separated by tabs; \t \n \r \\ \uXXXX are escaped, \N is null. The first field says what it is. */
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const cut = require('./page-source');
const reference = require('./reference');
const ROOT = path.join(__dirname, '..', '..');
const FILE = path.join(ROOT, 'tests', 'fixtures', 'rules.tsv');
const sources = () => ({ ...Object.fromEntries(['index.html', 'thumbs.js', 'i18n-dict.js', 'i18n-core.js'].map(f => [f, fs.readFileSync(path.join(ROOT, 'web', f), 'utf8')])), 'reference/index.html': reference.read('index.html') });
const LANGS = ['uz', 'uzc', 'kaa', 'ru', 'en'];

/** The page's rules in one language, with a clock that stands at `clock.now`. */
function load(src, lang, clock) {
  const values = new Map([['bitik.lang', lang]]), page = src['index.html'], thumbs = src['thumbs.js'], old = cut.kept(page, src['reference/index.html']);
  const line = s => cut.line(page, s), block = (s, end) => cut.block(page, s, end), tline = s => cut.line(thumbs, s), tblock = s => cut.block(thumbs, s);
  const nodes = {}, node = sel => nodes[sel] || (nodes[sel] = { hidden: false, innerHTML: '', textContent: '', querySelectorAll: () => [], setAttribute() {} });
  class Now extends Date { constructor(...a) { if (a.length) super(...a); else super(clock.now); } static now() { return clock.now; } }
  const ctx = { addEventListener() {}, navigator: { language: 'uz' }, localStorage: { getItem: k => values.has(k) ? values.get(k) : null, setItem: (k, v) => values.set(k, String(v)), removeItem: k => values.delete(k) },
    document: { readyState: 'loading', addEventListener() {}, createElement: () => ({}), head: { appendChild() {} }, documentElement: {} }, Date: Now, $: node };
  ctx.window = ctx; vm.createContext(ctx);
  vm.runInContext(src['i18n-dict.js'] + '\n' + src['i18n-core.js'], ctx);
  vm.runInContext([
    'const T = window.I18N.T, logErr = (where, e) => { throw e; }, TH = null, paintThumb = () => {}, syncHome = () => {}, NATIVE_HOME = false; let favAvail = new Map(), favOpen = false;',
    block('const FAM = {', '};'), line('const EXT ='), line('const reg ='), ...page.split('\n').filter(l => l.startsWith("reg('")), block('const MIME = [', '];'), line('const KIND_FAM ='), line('const extOf ='),
    block('function detect('), line('const tagFor ='), line('const esc ='), line('const fmtSize ='), line('const BAD ='), block('function stored('), block('function store('), line('const RKEY ='), line('const TEMP_SOURCE ='), line('const isTempFile ='), line('const loadRecent ='), line('const saveRecent ='), line('function addRecent('),
    old.line('const WEEKDAYS ='), old.block('function dayLabel('), old.block('function recentMeta('), old.line('const thumbKey ='), old.line('const tint ='), old.line('const hhmm ='), old.line('const STAR_S ='), old.line('const WARN ='), old.block('function rowHtml('),
    old.line("let homeQ = "), old.line('const nameHit ='), old.line('let recentShown ='), old.block('function renderRecent('), line('const FKEY ='), line('const loadFav ='), line('const favOf ='), line('const baseName ='), line('const shownName ='), old.line('const favLabel ='), line('const TITLE_MAX ='), line('const cleanTitle ='),
    line('const GKEY ='), line('const folderOf ='), old.line('const FAV_FOLD ='), old.block('function renderFav('), line('const PKEY ='), line('const posKey ='), line('const loadPos ='), line('const NBSP ='), block('function foldText('),
    // the two lines of savePos() that forget the oldest places; the rest of it measures the screen
    'function forgetPos(all){', line('  const keys = Object.keys(all);'), line('  if (keys.length > POS_MAX)'), 'return all; }',
    'const thumbs = (() => { let A = null;', tline('const MAX_N ='), tline('const GRACE ='), tline('const keyOf ='), tblock('function evict('), tblock('function allowed('),
    'return { MAX_N, GRACE, evict, allowed: () => { A = { favs: loadFav, recents: loadRecent, kind: (n, m) => detect(n, m).kind }; return allowed(); } }; })();',
    'window.api = { FAM, EXT, detect, tagFor, fmtSize, isTempFile, folderOf, addRecent, dayLabel, hhmm, baseName, shownName, cleanTitle, posKey, foldText, forgetPos, thumbs, TITLE_MAX, POS_MAX, FAV_FOLD, search: q => { homeQ = foldText(q.trim()); }, renderRecent, renderFav };'
  ].join('\n'), ctx);
  const set = lists => { for (const [k, v] of Object.entries({ 'bitik.recent.v1': lists.recent, 'bitik.fav.v1': lists.favs, 'bitik.pos.v1': lists.pos })) values.set(k, JSON.stringify(v)); };
  return { api: ctx.api, set, html: sel => node(sel).innerHTML, recentUris: () => JSON.parse(values.get('bitik.recent.v1')).map(r => r.uri) };
}

/* a day in another time zone than this machine's: Node follows a change of TZ at once */
function inZone(zone, f) {
  const before = process.env.TZ;
  try { process.env.TZ = zone; return f(); } finally { if (before === undefined) delete process.env.TZ; else process.env.TZ = before; }
}

/* ---------- the data ---------- */
const NAMES = ['a.pdf', 'Hisobot 2026.PDF', 'arxiv.tar.gz', 'nom', 'a.', '.env', '.a.b', 'a.çç', 'a.b c', 'a.7z', '', ' ', '/', 'papka/ichki/hujjat.docx', 'papka.x/nom', 'a.b/', '..', '...pdf', 'Oʻzbek O‘g’il`´ ŞAHAR', 'ҲИСОБОТ Ü.xlsx', 'İSTANBUL ΣΑΣ', 'a\u00a0b',
  'x.constructor', 'x.__proto__', 'a.pdf\n', 'a\u0000.pdf', 'gpj.\u202Eexe.jpg', 'a\u202a\u202b\u202c\u202d\u2066\u2067\u2068\u2069\u200e\u200f\u061cb\u0085c\u2028d\u2029e\u009ff\u200bg.pdf', 'a.PDF ', 'kesik \ud83d', '😀.png', 'x.' + 'e'.repeat(300), 'n'.repeat(3000) + '.docx', '<img src=x>.html', '"&\'.txt', 'a.ſql', 'a.\u212Bt'];
const MIMES = ['', 'application/pdf', 'APPLICATION/PDF', 'application/zip', 'application/vnd.rar', 'application/x-7z-compressed', 'application/x-tar', 'application/gzip', 'application/x-bzip2', 'application/x-xz', 'application/x-compress', 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  'application/msword', 'application/rtf', 'text/rtf', 'application/vnd.oasis.opendocument.text', 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', 'application/vnd.ms-excel', 'application/vnd.oasis.opendocument.spreadsheet', 'text/csv', 'text/tab-separated-values', 'text/comma-separated-values',
  'application/vnd.openxmlformats-officedocument.presentationml.presentation', 'application/vnd.ms-powerpoint', 'application/vnd.oasis.opendocument.presentation', 'text/html', 'application/xhtml+xml', 'application/json', 'text/plain', 'image/png', 'image/svg+xml', 'ximage/png', 'video/mp4', 'audio/mpeg', 'application/octet-stream', '*/*', 'opendocumentXtext', 'textXhtml'];
const SIZES = [null, -1, 0, 1, 1023, 1024, 1075, 1076, 1126, 1127, 10188, 10189, 10239, 10240, 10752, 11776, 82944, 1048575, 1048576, 2516582, 10433331, 10433332, 1073741823, 1073741824, 5e12, 9007199254740991];
const TITLES = [['', 'a.pdf'], ['  ', 'a.pdf'], ['a', 'a.pdf'], [' a ', 'x/a.pdf'], ['A', 'a.pdf'], ['a.pdf', 'a.pdf'], ['Ijara  \t\n şartnomasi ', 'a.pdf'], ['\ufeffa\u00a0\u3000b\u2028', 'b.pdf'], ['\u001ca\u0085b\u200b', 'b.pdf'], ['x'.repeat(80), 'a'], ['x'.repeat(81), 'a'], ['x'.repeat(79) + ' y', 'a'], ['x'.repeat(79) + '😀', 'a'], [' '.repeat(100) + 'y', 'a'], ['x'.repeat(80) + 'z', 'x'.repeat(80) + '.pdf'], ['gpj.exe', 'gpj.\u202Eexe.jpg'], ['env', '.env'], ['.env', '.env']];
const URIS = ['', 'content://d/1', 'content://org.telegram.messenger.provider/media/1.pdf', 'CONTENT://Org.TELEGRAM.x/2', 'content://uz.bitik.muharrir.fav/00/a.pdf', 'content://org.challegram/3', 'content://org.nekogram.x/4', 'content://it.nekox/5', 'content://org.telegram.plus.messenger/6', 'content://com.plusXmessenger/6',
  'content://docs/telegram/7', 'file:///telegram/8', 'content://uz.bitik.muharrir/9', ' content://org.telegram/10', 'x\ncontent://org.telegram/11'];
const KEYS = [['a.pdf', 5, null], ['a.pdf', 0, ''], ['a.pdf', null, null], ['a.pdf', -1, null], ['x.docx', 7, 'arxiv.zip'], ['p/x.docx', 7, 'arxiv.TGZ'], ['x.docx', 7, 'a.tgz/b.tgz'], ['x', 7, 'a.tgzz'], ['a|b', 1, null], ['', 1, null]];

/* [zone, the clock]: a usual day, midnight, the change of a year, clocks that change; at midnight (São Paulo), by half an hour (Lord Howe), a day that never was (Apia) */
const at = (y, m, d, h = 0, min = 0) => () => new Date(y, m - 1, d, h, min).getTime();
const CLOCKS = [['Asia/Tashkent', at(2026, 12, 26, 12, 48)], ['Asia/Tashkent', at(2026, 12, 26)], ['Asia/Tashkent', at(2027, 1, 3, 9)], ['UTC', at(2026, 3, 1, 23, 59)], ['America/New_York', at(2026, 3, 9, 1)], ['America/New_York', at(2026, 11, 2, 0, 30)],
  ['America/Sao_Paulo', at(2018, 11, 5, 8)], ['Australia/Lord_Howe', at(2026, 4, 6, 8)], ['Pacific/Apia', at(2011, 12, 31, 10)], ['Asia/Kathmandu', at(2024, 2, 29, 0, 1)]];
const H = 36e5, D = 24 * H;
/* nothing before 1900: the web counts with the local time of each town there, Java does not */
const MOMENTS = [undefined, 0, -1, 951782400000, 8.64e15, 8.64e15 + 1, Number.MAX_SAFE_INTEGER];
/* how long before the clock's time; the negative ones are ahead of it: the clock was set back */
const AGES = [0, 1, H, 5 * H, 12 * H, 23 * H, D, 25 * H, 36 * H, 2 * D, 3 * D, 5 * D, 6 * D, 6.5 * D, 7 * D, 7.5 * D, 8 * D, 30 * D, 200 * D, 364 * D, 366 * D, 3000 * D, -1, -H, -D, -9 * D, -4000 * D];

const T0 = 1766735280000;          // 26 December 2025, 12:48 in Tashkent
const file = (uri, name, size, age, mime = '') => ({ uri, name, mime, size, ...(age === undefined ? {} : { t: T0 - age }) });
const SETS = {
  // the stored order is not always the one of the times: after the clock was set back it is not
  usual: {
    recent: [file('content://d/1', '2_5287.pdf', 5000, 0), file('content://d/2', '100%_YANGI Oʻquv reja.docx', 81 * 1024, H), file('content://org.telegram.messenger.provider/media/1.pdf', 'tg.pdf', 9, H), file('content://d/3', 'ҲИСОБОТ.xlsx', 2516582, 20 * H), file('content://d/4', 'kelajak.txt', 10, -30 * D),
      file('content://d/5', 'shahar şahar.md', 0, 2 * D), file('content://d/6', 'rasm', 77, 6 * D, 'image/jpeg'), file('content://d/7', 'Taqdimot.pptx', -1, 9 * D), file('content://d/8', 'eski.doc', 3, 400 * D), file('content://d/9', 'vaqtsiz.zip', 3), file('content://d/10', 'kecha yana.pdf', 1, 21 * H), file('content://d/11', 'arxiv.tar.gz', 1, 9 * D)],
    favs: [{ id: 'a', uri: 'copy/a', src: 'content://d/1', name: '2_5287.pdf', mime: '', size: 5000, t: T0, title: 'Ijara ŞARTNOMASI' }, { id: 'b', uri: 'content://d/1', src: '', name: '2_5287.pdf', mime: '', size: 5000, t: T0 - 1, title: 'Ikkinçi nom' }, { id: 'c', uri: 'content://d/2', src: '', name: 'reja.docx', mime: '', size: 1, t: 1 },
      { id: 'd', uri: 'x', src: 'content://d/2', name: 'reja.docx', mime: '', size: 1, t: 1, title: 'Keyingi reja' }, { id: 'e', uri: 'content://d/3', src: '', name: 'ҲИСОБОТ.xlsx', mime: '', size: 2516582, t: 1, title: '' }, { id: 'f', uri: 'y', src: 'content://org.telegram.messenger.provider/media/1.pdf', name: 'papka/tg.rasm.jpg', mime: '', size: 9, t: 1 }],
    pos: { '2_5287.pdf|5000': { t: 1, y: 0.5, x: 0, z: 1, p: 6, f: 0.03, n: 12 }, '100%_YANGI Oʻquv reja.docx|82944': { t: 1, y: 0.004, x: 0, z: 1 }, 'ҲИСОБОТ.xlsx|2516582': { t: 1, y: 0.7, x: 0, z: 1, s: 2 }, 'shahar şahar.md|0': { t: 1, y: 0.999, x: 0, z: 1 },
      'Taqdimot.pptx|-1': { t: 1, y: 0.02, x: 0, z: 1 }, 'eski.doc|3': { t: 1, y: 0.285, x: 0, z: 1 }, 'kecha yana.pdf|1': { t: 1, y: 0.2, x: 0, z: 1, p: 0, f: 0.5 }, 'reja.docx|1': { t: 1, y: 0.0251, x: 0, z: 1 }, 'papka/tg.rasm.jpg|9': { t: 1, y: 0.3, x: 0, z: 2 } }
  },
  hostile: {
    recent: [file('content://h/1', '<b>"&amp;\'.pdf', 1, 0), file('content://h/2', 'n'.repeat(3000) + '.docx', 1, 1), file('content://h/3', 'gpj.\u202Eexe', 1, 2, 'image/x'), file('content://h/4', '😀 {p} / {n} \\ $&.txt', 1, 3), file('content://h/5', '', 1, 4, 'image/png'), file('content://h/6', 'a|0', 0, 5), file('content://h/7', 'constructor', 1, 6), file('content://h/8', 'uç\u2028qator\u0000.png', 1, 7), file('content://org.telegram.x/9', 'tg.png', 1, 8)],
    favs: [{ id: '"><x', uri: 'content://h/1', src: '', name: '<b>"&amp;\'.pdf', mime: '', size: 1, t: 1, title: '{n}</span><b>' }, { id: 'k', uri: 'content://h/9', src: 'arc:a.zip/b.png', name: '', mime: 'image/png', size: 0, t: 1 }],
    pos: { 'a|0|0': { t: 1, y: 1, x: 0, z: 1, p: 1, f: 0 }, '😀 {p} / {n} \\ $&.txt|1': { t: 1, y: 0.5, x: 0, z: 1 }, '<b>"&amp;\'.pdf|1': { t: 1, y: 0, x: 0, z: 1, p: 2, f: 0, n: 1 } }
  },
  empty: { recent: [], favs: [], pos: {} }
};
const QUERIES = ['', '   ', ' şartnoma ', 'ikkinçi', 'keyingi', '5287', "o'QUV", 'oʻquv', 'O‘QUV', 'ҳисоб', 'ҲИСОБ', '%_', '%', 'yöq', 'telegram', 'pdf', 'PDF', '\ufeffpdf\ufeff', '\u00a0pdf\u3000', '\u001cpdf', '\u0085pdf', '\u2028pdf', '\u200bpdf', 'şahar', 'SHAHAR', 'shahar ş', 'nom', '{n}', '<b>', '.', '\u0000'];

const esc = v => v === null || v === undefined ? '\\N' : String(v).replace(/[\\\t\n\r]/g, c => ({ '\\': '\\\\', '\t': '\\t', '\n': '\\n', '\r': '\\r' }[c]))
  .replace(/[\u0000-\u001f\u007f-\u00a0\u200b-\u200f\u2028-\u202f\u061c\u2066-\u2069\u3000\ufeff\ufffe\uffff]|[\ud800-\udbff](?![\udc00-\udfff])|(?<![\ud800-\udbff])[\udc00-\udfff]/g, c => '\\u' + c.charCodeAt(0).toString(16).padStart(4, '0'));
const unhtml = s => s.replace(/&(amp|lt|gt|quot);/g, (m, n) => ({ amp: '&', lt: '<', gt: '>', quot: '"' }[n]));

/* what stands in the lists, read back from the HTML the page made: a heading, then "number, star | type | name | second line | time";
   for a favourite its id; a cover has only type and name */
function rowsOf(html) {
  const out = [], re = /<h2[^>]*>([^]*?)<\/h2>|<li class="rrow" data-(?:i|id)="([^"]*)">([^]*?)<\/li>|<li data-id="([^"]*)">([^]*?)<\/li>/g;
  const text = (h, cls) => { const m = new RegExp('<span class="' + cls + '"[^>]*>([^]*?)</span>').exec(h); return m ? unhtml(m[1]) : ''; };
  for (const m of html.matchAll(re)) {
    if (m[1] !== undefined) out.push('# ' + unhtml(m[1]));
    else if (m[2] !== undefined) out.push([unhtml(m[2]) + (m[3].includes('class="rs"') ? '*' : ''), text(m[3], 'ft'), text(m[3], 'rn'), text(m[3], 'rm'), (/<span>([^<]*)<\/span><\/span><\/button>/.exec(m[3]) || ['', ''])[1].replace('NaN:NaN', '')].join(' | '));
    else out.push([unhtml(m[4]), text(m[5], 'cov-chip'), text(m[5], 'cov-n')].join(' | '));
  }
  return out.join('\n');
}

function build(src = sources()) {
  const clock = { now: 0 }, web = LANGS.map(l => load(src, l, clock)), { api } = web[0], out = [];
  const add = (...fields) => out.push(fields.map(esc).join('\t'));
  for (const [k, v] of Object.entries({ title: api.TITLE_MAX, positions: api.POS_MAX, pictures: api.thumbs.MAX_N, grace: api.thumbs.GRACE, fold: api.FAV_FOLD })) add('limit', k, v);
  for (const [code, f] of Object.entries(api.FAM)) add('family', code, f.name);
  const type = (n, m) => { const d = api.detect(n, m); add('type', n, m, d.kind, d.fam, d.ext, api.tagFor(d)); };
  Object.keys(api.EXT).forEach(e => type('x.' + e, 'image/png')); NAMES.forEach(n => type(n, '')); MIMES.forEach(m => type('nom', m));
  SIZES.forEach(n => add('size', n, api.fmtSize(n === null ? undefined : n)));
  NAMES.forEach(n => { add('fold', n, api.foldText(n)); add('base', n, api.baseName(n)); add('shown', n, api.shownName(n)); });
  // every letter of the alphabets a file name here is written in
  for (let i = 0; i < 0x580; i += 64) { const s = Array.from({ length: 64 }, (_, k) => String.fromCharCode(i + k)).join('-'); add('fold', s, api.foldText(s)); }
  TITLES.forEach(([t, n]) => add('title', t, n, api.cleanTitle(t, n) || null));
  URIS.forEach(u => add('temporary', u, api.isTempFile({ uri: u })));
  URIS.concat(['a-B_9/x.pdf', 'a', 'a/', 'a/b/c', '/x', '../x', 'a b/x', 'a'.repeat(64) + '/x', 'a'.repeat(65) + '/x'].map(p => 'content://uz.bitik.muharrir.fav/' + p), 'content://uz.bitik.muharrir.fav').forEach(u => add('folder', u, api.folderOf(u)));
  KEYS.forEach(([name, size, inArchive]) => add('key', name, size, inArchive, api.posKey({ name, size, inArchive })));

  for (const [zone, clockAt] of CLOCKS) inZone(zone, () => {
    const now = clockAt(), midnight = d => { const n = new Date(now); return new Date(n.getFullYear(), n.getMonth(), n.getDate() - d).getTime(); };
    const times = [...MOMENTS, ...AGES.map(a => now - a), ...[0, 1, 2, 6, 7].flatMap(d => [midnight(d) - 1, midnight(d)])];
    for (const t of times) add('day', zone, now, t, api.hhmm(t).replace('NaN:NaN', ''), ...web.map(w => w.api.dayLabel(t, new Date(now))));
  });

  for (const [name, lists] of Object.entries(SETS)) {
    lists.recent.forEach(r => add('recent', name, r.uri, r.name, r.mime, r.size, r.t));
    lists.favs.forEach(f => add('favourite', name, f.id, f.uri, f.src, f.name, f.title, f.mime, f.size, f.t));
    Object.entries(lists.pos).forEach(([k, p]) => add('position', name, k, p.t, p.y, p.p, p.f, p.n));
    web.forEach((w, i) => {
      for (const [zone, now] of [['Asia/Tashkent', T0], ['America/New_York', T0 + D]]) for (const q of i ? ['', 'a'] : QUERIES) inZone(zone, () => {
        clock.now = now; w.set(lists); w.api.search(q); w.api.renderRecent(); w.api.renderFav();
        add('home', name, LANGS[i], zone, now, q, rowsOf(w.html('#recent')), rowsOf(w.html('#favList')));
      });
    });
    web[0].set(lists); add('allowed', name, [...api.thumbs.allowed()].sort().join('\n'));
  }

  const many = n => Array.from({ length: n }, (_, i) => 'u' + i);
  for (const [had, uri] of [[[], 'a'], [['a', 'b'], 'b'], [['a', 'b'], 'c'], [['a', 'b', 'a'], 'a'], [['a'], ''], [['a'], 'content://org.telegram.x/1'], [many(39), 'n'], [many(40), 'n'], [many(40), 'u39'], [many(45), 'u44']]) {
    web[0].set({ recent: had.map(u => ({ uri: u, name: 'x' })), favs: [], pos: {} }); api.addRecent({ uri, name: 'y' });
    add('opened', had.join(' '), uri, web[0].recentUris().join(' '));
  }
  const aged = (n, t) => Object.fromEntries(Array.from({ length: n }, (_, i) => ['k' + i, { t: t(i) }])), ages = o => Object.entries(o).map(([k, v]) => k + ':' + v.t).join(' ');
  for (const [what, max, forget] of [['positions', api.POS_MAX, api.forgetPos], ['pictures', api.thumbs.MAX_N, o => { api.thumbs.evict(o); return o; }]])
    for (const [n, t] of [[max, i => i], [max + 1, i => i], [max + 1, i => -i], [max + 5, i => (i * 7919) % 1000], [max + 3, () => 5], [max + 40, i => i % 3]]) { const o = aged(n, t), had = ages(o); add('forget', what, had, Object.keys(forget(o)).join(' ')); }
  return out.join('\n') + '\n';
}

module.exports = { FILE, sources, build, esc, inZone, LANGS };
if (require.main === module) { fs.writeFileSync(FILE, build()); console.log('written: ' + path.relative(process.cwd(), FILE)); }
