'use strict';
/* The comments of web/ do not go into the package (tools/blank_comments.py, called by build.sh). Nothing else may go with them: "//" and "/*" stand in strings,
   templates and regular expressions too. The tool reads the text with a small reader of its own, so here a real parser judges it (the one inside Node): what it
   takes for comments has to be exactly what the parser does, and the program before and after has to be the same tree, every part at the same line and column.
   For the style sheets and the pages the browser is that parser. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const app = require('../lib/app');
const { program } = require('../lib/parser');
const { blank, blankFiles } = require('../lib/blank');

const ROOT = path.join(__dirname, '..', '..'), WEB = path.join(ROOT, 'web');
const FILES = fs.readdirSync(WEB).filter(f => /\.(js|html)$/.test(f));
const scripts = html => [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)].map(m => m[1]), styles = html => [...html.matchAll(/<style>([\s\S]*?)<\/style>/g)].map(m => m[1]);
const one = js => blank({ 'a.js': js })['a.js'];

let browser, page, was, is;
before(async () => { was = Object.fromEntries(FILES.map(f => [f, fs.readFileSync(path.join(WEB, f), 'utf8')])); is = blank(was); browser = await app.launch(); page = await browser.newPage(); });
after(async () => { await browser.close(); });

test('every script is the same program, at the same lines and columns, and has no comment left', () => {
  let seen = 0;
  for (const f of FILES) {
    const [a, b] = [was[f], is[f]].map(t => f.endsWith('.js') ? [t] : scripts(t)); assert.equal(a.length, b.length, f);
    a.forEach((js, i) => {
      const x = program(js), y = program(b[i]);
      assert.equal(y.sum, x.sum, `${f}: another program`); assert.deepEqual(y.comments, [], `${f}: comments left`);
      // and what went is the comments, nothing beside them: everything else stands where it stood
      let kept = js; for (const [s, e] of x.comments) kept = kept.slice(0, s) + kept.slice(s, e).replace(/[^\n]/g, ' ') + kept.slice(e);
      const lines = b[i].split('\n'); kept.split('\n').forEach((l, n) => { if (l !== lines[n]) assert.equal(lines[n], l.trimEnd(), `${f}, line ${n + 1}`); });
      seen += x.comments.length;
    });
    assert.equal(is[f].split('\n').length, was[f].split('\n').length, f);
  }
  assert.ok(seen > 500, `only ${seen} comments seen`);
});

test('the style sheets and the pages are the same for the browser', async () => {
  for (const f of FILES.filter(n => n.endsWith('.html'))) {
    const read = t => page.evaluate(([html, sheets]) => {
      const rules = sheets.map(css => { const s = new CSSStyleSheet(); s.replaceSync(css); return [...s.cssRules].map(r => r.cssText); });
      const doc = new DOMParser().parseFromString(html, 'text/html'); doc.querySelectorAll('script, style').forEach(e => { e.textContent = ''; });
      const it = doc.createNodeIterator(doc, NodeFilter.SHOW_COMMENT), notes = []; for (let n; (n = it.nextNode());) notes.push(n);
      notes.forEach(n => n.remove()); doc.normalize();
      return { rules, html: doc.documentElement.outerHTML.replace(/\s+/g, ' '), notes: notes.length };
    }, [t, styles(t)]);
    const a = await read(was[f]), b = await read(is[f]);
    assert.deepEqual(b.rules, a.rules, f); assert.equal(b.html, a.html, f); assert.equal(b.notes, 0, `${f}: comments left`);
    assert.ok(!styles(is[f]).some(s => s.replace(/"[^"\n]*"|'[^'\n]*'/g, '').includes('/*')), `${f}: comments left in a style sheet`);
  }
});

test('in a style sheet too: a sign inside a string is no comment', async () => {
  const css = '.a::before { content: "/* no */"; }\n.b::before { content: \'/* "no" */\'; } /* yes "*/\n.c { color: red; /* yes */ }\n.d::before { content: "\\"/* no */"; }';
  const got = blank({ 'a.html': `<style>${css}</style>` })['a.html'].slice(7, -8);
  assert.equal(got, '.a::before { content: "/* no */"; }\n.b::before { content: \'/* "no" */\'; }\n.c { color: red;           }\n.d::before { content: "\\"/* no */"; }');
});

test('a file that ends in a comment without a line end is the same program', () => {
  for (const js of ['a = 1; // end', 'a = 1;\n/* end\n of it */']) { const now = one(js); assert.equal(program(now).sum, program(js).sum, js); assert.deepEqual(program(now).comments, []); }
  assert.notEqual(program('a = 1;').sum, program('a = 2;').sum); assert.notEqual(program('a = 1;').sum, program(' a = 1;').sum);
});

test('what looks like a comment and is none stays, and a comment is a blank, never nothing', () => {
  const same = ['a = "// no" + \'/* no */\';', 'a = `// no ${b /2} /* no */ ${`// ${c}`}`;', 'a = /\\/\\*[/*]//.source;', 'a = b / c / d;', 'if (x) /[/]\\//.test(y);', 'a = (b) / 2; c = d[0] / 2;', 'x = a++ / 2;', 'return_ / 2;', 'a.of / 2; b.in / 3;', 'a = "\\\\"; b = "//";', 'f(...x); y = /"/;', 'f = () => { }\n/"/.test(x)'];
  for (const js of same) assert.equal(one(js), js);
  for (const [js, want] of [['a/* x */in/* y */b', 'a       in       b'], ['a = 1; // one\nb = 2;', 'a = 1;\nb = 2;'], ['/* ş\n   y */ a', '\n        a'], ['a = `${b /* } ` */}`', 'a = `${b          }`'], ['a = 1 /* 😀 */ + b', 'a = 1          + b'], ['a // end', 'a'], ['return // x\n1', 'return\n1'], ['  /* a */ /* b */  // c\nd', '\nd'], ['/* a */ b = `c  \n`', '        b = `c  \n`']]) assert.equal(one(js), want);
});

test('what the tool does not understand stops the build', () => {
  for (const [js, why] of [['a = "b', 'a string without an end'], ['a = `b', 'a template without an end'], ['/* a', 'a comment without an end'], ['a = /b', 'a regular expression without an end'], ['a = (1;}', 'closes nothing'], ['{ a', 'is never closed'], ['a // b\r c', 'not LF'], ['a // b\u2028c', 'not LF'], ['a // b\u2029c', 'not LF']]) assert.throws(() => one('\n' + js), new RegExp(`a\\.js, line 2: .*${why}`), js);
  // and leaves the file as it was
  const f = path.join(fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'bitik-comments-')), 'a.js'); fs.writeFileSync(f, 'a = "b');
  try { assert.throws(() => blankFiles([f])); assert.equal(fs.readFileSync(f, 'utf8'), 'a = "b'); } finally { fs.rmSync(path.dirname(f), { recursive: true }); }
});
