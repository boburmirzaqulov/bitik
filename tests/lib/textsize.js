'use strict';
/* The phone's font size in the browser tests, and a judge of what a screen does with it. The guide: docs/large-text.md.

     const L = require('./lib/textsize');
     const page = await L.openAt(browser, 'index.html', 2, { lang: 'ru', viewport: { width: 320, height: 640 } });
     await L.setPhone(page, 1.3);                    the user changes the setting and comes back
     await L.assertScreen(page, '#settings');        nothing clipped, overlapping, off the screen or harder to tap at 130 % and 200 %

   The sizes are Android's own (tests/fixtures/font-scale.json, one table per behaviour): android 15 (also 16) unless a
   test asks for 14 or 13 (also 7-12). */
const fs = require('fs');
const path = require('path');
const assert = require('node:assert/strict');
const app = require('./app');

const FIXTURE = JSON.parse(fs.readFileSync(path.join(__dirname, '..', 'fixtures', 'font-scale.json'), 'utf8'));
const NEWEST = 15;

/** What Android makes of each size at a font size: { '15': 19.5, ... } (sp to CSS px). */
function table(scale, android = NEWEST) {
  const t = FIXTURE.dp[android] && FIXTURE.dp[android][String(scale)];
  if (!t) throw new Error(`no text sizes for ${scale} on Android ${android}: there are ${Object.keys((FIXTURE.dp[android] || {})).join(', ') || 'none'}; add it in tests/lib/font-scale-fixture.js`);
  return Object.fromEntries(FIXTURE.sp.map((n, i) => [n, t[i]]));
}
/** Runs in the page: gives web/textsize.js a phone to ask. Kept for the session, so that the next page has it too. */
function bePhone([key, answer]) {
  if (answer) sessionStorage.setItem(key, JSON.stringify(answer));
  const a = JSON.parse(sessionStorage.getItem(key));
  window.bitikTextSizes = sp => JSON.stringify({ scale: a.scale, phone: a.phone, px: JSON.parse(sp).map(n => a.px[n]) });
}
const KEY = 'test.phoneText';
const answerFor = (scale, { android, phone } = {}) => ({ scale, phone: phone || scale, px: table(scale, android) });

/** An init script (app.open's `seed`) for a phone set to this font size before the page starts. phone: what the phone says it is
 *  set to, where that is beyond what the app goes along with. */
const seed = (scale, opts) => `(() => { const be = ${bePhone}; let a = ${JSON.stringify(answerFor(scale, opts))}; try { if (sessionStorage.getItem('${KEY}')) a = null; be(['${KEY}', a]); } catch (e) { /* a page of another origin */ } })();`;

/** app.open on a phone with this font size. opts: those of app.open, plus android and phone. */
const openAt = (browser, pageName, scale, opts = {}) => app.open(browser, pageName, { ...opts, seed: seed(scale, opts) + (opts.seed || '') });

/** The phone's font size changes while the page is open: what MainActivity.onConfigurationChanged does. */
async function setPhone(page, scale, opts) {
  await page.evaluate(bePhone, [KEY, answerFor(scale, opts)]);
  await page.evaluate(async () => { window.BitikText.refresh(); await new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))); });
}

/* ---------------- the judge ----------------
   Runs in the page. Looks at every text and every control below `root` and lists what is wrong with it, each with a key that names the
   element and the kind: what is as bad at 100 % already is not the font size's doing. */
