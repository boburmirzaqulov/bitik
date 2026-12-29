'use strict';
/* The viewer at the phone's font sizes (docs/large-text.md): everything of the app's own interface that is on the screen while a
   document is open, for every kind of file.
   1. Each state is brought up and judged by tests/lib/textsize.js (nothing clipped, overlapping, off the screen, out of reach or smaller
      than at 100 %) at 130 and 200 % on a 320 and a 360 dp phone in the languages where the length of its words matters, at 115 % on
      the wider and 150 % on the narrower of them (a rule gives way at some step in between, and that is where it is wrong), in Uzbek at
      85 % and in the dark colours too, and at 200 % with the sizes of Android 7-13, which are the largest. Beside the judge runs a
      watcher for what it does not see: content wider than a box that scrolls, a new "…", a squeezed icon, letters on an icon.
   2. The layout rules, one test each: that a thing is where its rule puts it. Each fails when the rule's CSS is taken away.
   3. What must not happen at 100 %: nothing is written into the document, no control is higher than its words make it, whatever
      font draws them, and every rule that applies is the one of 3.11.0: the text of the style sheet is compared with it
      (tests/lib/css-at-100.js), and at the end every state of the viewer is laid out with that sheet on a phone's screen (tests/lib/at-100.js).
   One page for the whole file: the font size, the language, the colours and the size of the screen change in place, as on a phone.
   LT_SHOTS=<folder> writes pictures (LT_SHOT_ONLY=<regular expression> says of what; default: Russian at 320 dp and Uzbek at 360 dp). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('../lib/app');
const { openNative } = require('../lib/native');
const L = require('../lib/textsize');
const C = require('../lib/css-at-100');
const A = require('../lib/at-100');

const SHOTS = process.env.LT_SHOTS, SHOT_ONLY = new RegExp(process.env.LT_SHOT_ONLY || 'ru-320-light|uz-360-light');
const PHONES = [[320, 640], [360, 740]];
const LANGS = ['uz', 'uzc', 'kaa', 'ru', 'en'];
const LONG = 'Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa)';
const T = { timeout: 300000 };

let browser, n, page;
before(async () => {
  app.requireBuild(); browser = await L.launch();
  n = await openNative(browser, { viewport: { width: 360, height: 740 }, seed: L.seed(1), reducedMotion: true });
  page = n.page;
  if (SHOTS) fs.mkdirSync(SHOTS, { recursive: true });
});
after(async () => { await browser.close(); });

/* ---------------- the phone ---------------- */
const frames = () => page.evaluate(() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))));
const setLang = code => page.evaluate(c => window.I18N.setLang(c), code);
const setDark = async dark => { if (await page.evaluate(d => { const m = d ? 'dark' : 'light', was = window.BitikTheme.mode; localStorage.setItem('bitik.theme', m); window.dispatchEvent(new StorageEvent('storage', { key: 'bitik.theme', newValue: m })); return was !== m; }, dark)) await frames(); };
const setScreen = async (width, height) => { const v = page.viewportSize(); if (v.width !== width || v.height !== height) { await page.setViewportSize({ width, height }); await frames(); } };
/** Menu, dialogs and the find bar away; the document stays open. */
const tidy = () => page.evaluate(() => {
  for (let i = 0; i < 6 && document.querySelector('.dlg-back,.vsheet-back'); i++) window.bitikBack();
  if (!document.querySelector('#findBar').hidden) document.querySelector('#findClose').click();
  const t = document.querySelector('.toast'); if (t) t.hidden = true;
  if (document.activeElement) document.activeElement.blur();
});
/** As the app starts: no document, 100 %, Uzbek, light, 360 dp. The document goes too: one that a test left open, and scrolled, was the
 *  state the next test began in, and a test passed or failed by what had run before it (see `settled`). */
async function home() {
  await tidy();
  const open = await page.evaluate(() => { for (let i = 0; i < 8 && !document.querySelector('#viewer').hidden; i++) window.bitikBack(); return !document.querySelector('#viewer').hidden; });
  assert.equal(open, false, 'the document cannot be closed: a test left unsaved changes in it');
  await L.setPhone(page, 1); await setLang('uz'); await setDark(false); await setScreen(360, 740); page.errors.length = 0;
}
/** A tap on the document within 200 ms of a scroll ends that scroll and hides no bars (the app's rule, at every font size), and a
 *  document that opens where another was scrolled, or is sent to its end by a test, has just been scrolled. Before a tap that is to
 *  hide or show the bars. */
const settled = () => page.waitForTimeout(250);
const openMenu = async () => { await tidy(); await page.click('#moreBtn'); await page.waitForSelector('.vsheet-back.open .vs-row'); };
const menuRow = async id => { await openMenu(); await page.click(`.vs-row[data-row="${id}"]`); };
const rect = sel => page.evaluate(s => { const e = document.querySelector(s); if (!e || !e.getClientRects().length) return null; const r = e.getBoundingClientRect(); return { l: r.left, t: r.top, r: r.right, b: r.bottom, w: r.width, h: r.height }; }, sel);

/* ---------------- what the judge does not see ----------------
   Runs in the page while the judge changes the font size, and looks at the same root after each change, two frames later as the judge does:
     wider     the root or a box under it that scrolls has content wider than itself (a button pushed out sideways inside a menu
               that scrolls up and down: for the judge such a box "can be scrolled", so nothing in it is off the screen)
     "…"       a text that ends in "…" now and did not at 100 %
     icon      an icon, a switch or a picture that has another size than at 100 %: squeezed by the text beside it
     on icon   letters that lie on an icon
     cut       letters outside a box that cuts with clip-path or contain:paint
   allow: { wider, dots }: selectors of what may. Then window.__more() takes the listener away and answers with the lines. */
function watchMore([sel, allow]) {
  const root = document.querySelector(sel), ids = new WeakMap(); let n = 0;
  const id = e => { if (!ids.has(e)) ids.set(e, ++n); return ids.get(e); };
  const name = e => e.localName + (e.id ? '#' + e.id : '') + [...e.classList].map(c => '.' + c).join('');
  const seen = e => e.checkVisibility({ visibilityProperty: true });
  const short = t => '"' + t.replace(/\s+/g, ' ').trim().slice(0, 30) + '"';
  const look = () => {
    const o = { wider: new Map(), dots: new Map(), icon: new Map(), on: new Map(), cut: new Map() }, icons = [];
    for (const e of [root, ...root.querySelectorAll('*')]) {
      if (!seen(e)) continue;
      const c = getComputedStyle(e);
      if ((e === root || /auto|scroll/.test(c.overflowX + c.overflowY)) && e.scrollWidth - e.clientWidth > 1 && !(allow.wider && e.matches(allow.wider))) o.wider.set(id(e), [e.scrollWidth - e.clientWidth, `wider: what is in ${name(e)} is ${e.scrollWidth - e.clientWidth} px wider than it`]);
      const dots = (c.textOverflow === 'ellipsis' && c.overflowX !== 'visible' && e.scrollWidth > e.clientWidth) || (c.webkitLineClamp !== 'none' && e.scrollHeight > e.clientHeight + 1);
      if (dots && !e.matches('input,textarea') && !(allow.dots && e.matches(allow.dots))) o.dots.set(id(e), [0, `"…": ${short(e.textContent)} in ${name(e)} is shortened`]);
      // not the edit button's: where the bar has no room for its words, the button is the larger icon alone (the rule of the bar)
      if (e.matches('svg,img,canvas,.vs-sw,.spin') && !e.matches('#editBtn svg')) { const r = e.getBoundingClientRect(); icons.push([e, r]); o.icon.set(id(e), [0, `${Math.round(r.width * 10) / 10} × ${Math.round(r.height * 10) / 10}`, name(e) + ' in ' + name(e.parentElement)]); }
    }
    const w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT), g = document.createRange();
    for (let t; (t = w.nextNode());) {
      const e = t.parentElement; if (!t.data.trim() || !seen(e) || e.closest('svg,script,style')) continue;
      if (getComputedStyle(e).clipPath === 'inset(50%)') continue;          // for a screen reader only
      g.selectNodeContents(t);
      // what of the letters can be seen: a name that ends in "…" goes on, unseen, under what stands beside it
      const cuts = []; for (let p = e; p && p !== root.parentElement; p = p.parentElement) if (getComputedStyle(p).overflowX !== 'visible') cuts.push(p.getBoundingClientRect());
      for (const whole of g.getClientRects()) {
        const r = cuts.reduce((a, c) => ({ left: Math.max(a.left, c.left), right: Math.min(a.right, c.right), top: Math.max(a.top, c.top), bottom: Math.min(a.bottom, c.bottom) }), whole);
        if (r.right - r.left < 1 || r.bottom - r.top < 1) continue;
        for (const [i, q] of icons) if (!i.contains(e) && Math.min(Math.min(r.right, q.right) - Math.max(r.left, q.left), Math.min(r.bottom, q.bottom) - Math.max(r.top, q.top)) > 1.5) o.on.set(id(e) + ' ' + id(i), [0, `on icon: ${short(t.data)} in ${name(e)} lies on ${name(i)}`]);
        for (let p = e; p && p !== root.parentElement; p = p.parentElement) {
          const c = getComputedStyle(p); if (c.clipPath === 'none' && !/paint|strict|content/.test(c.contain)) continue;
          const q = p.getBoundingClientRect(), far = Math.max(q.left - r.left, r.right - q.right, q.top - r.top, r.bottom - q.bottom);
          if (far > 1) o.cut.set(id(e) + ' ' + id(p), [far, `cut: ${short(t.data)} in ${name(e)} is cut off by ${Math.round(far)} px at ${name(p)}`]);
        }
      }
    }
    return o;
  };
  const base = look(), found = [];
  const on = ev => requestAnimationFrame(() => requestAnimationFrame(() => {
    if (ev.detail.scale === 1) return;
    const now = look(), percent = Math.round(ev.detail.scale * 100) + ' %: ';
    for (const kind of ['wider', 'dots', 'on', 'cut']) for (const [k, [far, line]] of now[kind]) if (!base[kind].has(k) || far > base[kind].get(k)[0] + 1) found.push(percent + line);
    for (const [k, [, size, what]] of now.icon) if (base.icon.has(k) && base.icon.get(k)[1] !== size) found.push(`${percent}icon: ${what} is ${size}, ${base.icon.get(k)[1]} at 100 %`);
    for (const [k, [, , what]] of base.icon) if (!now.icon.has(k)) found.push(`${percent}icon: ${what} is gone`);
  }));
  document.addEventListener('bitik:text', on);
  window.__more = () => { document.removeEventListener('bitik:text', on); delete window.__more; return found; };
}
/* "…" only where there is one at 100 % (docs/large-text.md): name and facts in the bar are one line each, and so is a step of an archive's path */
const DOTS = '#vName,#vMeta,.crumbs button';
/** checkScreen, with the watcher beside it: { percent: { problems } } plus `more`, the watcher's lines. Options as for checkScreen, and wider. */
async function check(root, { wider, ...opts }) {
  if (await page.evaluate(() => window.BitikText.scale) !== 1) await L.setPhone(page, 1);
  await page.evaluate(watchMore, [root, { dots: DOTS, wider }]);
  let r; try { r = await L.checkScreen(page, root, opts); } finally { r = { ...r, more: await page.evaluate(() => window.__more()) }; }
  return r;
}

