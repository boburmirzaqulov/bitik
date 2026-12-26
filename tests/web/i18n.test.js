'use strict';
/* The native side (core/i18n, Kotlin) must show the same words as the web side. tests/fixtures/i18n.tsv holds what
   the web side answers and is what the Kotlin test compares itself with; here the web side is held to it. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const { FILE, sources, build, load } = require('../lib/i18n-fixture');
const REFRESH = 'run "node tests/lib/i18n-fixture.js", then "./gradlew :core:i18n:test"';

/* the first line that differs, or null */
function firstDifference(was, is) {
  const a = was.split('\n'), b = is.split('\n');
  for (let i = 0; i < Math.max(a.length, b.length); i++) if (a[i] !== b[i]) return { line: i + 1, fixture: a[i], web: b[i] };
  return null;
}

test('the fixture for the Kotlin side is what the web side answers today', () => {
  const d = firstDifference(fs.readFileSync(FILE, 'utf8'), build());
  assert.equal(d, null, d && `tests/fixtures/i18n.tsv is out of date (${REFRESH}).\nline ${d.line}\n  fixture: ${d.fixture}\n  web:     ${d.web}`);
});

test('the fixture has every dictionary key and every kind of record', () => {
  const lines = fs.readFileSync(FILE, 'utf8').trimEnd().split('\n').map(l => l.split('\t'));
  const of = kind => lines.filter(l => l[0] === kind);
  const keys = Object.keys(load(sources(), 'uz', 'uz').BITIK_DICT.en);
  assert.ok(keys.length > 300, 'only ' + keys.length + ' keys');
  assert.equal(of('word').length, keys.length);
  assert.equal(of('lang').length, 5);
  assert.equal(of('letters').length, 1);
  assert.equal(of('date').length, 12 * 2 * 5);
  for (const kind of ['fill', 'cyrillic', 'pick', 'millis']) assert.ok(of(kind).length > 30, 'too few records: ' + kind);
});

test('a changed word or rule on the web side shows up in the fixture', () => {
  const [dict, core] = sources(), now = build([dict, core]);
  const word = build([dict + '\nwindow.BITIK_DICT.kaa["Fayl"] += "x";', core]);
  assert.match(firstDifference(now, word).web, /^word\tFayl\tFayl\tФайл\tFaylx\t/);
  const rule = core.replace("ş:'ш'", "ş:'щ'");
  assert.notEqual(rule, core, 'the rule for ş has moved: change this test');
  assert.match(firstDifference(now, build([dict, rule])).web, /щ/);
});
