'use strict';
/* A WebView before Chromium 128 counts CSS zoom in another way, and index.html makes it answer as a new one does. Whether that is right is asked here of what does not go through the
   corrected functions: elementFromPoint and caretRangeFromPoint. The files that look at places ("test:oldzoom" in package.json) run a second time as a whole with that way of counting. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let old, now;
before(async () => { app.requireBuild(); [old, now] = [await app.launch({ oldZoom: true }), await app.launch({ oldZoom: false })]; });
after(async () => { await old.close(); await now.close(); });

const ZOOMED = `<div id="far" style="position:fixed;inset:0;z-index:9999;background:#fff"><div style="height:40px"></div><div style="zoom:1.5"><div id="box" style="zoom:2;margin-left:20px;width:50px;height:30px;overflow:hidden">
  <p id="line" style="margin:0;font:10px/10px monospace">abcde</p></div></div></div>`;
/* what is said of the box and of the letter "c", and where they are found */
const measure = page => page.evaluate(html => {
  document.body.insertAdjacentHTML('beforeend', html);
  const box = document.querySelector('#box'), text = document.querySelector('#line').firstChild, c = document.createRange(); c.setStart(text, 2); c.setEnd(text, 3);
  const sides = r => [r.left, r.top, r.right, r.bottom].map(Math.round), said = { box: sides(box.getBoundingClientRect()), boxes: [...box.getClientRects()].map(sides), letter: sides(c.getBoundingClientRect()), letters: [...c.getClientRects()].map(sides) };
  const seen = [1e9, 1e9, 0, 0];
  for (let y = 0; y < 400; y++) for (let x = 0; x < 400; x++) if (box.contains(document.elementFromPoint(x, y))) { seen[0] = Math.min(seen[0], x); seen[1] = Math.min(seen[1], y); seen[2] = Math.max(seen[2], x + 1); seen[3] = Math.max(seen[3], y + 1); }
  const [l, t, r, b] = said.letter, at = document.caretRangeFromPoint(l + (r - l) / 4, (t + b) / 2), caret = at.startContainer === text && at.startOffset, plain = document.querySelector('#far').getBoundingClientRect();
  document.querySelector('#far').remove();
  return { ...said, seen, caret, plain: [plain.width, plain.height] };
}, ZOOMED);

test('what is zoomed says where it is on the screen, in an old WebView as in a new one', async () => {
  const [a, b] = await Promise.all([old, now].map(async browser => { const page = await app.open(browser, 'index.html'), m = await measure(page); assert.deepEqual(page.errors, []); return m; }));
  assert.deepEqual(a.box, a.seen, 'the box is where it is found');
  assert.equal(a.caret, 2, 'the letter is where it is found');
  assert.deepEqual(a.plain, [420, 860], 'what is not zoomed is left as it was');
  assert.deepEqual(a, b, 'old and new say the same');
});

test('a new WebView keeps its own functions, and the old way of counting is really the old one', async () => {
  const own = page => page.evaluate(() => /\[native code\]/.test(Element.prototype.getBoundingClientRect) && /\[native code\]/.test(Range.prototype.getClientRects));
  assert.equal(await own(await app.open(now, 'index.html')), true);
  assert.equal(await own(await app.open(old, 'index.html')), false);
  const width = async browser => { const page = await (await browser.newContext()).newPage(); await page.setContent('<div id="z" style="zoom:2;width:50px">x</div>'); return page.evaluate(() => document.querySelector('#z').getBoundingClientRect().width); };
  assert.deepEqual([await width(now), await width(old)], [100, 50]);
});