/* ---------------- the judge, over every phone ---------------- */
const slug = s => s.replace(/[^a-z0-9]+/gi, '-').replace(/^-|-$/g, '').toLowerCase();
/* At 85 % a button that is as wide as its word is narrower, as the word is: no rule can keep that. Heights are kept. */
const NARROWER = /^smaller: .* px wide, /;
/**
 * Judges states of the open document. A state: { what, root, arrange() }. arrange brings it up, and runs again after every change of the
 * language, because what the page wrote with T() keeps its language. Further: langs (where the length of the words matters: default all
 * five), phones (default 320 and 360 dp), dark (true: only dark, for what is there only then), ignore (as for checkScreen, or a function
 * of { lang, w, android } that answers such a list: for what is let through on one phone only), leave(), wider (a selector of what may
 * be wider than its box, because it scrolls sideways at 100 % too).
 * Every language at 130 and 200 %, at 115 % on the widest phone of the state and at 150 % on the narrowest; Uzbek also at 85 %; every
 * language at 200 % with the sizes of Android 7-13 on the narrowest phone, and Uzbek there in the other colours as well (they change
 * no length).
 */
async function judge(states) {
  const bad = [];
  for (const lang of LANGS) {
    let first = true;
    for (const st of states) {
      if (!(st.langs || LANGS).includes(lang)) continue;
      if (first) { await tidy(); await setLang(lang); first = false; }
      await tidy(); if (await page.evaluate(() => window.BitikText.scale) !== 1) await L.setPhone(page, 1);
      await setDark(!!st.dark);
      if (st.arrange) await st.arrange();
      const phones = st.phones || PHONES, ignore = (w, android = L.NEWEST) => typeof st.ignore === 'function' ? st.ignore({ lang, w, android }) : st.ignore || [];
      for (const [w, h] of phones) for (const dark of st.dark ? [true] : lang === 'uz' && w === phones[0][0] ? [false, true] : [false]) {
        await setScreen(w, h); await setDark(dark);
        const main = dark === !!st.dark, id = `${slug(st.what)}-${lang}-${w}-${dark ? 'dark' : 'light'}`;
        const shot = SHOTS && SHOT_ONLY.test(id) ? scale => path.join(SHOTS, `${id}-${Math.round(scale * 100)}.png`) : undefined;
        if (shot) { await L.setPhone(page, 1); await page.screenshot({ path: shot(1) }); }
        const note = ({ more, ...r }, android = '') => {
          const where = `${st.what} [${lang}, ${w} dp, ${dark ? 'dark' : 'light'}${android}] `;
          for (const [percent, { problems }] of Object.entries(r)) for (const l of problems)
            if (!(percent === '85' && NARROWER.test(l))) bad.push(`${where}${percent} %: ${l}`);
          for (const l of more) bad.push(where + l);
        };
        const scales = !main ? [2] : [...(lang === 'uz' ? [.85] : []), ...(w === phones[phones.length - 1][0] ? [1.15] : []), 1.3, ...(w === phones[0][0] ? [1.5] : []), 2];
        note(await check(st.root, { scales, ignore: ignore(w), shot, wider: st.wider }));
        if (main && w === phones[0][0]) note(await check(st.root, { scales: [2], android: 13, ignore: ignore(w, 13), wider: st.wider, shot: shot && (() => shot(2).replace('.png', '-a13.png')) }), ', Android 13');
      }
      if (st.leave) await st.leave();
    }
  }
  await home();
  assert.deepEqual(bad, []);
}
const UZ = ['uz'], WORD = ['uz', 'ru'];          // one word on a button: the usual and the longest

/* ---------------- PDF: the bar, the page counter, the menu, its dialogs, find ---------------- */
// the counter leaves after 2.5 s: its timer is taken away, so it stays
const pill = text => page.evaluate(t => { for (let i = setTimeout(() => {}); i > 0; i--) clearTimeout(i); const p = document.querySelector('#pgPill'); p.classList.add('show'); p.querySelector('#pgLbl').textContent = t; }, text);
const find = async q => { await menuRow('find'); await page.fill('#findIn', q); await page.waitForTimeout(350); await page.evaluate(() => { const t = document.querySelector('.toast'); if (t) t.hidden = true; }); };

