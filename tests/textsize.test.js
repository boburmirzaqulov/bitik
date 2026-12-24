'use strict';
/* The interface follows the phone's font size, the documents do not (web/textsize.js, docs/large-text.md):
   1. the sources: every font size of the interface is written so that it follows, and the documents' own are listed here;
   2. the sizes: exactly Android's on every screen, in the first frame, and after a change while the page is open;
   3. the documents: the same at 100 % and 200 %, for every kind of file, and still open after the change;
   4. the judge that the screens' own tests use (tests/lib/textsize.js) finds what it is there to find. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('./lib/app');
const { openNative } = require('./lib/native');
const L = require('./lib/textsize');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });
const T = { timeout: 180000 };
const PHONE = { viewport: { width: 360, height: 740 } };

/* ================= 1. the sources ================= */

const ROOT = path.join(__dirname, '..');
const SOURCES = ['web/index.html', 'editor-src.html', 'web/licenses.html', ...fs.readdirSync(path.join(ROOT, 'web')).filter(f => f.endsWith('.js')).map(f => 'web/' + f)];
const read = f => fs.readFileSync(path.join(ROOT, f), 'utf8');

/* Font sizes that do NOT follow the phone, all of them, with the reason. A new one must be the content of a document:
   the interface writes var(--sp15,15px). [file, declaration as written, how often, why] */
const FIXED = [
  ['web/index.html', '.zin { font-size:15px }', 'what a document inherits when it says nothing itself'],
  ['web/index.html', '.pdfpage .pn { font:500 10px var(--ui) }', 'the number in the corner of a PDF page: drawn on the page and enlarged with it; the counter over the pages follows the phone'],
  ['web/index.html', '.paper { font-size:17px }', 'a text document\'s page'],
  ['web/index.html', '.paper.wdoc { font-size:16px }', 'a Word page saved as HTML'],
  ['web/index.html', '.slide-card .sn { font:600 11px var(--ui) }', 'the number on a slide: part of the card, enlarged with it'],
  ['web/index.html', '.slide-card p { font-size:15.5px }', 'the text of a slide'],
  ['web/index.html', '.slide-card p:first-of-type { font-size:19px }', 'the title of a slide'],
  ['web/index.html', 'table.grid { font-size:13.5px }', 'cells'],
  ['web/index.html', 'table.grid thead th { font-size:12px }', 'column letters: a frame of the cells, enlarged with them'],
  ['web/index.html', 'table.grid tbody th { font-size:12px }', 'row numbers: the same'],
  ['web/index.html', '.code { font-size:13.5px }', 'text and JSON files'],
  ['web/index.html', 'script { font-size:14px }', '"no text" on a slide, in place of its text'],
  ['web/index.html', 'script { font-size:14px }', 'the same on a drawing\'s page'],
  ['web/index.html', 'script { font-size:15px }', 'the text of an XPS page'],
  ['web/index.html', "script { .font = '20px sans-serif' }", 'measures letters for the search marks on a PDF page'],
  ['web/index.html', 'script { fontSize }', 'reads the body text size of a Word document'],
  ['web/thumbs.js', 'script { font:15px sans-serif }', 'the cover picture of a document'],
  ['editor-src.html', '.doc { font-size:14pt }', 'the document being written'],
  ['editor-src.html', '.doc h1 { font-size:20pt }', 'the same'],
  ['editor-src.html', '.doc h2 { font-size:16pt }', 'the same'],
  ['editor-src.html', '.doc h3,.doc h4,.doc h5,.doc h6 { font-size:13pt }', 'the same'],
  ['editor-src.html', '.doc .pb::after { font:500 10px/14px var(--ui) }', 'the label of a page break: lies on the paper and shrinks with it'],
  ['editor-src.html', '.pmark span { font:500 10px var(--ui) }', 'the number of a page: the same'],
  ['editor-src.html', 'body { font-size:14pt }', 'the exported document'],
  ['editor-src.html', 'h1 { font-size:20pt }', 'the same'],
  ['editor-src.html', 'h2 { font-size:16pt }', 'the same'],
  ['editor-src.html', 'h3 { font-size:13pt }', 'the same'],
  ['editor-src.html', "script { fontSize = pendingSize + 'pt' }", 'the size chosen for the document\'s text'],
  ['editor-src.html', 'script { fontSize = value }', 'the same'],
];
const FOLLOWS = /^var\(--sp(\d+(?:-5)?),(\d+(?:\.5)?)px\)$/;
const KEYWORD = /^(inherit|initial|unset)$/;

