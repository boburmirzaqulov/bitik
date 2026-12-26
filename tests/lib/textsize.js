'use strict';
/* The phone's font size in the browser tests, and a judge of what a screen does with it. The guide: docs/large-text.md.

     const L = require('../lib/textsize');
     const page = await L.openAt(browser, 'index.html', 2, { lang: 'ru', viewport: { width: 320, height: 640 } });
     await L.setPhone(page, 1.3);                    the user changes the setting and comes back
     await L.assertScreen(page, '#settings');        nothing clipped, overlapping, off the screen or harder to tap at 130 % and 200 %

   The sizes are Android's own (tests/fixtures/font-scale.json, one table per behaviour): android 15 (also 16) unless a
   test asks for 14 or 13 (also 7-12). */
const fs = require('fs');
const path = require('path');
const assert = require('node:assert/strict');
const app = require('./app');
const { chromium } = require('playwright');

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
/** The least a WebView draws letters at, in px (WebSettings.getMinimumFontSize): 9 sp at 85 % are 8 px on the phone, not 7.65. */
const SMALLEST = 8;
/** A browser that lays text out as the phone does, for every test that asks whether a text FITS:
 *  - it has this limit too (app.launch() has not, and lays such a text out at 7.65 px);
 *  - its letters are not hinted. Android never hints; headless Chromium does unless it is told not to, and what it does when
 *    it is not told differs from build to build (the one CI downloads hints fully, the one on a developer's machine may
 *    not): every letter's width moves to whole pixels, a line of 30 letters comes out 3 px shorter or longer, and a hint
 *    that takes 5 lines here takes 4 there (lib/app.js, phoneArgs, has the story). */
const launch = () => chromium.launch({ args: [`--blink-settings=minimumFontSize=${SMALLEST},minimumLogicalFontSize=${SMALLEST}`, '--font-render-hinting=none'] });
const answerFor = (scale, { android, phone } = {}) => ({ scale, phone: phone || scale, px: table(scale, android) });

/** An init script (app.open's `seed`) for a phone set to this font size before the page starts. phone: what the phone says it is
 *  set to, where that is beyond what the app goes along with. */
const seed = (scale, opts) => `(() => { const be = ${bePhone}; let a = ${JSON.stringify(answerFor(scale, opts))}; try { if (sessionStorage.getItem('${KEY}')) a = null; be(['${KEY}', a]); } catch (e) { /* a page of another origin */ } })();`;

/** app.open on a phone with this font size. opts: those of app.open, plus android and phone. */
const openAt = (browser, pageName, scale, opts = {}) => app.open(browser, pageName, { ...opts, seed: seed(scale, opts) + (opts.seed || '') });

/** The phone's font size changes while the page is open: what MainActivity.syncText does. Comes back when the page has
 *  settled: two frames, the end of every CSS transition that is under way then (a length that follows the text may be
 *  animated; a spinner that never ends is an animation, not a transition, and is not waited for), and the fonts.
 *  The fonts: the interface's own (Golos Text, fonts.css) comes in pieces, one for each alphabet and weight, and a piece is
 *  fetched only when a text first needs it. Until it is there the text is drawn in the machine's own font, which has
 *  other widths and line heights on every machine: a test that measures then counts 5 lines here and 4 on CI. */
const setPhone = (page, scale, opts) => setAnswer(page, answerFor(scale, opts));
async function setAnswer(page, answer) {
  await page.evaluate(bePhone, [KEY, answer]);
  await page.evaluate(async () => {
    window.BitikText.refresh();
    const frame = () => new Promise(r => requestAnimationFrame(r));
    await frame(); await frame();
    const moving = document.getAnimations().filter(a => a instanceof CSSTransition && a.playState === 'running');
    if (moving.length) { await Promise.race([Promise.all(moving.map(a => a.finished.catch(() => {}))), new Promise(r => setTimeout(r, 1500))]); await frame(); }
    // twice: laying the page out with a font that has just come can ask for another piece (a bold word in a line that now wraps)
    for (let i = 0; i < 2; i++) { document.body.getBoundingClientRect(); await document.fonts.ready; await frame(); }
  });
}
/** What the page's phone answers now ({ scale, phone, px }), or null: a page that was opened without one. */
const phoneOf = page => page.evaluate(key => JSON.parse(sessionStorage.getItem(key)), KEY);