const WIDE = [[420, 800], [800, 600]], LYING = [[640, 320]];
/* On a screen that is too narrow for its words at this font size the edit button is its icon, 42 px: that is the rule, and narrower than the words were */
const ICON_ONLY = [/^smaller: the control button#editBtn\S* .* is 42 px wide, /];
test('PDF: the bar, the page counter, the menu and what it opens, the find bar', T, async () => {
  await home(); await n.open('qidiruv.pdf', { name: LONG + '.pdf' });
  // a favourite has the two longest rows of the menu
  await menuRow('fav'); await page.click('.vdlg [data-a="ok"]'); await page.waitForFunction(() => !document.querySelector('.dlg-back'));
  const wrong = async () => { await menuRow('page'); await page.fill('#pgIn', '99'); await page.click('.vdlg [data-a="go"]'); await page.waitForSelector('#pgErr:not([hidden])'); };
  await judge([
    { what: 'pdf bar', root: '.v-top', langs: UZ },
    { what: 'pdf bar, wide', root: '.v-top', langs: UZ, phones: WIDE },
    { what: 'pdf page counter', root: '.pgwrap', arrange: () => pill('1 / 3'), langs: UZ },
    { what: 'pdf menu', root: '.vsheet', arrange: openMenu },
    { what: 'go to page', root: '.vdlg', arrange: () => menuRow('page'), langs: UZ },
    { what: 'go to page, a wrong number', root: '.vdlg', arrange: wrong },
    { what: 'file facts', root: '.vdlg', arrange: () => menuRow('info') },
    { what: 'find bar, empty', root: '#findBar', arrange: () => find('') },
    { what: 'find bar, hits', root: '#findBar', arrange: () => find('a'), langs: UZ },
    { what: 'find bar, nothing found', root: '#findBar', arrange: () => find('zzzzqq'), langs: UZ },
    // a long file: the counter, and the same count as the value of a menu row
    { what: 'pdf page counter of a long file', root: '.pgwrap', arrange: () => pill('1024 / 2048'), langs: UZ },
    { what: 'pdf menu of a long file', root: '.vsheet', arrange: async () => { await pill('1024 / 2048'); await openMenu(); }, langs: WORD },
    // the phone lies on its side: menu and dialogs are higher than the screen and scroll; every row and button can be reached
    { what: 'pdf menu, lying', root: '.vsheet', arrange: openMenu, langs: WORD, phones: LYING },
    { what: 'go to page, lying', root: '.vdlg', arrange: wrong, langs: WORD, phones: LYING },
    { what: 'file facts, lying', root: '.vdlg', arrange: () => menuRow('info'), langs: WORD, phones: LYING },
    { what: 'find bar, lying', root: '#findBar', arrange: () => find('a'), langs: UZ, phones: LYING },
  ]);
  assert.deepEqual(page.errors, []);
});

/* ---------------- Word: the reading switch, the menu with its switches ---------------- */
const sizes = async on => { if (await page.evaluate(() => document.querySelector('#rdSize').hidden) === on) await page.click('.rdaa'); };
test('Word: the bar with its edit button, the reading switch with its sizes, the menu with a switch', T, async () => {
  await home(); await n.open('qidiruv.docx', { name: LONG + '.docx' });
  await page.waitForSelector('.rdpill');
  await judge([
    { what: 'word bar', root: '.v-top', langs: UZ },
    { what: 'word bar, wide: the edit button has its words', root: '.v-top', phones: WIDE, ignore: ICON_ONLY, langs: WORD },
    { what: 'reading switch', root: '.rdpill', arrange: () => sizes(false) },
    { what: 'reading switch, the sizes', root: '.rdpill', arrange: () => sizes(true), langs: UZ },
    { what: 'word menu', root: '.vsheet', arrange: openMenu },
    { what: 'word menu at night', root: '.vsheet', arrange: openMenu, dark: true, langs: WORD },
  ]);
  // a .doc saved as a web page has the sizes only
  await n.open('lex.doc'); await page.waitForSelector('.rdpill');
  await judge([{ what: 'reading sizes alone', root: '.rdpill', arrange: () => sizes(true), langs: UZ }]);
  assert.deepEqual(page.errors, []);
});

/* ---------------- a spreadsheet: tabs, the cell bar, editing ---------------- */
test('Excel: the sheet tabs, the cell bar, editing with its bar, field and question', T, async () => {
  await home(); await n.open('kop-varaq.xlsx', { name: LONG + '.xlsx' });
  const cell = () => page.locator('table.grid td[data-a]').first().click();
  // the bar's words are written once, in the language of that moment: editing starts again
  const edit = async () => { if (await page.$('#editDone')) { await page.click('#editDone'); await page.waitForFunction(() => !document.querySelector('.editbar')); } await page.click('#editBtn'); await page.waitForSelector('.editbar'); };
  const discard = async () => { await page.locator('.dlg .acts button').nth(1).click(); await page.waitForFunction(() => !document.querySelector('.editbar,.dlg,.loading') && document.querySelector('table.grid')); await page.waitForTimeout(300); };
  await judge([
    { what: 'sheet bar', root: '.v-top', langs: UZ },
    { what: 'sheet tabs', root: '#vfoot', langs: UZ, wider: '.tabs' },          // a strip that scrolls sideways when there are many sheets
    { what: 'cell bar', root: '.cellbar', arrange: cell, langs: UZ },
    { what: 'edit bar', root: '.editbar', arrange: edit },
    { what: 'sheet bar while editing', root: '.v-top', arrange: edit, langs: UZ },
    { what: 'sheet bar while editing, wide: the button says "save"', root: '.v-top', arrange: edit, phones: WIDE, ignore: ICON_ONLY, langs: WORD },
    { what: 'edit bar, lying', root: '.editbar', arrange: edit, langs: WORD, phones: LYING },
    { what: 'cell bar while editing', root: '.cellbar', arrange: async () => { await edit(); await cell(); await page.waitForSelector('#cellIn'); }, langs: WORD },
    { what: 'unsaved changes', root: '.dlg', arrange: async () => { await edit(); await cell(); await page.fill('#cellIn', 'Yangi qiymat'); await page.click('#cellOk'); await page.click('#editDone'); await page.waitForSelector('.dlg'); }, leave: discard, langs: WORD },
  ]);
  assert.deepEqual(page.errors, []);
});

/* ---------------- text, JSON, HTML: the footer ---------------- */
test('text, JSON and HTML: the footer with its switches and the copy button', T, async () => {
  await home(); await n.open('qidiruv.txt', { name: LONG + '.txt' });
  await judge([{ what: 'text bar', root: '.v-top', langs: UZ }, { what: 'text footer', root: '#vfoot' }]);
  await n.open('data.json');
  await judge([{ what: 'json footer', root: '#vfoot' }]);
  await n.open('evil.html');
  await judge([{ what: 'html footer', root: '#vfoot', langs: WORD }]);
  assert.deepEqual(page.errors, []);
});

/* ---------------- a photo ---------------- */
test('a photo: the two buttons over it and its menu', T, async () => {
  await home(); await n.open('foto-kichik.jpg', { name: LONG + '.jpg' });
  await judge([{ what: 'photo bar', root: '.v-top', langs: UZ }, { what: 'photo menu', root: '.vsheet', arrange: openMenu, langs: WORD }]);
  assert.deepEqual(page.errors, []);
});

/* ---------------- an archive ---------------- */
test('an archive: the list, a folder in it, the path', T, async () => {
  await home();
  await judge([
    { what: 'archive', root: '#vbody', arrange: () => n.open('arxiv.zip', { name: LONG + '.zip' }) },
    { what: 'archive, a folder', root: '#vbody', arrange: async () => { await n.open('ichma-ich.zip', { name: LONG + '.zip' }); await page.locator('.arc-list li[data-dir]').first().click(); await page.waitForFunction(() => document.querySelectorAll('.crumbs button').length > 1); }, langs: WORD },
  ]);
  assert.deepEqual(page.errors, []);
});

/* ---------------- what cannot be shown ---------------- */
test('a password, a broken file, a kind that is not shown, sound and video: the cards', T, async () => {
  await home();
  /* A button with an icon: its words have the line beside the icon, which is 32 px shorter than the judge thinks. A word wider than that
     is broken, and is called broken although "it would fit": only on the narrowest phone at 200 % of Android 7-13, in Russian and
     Karakalpak, and only there is the line let through. */
  const BESIDE_ICON = ({ lang, w, android }) => w === 320 && android === 13 && (lang === 'ru' || lang === 'kaa') ? [/^broken word: .* in button#u(With|Share)\.btn/] : [];
  const card = (file, name) => async () => { await n.open(file, { name }); await page.waitForSelector('.info-card,.audio-card,.pw'); };
  await judge([
    { what: 'pdf password', root: '#pwForm', arrange: card('parol.pdf', LONG + '.pdf'), langs: UZ },
    { what: 'pdf password, wrong', root: '#pwForm', arrange: async () => { await card('parol.pdf')(); await page.fill('#pwIn', 'xato'); await page.press('#pwIn', 'Enter'); await page.waitForSelector('#pwForm span'); } },
    { what: 'broken file', root: '.info-card', arrange: card('buzuq.docx', LONG + '.docx'), ignore: BESIDE_ICON },
    // a name in one piece is wider than any line: it is broken where the line ends, which the judge calls a broken word for each part of it
    { what: 'broken file with a name in one piece', root: '.info-card', arrange: card('buzuq.docx', LONG.replace(/[^\p{L}\d]+/gu, '_') + '.docx'), langs: UZ, ignore: [/^broken word: /] },
    { what: 'a kind that is not shown', root: '.info-card', arrange: card('qidiruv.txt', 'Loyiha rejasi.mpp'), ignore: BESIDE_ICON },
    { what: 'sound that does not play', root: '.info-card', arrange: card('qidiruv.txt', 'Yozuv.mp3'), ignore: BESIDE_ICON },
    { what: 'video for the phone\'s player', root: '.audio-card', arrange: card('qidiruv.txt', LONG + '.mp4') },
  ]);
  // a note over a document: here what the browser says about a JSON file that is none (the file comes through the page's own file field)
  await page.setInputFiles('#fileIn', { name: 'sozlamalar.json', mimeType: 'application/json', buffer: Buffer.from('{ "til": "uz",, "mavzu": }') }); await page.waitForSelector('.note');
  await judge([{ what: 'note over a document', root: '.note', langs: WORD }]);
  assert.deepEqual(page.errors.filter(e => e.startsWith('error:')), [], 'the page says in the console what it could not open, and nothing else goes wrong');
});

/* ================= the layout rules, one by one (docs/large-text.md) =================
   What the judge cannot see: that a thing is where its rule puts it. Each of these fails when the rule's CSS is taken away. */
const near = (a, b, by = .6) => Math.abs(a - b) <= by;
/** Boxes of elements: { name: {l, t, r, b, w, h} }; a selector ending in "~text" is the element's letters rather than its box. */
const boxes = map => page.evaluate(map => Object.fromEntries(Object.entries(map).map(([k, sel]) => {
  const text = sel.endsWith('~text'), e = document.querySelector(text ? sel.slice(0, -5) : sel); if (!e) return [k, null];
  let r = e.getBoundingClientRect(); if (text) { const g = document.createRange(); g.selectNodeContents(e); r = g.getBoundingClientRect(); }
  return [k, { l: r.left, t: r.top, r: r.right, b: r.bottom, w: r.width, h: r.height }];
})), map);

test('a menu row: the value goes under the text when the text has no room in one line beside it; never at 100 %; a switch never moves', T, async () => {
  await home(); await n.open('qidiruv.pdf');
  const row = async () => { await openMenu(); return boxes({ row: '.vs-row[data-row="page"]', icon: '.vs-row[data-row="page"] .vs-ic', text: '.vs-row[data-row="page"] .vs-lbl~text', value: '.vs-row[data-row="page"] .vs-val~text' }); };
  // 200 % on the narrow phone, a long count: under the text, 2 px below it, where the text begins; the icon in the middle of the text
  await pill('1024 / 2048'); await setScreen(320, 640); await L.setPhone(page, 2);
  let b = await row();
  assert.ok(b.value.t >= b.text.b - 6, `the value is not under the text: ${JSON.stringify(b)}`);
  assert.ok(near(b.value.l, b.text.l), `the value begins at ${b.value.l}, the text at ${b.text.l}`);
  assert.ok(near((b.icon.t + b.icon.b) / 2, (b.text.t + b.text.b) / 2, 1), 'the icon is not in the middle of the text');
  assert.ok(b.value.r <= b.row.r - 18 + .6 && b.icon.l >= b.row.l + 18 - .6, 'inside the row\'s padding');
  const gap = await page.evaluate(() => { const r = document.querySelector('.vs-row[data-row="page"]'), l = r.querySelector('.vs-lbl').getBoundingClientRect(), v = r.querySelector('.vs-val').getBoundingClientRect(); return v.top - l.bottom; });
  assert.ok(near(gap, 2), `2 px between text and value, not ${gap}`);
  // a text that takes two lines by itself keeps its icon beside it (Russian, Android 7-13)
  await setLang('ru'); await L.setPhone(page, 2, { android: 13 });
  b = await row();
  assert.ok(b.text.h > 45 && b.icon.t > b.text.t && b.icon.b < b.text.b, `the icon is not beside a text of two lines: ${JSON.stringify(b)}`);
  assert.ok(b.value.t >= b.text.b - 6 && near(b.value.l, b.text.l));
  await setLang('uz');
  // a short count has room at 130 %: beside the text, as at 100 %
  await pill('1 / 3'); await setScreen(360, 740); await L.setPhone(page, 1.3);
  b = await row();
  assert.ok(b.value.l >= b.text.r && b.value.t < b.text.b, `a value that fits went under the text: ${JSON.stringify(b)}`);
  assert.ok(near(b.value.r, b.row.r - 18), 'and it stands at the right edge');
  // at 100 % nothing of this, however narrow: the text takes two lines and the value stays beside it
  await pill('1024 / 2048'); await setScreen(240, 640); await L.setPhone(page, 1);
  b = await row();
  assert.ok(b.text.h > 30 && b.value.l >= b.text.r - 1 && b.value.t < b.text.b, `at 100 %: ${JSON.stringify(b)}`);
  /* A value wider than a whole line (the count of a book of millions of pages; a common count in a window half a screen wide) is
     under the text, and wraps there: it stays inside the row's paddings and the menu does not scroll sideways. At 100 % it does
     not wrap, as it never did. */
  const wide = () => page.evaluate(() => { const r = document.querySelector('.vs-row[data-row="page"]'), v = r.querySelector('.vs-val'), g = document.createRange(), list = document.querySelector('.vs-rows'); g.selectNodeContents(v);
    return { lines: new Set([...g.getClientRects()].map(b => Math.round(b.top))).size, right: r.getBoundingClientRect().right - g.getBoundingClientRect().right, sideways: list.scrollWidth - list.clientWidth, wraps: getComputedStyle(v).whiteSpace }; });
  await pill('1000000 / 2000000'); await setScreen(320, 640); await L.setPhone(page, 2, { android: 13 }); await openMenu();
  let v = await wide();
  assert.ok(v.lines === 2 && v.right >= 18 - .6 && v.sideways <= 0, `a value wider than the line at 200 %: ${JSON.stringify(v)}`);
  await L.setPhone(page, 1); await openMenu(); v = await wide();
  assert.deepEqual([v.lines, v.wraps], [1, 'nowrap'], 'at 100 %: ' + JSON.stringify(v));
  // a switch: at the right edge and in the middle of its row, whatever the text does
  await setScreen(320, 640); await n.open('qidiruv.docx'); await setLang('ru');
  for (const scale of [1, 2]) {
    await L.setPhone(page, scale); await openMenu();
    b = await boxes({ row: '.vs-row[data-row="land"]', sw: '.vs-row[data-row="land"] .vs-sw', text: '.vs-row[data-row="land"] .vs-lbl~text' });
    assert.ok(near(b.sw.r, b.row.r - 18) && near((b.sw.t + b.sw.b) / 2, (b.row.t + b.row.b - 1) / 2, 1) && b.sw.w === 46, `the switch at ${scale}: ${JSON.stringify(b)}`);
    assert.ok(b.text.r <= b.sw.l - 14 + .6, `the text ends before the switch at ${scale}: ${JSON.stringify(b)}`);
  }
  await home();
});

test('the bar: the edit button has its words from 420 dp times what 14 sp grow by; the type tag goes when the name would have fewer than 8 letters', T, async () => {
  await home(); await n.open('qidiruv.txt', { name: LONG + '.txt' });
  const words = () => page.evaluate(() => document.querySelector('#editLbl').getBoundingClientRect().width > 2);
  for (const [scale, android] of [[1, 15], [.85, 15], [1.3, 15], [2, 15], [2, 13]]) {
    const limit = 420 * Math.max(1, L.table(scale, android)[14] / 14);
    await L.setPhone(page, scale, { android });
    await setScreen(Math.ceil(limit) + 1, 700); assert.equal(await words(), true, `${limit + 1} dp at ${scale} (Android ${android}): the words`);
    assert.deepEqual(await page.evaluate(() => { const b = document.querySelector('#editBtn').getBoundingClientRect(), m = document.querySelector('#moreBtn').getBoundingClientRect(); return [b.right <= m.left, m.right <= innerWidth]; }), [true, true]);
    await setScreen(Math.ceil(limit) - 2, 700); assert.equal(await words(), false, `${limit - 2} dp at ${scale} (Android ${android}): the icon alone`);
    assert.deepEqual(await page.evaluate(() => { const b = document.querySelector('#editBtn').getBoundingClientRect(); return [b.width, b.height]; }), [42, 42]);
  }
  /* At 100 % and below the screen alone decides, as in 3.11.0: the viewer is no container then and has no font size of its own (one
     that counted in the smaller letters of 85 % would give way at 357 dp, and decide nothing). From 420 dp the words, below it the icon. */
  for (const scale of [1, .85]) {
    await L.setPhone(page, scale);
    for (const [width, want] of [[480, true], [450, true], [420, true], [419, false], [400, false], [357, false], [356, false], [320, false]]) { await setScreen(width, 700); assert.equal(await words(), want, `${width} dp at ${scale}`); }
    assert.deepEqual(await page.evaluate(() => { const v = getComputedStyle(document.querySelector('#viewer')); return [v.containerType, v.containerName, v.fontSize === getComputedStyle(document.body).fontSize]; }), ['normal', 'none', true], 'at ' + scale);
  }
  await L.setPhone(page, 2);
  assert.deepEqual(await page.evaluate(() => { const v = getComputedStyle(document.querySelector('#viewer')); return [v.containerType, v.containerName, v.fontSize]; }), ['inline-size', 'viewer', L.table(2)[14] + 'px'], 'with larger text: a container that counts in the letters of the edit button');
  /* The tag: there while the name keeps 8 em beside it, gone when it would not; what the name has then is all that the tag left. */
  const bar = () => page.evaluate(() => {
    const tag = document.querySelector('#vTag'), tt = document.querySelector('.v-top .tt'), em = parseFloat(getComputedStyle(document.querySelector('#vName')).fontSize);
    const gone = getComputedStyle(tag).visibility === 'hidden', room = tt.clientWidth - parseFloat(getComputedStyle(tt).paddingLeft);
    return { gone, room: room / em, withTag: (room - (gone ? tag.offsetWidth + parseFloat(getComputedStyle(tt.parentNode).columnGap) : 0)) / em, name: document.querySelector('#vName').getBoundingClientRect().left - document.querySelector('#backBtn').getBoundingClientRect().right };
  });
  const seen = { gone: 0, there: 0 };
  for (const [file, name] of [['qidiruv.txt', LONG + '.txt'], ['qidiruv.pdf', LONG + '.pdf'], ['qidiruv.txt', 'Sahifa.xhtml']]) {
    await n.open(file, { name });
    for (const [scale, android] of [[1.15, 15], [1.3, 15], [1.5, 15], [2, 15], [2, 13]]) for (const width of [320, 360, 412, 600]) {
      await setScreen(width, 700); await L.setPhone(page, scale, { android }); await frames();
      const b = await bar(), where = `${name.slice(-9)} at ${scale} (Android ${android}), ${width} dp: ${JSON.stringify(b)}`;
      assert.equal(b.gone, b.withTag < 8, where);
      if (b.gone) assert.ok(b.name <= 8.5, 'the name begins where the tag was: ' + where);
      seen[b.gone ? 'gone' : 'there']++;
    }
  }
  assert.ok(seen.gone > 10 && seen.there > 10, JSON.stringify(seen));
  // the cases of the rule's text: 200 % on 320 dp showed "Taq…"; and never at 100 % or below, however little room there is
  await n.open('qidiruv.pdf', { name: LONG + '.pdf' }); await setScreen(320, 640); await L.setPhone(page, 2);
  assert.equal((await bar()).gone, true);
  const shown = await page.evaluate(() => { const e = document.querySelector('#vName'), full = e.textContent, c = document.createElement('canvas').getContext('2d'), s = getComputedStyle(e); c.font = `${s.fontWeight} ${s.fontSize} ${s.fontFamily}`; let k = 0; while (k < full.length && c.measureText(full.slice(0, k + 1) + '…').width <= e.clientWidth) k++; return k; });
  assert.ok(shown >= 8, `${shown} letters of the name are shown`);
  await n.open('qidiruv.txt', { name: LONG + '.txt' });
  await L.setPhone(page, 1); await frames(); let b = await bar(); assert.ok(!b.gone && b.withTag < 8, `at 100 %: ${JSON.stringify(b)}`);
  await L.setPhone(page, .85); await setScreen(280, 640); await frames(); b = await bar(); assert.ok(!b.gone && b.withTag < 8, `at 85 %: ${JSON.stringify(b)}`);
  // over a photo there is no tag to think about, and the next document has its own again
  await L.setPhone(page, 2); await n.open('foto-kichik.jpg'); await n.open('qidiruv.pdf', { name: 'a.pdf' }); await setScreen(800, 600); await frames();
  assert.equal((await bar()).gone, false);
  assert.deepEqual(page.errors, []);
  await home();
});

test('the find bar: a field with room for fewer than five letters gets a line of its own, counter and buttons under it at the right', T, async () => {
  await home(); await n.open('qidiruv.txt');
  const bar = () => boxes({ bar: '#findBar', field: '#findIn', count: '#findCnt', prev: '#findPrev', next: '#findNext', close: '#findClose' });
  const order = b => b.count.r <= b.prev.l && b.prev.r <= b.next.l && b.next.r <= b.close.l && near(b.close.r, b.bar.r - 16);
  await setScreen(320, 640); await find('a');
  let b = await bar();
  assert.ok(b.field.r <= b.count.l && near(b.field.t + b.field.h / 2, b.close.t + b.close.h / 2, 1) && order(b), `at 100 % one line: ${JSON.stringify(b)}`);
  const at100 = b;
  await L.setPhone(page, 1.3); b = await bar();
  assert.ok(b.field.b <= b.count.t && near(b.field.l, b.bar.l + 16) && near(b.field.r, b.bar.r - 16), `at 130 % the field has its own line: ${JSON.stringify(b)}`);
  assert.ok(order(b) && near(b.prev.t, b.next.t) && near(b.next.t, b.close.t), 'counter and buttons in their order, at the right edge');
  assert.ok(b.count.w >= at100.count.w, 'the counter keeps its room');
  // where there is room, one line as at 100 %: a wide screen at 200 %
  await setScreen(800, 600); await L.setPhone(page, 2); b = await bar();
  assert.ok(b.field.r <= b.count.l && b.field.t < b.count.b && order(b), `one line on a wide screen: ${JSON.stringify(b)}`);
  // the keyboard goes through them as they stand
  await setScreen(320, 640);
  await page.focus('#findIn'); const ids = [];
  for (let i = 0; i < 3; i++) { await page.keyboard.press('Tab'); ids.push(await page.evaluate(() => document.activeElement.id)); }
  assert.deepEqual(ids, ['findPrev', 'findNext', 'findClose']);
  /* The word in the empty field cannot wrap, and five letters of room are fewer than it has: where it is wider than the field it ends in
     "…" (the one new "…" that the rules allow) instead of being cut in the middle of a letter. Uzbek in Cyrillic at 115 % on 360 dp was
     2 px too wide: a small step, where the field is still in the line. */
  const word = () => page.evaluate(() => {
    const e = document.querySelector('#findIn'), c = getComputedStyle(e), k = document.createElement('canvas').getContext('2d'); k.font = `${c.fontWeight} ${c.fontSize} ${c.fontFamily}`;
    return { text: e.placeholder, wide: k.measureText(e.placeholder).width, room: e.clientWidth - parseFloat(c.paddingLeft) - parseFloat(c.paddingRight), ends: c.textOverflow };
  });
  await tidy(); await L.setPhone(page, 1); await setLang('uzc'); await find('');
  let cut = 0;
  for (const width of [360, 320]) for (const scale of [1.15, 1.3, 1.5, 2]) {
    await setScreen(width, 700); await L.setPhone(page, scale); const p = await word();
    if (p.wide > p.room) { cut++; assert.equal(p.ends, 'ellipsis', `${p.text} is ${p.wide} px wide in ${p.room} px at ${scale} on ${width} dp and is cut`); }
  }
  assert.ok(cut > 0, 'no font size at which the word is wider than the field: the test looks at nothing');
  await L.setPhone(page, 1); assert.equal((await word()).ends, 'clip', 'at 100 % the field is what it was');
  await home();
});

test('the page counter and the zoom percentage: no fixed height, and the percentage stays under the bar', T, async () => {
  await home(); await n.open('qidiruv.pdf', { name: LONG + '.pdf' }); await pill('1 / 3');
  const hud = () => page.evaluate(() => { const h = document.querySelector('#zHud'); h.textContent = '125%'; h.classList.add('show'); });
  await hud();
  for (const [scale, android] of [[.85, 15], [1, 15], [1.3, 15], [2, 15], [2, 13]]) {
    await L.setPhone(page, scale, { android });
    const b = await boxes({ bar: '.v-top', hud: '#zHud', pill: '#pgPill', label: '#pgLbl~text' });
    assert.ok(b.hud.t >= b.bar.b + 8, `the percentage at ${scale} (Android ${android}) is ${b.hud.t - b.bar.b} px under the bar`);
    if (scale === 1) assert.equal(b.hud.t, 72);
    assert.ok(b.pill.h >= 44 && b.label.t >= b.pill.t && b.label.b <= b.pill.b, `the counter at ${scale}: ${JSON.stringify(b)}`);
  }
  // 44 px is the least, not the height: a count of two lines (there is none; this is to see the rule) makes the counter higher
  await L.setPhone(page, 2); await page.evaluate(() => { document.querySelector('#pgLbl').innerHTML = '1024 /<br>2048'; });
  const two = await boxes({ pill: '#pgPill', label: '#pgLbl~text' });
  assert.ok(two.pill.h > 60 && two.label.t >= two.pill.t && two.label.b <= two.pill.b, JSON.stringify(two));
  await L.setPhone(page, 1);
  assert.equal(await page.evaluate(() => { document.querySelector('#pgLbl').textContent = '1 / 3'; return getComputedStyle(document.querySelector('#pgPill')).height; }), '44px');
  // what a screen reader is told beside it is not seen, and has the size it always had: the body's, also where #viewer has another for its own sums
  assert.equal(await page.evaluate(() => getComputedStyle(document.querySelector('#pgNow')).fontSize), '15px');
  await L.setPhone(page, 2); assert.equal(await page.evaluate(() => getComputedStyle(document.querySelector('#pgNow')).fontSize), L.table(2)[15] + 'px');
  await home();
});

test('with larger text no part of the viewer takes its size from #viewer: each has the body\'s, or one of its own', T, async () => {
  /* #viewer is 14 sp while the text is larger, to be asked how many letters of the edit button it is wide. What is in it must not
     inherit that: every direct child is named here with the size it has. A child that is not: give it the body's size in the list
     of web/index.html (beside the container), or a size of its own, and a line here. */
  const OWN = { 'v-top': 15, findbar: 15, vbody: 15, rdbar: 15, vfoot: 15, pgwrap: 15, editbar: 13.5, cellbar: 13.5, zhud: 17 };
  const parts = () => page.evaluate(() => [...document.querySelector('#viewer').children].map(e => [e.classList[0], parseFloat(getComputedStyle(e).fontSize)]));
  await home(); const seen = new Set();
  for (const [file, arrange] of [['qidiruv.pdf', () => find('a')], ['qidiruv.docx', () => page.waitForSelector('.rdpill')], ['data.json', null],
    ['kop-varaq.xlsx', async () => { await page.click('#editBtn'); await page.waitForSelector('.editbar'); await page.locator('table.grid td[data-a]').first().click(); await page.waitForSelector('#cellIn'); }]]) {
    await L.setPhone(page, 1); await n.open(file); if (arrange) await arrange();
    for (const [scale, android] of [[2, 15], [1.3, 13]]) {
      await L.setPhone(page, scale, { android });
      for (const [name, size] of await parts()) { seen.add(name); assert.equal(size, L.table(scale, android)[OWN[name]], `.${name} in ${file} at ${scale} (Android ${android})`); }
    }
    // ... and at 100 % and below, where #viewer has the body's size, the same sizes: none of this is needed, and none of it applies
    for (const scale of [1, .85]) { await L.setPhone(page, scale); for (const [name, size] of await parts()) assert.equal(size, Math.max(L.SMALLEST, L.table(scale)[OWN[name]]), `.${name} in ${file} at ${scale}`); }
    if (await page.$('#editDone')) { await page.click('#editDone'); await page.waitForFunction(() => !document.querySelector('.editbar')); }
  }
  assert.deepEqual([...seen].sort(), Object.keys(OWN).sort(), 'every part of the viewer was met');
  await home();
});

test('the reading switch: two lines where one has no room, inside the screen; the page ends later by what the switch is higher', T, async () => {
  await home(); await n.open('uzun.docx'); await page.waitForSelector('.rdpill');
  await setLang('ru'); await setScreen(320, 640);
  const state = () => page.evaluate(async () => {
    const v = document.querySelector('#vbody'), p = document.querySelector('.rdpill').getBoundingClientRect(), bs = [...document.querySelectorAll('.rdpill button')].filter(b => b.checkVisibility()).map(b => b.getBoundingClientRect());
    v.scrollTop = v.scrollHeight; await new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r)));
    const w = document.createTreeWalker(document.querySelector('.docxhost article:last-of-type') || document.querySelector('.docxhost'), NodeFilter.SHOW_TEXT); let last = null; for (let t; (t = w.nextNode());) if (t.data.trim()) last = t;
    const g = document.createRange(); g.selectNodeContents(last); const rs = g.getClientRects(), end = rs[rs.length - 1];
    return { left: p.left, right: p.right, high: p.height, top: document.querySelector('.rdpill').getBoundingClientRect().top, lines: new Set(bs.map(b => Math.round(b.top))).size, lastLine: end.bottom, host: document.querySelector('.docxhost').getBoundingClientRect().height,
      wide: bs.map(b => b.width), low: Math.min(...bs.map(b => b.height)), line: document.querySelector('.rdsep').checkVisibility(), under: getComputedStyle(document.querySelector('.zwrap')).marginBottom };
  });
  const at100 = await state();
  assert.ok(at100.lines === 1 && at100.high === 56 && at100.lastLine <= at100.top, JSON.stringify(at100));
  assert.ok(at100.line && at100.under === '0px', `at 100 % the line between the two groups is there, and nothing is under the page: ${JSON.stringify(at100)}`);
  /* Two lines, the two views in the first and Aa in the second: also with the sizes of Android 7-13, where the views took a line each
     (three lines, a quarter of the screen) until their side paddings gave way to their words. */
  for (const [scale, android, lines] of [[1.5, 15, 2], [2, 15, 2], [2, 13, 2]]) {
    await L.setPhone(page, scale, { android }); await frames();
    const s = await state();
    assert.equal(s.lines, lines, `Russian at ${scale} on Android ${android}: ${JSON.stringify(s)}`);
    assert.ok(s.left >= 8 - .6 && s.right <= 312 + .6, `on the screen: ${JSON.stringify(s)}`);
    assert.ok(near((s.left + s.right) / 2, 160, 1), 'in the middle');
    assert.ok(s.lastLine <= s.top + .6, `the last line of the document ends at ${s.lastLine}, the switch begins at ${s.top}`);
    assert.equal(s.host, at100.host, 'the document itself is what it was');
    assert.equal(s.under, s.high - 56 + 'px', 'the page ends later by what the switch is higher than its one line');
    // nothing to tap is smaller than at 100 %; the line that stood between the groups is not left alone at the end of a line
    assert.ok(s.low >= 46 && s.wide.every((w, i) => w >= at100.wide[i] - .01), `the buttons at ${scale}: ${JSON.stringify(s.wide)}, at 100 %: ${JSON.stringify(at100.wide)}`);
    assert.equal(s.line, false, 'the line between the groups is shown where the groups stand one under the other');
  }
  // the paddings give way by and by: a button is never narrower than at the step before
  for (const lang of ['ru', 'kaa', 'uz']) {
    await setLang(lang); await L.setPhone(page, 1); let before = (await state()).wide;
    for (const [scale, android] of [[1.15, 15], [1.3, 15], [1.5, 15], [2, 15], [2, 13]]) {
      await L.setPhone(page, scale, { android }); const now = (await state()).wide;
      assert.ok(now.slice(0, 2).every((w, i) => w >= before[i] - .01), `${lang} at ${scale} (Android ${android}): ${JSON.stringify(now)} after ${JSON.stringify(before)}`);
      before = now;
    }
  }
  // Uzbek on a 360 dp phone has room in one line at 200 %: nothing more under the page
  await setLang('uz'); await setScreen(360, 740); await L.setPhone(page, 2); await frames();
  const one = await state();
  assert.ok(one.lines === 1 && one.high === 56, JSON.stringify(one));
  assert.equal(await page.evaluate(() => getComputedStyle(document.querySelector('.zwrap')).marginBottom), '0px');
  assert.deepEqual(page.errors, []);
  await home();
});

