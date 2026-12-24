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
   LT_SHOTS=<folder> writes a picture of every state at every size, 100 % too (to lay over those of another build: BITIK_ASSETS). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('./lib/app');
const L = require('./lib/textsize');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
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
    favCheck(json, cb) { setTimeout(() => window.bitikCb(cb, JSON.stringify(JSON.parse(json).map(u => !/gone$/.test(u)))), 5); },
    openUri: u => /ok$/.test(u) ? file(u) : ''       // every other file "is gone": that is where the toasts come from
  }, { get: (t, k) => t[k] || (() => {}) });          // favAdd is there: a file that is not a favourite can become one, and its sheet says so
  addEventListener('DOMContentLoaded', () => { const th = window.BitikThumbs; window.BitikThumbs = { ...th, src: k => /^(Pasport|IMG_)/.test(k) ? ${JSON.stringify(PIC)} : th.src(k) }; });
})();`;
/** The lists of the home page: 'full' (days, long names, six favourites), 'few' (two favourites: nothing to unfold), 'empty' (the first run). */
async function lists(page, kind) {
  await page.evaluate(([kind, URI, LONG]) => {
    const now = new Date().setHours(12, 0, 0, 0), min = 60e3, day = 864e5, u = n => URI + n;
    const recent = [['Hisobot.xlsx', 1, 'r1'], [LONG, 2, 'r2'], ['Taqdimot.pptx', 3, 'r3'], ['Buyruq.pdf', 4, 'ok'], ['IMG_20261224_101112.jpg', 5, 'r5'], ['arxiv.zip', day / min, 'r6'], ['qoshiq.mp3', 3 * day / min, 'r7'], ['Eski hisobot.djvu', 400 * day / min, 'r8']]
      .map(([name, ago, id], i) => ({ uri: u(id), name, mime: '', size: 40000 * (i + 1), t: now - ago * min }));
    const fav = [{ id: 'f1', uri: u('r2'), name: LONG }, { id: 'f2', uri: u('f2'), name: 'Pasport nusxasi va boşqa hujjatlar.pdf' }, { id: 'f3', uri: u('f3'), name: 'Jadval.xlsx' },
      { id: 'f4', uri: u('f4'), name: '2_5287313.pdf', title: 'Mehnat-şartnomasi-2026-yil' }, { id: 'f5', uri: u('gone'), name: 'Yoqolgan taqdimot.pptx' }, { id: 'f6', uri: u('f6'), name: 'Elektrotexnikadanmaruzalartoplami.txt' }]
      .map((f, i) => ({ ...f, size: 5000 + i, t: now }));
    localStorage.setItem('bitik.recent.v1', JSON.stringify(kind === 'empty' ? [] : recent));
    localStorage.setItem('bitik.fav.v1', JSON.stringify(kind === 'empty' ? [] : kind === 'few' ? fav.slice(1, 3) : fav));
    localStorage.setItem('bitik.pos.v1', JSON.stringify({ 'Buyruq.pdf|160000': { p: 2, n: 12, f: 0, t: now } }));          // "3 / 12-betda qolgansiz": the longest facts
    window.bitikResume();
  }, [kind, URI, LONG]);
  await page.waitForTimeout(160);          // the lists are drawn again after 60 ms, and the phone says which favourites are gone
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
/** The toast that is on the screen stays there: the page hides it after three to five seconds, which is less than a slow machine needs to look at it. */
const keepToast = page => page.evaluate(() => { const t = document.querySelector('.toast:not([hidden])'); if (!t) throw new Error('no toast'); Object.defineProperty(t, 'hidden', { get: () => false, set() {} }); });
const dropToast = page => page.evaluate(() => { for (const t of document.querySelectorAll('.toast')) t.remove(); });
async function naming(page, how) {
  if (how === 'add') { await hold(page, '#recent .rrow[data-i="3"] .rmain'); await page.click('.act-sheet [data-a="fav"]'); }          // the one file the phone can still open
  else { await hold(page, '#favList .cov'); await page.click('.act-sheet [data-a="ren"]'); }
  await page.waitForSelector('.vdlg #fnIn');
}
const STATES = [
  ['home', async () => '#homePane', page => scrollList(page, 0), page => scrollList(page, 1e6)],          // judged from its top, measured at its end: the last row clear of the buttons
  ['all', async page => { await page.click('#favMore[aria-expanded="false"]'); return '#homePane'; }, page => page.click('#favMore[aria-expanded="true"]')],
  ['few', async page => { await lists(page, 'few'); return '#homePane'; }, page => lists(page, 'full')],
  ['search', async page => { await page.fill('#hq', 'a'); await page.waitForSelector('#favList.rlist'); return '#homePane'; }, async page => { await page.fill('#hq', ''); await page.evaluate(() => document.activeElement.blur()); }],
  ['search-none', async page => { await page.fill('#hq', 'zzzz'); await page.waitForSelector('#hNone:not([hidden])'); return '#homePane'; }, async page => { await page.fill('#hq', ''); await page.evaluate(() => document.activeElement.blur()); }],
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
  ['toast', async page => { await page.click('#recent .rrow[data-i="0"] .rmain'); await keepToast(page); return '.toast'; }, async page => { await dropToast(page); await lists(page, 'full'); }],          // two sentences; the row is gone from the list
  ['toast-long', async page => { await page.click('#favList>li:nth-child(3) .cov'); await keepToast(page); return '.toast'; }, async page => { await dropToast(page); await lists(page, 'full'); }],          // the longest text of the page
  ['toast-action', async page => { await hold(page, '#favList>li:nth-child(3) .cov'); await page.click('.act-sheet [data-a="unfav"]'); await page.waitForSelector('.toast .tact'); await keepToast(page);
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
  o.rows = all('.rmain').map(e => { const q = s => e.querySelector(s), side = q('.rr'); return { row: r(e), tile: r(q('.ft')), texts: r(q('.rtx')), name: r(q('.rn')), facts: r(q('.rm')), side: side && r(side), star: side && side.querySelector('svg') ? r(side.querySelector('svg')) : null, time: side && side.querySelector(':scope>span:last-child') ? r(side.querySelector(':scope>span:last-child')) : null }; });
  const cap = one('.sh-cap'), more = one('#favMore');
  if (cap) o.caption = { inner: inner(cap), title: r(cap.querySelector('.h-cap')), word: longest(cap.querySelector('.h-cap')), button: more && r(more) };
  const field = one('.h-field');
  if (field) { const i = field.querySelector('input'); o.search = { field: r(field), input: r(i), min: getComputedStyle(field).minHeight, words: i.value ? 0 : wide(i, i.placeholder), room: i.clientWidth }; }
  const fab = one('#hFab');
  if (fab) { const m = document.querySelector('#hMain'), last = all('#hMain .rrow, #hFirst p').pop(); o.fab = { open: r(fab.querySelector('#openBtn')), neu: r(fab.querySelector('#newBtn')), min: getComputedStyle(fab.querySelector('#openBtn')).minHeight, last: last && r(last), atEnd: m.scrollTop >= m.scrollHeight - m.clientHeight - 1 }; }
  const tiles = one('.h-tiles');
  if (tiles) o.first = { box: r(tiles), fan: getComputedStyle(tiles.firstElementChild).position === 'absolute', sheets: all('.h-tiles i').map(r), tags: all('.h-tiles b').map(r) };
  const acts = one('.vd-acts');
  if (acts && acts.children.length === 2) o.buttons = { inner: inner(acts), a: r(acts.children[0]), b: r(acts.children[1]), lines: [...acts.children].map(lines), words: [...acts.children].map(b => b.textContent.trim().split(/\s+/).length) };
  const dlg = one('.dlg');
  if (dlg) o.dialog = { box: r(dlg), scrolls: dlg.scrollHeight > dlg.clientHeight + 1, pad: parseFloat(getComputedStyle(dlg.parentNode).paddingLeft), sheet: dlg.classList.contains('act-sheet'),
    title: one('.act-sheet h2') && { ...r(one('.act-sheet h2')), lines: lines(one('.act-sheet h2')) }, clear: one('.vd-clr') && r(one('.vd-clr')), input: one('.vd-in input') && { ...r(one('.vd-in input')), min: getComputedStyle(one('.vd-in input')).minHeight } };
  const toast = one('.toast');
  if (toast) o.toast = { box: r(toast), action: toast.querySelector('.tact') && r(toast.querySelector('.tact')) };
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
  for (const d of m.dots) if (!at100.dots.includes(d)) { if (!DOTS.test(d)) say(`${d} ends in "…" now and did not at 100 %`); else if (/#hq/.test(d)) met('search: the placeholder ends in …'); }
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
  /* recent row: star and time under the facts when the texts would keep less than half of the row */
  for (const [i, w] of m.rows.entries()) {
    const high = Math.max(56, w.tile.h + 20);
    if (w.row.h < high - .1) say(`row ${i} is ${w.row.h} high: less than ${high}`);
    if (!near((w.tile.t + w.tile.b) / 2, (w.row.t + w.row.b) / 2)) say(`the tile of row ${i} is not in the middle of its row`);
    if (!near(w.tile.l, w.row.l + 12, .1) || !near(w.texts.l, w.tile.r + 12, .1)) say(`row ${i}: the tile is at ${w.tile.l - w.row.l}, the texts ${w.texts.l - w.tile.r} after it`);
    if (!w.side) { if (!near(w.texts.r, w.row.r - 14, .1)) say(`row ${i} has nothing at its side and its texts end ${w.row.r - w.texts.r} before its edge`); continue; }
    const under = w.side.t >= w.facts.b - .5, room = w.row.w - (w.texts.l - w.row.l) - 14 - 12 - w.side.w, close = Math.abs(room - w.row.w / 2) < .6;
    if (!close && under !== (larger && room < w.row.w / 2)) say(`row ${i}: star and time are ${under ? 'under' : 'beside'} the texts, which would have ${room} of ${w.row.w}`);
    if (under) {
      met('row: star and time under the facts');
      if (!near(w.side.l, w.texts.l, .1)) say(`row ${i}: the line of the time starts at ${w.side.l}, the texts at ${w.texts.l}`);
      if (!near(w.side.t, w.facts.b + 1)) say(`row ${i}: the line of the time is ${w.side.t - w.facts.b} under the facts, not 1`);
      if (!near(w.texts.r, w.row.r - 14, .1)) say(`row ${i}: the texts end ${w.row.r - w.texts.r} before the row's edge, not 14`);
      if (w.star && w.time && !(w.star.r <= w.time.l)) say(`row ${i}: the star is not before the time`);
    } else {
      if (larger) met('row: star and time beside the texts');
      if (!near(w.side.r, w.row.r - 14, .1)) say(`row ${i}: the time ends ${w.row.r - w.side.r} before the row's edge, not 14`);
      if (!near((w.side.t + w.side.b) / 2, (w.row.t + w.row.b) / 2)) say(`row ${i}: the time is not in the middle of its row`);
    }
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
  }
  return bad;
}