function survey(sel) {
  const root = document.querySelector(sel); if (!root) throw new Error('nothing at ' + sel);
  if (!root.checkVisibility()) throw new Error(sel + ' is not on the screen');
  const S = window.__survey = window.__survey || { ids: new WeakMap(), n: 0 };
  const id = e => { if (!S.ids.has(e)) S.ids.set(e, ++S.n); return S.ids.get(e); };
  const css = new Map(), st = e => { if (!css.has(e)) css.set(e, getComputedStyle(e)); return css.get(e); };
  const name = e => e.localName + (e.id ? '#' + e.id : '') + [...e.classList].map(c => '.' + c).join('');
  const short = s => { s = s.replace(/\s+/g, ' ').trim(); return '"' + (s.length > 32 ? s.slice(0, 31) + '…' : s) + '"'; };
  const EPS = 1, W = innerWidth, H = innerHeight;
  const box = r => ({ l: r.left, t: r.top, r: r.right, b: r.bottom });
  const cut = (a, b) => ({ l: Math.max(a.l, b.l), t: Math.max(a.t, b.t), r: Math.min(a.r, b.r), b: Math.min(a.b, b.b) });
  const meet = (a, b) => { const c = cut(a, b); return Math.min(c.r - c.l, c.b - c.t); };
  const by = (a, b) => ({ x: Math.max(b.l - a.l, a.r - b.r), y: Math.max(b.t - a.t, a.b - b.b) });          // how far a reaches out of b
  /* hidden for the eye and there for a screen reader (.vh, .sr-only and the like): one pixel, or cut away wholly */
  const unseen = e => { for (; e && e !== document.body; e = e.parentElement) { const c = st(e); if ((c.position === 'absolute' && parseFloat(c.width) <= 1) || c.clipPath === 'inset(50%)' || +c.opacity === 0) return true; } return false; };
  const shown = e => e.checkVisibility({ visibilityProperty: true }) && !unseen(e);
  /* The boxes around e that cut it off, innermost first, for each axis up to the first one that can be scrolled there: what lies outside of that can be reached. */
  function around(e, self) {
    const o = { x: null, y: null, hide: [], all: [], painted: null };
    let pos = '', first = true;
    for (let p = e; p && p !== document.body; p = p.parentElement) {
      const c = st(p);
      if (!first && pos === 'fixed') break;
      if (!first && pos === 'absolute' && c.position === 'static') continue;          // an absolute element is not cut by what is not its frame
      if (!first || self) {
        const r = p.getBoundingClientRect(), q = { l: r.left + p.clientLeft, t: r.top + p.clientTop, r: r.right - (r.width - p.clientLeft - p.clientWidth), b: r.bottom - (r.height - p.clientTop - p.clientHeight) };
        const flat = c.display === 'inline';
        for (const [k, over] of flat ? [] : [['x', c.overflowX], ['y', c.overflowY]]) if (over !== 'visible') {
          const only = k === 'x' ? { l: q.l, r: q.r, t: -1e6, b: 1e6 } : { t: q.t, b: q.b, l: -1e6, r: 1e6 };
          o.all.push(only);
          if (o[k]) continue;
          if (over === 'auto' || over === 'scroll') o[k] = p; else o.hide.push({ e: p, k, box: only, dots: k === 'x' && c.textOverflow === 'ellipsis', clamp: k === 'y' && c.webkitLineClamp !== 'none' });
        }
        if (!o.painted && !o.x && !o.y && (!/^rgba\(.*, 0\)$|^transparent$/.test(c.backgroundColor) || c.backgroundImage !== 'none' || ['Top', 'Right', 'Bottom', 'Left'].every(s => parseFloat(c[`border${s}Width`]) && c[`border${s}Style`] !== 'none'))) o.painted = p;
      }
      pos = c.position; first = false;
    }
    // a page that is itself longer than the screen (licenses.html); sideways no page of the app may move
    if (!o.y && pos !== 'fixed' && st(document.body).overflowY === 'visible' && st(document.documentElement).overflowY === 'visible') o.y = document.documentElement;
    return o;
  }
  const cv = document.createElement('canvas').getContext('2d');
  function ink(s, c) { cv.font = `${c.fontStyle} ${c.fontWeight} ${c.fontSize} ${c.fontFamily}`; cv.letterSpacing = c.letterSpacing === 'normal' ? '0px' : c.letterSpacing; return cv.measureText(c.textTransform === 'uppercase' ? s.toUpperCase() : s); }

  const problems = new Map(), look = new Map();
  /* far: by how many px, where it can be said; the same thing twice (two lines of a text) counts with the worse one */
  const say = (kind, e, what, far = 0, other) => { const key = [kind, id(e), other ? id(other) : ''].join(' '), p = problems.get(key); if (!p || far > p.far) problems.set(key, { line: `${kind}: ${what}`, far }); };
  const px = v => Math.round(v * 10) / 10 + ' px';

  /* ---- texts: the ink of every line ---- */
  const lines = [];
  const w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  for (let t; (t = w.nextNode());) {
    const e = t.parentElement; if (!t.data.trim() || e.closest('script,style,option,svg') || !shown(e)) continue;
    const c = st(e), rg = document.createRange(), ls = [];
    for (let i = 0; i < t.data.length; i++) {
      rg.setStart(t, i); rg.setEnd(t, i + 1);
      const r = [...rg.getClientRects()].find(q => q.width);
      if (!r) { if (ls.length) ls[ls.length - 1].s += t.data[i]; continue; }          // the space at the end of a line has no box
      const L = ls[ls.length - 1];
      if (L && Math.abs(L.t - r.top) < r.height / 2) { L.s += t.data[i]; L.l = Math.min(L.l, r.left); L.r = Math.max(L.r, r.right); } else ls.push({ s: t.data[i], l: r.left, r: r.right, t: r.top, b: r.bottom });
    }
    const a = around(e, true);
    /* a word cut in two by the end of the line: wrong while it would fit into a line of its own */
    for (let i = 1; i < ls.length; i++) {
      const head = /[\p{L}\p{N}]+$/u.exec(ls[i - 1].s), tail = /^[\p{L}\p{N}]+/u.exec(ls[i].s); if (!head || !tail) continue;
      let b = e; while (st(b).display === 'inline') b = b.parentElement;
      const word = head[0] + tail[0], room = b.clientWidth - parseFloat(st(b).paddingLeft) - parseFloat(st(b).paddingRight);
      if (ink(word, c).width <= room) say('broken word', e, `${short(word)} in ${name(e)}`); else look.set('broken ' + id(e), `broken: ${short(word)} in ${name(e)} is wider than its line`);
    }
    for (const L of ls) {
      const m = ink(L.s.trimEnd(), c), base = L.t + (L.b - L.t - m.fontBoundingBoxAscent - m.fontBoundingBoxDescent) / 2 + m.fontBoundingBoxAscent;
      lines.push({ e, a, s: L.s, box: { l: L.l, r: L.l + Math.min(L.r - L.l, m.width), t: base - m.actualBoundingBoxAscent, b: base + m.actualBoundingBoxDescent } });
    }
  }
  /* what a field shows: its text, or the placeholder. A typed text may be longer than its field (it scrolls), a placeholder or a choice may not */
  for (const e of [root, ...root.querySelectorAll('input,textarea,select')]) {
    if (!e.matches('input:not([type=range],[type=checkbox],[type=radio],[type=file]),textarea,select') || !shown(e)) continue;
    const c = st(e), r = e.getBoundingClientRect(), s = e.localName === 'select' ? (e.selectedOptions[0] || {}).text || '' : e.value || e.placeholder; if (!s) continue;
    const m = ink(s, c), n = k => parseFloat(c[k]) || 0, high = m.fontBoundingBoxAscent + m.fontBoundingBoxDescent;
    const q = { l: r.left + n('borderLeftWidth') + n('paddingLeft'), r: r.right - n('borderRightWidth') - n('paddingRight'), t: r.top + n('borderTopWidth') + n('paddingTop'), b: r.bottom - n('borderBottomWidth') - n('paddingBottom') };
    if (high > q.b - q.t + EPS) say('clipped', e, `the text ${short(s)} is ${px(high)} high in a field with ${px(q.b - q.t)}: ${name(e)}`, high - q.b + q.t);
    if ((!e.value || e.localName === 'select') && m.width > q.r - q.l + EPS) { if (c.textOverflow === 'ellipsis') look.set('shortened ' + id(e), `shortened: ${short(s)} in ${name(e)}`); else say('clipped', e, `${short(s)} is ${px(m.width - q.r + q.l)} wider than its field ${name(e)}`, m.width - q.r + q.l); }
    const mid = (q.t + q.b) / 2; if (e.localName !== 'textarea') lines.push({ e, a: around(e, false), s, field: true, box: { l: q.l, r: Math.min(q.r, q.l + m.width), t: mid - high / 2, b: mid + high / 2 } });
  }
  for (const L of lines) {
    const { e, a } = L, what = `${short(L.s)} in ${name(e)}`; let gone = false, left = L.box;          // left: what the boxes further in have not cut off yet
    for (const h of a.hide) {
      if (left.r <= left.l || left.b <= left.t) break;
      const far = by(left, h.box)[h.k]; left = cut(left, h.box); if (far <= EPS) continue;
      if (h.dots || h.clamp || (h.k === 'x' && a.hide.some(o => o.clamp))) look.set('shortened ' + id(e), 'shortened: ' + what); else say('clipped', e, `${what} is cut off by ${px(far)} (${h.k === 'x' ? 'sideways' : 'above or below'}) at ${name(h.e)}`, far);
      gone = true;
    }
    L.seen = a.all.reduce(cut, L.box); L.gone = L.seen.r - L.seen.l < EPS || L.seen.b - L.seen.t < EPS;
    if (gone) continue;
    const out = by(L.box, { l: 0, t: 0, r: W, b: H });
    if ((!a.x && out.x > EPS) || (!a.y && out.y > EPS)) say('off the screen', e, `${what} by ${px(Math.max(a.x ? 0 : out.x, a.y ? 0 : out.y))}`, Math.max(a.x ? 0 : out.x, a.y ? 0 : out.y));
    const p = a.painted, far = p && by(L.box, box(p.getBoundingClientRect()));
    if (p && Math.max(far.x, far.y) > EPS) say('sticks out', e, `${what} by ${px(Math.max(far.x, far.y))} of ${name(p)}`, Math.max(far.x, far.y));
  }

  /* ---- controls: where they are, how large, and whether a finger finds them ---- */
  const TAP = 'button,a[href],input,select,textarea,summary,label:has(input),[role=button],[role=switch],[role=menuitemradio],[tabindex="0"],[draggable=true]';
  const taps = [root, ...root.querySelectorAll('*')].filter(e => e.matches(TAP) && e.type !== 'file' && shown(e) && st(e).pointerEvents !== 'none').map(e => {
    const r = box(e.getBoundingClientRect()), a = around(e, false); return { e, a, box: r, seen: a.all.reduce(cut, r) };
  });
  const sizes = {};
  for (const T of taps) {
    const { e, a } = T, what = `${name(e)} ${short(e.getAttribute('aria-label') || e.textContent || '')}`; sizes[id(e)] = { w: T.box.r - T.box.l, h: T.box.b - T.box.t, what };
    for (const h of a.hide) { const far = by(T.box, h.box)[h.k]; if (far > EPS && far > .1 * Math.min(sizes[id(e)].w, sizes[id(e)].h)) say('clipped', e, `the control ${what} by ${px(far)} at ${name(h.e)}`, far); }
    const out = by(T.box, { l: 0, t: 0, r: W, b: H });
    if ((!a.x && out.x > EPS) || (!a.y && out.y > EPS)) say('off the screen', e, `the control ${what} by ${px(Math.max(a.x ? 0 : out.x, a.y ? 0 : out.y))}`, Math.max(a.x ? 0 : out.x, a.y ? 0 : out.y));
    const p = a.painted, far = p && by(T.box, box(p.getBoundingClientRect()));
    if (p && p !== e && Math.max(far.x, far.y) > EPS) say('sticks out', e, `the control ${what} by ${px(Math.max(far.x, far.y))} of ${name(p)}`, Math.max(far.x, far.y));
  }

  /* ---- pairs that lie on each other ---- */
  const layer = e => { for (; e && e !== root; e = e.parentElement) if (/absolute|fixed/.test(st(e).position)) return e; return null; };
  const fixed = e => { for (; e; e = e.parentElement) if (st(e).position === 'fixed') return e; return null; };
  /* a button that floats over a list is meant to: the list can be scrolled from under it. So is a toast or a dialog. */
  const floats = (A, B) => fixed(A.e) !== fixed(B.e) || (layer(A.e) !== layer(B.e) && (A.a.y !== B.a.y || A.a.x !== B.a.x));
  const all = [...lines.filter(L => !L.gone).map(L => ({ ...L, what: short(L.s) + ' in ' + name(L.e), text: true })), ...taps.map(T => ({ ...T, what: name(T.e) }))];
  for (let i = 0; i < all.length; i++) for (let j = i + 1; j < all.length; j++) {
    const A = all[i], B = all[j];
    if (A.e === B.e ? !(A.text && B.text) : A.e.contains(B.e) || B.e.contains(A.e)) continue;
    if (meet(A.seen, B.seen) <= (A.e === B.e ? 3 : 1.5) || floats(A, B)) continue;          // the letters of a tight paragraph may just touch
    say('overlap', A.e, `${A.what} and ${B.what} by ${px(meet(A.seen, B.seen))}`, meet(A.seen, B.seen), B.e);
  }

  /* ---- the finger and the eye, last: they scroll ---- */
  for (const L of lines) L.at = L.e.getBoundingClientRect();
  const was = []; for (const e of document.querySelectorAll('*')) if (e.scrollTop || e.scrollLeft) was.push([e, e.scrollTop, e.scrollLeft]);
  for (const T of taps) {
    const { e, a } = T;
    if (a.x || a.y) e.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' });
    const r = cut(a.x || a.y ? around(e, false).all.reduce(cut, box(e.getBoundingClientRect())) : T.seen, { l: 0, t: 0, r: W, b: H });
    const hit = r.r > r.l && r.b > r.t ? document.elementFromPoint((r.l + r.r) / 2, (r.t + r.b) / 2) : null;
    if (!hit || !(e.contains(hit) || hit.contains(e))) say('out of reach', e, `the control ${sizes[id(e)].what}${hit ? ' lies under ' + name(hit) : ' has no place on the screen'}`);
  }
  /* a text under something painted over it. (Something that lets touches through is not found this way: the pairs above are.) */
  const over = L => { const r = L.e.getBoundingClientRect(), dx = r.left - L.at.left, dy = r.top - L.at.top, q = L.seen, y = (q.t + q.b) / 2 + dy;
    for (const x of q.r - q.l < 5 ? [] : [q.l + 2, (q.l + q.r) / 2, q.r - 2]) { const h = document.elementFromPoint(x + dx, y); if (h && !L.e.contains(h) && !h.contains(L.e)) return h; } return null; };
  for (const L of lines) {
    if (L.gone || L.field || st(L.e).pointerEvents === 'none') continue;
    if (L.a.x || L.a.y) L.e.scrollIntoView({ block: 'center', inline: 'nearest', behavior: 'instant' });
    const h = over(L); if (h && !(root.contains(h) && floats({ e: L.e, a: L.a }, { e: h, a: around(h, false) }))) say('covered', L.e, `${short(L.s)} in ${name(L.e)} lies under ${name(h)}`);
  }
  for (const e of document.querySelectorAll('*')) if (e.scrollTop || e.scrollLeft) { const w = was.find(x => x[0] === e); if (!w) { e.scrollTop = 0; e.scrollLeft = 0; } }
  for (const [e, t, l] of was) { e.scrollTop = t; e.scrollLeft = l; }
  return { problems: [...problems], look: [...look], sizes, texts: lines.length, taps: taps.length };
}

