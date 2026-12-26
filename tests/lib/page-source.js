'use strict';
/* Pieces of the page's scripts, cut out of the source by how they start, to be run outside a browser: what a test asks
   is then the page's own code, not a copy. A piece that has moved or is there twice is an error. */
const assert = require('node:assert/strict');

/** A one-line definition, by how the line starts; exactly one line must. */
function line(source, start) {
  const l = source.split('\n').filter(x => x.startsWith(start));
  assert.equal(l.length, 1, `${l.length} lines of the page start with "${start}"`);
  return l[0];
}
/** From the line that starts so up to the first line that is just `end` (a function: its closing brace). */
function block(source, start, end = '}') {
  const i = source.indexOf('\n' + start); assert.ok(i >= 0 && source.indexOf('\n' + start, i + 1) < 0, `the page: "${start}" is not there exactly once`);
  const j = source.indexOf('\n' + end + '\n', i); assert.ok(j > i, `the page: "${start}" does not end with "${end}"`);
  return source.slice(i + 1, j + 1 + end.length);
}
module.exports = { line, block };
