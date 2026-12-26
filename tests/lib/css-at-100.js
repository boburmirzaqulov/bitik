'use strict';
/* "At 100 % nothing changes" as a property of the TEXT of the style sheets: the editor (web/editor-src.html), the licences page, the
   language picker (the style sheet in web/i18n-core.js) and the whole of web/index.html (home, Settings, Diagnostika, the viewer),
   each with the style="..." of its markup and of the HTML its scripts write.

   Why the text, when the tests could compare boxes: a rule that is equal at 100 % on the machine that runs the tests need not be
   equal on a phone. Two kinds were written without a mark in 3.12.0's first round and both passed every comparison of boxes made here:
     - a least height read off a rendered text ("min-height:33px" for a tab): right for one font at one device pixel to the px. On a
       phone with three device px to one that tab is 32.67 px high, and the rule made it 33;
     - "padding:max(12px, calc(...var(--x13,1)...))": equal in a new browser, but a WebView that does not know max() cannot
       compute the declaration and, because there is a var() in it, does not fall back to the one before: the padding is gone.
   So the rule of docs/large-text.md ("Below 100 %"): what is there for another text size stands behind
   :root[data-text="larger"] or :root[data-text="smaller"], and what is left, which is all that a phone at 100 % ever applies, is
   the text of the version that was released before large text: 3.11.0, commit 22a5617, where a size is a plain px.

   check(file) proves it: it takes the style sheet apart, drops the rules that cannot apply at 100 %, writes the notation back
   (var(--sp15,15px) is 15px, var(--x13,1) is 1, calc(36px * 1) is 36px) and compares what is left, rule by rule and declaration
   by declaration, in order, with tests/fixtures/css-at-100/<file>.css. Every difference must be in ALLOWED with its reason, and every
   line of ALLOWED must be met (a reason that no longer applies is taken out).

   "Cannot apply at 100 %" is:
     - a rule every selector of which begins with :root[data-text="larger"] or :root[data-text="smaller"] (web/textsize.js sets the
       mark above and below 100 %, and takes it off at 100 %);
     - a rule in @container <name> (...) where <name> is made a container only by such a rule.

   node tests/lib/css-at-100.js --write   writes the fixtures again from git (needs the commit 22a5617; CI has no history, so
                                           the tests read the fixtures). A fixture is never edited by hand.
   baseVariant(file, html)                the page as built, with the style sheet of 3.11.0 in the place of its own:
                                           lib/at-100.js lays both out.
   (Until the last round before the release the fixtures were written from 8db2da0, the commit before large text was begun, which
   has 3.11.0's rules in the var(--spN,Npx) notation, and of web/index.html only the rules of Settings and Diagnostika were held:
   the viewer's and the home page's were held by no text at all.) */
const fs = require('fs');
const path = require('path');

const ROOT = path.join(__dirname, '..', '..');
const FIXTURES = path.join(__dirname, '..', 'fixtures', 'css-at-100');
const BASE = '22a5617', RELEASE = '3.11.0';

