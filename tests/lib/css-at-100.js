'use strict';
/* "At 100 % nothing changes" as a property of the TEXT of the style sheets, for the pages and parts that tests/largetext-settings
   and tests/largetext-editor look after: the editor (editor-src.html), the licences page, the language picker (the style sheet in
   web/i18n-core.js), and in web/index.html the rules of Settings and Diagnostika.

   Why the text, when the tests could compare boxes: a rule that is equal at 100 % on the machine that runs the tests need not be
   equal on a phone. Two kinds were written without a mark in 3.12.0's first round and both passed every comparison of boxes made here:
     - a least height read off a rendered text ("min-height:33px" for a tab): right for one font at one device pixel to the px. On a
       phone with three device px to one that tab is 32.67 px high, and the rule made it 33;
     - "padding:max(12px, calc(...var(--x13,1)...))": equal in a new browser, but a WebView that does not know max() cannot
       compute the declaration and, because there is a var() in it, does not fall back to the one before: the padding is gone.
   So the rule of docs/large-text.md ("Below 100 %"): what is there for another text size stands behind
   :root[data-text="larger"] or :root[data-text="smaller"], and what is left, which is all that a phone at 100 % ever applies, is
   the text of the commit before large text was begun (8db2da0: 3.11.0's rules in the var(--spN,Npx) notation).

   check(file) proves it: it takes the style sheet apart, drops the rules that cannot apply at 100 %, writes the notation back
   (var(--sp15,15px) is 15px, var(--x13,1) is 1, calc(36px * 1) is 36px) and compares what is left, rule by rule and declaration
   by declaration, in order, with tests/fixtures/css-at-100/<file>.css. Every difference must be in ALLOWED with its reason, and every
   line of ALLOWED must be met (a reason that no longer applies is taken out).

   "Cannot apply at 100 %" is:
     - a rule every selector of which begins with :root[data-text="larger"] or :root[data-text="smaller"] (web/textsize.js sets the
       mark above and below 100 %, and takes it off at 100 %);
     - a rule in @container <name> (...) where <name> is made a container only by such a rule.

   node tests/lib/css-at-100.js --write   writes the fixture again from git (needs the commit 8db2da0; CI has no history, so
                                           the tests read the fixture). The fixture is never edited by hand.
   baseVariant(file, html)                the page as built, with the style sheet of 8db2da0 in the place of its own (in
                                           index.html: in the place of the rules looked after here): lib/at-100.js lays both out. */
const fs = require('fs');
const path = require('path');

const ROOT = path.join(__dirname, '..', '..');
const FIXTURES = path.join(__dirname, '..', 'fixtures', 'css-at-100');
const BASE = '8db2da0';