/* Where a text may end in "…" with larger text although it does not at the normal size: where a longer one does so at the normal size too. The name and
   the facts of a row, the name under a cover (two lines), the name in the sheet, a name in its field (and its placeholder, the file's own name), and
   "Fayl oçiş", whose CSS has it for exactly this (the native button too). The one exception of the rules: the search field's placeholder. */
const DOTS = /^(span#rnf?\d+\.rn|span#rmf?\d+\.rm|span\.cov-n|h2#asName|input#hq|input#fnIn|button#openBtn\.fab-open span|h2|input)$/;          // the last two: the sheet and the field of the test with other content
/* What the judge leaves to a person ("look"), looked at once and written down: a line that is not here fails the test.
   "…": the name and the facts of a row, the name under a cover (two lines), the name in the sheet and the name field's placeholder end in
   one at the normal size too when they are long; the search field's placeholder is the one exception of the rules; "Fayl oçiş" has one in its CSS
   for exactly this (the native button too). A word broken because it is wider than its whole line: wherever words wrap. */
const SHORTENED = /^shortened: .* in (span#rnf?\d+\.rn|span#rmf?\d+\.rm|span\.cov-n|h2#asName|input#hq|input#fnIn)$/;
const looked = (line, root, open) => /^broken: /.test(line) || SHORTENED.test(line) || (root === '#homePane' && line === `shortened: "${open}" in span`);
/* the judge does not know that the mark stands beside the warning's words: it counts the whole cover as their room. rules() does it right. */
const IGNORE = [/^broken word: .* in span\.fwarn$/,
  // A tile with a picture: the picture covers the tile and with it the letters under it, at every size (.ft img{inset:0});
  // the letters are what shows when the picture cannot be drawn. The judge has taken letters under a picture for damage
  // since it was mended, when the tile is another size than at 100 %.
  /^overlap: "[^"]*" in span\.ft\.has-img and the picture img in span\.ft\.has-img /];

/** Every state, judged and measured, on a phone as given. Collects everything and fails once, with the whole list. */
async function run(page, { lang, width, height = 640, theme = 'light', android, scales = [.85, 1.3, 2], states = STATES.map(s => s[0]) }) {
  const bad = [], tag = [lang, height === 640 ? width : width + 'x' + height, theme, android && 'android' + android].filter(Boolean).join('-');
  await page.setViewportSize({ width, height });
  await page.emulateMedia({ colorScheme: theme });
  if (await page.evaluate(() => window.I18N.lang) !== lang) { await page.evaluate(l => window.I18N.setLang(l), lang); await page.waitForTimeout(120); }
  const open = await page.textContent('#openBtn span');
  for (const [name, enter, leave, each] of STATES.filter(s => states.includes(s[0]))) {
    const where = `${name} ${tag}`, root = await enter(page);
    await settled(page);
    if (SHOTS) await page.screenshot({ path: path.join(SHOTS, `${name}-${tag}-100.png`) });
    const r = await L.checkScreen(page, root, { scales, android, ignore: IGNORE, shot: SHOTS && (s => path.join(SHOTS, `${name}-${tag}-${Math.round(s * 100)}.png`)) });
    for (const [percent, v] of Object.entries(r)) {
      for (const l of v.problems) bad.push(`${where} ${percent} %: ${l}`);
      for (const l of v.look) if (!looked(l, root, open)) bad.push(`${where} ${percent} %: nobody has looked at this: ${l}`);
    }
    if (each) await each(page);
    const at100 = await page.evaluate(measure, root);
    bad.push(...rules(at100, at100, L.table(1, android), `${where} 100 %`));
    for (const s of scales) { await L.setPhone(page, s, { android }); if (each) await each(page); bad.push(...rules(await page.evaluate(measure, root), at100, L.table(s, android), `${where} ${Math.round(s * 100)} %`)); }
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
  for (const [width, height] of [[640, 320], [320, 300]]) bad.push(...await run(page, { lang: 'ru', width, height, scales: [2], states: ['sheet-fav', 'name-rename', 'dialog', 'toast-long', 'home', 'first-run'] }));
  await page.context().close();
  none(bad, 'low windows');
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

test('each rule was met in both of its forms: none of the checks above passed for want of a case', () => {
  for (const k of ['row: star and time under the facts', 'row: star and time beside the texts', 'caption: the button under it', 'caption: the button beside it', 'dialog: buttons one under the other', 'dialog: buttons side by side',
    'first run: the fan', 'first run: sheets side by side', 'warning: a word broken', 'warning: whole words', 'search: the placeholder ends in …', 'dialog: scrolls inside']) assert.ok(seen[k], `never met: ${k}`);
});