/* The sources. css(text): the style sheet in the file. inline: every style="..." in the file is held too. was: its place in 3.11.0. */
const SOURCES = {
  'web/editor-src.html': { css: s => s.match(/<style>\n([^]*?)<\/style>/)[1], inline: true, was: 'editor-src.html' },
  'web/licenses.html': { css: s => s.match(/<style>\n([^]*?)<\/style>/)[1], inline: true },
  'web/i18n-core.js': { css: s => s.match(/css\.textContent = `([^`]*)`/)[1] },
  'web/index.html': { css: s => s.match(/<style>\n([^]*?)<\/style>/)[1], inline: true },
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

/* What differs from 3.11.0 at 100 %, and why that changes nothing there (or is meant to).
   [file, rule, was, is, why]: in that rule the declaration `was` is `is` now (null: there is none / there was none).
   A rule that 3.11.0 does not have at all: `was` is null, and `is` all of its declarations with ";" between them. */
const HIGHER = 'a fixed height that holds text becomes a least height with the same number (docs/large-text.md, "What grows"): the box is as high as before while what is in it is lower than the number, and at 100 % it is: ';
const ALLOWED = [
  ['web/editor-src.html', '.sel', 'height:30px', 'min-height:30px', HIGHER + 'one line of 13 px letters and 2 px of borders, 20 px with the tallest font'],
  ['web/editor-src.html', '@media (pointer:coarse) .sel', 'height:38px', 'min-height:38px', HIGHER + 'one line of 15 px letters and 2 px of borders'],
  ['web/editor-src.html', '.sty', 'height:56px', 'min-height:56px', HIGHER + 'a sample of 17 px at most, a name of 10.5 px, 12 px of paddings and 2 px of borders: 46 px'],
  ['web/editor-src.html', '.find input[type=text]', 'height:30px', 'min-height:30px', HIGHER + 'one line of 14 px letters and 2 px of borders'],
  ['web/editor-src.html', '@media (pointer:coarse) .find input[type=text]', 'height:38px', 'min-height:38px', HIGHER + 'one line of 16 px letters and 2 px of borders'],
  ['web/editor-src.html', '.form input', 'height:32px', 'min-height:32px', HIGHER + 'one line of 14 px letters and 2 px of borders'],
  ['web/editor-src.html', '@media (pointer:coarse) .form input', 'height:40px', 'min-height:40px', HIGHER + 'one line of 16 px letters and 2 px of borders'],
  /* web/index.html: the shared pieces and the home page */
  ['web/index.html', '.tag', 'height:28px', 'min-height:28px', HIGHER + 'one line of 11 px capitals with a line height of 1: 11 px'],
  ['web/index.html', '.h-field', 'height:44px', 'min-height:44px', HIGHER + 'one line of 16 px letters in the field, a button of 44 px beside it when there is something to clear'],
  // In a box that has only a least height, "100 %" of its height is nothing to take a part of: the field is as high as the box because
  // the box's row stretches it. With the old height of 44 px both say the same, 44 px.
  ['web/index.html', '.h-field input', 'height:100%', 'align-self:stretch', 'the search field fills its box, whose height is a least height now (the line above)'],
  ['web/index.html', '.h-fab>button', 'height:52px', 'min-height:52px', HIGHER + 'one line of 16 px letters beside an icon of 20 px (the main button), or an icon alone'],
  // 30 px letters: -.5 px is a sixtieth of them, and written as a part of the letters it grows with them. At 100 % the same number.
  ['web/index.html', '.h-top h1', 'letter-spacing:-.5px', 'letter-spacing:calc(-1em / 60)', 'the same length at 100 %: a sixtieth of 30 px is .5 px, to the last bit (docs/large-text.md: no px for a letter spacing)'],
  // Two old faults of 100 % that were mended on purpose; tests/web/largetext-home.test.js has a test for each, and lays the old sheet
  // over the page with these two put in.
  ['web/index.html', '.dlg.act-sheet', null, 'min-width:0', 'accepted: the sheet of a file with a long name stays on the screen and the name ends in "…" (it made the sheet wider than the screen); a name that fits changes nothing'],
  ['web/index.html', '.toast', null, 'overflow-wrap:break-word', 'accepted: a word wider than the widest toast (a file name without spaces) is broken instead of written on past its edge; words that fit change nothing'],
  // Only the messages about an archive (askArchivePassword and the list) have the class: every other toast is as it was.
  ['web/index.html', '.toast.wide', null, 'width:max-content', 'accepted: what is wrong with a file in an archive takes up to seven lines in half of the screen; it may have the whole width'],
  // The dialog of Diagnostika scrolls at every text size. An old fault at 100 % that the integrator wanted mended in this round: in a
  // window too low for it (a phone lying on its side: 320 px) the last button ended 25 px under the dialog and could not be reached.
  // Where the dialog has room, a box that could scroll and has nothing to scroll is laid out as one that could not.
  ['web/index.html', '.dlg.diag', null, 'overflow-y:auto', 'accepted: Diagnostika scrolls in a window too low for it, at 100 % too'],
  /* web/index.html: the viewer */
  ['web/index.html', '.findbar input', 'height:40px', 'min-height:40px', HIGHER + 'one line of 15 px letters and 2 px of borders'],
  ['web/index.html', '.cellbar input', 'height:38px', 'min-height:38px', HIGHER + 'one line of 16 px letters and 2 px of borders'],
  ['web/index.html', '.cellbar .ok', 'height:38px', 'min-height:38px', HIGHER + 'one line of 13.5 px letters'],
  ['web/index.html', '.rdpill button', 'height:46px', 'min-height:46px', HIGHER + 'one line of 20 px letters at most, with a line height of 1'],
  ['web/index.html', '.info-card .tag', 'height:40px', 'min-height:40px', HIGHER + 'one line of 14 px capitals with a line height of 1'],
  ['web/index.html', '.pw input', 'height:44px', 'min-height:44px', HIGHER + 'one line of 16 px letters and 2 px of borders'],
  ['web/index.html', '@media (max-width:419.98px) #vTag', 'height:30px', 'min-height:30px', HIGHER + 'one line of 10 px capitals with a line height of 1'],
  ['web/index.html', '.vd-field input', 'height:48px', 'min-height:48px', HIGHER + 'one line of 18 px letters and 2 px of borders'],
  ['web/index.html', '.pgpill', 'height:44px', 'min-height:44px', HIGHER + 'one line of 15 px letters'],
  // The percentage stands 8 px under the bar. The bar is 72 px high at 100 %, of which 18 and 15 are its two lines of text; they are
  // written apart so that each can grow with its text. plain() makes "* var(--xN,1)" a "* 1": the sum is left to be seen, 72 px.
  ['web/index.html', '.zhud', 'top:72px', 'top:calc(39px + 18px * 1 + 15px * 1)', 'the same length at 100 %: 39 + 18 + 15 = 72'],
  // What a document inherits when it says nothing itself: the size the body has at 100 %, as a plain number, so that from here on
  // nothing inherits a size that follows the phone. At 100 % the body's own 15 px, said once more.
  ['web/index.html', '.pdfpage .spin', null, 'position:absolute;left:calc(50% - 14px);top:30%', 'accepted: a PDF page that is not drawn yet shows the loading sign; a weak phone showed a blank sheet for a second or two'],
  ['web/index.html', '.zin', null, 'font-size:15px', 'the body\'s size at 100 %, set again at the root of a document: there it is what was inherited'],
];
/* The same for style="..." in the markup, as [file, was, is, how often, why]. */
const ALLOWED_INLINE = [
  ['web/editor-src.html', 'font-family:var(--doc-font);font-size:19px;font-weight:700;color:var(--accent);height:24px', 'font-family:var(--doc-font);font-size:19px;font-weight:700;color:var(--accent);min-height:24px', 5,
    HIGHER + 'the sign over the words of a button of "Til": one line of 19 px letters with a line height of 1.2, 22.8 px in every font'],
];

const read = file => fs.readFileSync(path.join(ROOT, file), 'utf8');
const inlineOf = text => [...text.matchAll(/\sstyle="([^"]*)"/g)].map(m => m[1].replace(/\s+/g, ' ').trim());
/** The fixture of a file: its style sheet in 3.11.0, then, where the markup is judged too, a comment with every style="..." of it. */
function fixture(file) {
  const text = fs.readFileSync(fixtureOf(file), 'utf8'), cut = text.indexOf('\n/* style="..." in the markup, in its order\n');
  return { css: cut < 0 ? text : text.slice(0, cut + 1), inline: cut < 0 ? null : text.slice(cut).split('\n').slice(2, -2).filter(Boolean) };
}

/**
 * The differences between a file as it is and 3.11.0 in what can apply at 100 %: [] when there is none that is not in ALLOWED.
 * `text`: the file's content, where it is not the one on disk (the tests break a copy to see this fail).
 */
function check(file, text = read(file)) {
  const src = SOURCES[file], bad = [], used = new Set();
  const now = at100(rules(src.css(text))), was = rules(fixture(file).css);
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
        else if (d1[l] !== undefined && !d0.slice(k).includes(d1[l])) { bad.push(`${a[i]}: "${d1[l]}" applies at 100 % and is not in ${RELEASE}${d0[k] !== undefined && !d1.slice(l).includes(d0[k]) ? ` (there: "${d0[k]}")` : ''}`); l++; if (d0[k] !== undefined && !d1.slice(l).includes(d0[k])) k++; }
        else { bad.push(`${a[i]}: "${d0[k]}" of ${RELEASE} is gone or has moved`); k++; }
      }
      i++; j++;
    } else if (b[j] !== undefined && !a.slice(i).includes(b[j])) {
      const known = allowed.find(x => x[1] === b[j] && x[2] === null && x[3] === now[j].decls.map(plain).join(';'));
      if (known) used.add(known); else bad.push(`the rule "${b[j]} {${now[j].decls.join(';')}}" applies at 100 % and is not in ${RELEASE}: put it behind :root[data-text="larger"] or "smaller"`);
      j++;
    }
    else { bad.push(`the rule "${a[i]}" of ${RELEASE} is gone or has moved`); i++; }
  }
  for (const x of allowed) if (!used.has(x)) bad.push(`ALLOWED names a difference that is not there: ${x[1]}: ${x[2]} -> ${x[3]}`);
  if (src.inline) {
    const before = fixture(file).inline.map(plain), after = inlineOf(text).map(plain), count = l => l.reduce((m, s) => m.set(s, (m.get(s) || 0) + 1), new Map());
    const c0 = count(before), c1 = count(after);
    for (const [, x, y, n] of ALLOWED_INLINE.filter(x => x[0] === file)) {
      if ((c0.get(x) || 0) - (c1.get(x) || 0) !== n || (c1.get(y) || 0) - (c0.get(y) || 0) !== n) bad.push(`ALLOWED_INLINE names a difference that is not there ${n} times: style="${x}" -> "${y}"`);
      c0.set(y, (c0.get(y) || 0) + n); c0.set(x, (c0.get(x) || 0) - n);
    }
    for (const s of new Set([...c0.keys(), ...c1.keys()])) { const d = (c1.get(s) || 0) - (c0.get(s) || 0); if (d) bad.push(`style="${s}" is in the markup ${d > 0 ? d + ' time(s) more' : -d + ' time(s) less'} than in ${RELEASE}`); }
  }
  return bad;
}

/**
 * The built page `html` (assets/editor.html, index.html, licenses.html, made from `file`) with the style sheet of 3.11.0 in the
 * place of its own. What ALLOWED lets differ is undone by that, so a browser that lays both pages out equally at 100 % has shown
 * that the allowed differences and the marks change nothing there.
 */
function baseVariant(file, html) {
  const found = /<style>\n[^]*?<\/style>/.exec(html);          // the first with a line of its own: what build.sh puts before it has none, and in editor.html one more follows, in a template of a script
  if (!found) throw new Error('no style sheet in the page built from ' + file);
  return html.slice(0, found.index) + '<style>\n' + fixture(file).css + '</style>' + html.slice(found.index + found[0].length);
}

module.exports = { SOURCES, ALLOWED, ALLOWED_INLINE, BASE, RELEASE, rules, at100, plain, check, baseVariant, fixture, read };

if (require.main === module) {
  if (process.argv[2] !== '--write') { console.error('node tests/lib/css-at-100.js --write   (writes tests/fixtures/css-at-100 from git, commit ' + BASE + ', which is ' + RELEASE + ')'); process.exit(2); }
  const { execFileSync } = require('child_process');
  fs.mkdirSync(FIXTURES, { recursive: true });
  for (const [file, src] of Object.entries(SOURCES)) {
    const was = src.was || file, text = execFileSync('git', ['show', `${BASE}:${was}`], { cwd: ROOT, encoding: 'utf8', maxBuffer: 1 << 26 }), css = src.css(text);
    let out = `/* ${was} in ${RELEASE} (commit ${BASE}): its style sheet. Written by "node tests/lib/css-at-100.js --write"; not edited by hand. */\n` + css;
    if (src.inline) out += '\n/* style="..." in the markup, in its order\n' + inlineOf(text).join('\n') + '\n*/\n';
    fs.writeFileSync(fixtureOf(file), out);
    console.log(fixtureOf(file), rules(css).length, 'rules');
  }
}
