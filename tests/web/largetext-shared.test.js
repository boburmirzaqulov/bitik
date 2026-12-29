'use strict';
/* Large text on the home page and in the pieces that every screen shares (docs/large-text.md, "Layout rules"):
     the home page   header, search field and its results, the shelf of favourites with its caption, "Hammasi" and the unfolded
                     grid, covers (drawn, with a picture, of a file that is gone), the days with their rows, the two floating
                     buttons, the first run
     shared          the dialog (the one that asks for a name; the plain one with its column of buttons), the sheet of a file,
                     the toast (plain, long, with an action), the buttons
   Every state is opened on one page and judged by tests/lib/textsize.js at 85, 130 and 200 % on a phone of 320 and of 360 dp, in
   the five languages, light and dark, and with the sizes of Android 13 (where 200 % is twice everything). What the judge
   cannot see is asserted here, rule by rule: `rules()` below. Where a rule only shows in some of these (a caption's button goes
   under it only when it has no room), the last test checks that both forms were met, so that none of them passes unseen.
   After them: what must NOT change at 100 % (the buttons' CSS is the old text; no new max() outside a gate) and the two old
   faults of the normal size that are mended on purpose (the sheet of a file with a long name, a toast with a name without spaces).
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

/* ---------------- the phone: lists with the longest things real people have, and a bridge that fails on purpose ---------------- */

const URI = 'content://com.android.providers.downloads.documents/document/';
const LONG = 'Ijara shartnomasi 2026-yil yanvar oyi uçun yakuniy nusxa.docx';
/* a picture for covers and photos: the app asks BitikThumbs, so it draws them by itself and again after every change */
const PIC = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAACsAAAA4AQMAAABe0ZO2AAAABlBMVEV33Zkid0Qoa2lGAAAAIUlEQVR42mNgIBqw////h4GBCcJhIknf/z9EaSBe5bADAIpKCwos8z+hAAAAAElFTkSuQmCC';
const BRIDGE = `(() => {
  const file = u => JSON.stringify({ token: 't' + u.slice(-1), url: '/__file/x', name: 'Buyruq.pdf', mime: 'application/pdf', size: 160000, uri: u });
  window.BitikAndroid = new Proxy({
    favCheck(json, cb) { setTimeout(() => { window.bitikCb(cb, JSON.stringify(JSON.parse(json).map(u => !/gone$/.test(u)))); window.__favChecks = (window.__favChecks || 0) + 1; }, 5); },
    openUri: u => /ok$/.test(u) ? file(u) : ''       // every other file "is gone": that is where the toasts come from
  }, { get: (t, k) => t[k] || (() => {}) });          // favAdd is there: a file that is not a favourite can become one, and its sheet says so
  addEventListener('DOMContentLoaded', () => { const th = window.BitikThumbs; window.BitikThumbs = { ...th, src: k => /^(Pasport|IMG_)/.test(k) ? ${JSON.stringify(PIC)} : th.src(k) }; });
})();`;
/** The lists of the home page: 'full' (days, long names, six favourites), 'few' (two favourites: nothing to unfold), 'empty' (the first run),
 *  'times' (eight files of today, every other one a favourite, with the widest and the narrowest times there are).
 *  Comes back when the page has drawn them: it draws 60 ms after it is told, and once more when the phone has said which favourites are
 *  gone. What is on the page now is marked, so that "drawn" cannot be taken for what was there before. */
const TIMES = ['00:00', '22:22', '11:11', '12:48', '07:41', '10:05', '23:59', '15:30'];
async function lists(page, kind) {
  await page.evaluate(([kind, URI, LONG, TIMES]) => {
    for (const e of document.querySelectorAll('#recent>*,#favList>*')) e.dataset.old = '1';
    window.__favChecked = window.__favChecks || 0;
    const now = new Date().setHours(12, 0, 0, 0), min = 60e3, day = 864e5, u = n => URI + n;
    if (kind === 'times') {
      const files = TIMES.map((hm, i) => ({ uri: u('t' + i), name: `Hisobot ${i + 1}.pdf`, mime: '', size: 40000 * (i + 1), t: new Date().setHours(+hm.slice(0, 2), +hm.slice(3), 0, 0) }));
      localStorage.setItem('bitik.recent.v1', JSON.stringify(files));
      localStorage.setItem('bitik.fav.v1', JSON.stringify(files.filter((f, i) => i % 2 === 0).map((f, i) => ({ ...f, id: 't' + i }))));
      return window.bitikResume();
    }
    const recent = [['Hisobot.xlsx', 1, 'r1'], [LONG, 2, 'r2'], ['Taqdimot.pptx', 3, 'r3'], ['Buyruq.pdf', 4, 'ok'], ['IMG_20261224_101112.jpg', 5, 'r5'], ['arxiv.zip', day / min, 'r6'], ['qoshiq.mp3', 3 * day / min, 'r7'], ['Eski hisobot.djvu', 400 * day / min, 'r8']]
      .map(([name, ago, id], i) => ({ uri: u(id), name, mime: '', size: 40000 * (i + 1), t: now - ago * min }));
    const fav = [{ id: 'f1', uri: u('r2'), name: LONG }, { id: 'f2', uri: u('f2'), name: 'Pasport nusxasi va boşqa hujjatlar.pdf' }, { id: 'f3', uri: u('f3'), name: 'Jadval.xlsx' },
      { id: 'f4', uri: u('f4'), name: '2_5287313.pdf', title: 'Mehnat-şartnomasi-2026-yil' }, { id: 'f5', uri: u('gone'), name: 'Yoqolgan taqdimot.pptx' }, { id: 'f6', uri: u('f6'), name: 'Elektrotexnikadanmaruzalartoplami.txt' }]
      .map((f, i) => ({ ...f, size: 5000 + i, t: now }));
    localStorage.setItem('bitik.recent.v1', JSON.stringify(kind === 'empty' ? [] : recent));
    localStorage.setItem('bitik.fav.v1', JSON.stringify(kind === 'empty' ? [] : kind === 'few' ? fav.slice(1, 3) : fav));
    localStorage.setItem('bitik.pos.v1', JSON.stringify({ 'Buyruq.pdf|160000': { p: 2, n: 12, f: 0, t: now } }));          // "3 / 12-betda qolgansiz": the longest facts
    window.bitikResume();
  }, [kind, URI, LONG, TIMES]);
  const [rows, covers] = { full: [8, 6], few: [8, 2], empty: [0, 0], times: [8, 4] }[kind];
  await page.waitForFunction(([rows, covers]) => !document.querySelector('#recent>[data-old],#favList>[data-old]') && document.querySelectorAll('#recent .rrow').length === rows
    && document.querySelectorAll('#favList>li').length === covers && (!covers || window.__favChecks > window.__favChecked), [rows, covers]);
}

/* ---------------- the states ----------------
   [name, enter(page) -> what to judge (a selector), leave(page), each(page): after every change of the size, before it is measured].
   Each starts from the home page with the full lists and nothing open. */
/** A weight or an alphabet that is used for the first time is asked for when its letters are laid out, and until it is there they are drawn with
 *  another font, a tenth of a pixel wider or narrower: wait for it, or 100 % is measured with one font and 200 % with the other. */