/* The sources. css(text): the style sheet in the file. area: which rules of it are judged (all, where there is none). */
const SOURCES = {
  'editor-src.html': { css: s => s.match(/<style>\n([^]*?)<\/style>/)[1], inline: true },
  'web/licenses.html': { css: s => s.match(/<style>\n([^]*?)<\/style>/)[1], inline: true },
  'web/i18n-core.js': { css: s => s.match(/css\.textContent = `([^`]*)`/)[1] },
  // Settings and Diagnostika. The rest of this style sheet is the home page's and the viewer's, with tests of their own.
  'web/index.html': { css: s => s.match(/<style>\n([^]*?)<\/style>/)[1], area: /(^|[\s,>+~(])\.(s-(top|main|cap|card|row|sw|ic|l|v|chev|seg|t|tog|ver)|diag-(note|empty|text|acts))(?![\w-])|\.dlg\.diag(?![\w-])/ },
};
const fixtureOf = file => path.join(FIXTURES, file.replace(/\//g, '_') + '.css');

/* ---------------- a style sheet as a list of rules ----------------
   [{ at: ['@media (pointer:coarse)'], sel: '.rb', decls: ['width:40px', 'height:38px'], from, to }] in the order of the text; from and
   to are where the rule stands in it (a rule in @media: the place of the rule itself). Comments are no part of anything. */
function rules(css) {
  const out = [], n = css.length;
  const skip = i => {          // behind white space and comments
    for (;;) {
      while (i < n && /\s/.test(css[i])) i++;
      if (css.startsWith('/*', i)) { const e = css.indexOf('*/', i + 2); if (e < 0) throw new Error('a comment without an end'); i = e + 2; } else return i;
    }
  };
  const until = (i, stops) => {          // the next of `stops` that is not in a string, a comment or brackets
    let depth = 0;
    for (; i < n; i++) {
      const c = css[i];
      if (c === '"' || c === "'") { i = css.indexOf(c, i + 1); if (i < 0) throw new Error('a string without an end'); }
      else if (css.startsWith('/*', i)) { i = css.indexOf('*/', i + 2) + 1; if (i < 1) throw new Error('a comment without an end'); }
      else if (c === '(' || c === '[') depth++;
      else if (c === ')' || c === ']') depth--;
      else if (!depth && stops.includes(c)) return i;
    }
    return n;
  };
  const clean = s => s.replace(/\/\*[^]*?\*\//g, '').replace(/\s+/g, ' ').trim();
  const block = (i, end, at) => {          // rules from i up to `end`
    for (i = skip(i); i < end; i = skip(i)) {
      const open = until(i, '{;'), head = clean(css.slice(i, open));
      if (open >= end || css[open] === ';') { if (head) out.push({ at, sel: head, decls: [], from: i, to: open + 1 }); i = open + 1; continue; }          // @import ...;
      let close = open + 1, depth = 1;
      for (; close < n && depth; close++) {
        const c = css[close];
        if (c === '"' || c === "'") close = css.indexOf(c, close + 1);
        else if (css.startsWith('/*', close)) close = css.indexOf('*/', close + 2) + 1;
        else if (c === '{') depth++; else if (c === '}') depth--;
      }
      if (depth) throw new Error('a rule without an end: ' + head);
      const inner = [open + 1, close - 1];
      if (/^@(media|container|supports|layer|keyframes|-webkit-keyframes)\b/.test(head)) block(inner[0], inner[1], [...at, head]);
      else {
        const decls = [];
        for (let d = skip(inner[0]); d < inner[1]; d = skip(d)) { const e = Math.min(until(d, ';'), inner[1]); const t = clean(css.slice(d, e)); if (t) decls.push(t.replace(/\s*:\s*/, ':')); d = e + 1; if (d > inner[1]) break; }
        out.push({ at, sel: head, decls, from: i, to: close });
      }
      i = close;
    }
  };
  block(0, n, []);
  return out;
}
const selectors = sel => { const out = []; let depth = 0, from = 0; for (let i = 0; i <= sel.length; i++) { const c = sel[i]; if (c === '(' || c === '[') depth++; else if (c === ')' || c === ']') depth--; else if ((c === ',' && !depth) || i === sel.length) { out.push(sel.slice(from, i).trim()); from = i + 1; } } return out; };

const MARK = /^:root\[data-text="(larger|smaller)"\]/;
const marked = r => selectors(r.sel).every(s => MARK.test(s));
/** The rules that can apply at 100 %. */
function at100(list) {
  const names = d => { const m = /^container(?:-name)?:\s*([\w-]+)/.exec(d); return m && !/^(none|normal|inline-size|size)$/.test(m[1]) ? m[1] : null; };
  const always = new Set(list.filter(r => !marked(r)).flatMap(r => r.decls.map(names).filter(Boolean)));
  const sometimes = new Set(list.filter(marked).flatMap(r => r.decls.map(names).filter(Boolean)));
  const closed = at => at.some(a => { const m = /^@container\s+([\w-]+)\s*\(/.exec(a); return m && sometimes.has(m[1]) && !always.has(m[1]); });
  return list.filter(r => !marked(r) && !closed(r.at));
}
/** The notation of docs/large-text.md, written back to what it is at 100 %. */
const plain = d => d.replace(/var\(--sp[\d-]+,\s*([\d.]+px)\)/g, '$1').replace(/var\(--x[\d-]+,\s*1\)/g, '1').replace(/calc\(([\d.]+px) \* 1\)/g, '$1');
const key = r => (r.at.length ? r.at.join(' ') + ' ' : '') + r.sel;

/* What differs from 8db2da0 at 100 %, and why that changes nothing there (or is meant to).
   [file, rule, was, is, why]: in that rule the declaration `was` is `is` now (null: there is none / there was none). */
const HIGHER = 'a fixed height that holds text becomes a least height with the same number (docs/large-text.md, "What grows"): the box is as high as before while what is in it is lower than the number, and at 100 % it is: ';
const ALLOWED = [
  ['editor-src.html', '.sel', 'height:30px', 'min-height:30px', HIGHER + 'one line of 13 px letters and 2 px of borders, 20 px with the tallest font'],
  ['editor-src.html', '@media (pointer:coarse) .sel', 'height:38px', 'min-height:38px', HIGHER + 'one line of 15 px letters and 2 px of borders'],
  ['editor-src.html', '.sty', 'height:56px', 'min-height:56px', HIGHER + 'a sample of 17 px at most, a name of 10.5 px, 12 px of paddings and 2 px of borders: 46 px'],
  ['editor-src.html', '.find input[type=text]', 'height:30px', 'min-height:30px', HIGHER + 'one line of 14 px letters and 2 px of borders'],
  ['editor-src.html', '@media (pointer:coarse) .find input[type=text]', 'height:38px', 'min-height:38px', HIGHER + 'one line of 16 px letters and 2 px of borders'],
  ['editor-src.html', '.form input', 'height:32px', 'min-height:32px', HIGHER + 'one line of 14 px letters and 2 px of borders'],
  ['editor-src.html', '@media (pointer:coarse) .form input', 'height:40px', 'min-height:40px', HIGHER + 'one line of 16 px letters and 2 px of borders'],
  // The dialog of Diagnostika scrolls at every text size. An old fault at 100 % that the integrator wanted mended in this round: in a
  // window too low for it (a phone lying on its side: 320 px) the last button ended 25 px under the dialog and could not be reached.
  // Where the dialog has room, a box that could scroll and has nothing to scroll is laid out as one that could not.
  ['web/index.html', '.dlg.diag', null, 'overflow-y:auto', 'accepted: Diagnostika scrolls in a window too low for it, at 100 % too'],
];
/* The same for style="..." in the markup, as [file, was, is, how often, why]. */
const ALLOWED_INLINE = [
  ['editor-src.html', 'font-family:var(--doc-font);font-size:19px;font-weight:700;color:var(--accent);height:24px', 'font-family:var(--doc-font);font-size:19px;font-weight:700;color:var(--accent);min-height:24px', 5,
    HIGHER + 'the sign over the words of a button of "Til": one line of 19 px letters with a line height of 1.2, 22.8 px in every font'],
];

const read = file => fs.readFileSync(path.join(ROOT, file), 'utf8');
const inlineOf = text => [...text.matchAll(/\sstyle="([^"]*)"/g)].map(m => m[1].replace(/\s+/g, ' ').trim());
function areaOf(file, list) { const area = SOURCES[file].area; return area ? list.filter(r => selectors(r.sel).some(s => area.test(s))) : list; }
/** The fixture of a file: the style sheet of 8db2da0 (in index.html: its rules of the area, each in its @media), then, where the
 *  markup is judged too, a comment with every style="..." of it. */
function fixture(file) {
  const text = fs.readFileSync(fixtureOf(file), 'utf8'), cut = text.indexOf('\n/* style="..." in the markup, in its order\n');
  return { css: cut < 0 ? text : text.slice(0, cut + 1), inline: cut < 0 ? null : text.slice(cut).split('\n').slice(2, -2).filter(Boolean) };
}

/**
 * The differences between a file as it is and 8db2da0 in what can apply at 100 %: [] when there is none that is not in ALLOWED.
 * `text`: the file's content, where it is not the one on disk (the tests break a copy to see this fail).
 */
function check(file, text = read(file)) {
  const src = SOURCES[file], bad = [], used = new Set();
  const now = areaOf(file, at100(rules(src.css(text)))), was = areaOf(file, rules(fixture(file).css));
  const allowed = ALLOWED.filter(a => a[0] === file);
  // the same rules in the same order ...
  const names = l => l.map(key);
  const a = names(was), b = names(now);
  for (let i = 0, j = 0; i < a.length || j < b.length;) {
    if (a[i] === b[j]) {
      // ... and in each the same declarations in the same order
      const d0 = was[i].decls.map(plain), d1 = now[j].decls.map(plain);
      for (let k = 0, l = 0; k < d0.length || l < d1.length;) {
        if (d0[k] === d1[l]) { k++; l++; continue; }
        const swap = allowed.find(x => x[1] === a[i] && x[2] === d0[k] && x[3] === d1[l]), added = allowed.find(x => x[1] === a[i] && x[2] === null && x[3] === d1[l]);
        if (swap && d0[k] !== undefined) { used.add(swap); k++; l++; }
        else if (added && !d0.slice(k).includes(d1[l])) { used.add(added); l++; }
        else if (d1[l] !== undefined && !d0.slice(k).includes(d1[l])) { bad.push(`${a[i]}: "${d1[l]}" applies at 100 % and is not in ${BASE}${d0[k] !== undefined && !d1.slice(l).includes(d0[k]) ? ` (there: "${d0[k]}")` : ''}`); l++; if (d0[k] !== undefined && !d1.slice(l).includes(d0[k])) k++; }
        else { bad.push(`${a[i]}: "${d0[k]}" of ${BASE} is gone or has moved`); k++; }
      }
      i++; j++;
    } else if (b[j] !== undefined && !a.slice(i).includes(b[j])) { bad.push(`the rule "${b[j]} {${now[j].decls.join(';')}}" applies at 100 % and is not in ${BASE}: put it behind :root[data-text="larger"] or "smaller"`); j++; }
    else { bad.push(`the rule "${a[i]}" of ${BASE} is gone or has moved`); i++; }
  }
  for (const x of allowed) if (!used.has(x)) bad.push(`ALLOWED names a difference that is not there: ${x[1]}: ${x[2]} -> ${x[3]}`);
  if (src.inline) {
    const before = fixture(file).inline.map(plain), after = inlineOf(text).map(plain), count = l => l.reduce((m, s) => m.set(s, (m.get(s) || 0) + 1), new Map());
    const c0 = count(before), c1 = count(after);
    for (const [, x, y, n] of ALLOWED_INLINE.filter(x => x[0] === file)) {
      if ((c0.get(x) || 0) - (c1.get(x) || 0) !== n || (c1.get(y) || 0) - (c0.get(y) || 0) !== n) bad.push(`ALLOWED_INLINE names a difference that is not there ${n} times: style="${x}" -> "${y}"`);
      c0.set(y, (c0.get(y) || 0) + n); c0.set(x, (c0.get(x) || 0) - n);
    }
    for (const s of new Set([...c0.keys(), ...c1.keys()])) { const d = (c1.get(s) || 0) - (c0.get(s) || 0); if (d) bad.push(`style="${s}" is in the markup ${d > 0 ? d + ' time(s) more' : -d + ' time(s) less'} than in ${BASE}`); }
  }
  return bad;
}

/**
 * The built page `html` (assets/editor.html, index.html, licenses.html, made from `file`) with the rules of 8db2da0 in the place of
 * its own: every rule that cannot apply at 100 % is taken out, and every other rule (in index.html: of the area) is replaced by
 * the one of 8db2da0. What ALLOWED lets differ is undone by that, so a browser that lays both pages out equally at 100 % has shown
 * that the allowed differences and the marks change nothing there.
 */
function baseVariant(file, html) {
  const src = SOURCES[file], m = /<style>\n[^]*?<\/style>/g;
  let found = null; for (let x; (x = m.exec(html));) if (x[0].length > 2000) found = x;          // not the three lines that build.sh puts before it
  if (!found) throw new Error('no style sheet in the page built from ' + file);
  const css = found[0].slice(8, -8), list = rules(css), keep = new Set(at100(list)), was = areaOf(file, rules(fixture(file).css)), base = fixture(file).css;
  if (!src.area) return html.slice(0, found.index) + '<style>\n' + base + '</style>' + html.slice(found.index + found[0].length);
  // index.html: rule by rule, from the end so that the places stay right
  const mine = areaOf(file, list.filter(r => keep.has(r))), gone = areaOf(file, list.filter(r => !keep.has(r)));
  if (mine.length !== was.length || mine.some((r, i) => key(r) !== key(was[i]))) throw new Error(file + ': the rules of the area are not those of ' + BASE + ' (check() says which)');
  let out = css;
  const edits = [...mine.map((r, i) => [r, `${was[i].sel}{${was[i].decls.join(';')}}`]), ...gone.map(r => [r, ''])].sort((x, y) => y[0].from - x[0].from);
  for (const [r, text] of edits) out = out.slice(0, r.from) + text + out.slice(r.to);
  return html.slice(0, found.index) + '<style>\n' + out + '</style>' + html.slice(found.index + found[0].length);
}

module.exports = { SOURCES, ALLOWED, ALLOWED_INLINE, BASE, rules, at100, plain, check, baseVariant, fixture, read };

if (require.main === module) {
  if (process.argv[2] !== '--write') { console.error('node tests/lib/css-at-100.js --write   (writes tests/fixtures/css-at-100 from git, commit ' + BASE + ')'); process.exit(2); }
  const { execFileSync } = require('child_process');
  fs.mkdirSync(FIXTURES, { recursive: true });
  for (const [file, src] of Object.entries(SOURCES)) {
    const text = execFileSync('git', ['show', `${BASE}:${file}`], { cwd: ROOT, encoding: 'utf8', maxBuffer: 1 << 26 }), css = src.css(text);
    let out = `/* ${file} at ${BASE}: ${src.area ? 'its rules of Settings and Diagnostika' : 'its style sheet'}. Written by "node tests/lib/css-at-100.js --write"; not edited by hand. */\n`;
    if (src.area) out += areaOf(file, rules(css)).map(r => r.at.reduceRight((inner, at) => `${at}{${inner}}`, css.slice(r.from, r.to))).join('\n') + '\n';
    else out += css;
    if (src.inline) out += '\n/* style="..." in the markup, in its order\n' + inlineOf(text).join('\n') + '\n*/\n';
    fs.writeFileSync(fixtureOf(file), out);
    console.log(fixtureOf(file), rules(src.area ? out : css).length, 'rules');
  }
}
