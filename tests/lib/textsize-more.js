'use strict';
/* What the large-text tests of Settings and of the editor check beside the judge of ./textsize.js, which does not see it:
     sideways   a pane that scrolls up and down (overflow-y:auto makes it a scroller sideways too) has become wider inside than
                itself: its content can be pushed off the screen, and the judge takes that for "can be reached by scrolling";
     shortened  a text ends in "…" now and did not at 100 %: the judge only lists it for a person;
     icon       a picture (svg) that is not as large as at 100 %: squeezed by the text beside it, or grown with it.
   judge() is assertScreen with these three, each with a list of what is meant to be so and why. */
const assert = require('node:assert/strict');
const L = require('./textsize');

/* Runs in the page. Every scroller below root (and root itself) that is wider inside than outside, and every icon's size. */
function measure(sel) {
  const root = document.querySelector(sel); if (!root) throw new Error('nothing at ' + sel);
  const S = window.__more = window.__more || { ids: new WeakMap(), n: 0 };
  const id = e => { if (!S.ids.has(e)) S.ids.set(e, ++S.n); return S.ids.get(e); };
  const name = e => e.localName + (e.id ? '#' + e.id : '') + [...e.classList].map(c => '.' + c).join('');
  const wide = {}, icons = {};
  for (const e of [root, ...root.querySelectorAll('*')]) {
    if (!e.checkVisibility({ visibilityProperty: true })) continue;
    if (e.localName === 'svg') { const r = e.getBoundingClientRect(); icons[id(e)] = [name(e) + ' in ' + name(e.parentElement.closest('button,a,[role],div,span,li,p') || e.parentElement), r.width, r.height]; continue; }
    if (e.closest('svg')) continue;
    const c = getComputedStyle(e);
    if ((c.overflowX === 'auto' || c.overflowX === 'scroll') && e.clientWidth && e.scrollWidth - e.clientWidth > 1) wide[id(e)] = [name(e), e.scrollWidth - e.clientWidth];
  }
  return { wide, icons };
}

/**
 * L.assertScreen (same options), and: no new sideways scrolling, no new "…", no icon of another size.
 *   sideways  RegExp[] of scrollers (as "div#ribbon.ribbon") that are meant to scroll sideways
 *   dots      RegExp[] of "shortened" lines of the judge that are right (there is a "…" at 100 % for a longer text)
 *   icons     RegExp[] of pictures that are meant to change
 * Answers what assertScreen answers.
 */
async function judge(page, root, { sideways = [], dots = [], icons = [], ...opts } = {}) {
  const scales = opts.scales || [1.3, 2], bad = [], ok = (list, s) => list.some(re => re.test(s)), r1 = v => Math.round(v * 10) / 10;
  await L.setPhone(page, 1, { android: opts.android });
  const base = await page.evaluate(measure, root);
  for (const scale of scales) {
    await L.setPhone(page, scale, { android: opts.android });
    const now = await page.evaluate(measure, root), at = `  ${Math.round(scale * 100)} %: `;
    for (const [k, [name, px]] of Object.entries(now.wide)) {
      const was = base.wide[k] ? base.wide[k][1] : 0;
      if (px > was + 1 && !ok(sideways, name)) bad.push(`${at}sideways: ${name} is ${r1(px)} px wider inside than itself (${r1(was)} at 100 %): what is in it leaves the screen`);
    }
    for (const [k, [name, w, h]] of Object.entries(now.icons)) {
      const b = base.icons[k];
      if (b && (Math.abs(b[1] - w) > .5 || Math.abs(b[2] - h) > .5) && !ok(icons, name)) bad.push(`${at}icon: ${name} is ${r1(w)} x ${r1(h)} px, ${r1(b[1])} x ${r1(b[2])} at 100 %`);
    }
  }
  // The judge itself reports sideways scrolling since it was mended ("scrolls sideways: nav#tabs.tabs.band by 39 px …"):
  // what is meant to scroll sideways here is meant to there too.
  const meant = l => /^scrolls sideways: /.test(l) && ok(sideways, l.replace(/^scrolls sideways: /, ''));
  const r = await L.checkScreen(page, root, { ...opts, ignore: [].concat(opts.ignore || [], meant) });
  for (const [percent, { problems, look }] of Object.entries(r)) {
    for (const l of problems) bad.push(`  ${percent} %: ${l}`);
    for (const l of look) if (/^shortened/.test(l) && !ok(dots, l)) bad.push(`  ${percent} %: ${l} (ends in "…" now, and did not at 100 %)`);
  }
  assert.ok(!bad.length, `${root}: ${bad.length} problem(s) with large text\n${bad.join('\n')}`);
  return r;
}

module.exports = { judge, measure };