/**
 * What is wrong with the part of the page below `root` (a selector) at large text sizes, compared with 100 %.
 * The page stays as it is (menu open, dialog up): only the phone's setting is changed, and set back to 100 % at the end.
 *   scales    default [1.3, 2]          android   13 | 14 | 15
 *   ignore    RegExp or function(line): lines that a person has looked at; say why beside it
 *   shot      function(scale) -> file for a picture at that size
 * Answers { 130: { problems: [line], look: [line] }, 200: ... }. A line starts with its kind:
 *   clipped, off the screen, sticks out (of its card, button ...), overlap, covered (by something painted over it),
 *   out of reach, smaller (a control below 48 px that was larger at 100 %), broken word (that would fit into a line of its own)
 * look: what no program can decide, for a person: "shortened" (ends in "…" now and did not at 100 %: allowed only where there
 * is one at 100 % for a longer text) and "broken" (a word wider than a whole line).
 */
async function checkScreen(page, root, { scales = [1.3, 2], android, ignore = [], shot } = {}) {
  const skip = [].concat(ignore), ignored = l => skip.some(i => i instanceof RegExp ? i.test(l) : i(l));
  await setPhone(page, 1, { android });
  const base = await page.evaluate(survey, root), out = {};
  if (!base.texts && !base.taps) throw new Error(`${root}: neither a text nor a control in it`);
  const had = new Map(base.problems), seen = new Set(base.look.map(([k]) => k));
  try {
    for (const scale of scales) {
      await setPhone(page, scale, { android });
      const now = await page.evaluate(survey, root), problems = now.problems.filter(([k, p]) => !had.has(k) || p.far > had.get(k).far + 1.5).map(([k, p]) => p.line + (had.has(k) ? ` (${Math.round(had.get(k).far * 10) / 10} px at 100 %)` : ''));
      for (const [k, b] of Object.entries(base.sizes)) {
        const s = now.sizes[k]; if (!s) { problems.push(`out of reach: the control ${b.what} is gone`); continue; }
        for (const [d, side] of [['w', 'wide'], ['h', 'high']]) if (s[d] < b[d] - .5 && s[d] < 48) problems.push(`smaller: the control ${s.what} is ${Math.round(s[d] * 10) / 10} px ${side}, ${Math.round(b[d] * 10) / 10} at 100 %`);
      }
      if (shot) await page.screenshot({ path: shot(scale) });
      out[Math.round(scale * 100)] = { problems: problems.filter(l => !ignored(l)), look: now.look.filter(([k]) => !seen.has(k)).map(([, l]) => l) };
    }
  } finally { await setPhone(page, 1, { android }); }
  return out;
}
/** checkScreen, and a failing test that lists every problem. */
async function assertScreen(page, root, opts) {
  const r = await checkScreen(page, root, opts);
  const bad = Object.entries(r).flatMap(([percent, { problems }]) => problems.map(l => `  ${percent} %: ${l}`));
  assert.ok(!bad.length, `${root}: ${bad.length} problem(s) with large text\n${bad.join('\n')}`);
  return r;
}