test('the footer of a JSON file: what has no room goes to the next line, the copy button to its right end', T, async () => {
  await home(); await n.open('data.json'); await setLang('ru'); await setScreen(320, 640);
  const foot = () => boxes({ foot: '#vfoot', first: '#vfoot .seg', second: '#vfoot .seg + .seg', copy: '#copyBtn' });
  let b = await foot();
  assert.ok(b.copy.t < b.first.b && b.second.t < b.first.b, 'at 100 % one line, as it was');
  for (const scale of [1.3, 2]) {
    await L.setPhone(page, scale); b = await foot();
    assert.ok(b.copy.t >= b.first.b && near(b.copy.r, b.foot.r - 16) && b.copy.l >= 16, `the copy button at ${scale}: ${JSON.stringify(b)}`);
    assert.ok(b.second.r <= b.foot.r - 16 + .6 && b.first.l >= 16 && b.foot.b <= 640, 'all of it on the screen');
  }
  // with room for all of it, one line and the button at the right end
  await setScreen(800, 600); b = await foot();
  assert.ok(b.copy.t < b.first.b && near(b.copy.r, b.foot.r - 16), JSON.stringify(b));
  await home();
});

test('file facts: in a dialog narrower than 17 letters a value stands under its name, in a wider one beside it', T, async () => {
  await home(); await n.open('qidiruv.pdf', { name: LONG + '.pdf' }); await setScreen(320, 640);
  const facts = async () => { await menuRow('info'); return boxes({ name: '.vd-facts dt', value: '.vd-facts dd', next: '.vd-facts dt:nth-of-type(2)', box: '.vd-facts' }); };
  let b = await facts();
  assert.ok(b.value.l > b.name.r && near(b.value.t, b.name.t, 3), 'at 100 % beside it');
  await L.setPhone(page, 2); b = await facts();
  assert.ok(near(b.value.l, b.name.l) && near(b.value.t - b.name.b, 2) && near(b.value.r, b.box.r) && near(b.next.t - b.value.b, 9), `at 200 %: ${JSON.stringify(b)}`);
  await setScreen(360, 740); await L.setPhone(page, 1.15); b = await facts();
  assert.ok(b.value.l > b.name.r, 'at 115 % on 360 dp there is room beside it');
  await home();
});

