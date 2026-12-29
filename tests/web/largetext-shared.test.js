'use strict';
/* Large text in the pieces that every screen of the page shares (docs/large-text.md, "Layout rules"): the dialog (the one that asks for a name; the
   plain one with its column of buttons), the toast (plain, long, with an action), the buttons. (The home page, its lists and Settings are native: the
   layout tests of the gallery and tests/parity.)
   Every state is opened on one page, over a document, and judged by tests/lib/textsize.js at 85, 130 and 200 % on a phone of 320 and of 360 dp, in
   the five languages, light and dark, and with the sizes of Android 13 (where 200 % is twice everything). What the judge
   cannot see is asserted here, rule by rule: `rules()` below. Where a rule only shows in some of these (two buttons stand one under the
   other only when they have no room), the last test checks that both forms were met, so that none of them passes unseen.
   After them: what must NOT change at 100 % (the buttons' CSS is the old text; no new max() outside a gate) and the old
   fault of the normal size that is mended on purpose (a toast with a name without spaces).
   LT_SHOTS=<folder> writes a picture of every state at every size, 100 % too (to lay over those of another build: BITIK_ASSETS). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');
const app = require('../lib/app');
const L = require('../lib/textsize');

let browser;
before(async () => { app.requireBuild(); browser = await L.launch(); });
after(async () => { await browser.close(); });
const T = { timeout: 600000 };
const LANGS = ['uz', 'uzc', 'kaa', 'ru', 'en'];
const SHOTS = process.env.LT_SHOTS;
if (SHOTS) fs.mkdirSync(SHOTS, { recursive: true });

/* ---------------- the phone: two documents, one of them a favourite with a long name ---------------- */

const URI = 'content://com.android.providers.downloads.documents/document/', LONG = 'Ijara shartnomasi 2026-yil yanvar oyi uçun yakuniy nusxa.docx';
const FAVS = JSON.stringify([{ id: 'f1', uri: URI + 'fav', src: URI + 'fav', name: LONG, size: 5, t: 1766500000000 }]);
const BRIDGE = `window.BitikAndroid = new Proxy({}, { get: (t, k) => typeof k !== 'string' || k === 'storeOpen' ? undefined : () => {} }); localStorage.setItem('bitik.fav.v1', ${JSON.stringify(FAVS)});`;
/** Opens the favourite ('fav') or the other document ('new') as the phone hands one over, with the favourites as they were at the start. */
async function doc(page, which) {
  await page.evaluate(([favs, f]) => { localStorage.setItem('bitik.fav.v1', favs); window.dispatchEvent(new StorageEvent('storage', { key: 'bitik.fav.v1', newValue: favs })); window.bitikIncoming(JSON.stringify(f)); },
    [FAVS, { url: 'data:text/plain,salom', name: which === 'fav' ? LONG : 'Buyruq.txt', mime: 'text/plain', size: 5, uri: URI + which, token: '0123456789abcdef' }]);
  await page.waitForFunction(n => { const v = document.querySelector('#vbody'); return document.querySelector('#vName').textContent.startsWith(n) && v.firstChild && !v.querySelector('.loading'); }, which === 'fav' ? 'Ijara' : 'Buyruq');
}
const menu = async (page, row) => { await page.click('#moreBtn'); await page.click(`.vs-row[data-row="${row}"]`); await page.waitForSelector('.vsheet', { state: 'detached' }); };          // it slides out

/* ---------------- the states ----------------
   [name, enter(page) -> what to judge (a selector), leave(page), each(page): after every change of the size, before it is measured].
   Each starts from the home page with the full lists and nothing open. */
/** A weight or an alphabet that is used for the first time is asked for when its letters are laid out, and until it is there they are drawn with
 *  another font, a tenth of a pixel wider or narrower: wait for it, or 100 % is measured with one font and 200 % with the other. */
const settled = page => page.evaluate(async () => { for (let i = 0; i < 2; i++) { document.body.getBoundingClientRect(); await document.fonts.ready; await new Promise(r => requestAnimationFrame(r)); } });
const gone = (page, sel) => page.waitForSelector(sel, { state: 'detached' });
const escape = sel => async page => { await page.keyboard.press('Escape'); await gone(page, sel); };
/** The next toast stays on the screen: the page hides one after three to five seconds, which is less than a slow machine needs to look at it,
 *  and on a loaded one even less than it needs to come back from the tap that showed it. So the page's one toast is there before
 *  that tap, as the page makes it, and can be shown but not hidden. */