const settled = page => page.evaluate(async () => { for (let i = 0; i < 2; i++) { document.body.getBoundingClientRect(); await document.fonts.ready; await new Promise(r => requestAnimationFrame(r)); } });
const hold = (page, sel) => page.locator(sel).first().dispatchEvent('contextmenu');
const gone = (page, sel) => page.waitForSelector(sel, { state: 'detached' });
const escape = sel => async page => { await page.keyboard.press('Escape'); await gone(page, sel); };
const scrollList = (page, top) => page.evaluate(t => { const m = document.querySelector('#hMain'); m.scrollTop = t; }, top);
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
async function naming(page, how) {
  if (how === 'add') { await hold(page, '#recent .rrow[data-i="3"] .rmain'); await page.click('.act-sheet [data-a="fav"]'); }          // the one file the phone can still open
  else { await hold(page, '#favList .cov'); await page.click('.act-sheet [data-a="ren"]'); }
  await page.waitForSelector('.vdlg #fnIn');
}
/** The search is left: the field is empty and has lost the focus. The page takes a quarter of a second to believe it (then the floating
 *  buttons are back), and the next state must not begin before that. */
const endSearch = async page => { await page.fill('#hq', ''); await page.evaluate(() => document.activeElement.blur()); await page.waitForFunction(() => !document.querySelector('#home').classList.contains('searching')); };
const STATES = [
  ['home', async () => '#homePane', page => scrollList(page, 0), page => scrollList(page, 1e6)],          // judged from its top, measured at its end: the last row clear of the buttons
  ['all', async page => { await page.click('#favMore[aria-expanded="false"]'); return '#homePane'; }, page => page.click('#favMore[aria-expanded="true"]')],
  ['few', async page => { await lists(page, 'few'); return '#homePane'; }, page => lists(page, 'full')],
  ['search', async page => { await page.fill('#hq', 'a'); await page.waitForSelector('#favList.rlist'); return '#homePane'; }, endSearch],
  ['search-none', async page => { await page.fill('#hq', 'zzzz'); await page.waitForSelector('#hNone:not([hidden])'); return '#homePane'; }, endSearch],
  ['first-run', async page => { await lists(page, 'empty'); await page.waitForSelector('#hFirst:not([hidden])'); return '#homePane'; }, async page => { await scrollList(page, 0); await lists(page, 'full'); }, page => scrollList(page, 1e6)],          // measured at its end: the hint clear of the buttons
  ['sheet', async page => { await hold(page, '#recent .rrow[data-i="0"] .rmain'); return '.act-sheet'; }, escape('.act-sheet')],          // three rows
  ['sheet-fav', async page => { await hold(page, '#recent .rrow[data-i="1"] .rmain'); return '.act-sheet'; }, escape('.act-sheet')],          // four rows, the longest ones, under a long name
  ['name-add', async page => { await naming(page, 'add'); return '.vdlg'; }, escape('.vdlg')],
  ['name-rename', async page => { await naming(page, 'rename'); return '.vdlg'; }, escape('.vdlg')],          // the field has the focus, a long name is selected in it
  ['name-empty', async page => { await naming(page, 'rename'); await page.click('.vdlg .vd-clr'); return '.vdlg'; }, escape('.vdlg')],          // the placeholder: the file's own long name
  /* the plain dialog with its column of buttons, as the page's dialog() builds it, with the longest texts it is given today */
  ['dialog', async page => { await page.evaluate(() => { const T = window.I18N.T; document.body.insertAdjacentHTML('beforeend', `<div class="dlg-back" id="plainDlg"><div class="dlg" role="dialog"><p>${T('Jadvaldagi özgarişlar saqlanmagan.')}</p><div class="acts">`
    + `<button class="btn primary">${T('Saqlaş')}</button><button class="btn">${T('Saqlamasdan tugatiş')}</button><button class="btn">${T('Bekor qiliş')}</button></div></div></div>`); }); return '#plainDlg .dlg'; },
    page => page.evaluate(() => document.querySelector('#plainDlg').remove())],
  /* only the floating buttons, with the list at its end; for the test of the main button, which opens it on many phones (not part of every run) */
  ['buttons', async () => '#hFab', page => scrollList(page, 0), page => scrollList(page, 1e6)],
  ['toast', async page => { await armToast(page); await page.click('#recent .rrow[data-i="0"] .rmain'); await toastShown(page); return '.toast'; }, async page => { await dropToast(page); await lists(page, 'full'); }],          // two sentences; the row is gone from the list
  ['toast-long', async page => { await armToast(page); await page.click('#favList>li:nth-child(3) .cov'); await toastShown(page); return '.toast'; }, async page => { await dropToast(page); await lists(page, 'full'); }],          // the longest text of the page
  ['toast-action', async page => { await hold(page, '#favList>li:nth-child(3) .cov'); await armToast(page); await page.click('.act-sheet [data-a="unfav"]'); await page.waitForSelector('.toast:not([hidden]) .tact');
    await page.waitForFunction(() => document.querySelectorAll('#favList>li').length === 5); return '.toast'; },          // its cover has slid out
    async page => { await page.click('.toast .tact'); await dropToast(page); await lists(page, 'full'); }],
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
  const cut = e => { const rg = document.createRange(), t = [...e.childNodes].find(n => n.nodeType === 3 && n.data.trim()); let top = null;
    for (let i = 0; t && i < t.data.length; i++) { if (/\s/.test(t.data[i])) { top = null; continue; } rg.setStart(t, i); rg.setEnd(t, i + 1); const q = rg.getClientRects()[0]; if (!q) continue; if (top !== null && Math.abs(q.top - top) > q.height / 2) return true; top = q.top; }
    return false; };
  const all = s => [...document.querySelectorAll(s)].filter(e => e.checkVisibility());
  const one = s => all(s)[0] || null;
  const inner = e => { const c = getComputedStyle(e), b = e.getBoundingClientRect(); return { l: b.left + parseFloat(c.paddingLeft) + parseFloat(c.borderLeftWidth), r: b.right - parseFloat(c.paddingRight) - parseFloat(c.borderRightWidth) }; };
  const o = { W: innerWidth, H: innerHeight, larger: document.documentElement.dataset.text === 'larger' };
  /* What the judge of tests/lib/textsize.js does not see (its review, and its own list of what it is blind to), for everything under the root:
     wide   what is wider than its box, for the root and every box in it that scrolls (a pane with overflow-y:auto scrolls sideways too, and the
            judge then takes what is outside for reachable); not the strip of covers, which is there to be scrolled sideways
     dots   every text that ends in "…" now, by its own mechanism (one line with text-overflow, or a clamp of lines)
     icons  the size of every drawing: none may be squeezed by the text beside it
     onIcon a text that lies on the drawing beside it in the same control */
  const root = document.querySelector(rootSel), under = [root, ...root.querySelectorAll('*')].filter(e => e.checkVisibility({ visibilityProperty: true }));
  const st = e => getComputedStyle(e);
  o.wide = under.filter(e => e === root || (/auto|scroll/.test(st(e).overflowX + st(e).overflowY) && !e.matches('input,textarea,#favList.shelf:not(.all)'))).map(e => [name(e), e.scrollWidth - e.clientWidth]);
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
    const box = i.closest('button,label,a,h1,h2,p,.fwarn,.h-top,.toast') || i.parentElement, b = i.getBoundingClientRect(), rg = document.createRange(), w = document.createTreeWalker(box, NodeFilter.SHOW_TEXT);
    for (let t; (t = w.nextNode());) {
      if (!t.data.trim() || !t.parentElement.checkVisibility()) continue;
      let l = -1e6, rt = 1e6; for (let p = t.parentElement; p && p !== box.parentElement; p = p.parentElement) if (st(p).overflowX !== 'visible') { const c = p.getBoundingClientRect(); l = Math.max(l, c.left); rt = Math.min(rt, c.right); }          // what is cut off is not drawn
      rg.selectNodeContents(t);
      for (const q of rg.getClientRects()) if (Math.min(q.right, b.right, rt) - Math.max(q.left, b.left, l) > 1 && Math.min(q.bottom, b.bottom) - Math.max(q.top, b.top) > 1) { o.onIcon.push(`"${t.data.trim().slice(0, 24)}" in ${name(box)}`); break; }
    }
  }
  o.tiles = all('.ft').map(r);
  const shelf = one('#favList.shelf');
  if (shelf) o.shelf = { all: shelf.classList.contains('all'), inner: inner(shelf), covers: all('#favList>li').map(r), pages: all('#favList .cov-pg').map(r), tags: all('#favList .cov-gen b').map(e => ({ ...r(e), bottom: e.closest('.cov-pg').getBoundingClientRect().bottom - e.getBoundingClientRect().bottom })),
    warn: all('.fwarn').map(e => ({ word: longest(e), room: e.getBoundingClientRect().width - 17, cut: cut(e) })) };
  o.rows = all('.rmain').map(e => { const q = s => e.querySelector(s), side = q('.rr'); return { row: r(e), tile: r(q('.ft')), texts: r(q('.rtx')), name: r(q('.rn')), facts: r(q('.rm')), side: side && r(side), star: side && side.querySelector('svg') ? r(side.querySelector('svg')) : null, time: side && side.querySelector(':scope>span:last-child') ? r(side.querySelector(':scope>span:last-child')) : null,
    missing: e.classList.contains('missing'), factsCut: q('.rm').scrollWidth > q('.rm').clientWidth + .5, factsLines: lines(q('.rm')) }; });
  const cap = one('.sh-cap'), more = one('#favMore');
  if (cap) o.caption = { inner: inner(cap), title: r(cap.querySelector('.h-cap')), word: longest(cap.querySelector('.h-cap')), button: more && r(more) };
  const field = one('.h-field');
  if (field) { const i = field.querySelector('input'); o.search = { field: r(field), input: r(i), min: getComputedStyle(field).minHeight, words: i.value ? 0 : wide(i, i.placeholder), room: i.clientWidth }; }
  const fab = one('#hFab');
  if (fab) {
    const m = document.querySelector('#hMain'), last = all('#hMain .rrow, #hFirst p').pop(), open = fab.querySelector('#openBtn'), label = open.querySelector('span'), c = getComputedStyle(open), rg = document.createRange();
    rg.selectNodeContents(label);
    const starts = new Map(); for (const q of rg.getClientRects()) starts.set(Math.round(q.top), Math.min(q.left, starts.has(Math.round(q.top)) ? starts.get(Math.round(q.top)) : 1e6));          // where each line of the label begins
    o.fab = { open: r(open), neu: r(fab.querySelector('#newBtn')), min: c.minHeight, last: last && r(last), atEnd: m.scrollTop >= m.scrollHeight - m.clientHeight - 1,
      label: r(label), icon: r(open.querySelector('svg')), lines: lines(label), starts: [...starts.values()], whole: wide(label, label.textContent.trim()), word: longest(label), words: label.textContent.trim().split(/\s+/).length,
      around: parseFloat(c.paddingLeft) + 20 + parseFloat(c.columnGap) + parseFloat(c.paddingRight), radius: c.borderTopLeftRadius, inner: inner(fab) };
  }
  const tiles = one('.h-tiles');
  if (tiles) o.first = { box: r(tiles), fan: getComputedStyle(tiles.firstElementChild).position === 'absolute', sheets: all('.h-tiles i').map(r), tags: all('.h-tiles b').map(r) };
  const acts = one('.vd-acts');
  if (acts && acts.children.length === 2) o.buttons = { inner: inner(acts), a: r(acts.children[0]), b: r(acts.children[1]), lines: [...acts.children].map(lines), words: [...acts.children].map(b => b.textContent.trim().split(/\s+/).length) };
  const dlg = one('.dlg');
  if (dlg) o.dialog = { box: r(dlg), scrolls: dlg.scrollHeight > dlg.clientHeight + 1, pad: parseFloat(getComputedStyle(dlg.parentNode).paddingLeft), sheet: dlg.classList.contains('act-sheet'),
    title: one('.act-sheet h2') && { ...r(one('.act-sheet h2')), lines: lines(one('.act-sheet h2')) }, clear: one('.vd-clr') && r(one('.vd-clr')), input: one('.vd-in input') && { ...r(one('.vd-in input')), min: getComputedStyle(one('.vd-in input')).minHeight } };
  const toast = one('.toast');
  if (toast) { const rg = document.createRange(); rg.selectNodeContents(toast); const ink = [...rg.getClientRects()].filter(q => q.width);
    o.toast = { box: r(toast), action: toast.querySelector('.tact') && r(toast.querySelector('.tact')), lines: lines(toast), ink: { l: Math.min(...ink.map(q => q.left)), r: Math.max(...ink.map(q => q.right)) }, natural: wide(toast, toast.firstChild.data), word: Math.max(...toast.firstChild.data.trim().split(/\s+/).map(w => wide(toast, w))) }; }
  return o;
}

