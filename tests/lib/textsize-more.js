'use strict';
/* What the large-text tests of Settings and of the editor check beside the judge of ./textsize.js, which does not see it:
     icon   a picture (svg) that is not as large as at 100 %: grown with the text beside it, or (below 100 %, where the judge lets a
            picture shrink) shrunk with it. Icons stay in dp at every text size (docs/large-text.md, "What stays in dp").
   judge() is L.assertScreen with that. (It used to look for sideways scrolling and for a new "…" itself; the judge does both
   now, so here they are only its `ignore`, and the page is taken through the sizes once, not twice: the editor's file went
   through a few hundred of them.) */
const assert = require('node:assert/strict');
const L = require('./textsize');

/* Runs in the page. The size of every icon below root (and of root itself). */
function measure(sel) {
  const root = document.querySelector(sel); if (!root) throw new Error('nothing at ' + sel);
  const S = window.__more = window.__more || { ids: new WeakMap(), n: 0 };
  const id = e => { if (!S.ids.has(e)) S.ids.set(e, ++S.n); return S.ids.get(e); };
  const name = e => e.localName + (e.id ? '#' + e.id : '') + [...e.classList].map(c => '.' + c).join('');
  const icons = {};
  for (const e of [root, ...root.querySelectorAll('svg')]) {
    if (e.localName !== 'svg' || e.parentElement.closest('svg') || !e.checkVisibility({ visibilityProperty: true })) continue;
    const r = e.getBoundingClientRect(); icons[id(e)] = [name(e) + ' in ' + name(e.parentElement.closest('button,a,[role],div,span,li,p') || e.parentElement), r.width, r.height];
  }
  return { icons };
}

/**
 * L.assertScreen (same options; it leaves the page at the text size it had), and: no icon of another size.
 *   sideways  RegExp[] of scrollers (as "div#ribbon.ribbon") that are meant to scroll sideways
 *   dots      RegExp[] of "shortened" lines of the judge that are right (there is a "…" at 100 % for a longer text)
 *   icons     RegExp[] of pictures that are meant to change
 * Answers what assertScreen answers.
 */
async function judge(page, root, { sideways = [], dots = [], icons = [], ...opts } = {}) {
  const scales = opts.scales || [1.3, 2], ok = (list, s) => list.some(re => re.test(s)), r1 = v => Math.round(v * 10) / 10;
  const meant = l => (/^scrolls sideways: /.test(l) && ok(sideways, l.replace(/^scrolls sideways: /, ''))) || (/^shortened: /.test(l) && ok(dots, l));
  /* The icons are measured where the judge looks at the page: once at 100 % and once at each size (checkScreen asks the page
     with L.survey there). So nothing here changes the phone's setting a second time. `seen` is counted below: should the judge
     ever look in another way, this fails instead of passing blind. */
  const seen = [], watched = Object.create(page);
  watched.evaluate = async (f, ...args) => { if (f === L.survey) seen.push(await page.evaluate(measure, root)); return page.evaluate(f, ...args); };
  let r, failed;
  try { r = await L.assertScreen(watched, root, { ...opts, ignore: [].concat(opts.ignore || [], meant) }); } catch (e) { if (!(e instanceof assert.AssertionError)) throw e; failed = e; }
  assert.equal(seen.length, scales.length + 1, 'the judge looked at the page ' + seen.length + ' times, not at 100 % and at each size');
  const bad = [], base = seen[0];
  scales.forEach((scale, i) => {
    for (const [k, [name, w, h]] of Object.entries(seen[i + 1].icons)) {
      const b = base.icons[k];
      if (b && (Math.abs(b[1] - w) > .5 || Math.abs(b[2] - h) > .5) && !ok(icons, name)) bad.push(`  ${Math.round(scale * 100)} %: icon: ${name} is ${r1(w)} x ${r1(h)} px, ${r1(b[1])} x ${r1(b[2])} at 100 %`);
    }
  });
  if (failed || bad.length) assert.fail((failed ? failed.message + '\n' : `${root}: ${bad.length} problem(s) with large text\n`) + bad.join('\n'));
  return r;
}

module.exports = { judge, measure };