const armToast = page => page.evaluate(() => {
  for (const t of document.querySelectorAll('.toast')) t.remove();
  const t = document.createElement('div'); t.className = 'toast'; t.setAttribute('role', 'status'); t.setAttribute('hidden', '');
  Object.defineProperty(t, 'hidden', { get() { return this.hasAttribute('hidden'); }, set(v) { if (!v) this.removeAttribute('hidden'); } });
  document.body.appendChild(t);
});
const toastShown = page => page.waitForSelector('.toast:not([hidden])');
/** A toast with this text, as the page's toast() shows one (the function itself is not to be had from outside the page's script). */
const sayToast = async (page, text) => { await armToast(page); await page.evaluate(t => { const e = document.querySelector('.toast'); e.textContent = t; e.hidden = false; }, text); await toastShown(page); await settled(page); };
const dropToast = page => page.evaluate(() => { for (const t of document.querySelectorAll('.toast')) t.remove(); });
async function naming(page, how) { await doc(page, how === 'add' ? 'new' : 'fav'); await menu(page, how === 'add' ? 'fav' : 'name'); await page.waitForSelector('.vdlg #fnIn'); }
const says = key => async page => { await sayToast(page, await page.evaluate(k => window.I18N.T(k), key)); return '.toast'; };
const STATES = [
  ['name-add', async page => { await naming(page, 'add'); return '.vdlg'; }, escape('.vdlg')],
  ['name-rename', async page => { await naming(page, 'rename'); return '.vdlg'; }, escape('.vdlg')],          // the field has the focus, a long name is selected in it
  ['name-empty', async page => { await naming(page, 'rename'); await page.click('.vdlg .vd-clr'); return '.vdlg'; }, escape('.vdlg')],          // the placeholder: the file's own long name
  /* the plain dialog with its column of buttons, as the page's dialog() builds it, with the longest texts it is given today */
  ['dialog', async page => { await page.evaluate(() => { const T = window.I18N.T; document.body.insertAdjacentHTML('beforeend', `<div class="dlg-back" id="plainDlg"><div class="dlg" role="dialog"><p>${T('Jadvaldagi özgarişlar saqlanmagan.')}</p><div class="acts">`
    + `<button class="btn primary">${T('Saqlaş')}</button><button class="btn">${T('Saqlamasdan tugatiş')}</button><button class="btn">${T('Bekor qiliş')}</button></div></div></div>`); }); return '#plainDlg .dlg'; },
    page => page.evaluate(() => document.querySelector('#plainDlg').remove())],
  ['toast', says('Tanlanganlarga qöşib bölmadi.'), dropToast],
  ['toast-long', says('Fayl juda katta: uni arxiv içida oçib bölmaydi. Arxivni boşqa ilovada oçing.'), dropToast],          // the longest text that a toast of this width gets
  ['toast-action', async page => { await doc(page, 'fav'); await armToast(page); await menu(page, 'fav'); await page.waitForSelector('.toast:not([hidden]) .tact'); return '.toast'; }, async page => { await page.click('.toast .tact'); await dropToast(page); }],
];

/* ---------------- what the judge cannot see ----------------
   Runs in the page, at whatever size it has now: every piece that is there, as numbers. The rules are applied to them in Node. */
function measure(rootSel) {
  const r = e => { const b = e.getBoundingClientRect(); return { l: b.left, t: b.top, r: b.right, b: b.bottom, w: b.width, h: b.height }; };
  const name = e => e.localName + (e.id ? '#' + e.id : '') + [...e.classList].map(c => '.' + c).join('');
  const cv = document.createElement('canvas').getContext('2d');
  const wide = (e, s) => { const c = getComputedStyle(e); cv.font = `${c.fontStyle} ${c.fontWeight} ${c.fontSize} ${c.fontFamily}`; cv.letterSpacing = c.letterSpacing === 'normal' ? '0px' : c.letterSpacing; return cv.measureText(s).width; };
  const longest = e => Math.max(...e.textContent.trim().split(/\s+/).map(w => wide(e, w)));
  /* the lines of a text, and whether one of its words is cut in two by the end of a line */
  const lines = e => { const rg = document.createRange(), tops = new Set(), w = document.createTreeWalker(e, NodeFilter.SHOW_TEXT); for (let t; (t = w.nextNode());) { rg.selectNodeContents(t); for (const q of rg.getClientRects()) tops.add(Math.round(q.top)); } return tops.size; };
  const all = s => [...document.querySelectorAll(s)].filter(e => e.checkVisibility());
  const one = s => all(s)[0] || null;
  const inner = e => { const c = getComputedStyle(e), b = e.getBoundingClientRect(); return { l: b.left + parseFloat(c.paddingLeft) + parseFloat(c.borderLeftWidth), r: b.right - parseFloat(c.paddingRight) - parseFloat(c.borderRightWidth) }; };
  const o = { W: innerWidth, H: innerHeight, larger: document.documentElement.dataset.text === 'larger' };
  /* What the judge of tests/lib/textsize.js does not see (its review, and its own list of what it is blind to), for everything under the root:
     wide   what is wider than its box, for the root and every box in it that scrolls (a pane with overflow-y:auto scrolls sideways too, and the
            judge then takes what is outside for reachable)
     dots   every text that ends in "…" now, by its own mechanism (one line with text-overflow, or a clamp of lines)
     icons  the size of every drawing: none may be squeezed by the text beside it
     onIcon a text that lies on the drawing beside it in the same control */
  const root = document.querySelector(rootSel), under = [root, ...root.querySelectorAll('*')].filter(e => e.checkVisibility({ visibilityProperty: true }));
  const st = e => getComputedStyle(e);
  o.wide = under.filter(e => e === root || (/auto|scroll/.test(st(e).overflowX + st(e).overflowY) && !e.matches('input,textarea'))).map(e => [name(e), e.scrollWidth - e.clientWidth]);
  o.dots = under.filter(e => {
    const c = st(e);
    if (e.localName === 'input') return c.textOverflow === 'ellipsis' && (e.value ? e !== document.activeElement && e.scrollWidth > e.clientWidth + .5 : wide(e, e.placeholder) > e.clientWidth - parseFloat(c.paddingLeft) - parseFloat(c.paddingRight) + .5);
    if (![...e.childNodes].some(n => n.nodeType === 3 && n.data.trim())) return false;
    return (c.textOverflow === 'ellipsis' && c.overflowX !== 'visible' && e.scrollWidth > e.clientWidth + .5) || (c.webkitLineClamp !== 'none' && e.scrollHeight > e.clientHeight + 1);
  }).map(e => (e.parentElement.id && !e.id ? name(e.parentElement) + ' ' : '') + name(e));
  const icons = under.filter(e => e.localName === 'svg');
  o.icons = icons.map(e => { const b = e.getBoundingClientRect(); return [name(e.parentElement), Math.round(b.width * 10) / 10, Math.round(b.height * 10) / 10]; });
  o.onIcon = [];
  for (const i of icons) {
    const box = i.closest('button,label,a,h1,h2,p,.toast') || i.parentElement, b = i.getBoundingClientRect(), rg = document.createRange(), w = document.createTreeWalker(box, NodeFilter.SHOW_TEXT);
    for (let t; (t = w.nextNode());) {
      if (!t.data.trim() || !t.parentElement.checkVisibility()) continue;
      let l = -1e6, rt = 1e6; for (let p = t.parentElement; p && p !== box.parentElement; p = p.parentElement) if (st(p).overflowX !== 'visible') { const c = p.getBoundingClientRect(); l = Math.max(l, c.left); rt = Math.min(rt, c.right); }          // what is cut off is not drawn
      rg.selectNodeContents(t);
      for (const q of rg.getClientRects()) if (Math.min(q.right, b.right, rt) - Math.max(q.left, b.left, l) > 1 && Math.min(q.bottom, b.bottom) - Math.max(q.top, b.top) > 1) { o.onIcon.push(`"${t.data.trim().slice(0, 24)}" in ${name(box)}`); break; }
    }
  }
  const acts = one('.vd-acts');
  if (acts && acts.children.length === 2) o.buttons = { inner: inner(acts), a: r(acts.children[0]), b: r(acts.children[1]), lines: [...acts.children].map(lines), words: [...acts.children].map(b => b.textContent.trim().split(/\s+/).length) };
  const dlg = one('.dlg');
  if (dlg) o.dialog = { box: r(dlg), scrolls: dlg.scrollHeight > dlg.clientHeight + 1, pad: parseFloat(getComputedStyle(dlg.parentNode).paddingLeft), clear: one('.vd-clr') && r(one('.vd-clr')), input: one('.vd-in input') && { ...r(one('.vd-in input')), min: getComputedStyle(one('.vd-in input')).minHeight } };
  const toast = one('.toast');
  if (toast) { const rg = document.createRange(); rg.selectNodeContents(toast); const ink = [...rg.getClientRects()].filter(q => q.width);
    o.toast = { box: r(toast), action: toast.querySelector('.tact') && r(toast.querySelector('.tact')), lines: lines(toast), ink: { l: Math.min(...ink.map(q => q.left)), r: Math.max(...ink.map(q => q.right)) }, natural: wide(toast, toast.firstChild.data), word: Math.max(...toast.firstChild.data.trim().split(/\s+/).map(w => wide(toast, w))) }; }
  return o;
}