/* ---------------- the judge ----------------
   Runs in the page. Looks at every text and every control below `root` and lists what is wrong with it, each with a key that names the
   element and the kind: what is as bad at 100 % already is not the font size's doing. */
function survey(sel) {
  const root = document.querySelector(sel); if (!root) throw new Error('nothing at ' + sel);
  if (!root.checkVisibility()) throw new Error(sel + ' is not on the screen');
  const S = window.__survey = window.__survey || { ids: new WeakMap(), n: 0, at: new Map() };
  /* An element has its number for as long as it lives. A part of the page that is drawn again (on 'bitik:text', say) is the same thing in
     new elements: such an element takes the number of the one that was at its place (below the same parent, the n-th of its kind) and has
     left the page. Without this, every control in it would be "gone" and its old damage would count as new. */
  const id = e => {
    if (S.ids.has(e)) return S.ids.get(e);
    const p = e.parentElement, place = p ? id(p) + '/' + e.localName + '/' + [...p.children].filter(x => x.localName === e.localName).indexOf(e) : '';
    const was = S.at.get(place), old = was && was.e.deref(), n = was && !(old && old.isConnected) ? was.n : ++S.n;
    S.ids.set(e, n); S.at.set(place, { n, e: new WeakRef(e) });
    return n;
  };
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
  /* put away: a closed sheet or drawer that a transform has moved off the screen as a whole, and that would be on it without the transform.
     (What the layout itself has pushed off the screen is not put away: that is damage.) */
  const moved = new Map();
  const shift = c => { let x = 0, y = 0; if (c.transform !== 'none') { const m = new DOMMatrixReadOnly(c.transform); x += m.m41; y += m.m42; } if (c.translate && c.translate !== 'none') { const [tx, ty] = c.translate.split(' ').map(parseFloat); x += tx || 0; y += ty || 0; } return { x, y }; };
  const away = e => {
    if (!e || e === document.body) return false;
    if (!moved.has(e)) {
      const c = st(e), d = c.transform !== 'none' || (c.translate && c.translate !== 'none') ? shift(c) : null; let out = false;
      if (d && (d.x || d.y)) { const r = e.getBoundingClientRect(), off = r => r.right <= 0 || r.bottom <= 0 || r.left >= innerWidth || r.top >= innerHeight; out = off(r) && !off({ left: r.left - d.x, right: r.right - d.x, top: r.top - d.y, bottom: r.bottom - d.y }); }
      moved.set(e, out || away(e.parentElement));
    }
    return moved.get(e);
  };
  const shown = e => e.checkVisibility({ visibilityProperty: true }) && !unseen(e) && !away(e);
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
        /* contain:paint cuts at the padding box like overflow:hidden; a clip-path is taken for its element's border box (the usual inset(0), a rounded shape) */
        const paint = /paint|strict|content/.test(c.contain), shape = !paint && c.clipPath !== 'none', cuts = paint || shape, edge = shape ? box(r) : q;
        for (const [k, over] of flat ? [] : [['x', cuts && c.overflowX === 'visible' ? 'clip' : c.overflowX], ['y', cuts && c.overflowY === 'visible' ? 'clip' : c.overflowY]]) if (over !== 'visible') {
          const only = k === 'x' ? { l: edge.l, r: edge.r, t: -1e6, b: 1e6 } : { t: edge.t, b: edge.b, l: -1e6, r: 1e6 };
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
  /* far: by how many px, where it can be said; the same thing twice (two lines of a text) counts with the worse one.
     fresh: counts only where there was none of it at 100 % (a strip that is made to scroll sideways scrolls further with larger text: no damage) */
  const say = (kind, e, what, far = 0, other, fresh = false) => { const key = [kind, id(e), other ? id(other) : ''].join(' '), p = problems.get(key); if (!p || far > p.far) problems.set(key, { line: `${kind}: ${what}`, far, fresh }); };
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

  /* ---- pictures (icons, covers): they do not shrink when the text grows, and no text is written over them ---- */
  const pics = [...root.querySelectorAll('svg,img')].filter(e => !e.parentElement.closest('svg') && shown(e)).map(e => {
    const r = box(e.getBoundingClientRect()), a = around(e, false); return { e, a, box: r, seen: a.all.reduce(cut, r), what: name(e) + ' in ' + name(e.parentElement) };
  });
  const pictures = {}; for (const P of pics) pictures[id(P.e)] = { w: P.box.r - P.box.l, h: P.box.b - P.box.t, what: P.what };          // also one that is squeezed to nothing

  /* ---- what can be moved sideways: a pane that scrolls up and down (overflow-y:auto makes overflow-x auto too) hides what is too wide
     for it behind a sideways scroll, and to the checks above such a text is "in reach". The panes below the root, and those around it. ---- */
  const panes = new Set(root.querySelectorAll('*')); for (let p = root; p && p !== document.documentElement; p = p.parentElement) panes.add(p);
  for (const e of panes) {
    if (e.matches('input,textarea,select') || !shown(e)) continue;
    const c = st(e), far = c.display === 'inline' || !/auto|scroll/.test(c.overflowX) ? 0 : e.scrollWidth - e.clientWidth;
    if (far > EPS) say('scrolls sideways', e, `${name(e)} by ${px(far)}: something in it is wider than it is`, far, null, true);
  }
  { const far = document.scrollingElement.scrollWidth - document.documentElement.clientWidth; if (far > EPS) say('scrolls sideways', document.documentElement, `the page by ${px(far)}`, far, null, true); }

  /* ---- pairs that lie on each other ---- */
  const layer = e => { for (; e && e !== root; e = e.parentElement) if (/absolute|fixed/.test(st(e).position)) return e; return null; };
  const fixed = e => { for (; e; e = e.parentElement) if (st(e).position === 'fixed') return e; return null; };
  /* a button that floats over a list is meant to: the list can be scrolled from under it. So is a toast or a dialog. */
  const floats = (A, B) => fixed(A.e) !== fixed(B.e) || (layer(A.e) !== layer(B.e) && (A.a.y !== B.a.y || A.a.x !== B.a.x));
  const texts = lines.filter(L => !L.gone).map(L => ({ ...L, what: short(L.s) + ' in ' + name(L.e), text: true }));
  const all = [...texts, ...taps.map(T => ({ ...T, what: name(T.e) }))];
  for (let i = 0; i < all.length; i++) for (let j = i + 1; j < all.length; j++) {
    const A = all[i], B = all[j];
    if (A.e === B.e ? !(A.text && B.text) : A.e.contains(B.e) || B.e.contains(A.e)) continue;
    if (meet(A.seen, B.seen) <= (A.e === B.e ? 3 : 1.5) || floats(A, B)) continue;          // the letters of a tight paragraph may just touch
    say('overlap', A.e, `${A.what} and ${B.what} by ${px(meet(A.seen, B.seen))}`, meet(A.seen, B.seen), B.e);
  }
  /* a text on a picture: also the label of a button on that button's own icon. Where a text is meant to lie on a picture (the tag on a
     cover) it does so at 100 % too, so only a pair that did not touch there counts. */
  for (const A of texts) for (const P of pics) {
    if (P.box.r - P.box.l <= 0 || P.box.b - P.box.t <= 0 || P.e.contains(A.e) || meet(A.seen, P.seen) <= 1.5 || floats(A, P)) continue;
    say('overlap', A.e, `${A.what} and the picture ${P.what} by ${px(meet(A.seen, P.seen))}`, meet(A.seen, P.seen), P.e, true);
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
  return { problems: [...problems], look: [...look], sizes, pictures, texts: lines.length, taps: taps.length };
}

/**
 * What is wrong with the part of the page below `root` (a selector) at large text sizes, compared with 100 %.
 * The page stays as it is (menu open, dialog up): only the phone's setting is changed, and set back at the end to what it was
 * (100 % for a page that was opened without a phone).
 *   scales    default [1.3, 2]          android   13 | 14 | 15
 *   ignore    RegExp or function(line): lines that a person has looked at; say why beside it
 *   shot      function(scale) -> file for a picture at that size
 * Answers { 130: { problems: [line], look: [line] }, 200: ... }. A line starts with its kind:
 *   clipped, off the screen, sticks out (of its card, button ...), overlap (two texts, two controls, a text on a picture),
 *   covered (by something painted over it), out of reach, smaller (a control below 48 px that was larger at 100 %),
 *   squeezed (an icon or a picture that is smaller than at 100 %, at a size above 100 %),
 *   scrolls sideways (a pane, or the page, in which something is wider than it now and was not at 100 %),
 *   broken word (that would fit into a line of its own)
 * look: what no program can decide, for a person: "shortened" (ends in "…" now and did not at 100 %: allowed only where there
 * is one at 100 % for a longer text) and "broken" (a word wider than a whole line). `ignore` does not apply to it.
 */
async function checkScreen(page, root, { scales = [1.3, 2], android, ignore = [], shot } = {}) {
  const skip = [].concat(ignore), ignored = l => skip.some(i => i instanceof RegExp ? i.test(l) : i(l));
  const before = await phoneOf(page), out = {}, near = v => Math.round(v * 10) / 10;
  try {
    await setPhone(page, 1, { android });
    const base = await page.evaluate(survey, root);
    if (!base.texts && !base.taps) throw new Error(`${root}: neither a text nor a control in it`);
    const had = new Map(base.problems), seen = new Set(base.look.map(([k]) => k));
    for (const scale of scales) {
      await setPhone(page, scale, { android });
      const now = await page.evaluate(survey, root), problems = now.problems.filter(([k, p]) => !had.has(k) || (!p.fresh && p.far > had.get(k).far + 1.5)).map(([k, p]) => p.line + (had.has(k) ? ` (${near(had.get(k).far)} px at 100 %)` : ''));
      for (const [k, b] of Object.entries(base.sizes)) {
        const s = now.sizes[k]; if (!s) { problems.push(`out of reach: the control ${b.what} is gone`); continue; }
        for (const [d, side] of [['w', 'wide'], ['h', 'high']]) if (s[d] < b[d] - .5 && s[d] < 48) problems.push(`smaller: the control ${s.what} is ${near(s[d])} px ${side}, ${near(b[d])} at 100 %`);
      }
      // below 100 % a picture that follows a text may shrink with it (the file tile); above, none has a reason to
      if (scale > 1) for (const [k, b] of Object.entries(base.pictures)) {
        const s = now.pictures[k]; if (!s) continue;          // not there any more: a part that is left out on purpose when room is short
        for (const [d, side] of [['w', 'wide'], ['h', 'high']]) if (s[d] < b[d] - .5) problems.push(`squeezed: the picture ${s.what} is ${near(s[d])} px ${side}, ${near(b[d])} at 100 %`);
      }
      if (shot) await page.screenshot({ path: shot(scale) });
      out[Math.round(scale * 100)] = { problems: problems.filter(l => !ignored(l)), look: now.look.filter(([k]) => !seen.has(k)).map(([, l]) => l) };
    }
  } finally { await (before ? setAnswer(page, before) : setPhone(page, 1, { android })); }
  return out;
}
/**
 * checkScreen, and a failing test that lists every problem. A text that ends in "…" now and did not at 100 % ("shortened") fails it
 * too: the rule is that there is no new "…". Where a person has decided that this text may be shortened (a file's name), it goes
 * into `ignore` with the reason, like every other line: ignore: [/^shortened: .* in b\.name/]. "broken" stays for a person to look at.
 */
async function assertScreen(page, root, opts = {}) {
  const r = await checkScreen(page, root, opts);
  const skip = [].concat(opts.ignore || []), ignored = l => skip.some(i => i instanceof RegExp ? i.test(l) : i(l));
  const bad = Object.entries(r).flatMap(([percent, { problems, look }]) => [...problems, ...look.filter(l => l.startsWith('shortened: ') && !ignored(l))].map(l => `  ${percent} %: ${l}`));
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

module.exports = { FIXTURE, NEWEST, SMALLEST, launch, table, seed, openAt, setPhone, bePhone, KEY, answerFor, survey, checkScreen, assertScreen, texts };
