'use strict';
/* The interface follows the phone's font size, the documents do not (web/textsize.js, docs/large-text.md):
   1. the sources: every font size of the interface is written so that it follows, and the documents' own are listed here;
   2. the sizes: exactly Android's on every screen, in the first frame, and after a change while the page is open;
   3. the documents: the same at 100 % and 200 %, for every kind of file, and still open after the change; a file that is saved
      is the same file;
   4. the judge that the screens' own tests use (tests/lib/textsize.js) finds what it is there to find. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('../lib/app');
const { openNative } = require('../lib/native');
const L = require('../lib/textsize');

let browser;
before(async () => { app.requireBuild(); browser = await L.launch(); });          // a browser that, like the WebView, draws no letters under 8 px
after(async () => { await browser.close(); });
const T = { timeout: 180000 };
const PHONE = { viewport: { width: 360, height: 740 } };

/* ================= 1. the sources ================= */

const ROOT = path.join(__dirname, '..', '..');
const SOURCES = ['web/index.html', 'web/editor-src.html', 'web/licenses.html', ...fs.readdirSync(path.join(ROOT, 'web')).filter(f => f.endsWith('.js')).map(f => 'web/' + f)];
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
  ['web/thumbs.js', 'script { font:15px sans-serif }', 'the cover picture of a document'],
  ['web/editor-src.html', '.doc { font-size:14pt }', 'the document being written'],
  ['web/editor-src.html', '.doc h1 { font-size:20pt }', 'the same'],
  ['web/editor-src.html', '.doc h2 { font-size:16pt }', 'the same'],
  ['web/editor-src.html', '.doc h3,.doc h4,.doc h5,.doc h6 { font-size:13pt }', 'the same'],
  ['web/editor-src.html', '.doc .pb::after { font:500 10px/14px var(--ui) }', 'the label of a page break: lies on the paper and shrinks with it'],
  ['web/editor-src.html', '.pmark span { font:500 10px var(--ui) }', 'the number of a page: the same'],
  ['web/editor-src.html', 'body { font-size:14pt }', 'the exported document'],
  ['web/editor-src.html', 'h1 { font-size:20pt }', 'the same'],
  ['web/editor-src.html', 'h2 { font-size:16pt }', 'the same'],
  ['web/editor-src.html', 'h3 { font-size:13pt }', 'the same'],
  ['web/editor-src.html', "script { fontSize = pendingSize + 'pt' }", 'the size chosen for the document\'s text'],
  ['web/editor-src.html', 'script { fontSize = value }', 'the same'],
  ['web/editor-src.html', "script { 'fontSize' }", 'the same: the name of the editing command that sets it'],
  ['web/editor-src.html', "script { 'fontSize' }", 'the same'],
  ['web/editor-src.html', "script { 'fontSize' }", 'the same'],
  ['web/editor-src.html', "script { 'fontSize' }", 'the same'],
];
const FOLLOWS = /^var\(--sp(\d+(?:-5)?),(\d+(?:\.5)?)px\)$/;
/* "what the parent has". Not `initial`: that is the browser's own 16 px, which follows nothing */
const KEYWORD = /^(inherit|unset)$/i;
/* a line height that follows its letters: a number, em or %, or none of its own */
const LINE = /^(normal|inherit|unset|[\d.]+(?:em|%)?)$/i;
const FIXED_LENGTH = /[\d.](?:px|pt|pc|cm|mm|in|q|rem|vw|vh|vmin|vmax)\b/i;