const near = (a, b, by = .75) => Math.abs(a - b) <= by;
const seen = {};          // which form of a rule was met, over the whole file
const met = k => { seen[k] = (seen[k] || 0) + 1; };
/** The layout rules, for one state at one size. at100: the same state measured at 100 %. */
function rules(m, at100, where) {
  const bad = [], say = s => bad.push(`${where}: ${s}`), larger = m.larger;
  /* nothing is wider than its box that was not at the normal size (nothing can be scrolled sideways to) */
  m.wide.forEach(([what, by], i) => { const was = at100.wide[i] && at100.wide[i][0] === what ? at100.wide[i][1] : 0; if (by > 1 && by > was + 1) say(`${what} holds something ${by} px wider than itself (${was} at 100 %)`); });
  /* "…": only where a longer text has one at the normal size too (DOTS) */
  for (const d of m.dots) if (!at100.dots.includes(d)) {
    if (!DOTS.test(d)) say(`${d} ends in "…" now and did not at 100 %`);
  }
  /* icons do not grow, and text does not squeeze them or lie on them */
  if (m.icons.length !== at100.icons.length) say(`${m.icons.length} drawings, ${at100.icons.length} at 100 %`);
  else m.icons.forEach(([what, w, h], i) => { const [, w0, h0] = at100.icons[i]; if (!near(w, w0, .15) || !near(h, h0, .15)) say(`a drawing in ${what} is ${w} × ${h}, ${w0} × ${h0} at 100 %`); });
  for (const t of m.onIcon) if (!at100.onIcon.includes(t)) say(`the text ${t} lies on the drawing beside it`);
  /* dialog buttons: side by side while they fit; else the second under the first, both at the right edge, as wide as their words, equally high, 8 apart */
  if (m.buttons) {
    const { a, b, inner } = m.buttons, room = inner.r - inner.l, under = b.t >= a.b - .5;
    if (!larger && under) say('the two buttons of a dialog are one under the other at the normal size');
    if (!near(b.r, inner.r, .1)) say(`the second button ends at ${b.r}, the dialog's content at ${inner.r}`);
    if (!near(a.h, b.h, .1)) say(`the buttons are ${a.h} and ${b.h} high`);
    if (a.h < 44 - .1 || a.w < 88 - .1 || b.w < 88 - .1) say(`a button is ${a.w} × ${a.h}: less than 88 × 44`);
    if (under) {
      met('dialog: buttons one under the other');
      if (!near(a.r, inner.r, .1)) say(`the first button ends at ${a.r}, the dialog's content at ${inner.r}`);
      if (!near(b.t - a.b, 8, .1)) say(`the buttons are ${b.t - a.b} apart, not 8`);
      if (a.w + b.w + 8 <= room - .5) say(`the buttons are one under the other though both (${a.w} + ${b.w}) fit into ${room}`);
      if (a.w > room + .1 || b.w > room + .1) say(`a button (${a.w}, ${b.w}) is wider than the dialog's content (${room})`);
    } else {
      if (larger) met('dialog: buttons side by side');
      /* with larger text they are not squeezed as at the normal size: whoever has no room goes under the other */
      if (larger && m.buttons.lines.some((n, i) => n > 1 && m.buttons.words[i] > 1)) say(`side by side, the buttons' words are wrapped (${m.buttons.lines} lines)`);
      if (!near(b.l - a.r, 8, .1)) say(`the buttons are ${b.l - a.r} apart, not 8`);
      if (a.l < inner.l - .1) say(`the first button starts at ${a.l}, before the dialog's content (${inner.l})`);
    }
  }
  /* dialogs: on the screen with the scrim's padding around them, scrolling inside when they are too high */
  if (m.dialog) {
    const d = m.dialog, b = d.box;
    if (larger && (b.l < d.pad - .1 || b.r > m.W - d.pad + .1 || b.t < d.pad - .1 || b.b > m.H - d.pad + .1)) say(`the dialog reaches from ${b.l}, ${b.t} to ${b.r}, ${b.b} on a screen of ${m.W} × ${m.H} (${d.pad} around it)`);
    if (d.scrolls) met('dialog: scrolls inside');
    if (d.input && (d.input.min !== '48px' || d.input.h < 48 - .1)) say(`the name field is ${d.input.h} high, at least ${d.input.min}`);
    if (d.clear && d.input && (!near((d.clear.t + d.clear.b) / 2, (d.input.t + d.input.b) / 2, .1) || d.clear.h < 44 - .1)) say(`the button in the field (${d.clear.h} high) is not in its middle`);
  }
  /* toast: on the screen, 16 from its edges at least, the action inside it */
  if (m.toast) {
    const b = m.toast.box, a = m.toast.action;
    if (b.l < 16 - .1 || b.r > m.W - 16 + .1 || b.t < 0) say(`the toast reaches from ${b.l} to ${b.r} of ${m.W}, from ${b.t} down`);
    if (!near((b.l + b.r) / 2, m.W / 2, .6)) say('the toast is not in the middle');
    if (a && (a.l < b.l || a.r > b.r + .1 || a.t < b.t || a.b > b.b)) say('the action leaves the toast');
    /* its words stay inside its paddings (a name without spaces is broken), and with larger text it has the whole screen less 16 on each
       side to wrap in: a toast of several lines is that wide. (At 100 % and below it has half of the screen, as ever.) */
    const t = m.toast;
    if (t.ink.l < b.l + 16 - .6 || t.ink.r > b.r - 16 + .6) say(`the toast's words reach from ${t.ink.l} to ${t.ink.r}, the room in it from ${b.l + 16} to ${b.r - 16}`);
    if (larger && t.lines > 1) { if (near(b.w, m.W - 32, .1)) met('toast: as wide as the screen'); else say(`the toast has ${t.lines} lines and is ${b.w} wide, not the screen less 32 (${m.W - 32})`); }
    if (!a) {          // as wide as its words in one line; no wider than the screen less 32 (larger text), or than half of the screen unless one word is (else)
      const want = larger ? Math.min(t.natural + 32, m.W - 32) : Math.min(m.W - 32, t.natural + 32, Math.max(t.word + 32, m.W / 2));
      if (!near(b.w, want, 1)) say(`the toast is ${b.w} wide, not ${want}`);
      if (larger && t.lines === 1) met('toast: one line');
    }
  }
  return bad;
}