test('the bar over a table being edited: its button goes under the words when the longest has no room beside it, and long words scroll', T, async () => {
  await home(); await n.open('kop-varaq.xlsx'); await setLang('ru'); await setScreen(320, 640);
  await page.click('#editBtn'); await page.waitForSelector('.editbar');
  const bar = () => page.evaluate(() => { const q = s => document.querySelector(s).getBoundingClientRect(), t = document.querySelector('.editbar span'), s = q('.editbar span'), d = q('#editDone'), b = q('.editbar'); return { beside: d.left >= s.right, under: d.top >= s.bottom, right: b.right - 16 - d.right, words: s.height, all: t.scrollHeight, line: parseFloat(getComputedStyle(t).lineHeight), scrolls: getComputedStyle(t).overflowY, bar: b.height, table: q('#vbody').height }; });
  let b = await bar();
  assert.ok(b.beside && b.words >= b.all - 1, `at 100 %: ${JSON.stringify(b)}`);
  /* A quarter of the screen at most, in whole lines and a half: the last line that is seen is cut through its middle, which says that
     there is more (a cut between two lines looks like the end). On every screen and at every size at which the words are cut. */
  let cuts = 0;
  for (const [width, height] of [[320, 640], [360, 740], [412, 560]]) for (const [scale, android] of [[1.3, 15], [1.5, 15], [2, 15], [2, 13]]) {
    await setScreen(width, height); await L.setPhone(page, scale, { android }); b = await bar();
    const where = `${width} × ${height} at ${scale} (Android ${android}): ${JSON.stringify(b)}`;
    assert.ok(b.words <= height / 4 + .6 && b.scrolls === 'auto', 'no more than a quarter of the screen: ' + where);
    if (b.all > b.words + 1) { cuts++; assert.ok(near(b.words / b.line % 1, .5, .02) && b.words > b.line, 'cut in the middle of a line: ' + where); }
    else assert.ok(near(b.all, b.words, 1), 'what has room is shown whole: ' + where);
  }
  assert.ok(cuts >= 4, `the words were cut in ${cuts} cases only`);
  await setScreen(320, 640); await L.setPhone(page, 2, { android: 13 }); b = await bar();
  assert.ok(b.under && near(b.right, 0), `the button at 200 %: ${JSON.stringify(b)}`);
  assert.ok(b.all > b.words && b.scrolls === 'auto', `the words scroll: ${JSON.stringify(b)}`);
  assert.ok(b.table > 150, `${b.table} px are left for the table`);
  await setLang('uz'); await setScreen(360, 740); await L.setPhone(page, 1.3);
  await page.click('#editDone'); await page.click('#editBtn'); await page.waitForSelector('.editbar'); b = await bar();
  assert.ok(b.beside && near(b.right, 0), `with room, beside the words: ${JSON.stringify(b)}`);
  await page.click('#editDone');
  await home();
});