/** Every place that sets a font size: { where, how, size, line } (size: the size part of the value; line: the line height in a `font`). */
function fontSizes(file, text) {
  const out = [], html = file.endsWith('.html');
  const add = (where, prop, value) => {
    value = value.trim().replace(/\s*!important$/i, '');
    const m = /^font$/i.test(prop) ? /^((?:(?:italic|bold|\d{3}) )*)(var\([^()]*\)|[^\s/]+)(?:\s*\/\s*([^\s]+))?/i.exec(value) : null;
    if (KEYWORD.test(value)) return;
    out.push({ where, how: `${prop.toLowerCase()}:${value}`, size: m ? m[2] : value, line: m && m[3] ? m[3] : '' });
  };
  let rest = text;
  if (html) rest = text.replace(/<style\b[^>]*>([\s\S]*?)<\/style>/gi, (m, css) => {
    for (const [, sel, body] of css.replace(/\/\*[\s\S]*?\*\//g, '').replace(/\$\{[^{}]*\}/g, 'x').matchAll(/([^{}]+)\{([^{}]*)\}/g))
      for (const [, p, v] of body.matchAll(/(?:^|;)\s*(font|font-size)\s*:\s*([^;]+)/gi)) add(sel.trim(), p, v);
    return '';
  });
  rest = rest.replace(/\/\*[\s\S]*?\*\//g, '').replace(/<!--[\s\S]*?-->/g, '').replace(/(^|\s)\/\/.*$/gm, '');
  // what scripts write: CSS in strings and style="..." attributes, and the properties of a style object or a canvas
  for (const [, p, v] of rest.matchAll(/(?<![\w-])(font|font-size)\s*:\s*((?:var\([^()]*\)|[^;}"'`<>{])+)/gi)) add('script', p, v);
  /* ... and every other way to a font size: a value put together from pieces ('font-size:' + n + 'px'), a style object's property
     by any of its names, an attribute (SVG's font-size="12", <font size>), the browser's own text scaling */
  const WAYS = [/(?<![\w-])font(?:-size)?\s*:\s*['"`]\s*\+[^;]*/, /\.font\s*=\s*[^;]+/, /\bfontSize\s*=(?!=)\s*[^;)]+/, /\bfontSize\s*:\s*[^;,)}]+/, /setProperty\(\s*['"]font[^)]*\)/,
    /['"]font-?size['"]/, /(?<![\w-])font-size\s*=\s*["']?[^\s"'>]*/, /<font\b[^>]*/, /\.(?:zoom|textSizeAdjust|webkitTextSizeAdjust)\s*=(?!=)[^;]+/];
  for (const [m] of rest.matchAll(new RegExp(WAYS.map(r => r.source).join('|'), 'gi'))) out.push({ where: 'script', how: m.trim(), size: '', line: '' });
  return out;
}

/** What is wrong with the font sizes of a source: a list of lines. used: collects which lines of FIXED were needed. */
function sourceProblems(file, text, used = new Set()) {
  const out = [], flat = s => s.replace(/\s+/g, ' ').trim();
  for (const { where, how, size, line: high } of fontSizes(file, text)) {
    if (/^\w+\.zoom|^\.zoom/.test(how)) continue;                       // the documents' own zoom: not a font size
    const m = FOLLOWS.exec(size);
    if (m) {
      if (m[1].replace('-', '.') !== m[2]) out.push(`${file}: ${where} { ${how} }: the name and the px must be the same number`);
      else if (!L.FIXTURE.sp.includes(+m[2])) out.push(`${file}: ${where} { ${how} }: ${m[2]} is not one of the sizes that web/textsize.js asks the phone for`);
      if (high && !LINE.test(high)) out.push(`${file}: ${where} { ${how} }: the line height ${high} does not follow the text; use a number or em`);
      continue;
    }
    const line = flat(`${where} { ${how} }`), i = FIXED.findIndex(([f, l], i) => f === file && !used.has(i) && (l === line || (l === 'script { ' + flat(how) + ' }' && where === 'script')));
    if (i < 0) out.push(`${file}: ${line}: does not follow the phone's font size: write var(--sp15,15px), or, for the content of a document, a line in FIXED`);
    else used.add(i);
  }
  // the name must never stand without its px: at 100 % and in a plain browser the px is all there is
  for (const [m] of text.matchAll(/var\(\s*--sp[^)]*\)/g)) if (!FOLLOWS.test(m)) out.push(`${file}: ${m}: must be written like var(--sp15-5,15.5px)`);
  for (const [m] of text.matchAll(/var\(\s*--x\d[^)]*\)/g)) { const x = /^var\(--x(\d+(?:-5)?),1\)$/.exec(m); if (!x || !L.FIXTURE.sp.includes(+x[1].replace('-', '.'))) out.push(`${file}: ${m}: must be written like var(--x15-5,1), with a size that web/textsize.js asks the phone for`); }
  // lengths that belong to a text and would stay behind when it grows, however they are written (18PX, calc(18px))
  for (const [m, v] of text.matchAll(/(?<![\w-])line-height\s*:\s*([^;}"'`<>]+)/gi)) if (!LINE.test(v.trim().replace(/\s*!important$/i, ''))) out.push(`${file}: ${flat(m)}: does not follow the text; use a number or em`);
  for (const [m, v] of text.matchAll(/(?<![\w-])(?:letter|word)-spacing\s*:\s*([^;}"'`<>]+)/gi)) if (FIXED_LENGTH.test(v)) out.push(`${file}: ${flat(m)}: does not follow the text; use a number or em`);
  for (const [m] of text.matchAll(/(?<![\w-])[\d.]+rem\b/gi)) out.push(`${file}: ${m}: does not follow the text; use a number or em`);
  for (const [m] of text.matchAll(/(?<![\w])(?:-webkit-)?text-size-adjust\s*:[^;}"'`<>]*/gi)) out.push(`${file}: ${flat(m)}: the browser's own text scaling would enlarge the documents too`);
  return out;
}

test('every font size in the sources follows the phone, or is the content of a document and says why', () => {
  const used = new Set(), problems = SOURCES.flatMap(f => sourceProblems(f, read(f), used));
  FIXED.forEach(([f, l], i) => { if (!used.has(i)) problems.push(`FIXED: ${f}: ${l}: not in the source any more`); });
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
  bad('web/editor-src.html', '<script>x = `<style>body{width:${(a - b).toFixed(1)}px;font-size:15px}</style>`</script>', /body \{ font-size:15px \}: does not/);
  bad('web/editor-src.html', '<b style="font-size:15px">', /does not follow/);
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
  // ... in the short form, by a keyword, in capitals, inside calc()
  bad('web/index.html', css('font:600 var(--sp14,14px)/20px var(--ui)'), /the line height 20px does not follow the text/);
  bad('web/index.html', css('font:600 var(--sp14,14px) / calc(20px) var(--ui)'), /the line height calc\(20px\) does not follow/);
  bad('web/index.html', css('font-size:initial'), /\.new \{ font-size:initial \}: does not follow/);
  bad('web/index.html', css('font:initial'), /\.new \{ font:initial \}: does not follow/);
  bad('web/index.html', css('FONT-SIZE:15px'), /\.new \{ font-size:15px \}: does not follow/);
  bad('web/index.html', css('Font:600 15PX/1.2 var(--ui)'), /does not follow/);
  bad('web/index.html', css('line-height:calc(18px)'), /line-height:calc\(18px\): does not follow the text/);
  bad('web/index.html', css('line-height:18PX'), /does not follow the text/);
  bad('web/index.html', css('LINE-HEIGHT:1.2rem'), /does not follow the text/);
  bad('web/index.html', css('word-spacing:4px'), /word-spacing:4px: does not follow the text/);
  bad('web/index.html', css('letter-spacing:calc(1PX + .1em)'), /does not follow the text/);
  bad('web/index.html', css('-webkit-text-size-adjust:none'), /text scaling/);
  bad('web/index.html', css('text-size-adjust:150%'), /text scaling/);
  // ... by a script, in every way a script can
  bad('web/new.js', "e.style.cssText = 'font-size:' + n + 'px'", /script \{ font-size:' \+ n \+ 'px' \}: does not follow/);
  bad('web/new.js', 'e.style.cssText = "font:" + size + "px sans-serif"', /does not follow/);
  bad('web/new.js', "Object.assign(e.style, { fontSize: '15px' })", /script \{ fontSize: '15px' \}: does not follow/);
  bad('web/new.js', "e.style['font-size'] = '15px'", /script \{ 'font-size' \}: does not follow/);
  bad('web/new.js', 'e.style["fontSize"] = "15px"', /script \{ "fontSize" \}: does not follow/);
  bad('web/new.js', "e.style.webkitTextSizeAdjust = '150%'", /does not follow/);
  bad('web/index.html', '<font size="5">Katta</font>', /script \{ <font size="5" \}: does not follow/);
  bad('web/index.html', '<svg><text font-size="12">A</text></svg>', /script \{ font-size="12 \}: does not follow/);
  bad('web/new.js', "t.setAttribute('font-size', 12)", /does not follow/);
  assert.deepEqual(sourceProblems('web/index.html', css('font:600 var(--sp15-5,15.5px)/1.2 var(--ui)') + css('font-size:var(--sp15,15px);width:calc(36px * var(--x10,1));font:inherit;line-height:1.35!important;letter-spacing:.02em;word-spacing:1em;line-height:120%')
    + '<script>const size = getComputedStyle(e).fontSize, same = a.fontSize === b.fontSize;</script>'), []);
});

/** Java without its comments: a call that stands in a comment is no call. Strings stay as they are, with what is in them. */
const javaCode = s => s.replace(/"(?:[^"\\\n]|\\.)*"|'(?:[^'\\\n]|\\.)*'|\/\/[^\n]*|\/\*[^]*?\*\//g, m => m[0] === '/' ? m.replace(/[^\n]/g, '') || ' ' : m);
/** What is wrong with the Android side, read off its sources (the behaviour itself is tested on a device: tests/device). */
function androidSide(manifestXml, mainJava) {
  const bad = [], manifest = manifestXml.replace(/<!--[^]*?-->/g, ''), main = javaCode(mainJava);
  const need = (ok, what) => { if (!ok) bad.push(what); };
  for (const name of ['MainActivity', 'OpenActivity']) { const m = new RegExp(`android:name="\\.${name}"[^>]*android:configChanges="([^"]*)"`).exec(manifest); need(m && /\|fontScale\b/.test(m[1]), `${name}: a new font size restarts the screen`); }
  need(JSON.stringify(main.match(/setTextZoom\([^)]*\)/g)) === '["setTextZoom(100)"]', 'setTextZoom(100), once: a text zoom enlarges the documents too');
  // Android 7 does not always call onConfigurationChanged for a new font size (MainActivity.syncText says why): the application's
  // callback, onResume and the window focus look too
  const body = name => (new RegExp(`\\n    (?:public |protected |private )?void ${name}\\([^]*?\\n    }\\n`).exec(main) || [''])[0];
  for (const [name, call] of [['onConfigurationChanged', 'syncText("changed", c)'], ['onResume', 'syncText("resume", null)'], ['onWindowFocusChanged', 'syncText("focus", null)']]) need(body(name).includes(call), `${name} does not call ${call}`);
  need(/(?<!un)registerComponentCallbacks\(textWatch\)/.test(main) && /unregisterComponentCallbacks\(textWatch\)/.test(main), 'the application\'s callback is not registered, or not taken away');
  need(/public void onConfigurationChanged\(Configuration c\) \{ syncText\("application", c\); \}/.test(main), 'the application\'s callback does not call syncText("application", c)');
  need(/if \(TextSizes\.KEY\.equals\(key\)\) syncText\("chosen", null\);/.test(main), 'a size chosen in Settings does not call syncText("chosen", null)');
  need(/(?<!un)registerOnSharedPreferenceChangeListener\(textChosen\)/.test(main) && /unregisterOnSharedPreferenceChangeListener\(textChosen\)/.test(main), 'the choice is not listened to, or the listener is not taken away');
  need(/host\.page\.ask\(REFRESH_TEXT,/.test(body('syncText')), 'syncText does not ask the page');
  return bad;
}
test('the Android side: no text zoom for the pages, a new font size does not restart the two screens, the page is told wherever a change can show', () => {
  const manifest = read('app/src/main/AndroidManifest.xml'), main = ['MainActivity', 'WebHost'].map(n => read(`app/src/main/kotlin/uz/bitik/muharrir/${n}.java`)).join('\n');          // the screen and its WebView
  assert.deepEqual(androidSide(manifest, main), []);
  /* ... and what is asked for must be code: each of these lines put into a comment (or taken out) is noticed. A source that
     only names the call in a comment passed here once. */
  const without = (text, piece, other) => { assert.equal(text.split(piece).length, 2, 'once in the source: ' + piece); return text.replace(piece, other); };
  for (const [piece, other, message] of [
    ['if (hasFocus) syncText("focus", null);', '// if (hasFocus) syncText("focus", null);', /onWindowFocusChanged does not call/],
    ['syncText("resume", null);', '/* syncText("resume", null); */', /onResume does not call/],
    ['syncText("changed", c);', '/* was:\n        syncText("changed", c);\n        */', /onConfigurationChanged does not call/],
    ['s.setTextZoom(100);', '// s.setTextZoom(100);', /setTextZoom\(100\), once/],
    ['s.setTextZoom(100);', 's.setTextZoom(100); s.setTextZoom(fontPercent);', /setTextZoom\(100\), once/],
    ['getApplicationContext().registerComponentCallbacks(textWatch);', '// getApplicationContext().registerComponentCallbacks(textWatch);', /callback is not registered/],
    ['{ syncText("application", c); }', '{ /* syncText("application", c); */ }', /does not call syncText\("application", c\)/],
    ['if (TextSizes.KEY.equals(key)) syncText("chosen", null);', '/* syncText("chosen", null); */', /a size chosen in Settings does not call/],
    ['TextSizes.prefs(this).registerOnSharedPreferenceChangeListener(textChosen);', '', /the choice is not listened to/],
    ['host.page.ask(REFRESH_TEXT,', '// host.page.ask(REFRESH_TEXT,\n        host.page.ask("0",', /syncText does not ask the page/],
  ]) assert.match(androidSide(manifest, without(main, piece, other)).join('\n'), message, other);
  // a comment that names a call, or a string with "//" in it, is not taken for code or for a comment
  assert.equal(javaCode('a("http://x"); // b();\nc(\'"\'); /* d();\n e(); */ f("/* g */");'), 'a("http://x");  \nc(\'"\'); \n f("/* g */");');
  assert.match(androidSide(manifest.replace(/(android:name="\.MainActivity"[^>]*)\|fontScale"/, '$1"><!-- |fontScale" --'), main).join('\n'), /MainActivity: a new font size restarts the screen/);
  // what the Android side runs in the page, run here: it asks the page to fetch its sizes again and says what came of it
  const script = /REFRESH_TEXT = ("[^]*?");\n/.exec(main)[1].split(/"\s*\+\s*"/).join('').slice(1, -1);
  const run = BitikText => new Function('window', 'return ' + script)({ BitikText });
  assert.equal(run(undefined), 'none'); assert.equal(run({}), 'none'); assert.equal(run({ refresh: 1 }), 'none', 'an element of a document with this id is not the page\'s own object');
  assert.equal(run({ refresh: () => true, phone: 2.5, scale: 2 }), 'changed 2.5 2'); assert.equal(run({ refresh: () => false, phone: 1, scale: 1 }), 'same 1 1');
});

/** Where the size that was chosen in Settings has to arrive, and no computer test can follow it: { file: [what must stand there as code, what is wrong without it] }. */
const CHOSEN = {
  'app/src/main/kotlin/uz/bitik/muharrir/PhoneHome.kt': [
    ['text = TextSizes.of(screen),\n        ),', 'the first frame of the native pages'],
    ['override fun textSize(now: TextSetting) = model.textSize(now)\n', 'the native pages, when the size changes'],
    ['override fun chooseText(choice: TextChoice) = TextSizes.choose(TextSizes.prefs(screen), choice)', 'the choice itself is not kept'],
    ['textScale = text.used, phoneTextScale = text.phone, textIsChosen = text.choice != TextChoice.Phone,', 'Diagnostika'],
  ],
  'app/src/main/kotlin/uz/bitik/muharrir/TextSizes.kt': [
    ['fun of(context: Context) = TextSetting(phone(context), chosen(prefs(context)))', 'everything'],
    ['val setting = of(context)', 'the pages: the setting'],
    ['val metrics = measuredBy(setting, context) { context.createConfigurationContext(only(it)) }.resources.displayMetrics', 'the pages: the sizes'],
    ['fun forAndroid(context: Context): Configuration? = chosen(prefs(context)).percent?.let { only(it / 100f) }', 'the player and the link dialog'],
  ],
  'app/src/main/kotlin/uz/bitik/muharrir/PlayerActivity.java': [
    ['Configuration chosen = TextSizes.forAndroid(base);\n        if (chosen != null) applyOverrideConfiguration(chosen);', 'the player'],
  ],
  'app/src/main/kotlin/uz/bitik/muharrir/MainActivity.java': [
    ['if (home != null) home.textSize(now);', 'the native pages, when anybody notices a change'],
    ['Configuration chosen = TextSizes.forAndroid(this);', 'the link dialog'],
    ['if (sized != null) sized.applyOverrideConfiguration(chosen);', 'the link dialog'],
    ['new AlertDialog.Builder(sized == null ? this : sized)', 'the link dialog'],
  ],
  'app/src/main/kotlin/uz/bitik/muharrir/Bridge.java': [['screen.textTold = a.setting;', 'the page is asked again for a size it has, or never']],
  // the pages themselves are tapped in the gallery (SettingsBehave); here only that the app shows those
  'feature/home/src/main/kotlin/uz/bitik/home/HomeView.kt': [['private fun Pages(model: HomeModel, opening: Opening) = AppPages(model.state.collectAsState().value, opening, model::on, model::on, model::on, model::on)', 'the native pages']],
};
const chosenSide = code => Object.entries(CHOSEN).flatMap(([file, needs]) => needs.filter(([piece]) => !javaCode(code(file)).includes(piece)).map(([piece, what]) => `${file}: the chosen size does not reach: ${what} (${piece})`));
test('the size chosen in Settings: read off the sources that it reaches the first frame, every change, the pages, the player and the link dialog', () => {
  assert.deepEqual(chosenSide(read), []);
  for (const [file, needs] of Object.entries(CHOSEN)) for (const [piece] of needs) {
    const text = read(file); assert.equal(text.split(piece).length, 2, `once in ${file}: ${piece}`);
    for (const other of ['', `/* ${piece} */`]) assert.equal(chosenSide(f => f === file ? text.replace(piece, () => other) : read(f)).length, 1, `not noticed in ${file}: ${piece} as "${other}"`);
  }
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
      const b = was[i], want = b.doc ? b.size : Math.max(L.SMALLEST, px[b.size]);          // 9 sp at 85 %: 8 px, the least a WebView draws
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
  for (const answer of ['"{"', '"{}"', '"null"', 'JSON.stringify({ scale: 1.3, phone: 1.3, px: [1, 2] })', 'JSON.stringify({ scale: 1.3, phone: 1.3, px: JSON.parse(s).map(() => -1) })', 'JSON.stringify({ scale: 1.3, phone: 1.3, px: JSON.parse(s).map(() => "x;}*{display:none") })', '(() => { throw new Error("Java exception") })()',
    // sizes that are numbers and cannot be sizes: letters of a fraction of a px, or of several times what 200 % makes of them
    'JSON.stringify({ scale: 1.3, phone: 1.3, px: JSON.parse(s).map(n => .001) })', 'JSON.stringify({ scale: 1.3, phone: 1.3, px: JSON.parse(s).map(n => 999) })',
    'JSON.stringify({ scale: 1.3, phone: 1.3, px: JSON.parse(s).map(n => n * .49) })', 'JSON.stringify({ scale: 1.3, phone: 1.3, px: JSON.parse(s).map((n, i) => i === 40 ? n * 3.01 : n * 1.3) })',
    // a scale and sizes that say different things: larger text with the sizes of 100 % (the mark for the rules alone), 100 % or
    // smaller text with larger sizes, larger text with one size under its sp, smaller text with the sizes of 100 %
    'JSON.stringify({ scale: 2, phone: 2, px: JSON.parse(s) })', 'JSON.stringify({ scale: 1, phone: 1, px: JSON.parse(s).map(n => n * 1.3) })', 'JSON.stringify({ scale: .85, phone: .85, px: JSON.parse(s).map(n => n * 1.3) })',
    'JSON.stringify({ scale: 1.3, phone: 1.3, px: JSON.parse(s).map((n, i) => i === 3 ? n * .9 : n * 1.3) })', 'JSON.stringify({ scale: .85, phone: .85, px: JSON.parse(s) })', 'JSON.stringify({ scale: 1, phone: 1, px: JSON.parse(s).map((n, i) => i === 3 ? n + .5 : n) })'])
    assert.deepEqual(await page.evaluate(a => { window.bitikTextSizes = new Function('s', 'return ' + a); return [BitikText.refresh(), getComputedStyle(document.body).fontSize, document.documentElement.dataset.text, BitikText.scale]; }, answer), [false, '27px', 'larger', 2], answer);
  assert.ok((await page.evaluate(() => BitikErr.entries().map(e => e.w))).includes('textsize'), 'the journal says so');
  await page.context().close();
  // the same at the start, on a page that has nothing yet: larger text with the sizes of 100 % leaves it at 100 %, without the mark
  page = await app.open(browser, 'index.html', { ...PHONE, seed: 'window.bitikTextSizes = s => JSON.stringify({ scale: 2, phone: 2, px: JSON.parse(s) });' });
  assert.deepEqual(await page.evaluate(() => [document.documentElement.getAttribute('style'), document.documentElement.getAttribute('data-text'), getComputedStyle(document.body).fontSize, BitikText.scale]), [null, null, '15px', 1]);
  await page.context().close();
});

test('every answer of Android\'s own tables is one that the page takes: the scale and the sizes agree in each', () => {
  // what web/textsize.js asks of an answer, asked of the fixture (made by Android's own classes: tests/lib/font-scale-fixture.js)
  let n = 0;
  for (const [android, tables] of Object.entries(L.FIXTURE.dp)) for (const [scale, px] of Object.entries(tables)) {
    const way = Math.sign(scale - 1), ways = px.map((v, i) => Math.sign(v - L.FIXTURE.sp[i])); n++;
    assert.ok(way ? ways.includes(way) && !ways.includes(-way) : !ways.some(Boolean), `Android ${android} at ${scale}`);
  }
  assert.ok(n >= 27, n + ' tables');
  // since Android 14 the large sizes stay where they are while the small ones grow: "every size is larger" would refuse a real phone
  assert.equal(L.table(1.15)[30], 30); assert.ok(L.table(1.15)[14] > 14);
});

/* "Yozuv kattaligi" (TextSetting.kt): the native side then answers with a size that is not the phone's. */
test('a size that was chosen in Settings: the interface has it whatever the phone is set to, at 100 % nothing is set, and a document keeps its look and its place', T, async () => {
  const offered = [...read('core/rules/src/main/kotlin/uz/bitik/rules/TextSetting.kt').matchAll(/\bP(\d+)\((\d+)\)/g)].map(m => { assert.equal(m[1], m[2]); return +m[1] / 100; });
  assert.deepEqual(offered, [1, 1.15, 1.3, 1.5, 1.75, 2]);
  const n = await openNative(browser, { ...PHONE, seed: L.seed(1.5, { phone: 1 }) }), page = n.page;          // chosen before: a cold start
  const body = () => page.evaluate(() => [getComputedStyle(document.body).fontSize, BitikText.scale, BitikText.phone]);
  assert.deepEqual(await body(), [L.table(1.5)[15] + 'px', 1.5, 1]);
  await n.open('oqish.docx'); await page.waitForTimeout(1500);
  const at = () => page.evaluate(() => { const b = document.querySelector('#vbody'); return { top: Math.round(b.scrollTop), high: b.scrollHeight, open: !document.querySelector('#viewer').hidden, mark: window.__mark }; });
  await page.evaluate(() => { window.__mark = 1; document.querySelector('#vbody').scrollTop = 500; }); await page.waitForTimeout(300);
  const was = await at(), texts = (await L.texts(page)).filter(t => t.doc); assert.ok(was.open && was.top > 400 && texts.length, JSON.stringify(was));
  for (const phone of [1, 2.5]) for (const scale of offered) {
    await L.setPhone(page, scale, { phone }); await page.waitForTimeout(200);
    assert.deepEqual(await body(), [L.table(scale)[15] + 'px', scale, phone]);
    const now = await at(); assert.deepEqual({ ...now, high: was.high }, was, `at ${scale}`);
    assert.deepEqual((await L.texts(page)).filter(t => t.doc).map(t => t.size), texts.map(t => t.size), `the document at ${scale}`);
  }
  await L.setPhone(page, 1, { phone: 2 });
  assert.deepEqual(await page.evaluate(() => [document.documentElement.getAttribute('style') || '', document.documentElement.getAttribute('data-text')]), ['', null], '100 % on a phone at 200 %: the released page');
  assert.deepEqual(page.errors, []);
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
  assert.equal(await page.evaluate(() => document.documentElement.getAttribute('data-text')), 'smaller', 'the mark for rules that keep a control from shrinking with its letters');
  assert.equal(await got(1), '36px 84px 1 auto');
  assert.equal(await page.evaluate(() => document.documentElement.getAttribute('data-text')), null, 'and at 100 % no mark at all');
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
  ['qidiruv.pdf', '.pdfpage'], ['qidiruv.docx', '.docxhost'], ['oqish.docx', '.docxhost'], ['lex.doc', '.paper'], ['taqlid.doc', '.paper'], ['qoida.doc', '.paper'], ['xat.rtf', '.paper'], ['normal.xlsx', 'table.grid'], ['kop-varaq.xlsx', 'table.grid'],
  ['qidiruv.txt', '.code,.paper'], ['data.json', '.code'], ['evil.pptx', '.pptxhost,.slides'], ['taqdimot.pptx', '.pptxhost,.slides'], ['foto-kichik.jpg', '.imgstage'], ['evil.html', 'html']          // a page of its own in a frame
];
/** The document as drawn: every box and font size of its content relative to the document's own corner. */
const drawn = (page, sel) => (sel === 'html' ? page.frames().find(f => f !== page.mainFrame()) : page).evaluate(sel => {
  const host = sel === 'html' ? document.body : document.querySelector('#vbody').querySelector(sel); if (!host) return null;
  const o = host.getBoundingClientRect(), r = v => Math.round(v * 10) / 10;
  return [host, ...host.querySelectorAll('*')].slice(0, 4000).filter(e => e.getClientRects().length).map(e => { const b = e.getBoundingClientRect(); return [e.localName, r(b.left - o.left), r(b.top - o.top), r(b.width), r(b.height), [...e.childNodes].some(n => n.nodeType === 3 && n.data.trim()) ? getComputedStyle(e).fontSize : ''].join(); });
}, sel);

/** The document's lines: the box of every piece of text on its line, relative to the document's own corner, in px to a thousandth
 *  (a browser lays out in 64ths). A line box depends on more than the font sizes of its letters: the block's own, inherited size is
 *  in it too (the strut), and that is where the interface's size could get into a document unseen by `drawn`. */
const inked = (page, sel) => (sel === 'html' ? page.frames().find(f => f !== page.mainFrame()) : page).evaluate(sel => {
  const host = sel === 'html' ? document.body : document.querySelector('#vbody').querySelector(sel); if (!host) return null;
  const o = host.getBoundingClientRect(), out = [], w = document.createTreeWalker(host, NodeFilter.SHOW_TEXT), rg = document.createRange();
  for (let t; (t = w.nextNode()) && out.length < 6000;) { if (!t.data.trim()) continue; rg.selectNodeContents(t); for (const b of rg.getClientRects()) out.push([t.data.trim().slice(0, 16), b.left - o.left, b.top - o.top, b.width, b.height]); }
  return out;
}, sel);
/** What differs between two of them. Beyond 30 000 px a coordinate is no longer exact in the browser's own numbers (a 64th of a px there), so it may differ by that. */
function otherLines(was, now) {
  if (!was || !now || was.length !== now.length) return [`${was && was.length} pieces of text, then ${now && now.length}`];
  const same = (a, b) => Math.abs(a - b) <= (Math.abs(a) > 30000 ? .02 : .001);
  return now.flatMap((n, i) => n[0] === was[i][0] && [1, 2, 3, 4].every(k => same(n[k], was[i][k])) ? [] : [`"${was[i][0]}" ${was[i].slice(1).map(v => +v.toFixed(3))} -> "${n[0]}" ${n.slice(1).map(v => +v.toFixed(3))}`]).slice(0, 5);
}

/* 412 dp, a phone: at 420 the viewer's bar is the wide one at 100 % and the narrow one at 200 % (its limit grows with the edit button's
   words, docs/large-text.md), and the type tag is 11 sp in the one and 10 sp in the other: no size to hold a text to */
const DOCS = { viewport: { width: 412, height: 860 } };
test('no kind of document changes with the phone\'s font size: the same boxes, the same letters, the same lines', T, async () => {
  for (const [file, sel] of FILES) {
    const page = await L.openAt(browser, 'index.html', 1, DOCS);
    await app.openFile(page, file);
    const was = await drawn(page, sel), lines = await inked(page, sel); assert.ok(was && was.length, `${file}: no ${sel}`);
    const texts = (await L.texts(page)).filter(t => t.doc);
    if (!/foto|html|pdf/.test(file)) { assert.ok(texts.length >= 1, `${file}: ${texts.length} texts of the document`); assert.ok(lines.length >= 1, `${file}: no line of text`); }
    await assertSizes(page, file, [2]);
    for (const [scale, android] of [[1.3, 15], [1.3, 13], [2, 15]]) {
      await L.setPhone(page, scale, { android });
      assert.deepEqual(otherLines(lines, await inked(page, sel)), [], `${file}: other lines at ${scale} on Android ${android}`);
    }
    assert.deepEqual(await drawn(page, sel), was, `${file}: the document was laid out differently at 200 %`);
    assert.deepEqual(page.errors, [], file);
    // and one that is opened on a phone at 200 % is what it is at 100 %
    const big = await L.openAt(browser, 'index.html', 2, DOCS);
    await app.openFile(big, file);
    assert.deepEqual(await drawn(big, sel), was, `${file}: opened at 200 % it is another`);
    assert.deepEqual(otherLines(lines, await inked(big, sel)), [], `${file}: opened at 200 % it has other lines`);
    await page.context().close(); await big.context().close();
  }
});

test('a document that uses the app\'s own names keeps its own look: classes, CSS variables, an id of the app', T, async () => {
  const page = await L.openAt(browser, 'index.html', 1, PHONE);
  await app.openFile(page, 'taqlid.doc');
  /* the font size of each marked piece, the width of one, where the two links go; whether the app's element still has its id alone, and
     whether the links find their paragraphs */
  const look = () => page.evaluate(() => { const p = document.querySelector('#vbody .paper'), o = {};
    for (const e of p.querySelectorAll('[data-t]')) o[e.dataset.t] = e.dataset.t === 'wide' ? getComputedStyle(e).width : e.localName === 'a' ? e.getAttribute('href') : getComputedStyle(e).fontSize;
    return { ...o, appsId: document.querySelectorAll('[id="vTag"]').length, toAppFinds: !!p.querySelector('[id="' + o.toApp.slice(1) + '"]'), toOwnFinds: !!p.querySelector('[id="boshqa"]') }; });
  // 16 px is the page's own size (.paper.wdoc), what a paragraph has that says nothing: the app's .note is 13.5 px, its .btn 16.5 in a frame,
  // its .tag 11. The file's own variable (--own) works, the app's (--sp30, --sp20, --x30) are not found: the value behind the comma counts.
  const want = { note: '16px', btn: '16px', tag: '16px', style: '12px', mine: '11px', wide: '100px', own: '19px', id: '13px', toApp: '#bd-vTag', toOwn: '#boshqa', appsId: 1, toAppFinds: true, toOwnFinds: true };
  for (const scale of [1, 2, .85]) { await L.setPhone(page, scale); assert.deepEqual(await look(), want, 'at ' + scale); }
  assert.equal(await page.evaluate(() => getComputedStyle(document.querySelector('#vbody .paper [data-t="btn"]')).borderTopWidth), '0px', 'no frame of the app\'s button');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a document whose rules ask for a class by attribute, hide a variable behind a comment or reach for the app\'s text sizes looks as it did in 3.11.0, at every font size', T, async () => {
  const page = await L.openAt(browser, 'index.html', 1, PHONE);
  await app.openFile(page, 'qoida.doc', 300); await page.waitForSelector('#vbody .paper [data-k="m1"]');
  /* of each marked paragraph: the size and weight of its letters, whether they slant, the space between them, and its width where it is not the page's */
  const look = () => page.evaluate(() => Object.fromEntries([...document.querySelectorAll('#vbody .paper [data-k]')].map(e => { const c = getComputedStyle(e), wide = e.getBoundingClientRect().width, all = e.parentNode.clientWidth - 44;
    return [e.dataset.k, [c.fontSize, c.fontWeight, c.fontStyle === 'italic' ? 'italic' : '', c.letterSpacing === 'normal' ? '' : 'spaced ' + c.letterSpacing, wide < all - 1 ? 'wide ' + wide + 'px' : ''].filter(Boolean).join(' ')]; })));
  /* What 3.11.0 shows (its build, the same screen), where the file's names were left alone and the app had no text sizes to find.
     A paragraph's own 10 px where no rule of the file applies, 12 px where a var() of the file finds nothing and its fallback counts. */
  const WAS = {
    // [class^="Mso"], [class~="keep"], p[class="exact"], [class*="art"], [class$="oxirgi"], [class|="til"], [class="ikki  soz"] (two spaces), [class="KATTA" i]
    starts: '20px 700', word: '22px 700', exact: '24px 700', part: '10px 700 spaced 3px', ends: '26px 700', dash: '28px 700', two: '30px 700', case: '32px 700',
    // no rule for it: not [class*="d-"], [class$="-x"] or [class^="bd-"] either, which the new names of the classes would answer to;
    // [class*="b"] is for the one class with a b in it; without a class: p:not([class]), no p[class]; class="": [class=""]
    none: '10px 700', letter: '34px 700', bare: '10px 400 italic', empty: '38px 700',
    // {/*c*/--pc:23px;font-size:var(--pc,12px)}: the file's own variable
    x8: '23px 700',
    // the app's --sp30, --x10, --sp20, --sp16, --x16 asked for as var(/**/--sp30,12px), \76 ar(...), VAR( ... ), through a variable of
    // the file, in a calc(), in the short form `font`, and inherited on purpose (on the page: body{--sp20:inherit}; on the element)
    v1: '12px 700', v2: '12px 700', v3: '12px 700', v4: '12px 700', v5: '10px 700 wide 100px', v6: '12px 700', inh: '12px 700', v7: '12px 700', v8: '10px 700 wide 50px',
    // body{--sp24:21px}: a variable of the file with one of the app's names is the file's
    own24: '21px 700',
    // the same in style="...", and a variable of the element's own
    i1: '12px 400 italic', i2: '12px 400 italic', i3: '12px 400 italic', i4: '13px 400 italic',
    // 50cqw: half of the screen, whether the viewer is a container (larger text) or not; a rule in @media
    cq: '10px 700 wide 180px', m1: '12px 700',
  };
  for (const [scale, android] of [[1, 15], [2, 15], [2, 13], [1.3, 15], [.85, 15]]) { await L.setPhone(page, scale, { android }); assert.deepEqual(await look(), WAS, `at ${scale} (Android ${android})`); }
  /* Why no spelling of var() finds the app's sizes: at the root of the document none of them is there. Every name that the page
     has on <html> at 200 % (and at 85 %) is one that BitikText.names lists, and is nothing on .zin; on the page and below there is
     the one that the file itself gave a value (body{--sp24:21px}), with the file's value. */
  for (const scale of [2, .85]) {
    await L.setPhone(page, scale);
    const names = await page.evaluate(() => { const set = [...document.documentElement.style].filter(n => n.startsWith('--')), of = sel => { const c = getComputedStyle(document.querySelector(sel)); return set.filter(n => c.getPropertyValue(n) !== '').map(n => n + ':' + c.getPropertyValue(n).trim()); };
      return { set: set.length, unlisted: set.filter(n => !BitikText.names.includes(n)), body: of('#vbody').length, zin: of('#vbody .zin'), paper: of('#vbody .paper'), last: of('#vbody .paper p:last-child') }; });
    assert.ok(names.set >= 100 && names.body === names.set, `at ${scale}: ${names.set} names on <html>, ${names.body} of them reach the viewer's body`);
    assert.deepEqual([names.unlisted, names.zin, names.paper, names.last], [[], [], ['--sp24:21px'], ['--sp24:21px']], 'at ' + scale);
  }
  // opened at 200 % it is the same
  const big = await L.openAt(browser, 'index.html', 2, PHONE);
  await app.openFile(big, 'qoida.doc', 300); await big.waitForSelector('#vbody .paper [data-k="m1"]');
  assert.deepEqual(await big.evaluate(() => Object.fromEntries([...document.querySelectorAll('#vbody .paper [data-k]')].map(e => [e.dataset.k, getComputedStyle(e).fontSize]))), Object.fromEntries(Object.entries(WAS).map(([k, v]) => [k, v.split(' ')[0]])));
  assert.deepEqual([...page.errors, ...big.errors], []);
  await page.context().close(); await big.context().close();
});

test('a document with an element named like a hook of the page cannot switch the font size off', T, async () => {
  // on the phone: the bridge and no test hook, so that window.bitikTextSizes is whatever the page makes of the name
  const answer = scale => JSON.stringify(L.answerFor(scale));
  const page = await app.open(browser, 'index.html', { ...PHONE, seed: `window.__scale = ${answer(1)}; window.BitikAndroid = new Proxy({}, { get: (t, k) => k === 'textSizes' ? sp => { const a = window.__scale; return JSON.stringify({ scale: a.scale, phone: a.phone, px: JSON.parse(sp).map(n => a.px[n]) }); } : k === 'openUri' ? () => '' : () => {} });` });
  await app.openFile(page, 'taqlid.doc');
  assert.deepEqual(await page.evaluate(() => ['bitikTextSizes', 'BitikText', 'logErr', 'BitikAndroid'].map(n => [document.querySelectorAll('[id="' + n + '"]').length, window[n] instanceof Element])),
    [[1, true], [1, false], [1, false], [1, false]], 'the document has the four ids; only the name that no script has set is the element');
  await page.evaluate(a => { window.__scale = JSON.parse(a); return window.BitikText.refresh(); }, answer(2));
  assert.deepEqual(await page.evaluate(() => [getComputedStyle(document.body).fontSize, BitikText.scale, getComputedStyle(document.querySelector('#vbody .paper p')).fontSize]), ['27px', 2, '16px']);
  assert.ok(!(await page.evaluate(() => BitikErr.entries().map(e => e.w))).includes('textsize'), 'nothing went wrong on the way');
  assert.deepEqual(page.errors, []);
  await page.context().close();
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
  /** the same boxes and the same lines at 130 % and 200 % as at 100 % */
  const unchanged = async (p, sel, what) => {
    await L.setPhone(p, 1);
    const was = await drawn(p, sel), lines = await inked(p, sel); assert.ok(lines.length > 3, what + ': ' + lines.length + ' lines');
    for (const [scale, android] of [[1.3, 15], [1.3, 13], [2, 15]]) {
      await L.setPhone(p, scale, { android });
      assert.deepEqual(await drawn(p, sel), was, `${what}: other boxes at ${scale} on Android ${android}`);
      assert.deepEqual(otherLines(lines, await inked(p, sel)), [], `${what}: other lines at ${scale} on Android ${android}`);
    }
    await L.setPhone(p, 1);
  };
  await unchanged(page, '.docxhost', 'reading view');
  await page.click('.rdaa'); await page.click('.rdsize [data-d="1"]');
  await assertSizes(page, 'reading view, enlarged', [2]);
  await unchanged(page, '.docxhost', 'reading view, enlarged');
  await page.evaluate(() => document.body.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true }))); await page.click('.rdseg [data-m="page"]'); await page.waitForTimeout(400);
  assert.equal(await mode(), false);
  await unchanged(page, '.docxhost', 'page view');
  await page.context().close();

  const sheet = await L.openAt(browser, 'index.html', 1, PHONE);
  await app.openFile(sheet, 'normal.xlsx');
  await sheet.click('#editBtn'); await sheet.waitForTimeout(400);
  await sheet.locator('table.grid td').first().click(); await sheet.waitForSelector('#cellIn');
  const n = await assertSizes(sheet, 'a sheet being edited', [2]); assert.ok(n.document > 3);
  await unchanged(sheet, 'table.grid', 'a sheet being edited');
  await L.setPhone(sheet, 2);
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

/* What is saved is a document: the same file at any font size of the phone. From the editor a Word file, a web page and plain
   text; from the viewer a sheet that was edited. A .docx and an .xlsx are zip files: entry by entry, in their order, without the
   moment of saving that is written into them. */
const JSZip = require(path.join(app.ASSETS, 'jszip.min.js'));
async function entries(bytes) {
  const zip = await JSZip.loadAsync(bytes), out = [];
  for (const name of Object.keys(zip.files)) out.push([name, (await zip.files[name].async('nodebuffer')).toString('latin1').replace(/(<dcterms:(created|modified)[^>]*>)[^<]*/g, '$1')]);
  return out;
}
const WRITTEN = '<h1>Şartnoma</h1><p>Oddiy matn, <b>qalin</b>, <i>yotiq</i>, <span style="font-size:11pt">mayda</span> va <span style="font-size:20pt">katta</span>; <a href="https://example.uz/a">havola</a>.</p>'
  + '<h2>Böl<span style="font-family:Arial">im</span></h2><ul><li>bir</li><li>ikki</li></ul><ol><li>birinçi</li></ol><blockquote>Iqtibos</blockquote>'
  + '<table><tbody><tr><td>Katak</td><td style="text-align:right">12 000</td></tr><tr><td colspan="2">Jami</td></tr></tbody></table>'
  + `<div class="pb" contenteditable="false"></div><p style="text-align:center"><img src="${'data:image/gif;base64,R0lGODlhAQABAAAAACH5BAEKAAEALAAAAAABAAEAAAICTAEAOw=='}" style="width:120px;height:60px"></p><h3>Oxiri</h3><p>Sönggi xatboşi.</p>`;
test('a saved file is the same at 200 % as at 100 %: .docx entry by entry, .html and .txt to the byte, and an edited sheet', T, async () => {
  const saved = async (page, click) => { const [d] = await Promise.all([page.waitForEvent('download', { timeout: 20000 }), click()]); return [d.suggestedFilename(), fs.readFileSync(await d.path())]; };
  const all = {};
  for (const scale of [1, 2]) {
    const out = all[scale] = {};
    const page = await L.openAt(browser, 'editor.html', scale, PHONE);
    await page.evaluate(html => { const d = document.querySelector('#doc'); d.innerHTML = html; d.dispatchEvent(new Event('input', { bubbles: true })); }, WRITTEN);
    await page.waitForTimeout(400);
    assert.equal(await page.evaluate(() => BitikText.scale), scale, 'the editor has the phone\'s font size');
    await page.click('[data-tab="file"]');
    for (const kind of ['Docx', 'Html', 'Txt']) { const [name, bytes] = await saved(page, () => page.click(`.big[data-act="save${kind}"]`)); assert.match(name, new RegExp('\\.' + kind.toLowerCase() + '$')); out[kind] = bytes; await page.waitForTimeout(300); }
    assert.deepEqual(page.errors, []);
    await page.context().close();
    // the viewer: a cell of a sheet is changed and the sheet saved (420 dp: the button over the table says what it does)
    const sheet = await L.openAt(browser, 'index.html', scale, { viewport: { width: 420, height: 860 } });
    await app.openFile(sheet, 'normal.xlsx', 300); await sheet.waitForSelector('table.grid td[data-a]');
    await sheet.click('#editBtn'); await sheet.waitForSelector('.editbar');
    await sheet.locator('table.grid td[data-a]').first().click(); await sheet.waitForSelector('#cellIn');
    await sheet.fill('#cellIn', 'Yangi qiymat'); await sheet.click('#cellOk');
    const [name, bytes] = await saved(sheet, () => sheet.click('#editBtn')); assert.equal(name, 'normal.xlsx'); out.Xlsx = bytes;
    assert.deepEqual(sheet.errors, []);
    await sheet.context().close();
  }
  const [was, now] = [all[1], all[2]];
  assert.ok(now.Txt.equals(was.Txt), 'the .txt'); assert.ok(now.Html.equals(was.Html), 'the .html');
  assert.match(was.Txt.toString(), /Şartnoma[^]*12 000[^]*Sönggi xatboşi/); assert.match(was.Html.toString(), /<h1>Şartnoma<\/h1>[^]*font-size:11pt[^]*class="pb"/);
  for (const kind of ['Docx', 'Xlsx']) {
    const a = await entries(was[kind]), b = await entries(now[kind]);
    assert.deepEqual(b.map(e => e[0]), a.map(e => e[0]), `the entries of the .${kind.toLowerCase()}`);
    for (let i = 0; i < a.length; i++) assert.ok(a[i][1] === b[i][1], `${a[i][0]} of the .${kind.toLowerCase()} is another at 200 %`);
  }
  // ... and these are the files that were meant: the document's own sizes (half points), its picture, the cell that was typed
  const docx = Object.fromEntries(await entries(was.Docx)), xlsx = Object.fromEntries(await entries(was.Xlsx));
  assert.match(docx['word/document.xml'], /<w:sz w:val="22"\/>[^]*<w:sz w:val="40"\/>/); assert.ok(Object.keys(docx).some(n => /^word\/media\//.test(n)), Object.keys(docx).join());
  assert.match(docx['docProps/core.xml'], /<dcterms:created[^>]*><\/dcterms:created>/, 'the moment of saving is what was left out');
  assert.ok(Object.values(xlsx).some(x => x.includes('Yangi qiymat')), Object.keys(xlsx).join());
});

/* ================= Diagnostika ================= */

test('Diagnostika says how large the text is, in every language, and copies it', T, async () => {
  const want = { uz: ['Şrift ölçami: 130%', 'Şrift ölçami: 200% (telefon sozlamasida 250%)'], uzc: ['Шрифт ўлчами: 130%', 'Шрифт ўлчами: 200% (телефон созламасида 250%)'], kaa: ['Shrift ólshemi: 130%', 'Shrift ólshemi: 200% (telefon sazlawlarında 250%)'],
    ru: ['Размер шрифта: 130%', 'Размер шрифта: 200% (в настройках телефона 250%)'], en: ['Font size: 130%', 'Font size: 200% (the phone is set to 250%)'] };
  for (const [lang, [plain, beyond]] of Object.entries(want)) {
    const page = await L.openAt(browser, 'index.html', 1.3, { ...PHONE, lang, seed: 'window.__copied = []; window.BitikAndroid = new Proxy({}, { get: (t, k) => k === "copy" ? s => window.__copied.push(s) : () => k === "hasNewHome" || undefined });' });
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
const DOT = 'data:image/gif;base64,R0lGODlhAQABAAAAACH5BAEKAAEALAAAAAABAAEAAAICTAEAOw==', ICON = '<svg viewBox="0 0 24 24" style="STYLE"><path d="M2 2h20v20H2z"/></svg>';
/** A page with this piece on it. run: a function for the page, after the piece is in it. */
async function probe(html, run) {
  const page = await L.openAt(browser, 'index.html', 1, PHONE);
  await page.evaluate(h => document.body.insertAdjacentHTML('beforeend', h), PIECE.replace('HERE', html));
  if (run) await page.evaluate(run);
  return page;
}
async function judge(html, { run, ...opts } = {}) {
  const page = await probe(html, run);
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
    // overflow-y:auto makes overflow-x auto too: what is too wide lies behind a sideways scroll, "in reach" for every check above (Settings, the ⋮ menu, dialogs)
    ['a row too wide for a pane that scrolls up and down', '<div style="height:300px;overflow-y:auto"><div style="display:flex;white-space:nowrap;align-items:center;gap:12px"><span>Ilova tili</span><b>Özbekça</b><button style="flex:none;font:inherit;min-height:44px">Özgartiriş</button></div></div>', /^scrolls sideways: div by [\d.]+ px/],
    ['a line too wide for a dialog with overflow:auto', '<div style="overflow:auto;max-height:200px;width:300px;background:#eee"><div style="white-space:nowrap">Faylni saqlaşdan oldin nomini kiriting</div></div>', /^scrolls sideways: div by [\d.]+ px/],
    ['an icon squeezed by its text', `<div style="display:flex;width:200px;align-items:center">${ICON.replace('STYLE', 'flex:0 1 24px;min-width:0;height:24px')}<span style="flex:none">Tanlangan fayllar</span></div>`, /^squeezed: the picture svg in div is [\d.]+ px wide, 24 at 100 %/],
    ['a text over an icon that comes before it', `<div style="display:flex;align-items:center;width:240px">${ICON.replace('STYLE', 'flex:none;width:24px;height:24px')}<span style="white-space:nowrap;margin-left:calc(140px - 9em)">Tanlangan</span></div>`, /^overlap: "Tanlangan" in span and the picture svg in div by [\d.]+ px/],
    ['a label cut off by contain:paint', '<div style="contain:paint;height:20px">Kesilgan yozuv</div>', /^clipped: "Kesilgan yozuv" in div is cut off by [\d.]+ px \(above or below\)/],
    ['a label cut off by a clip-path', '<div style="clip-path:inset(0 round 6px);height:20px">Kesilgan yozuv</div>', /^clipped: "Kesilgan yozuv" in div is cut off by [\d.]+ px \(above or below\)/],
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
    'a sheet that is closed: put away under the screen by a transform': '<b>Matn</b><div style="position:absolute;left:0;right:0;bottom:0;transform:translateY(100%);background:#eee;padding:12px"><button style="font:inherit;min-height:44px">Yopiş</button><p style="margin:0">Yopiq varaqning matni</p></div>',
    'a tag that lies on a cover picture at 100 % too': `<div style="position:relative;width:120px"><img style="display:block;width:120px;height:80px" src="${DOT}" alt=""><span style="position:absolute;left:6px;bottom:6px;background:#fff">PDF</span></div>`,
    'a pane that scrolls up and down and has room sideways': '<div style="height:200px;overflow-y:auto">' + '<div style="display:flex;align-items:center;gap:12px;min-height:52px;flex-wrap:wrap"><span style="flex:1;min-width:0">Ilova tili</span><button style="font:inherit;min-height:44px">Özgartiriş</button></div>'.repeat(6) + '</div>',
    'an icon beside a text that wraps': `<div style="display:flex;width:200px;align-items:center;gap:8px">${ICON.replace('STYLE', 'flex:none;width:24px;height:24px')}<span style="min-width:0">Tanlangan fayllar</span></div>`,
  };
  for (const [what, html] of Object.entries(sound)) assert.deepEqual((await judge(html)).problems, [], what);
  // a part of the page that is drawn again when the font size changes is still the same part: its button is not "gone", and its damage of 100 % is not new
  const again = () => document.addEventListener('bitik:text', () => { const e = document.querySelector('#again'); e.innerHTML = e.innerHTML; });
  assert.deepEqual((await judge('<div id="again"><p style="margin:0">Matn</p><button style="font:inherit;min-height:44px">Saqlaş</button><div style="height:8px;overflow:hidden;font-size:15px">Kesilgan</div></div>', { run: again })).problems, [], 'a part that is drawn again');
  // ... while a button that really goes is missed
  const gone = () => document.addEventListener('bitik:text', e => { if (e.detail.scale > 1) document.querySelector('#again button').remove(); });
  assert.match((await judge('<div id="again"><p style="margin:0">Matn</p><button style="font:inherit;min-height:44px">Saqlaş</button></div>', { run: gone })).problems.join(), /^out of reach: the control button "Saqlaş" is gone$/);
  assert.match((await judge(sound['a name with "…"'].replace('120px', '70px'))).look.join(), /^shortened: "Hisobot"/, 'a text that is shortened now is listed for a person');
  assert.deepEqual((await judge('<div style="height:20px;overflow:hidden">Kesilgan</div>', { ignore: [/Kesilgan/] })).problems, []);
  const page = await L.openAt(browser, 'index.html', 1, PHONE);
  await assert.rejects(L.checkScreen(page, '#nowhere'), /nothing at #nowhere/); await assert.rejects(L.checkScreen(page, '#settings'), /not on the screen/);
  await page.context().close();
});
test('assertScreen fails with a list of what is wrong, and leaves the page at the font size it had', T, async () => {
  let page = await probe('<div style="height:20px;overflow:hidden">Kesilgan</div>');
  await assert.rejects(L.assertScreen(page, '#probe'), /#probe: 2 problem\(s\)[^]*130 %: clipped: "Kesilgan"[^]*200 %: clipped/);
  assert.equal(await page.evaluate(() => BitikText.scale), 1);
  // a page that was at 200 % on a phone set to 250 % is there again afterwards, also after a failure
  await L.setPhone(page, 2, { phone: 2.5, android: 13 });
  await assert.rejects(L.assertScreen(page, '#probe', { scales: [1.3] }), /1 problem/);
  assert.deepEqual(await page.evaluate(() => [BitikText.scale, BitikText.phone, getComputedStyle(document.querySelector('#probe')).fontSize]), [2, 2.5, '30px']);
  await assert.rejects(L.checkScreen(page, '#nowhere'), /nothing at #nowhere/);
  assert.equal(await page.evaluate(() => BitikText.scale), 2, 'also when there was nothing to look at');
  await page.context().close();
  // a page without a phone ends at 100 %
  page = await app.open(browser, 'index.html', PHONE);
  await page.evaluate(h => document.body.insertAdjacentHTML('beforeend', h), PIECE.replace('HERE', '<b>Matn</b>'));
  await L.assertScreen(page, '#probe');
  assert.deepEqual(await page.evaluate(() => [BitikText.scale, getComputedStyle(document.querySelector('#probe')).fontSize]), [1, '15px']);
  await page.context().close();
});
test('a text that ends in "…" now and did not at 100 % fails assertScreen, unless a person has said that it may', T, async () => {
  const page = await probe('<div style="width:70px;overflow:hidden;white-space:nowrap;text-overflow:ellipsis">Hisobot</div><div style="width:150px"><div style="display:-webkit-box;-webkit-box-orient:vertical;-webkit-line-clamp:2;overflow:hidden">Ijara şartnomasi yanvar</div></div>');          // the third line is the one that is cut
  await assert.rejects(L.assertScreen(page, '#probe', { scales: [2] }), /#probe: 2 problem\(s\)[^]*200 %: shortened: "Hisobot" in div\n  200 %: shortened: "yanvar" in div/);
  await assert.rejects(L.assertScreen(page, '#probe', { scales: [2], ignore: [/^shortened: "Hisobot"/] }), /#probe: 1 problem\(s\)[^]*shortened: "yanvar"/);
  const r = await L.assertScreen(page, '#probe', { scales: [2], ignore: [/^shortened: /] });          // the name of a file: shortened at 100 % too when it is long
  assert.deepEqual(r[200], { problems: [], look: ['shortened: "Hisobot" in div', 'shortened: "yanvar" in div'] }, 'checkScreen still lists them, for whoever reads `look` itself');
  await page.context().close();
});
test('setPhone comes back when the page has settled: a length that follows the text may be animated', T, async () => {
  const page = await probe('<div id="slow" style="height:10px;background:#000;width:calc(100px * var(--x10,1));transition:width .4s linear"></div>');
  const width = () => page.evaluate(() => getComputedStyle(document.querySelector('#slow')).width);
  assert.equal(await width(), '100px');
  await L.setPhone(page, 2); assert.equal(await width(), '200px', 'not somewhere on the way');
  await L.setPhone(page, 1); assert.equal(await width(), '100px');
  await page.context().close();
});