/* Where a text may end in "…" with larger text although it does not at the normal size: a name in its field, and the field's placeholder, the file's own name:
   a longer one does so at the normal size too. */
const DOTS = /^(input#fnIn|h2|input)$/;          // the last two: the title and the field of the test with other content
/* What the judge leaves to a person ("look"), looked at once and written down: a line that is not here fails the test. The name field's placeholder ends in "…" at the
   normal size too when it is long; a word is broken because it is wider than its whole line: wherever words wrap. */
const looked = line => /^broken: /.test(line) || /^shortened: .* in input#fnIn$/.test(line);

/** Every state, judged and measured, on a phone as given. Collects everything and fails once, with the whole list. */
async function run(page, { lang, width, height = 640, theme = 'light', android, scales = [.85, 1.3, 2], states = STATES.map(s => s[0]) }) {
  const bad = [], tag = [lang, height === 640 ? width : width + 'x' + height, theme, android && 'android' + android].filter(Boolean).join('-');
  await page.setViewportSize({ width, height });
  await page.emulateMedia({ colorScheme: theme });
  if (await page.evaluate(() => window.I18N.lang) !== lang) { await page.evaluate(l => window.I18N.setLang(l), lang); await page.waitForFunction(l => window.I18N.lang === l && document.documentElement.lang, lang); await settled(page); }          // the page is drawn again before setLang comes back; its letters may need another piece of the font
  for (const [name, enter, leave] of STATES.filter(s => states.includes(s[0]))) {
    const where = `${name} ${tag}`, root = await enter(page);
    await settled(page);
    if (SHOTS) await page.screenshot({ path: path.join(SHOTS, `${name}-${tag}-100.png`) });
    const r = await L.checkScreen(page, root, { scales, android, shot: SHOTS && (s => path.join(SHOTS, `${name}-${tag}-${Math.round(s * 100)}.png`)) });
    for (const [percent, v] of Object.entries(r)) for (const l of v.problems) bad.push(`${where} ${percent} %: ${l}`);
    const at100 = await page.evaluate(measure, root);
    bad.push(...rules(at100, at100, `${where} 100 %`));
    for (const s of scales) {
      await L.setPhone(page, s, { android });
      const m = await page.evaluate(measure, root), percent = Math.round(s * 100);
      bad.push(...rules(m, at100, `${where} ${percent} %`));
      for (const l of r[percent].look) if (!looked(l)) bad.push(`${where} ${percent} %: nobody has looked at this: ${l}`);
    }
    await L.setPhone(page, 1, { android });
    if (leave) await leave(page);
  }
  assert.deepEqual(page.errors, [], tag);
  return bad;
}
const open = (opts = {}) => L.openAt(browser, 'index.html', 1, { viewport: { width: 320, height: 640 }, seed: BRIDGE, ...opts }).then(async page => { await doc(page, 'fav'); return page; });
const none = (bad, what) => assert.ok(!bad.length, `${what}: ${bad.length} problem(s)\n  ${bad.join('\n  ')}`);

for (const lang of LANGS) test(`dialogs and toasts at 85, 130 and 200 %, 320 and 360 dp: ${lang}`, T, async () => {
  const page = await open({ lang }), bad = [];
  for (const width of [320, 360]) bad.push(...await run(page, { lang, width }));
  await page.context().close();
  none(bad, lang);
});

test('the same in the dark theme, and with the sizes of Android 13, where 200 % is twice everything', T, async () => {
  const page = await open(), bad = [];
  for (const width of [320, 360]) bad.push(...await run(page, { lang: 'uz', width, theme: 'dark', scales: [1.3, 2] }));
  for (const lang of ['uz', 'ru']) for (const width of [320, 360]) bad.push(...await run(page, { lang, width, android: 13, scales: [1.3, 2] }));
  await page.context().close();
  none(bad, 'dark, Android 13');
});

test('a window that is low (a phone on its side, the keyboard open): the dialogs scroll inside, every button in reach', T, async () => {
  const page = await open(), bad = [];
  for (const [width, height] of [[640, 320], [320, 300]]) bad.push(...await run(page, { lang: 'ru', width, height, scales: [2], states: ['name-rename', 'dialog', 'toast-long'] }));
  await page.context().close();
  none(bad, 'low windows');
  assert.ok(seen['dialog: scrolls inside'], 'nothing had to scroll: is the window low enough?');
});

/* The dialog, the toast and the buttons belong to every screen: what they must stand, whoever fills them. Built here as the page
   builds them (dialog(), viewerDialog(), toast()), with more in them than the states above. */
const WORD = 'Elektrotexnikadanmaruzalartoplami2026';
const ANY = {
  'a plain dialog with a long text and four buttons': ['#any .dlg', `<div class="dlg-back" id="any"><div class="dlg" role="dialog"><p>${'Hisobotdagi özgarişlar saqlanmagan. '.repeat(10)}${WORD}${WORD}</p><div class="acts">`
    + `<button class="btn primary">Saqlaş</button><button class="btn">${WORD} nusxasini saqlamasdan tugatiş</button><button class="btn">Bekor qiliş</button><button class="btn small">Nusxalaş</button></div></div></div>`],
  'a dialog with a title, a field, a long hint and two buttons': ['#any .dlg', `<div class="dlg-back" id="any"><div class="dlg vdlg" role="dialog"><h2>Tanlanganlarga qöşiş: ${WORD}${WORD}</h2><label class="vd-field"><span>Nomi</span><span class="vd-in"><input type="text" value="${WORD}${WORD}">`
    + `<button type="button" class="vd-clr" aria-label="Tozalaş"><svg class="i" viewBox="0 0 24 24"></svg></button></span></label><p class="vd-hint">${'Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi. '.repeat(6)}</p>`
    + '<div class="vd-acts"><button type="button" class="btn">Bekor qiliş</button><button type="button" class="btn primary">Saqlaş</button></div></div></div>'],
  'a toast with a word longer than the screen and an action': ['#any', `<div class="toast" role="status" id="any">«${WORD}${WORD}.docx» saqlandi<button class="tact">Qaytariş</button></div>`],
};
test('the shared pieces hold what other screens put into them: long texts, many rows and buttons, a word longer than the screen', T, async () => {
  const page = await open(), bad = [];
  for (const [what, [root, html]] of Object.entries(ANY)) for (const width of [320, 360]) {
    await page.setViewportSize({ width, height: 640 });
    await page.evaluate(h => document.body.insertAdjacentHTML('beforeend', h), html);
    const r = await L.checkScreen(page, root, { scales: [.85, 1.3, 2], shot: SHOTS && (s => path.join(SHOTS, `any-${what.split(' ').slice(0, 3).join('-')}-${width}-${Math.round(s * 100)}.png`)) });
    for (const [percent, v] of Object.entries(r)) for (const l of [...v.problems, ...v.look.filter(l => !/^broken: |^shortened: .* in h2$/.test(l))]) bad.push(`${what}, ${width} dp, ${percent} %: ${l}`);
    const at100 = await page.evaluate(measure, root);
    for (const s of [1.3, 2]) {
      await L.setPhone(page, s);
      const m = await page.evaluate(measure, root), box = (m.dialog || m.toast).box;
      // a word that is too long is broken, not scrolled to. At the normal size it runs out of these pieces, so "as wide as at 100 %" is no excuse here
      bad.push(...rules(m, { ...at100, wide: [] }, `${what}, ${width} dp, ${s * 100} %`));
      if (box.r - box.l > width - 16 + .1) bad.push(`${what}, ${width} dp, ${s * 100} %: ${box.r - box.l} wide`);
    }
    await L.setPhone(page, 1);
    await page.evaluate(() => document.querySelector('#any').remove());
  }
  await page.context().close();
  none(bad, 'any content');
});

test('the setting changes while a dialog is open: it follows at once and goes back to what it was', T, async () => {
  const page = await open({ lang: 'uzc' });
  await naming(page, 'rename');
  await settled(page);
  const was = await page.evaluate(measure, '.vdlg');
  await L.setPhone(page, 2);
  const now = await page.evaluate(measure, '.vdlg');
  assert.ok(now.buttons.b.t >= now.buttons.a.b, 'at 200 % the two buttons do not fit side by side on 320 dp');
  await L.setPhone(page, 1);
  assert.deepEqual(await page.evaluate(measure, '.vdlg'), was, 'back at 100 % it is not what it was');
  await page.context().close();
});

test('a toast with larger text has the screen less 16 dp on each side to wrap in; at 100 % it is as wide as it was', T, async () => {
  const page = await open(), bad = [];
  const SAVED = '«Ijara shartnomasi 2026-yil yanvar oyi uçun yakuniy nusxa.docx» saqlandi', lines = {};
  for (const width of [320, 360]) {
    await page.setViewportSize({ width, height: 640 });
    for (const [text, name] of [[SAVED, 'saved'], ['Nusxa olindi', 'short']]) {
      await sayToast(page, text);
      const at100 = await page.evaluate(measure, '.toast');
      bad.push(...rules(at100, at100, `${name}, ${width} dp, 100 %`));
      lines[`${name} ${width} 100`] = at100.toast.lines;
      for (const [s, android] of [[.85, 15], [1.3, 15], [2, 15], [1.3, 13], [2, 13]]) {
        await L.setPhone(page, s, { android });
        const m = await page.evaluate(measure, '.toast');
        bad.push(...rules(m, at100, `${name}, ${width} dp, ${s * 100} %, Android ${android}`));
        lines[`${name} ${width} ${s * 100}${android === 13 ? ' android13' : ''}`] = m.toast.lines;
      }
      await L.setPhone(page, 1);
      await dropToast(page);
    }
  }
  await page.context().close();
  none(bad, 'toasts');
  /* The message of 59 letters on 320 dp: 5 lines at 100 %, in the half of the screen it has there. Kept in that half it had 7 lines at
     130 % and 8 at 200 %; with the whole width, 3 and 5. A short one is one line at every size. */
  assert.deepEqual({ at100: lines['saved 320 100'], at130: lines['saved 320 130'], at200: lines['saved 320 200'] }, { at100: 5, at130: 3, at200: 5 }, JSON.stringify(lines));
  for (const [k, n] of Object.entries(lines)) if (/^short/.test(k)) assert.equal(n, 1, `${k}: ${n} lines`);
});

/* ---------------- below 100 %, and what must be the old text at 100 % ---------------- */

/** The declarations of the rule with exactly this selector, as the style sheet has them (not what they come to). */
const declared = (page, selectors, properties) => page.evaluate(([selectors, properties]) => {
  const out = {};
  for (const sheet of document.styleSheets) for (const rule of sheet.cssRules) if (selectors.includes(rule.selectorText)) out[rule.selectorText] = Object.fromEntries(properties.map(p => [p, rule.style.getPropertyValue(p)]).filter(([, v]) => v));
  return out;
}, [selectors, properties]);

test('at 100 % the buttons have the paddings of 3.11.0, as plain numbers; what keeps them from shrinking is there below 100 % only', T, async () => {
  const page = await open();
  /* The text of the rules. A WebView that cannot compute max() (below 79) drops a declaration that has it together with a var(), and the
     button is left without any padding: so these must be numbers, not something that comes to the same numbers. */
  assert.deepEqual(await declared(page, ['.btn', '.btn.primary', '.btn.small', '.toast .tact'], ['padding']),
    { '.btn': { padding: '12px 16px' }, '.btn.primary': { padding: '16px' }, '.btn.small': { padding: '8px 12px' }, '.toast .tact': { padding: '4px 2px' } });
  await page.evaluate(() => document.body.insertAdjacentHTML('beforeend', '<div class="dlg-back" id="any"><div class="dlg"><div class="acts"><button class="btn">Bekor qiliş</button><button class="btn primary">Saqlaş</button><button class="btn small">Nusxalaş</button></div></div></div>'
    + '<div class="toast" role="status">Tanlanganlardan olib taşlandi<button class="tact">Qaytariş</button></div>'));
  const sizes = () => page.evaluate(() => Object.fromEntries(['.btn:not(.primary,.small)', '.btn.primary', '.btn.small', '.tact'].map(s => { const e = document.querySelector('#any ' + s) || document.querySelector(s), b = e.getBoundingClientRect(), c = getComputedStyle(e);
    return [s, { padding: c.padding, w: b.width, h: b.height, mark: document.documentElement.dataset.text || '' }]; })));
  await settled(page);
  const at100 = await sizes();
  assert.deepEqual(Object.values(at100).map(v => v.padding + v.mark), ['12px 16px', '16px', '8px 12px', '4px 2px'], 'computed at 100 %');
  for (const android of [13, 15]) for (const scale of [.8, .85]) {
    await L.setPhone(page, scale, { android });
    const now = await sizes();
    for (const [k, v] of Object.entries(now)) {
      assert.equal(v.mark, 'smaller', 'the page says that the text is smaller');
      // half a pixel, as the judge allows: a line of letters is a whole number of px high, so what the padding gives back is not exactly what the line lost
      assert.ok(v.h >= at100[k].h - .5, `${k} at ${scale * 100} % (Android ${android}) is ${v.h} high, ${at100[k].h} at 100 %`);
      if (k === '.tact') assert.ok(v.w >= at100[k].w - .5, `${k} at ${scale * 100} % is ${v.w} wide, ${at100[k].w} at 100 %`);
      assert.ok(parseFloat(v.padding) > parseFloat(at100[k].padding), `${k} at ${scale * 100} %: its padding above (${v.padding}) is more than at 100 %`);
    }
  }
  for (const scale of [1.3, 2]) { await L.setPhone(page, scale); const now = await sizes(); assert.deepEqual(Object.values(now).map(v => v.padding), ['12px 16px', '16px', '8px 12px', '4px 2px'], `the paddings at ${scale * 100} %`); }
  await L.setPhone(page, 1);
  assert.deepEqual(await sizes(), at100, 'back at 100 %');
  await page.context().close();
});

test('no max(), min() or clamp() outside a gate but those that 3.11.0 had: an older WebView leaves such a declaration out altogether', () => {
  /* docs/large-text.md, "Below 100 %". A declaration with var() or env() in it that the browser cannot compute does not fall back to
     an earlier one: it becomes `unset`. So what a rule needs these functions for stands behind :root[data-text="larger"] or "smaller",
     where the rule of the normal size stays as it is. This is the list of 3.11.0; nothing is to be added to it. */
  const OLD = ['.gut { padding-left', '.gut { padding-right',
    '.docxhost.rd [data-rd-ms] { margin-inline-start', '.docxhost.rd [data-rd-me] { margin-inline-end', '.docxhost.rd [data-rd-ti] { text-indent'];
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'web', 'index.html'), 'utf8'), css = html.slice(html.indexOf('<style>') + 7, html.indexOf('</style>')).replace(/\/\*[\s\S]*?\*\//g, ''), found = [];
  (function walk(text) {
    for (let i = 0; i < text.length;) {
      const open = text.indexOf('{', i); if (open < 0) break;
      const selector = text.slice(i, open).trim().replace(/\s+/g, ' '); let depth = 1, end = open + 1;
      for (; end < text.length && depth; end++) depth += text[end] === '{' ? 1 : text[end] === '}' ? -1 : 0;
      const body = text.slice(open + 1, end - 1);
      if (/^@(media|container)/.test(selector)) walk(body);
      else if (!/^@/.test(selector) && !/:root\[data-text="(larger|smaller)"\]/.test(selector)) for (const d of body.split(';')) if (/\b(max|min|clamp)\(/.test(d)) found.push(`${selector} { ${d.split(':')[0].trim()}`);
      i = end;
    }
  })(css);
  assert.ok(css.length > 20000 && found.length >= 5, 'the style sheet was read');
  assert.deepEqual(found.filter(f => !OLD.includes(f)), [], 'new, and not behind :root[data-text="larger"] or "smaller"');
});

/* ---------------- 100 % on a phone's own pixels ----------------
   The browser of the other tests has a pixel ratio of 1: a line of letters without a line height of its own is a whole number of px high
   in it. A phone has 2.625 or 3 device pixels to a px, and there such a line is 17.52 or 17.67 px high: a rule that is harmless at 1 (a
   `min-height` that happens to be what the box is high anyway) makes a control taller on every real phone. So the normal size is compared
   on a phone's pixels. */

/* The page's style sheet as it was before the layout began to follow the font size: that of 3.11.0 as it was released (the fixture of
   tests/lib/css-at-100.js, which also compares its text with today's, rule by rule; this test lays it out). Laid over the page in place
   of its own, it must move nothing, whatever is written otherwise today: a fixed height that holds
   text is a minimum height now, a tile is as large as its letters, and everything else stands behind a gate that is shut at 100 %.
   One thing is meant to differ at the normal size, and is put into the old sheet here (the test after this one is about it): */
const MENDED = [
  ['box-shadow:0 6px 20px rgba(0,0,0,.25)}\n', 'box-shadow:0 6px 20px rgba(0,0,0,.25);overflow-wrap:break-word}\n']];          // .toast: a name without spaces is broken
const BEFORE = MENDED.reduce((css, [from, to]) => { assert.equal(css.split(from).length, 2, `once in the fixture: ${from}`); return css.replace(from, to); }, require('../lib/css-at-100').fixture('web/index.html').css);
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.woff2': 'font/woff2', '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png' };
/** The page with a document in a browser that has a phone's pixel ratio for its own (lib/app.js, phoneArgs: a context's
 *  deviceScaleFactor only enlarges a layout made at 1). The page takes its size from the window, so there is one browser for each. */
async function onPhone(width, ratio, lang, look) {
  const phone = await chromium.launch({ args: [...app.phoneArgs(ratio), `--window-size=${width},640`, `--blink-settings=minimumFontSize=${L.SMALLEST},minimumLogicalFontSize=${L.SMALLEST}`] });
  try {
    const context = await phone.newContext({ viewport: null });
    await context.route(/^https:\/\/appassets\.androidplatform\.net\//, route => { const file = path.join(app.ASSETS, decodeURIComponent(new URL(route.request().url()).pathname));
      fs.readFile(file, (err, body) => err ? route.fulfill({ status: 404, body: '' }) : route.fulfill({ status: 200, body, contentType: TYPES[path.extname(file)] || 'application/octet-stream' })); });
    await context.addInitScript(`try { if (!localStorage.getItem('bitik.lang')) localStorage.setItem('bitik.lang', ${JSON.stringify(lang)}); } catch (e) {}`);
    await context.addInitScript(L.seed(1) + BRIDGE);
    const page = await app.open(phone, 'index.html', { context });
    assert.deepEqual(await page.evaluate(() => [devicePixelRatio, innerWidth]), [ratio, width], 'the window of the phone');
    await doc(page, 'fav');
    await look(page);
    assert.deepEqual(page.errors, [], `${lang}, ${width} dp, ratio ${ratio}`);
  } finally { await phone.close(); }
}
/** Runs in the page: the box of everything that is shown, in thousandths of a px. */
function boxes() {
  const out = {}, where = e => { const p = []; for (; e && e !== document.body; e = e.parentElement) p.unshift(e.localName + (e.id ? '#' + e.id : '') + ':' + [...e.parentElement.children].indexOf(e)); return p.slice(-3).join(' > ') + (e.classList.length ? ' (.' + e.classList[0] + ')' : ''); };
  for (const e of document.body.querySelectorAll('*')) { if (e.closest('script,style') || !e.checkVisibility()) continue; const b = e.getBoundingClientRect(); out[where(e) + ' #' + Object.keys(out).length] = [b.left, b.top, b.width, b.height].map(v => Math.round(v * 1000) / 1000).join(' '); }
  return out;
}