test('a table being edited keeps its rows: in a low window the words over it have a line and a half, and none while a cell is typed in', T, async () => {
  await home(); await n.open('kop-varaq.xlsx'); await setLang('ru');
  const edit = async () => { if (await page.$('#editDone')) { await page.click('#editDone'); await page.waitForFunction(() => !document.querySelector('.editbar')); } await page.click('#editBtn'); await page.waitForSelector('.editbar'); };
  const look = () => page.evaluate(() => {
    const q = s => { const e = document.querySelector(s); return e && e.checkVisibility() ? e.getBoundingClientRect() : null; }, v = q('#vbody'), t = document.querySelector('.editbar span'), w = q('.editbar span'), f = q('#cellIn'), d = q('#editDone');
    // the rows of the table that are seen whole between the bars: its first row is the letters of the columns
    const rows = [...document.querySelectorAll('table.grid tr')].map(r => r.getBoundingClientRect()).filter(r => r.height && r.top >= v.top - .5 && r.bottom <= v.bottom + .5).length;
    return { table: v.height, rows, words: w ? w.height : 0, all: t.scrollHeight, line: parseFloat(getComputedStyle(t).lineHeight), field: !!f && f.top >= 0 && f.bottom <= innerHeight && f.width > 40, button: !!d && d.top >= 0 && d.bottom <= innerHeight };
  });
  /* The keyboard takes the lower part of the window: 290 px of a 640 px screen, as much of a 740 px one; a phone on its side is low
     without it. typing: a cell has been tapped, its field is there. A phone on its side with a cell's field and no keyboard on the screen
     (one with keys is attached: the keyboard of the screen would leave 100 px, at any font size) has five bars in 320 px: there the row
     that is typed in and the letters above it are what is left, 59 px at the largest size (116 at 100 %); everywhere else two rows and more. */
  const CASES = [[320, 350, true], [320, 350, false], [640, 320, false], [640, 320, true], [360, 450, true], [412, 430, true]];
  for (const [width, height, typing] of CASES) for (const [scale, android] of [[1, 15], [1.3, 15], [2, 15], [2, 13]]) {
    await setScreen(360, 740); await L.setPhone(page, 1); await edit();          // editing starts again: no cell is chosen
    await setScreen(width, height); await L.setPhone(page, scale, { android });
    if (typing) { await page.locator('table.grid td[data-a]').first().click(); await page.waitForSelector('#cellIn'); await frames(); }
    const b = await look(), where = `${width} × ${height}${typing ? ', typing' : ''} at ${scale} (Android ${android}): ${JSON.stringify(b)}`;
    const least = width > height && typing ? 2 : 3;
    assert.ok(b.rows >= least, `the letters of the columns and ${least - 1} row(s) at least: ${where}`);
    assert.ok(b.button && (!typing || b.field), 'the button, and the field that is typed in, are on the screen: ' + where);
    if (scale === 1) { assert.ok(b.words >= b.all - 1 && b.words > 0, 'at 100 % the words are all there, as they were: ' + where); continue; }
    if (height > 430) assert.ok(b.words > b.line, 'a window that is not low keeps more than a line of the words: ' + where);
    else if (typing) assert.equal(b.words, 0, 'no words while a cell is typed in: ' + where);
    else assert.ok(b.words > 0 && b.words <= b.line * 1.5 + .6 && (b.all <= b.words + 1 || near(b.words / b.line, 1.5, .02)), 'a line and a half of the words at most: ' + where);
  }
  // the words are back when the cell is done with (its bar is put away with the field still in it)
  await setScreen(320, 350); await L.setPhone(page, 2, { android: 13 }); await edit();
  await page.locator('table.grid td[data-a]').first().click(); await page.waitForSelector('#cellIn'); assert.equal((await look()).words, 0);
  await page.click('#cellOk'); await frames(); assert.ok((await look()).words > 0, 'the words did not come back after the cell');
  await page.click('#editDone'); await page.waitForFunction(() => !document.querySelector('.editbar'));
  assert.deepEqual(page.errors, []);
  await home();
});

test('the buttons of the viewer\'s dialogs: side by side while both have room, else the second under the first, at the right edge, as wide as its words', T, async () => {
  await home(); await n.open('qidiruv.pdf'); await setScreen(320, 640);
  const acts = () => page.evaluate(() => {
    const a = document.querySelector('.vdlg .vd-acts').getBoundingClientRect();
    return [...document.querySelectorAll('.vdlg .vd-acts .btn')].map(b => { const r = b.getBoundingClientRect(), g = document.createRange(); g.selectNodeContents(b); const t = g.getBoundingClientRect(); return { l: r.left, r: r.right, t: r.top, b: r.bottom, h: r.height, right: a.right - r.right, left: r.left - a.left, before: t.left - r.left, after: r.right - t.right, lines: g.getClientRects().length }; });
  });
  for (const lang of ['ru', 'uzc', 'en']) {
    await setLang(lang);
    await L.setPhone(page, 1); await menuRow('page'); await page.waitForSelector('.vdlg');
    let [no, go] = await acts();
    assert.ok(no.r <= go.l && near(no.t, go.t) && near(go.right, 0), `${lang} at 100 %: side by side, as they were: ${JSON.stringify([no, go])}`);
    for (const [scale, android] of [[1.3, 15], [2, 15], [2, 13]]) {
      await L.setPhone(page, scale, { android }); [no, go] = await acts();
      const where = `${lang} at ${scale} (Android ${android}): ${JSON.stringify([no, go])}`;
      // the words of each in one line with the button's 16 px at either side: "Перейти" stood 4 px out of its button at both sides
      for (const b of [no, go]) assert.ok(b.lines === 1 && b.before >= 16 && b.after >= 16 && b.left >= -.6 && b.h >= 44, 'the words inside their button: ' + where);
      assert.ok(near(no.h, go.h), 'equally high: ' + where);
      if (no.t < go.t - 1) assert.ok(near(go.t - no.b, 8) && near(no.right, 0) && near(go.right, 0), 'one under the other, 8 px apart, both at the right edge: ' + where);
      else assert.ok(near(go.l - no.r, 8) && near(go.right, 0), 'side by side, 8 px apart: ' + where);
    }
    if (lang === 'ru') assert.ok(no.t < go.t - 1, 'Russian at 200 % of Android 7-13 on 320 dp: no room side by side');
  }
  await home();
});

/* ================= what must not happen at 100 % ================= */
/* Runs in the page: from now on, every change of a style attribute in #vbody (itself and all that is in it) and of the type tag's class.
   window.__writes() answers what came since it was last asked: [{ who, was, now }]. */
function watchWrites() {
  const log = [], name = e => e.id ? '#' + e.id : e.localName + [...e.classList].map(c => '.' + c).join('');
  const put = list => { for (const m of list) log.push({ who: name(m.target), was: m.oldValue, now: m.target.getAttribute(m.attributeName) }); };
  const mo = new MutationObserver(put);
  mo.observe(document.querySelector('#vbody'), { attributes: true, attributeFilter: ['style'], attributeOldValue: true, subtree: true });
  mo.observe(document.querySelector('#vTag'), { attributes: true, attributeFilter: ['class'], attributeOldValue: true });
  window.__writes = () => { put(mo.takeRecords()); return log.splice(0); };
  window.__writesOff = () => { mo.disconnect(); delete window.__writes; delete window.__writesOff; };
}
test('at 100 % the viewer\'s own code writes nothing into an open document; with larger text one margin for each new height of the reading switch', T, async () => {
  await home(); await page.evaluate(watchWrites);
  // two frames: what watches a size (ResizeObserver) has its say after the layout of a frame
  const writes = async () => { await frames(); await frames(); return page.evaluate(() => window.__writes()); };
  const names = style => (style || '').split(';').map(d => d.split(':')[0].trim()).filter(Boolean);
  const tap = async on => { await settled(); await page.mouse.click(160, 300); await page.waitForFunction(on => document.querySelector('#viewer').classList.contains('full') === on, on); await page.evaluate(() => { const t = document.querySelector('.toast'); if (t) t.hidden = true; }); await page.waitForTimeout(450); };
  const search = async () => { await find('xatbo'); await page.click('#findClose'); };
  try {
    /* ---- 100 % ---- */
    await n.open('uzun.docx'); await page.waitForSelector('.rdpill');
    let w = await writes();
    /* While it opens, the document is laid out: the column's width and zoom on its host, and how fingers move it on #vbody. Nothing else
       on #vbody, and no variable there (it would be inherited: every element of the document is styled again for each write, which made
       a long document stand still), nothing on the page's wrapper but its being shown, and the type tag is left alone. */
    assert.deepEqual(w.filter(m => m.who === '#vbody').flatMap(m => names(m.now)).filter(k => k !== 'touch-action'), [], JSON.stringify(w.filter(m => m.who === '#vbody')));
    assert.deepEqual(w.filter(m => /zwrap/.test(m.who)).map(m => m.now), [''], 'the wrapper of the page: ' + JSON.stringify(w));
    assert.deepEqual(w.filter(m => m.who === '#vTag'), []);
    // at rest, with the bars hidden and back (twice), searched, and closed: nothing at all
    await page.waitForTimeout(600); assert.deepEqual(await writes(), [], 'at rest');
    for (let i = 0; i < 2; i++) { await tap(true); assert.deepEqual(await writes(), [], 'the bars hidden'); await tap(false); assert.deepEqual(await writes(), [], 'the bars back'); }
    await search(); assert.deepEqual(await writes(), [], 'the find bar, with the reading switch hidden while its field is typed in');
    await page.click('#backBtn'); await page.waitForFunction(() => document.querySelector('#viewer').hidden);
    assert.deepEqual(await writes(), [], 'closed');
    // a Word file saved as a web page has the switch too (the sizes alone): the same
    await n.open('lex.doc'); await page.waitForSelector('.rdpill'); w = await writes();
    assert.deepEqual(w.filter(m => m.who === '#vbody' || /zwrap/.test(m.who) || m.who === '#vTag'), []);
    await tap(true); await tap(false); assert.deepEqual(await writes(), []);
    // the bar is measured when its size changes (fitBar): at 100 % that writes nothing either
    await setScreen(320, 640); await setScreen(800, 600); await setScreen(360, 740);
    assert.deepEqual((await writes()).filter(m => m.who === '#vbody' || /zwrap/.test(m.who) || m.who === '#vTag'), []);

    /* ---- 200 %, Russian on 320 dp: the switch has two lines, 48 px more than one ---- */
    await setLang('ru'); await setScreen(320, 640); await L.setPhone(page, 2); await writes();
    // under another name: the place where the same file was left a moment ago would be gone back to, and this is about its end
    await n.open('uzun.docx', { name: 'Uzun hujjat.docx' }); await page.waitForSelector('.rdpill'); w = await writes();
    const pill = () => page.evaluate(() => document.querySelector('.rdpill').offsetHeight);
    const margins = list => list.filter(m => /zwrap/.test(m.who) && (/margin/.test(m.was || '') || /margin/.test(m.now || ''))).map(m => m.now);
    const high = await pill(); assert.ok(high > 56, `the switch is ${high} px high`);
    assert.deepEqual(margins(w), [`margin-bottom: ${high - 56}px;`], 'written once, when the switch had its height');
    assert.deepEqual(w.filter(m => m.who === '#vbody').flatMap(m => names(m.now)).filter(k => k !== 'touch-action'), []);
    /* Hidden bars and the find field take the switch away. That is no new height: nothing is written, the margin stays, and a reader at
       the very end of the text is where they were when the bars are back (the page used to lose its margin, and the text moved). */
    const end = () => page.evaluate(async () => { const v = document.querySelector('#vbody'); v.scrollTop = v.scrollHeight; await new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))); return [v.scrollTop, v.scrollHeight]; });
    const atEnd = await end();
    await tap(true); assert.deepEqual(await writes(), [], 'the bars hidden at 200 %');
    assert.equal(await page.evaluate(() => document.querySelector('.zwrap').style.marginBottom), high - 56 + 'px');
    await tap(false); assert.deepEqual(await writes(), [], 'the bars back at 200 %');
    assert.deepEqual(await page.evaluate(() => { const v = document.querySelector('#vbody'); return [v.scrollTop, v.scrollHeight]; }), atEnd, 'the end of the text is where it was');
    await search(); assert.deepEqual(await writes(), [], 'the find bar at 200 %');
    // a new height, a new margin, once each: the text sizes in place of the two views are one line; the views again are two
    await sizes(true); assert.equal(await pill(), 56); assert.deepEqual(margins(await writes()), ['']);
    await sizes(false); assert.equal(await pill(), high); assert.deepEqual(margins(await writes()), [`margin-bottom: ${high - 56}px;`]);
    // the sizes of Android 7-13 are larger, the switch is as high: nothing
    await L.setPhone(page, 2, { android: 13 }); assert.equal(await pill(), high); assert.deepEqual(margins(await writes()), []);
    // back to 100 %: the margin goes, once; and nothing after
    await L.setPhone(page, 1); assert.deepEqual(margins(await writes()), ['']);
    await tap(true); await tap(false); assert.deepEqual(await writes(), []);
    assert.deepEqual(page.errors, []);
  } finally { await page.evaluate(() => window.__writesOff && window.__writesOff()); }
  await home();
});

