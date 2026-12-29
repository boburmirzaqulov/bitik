'use strict';
/* What the home page decides about files (types, names, days, search, limits, which pictures may be kept) is decided the
   same way by :core:rules for the native screens. tests/fixtures/rules.tsv holds what the page's own functions answer
   and is what the Kotlin test compares itself with; here the page is held to it, and for what only the web home page
   decided the page that is kept of it (tests/parity/reference). Needs no browser. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const { FILE, sources, build } = require('../lib/rules-fixture');
const REFRESH = 'run "node tests/lib/rules-fixture.js", then "./gradlew :core:rules:test", and make the Kotlin side follow';

/* the first line that differs, or null */
function firstDifference(was, is) {
  const a = was.split('\n'), b = is.split('\n');
  for (let i = 0; i < Math.max(a.length, b.length); i++) if (a[i] !== b[i]) return { line: i + 1, fixture: a[i], page: b[i] };
  return null;
}

test('the fixture for the Kotlin side is what the page answers today', () => {
  const d = firstDifference(fs.readFileSync(FILE, 'utf8'), build());
  assert.equal(d, null, d && `tests/fixtures/rules.tsv is out of date (${REFRESH}).\nline ${d.line}\n  fixture: ${d.fixture}\n  page:    ${d.page}`);
});

test('a changed rule of the page shows up in the fixture', () => {
  const now = build(), src = sources();
  const CHANGES = [
    ['index.html', 'list.slice(0, 40)', 'list.slice(0, 41)', 'opened'], ['index.html', 'POS_MAX = 150', 'POS_MAX = 151', 'limit'], ['index.html', '.sort((a, b) => all[a].t - all[b].t)', '.sort((a, b) => all[b].t - all[a].t)', 'forget'],
    ['reference/index.html', 'if (days < 7) return', 'if (days < 8) return', 'day'], ['reference/index.html', 'if (!(days > 0)) return', 'if (days === 0) return', 'day'], ['index.html', '|nekox|', '|', 'temporary'], ['index.html', 'n < 10 ? 1 : 0', 'n < 100 ? 1 : 0', 'size'],
    ['index.html', 'heic heif', 'heic heif jxl', 'type'], ['index.html', '[/rtf/,', '[/rtf|x-rtf2|octet/,', 'type'], ['index.html', "[ʻʼ‘’`´]", "[ʻʼ‘’`]", 'fold'], ['reference/index.html', '(!!title && foldText(title).includes(homeQ))', 'false', 'home'], ['reference/index.html', 'p.y >= 0.02', 'p.y >= 0.03', 'home'],
    ['index.html', '|| (f.uri && x.src === f.uri)', '', 'home'], ['index.html', 'i > 0 ? s.slice(0, i) : s', 'i >= 0 ? s.slice(0, i) : s', 'base'], ['index.html', 'TITLE_MAX = 80', 'TITLE_MAX = 60', 'limit'], ['index.html', ".replace(/\\.tgz$/i, '.tar')", '', 'key'],
    ['thumbs.js', "=== 'image') ok.add", "!== 'video') ok.add", 'allowed'], ['thumbs.js', 'MAX_N = 80', 'MAX_N = 81', 'limit'], ['thumbs.js', '.sort((a, b) => o[a].t - o[b].t)', '', 'forget']
  ];
  for (const [file, was, is, kind] of CHANGES) {
    assert.ok(src[file].includes(was), `${file} has changed, and this test must follow: ${was}`);
    const d = firstDifference(now, build({ ...src, [file]: src[file].replace(was, is) }));
    assert.ok(d, `nobody would notice: ${was} -> ${is}`);
    if (kind !== 'limit') assert.ok((d.page || d.fixture).startsWith(kind + '\t'), `${was}: the first difference is not in a "${kind}" record but in ${d.page}`);
  }
});
