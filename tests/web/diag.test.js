'use strict';
/* The text that a user copies out of Diagnostika is the same from the native sheet as from the page's: tests/fixtures/diag.tsv holds what the
   page's own functions made of made-up phones and journals, and is what the Kotlin test (DiagnosticsTest) compares itself with; here the page
   that is kept of it (tests/parity/reference) is held to it, with the dictionary of today. Needs no browser. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const { FILE, sources, build } = require('../lib/diag-fixture');
const REFRESH = 'run "node tests/lib/diag-fixture.js", then "./gradlew :feature:home:testDebugUnitTest", and make the Kotlin side follow';

test('the fixture for the Kotlin side is what the page writes today', () => {
  const was = fs.readFileSync(FILE, 'utf8').split('\n'), is = build().split('\n'), i = is.findIndex((l, n) => l !== was[n]);
  assert.ok(i < 0 && was.length === is.length, `tests/fixtures/diag.tsv is out of date (${REFRESH}).\nline ${i + 1}\n  fixture: ${was[i]}\n  page:    ${is[i]}`);
});

test('a changed line of the page shows up in the fixture', () => {
  const src = sources(), now = build();
  for (const [was, is] of [['Bitik ${nat.app', 'Bitik  ${nat.app'], ['.toFixed(2)}', '.toFixed(1)}'], ["' (set)'", "' (own)'"], ["o < 0 ? '-' : '+'", "o < 0 ? '+' : '-'"], ['.reverse().forEach((o, i) => {', '.forEach((o, i) => {'],
    ['.slice(11)})`', '.slice(10)})`'], ["(o.e || 'Error')", '(o.e || "")'], ["'  ' + l", "' ' + l"], ['if (NATIVE) block', 'if (an.length) block'], ["copy + ' / ' + here", "here + ' / ' + copy"], ['return n === p ?', 'return n !== p ?']]) {
    const f = 'reference/index.html'; assert.ok(src[f].includes(was), `the page has changed, and this test must follow: ${was}`);
    assert.notEqual(build({ ...src, [f]: src[f].replace(was, is) }), now, `nobody would notice: ${was} -> ${is}`);
  }
});