/** Every text on the page as { s, size, doc, where }: its font size as laid out (computed px, without the zoom of a document), and whether
 *  it belongs to a document's content. The one place that says what "the document" is on the web side. */
const texts = page => page.evaluate(() => {
  const DOC = '.docxhost,.pptxhost,.paper,.slides,.pdfpage,table.grid,.code,.doc,.pmark,iframe', out = [];
  const w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
  for (let t; (t = w.nextNode());) {
    const e = t.parentElement; if (!t.data.trim() || e.closest('script,style,noscript,title')) continue;
    const c = getComputedStyle(e);
    out.push({ s: t.data.trim().slice(0, 40), size: parseFloat(c.fontSize), line: c.lineHeight === 'normal' ? null : parseFloat(c.lineHeight), doc: !!e.closest(DOC), where: e.localName + (e.id ? '#' + e.id : '') + [...e.classList].map(x => '.' + x).join('') });
  }
  for (const e of document.querySelectorAll('input,select,textarea,button')) out.push({ s: '<' + e.localName + '>', size: parseFloat(getComputedStyle(e).fontSize), line: null, doc: !!e.closest(DOC), where: e.localName + (e.id ? '#' + e.id : '') + [...e.classList].map(x => '.' + x).join('') });
  return out;
});

module.exports = { FIXTURE, NEWEST, table, seed, openAt, setPhone, bePhone, KEY, answerFor, survey, checkScreen, assertScreen, texts };