test('at 100 % a button is as high as its words and its paddings, whatever font draws them; what keeps it from shrinking is there below 100 % only', T, () => wordsHigh());
/* On the page that `page` is: the test above on this file's page, and the last test of the file on the screens of phones. */
async function wordsHigh() {
  await home();
  /* The app's words are drawn with Golos Text, which comes with the app (web/fonts): on the phone as here. The phone's own font
     draws them until a face has arrived, for letters Golos has not, and for file names in other scripts: Roboto on most phones, whose
     line is 16 px at 14 px where Golos has 17. A least height that is "the height at 100 %", measured with Golos and written for every
     size, made a button 1 px higher there. Such a number belongs behind data-text="smaller" (docs/large-text.md, "Below 100 %"). Arimo
     and PT Sans come with the app too (for documents), so they are on every machine that runs this: the one has Roboto's line, the
     other a higher one. */
  const FONTS = [null, 'Arimo', '"PT Sans"'];
  const setFont = async f => {
    await page.evaluate(async f => {
      const root = document.documentElement; if (f) root.style.setProperty('--ui', f + ', sans-serif'); else root.style.removeProperty('--ui');
      if (f) await Promise.all([400, 500, 600, 700].map(w => document.fonts.load(`${w} 14px ${f}`, 'Tayyor Тугатиш Қидириш')));
      await document.fonts.ready;
    }, f);
    await frames();
  };
  const lineOf14 = () => page.evaluate(() => { const d = document.createElement('div'); d.style.cssText = 'position:absolute;visibility:hidden;font:14px var(--ui)'; d.textContent = 'Hg'; document.body.append(d); const h = d.getBoundingClientRect().height; d.remove(); return h; });
  /* Buttons that are their words and their paddings, nothing more. Of each: its box, its least height, and what is between its paddings
     beside the height of one line of its own font. */
  const SELS = ['.seg button', '.tabs button', '.crumbs button', '.editbar .btn'];
  const buttons = () => page.evaluate(sels => [...document.querySelectorAll(sels.join(','))].filter(e => e.checkVisibility()).map(e => {
    const c = getComputedStyle(e), r = e.getBoundingClientRect(), n = k => parseFloat(c[k]) || 0;
    const d = document.createElement('div'); d.style.cssText = 'position:absolute;visibility:hidden;white-space:nowrap'; d.style.font = c.font; d.textContent = e.textContent; document.body.append(d); const line = d.getBoundingClientRect().height; d.remove();
    return { what: sels.find(s => e.matches(s)) + ' "' + e.textContent.trim().slice(0, 12) + '"', high: r.height, least: c.minHeight, inside: r.height - n('paddingTop') - n('paddingBottom') - n('borderTopWidth') - n('borderBottomWidth'), line };
  }), SELS);
  const everything = () => page.evaluate(() => [...document.querySelectorAll('#viewer *')].map(e => { const r = e.getBoundingClientRect(); return [r.left, r.top, r.width, r.height].map(v => Math.round(v * 100) / 100).join(' '); }));
  const noLeast = on => page.evaluate(([on, sels]) => { const old = document.querySelector('#noLeast'); if (old) old.remove(); if (on) document.head.insertAdjacentHTML('beforeend', `<style id="noLeast">${sels.join(',')}{min-height:0!important}</style>`); }, [on, SELS]);
  const STATES = [
    ['the footer of a JSON file', () => n.open('data.json')],
    ['the tabs of a spreadsheet and the bar over it while it is edited', async () => { await n.open('kop-varaq.xlsx'); await page.click('#editBtn'); await page.waitForSelector('.editbar'); }, async () => { await page.click('#editDone'); await page.waitForFunction(() => !document.querySelector('.editbar')); }],
    ['the path in an archive', async () => { await n.open('ichma-ich.zip'); await page.locator('.arc-list li[data-dir]').first().click(); await page.waitForFunction(() => document.querySelectorAll('.crumbs button').length > 1); }],
  ];
  const lines = new Set(), seen = new Set();
  try {
    for (const [what, arrange, leave] of STATES) {
      await setFont(null); await L.setPhone(page, 1); await arrange();
      for (const font of FONTS) {
        await setFont(font); await L.setPhone(page, 1); lines.add(await lineOf14());
        const where = `${what}, drawn with ${font || 'the app\'s font'}`, at100 = await buttons();
        assert.ok(at100.length, 'no button in ' + what);
        for (const b of at100) {
          seen.add(b.what.split(' "')[0]);
          assert.match(b.least, /^(auto|0px)$/, `${b.what} has a least height at 100 %: ${where}`);
          assert.ok(near(b.inside, b.line, .01), `${b.what} is ${b.high} px high, with ${b.inside} px between its paddings, and a line of its words is ${b.line} px: ${where}`);
        }
        // and taking every least height away from them moves nothing on the screen: none of them rests on one
        const boxes100 = await everything(); await noLeast(true); await frames();
        assert.deepEqual(await everything(), boxes100, where);
        await noLeast(false);
        /* 85 %, the phone's "small": there, and only there, each has a least height, and with the app's font none is lower than at 100 %
           (the number is its height with that font; with another it is a floor near it). Above 100 % there is none again. */
        await L.setPhone(page, .85); const at85 = await buttons();
        assert.equal(await page.evaluate(() => document.documentElement.dataset.text), 'smaller');
        at85.forEach((b, i) => { assert.match(b.least, /^\d+px$/, `${b.what} has no least height at 85 %: ${where}`); if (!font) assert.ok(b.high >= at100[i].high, `${b.what} is ${b.high} px high at 85 %, ${at100[i].high} px at 100 %: ${where}`); });
        await L.setPhone(page, 1.3); for (const b of await buttons()) assert.match(b.least, /^(auto|0px)$/, `${b.what} has a least height at 130 %: ${where}`);
        await L.setPhone(page, 1);
      }
      await setFont(null); if (leave) await leave();
    }
  } finally { await noLeast(false); await setFont(null); }
  assert.deepEqual([...seen].sort(), [...SELS].sort(), 'every kind of button was looked at');
  assert.ok(lines.size >= 2, `the fonts have lines of ${[...lines]} px at 14 px: one font only says nothing`);
  await home();
  return [...lines];
}

test('the narrow bar is written twice in the CSS, for a narrow screen and for large text: both say the same', () => {
  const css = fs.readFileSync(path.join(__dirname, '..', '..', 'web', 'index.html'), 'utf8');
  const block = head => { const at = css.indexOf(head + '{'); assert.ok(at >= 0, head); let depth = 0, i = at + head.length; do { if (css[i] === '{') depth++; if (css[i] === '}') depth--; i++; } while (depth); return css.slice(at + head.length + 1, i - 1).trim().split('\n').map(l => l.trim()); };
  const media = block('@media (max-width:419.98px)'), container = block('@container viewer (max-width:29.99em)');
  assert.ok(media.length >= 7 && media.some(l => l.startsWith('#editBtn{')) && media.some(l => l.startsWith('#vTag{')), media.join('\n'));
  assert.deepEqual(container, media);
});