const near = (a, b, by = .75) => Math.abs(a - b) <= by;
const seen = {};          // which form of a rule was met, over the whole file
const met = k => { seen[k] = (seen[k] || 0) + 1; };
/** The layout rules, for one state at one size. px: Android's table for that size; at100: the same state measured at 100 %. */
function rules(m, at100, px, where) {
  const bad = [], x = n => px[n] / n, say = s => bad.push(`${where}: ${s}`), larger = m.larger;
  /* nothing is wider than its box that was not at the normal size (nothing can be scrolled sideways to but the strip of covers) */
  m.wide.forEach(([what, by], i) => { const was = at100.wide[i] && at100.wide[i][0] === what ? at100.wide[i][1] : 0; if (by > 1 && by > was + 1) say(`${what} holds something ${by} px wider than itself (${was} at 100 %)`); });
  /* "…": only where a longer text has one at the normal size too (DOTS), and in the search field's placeholder */
  for (const d of m.dots) if (!at100.dots.includes(d)) {
    if (/#openBtn/.test(d) && larger && m.fab && wordTooWide(m.fab)) continue;          // the main button: only a single word that is wider than the button (below)
    if (!DOTS.test(d)) say(`${d} ends in "…" now and did not at 100 %`); else if (/#hq/.test(d)) met('search: the placeholder ends in …');
  }
  /* icons do not grow, and text does not squeeze them or lie on them */
  if (m.icons.length !== at100.icons.length) say(`${m.icons.length} drawings, ${at100.icons.length} at 100 %`);
  else m.icons.forEach(([what, w, h], i) => { const [, w0, h0] = at100.icons[i]; if (!near(w, w0, .15) || !near(h, h0, .15)) say(`a drawing in ${what} is ${w} × ${h}, ${w0} × ${h0} at 100 %`); });
  for (const t of m.onIcon) if (!at100.onIcon.includes(t)) say(`the text ${t} lies on the drawing beside it`);
  /* file-type tile: 36 dp × what its letters of 10 sp grow by; smaller with them too */
  for (const t of m.tiles) if (!near(t.w, 36 * x(10), .1) || !near(t.h, 36 * x(10), .1)) say(`a tile is ${t.w} × ${t.h}, not ${36 * x(10)}`);
  /* cover: wider by half of what its name (12 sp) grows by, never narrower than at 100 %; the grid takes as many of them as fit */
  if (m.shelf && m.shelf.covers.length) {
    const grow = Math.max(1, 1 + (x(12) - 1) / 2), s = m.shelf;
    if (!s.all) { const want = Math.min(100, Math.max(84, (m.W - 58) / 3.5)) * grow; for (const c of s.covers) if (!near(c.w, want, .1)) say(`a cover of the strip is ${c.w} wide, not ${want}`); }
    else {
      const room = s.inner.r - s.inner.l, columns = Math.max(1, Math.floor((room + 14) / (84 * grow + 14))), inRow = s.covers.filter(c => near(c.t, s.covers[0].t, 1)).length;
      if (inRow !== Math.min(columns, s.covers.length)) say(`${inRow} covers in a row of the grid, not ${columns}`);
      for (const c of s.covers) if (c.w < 84 * grow - .1) say(`a cover of the grid is ${c.w} wide: less than ${84 * grow}`);
    }
    for (const t of s.tags) if (!near(t.bottom, 17, .6)) say(`the type on a cover is ${t.bottom} from the page's bottom, not 16 and the border`);
    for (const [i, p] of s.pages.entries()) if (!near(p.w / p.h, 86 / 112, .01)) say(`the page of cover ${i} is ${p.w} × ${p.h}`);
    /* "Oçib bölmaydi": a word is cut only when it has no room beside the mark */
    for (const w of s.warn) {
      if (w.cut && w.word <= w.room) say(`a word of the warning under a cover is cut in two though the longest (${w.word}) fits into ${w.room}`);
      if (larger && !w.cut && w.word > w.room + .5) say(`the warning's longest word (${w.word}) does not fit into ${w.room} and is not broken: it reaches into the next cover`);
      if (larger) met(w.cut ? 'warning: a word broken' : 'warning: whole words');
    }
  }
  /* recent row: star and time under the facts when the texts would keep less than half of the row. Every row decides alike: as if it had
     a star (14 and the gap of 6) and a time three times the size of its 13 sp letters wide, whatever it holds. */
  const sides = m.rows.filter(w => w.side), forms = new Set(sides.map(w => w.side.t >= w.facts.b - .5));
  if (forms.size > 1) say(`the rows do not all have one form: star and time are under the facts in ${sides.filter(w => w.side.t >= w.facts.b - .5).length} of ${sides.length}`);
  for (const [i, w] of m.rows.entries()) {
    const high = Math.max(56, w.tile.h + 20);
    if (w.row.h < high - .1) say(`row ${i} is ${w.row.h} high: less than ${high}`);
    if (!near((w.tile.t + w.tile.b) / 2, (w.row.t + w.row.b) / 2)) say(`the tile of row ${i} is not in the middle of its row`);
    if (!near(w.tile.l, w.row.l + 12, .1) || !near(w.texts.l, w.tile.r + 12, .1)) say(`row ${i}: the tile is at ${w.tile.l - w.row.l}, the texts ${w.texts.l - w.tile.r} after it`);
    if (!w.side) { if (!near(w.texts.r, w.row.r - 14, .1)) say(`row ${i} has nothing at its side and its texts end ${w.row.r - w.texts.r} before its edge`); continue; }
    const under = w.side.t >= w.facts.b - .5, room = w.row.w - (w.texts.l - w.row.l) - 14 - 12 - (20 + 3 * px[13]), close = Math.abs(room - w.row.w / 2) < .05;
    if (!close && under !== (larger && room < w.row.w / 2)) say(`row ${i}: star and time are ${under ? 'under' : 'beside'} the texts, which would have ${room} of ${w.row.w} beside a star and a time of ${3 * px[13]}`);
    const holds = (w.star ? 20 : 0) + w.time.w;
    if (holds > 20 + 3 * px[13] + .1) say(`row ${i}: its star and time (${holds}) are wider than the width every row is counted with (${20 + 3 * px[13]})`);
    if (under) {
      met('row: star and time under the facts');
      if (!near(w.side.l, w.texts.l, .1)) say(`row ${i}: the line of the time starts at ${w.side.l}, the texts at ${w.texts.l}`);
      if (!near(w.side.t, w.facts.b + 1)) say(`row ${i}: the line of the time is ${w.side.t - w.facts.b} under the facts, not 1`);
      if (!near(w.texts.r, w.row.r - 14, .1)) say(`row ${i}: the texts end ${w.row.r - w.texts.r} before the row's edge, not 14`);
      if (w.star && w.time && !(w.star.r <= w.time.l)) say(`row ${i}: the star is not before the time`);
    } else {
      if (larger) met('row: star and time beside the texts');
      if (!near(w.side.w, holds, .1) || !near(w.texts.r, w.side.l - 12, .1)) say(`row ${i}: star and time take ${w.side.w} for their ${holds}, and the texts end ${w.side.l - w.texts.r} before them, not 12`);
      if (!near(w.side.r, w.row.r - 14, .1)) say(`row ${i}: the time ends ${w.row.r - w.side.r} before the row's edge, not 14`);
      if (!near((w.side.t + w.side.b) / 2, (w.row.t + w.row.b) / 2)) say(`row ${i}: the time is not in the middle of its row`);
    }
  }
  /* a favourite whose file is gone, as a row of the search: with larger text its facts wrap, so that "Oçib bölmaydi" is never cut off */
  for (const [i, w] of m.rows.entries()) if (w.missing) {
    if (larger && w.factsCut) say(`row ${i}: the facts of a file that is gone end in "…"`);
    if (!larger && w.factsLines > 1) say(`row ${i}: the facts of a file that is gone have ${w.factsLines} lines at the normal size`);
    if (larger) met(w.factsLines > 1 ? 'gone: the facts wrap' : 'gone: the facts in one line');
  }
  /* shelf caption: its button under it, at the right edge, when the caption's longest word has no room beside it */
  if (m.caption && m.caption.button) {
    const c = m.caption, b = c.button, room = c.inner.r - c.inner.l - (b.w - 12) - 8, under = b.t >= c.title.b - 4.5, close = Math.abs(c.word - room) < .6;          // 8: the caption's own paddings
    if (!close && under !== (larger && c.word > room)) say(`the caption's button is ${under ? 'under' : 'beside'} it: the longest word is ${c.word}, the room ${room}`);
    if (!near(b.r, c.inner.r + 12, .1)) say(`the caption's button ends at ${b.r}, not 12 beyond the content (${c.inner.r})`);
    if (under) { met('caption: the button under it'); if (!near(b.t, c.title.b - 4)) say(`the caption's button starts ${b.t - c.title.b} under the caption, not -4`); } else if (larger) met('caption: the button beside it');
    if (b.h < 44 - .1) say(`the caption's button is ${b.h} high`);
  }
  if (m.search) {
    if (m.search.min !== '44px' || m.search.field.h < 44 - .1) say(`the search field is ${m.search.field.h} high, at least ${m.search.min}`);
    if (m.search.input.h > m.search.field.h + .1) say(`the input (${m.search.input.h}) is higher than its field (${m.search.field.h})`);
    if (!larger && m.search.words > m.search.room) say(`the placeholder (${m.search.words}) is wider than the field (${m.search.room}) at the normal size`);
  }
  /* floating buttons: at least 52 high, at the right edge, in reach; the last row can be scrolled out from under them */
  if (m.fab) {
    const f = m.fab;
    if (f.min !== '52px' || f.open.h < 52 - .1 || !near(f.neu.h, 52, .1) || !near(f.neu.w, 52, .1)) say(`the floating buttons are ${f.open.h} (at least ${f.min}) and ${f.neu.w} × ${f.neu.h}`);
    if (!near(f.open.r, m.W - 16, .1) || f.neu.l < 16 - .1 || !near(m.H - f.open.b, at100.H - at100.fab.open.b, .1)) say(`the floating buttons stand at ${f.neu.l} to ${f.open.r}, ${m.H - f.open.b} over the bottom`);
    if (f.atEnd && f.last && f.last.b > Math.min(f.open.t, f.neu.t) + .5) say(`at the end of the list its last line (to ${f.last.b}) is under the floating buttons (from ${Math.min(f.open.t, f.neu.t)})`);
    /* The main button: one line whenever the label fits beside the other button, and then as wide as its label; else, with larger text,
       two lines from the left with 8 above and below, as wide as its room. "…" only for a single word wider than the button. */
    const room = fabRoom(f), fits = f.whole <= room, close = Math.abs(f.whole - room) < .6, dots = m.dots.some(d => /#openBtn/.test(d));
    if (!close && (fits || !larger) && f.lines !== 1) say(`the main button's label has ${f.lines} lines though ${fits ? `it fits (${f.whole} into ${room})` : 'the text is not larger'}`);
    if (!close && fits && (!near(f.open.w, f.around + f.whole, 1) || dots)) say(`the main button is ${f.open.w} wide for a label of ${f.whole} that fits into ${room}${dots ? ', and the label ends in "…"' : ''}`);
    if (larger && !close && !fits) {
      met('main button: two lines');
      if (f.lines < 2 || f.lines > f.words) say(`the main button's label (${f.whole}) has no room on one line (${room}) and has ${f.lines} line(s)`);
      if (!near(f.open.l, f.inner.l + 62, .1)) say(`the main button with a wrapped label starts at ${f.open.l}, not beside the other button (${f.inner.l + 62})`);
      if (f.starts.some(l => !near(l, f.label.l, .6))) say(`the lines of the main button's label start at ${f.starts}, the label at ${f.label.l}`);
      if (f.label.t - f.open.t < 8 - .1 || f.open.b - f.label.b < 8 - .1) say(`the main button's label has ${f.label.t - f.open.t} above and ${f.open.b - f.label.b} below, less than 8`);
      if (dots !== wordTooWide(f)) say(dots ? `the main button's label ends in "…" though its longest word (${f.word}) fits into ${room}` : `a word of the main button's label (${f.word}) is wider than its room (${room}) and is not cut with "…"`);
      if (dots) met('main button: a word wider than the button ends in …');
    } else if (larger && !close) met('main button: one line');
    if (larger && !near(f.open.h, Math.max(52, f.label.h + 16), .1)) say(`the main button is ${f.open.h} high for a label of ${f.label.h}: not 52 or the label with 8 above and below`);
    if (!near((f.icon.t + f.icon.b) / 2, (f.open.t + f.open.b) / 2, .6) || !near(f.icon.l, f.open.l + 20, .1)) say(`the main button's icon is not in the middle of its height, 20 from its edge`);
    if (!near((f.neu.t + f.neu.b) / 2, (f.open.t + f.open.b) / 2, .6) || !near(f.open.l - f.neu.r, 10, .1)) say(`the button for a new document is not beside the middle of the main one, 10 before it`);
    if (f.radius !== '26px') say(`the main button's corners are round by ${f.radius}`);
  }
  /* first run: the three sheets grow with their letters, or stand side by side when the screen is too narrow for that; no tag leaves its sheet */
  if (m.first) {
    const f = m.first;
    if (f.fan) { if (larger) met('first run: the fan'); if (!near(f.box.w, 220 * x(10), .1) || !near(f.sheets[1].w, 76 * x(10), .1) || !near(f.sheets[1].h, 96 * x(10), .1)) say(`the fan of sheets is ${f.box.w} wide, a sheet ${f.sheets[1].w} × ${f.sheets[1].h}`); }
    else {
      met('first run: sheets side by side');
      if (!larger || 220 * x(10) <= at100.W - 32) say(`the sheets stand side by side though a fan of ${220 * x(10)} fits`);
      f.sheets.forEach((s, i) => { const t = f.tags[i]; if (t.l < s.l + 8 || t.r > s.r - 8 || t.b > s.b - 8 || t.t < s.t + 8) say(`tag ${i} leaves its sheet`); if (s.w < 76 - .1 || s.h < 96 - .1) say(`sheet ${i} is ${s.w} × ${s.h}`); });
      for (let i = 1; i < f.sheets.length; i++) if (near(f.sheets[i].t, f.sheets[i - 1].t, 1) && f.sheets[i].l < f.sheets[i - 1].r + 10 - .1) say(`sheets ${i - 1} and ${i} are closer than 10`);
    }
    if (f.box.l < 16 - .1 || f.box.r > m.W - 16 + .1) say(`the sheets reach from ${f.box.l} to ${f.box.r}`);
  }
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
  /* dialogs and the sheet: on the screen with the scrim's padding around them, scrolling inside when they are too high */
  if (m.dialog) {
    const d = m.dialog, b = d.box;
    if (larger && (b.l < d.pad - .1 || b.r > m.W - d.pad + .1 || b.t < d.pad - .1 || b.b > m.H - d.pad + .1)) say(`the dialog reaches from ${b.l}, ${b.t} to ${b.r}, ${b.b} on a screen of ${m.W} × ${m.H} (${d.pad} around it)`);
    if (d.scrolls) met('dialog: scrolls inside');
    if (d.sheet && !near(b.b, m.H - d.pad, .1)) say(`the sheet ends at ${b.b}, not at the bottom`);
    if (d.title && d.title.lines !== 1) say(`the name in the sheet has ${d.title.lines} lines`);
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

/* The room of the main button's label: what its row has (the screen less 16 on each side), less the other button (52 and the gap of 10) and what
   is around the label in its own button (20, the icon of 20, 9, and 22). 155 px on a phone of 320 dp. */
const fabRoom = f => f.inner.r - f.inner.l - 62 - f.around;
const wordTooWide = f => f.word > fabRoom(f) + .5;
/* Where a text may end in "…" with larger text although it does not at the normal size: where a longer one does so at the normal size too. The name and
   the facts of a row, the name under a cover (two lines), the name in the sheet, a name in its field (and its placeholder, the file's own name).
   The one exception of the rules: the search field's placeholder. ("Fayl oçiş" wraps to two lines; it is cut only where one word is wider than the
   button, which rules() decides by measuring it.) */
const DOTS = /^(span#rnf?\d+\.rn|span#rmf?\d+\.rm|span\.cov-n|h2#asName|input#hq|input#fnIn|h2|input)$/;          // the last two: the sheet and the field of the test with other content
/* What the judge leaves to a person ("look"), looked at once and written down: a line that is not here fails the test.
   "…": the name and the facts of a row, the name under a cover (two lines), the name in the sheet and the name field's placeholder end in
   one at the normal size too when they are long; the search field's placeholder is the one exception of the rules.
   A word broken because it is wider than its whole line: wherever words wrap. */
const SHORTENED = /^shortened: .* in (span#rnf?\d+\.rn|span#rmf?\d+\.rm|span\.cov-n|h2#asName|input#hq|input#fnIn)$/;
const looked = line => /^broken: /.test(line) || SHORTENED.test(line);
/* the judge does not know that the mark stands beside the warning's words: it counts the whole cover as their room. rules() does it right. */
const IGNORE = [/^broken word: .* in span\.fwarn$/,
  // A tile with a picture: the picture covers the tile and with it the letters under it, at every size (.ft img{inset:0});
  // the letters are what shows when the picture cannot be drawn. The judge has taken letters under a picture for damage
  // since it was mended, when the tile is another size than at 100 %.
  /^overlap: "[^"]*" in span\.ft\.has-img and the picture img in span\.ft\.has-img /];

/** Every state, judged and measured, on a phone as given. Collects everything and fails once, with the whole list. */
async function run(page, { lang, width, height = 640, theme = 'light', android, scales = [.85, 1.3, 2], states = STATES.map(s => s[0]).filter(s => s !== 'buttons'), ignore = [] }) {
  const bad = [], tag = [lang, height === 640 ? width : width + 'x' + height, theme, android && 'android' + android].filter(Boolean).join('-');
  await page.setViewportSize({ width, height });
  await page.emulateMedia({ colorScheme: theme });
  if (await page.evaluate(() => window.I18N.lang) !== lang) { await page.evaluate(l => window.I18N.setLang(l), lang); await page.waitForFunction(l => window.I18N.lang === l && document.documentElement.lang, lang); await settled(page); }          // the page is drawn again before setLang comes back; its letters may need another piece of the font
  const label = await page.textContent('#openBtn span'), ofLabel = l => { const m = /^shortened: "(.+)" in span$/.exec(l); return !!m && label.includes(m[1]); };          // what the judge says when a line of the main button's label ends in "…"
  for (const [name, enter, leave, each] of STATES.filter(s => states.includes(s[0]))) {
    const where = `${name} ${tag}`, root = await enter(page);
    await settled(page);
    if (SHOTS) await page.screenshot({ path: path.join(SHOTS, `${name}-${tag}-100.png`) });
    const r = await L.checkScreen(page, root, { scales, android, ignore: [...IGNORE, ...ignore], shot: SHOTS && (s => path.join(SHOTS, `${name}-${tag}-${Math.round(s * 100)}.png`)) });
    for (const [percent, v] of Object.entries(r)) for (const l of v.problems) bad.push(`${where} ${percent} %: ${l}`);
    if (each) await each(page);
    const at100 = await page.evaluate(measure, root);
    bad.push(...rules(at100, at100, L.table(1, android), `${where} 100 %`));
    for (const s of scales) {
      await L.setPhone(page, s, { android }); if (each) await each(page);
      const m = await page.evaluate(measure, root), percent = Math.round(s * 100);
      bad.push(...rules(m, at100, L.table(s, android), `${where} ${percent} %`));
      // the main button's "…" is right where one word is wider than the button (rules() has measured it), and nowhere else
      for (const l of r[percent].look) if (!looked(l) && !(ofLabel(l) && m.fab && wordTooWide(m.fab))) bad.push(`${where} ${percent} %: nobody has looked at this: ${l}`);
    }
    await L.setPhone(page, 1, { android });
    if (leave) await leave(page);
  }
  assert.deepEqual(page.errors, [], tag);
  return bad;
}
const open = (opts = {}) => L.openAt(browser, 'index.html', 1, { viewport: { width: 320, height: 640 }, seed: BRIDGE, ...opts }).then(async page => { await lists(page, 'full'); return page; });
const none = (bad, what) => assert.ok(!bad.length, `${what}: ${bad.length} problem(s)\n  ${bad.join('\n  ')}`);

for (const lang of LANGS) test(`home, sheet, dialogs and toasts at 85, 130 and 200 %, 320 and 360 dp: ${lang}`, T, async () => {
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

test('a window that is low (a phone on its side, the keyboard open): the sheet and the dialogs scroll inside, every button in reach', T, async () => {
  const page = await open(), bad = [];
  /* 320 × 300 at 200 %: the list has 170 px of the window, and the main button with its two lines stands on 86 of them, nearly as wide as the
     screen. The judge taps the middle of a row that it has scrolled to the middle of the list, which is under that button: not "out of reach",
     but not seen by it either. What is asked instead: every row and cover can be brought out from under the buttons, a strip of 44 px of it at least. */
  const UNDER = /^out of reach: the control button\.(cov|rmain)\b.* lies under (span|button#openBtn\.fab-open|svg)$/;
  for (const [width, height] of [[640, 320], [320, 300]]) bad.push(...await run(page, { lang: 'ru', width, height, scales: [2], states: ['sheet-fav', 'name-rename', 'dialog', 'toast-long', 'home', 'first-run'], ignore: height === 300 ? [UNDER] : [] }));
  await L.setPhone(page, 2);
  const covered = await page.evaluate(() => {
    const list = document.querySelector('#hMain'), top = list.getBoundingClientRect().top, open = document.querySelector('#openBtn').getBoundingClientRect(), bad = [];
    for (const e of list.querySelectorAll('.rmain,.cov,#favMore')) {
      e.scrollIntoView({ block: 'start', behavior: 'instant' });
      const b = e.getBoundingClientRect(), from = Math.max(b.top, top), to = Math.min(b.bottom, open.top), hit = document.elementFromPoint(Math.min(b.right, innerWidth) - 24, (from + to) / 2);
      if (to - from < Math.min(44, b.height) - .5 || !hit || !e.contains(hit)) bad.push(`${e.className} "${e.textContent.slice(0, 20)}": ${Math.round(to - from)} px of it over the buttons${hit && !e.contains(hit) ? ', under ' + hit.localName : ''}`);
    }
    list.scrollTop = 0;
    return { bad, strip: open.top - top, button: open.height };
  });
  await L.setPhone(page, 1);
  await page.context().close();
  none(bad, 'low windows');
  assert.ok(covered.button > 80, `on 320 × 300 the main button has two lines (${covered.button} high)`);
  assert.deepEqual(covered.bad, [], `on 320 × 300 these cannot be brought out from under the floating buttons (${covered.strip} px of the list are above them)`);
  assert.ok(seen['dialog: scrolls inside'], 'nothing had to scroll: is the window low enough?');
});

test('the first run on a screen of 280 dp (the outer screen of a folding phone): the three sheets go to a second line', T, async () => {
  const page = await open(), bad = await run(page, { lang: 'uz', width: 280, scales: [2], states: ['first-run'] });
  await lists(page, 'empty'); await L.setPhone(page, 2);
  const m = await page.evaluate(measure, '#homePane');
  await page.context().close();
  none(bad, '280 dp');
  assert.ok(m.first.sheets[2].t > m.first.sheets[0].b, 'the third sheet is not under the first: ' + JSON.stringify(m.first.sheets));
});

/* The dialog, the sheet, the toast and the buttons belong to every screen: what they must stand, whoever fills them. Built here as the page
   builds them (dialog(), viewerDialog(), fileSheet(), toast()), with more in them than the home page ever puts there. */
const WORD = 'Elektrotexnikadanmaruzalartoplami2026';
const ANY = {
  'a plain dialog with a long text and four buttons': ['#any .dlg', `<div class="dlg-back" id="any"><div class="dlg" role="dialog"><p>${'Hisobotdagi özgarişlar saqlanmagan. '.repeat(10)}${WORD}${WORD}</p><div class="acts">`
    + `<button class="btn primary">Saqlaş</button><button class="btn">${WORD} nusxasini saqlamasdan tugatiş</button><button class="btn">Bekor qiliş</button><button class="btn small">Nusxalaş</button></div></div></div>`],
  'a dialog with a title, a field, a long hint and two buttons': ['#any .dlg', `<div class="dlg-back" id="any"><div class="dlg vdlg" role="dialog"><h2>Tanlanganlarga qöşiş: ${WORD}${WORD}</h2><label class="vd-field"><span>Nomi</span><span class="vd-in"><input type="text" value="${WORD}${WORD}">`
    + `<button type="button" class="vd-clr" aria-label="Tozalaş"><svg class="i" viewBox="0 0 24 24"></svg></button></span></label><p class="vd-hint">${'Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi. '.repeat(6)}</p>`
    + '<div class="vd-acts"><button type="button" class="btn">Bekor qiliş</button><button type="button" class="btn primary">Saqlaş</button></div></div></div>'],
  'a sheet with nine rows': ['#any .dlg', `<div class="dlg-back sheet-back" id="any"><div class="dlg act-sheet" role="dialog"><h2>${WORD}${WORD}.docx</h2><div class="acts">`
    + [1, 2, 3, 4, 5, 6, 7, 8, 9].map(i => `<button type="button"${i === 8 ? ' class="danger"' : ''}><svg class="i" viewBox="0 0 24 24"></svg><span>${i === 2 ? WORD + WORD : 'Tanlanganlardan olib taşlaş ' + i}</span></button>`).join('') + '</div></div></div>'],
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
      bad.push(...rules(m, { ...at100, wide: [] }, L.table(s), `${what}, ${width} dp, ${s * 100} %`).filter(l => !/a tile|a cover|row \d|caption|floating|search|placeholder/.test(l)));          // the home page behind it has its own tests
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

/* ---------------- the three decisions that were taken after the first review ---------------- */

test('recent rows: at every width and text size all rows have one form, whatever they hold (a star or none, any time)', T, async () => {
  /* 280 to 440 dp in steps of 2, five sizes, both tables: eight rows of today, every other one a favourite, with the widest time there is
     ("00:00"), the narrowest ("22:22") and others. Star and time are under the facts exactly while the row is narrower than
     140 + twice its tile + 6 times the size of 13 sp (the texts would have less than half of it beside a star and a time of 3 such sizes),
     so each size changes its form once on the way, all rows together. */
  const bad = [], met = { under: 0, beside: 0 };
  const look = page => page.evaluate(() => [...document.querySelectorAll('#recent .rmain')].map(e => { const side = e.querySelector('.rr'), s = side.getBoundingClientRect();
    return { w: e.getBoundingClientRect().width, under: s.top >= e.querySelector('.rm').getBoundingClientRect().bottom - .5, star: !!side.querySelector('svg'), time: side.textContent }; }));
  for (const lang of ['uz', 'ru']) {
    const page = await open({ lang });
    await lists(page, 'times');
    const rows = await look(page);
    assert.deepEqual([rows.length, rows.filter(r => r.star).length, rows.map(r => r.time).sort()], [8, 4, [...TIMES].sort()], 'the rows of the test: eight, four with a star, these times');
    assert.ok(rows.every(r => !r.under), 'at 100 % star and time are beside the texts, on 320 dp too');
    for (const android of [13, 15]) for (const scale of [1.15, 1.3, 1.5, 1.8, 2]) {
      await L.setPhone(page, scale, { android });
      const px = L.table(scale, android), least = 140 + 2 * 36 * px[10] / 10 + 6 * px[13], where = `${lang}, Android ${android}, ${scale * 100} %`; let wide = false;
      for (let width = 280; width <= 440; width += 2) {
        await page.setViewportSize({ width, height: 640 });
        const rows = await look(page), under = rows.filter(r => r.under);
        if (under.length % rows.length) { bad.push(`${where}, ${width} dp: star and time are under the facts in ${under.length} of ${rows.length} rows (${under.map(r => (r.star ? '★ ' : '') + r.time).join(', ')})`); continue; }
        if (Math.abs(rows[0].w - least) > .05 && !!under.length !== rows[0].w < least) bad.push(`${where}, ${width} dp: star and time are ${under.length ? 'under' : 'beside'} the texts in a row of ${rows[0].w}; the limit is ${least}`);
        if (under.length && wide) bad.push(`${where}, ${width} dp: under the facts again on a wider screen`);
        wide = wide || !under.length; met[under.length ? 'under' : 'beside']++;
      }
      await page.setViewportSize({ width: 320, height: 640 });
    }
    assert.deepEqual(page.errors, [], lang);
    await page.context().close();
  }
  none(bad, 'rows of one form');
  assert.ok(met.under > 100 && met.beside > 100, `both forms were met often: ${JSON.stringify(met)}`);
});

test('the main floating button: one line while its label fits beside the other button, else two lines; five languages, 280 to 360 dp, both tables of sizes', T, async () => {
  const page = await open(), bad = [];
  for (const lang of LANGS) for (const android of [13, 15]) for (const width of [280, 320, 360])
    bad.push(...(await run(page, { lang, width, android, scales: [1.3, 1.5, 1.8, 2], states: ['buttons'] })).filter(l => !/ %: (row \d|a tile|a cover|the caption|the search|the placeholder|the rows)/.test(l)));          // the list behind them has its own tests, on the phones it is made for
  await page.context().close();
  none(bad, 'the main button');
  for (const k of ['main button: one line', 'main button: two lines', 'main button: a word wider than the button ends in …']) assert.ok(seen[k], `never met: ${k}`);
});

test('a toast with larger text has the screen less 16 dp on each side to wrap in; at 100 % it is as wide as it was', T, async () => {
  const page = await open(), bad = [];
  const SAVED = '«Ijara shartnomasi 2026-yil yanvar oyi uçun yakuniy nusxa.docx» saqlandi', lines = {};
  for (const width of [320, 360]) {
    await page.setViewportSize({ width, height: 640 });
    for (const [text, name] of [[SAVED, 'saved'], ['Nusxa olindi', 'short']]) {
      await sayToast(page, text);
      const at100 = await page.evaluate(measure, '.toast');
      bad.push(...rules(at100, at100, L.table(1), `${name}, ${width} dp, 100 %`));
      lines[`${name} ${width} 100`] = at100.toast.lines;
      for (const [s, android] of [[.85, 15], [1.3, 15], [2, 15], [1.3, 13], [2, 13]]) {
        await L.setPhone(page, s, { android });
        const m = await page.evaluate(measure, '.toast');
        bad.push(...rules(m, at100, L.table(s, android), `${name}, ${width} dp, ${s * 100} %, Android ${android}`));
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
  /* the search field's placeholder ends in "…" with larger text only: on 280 dp the Cyrillic one does not fit at 100 %, and is cut as it was */
  await page.evaluate(() => document.querySelector('#any').remove());
  await page.setViewportSize({ width: 280, height: 640 });
  await page.evaluate(() => window.I18N.setLang('uzc')); await settled(page);
  const field = () => page.evaluate(() => { const i = document.querySelector('#hq'), c = getComputedStyle(i), cv = document.createElement('canvas').getContext('2d'); cv.font = `${c.fontWeight} ${c.fontSize} ${c.fontFamily}`; return { how: c.textOverflow, fits: cv.measureText(i.placeholder).width <= i.clientWidth }; });
  assert.deepEqual(await field(), { how: 'clip', fits: false }, 'at 100 % on 280 dp');
  await L.setPhone(page, 1.3);
  assert.deepEqual(await field(), { how: 'ellipsis', fits: false }, 'at 130 % on 280 dp');
  await page.context().close();
});

test('no max(), min() or clamp() outside a gate but those that 3.11.0 had: an older WebView leaves such a declaration out altogether', () => {
  /* docs/large-text.md, "Below 100 %". A declaration with var() or env() in it that the browser cannot compute does not fall back to
     an earlier one: it becomes `unset`. So what a rule needs these functions for stands behind :root[data-text="larger"] or "smaller",
     where the rule of the normal size stays as it is. This is the list of 3.11.0; nothing is to be added to it. */
  const OLD = ['.gut { padding-left', '.gut { padding-right', '.h-top { padding-right', '.shelf { --cw', '.shelf { padding', '#favList.rlist { margin', '.h-fab { left', '.h-fab { right', '.s-top { padding-left',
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
  assert.ok(css.length > 20000 && found.length >= 9, 'the style sheet was read');
  assert.deepEqual(found.filter(f => !OLD.includes(f)), [], 'new, and not behind :root[data-text="larger"] or "smaller"');
  assert.equal(/\.shelf\{--cw:clamp\(84px,calc\(\(100vw - 58px\) \/ 3\.5\),100px\);/.test(css) && /\.shelf\.all\{display:grid;grid-template-columns:repeat\(auto-fill,minmax\(84px,1fr\)\);/.test(css), true, 'the covers\' widths at 100 % are the text of 3.11.0');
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
   Two things are meant to differ at the normal size, and are put into the old sheet here (the tests after this one are about them): */
const MENDED = [['.dlg.act-sheet{max-width:480px;', '.dlg.act-sheet{max-width:480px;min-width:0;'],          // a long name does not make the sheet wider than the screen
  ['box-shadow:0 6px 20px rgba(0,0,0,.25)}\n', 'box-shadow:0 6px 20px rgba(0,0,0,.25);overflow-wrap:break-word}\n']];          // .toast: a name without spaces is broken
const BEFORE = MENDED.reduce((css, [from, to]) => { assert.equal(css.split(from).length, 2, `once in the fixture: ${from}`); return css.replace(from, to); }, require('../lib/css-at-100').fixture('web/index.html').css);
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.woff2': 'font/woff2', '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png' };
/** The home page with its lists in a browser that has a phone's pixel ratio for its own (lib/app.js, phoneArgs: a context's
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
    await lists(page, 'full');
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
    /* every state of the home page, and the shared pieces filled as other screens fill them (ANY: all three kinds of buttons, a field, nine rows) */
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
  assert.ok(looked > 5000 && between > looked / 5, `${between} of ${looked} boxes have a height between whole px`);
});

/* ---------------- two old faults of the normal size, mended on purpose ---------------- */

test('at 100 %: the sheet of a file with a long name stays on the screen and the name ends in "…"; a short name changes nothing', T, async () => {
  const page = await open();
  for (const width of [320, 360]) {
    await page.setViewportSize({ width, height: 640 });
    for (const [row, long] of [[1, true], [0, false]]) {
      await hold(page, `#recent .rrow[data-i="${row}"] .rmain`); await page.waitForSelector('.act-sheet'); await settled(page);
      const m = await page.evaluate(() => { const r = e => { const b = e.getBoundingClientRect(); return [b.left, b.right]; }, h = document.querySelector('#asName');
        return { sheet: r(document.querySelector('.act-sheet')), name: r(h), cut: h.scrollWidth > h.clientWidth, dots: getComputedStyle(h).textOverflow, rows: [...document.querySelectorAll('.act-sheet .acts button')].map(r) }; });
      assert.deepEqual(m.sheet, [8, width - 8], `the sheet of a file with a ${long ? 'long' : 'short'} name on ${width} dp`);
      assert.deepEqual([m.name, m.cut, m.dots], [[28, width - 28], long, 'ellipsis'], `its name on ${width} dp`);
      for (const r of m.rows) assert.deepEqual(r, [16, width - 16], `a row of it on ${width} dp`);
      await escape('.act-sheet')(page);
    }
  }
  await page.context().close();
});

test('at 100 %: a toast with a name without spaces keeps it inside: the name is broken', T, async () => {
  const page = await open(), bad = [];
  for (const width of [320, 360]) {
    await page.setViewportSize({ width, height: 640 });
    await sayToast(page, '«Mehnat_shartnomasi_2026_yil_yanvar_oyi_yakuniy_nusxa.pdf» saqlandi');
    const m = await page.evaluate(measure, '.toast');
    assert.ok(m.toast.word > width - 64, `the name (${m.toast.word}) is wider than a toast can be on ${width} dp`);
    bad.push(...rules(m, m, L.table(1), `${width} dp, 100 %`));
    assert.ok(near(m.toast.box.w, width - 32, .1), `the toast is ${m.toast.box.w} wide`);
    await dropToast(page);
  }
  await page.context().close();
  none(bad, 'a name without spaces');
});

test('each rule was met in both of its forms: none of the checks above passed for want of a case', () => {
  for (const k of ['row: star and time under the facts', 'row: star and time beside the texts', 'caption: the button under it', 'caption: the button beside it', 'dialog: buttons one under the other', 'dialog: buttons side by side',
    'first run: the fan', 'first run: sheets side by side', 'warning: a word broken', 'warning: whole words', 'search: the placeholder ends in …', 'dialog: scrolls inside',
    'main button: one line', 'main button: two lines', 'toast: as wide as the screen', 'toast: one line', 'gone: the facts wrap']) assert.ok(seen[k], `never met: ${k}`);
});