test('at 100 % on a phone\'s own pixels (ratios 2.625 and 3): with the style sheet of 3.11.0 in place of today\'s no box moves, in any state', T, async () => {
  const bad = []; let looked = 0, between = 0;
  for (const [width, ratio, lang, font] of [[360, 2.625, 'uz'], [360, 3, 'ru'], [320, 3, 'uzc'], [320, 2.625, 'ru', 'Roboto, sans-serif'], [360, 1, 'kaa']]) await onPhone(width, ratio, lang, async page => {
    if (font) await page.evaluate(f => document.documentElement.style.setProperty('--ui', f), font);          // a phone that draws the interface with its own font
    /* every state, and the pieces filled as other screens fill them (ANY: all three kinds of buttons, a field) */
    const more = Object.entries(ANY).map(([what, [, html]]) => [what, page => page.evaluate(h => document.body.insertAdjacentHTML('beforeend', h), html), page => page.evaluate(() => document.querySelector('#any').remove())]);
    for (const [name, enter, leave] of [...STATES, ...more]) {
      await enter(page); await settled(page);
      const now = await page.evaluate(boxes);
      await page.evaluate(css => { const sheet = new CSSStyleSheet(); sheet.replaceSync(css); document.adoptedStyleSheets = [sheet]; document.querySelector('style').sheet.disabled = true; }, BEFORE);
      await settled(page);
      const old = await page.evaluate(boxes);
      await page.evaluate(() => { document.querySelector('style').sheet.disabled = false; document.adoptedStyleSheets = []; });
      looked += Object.keys(now).length; between += Object.values(now).filter(b => !Number.isInteger(+b.split(' ')[3])).length;
      const differ = [...new Set([...Object.keys(now), ...Object.keys(old)])].filter(k => now[k] !== old[k]);
      if (differ.length) bad.push(`${name}, ${lang}, ${width} dp, ratio ${ratio}${font ? ', ' + font : ''}: ${differ.length} of ${Object.keys(now).length} boxes, the first ${differ[0]}: ${now[differ[0]]}, with the style sheet of 3.11.0 ${old[differ[0]]}`);
      if (leave) await leave(page);
    }
  });
  none(bad, 'the normal size on a phone');
  /* the check has teeth only where boxes do lie between whole px */
  assert.ok(looked > 1500 && between > looked / 5, `${between} of ${looked} boxes have a height between whole px`);
});

/* ---------------- an old fault of the normal size, mended on purpose ---------------- */

test('at 100 %: a toast with a name without spaces keeps it inside: the name is broken', T, async () => {
  const page = await open(), bad = [];
  for (const width of [320, 360]) {
    await page.setViewportSize({ width, height: 640 });
    await sayToast(page, '«Mehnat_shartnomasi_2026_yil_yanvar_oyi_yakuniy_nusxa.pdf» saqlandi');
    const m = await page.evaluate(measure, '.toast');
    assert.ok(m.toast.word > width - 64, `the name (${m.toast.word}) is wider than a toast can be on ${width} dp`);
    bad.push(...rules(m, m, `${width} dp, 100 %`));
    assert.ok(near(m.toast.box.w, width - 32, .1), `the toast is ${m.toast.box.w} wide`);
    await dropToast(page);
  }
  await page.context().close();
  none(bad, 'a name without spaces');
});

test('each rule was met in both of its forms: none of the checks above passed for want of a case', () => {
  for (const k of ['dialog: buttons one under the other', 'dialog: buttons side by side', 'dialog: scrolls inside', 'toast: as wide as the screen', 'toast: one line']) assert.ok(seen[k], `never met: ${k}`);
});