/** Every place that sets a font size: { where, how, size } (size: the size part of the value). */
function fontSizes(file, text) {
  const out = [], html = file.endsWith('.html');
  const add = (where, prop, value) => {
    value = value.trim().replace(/\s*!important$/, '');
    const m = prop === 'font' ? /^((?:(?:italic|bold|\d{3}) )*)(var\([^()]*\)|[^\s/]+)/.exec(value) : null;
    if (KEYWORD.test(value)) return;
    out.push({ where, how: `${prop}:${value}`, size: m ? m[2] : value });
  };
  let rest = text;
  if (html) rest = text.replace(/<style\b[^>]*>([\s\S]*?)<\/style>/g, (m, css) => {
    for (const [, sel, body] of css.replace(/\/\*[\s\S]*?\*\//g, '').replace(/\$\{[^{}]*\}/g, 'x').matchAll(/([^{}]+)\{([^{}]*)\}/g))
      for (const [, p, v] of body.matchAll(/(?:^|;)\s*(font|font-size)\s*:\s*([^;]+)/g)) add(sel.trim(), p, v);
    return '';
  });
  rest = rest.replace(/\/\*[\s\S]*?\*\//g, '').replace(/<!--[\s\S]*?-->/g, '').replace(/(^|\s)\/\/.*$/gm, '');
  // what scripts write: CSS in strings and style="..." attributes, and the properties of a style object or a canvas
  for (const [, p, v] of rest.matchAll(/(?<![\w-])(font|font-size)\s*:\s*((?:var\([^()]*\)|[^;}"'`<>{])+)/g)) add('script', p, v);
  for (const [m] of rest.matchAll(/\.font\s*=\s*[^;]+|\bfontSize\s*=(?!=)\s*[^;)]+|setProperty\(\s*['"]font[^)]*\)|\.(?:zoom|textSizeAdjust)\s*=(?!=)[^;]+/g)) out.push({ where: 'script', how: m.trim(), size: '' });
  return out;
}

/** What is wrong with the font sizes of a source: a list of lines. used: collects which lines of FIXED were needed. */
function sourceProblems(file, text, used = new Set()) {
  const out = [], flat = s => s.replace(/\s+/g, ' ').trim();
  for (const { where, how, size } of fontSizes(file, text)) {
    if (/^\w+\.zoom|^\.zoom/.test(how)) continue;                       // the documents' own zoom: not a font size
    const m = FOLLOWS.exec(size);
    if (m) {
      if (m[1].replace('-', '.') !== m[2]) out.push(`${file}: ${where} { ${how} }: the name and the px must be the same number`);
      else if (!L.FIXTURE.sp.includes(+m[2])) out.push(`${file}: ${where} { ${how} }: ${m[2]} is not one of the sizes that web/textsize.js asks the phone for`);
      continue;
    }
    const line = flat(`${where} { ${how} }`), i = FIXED.findIndex(([f, l], i) => f === file && !used.has(i) && (l === line || (l === 'script { ' + flat(how) + ' }' && where === 'script')));
    if (i < 0) out.push(`${file}: ${line}: does not follow the phone's font size: write var(--sp15,15px), or, for the content of a document, a line in FIXED`);
    else used.add(i);
  }
  // the name must never stand without its px: at 100 % and in a plain browser the px is all there is
  for (const [m] of text.matchAll(/var\(\s*--sp[^)]*\)/g)) if (!FOLLOWS.test(m)) out.push(`${file}: ${m}: must be written like var(--sp15-5,15.5px)`);
  for (const [m] of text.matchAll(/var\(\s*--x\d[^)]*\)/g)) { const x = /^var\(--x(\d+(?:-5)?),1\)$/.exec(m); if (!x || !L.FIXTURE.sp.includes(+x[1].replace('-', '.'))) out.push(`${file}: ${m}: must be written like var(--x15-5,1), with a size that web/textsize.js asks the phone for`); }
  for (const [m] of text.matchAll(/line-height\s*:\s*[\d.]+(?:px|pt)|letter-spacing\s*:\s*-?[\d.]+px|(?<![\w-])[\d.]+rem\b/g)) out.push(`${file}: ${m}: does not follow the text; use a number or em`);
  return out;
}

test('every font size in the sources follows the phone, or is the content of a document and says why', () => {
  const used = new Set(), problems = SOURCES.flatMap(f => sourceProblems(f, read(f), used));
  FIXED.forEach(([f, l], i) => { if (!used.has(i) && l !== 'script { fontSize }') problems.push(`FIXED: ${f}: ${l}: not in the source any more`); });
  assert.deepEqual(problems, []);
  const n = SOURCES.reduce((n, f) => n + (read(f).match(/var\(--sp/g) || []).length, 0);
  assert.ok(n > 120, `only ${n} sizes were found: does the test still read the sources?`);
});

test('the guard notices a font size that bypasses the mechanism, wherever it is written', () => {
  const bad = (file, text, re) => assert.match(sourceProblems(file, text).join('\n'), re, text);
  const css = s => `<style>.new{${s}}</style>`;
  bad('web/index.html', css('color:red;font-size:15px'), /\.new \{ font-size:15px \}: does not follow/);
  bad('web/index.html', css('font:600 15px/1.2 var(--ui)'), /does not follow/);
  for (const v of ['1.2em', '110%', 'smaller', 'large', '1rem', 'calc(15px * 1.2)', '4vw', 'clamp(12px,4vw,16px)', 'var(--size)']) bad('web/index.html', css('font-size:' + v), /does not follow/);
  bad('web/index.html', '<style>@media (max-width:300px){.new{font-size:15px}}</style>', /does not follow/);
  bad('editor-src.html', '<script>x = `<style>body{width:${(a - b).toFixed(1)}px;font-size:15px}</style>`</script>', /body \{ font-size:15px \}: does not/);
  bad('editor-src.html', '<b style="font-size:15px">', /does not follow/);
  bad('web/index.html', '<script>x.innerHTML = `<i style="color:red;font-size:13px">`</script>', /does not follow/);
  bad('web/new.js', 'css.textContent = `.x{font:500 13px var(--ui)}`', /does not follow/);
  bad('web/new.js', "e.style.fontSize = '15px'", /does not follow/);
  bad('web/new.js', "e.style.setProperty('font-size', '15px')", /does not follow/);
  bad('web/new.js', "e.style.font = '15px x'", /does not follow/);
  bad('web/index.html', css('font-size:var(--sp15,16px)'), /same number/);
  bad('web/index.html', css('font-size:var(--sp15-3,15.3px)'), /must be written like/);
  bad('web/index.html', css('font-size:var(--sp48,48px)'), /not one of the sizes/);
  bad('web/index.html', css('font-size:var(--sp15)'), /must be written like/);
  bad('web/index.html', css('height:calc(var(--sp10) * 3)'), /must be written like/);
  for (const v of ['var(--x10)', 'var(--x10,2)', 'var(--x10.5,1)', 'var(--x48,1)']) bad('web/index.html', css(`width:calc(36px * ${v})`), /must be written like var\(--x15-5,1\)/);
  bad('web/index.html', css('font-size:calc(15px * var(--x15,1))'), /does not follow/);
  bad('web/index.html', '<style>@container (max-width:30em){.new{font-size:15px}}</style>', /does not follow/);
  bad('web/index.html', css('line-height:18px'), /does not follow the text/);
  bad('web/index.html', css('letter-spacing:1px'), /does not follow the text/);
  assert.deepEqual(sourceProblems('web/index.html', css('font:600 var(--sp15-5,15.5px)/1.2 var(--ui)') + css('font-size:var(--sp15,15px);width:calc(36px * var(--x10,1));font:inherit')), []);
});

test('the Android side: no text zoom for the pages, a new font size does not restart the two screens, the page is told', () => {
  const manifest = read('app/src/main/AndroidManifest.xml'), main = read('app/src/main/java/uz/bitik/muharrir/MainActivity.java');
  for (const name of ['MainActivity', 'OpenActivity']) assert.match(new RegExp(`android:name="\\.${name}"[^>]*android:configChanges="([^"]*)"`).exec(manifest)[1], /\|fontScale\b/, name);
  assert.deepEqual(main.match(/setTextZoom\([^)]*\)/g), ['setTextZoom(100)'], 'a text zoom enlarges the documents too');
  assert.match(/void onConfigurationChanged\([^]*?\n    }\n/.exec(main)[0], /window\.BitikText\.refresh\(\)/);
});

/* ================= 2. the sizes ================= */

const near = (a, b) => Math.abs(a - b) < .002;
/** Every text of the page as it is at 100 % and at this font size: the interface's is Android's, the document's is what it was. */
async function assertSizes(page, what, scales = [1.3, 2], android) {
  await L.setPhone(page, 1);
  const was = await L.texts(page), n = { interface: was.filter(t => !t.doc).length, document: was.filter(t => t.doc).length }, bad = [];
  for (const scale of scales) {
    const px = L.table(scale, android);
    await L.setPhone(page, scale, { android });
    const now = await L.texts(page);
    assert.equal(now.length, was.length, `${what}: other texts at ${scale}`);
    now.forEach((t, i) => {
      const b = was[i], want = b.doc ? b.size : px[b.size];
      if (!(want && near(t.size, want))) bad.push(`${t.where} "${t.s}" is ${t.size} px at ${scale}, ${b.size} at 1: expected ${want}`);
      if (b.line && !near(t.line / t.size, b.line / b.size) && Math.abs(t.line / t.size - b.line / b.size) > .01) bad.push(`${t.where} "${t.s}": lines of ${t.line} px for letters of ${t.size}, ${b.line} for ${b.size} at 1`);
    });
  }
  assert.deepEqual([...new Set(bad)], [], what);
  assert.ok(n.interface > 0, what + ': no text of the interface');
  return n;
}

const LISTS = `localStorage.getItem('bitik.recent.v1') || localStorage.setItem('bitik.recent.v1', JSON.stringify([1, 2, 3].map(i => ({ uri: 'content://com.android.providers.downloads.documents/document/' + i, name: ['Ijara.pdf', 'Ariza.docx', 'Hisobot.xlsx'][i - 1], size: 1000 * i, t: Date.now() - i * 4e7 }))));
  localStorage.getItem('bitik.fav.v1') || localStorage.setItem('bitik.fav.v1', JSON.stringify([1, 2, 3, 4, 5].map(i => ({ id: 'f' + i, uri: 'content://uz.bitik.muharrir.fav/' + i, name: 'Tanlangan ' + i + '.pdf', size: 1, t: i }))));`;

test('home, Settings, menus and dialogs: every text is as large as Android makes it, on every Android', T, async () => {
  const page = await L.openAt(browser, 'index.html', 1, { ...PHONE, seed: LISTS });
  for (const [android, scales] of [[15, [.8, .85, 1.1, 1.15, 1.3, 1.5, 1.8, 2]], [14, [1.1, 1.3, 2]], [13, [.85, 1.1, 1.3, 2]]]) await assertSizes(page, 'home, Android ' + android, scales, android);
  await page.locator('#recent .rmain').first().dispatchEvent('contextmenu'); await page.waitForSelector('.act-sheet');
  await assertSizes(page, 'the sheet of a file');
  await page.keyboard.press('Escape');
  await page.click('#setBtn');
  await assertSizes(page, 'Settings', [.85, 1.3, 2]);
  await page.click('#langRow'); await page.waitForSelector('.bk-langmenu');
  await assertSizes(page, 'the language menu');
  await page.keyboard.press('Escape');
  await page.click('#diagBtn'); await page.waitForSelector('.dlg.diag');
  await assertSizes(page, 'Diagnostika');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('the editor: the toolbar follows on every tab, the page being written does not', T, async () => {
  const page = await L.openAt(browser, 'editor.html', 1, PHONE);
  await page.evaluate(() => { document.querySelector('#doc').innerHTML = '<h1>Sarlavha</h1><h2>Kiçik</h2><p>Matn <span style="font-size:11pt">mayda</span></p><table><tr><td>Katak</td></tr></table><div class="pb" contenteditable="false"></div>'; });
  for (const tab of ['file', 'home', 'insert', 'page', 'lang']) {
    await page.click(`[data-tab="${tab}"]`);
    const n = await assertSizes(page, 'the editor, tab ' + tab, tab === 'home' ? [.85, 1.3, 2] : [2]);
    assert.ok(n.document >= 5, `${n.document} texts of the document`);
  }
  await page.click('[data-tab="insert"]'); await page.locator('[data-act="table"]').click(); await page.waitForSelector('.pop');
  await assertSizes(page, 'a popover of the editor', [2]);
  // ... and it does not leave the screen when it grows while it is open
  await L.setPhone(page, 2);
  const r = await page.locator('.pop').boundingBox(); assert.ok(r.x >= 0 && r.x + r.width <= 360, JSON.stringify(r));
  // the marks that CSS draws on the paper belong to the paper
  assert.equal(await page.evaluate(() => getComputedStyle(document.querySelector('.pb'), '::after').fontSize), '10px');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('the licences page follows', T, async () => {
  const page = await L.openAt(browser, 'licenses.html', 1, PHONE);
  await assertSizes(page, 'licences', [.85, 1.3, 2]);
  await page.context().close();
});

test('the first frame has the sizes: index, editor and licences', T, async () => {
  for (const [name, body, px] of [['index.html', 15, 27], ['editor.html', 14, 26], ['licenses.html', 15, 27]]) {
    const page = await L.openAt(browser, name, 2, { ...PHONE, seed: `window.__asked = 0; { const a = window.bitikTextSizes; window.bitikTextSizes = s => { window.__asked++; return a(s); }; }
      new MutationObserver((m, o) => { if (document.body) { o.disconnect(); window.__first = { size: document.documentElement.style.getPropertyValue('--sp${body}'), painted: performance.getEntriesByType('paint').length, asked: window.__asked }; } }).observe(document, { childList: true, subtree: true });` });
    assert.equal(L.table(2)[body], px);
    assert.deepEqual(await page.evaluate(() => window.__first), { size: px + 'px', painted: 0, asked: 1 }, `${name}: the sizes came after the page started to draw`);
    assert.equal(await page.evaluate(() => getComputedStyle(document.body).fontSize), px + 'px', name);
    await page.context().close();
  }
});

test('without a phone, and on a phone at 100 %, nothing is set; a phone that answers nonsense leaves the text as it is', T, async () => {
  const style = p => p.evaluate(() => [document.documentElement.getAttribute('style'), getComputedStyle(document.body).fontSize, BitikText.scale]);
  let page = await app.open(browser, 'index.html', PHONE);
  assert.deepEqual(await style(page), [null, '15px', 1]);
  await page.context().close();
  page = await L.openAt(browser, 'index.html', 1, PHONE);
  assert.deepEqual(await style(page), [null, '15px', 1]);
  await L.setPhone(page, 1.3); await L.setPhone(page, 1);
  assert.deepEqual(await style(page), ['', '15px', 1], 'back at 100 % nothing stays');
  await L.setPhone(page, 2);
  for (const answer of ['"{"', '"{}"', '"null"', 'JSON.stringify({ scale: 1.3, phone: 1.3, px: [1, 2] })', 'JSON.stringify({ scale: 1.3, phone: 1.3, px: JSON.parse(s).map(() => -1) })', 'JSON.stringify({ scale: 1.3, phone: 1.3, px: JSON.parse(s).map(() => "x;}*{display:none") })', '(() => { throw new Error("Java exception") })()'])
    assert.equal(await page.evaluate(a => { window.bitikTextSizes = new Function('s', 'return ' + a); BitikText.refresh(); return getComputedStyle(document.body).fontSize; }, answer), '27px', answer);
  assert.ok((await page.evaluate(() => BitikErr.entries().map(e => e.w))).includes('textsize'), 'the journal says so');
  await page.context().close();
});

test('the page asks the Android bridge, with its own object', T, async () => {
  const answer = JSON.stringify(L.answerFor(1.3));
  const page = await app.open(browser, 'index.html', { ...PHONE, seed: `window.BitikAndroid = new Proxy({}, { get: (t, k) => k === 'textSizes' ? function (sp) { if (this !== window.BitikAndroid) throw new Error('Java bridge method can not be invoked on a non-injected object'); const a = ${answer}; return JSON.stringify({ scale: a.scale, phone: a.phone, px: JSON.parse(sp).map(n => a.px[n]) }); } : () => {} });` });
  assert.deepEqual(await page.evaluate(() => [BitikText.scale, getComputedStyle(document.body).fontSize]), [1.3, '19.5px']);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a length can follow a text, and a rule can be for larger text only: none of it at 100 %', T, async () => {
  const page = await L.openAt(browser, 'index.html', 1, PHONE);
  await page.evaluate(() => document.body.insertAdjacentHTML('beforeend', `<style>#t{position:fixed;width:calc(36px * var(--x10,1));height:max(84px, calc(84px * (1 + (var(--x12,1) - 1) / 2)));z-index:1}:root[data-text="larger"] #t{z-index:2}
    #q{container-type:inline-size;width:600px;font-size:var(--sp14,14px)}@media (max-width:419.98px){}@container (max-width:29.99em){#q i{z-index:7}}</style><div id="t"></div><div id="q"><i></i></div>`));
  const got = async (scale, android) => { await L.setPhone(page, scale, { android }); return page.evaluate(() => { const c = getComputedStyle(document.querySelector('#t')); return [c.width, c.height, c.zIndex, getComputedStyle(document.querySelector('#q i')).zIndex].join(' '); }); };
  assert.equal(await got(1), '36px 84px 1 auto');
  assert.equal(await got(2), '72px 126px 2 7', '30 letters of 14 sp are 780 px now: 600 are too few');
  assert.equal(await got(1.3, 13), '46.7969px 96.5938px 2 auto', 'to the 64th of a px in which a browser lays out');
  assert.equal(await got(.85), '30.5938px 84px 1 auto');
  assert.equal(await got(1), '36px 84px 1 auto');
  assert.equal(await page.evaluate(() => document.documentElement.getAttribute('data-text')), null);
  await page.context().close();
});

test('every size the page asks for is in Android\'s table of the tests, and the other way round', T, async () => {
  const page = await app.open(browser, 'index.html', { ...PHONE, seed: 'window.bitikTextSizes = s => { window.__sp = JSON.parse(s); return ""; };' });
  assert.deepEqual(await page.evaluate(() => window.__sp), L.FIXTURE.sp);
  await page.context().close();
});

/* ================= 3. the documents ================= */

/* sample, what of it is a document's content, and a place to scroll to */
const FILES = [
  ['qidiruv.pdf', '.pdfpage'], ['qidiruv.docx', '.docxhost'], ['oqish.docx', '.docxhost'], ['lex.doc', '.paper'], ['normal.xlsx', 'table.grid'], ['kop-varaq.xlsx', 'table.grid'],
  ['qidiruv.txt', '.code,.paper'], ['data.json', '.code'], ['evil.pptx', '.pptxhost,.slides'], ['foto-kichik.jpg', '.imgstage'], ['evil.html', 'html']          // a page of its own in a frame
];
/** The document as drawn: every box and font size of its content relative to the document's own corner. */
const drawn = (page, sel) => (sel === 'html' ? page.frames().find(f => f !== page.mainFrame()) : page).evaluate(sel => {
  const host = sel === 'html' ? document.body : document.querySelector('#vbody').querySelector(sel); if (!host) return null;
  const o = host.getBoundingClientRect(), r = v => Math.round(v * 10) / 10;
  return [host, ...host.querySelectorAll('*')].slice(0, 4000).filter(e => e.getClientRects().length).map(e => { const b = e.getBoundingClientRect(); return [e.localName, r(b.left - o.left), r(b.top - o.top), r(b.width), r(b.height), [...e.childNodes].some(n => n.nodeType === 3 && n.data.trim()) ? getComputedStyle(e).fontSize : ''].join(); });
}, sel);

test('no kind of document changes with the phone\'s font size: the same boxes, the same letters', T, async () => {
  for (const [file, sel] of FILES) {
    const page = await L.openAt(browser, 'index.html', 1, { viewport: { width: 420, height: 860 } });
    await app.openFile(page, file);
    const was = await drawn(page, sel); assert.ok(was && was.length, `${file}: no ${sel}`);
    const texts = (await L.texts(page)).filter(t => t.doc);
    if (!/foto|html|pdf/.test(file)) assert.ok(texts.length >= 1, `${file}: ${texts.length} texts of the document`);
    await assertSizes(page, file, [2]);
    await L.setPhone(page, 2);
    assert.deepEqual(await drawn(page, sel), was, `${file}: the document was laid out differently at 200 %`);
    assert.deepEqual(page.errors, [], file);
    // and one that is opened on a phone at 200 % is what it is at 100 %
    const big = await L.openAt(browser, 'index.html', 2, { viewport: { width: 420, height: 860 } });
    await app.openFile(big, file);
    assert.deepEqual(await drawn(big, sel), was, `${file}: opened at 200 % it is another`);
    await page.context().close(); await big.context().close();
  }
});

test('what the app itself says in the viewer follows: the list of an archive, the password form, the cards, menu and dialogs', T, async () => {
  const page = await L.openAt(browser, 'index.html', 1, PHONE);
  await app.openFile(page, 'arxiv.zip'); await page.waitForSelector('.arc-list');
  assert.equal((await assertSizes(page, 'an archive', [.85, 1.3, 2])).document, 0, 'the list of an archive is no document');
  await app.openFile(page, 'parol.pdf'); await page.waitForSelector('#pwForm');
  await assertSizes(page, 'the password form');
  await app.openFile(page, 'qidiruv.pdf');
  await page.click('#moreBtn'); await page.waitForSelector('.vsheet-back.open');
  await assertSizes(page, 'the ⋮ menu');
  await page.keyboard.press('Escape'); await page.keyboard.press('Control+f'); await page.waitForTimeout(300);
  await assertSizes(page, 'the find bar');
  await page.context().close();
});

test('Word in page view, a sheet being edited and the reading size keep their sizes too', T, async () => {
  const page = await L.openAt(browser, 'index.html', 1, PHONE);
  await app.openFile(page, 'qidiruv.docx');
  const mode = () => page.evaluate(() => document.querySelector('.docxhost').classList.contains('rd'));
  assert.equal(await mode(), true, 'a phone opens Word in reading view');
  await page.click('.rdaa'); await page.click('.rdsize [data-d="1"]');
  let was = await drawn(page, '.docxhost');
  await assertSizes(page, 'reading view, enlarged', [2]); await L.setPhone(page, 2);
  assert.deepEqual(await drawn(page, '.docxhost'), was);
  await L.setPhone(page, 1);
  await page.evaluate(() => document.body.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true }))); await page.click('.rdseg [data-m="page"]'); await page.waitForTimeout(400);
  assert.equal(await mode(), false);
  was = await drawn(page, '.docxhost'); await L.setPhone(page, 2);
  assert.deepEqual(await drawn(page, '.docxhost'), was);
  await page.context().close();

  const sheet = await L.openAt(browser, 'index.html', 1, PHONE);
  await app.openFile(sheet, 'normal.xlsx');
  await sheet.click('#editBtn'); await sheet.waitForTimeout(400);
  await sheet.locator('table.grid td').first().click(); await sheet.waitForSelector('#cellIn');
  was = await drawn(sheet, 'table.grid');
  const n = await assertSizes(sheet, 'a sheet being edited', [2]); assert.ok(n.document > 3);
  await L.setPhone(sheet, 2);
  assert.deepEqual(await drawn(sheet, 'table.grid'), was);
  // the field under the table is a field of the interface: nothing else could enlarge it
  assert.equal(await sheet.evaluate(() => getComputedStyle(document.querySelector('#cellIn')).fontSize), '28px');
  await sheet.context().close();
});

test('a change while a document is open: no reload, still open, still at its place; the rest of the page hears of it once', T, async () => {
  const n = await openNative(browser, { ...PHONE, seed: L.seed(1) }), page = n.page;
  for (const [file, wait] of [['qidiruv.pdf', 1500], ['oqish.docx', 1500]]) {
    await n.open(file); await page.waitForTimeout(wait);
    const at = () => page.evaluate(() => { const b = document.querySelector('#vbody'); return { top: Math.round(b.scrollTop), open: !document.querySelector('#viewer').hidden, mark: window.__mark, name: document.querySelector('.v-top .tt b').textContent }; });
    await page.evaluate(() => { window.__mark = 1; window.__heard = []; if (!window.__ear) document.addEventListener('bitik:text', window.__ear = e => window.__heard.push(e.detail.scale)); document.querySelector('#vbody').scrollTop = 500; });
    await page.waitForTimeout(300);
    const was = await at(); assert.ok(was.open && was.top > 400, JSON.stringify(was));
    await L.setPhone(page, 1.3); await page.waitForTimeout(400);
    assert.deepEqual(await at(), was, file);
    await page.evaluate(() => BitikText.refresh());          // the display size changed, or nothing did: nobody hears of it
    assert.deepEqual(await page.evaluate(() => window.__heard), [1.3]);
    await L.setPhone(page, 1); await page.evaluate(() => window.bitikBack());
  }
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('the cover picture of a favourite is drawn as at 100 %', T, async () => {
  const cover = async scale => {
    const n = await openNative(browser, { ...PHONE, seed: L.seed(scale) });
    await n.open('muqova.docx'); await n.page.waitForTimeout(800);
    await n.page.click('#moreBtn'); await n.page.click('.vs-row[data-row="fav"]'); await n.page.click('.vdlg .btn.primary');
    await assert.doesNotReject(async () => { for (let i = 0; i < 60 && !n.store.size; i++) await n.page.waitForTimeout(250); assert.ok(n.store.size, 'no cover was made'); });
    const b = [...n.store.values()][0].bytes; await n.page.context().close(); return b;
  };
  assert.ok((await cover(1)).equals(await cover(2)), 'another picture at 200 %');
});

/* ================= Diagnostika ================= */

test('Diagnostika says how large the text is, in every language, and copies it', T, async () => {
  const want = { uz: ['Şrift ölçami: 130%', 'Şrift ölçami: 200% (telefon sozlamasida 250%)'], uzc: ['Шрифт ўлчами: 130%', 'Шрифт ўлчами: 200% (телефон созламасида 250%)'], kaa: ['Shrift ólshemi: 130%', 'Shrift ólshemi: 200% (telefon sazlawlarında 250%)'],
    ru: ['Размер шрифта: 130%', 'Размер шрифта: 200% (в настройках телефона 250%)'], en: ['Font size: 130%', 'Font size: 200% (the phone is set to 250%)'] };
  for (const [lang, [plain, beyond]] of Object.entries(want)) {
    const page = await L.openAt(browser, 'index.html', 1.3, { ...PHONE, lang, seed: 'window.__copied = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => k === "copy" ? s => window.__copied.push(s) : () => {} });' });
    await page.click('#setBtn'); await page.click('#diagBtn'); await page.waitForSelector('.diag-text');
    const lines = async () => (await page.textContent('.diag-text')).split('\n');
    assert.ok((await lines()).includes(plain), lang + ': ' + (await lines()).slice(0, 8).join(' | '));
    await L.setPhone(page, 2, { phone: 2.5 });
    assert.ok((await lines()).includes(beyond), `${lang}, changed while the sheet is open: ` + (await lines()).slice(0, 8).join(' | '));
    await page.click('[data-a="copy"]');
    assert.ok((await page.evaluate(() => window.__copied[0])).split('\n').includes(beyond), lang + ': not in the copied text');
    await page.context().close();
  }
});

/* ================= 4. the judge ================= */

const PIECE = `<div id="probe" style="position:fixed;inset:0;z-index:99;background:#fff;color:#000;overflow:hidden;font-size:var(--sp15,15px);padding:10px">HERE</div>`;
async function judge(html, opts) {
  const page = await L.openAt(browser, 'index.html', 1, PHONE);
  await page.evaluate(h => document.body.insertAdjacentHTML('beforeend', h), PIECE.replace('HERE', html));
  const r = await L.checkScreen(page, '#probe', { scales: [2], ...opts }); await page.context().close();
  return r[200];
}
test('the judge finds each kind of damage', T, async () => {
  const cases = [
    ['a label cut off below by its box', '<button style="display:block;height:20px;padding:0;border:0;overflow:hidden">Saqlaş</button>', /^clipped: "Saqlaş" in button is cut off by [\d.]+ px \(above or below\)/],
    ['a label cut off sideways', '<div style="width:120px;overflow:hidden;white-space:nowrap">Tanlanganlar</div>', /^clipped: "Tanlanganlar" .*sideways/],
    ['a label cut a little at 100 % and a lot now', '<div style="height:14px;overflow:hidden">Saqlaş</div>', /^clipped: "Saqlaş" .*\([\d.]+ px at 100 %\)/],
    ['a field too low for its text', '<input value="Matn" style="height:24px;padding:0;border:1px solid;font:inherit">', /^clipped: the text "Matn" is/],
    ['a placeholder wider than its field', '<input placeholder="Fayl nomi" style="width:90px;height:60px;font:inherit">', /^clipped: "Fayl nomi" is [\d.]+ px wider/],
    ['two labels on each other', '<div style="position:relative;height:60px"><span style="position:absolute;left:0;top:0">Birinçi</span><span style="position:absolute;left:70px;top:0">Ikkinçi</span></div>', /^overlap: "Birinçi" in span and "Ikkinçi" in span/],
    ['two buttons on each other', '<div style="position:relative"><button style="font:inherit;position:absolute;left:0">Oçiş</button><button style="font:inherit;position:absolute;left:60px">Yopiş</button></div>', /^overlap: .*button/],
    ['a button pushed off the screen sideways', '<div style="display:flex;white-space:nowrap"><b style="flex:none">Juda uzun bir sarlavha</b><button style="flex:none;font:inherit">Yopiş</button></div>', /^off the screen: the control button "Yopiş"|^clipped: the control button "Yopiş"/],
    ['a button pushed off the screen below', '<p style="font-size:var(--sp24,24px);margin:0;height:auto">' + 'Uzun matn. '.repeat(75) + '</p><button style="font:inherit">Saqlaş</button>', /the control button "Saqlaş"/],
    ['a text that leaves its card', '<div style="background:#ddd;height:50px;width:300px">Bu matn kartada ikki yoki uç qatorni egallaydi, keyin sığmaydi</div>', /^sticks out: /],
    ['a control that got smaller', '<div style="display:flex;width:300px"><b style="flex:none">Sarlavha matni</b><button aria-label="Yana" style="flex:0 1 44px;min-width:0;height:44px;padding:0;border:0"></button></div><style>#probe b{width:calc(var(--sp15,15px) * 18)}</style>', /^smaller: the control button "Yana" is [\d.]+ px wide, \d+ at 100 %/],
    ['a text under another box', '<div style="position:relative;height:40px"><span>Tanlangan</span><i style="position:absolute;left:85px;top:0;width:200px;height:40px;background:#ccc"></i></div>', /^covered: "Tanlangan" in span lies under i/],
    ['a word cut in two', '<div style="width:200px;word-break:break-all">Tanlangan fayllar</div>', /^broken word: "fayllar"/],
  ];
  for (const [what, html, re] of cases) {
    const r = await judge(html), hit = r.problems.filter(l => re.test(l));
    assert.ok(hit.length, `${what}: not found; it said: ${JSON.stringify(r)}`);
  }
});
test('the judge says nothing about a sound screen, nor about what was so at 100 % already', T, async () => {
  const sound = {
    'text that wraps in a card that grows': '<div style="background:#ddd;border-radius:9px;padding:12px;min-height:52px">Bu matn kartada bir neça qatorni egallaydi va karta u bilan ösadi</div><button style="font:inherit;min-height:44px;min-width:88px">Saqlaş</button>',
    'a long list that scrolls under a floating button': '<div style="position:absolute;inset:0"><div style="height:100%;overflow-y:auto;padding-bottom:120px">' + '<button style="display:block;width:100%;min-height:56px;font:inherit">Hisobot</button>'.repeat(20) + '</div><button style="position:absolute;right:16px;bottom:20px;min-height:52px;font:inherit">Fayl oçiş</button></div>',
    'a strip that scrolls sideways': '<div style="display:flex;overflow-x:auto;gap:8px">' + '<button style="flex:none;min-height:44px;font:inherit">Varaq</button>'.repeat(9) + '</div>',
    'a name with "…"': '<div style="width:120px;overflow:hidden;white-space:nowrap;text-overflow:ellipsis">Hisobot</div>',
    'a name with "…" at 100 % too, in a card that cuts': '<div style="overflow:hidden;width:200px"><div style="display:flex;align-items:center"><span style="min-width:0;overflow:hidden;white-space:nowrap;text-overflow:ellipsis">Ijara shartnomasi 2026-yil yanvar.pdf</span><button style="flex:none;font:inherit;min-height:44px">Oçiş</button></div></div>',
    'a name of two lines, the rest cut': '<div style="overflow:hidden;width:150px"><div style="display:-webkit-box;-webkit-box-orient:vertical;-webkit-line-clamp:2;height:2.5em;line-height:1.25;overflow:hidden">Ijara shartnomasi 2026-yil yanvar oyi uçun</div></div>',
    'a label for screen readers': '<span style="position:absolute;width:1px;height:1px;overflow:hidden">Boşqa amallar uçun bosib turing</span><b>Matn</b>',
    'damage of 100 %': '<div style="height:8px;overflow:hidden;font-size:15px">Kesilgan</div>',
  };
  for (const [what, html] of Object.entries(sound)) assert.deepEqual((await judge(html)).problems, [], what);
  assert.match((await judge(sound['a name with "…"'].replace('120px', '70px'))).look.join(), /^shortened: "Hisobot"/, 'a text that is shortened now is listed for a person');
  assert.deepEqual((await judge('<div style="height:20px;overflow:hidden">Kesilgan</div>', { ignore: [/Kesilgan/] })).problems, []);
  const page = await L.openAt(browser, 'index.html', 1, PHONE);
  await assert.rejects(L.checkScreen(page, '#nowhere'), /nothing at #nowhere/); await assert.rejects(L.checkScreen(page, '#settings'), /not on the screen/);
  await page.context().close();
});
test('assertScreen fails with a list of what is wrong, and leaves the page at 100 %', T, async () => {
  const page = await L.openAt(browser, 'index.html', 1, PHONE);
  await page.evaluate(h => document.body.insertAdjacentHTML('beforeend', h), PIECE.replace('HERE', '<div style="height:20px;overflow:hidden">Kesilgan</div>'));
  await assert.rejects(L.assertScreen(page, '#probe'), /#probe: 2 problem\(s\)[^]*130 %: clipped: "Kesilgan"[^]*200 %: clipped/);
  assert.equal(await page.evaluate(() => BitikText.scale), 1);
  await page.context().close();
});