test('at 100 % the rules of the whole page and the style="..." that its scripts write are those of 3.11.0', () => {
  /* The source is read: what is not behind :root[data-text="larger"] or "smaller" (or in a container query for a container that is
     one with larger text only) is the text of 3.11.0. tests/lib/css-at-100.js says why the text is compared and not only the boxes,
     and lists the differences that are allowed, each with its reason. */
  assert.deepEqual(C.check('web/index.html'), []);
  const text = C.read('web/index.html');
  for (const [change, message] of [
    // the two that the last review of 3.12.0 tried: they passed every test of the viewer then
    [s => s.replace('.seg button{border:0;background:none;padding:7px 11px;', '.seg button{border:0;background:none;padding:7px 12px;'), /\.seg button: "padding:7px 12px" applies at 100 % and is not in 3\.11\.0 \(there: "padding:7px 11px"\)/],
    [s => s.replace('.v-top .tt span{', '.v-top .tt span{padding-top:1px;'), /\.v-top \.tt span: "padding-top:1px" applies at 100 % and is not in 3\.11\.0/],
    // what 3.12.0 had until its last round: the viewer a container, with a font size of its own, at every text size
    [s => s.replace(':root[data-text="larger"] #viewer{container:viewer/inline-size;', '#viewer{container:viewer/inline-size;'), /the rule "#viewer \{container:viewer\/inline-size;font-size:var\(--sp14,14px\)\}" applies at 100 %[^]*@container viewer \(max-width:29\.99em\) #editBtn \{/],
    [s => s.replace(':root[data-text="larger"] .v-top,:root[data-text="larger"] .findbar,', '.v-top,:root[data-text="larger"] .findbar,'), /the rule "\.v-top,:root\[data-text="larger"\] \.findbar,.* \{font-size:var\(--sp15,15px\)\}" applies at 100 %/],
    // a container without a name is one that some rule may make at 100 %: its rules count
    [s => s.replace('@container viewer (max-width:29.99em){', '@container (max-width:29.99em){'), /the rule "@container \(max-width:29\.99em\) #vTag \{[^"]*" applies at 100 %/],
    // a rule for larger text without its mark, a least height read off a text, a sum that an old WebView cannot do
    [s => s.replace(':root[data-text="larger"] .vs-row .vs-val{white-space:normal}', '.vs-row .vs-val{white-space:normal}'), /the rule "\.vs-row \.vs-val \{white-space:normal\}" applies at 100 %/],
    [s => s.replace('.tabs button{border:1px solid var(--line);', '.tabs button{min-height:33px;border:1px solid var(--line);'), /\.tabs button: "min-height:33px" applies at 100 %/],
    [s => s.replace('.pill{display:inline-flex;align-items:center;gap:6px;', '.pill{display:inline-flex;align-items:center;gap:max(6px,calc(6px * var(--x14,1)));'), /\.pill: "gap:max\(6px,6px\)" applies at 100 %/],
    // a height that became a least height is allowed rule by rule, not as a kind; and a rule of 3.11.0 may not go
    [s => s.replace('.vs-sw{flex:none;width:46px;height:28px;', '.vs-sw{flex:none;width:46px;min-height:28px;'), /\.vs-sw: "min-height:28px" applies at 100 %/],
    [s => s.replace('.v-top .icon-btn{color:var(--ink)}\n', ''), /the rule "\.v-top \.icon-btn" of 3\.11\.0 is gone/],
    [s => s.replace('#viewer{position:relative}', '#viewer{position:relative;isolation:isolate}'), /#viewer: "isolation:isolate" applies at 100 %/],
    // what the native home page draws has no business here any more: a rule and a colour that nobody uses
    [s => s.replace('.v-top .icon-btn{', '.h-top{padding:0}\n.v-top .icon-btn{'), /"\.h-top" belongs to the home page/],
    [s => s.replace(':root{', ':root{--field:#fff;'), /"--field:#fff" belongs to the home page/],
    // a rule that 3.11.0 did not have is allowed as it stands, not for its name
    [s => s.replace('.toast.wide{width:max-content}', '.toast.wide{width:max-content;left:0}'), /the rule "\.toast\.wide \{width:max-content;left:0\}" applies at 100 %/],
    // what a script writes: a style in the HTML of a menu row, and of the page counter
    [s => s.replace('<span class="vs-lbl">', '<span class="vs-lbl" style="padding-top:1px">'), /style="padding-top:1px" is in the markup 1 time\(s\) more than in 3\.11\.0/],
    [s => s.replace('<button class="icon-btn" id="backBtn" aria-label="Orqaga" style="margin-left:-8px">', '<button class="icon-btn" id="backBtn" aria-label="Orqaga" style="margin-left:-7px">'), /style="margin-left:-8px" is in the markup 1 time\(s\) less than in 3\.11\.0/],
  ]) {
    const other = change(text);
    assert.notEqual(other, text, 'this change changes nothing: ' + change);
    assert.match(C.check('web/index.html', other).join('\n'), message);
  }
});

test('full screen: at any font size the bars are gone and come back', T, async () => {
  await home(); await n.open('qidiruv.docx'); await page.waitForSelector('.rdpill');
  const seen = () => page.evaluate(() => ['.v-top', '#findBar', '#vfoot', '.rdpill', '.editbar', '.cellbar'].filter(s => { const e = document.querySelector(s); return e && e.checkVisibility(); }));
  for (const scale of [1, 2]) {
    await L.setPhone(page, scale);
    assert.deepEqual(await seen(), ['.v-top', '.rdpill']);
    await settled(); await page.mouse.click(180, 300); await page.waitForFunction(() => document.querySelector('#viewer').classList.contains('full'));
    assert.deepEqual(await seen(), [], 'at ' + scale);
    assert.equal(await page.evaluate(() => document.querySelector('#vbody').getBoundingClientRect().height), 740, 'the document has the whole screen');
    await page.evaluate(() => { const t = document.querySelector('.toast'); if (t) t.hidden = true; });
    await page.waitForTimeout(400); await page.mouse.click(180, 300); await page.waitForFunction(() => !document.querySelector('#viewer').classList.contains('full'));
    await page.waitForTimeout(400);
  }
  assert.deepEqual(page.errors, []);
  await home();
});

/* ================= the watcher beside the judge finds what it is there for ================= */
test('the watcher: content wider than a box that scrolls, a new "…", a squeezed icon, letters on an icon, letters cut by clip-path', T, async () => {
  await home(); await n.open('qidiruv.txt');
  const probe = async (html, wider) => {
    await page.evaluate(h => document.body.insertAdjacentHTML('beforeend', `<div id="probe" style="position:fixed;inset:0;z-index:99;background:#fff;color:#000;font-size:var(--sp15,15px);padding:10px">${h}</div>`), html);
    try { return (await check('#probe', { scales: [2], wider })).more; } finally { await page.evaluate(() => document.querySelector('#probe').remove()); }
  };
  const row = '<span style="flex:none;white-space:nowrap">Tanlanganlarga qöşiş</span>';
  for (const [what, html, re] of [
    ['a button pushed out sideways in a list that scrolls up and down', `<div class="s" style="overflow-y:auto;height:200px"><div style="display:flex">${row}<button style="flex:none;font:inherit">Oçiş</button></div></div>`, /^200 %: wider: what is in div\.s is \d+ px wider than it$/],
    ['a label that ends in "…" now', '<div class="d" style="width:150px;overflow:hidden;white-space:nowrap;text-overflow:ellipsis">Tanlanganlarga</div>', /^200 %: "…": "Tanlanganlarga" in div\.d is shortened$/],
    ['an icon squeezed by its text', '<div style="display:flex;width:150px"><span style="flex:none;white-space:nowrap">Tanlangan</span><svg viewBox="0 0 24 24" style="width:24px;height:24px;min-width:0"></svg></div>', /^200 %: icon: svg in div is [\d.]+ × 24, 24 × 24 at 100 %$/],
    ['letters on an icon', '<div style="position:relative"><svg viewBox="0 0 24 24" style="position:absolute;left:150px;top:0;width:24px;height:24px"></svg><span>Tanlanganlarga</span></div>', /^200 %: on icon: "Tanlanganlarga" in span lies on svg$/],
    ['letters cut by clip-path', '<div class="c" style="width:150px;clip-path:inset(0);white-space:nowrap">Tanlanganlarga</div>', /^200 %: cut: "Tanlanganlarga" in div\.c is cut off by \d+ px at div\.c$/],
  ]) { const more = await probe(html); assert.ok(more.length === 1 && re.test(more[0]), `${what}: ${JSON.stringify(more)}`); }
  // and says nothing about a row that wraps, a name that ends in "…" at 100 % as well, or a strip that is there to be scrolled sideways
  assert.deepEqual(await probe(`<div style="overflow-y:auto;height:200px"><div style="display:flex;flex-wrap:wrap">${row}<button style="font:inherit">Oçiş</button></div></div><div style="width:150px;overflow:hidden;white-space:nowrap;text-overflow:ellipsis">Uzun bir sarlavha, 100 % da ham</div><div class="strip" style="overflow-x:auto;white-space:nowrap">${row.repeat(2)}</div>`, '.strip'), []);
  await home();
});

/* ================= the same on a phone's screen =================
   The page of this file has one px of the screen for each px of the CSS, where a line of words is a whole number of px high. A phone has
   2.625 or 3 (and more), and there a line is a fraction higher or lower: a sheet's tab is 32.33 px high, a step of a path 28.67. A least
   height read off this machine's whole numbers and written for every size made the buttons higher at 100 % on every phone, with the
   app's own font, and no comparison made here could see it. The last test of the file, in a browser of its own for each screen: the
   file's browser is closed first (one at a time: the machines that run this are small). */
test('on the screens of phones (2.625 and 3 px for one): at 100 % a button is as high as its words and its paddings, whatever font draws them', T, async () => {
  const { chromium } = require('playwright');
  await browser.close();
  for (const ratio of [2.625, 3]) {
    browser = await chromium.launch({ args: [...app.phoneArgs(ratio), `--blink-settings=minimumFontSize=${L.SMALLEST},minimumLogicalFontSize=${L.SMALLEST}`] });
    n = await openNative(browser, { viewport: { width: 360, height: 740 }, seed: L.seed(1), reducedMotion: true }); page = n.page;
    const lines = await wordsHigh();
    assert.ok(lines.some(l => l % 1), `on a screen of ${ratio} the lines of the fonts are ${lines} px at 14 px: none is a fraction, so this is not such a screen`);
    assert.deepEqual(page.errors, []);
    await browser.close();
  }
});

/* ================= 100 %: the viewer with the style sheet of 3.11.0 =================
   The rules that apply at 100 % are those of 3.11.0 up to what tests/lib/css-at-100.js allows (a height that became a least
   height, the mark, a rule for a container that is one with larger text only: the test above). Here every state of the viewer is
   laid out with exactly the style sheet of 3.11.0 in the place of today's and compared, box by box, with itself as it is: each
   kind of file with its bars, the find bar, the ⋮ menu, the dialogs, a table being edited, the reading view, full screen. With
   2.625 and 3 device px to the px and with Roboto as well as the interface's font: that is where a rule that is "equal at 100 %" on
   this machine is not (tests/lib/at-100.js). A browser of its own for each walk: the file's own was closed by the test before. */
test('at 100 % the viewer is laid out as with the style sheet of 3.11.0, in every state: 2.625 and 3 device px, two fonts', T, async () => {
  // (Two of the combinations of ratio, font and width that lib/at-100.js walks through when it is run by hand, where it also has
  // the real build of 3.11.0 to compare with: these keep the suite short and have both ratios and both fonts.)
  const base = A.baseVariants(), walked = [];
  for (const [dpr, width, font, lang] of [[2.625, 360, 'golos', 'uz'], [3, 320, 'roboto', 'ru']]) {
    const opts = { dpr, width, font, langs: [lang], dark: false, part: 'viewer' };
    const { now, was, differ } = await A.same(opts, { ...opts, variant: base });
    assert.equal(Object.keys(now).length, 37, Object.keys(now).join());
    assert.deepEqual(differ, [], `${width} px, ${dpr} device px to the px, ${font}`);
    assert.ok(Object.values(now).some(b => b.some(l => /\.(33|67|38|62)( |$)/.test(l))), 'no box with a third or an eighth of a px: is the pixel ratio the browser\'s own?');
    walked.push([opts, was]);
  }
  /* ... and the comparison notices the two rules that the last review of 3.12.0 changed, which no test of the viewer saw then:
     a step of a footer's switch 1 px wider on each side, and the facts under a file's name 1 px lower */
  const html = fs.readFileSync(path.join(app.ASSETS, 'index.html'), 'utf8');
  const bad = html.replace('.seg button{border:0;background:none;padding:7px 11px;', '.seg button{border:0;background:none;padding:7px 12px;').replace('.v-top .tt span{', '.v-top .tt span{padding-top:1px;');
  assert.ok(bad.length === html.length + 16, 'both rules are in the built page');
  const now = {}, [opts, was] = walked[0];
  await A.walk((n, b) => { now[n] = b; }, { ...opts, variant: { 'index.html': bad } });
  const found = A.diff(was, now);
  // the bar is there in every state but full screen (over a photo its words are there for a screen reader, in a box of 1 px); the
  // switch is in the footers of a text and a JSON file, where more boxes differ than the bar's three
  assert.equal(found.length, 36, found.join('\n') || 'nothing differs');
  assert.ok(!found.some(l => /^viewer: word, full screen /.test(l)), found.join('\n'));
  const count = name => +(/: (\d+) of /.exec(found.find(l => l.startsWith(`viewer: ${name} uz `)) || ': 0 of ')[1]);
  assert.ok(count('pdf') === 3 && count('json') > 3 && count('text') > 3, found.join('\n'));
});
