'use strict';
/* The viewer at the phone's font sizes (docs/large-text.md): everything of the app's own interface that is on the screen while a
   document is open, for every kind of file.
   1. Each state is brought up and judged by tests/lib/textsize.js (nothing clipped, overlapping, off the screen, out of reach or smaller
      than at 100 %) at 130 and 200 % on a 320 and a 360 dp phone in the languages where the length of its words matters, in Uzbek at
      85 % and in the dark colours too, and at 200 % with the sizes of Android 7-13, which are the largest. Beside the judge runs a
      watcher for what it does not see: content wider than a box that scrolls, a new "…", a squeezed icon, letters on an icon.
   2. The layout rules, one test each: that a thing is where its rule puts it. Each fails when the rule's CSS is taken away.
   One page for the whole file: the font size, the language, the colours and the size of the screen change in place, as on a phone.
   LT_SHOTS=<folder> writes pictures (LT_SHOT_ONLY=<regular expression> says of what; default: Russian at 320 dp and Uzbek at 360 dp). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('./lib/app');
const { openNative } = require('./lib/native');
const L = require('./lib/textsize');

const SHOTS = process.env.LT_SHOTS, SHOT_ONLY = new RegExp(process.env.LT_SHOT_ONLY || 'ru-320-light|uz-360-light');
const PHONES = [[320, 640], [360, 740]];
const LANGS = ['uz', 'uzc', 'kaa', 'ru', 'en'];
const LONG = 'Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa)';
const T = { timeout: 300000 };

let browser, n, page;
before(async () => {
  app.requireBuild(); browser = await app.launch();
  n = await openNative(browser, { viewport: { width: 360, height: 740 }, seed: L.seed(1), reducedMotion: true });
  page = n.page;
  if (SHOTS) fs.mkdirSync(SHOTS, { recursive: true });
});
after(async () => { await browser.close(); });

/* ---------------- the phone ---------------- */
const frames = () => page.evaluate(() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))));
const setLang = code => page.evaluate(c => window.I18N.setLang(c), code);
const setDark = async dark => { if (await page.evaluate(d => { const m = d ? 'dark' : 'light', was = window.BitikTheme.mode; window.BitikTheme.set(m); return was !== m; }, dark)) await frames(); };
const setScreen = async (width, height) => { const v = page.viewportSize(); if (v.width !== width || v.height !== height) { await page.setViewportSize({ width, height }); await frames(); } };
/** Menu, dialogs and the find bar away; the document stays open. */
const tidy = () => page.evaluate(() => {
  for (let i = 0; i < 6 && document.querySelector('.dlg-back,.vsheet-back'); i++) window.bitikBack();
  if (!document.querySelector('#findBar').hidden) document.querySelector('#findClose').click();
  const t = document.querySelector('.toast'); if (t) t.hidden = true;
  if (document.activeElement) document.activeElement.blur();
});
/** As the app starts: 100 %, Uzbek, light, 360 dp. */
async function home() { await tidy(); await L.setPhone(page, 1); await setLang('uz'); await setDark(false); await setScreen(360, 740); page.errors.length = 0; }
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
 * five), phones (default 320 and 360 dp), dark (true: only dark, for what is there only then), ignore (as for checkScreen), leave(),
 * wider (a selector of what may be wider than its box, because it scrolls sideways at 100 % too).
 * Every language at 130 and 200 %; Uzbek also at 85 %; every language at 200 % with the sizes of Android 7-13 on the narrowest phone, and
 * Uzbek there in the other colours as well (they change no length).
 */
async function judge(states) {
  const bad = [];
  await learnShared();
  for (const lang of LANGS) {
    let first = true;
    for (const st of states) {
      if (!(st.langs || LANGS).includes(lang)) continue;
      if (first) { await tidy(); await setLang(lang); first = false; }
      await tidy(); if (await page.evaluate(() => window.BitikText.scale) !== 1) await L.setPhone(page, 1);
      await setDark(!!st.dark);
      if (st.arrange) await st.arrange();
      const phones = st.phones || PHONES, ignore = st.ignore || [];
      for (const [w, h] of phones) for (const dark of st.dark ? [true] : lang === 'uz' && w === phones[0][0] ? [false, true] : [false]) {
        await setScreen(w, h); await setDark(dark);
        const main = dark === !!st.dark, id = `${slug(st.what)}-${lang}-${w}-${dark ? 'dark' : 'light'}`;
        const shot = SHOTS && SHOT_ONLY.test(id) ? scale => path.join(SHOTS, `${id}-${Math.round(scale * 100)}.png`) : undefined;
        if (shot) { await L.setPhone(page, 1); await page.screenshot({ path: shot(1) }); }
        const note = ({ more, ...r }, android = '') => {
          const where = `${st.what} [${lang}, ${w} dp, ${dark ? 'dark' : 'light'}${android}] `;
          for (const [percent, { problems }] of Object.entries(r)) for (const l of problems)
            if (!(percent === '85' && (NARROWER.test(l) || lowerButton(l)))) bad.push(`${where}${percent} %: ${l}`);
          for (const l of more) bad.push(where + l);
        };
        note(await check(st.root, { scales: !main ? [2] : lang === 'uz' ? [.85, 1.3, 2] : [1.3, 2], ignore, shot, wider: st.wider }));
        if (main && w === phones[0][0]) note(await check(st.root, { scales: [2], android: 13, ignore, wider: st.wider, shot: shot && (() => shot(2).replace('.png', '-a13.png')) }), ', Android 13');
      }
      if (st.leave) await st.leave();
    }
  }
  await home();
  assert.deepEqual(bad, []);
}
const UZ = ['uz'], WORD = ['uz', 'ru'];          // one word on a button: the usual and the longest

/* The dialog and the button classes are shared pieces with rules of their own (docs/large-text.md): at large text the second button of a
   dialog goes under the first, and no button gets lower at 85 %. Until those rules are in this build, what the judge says about a .btn is
   not about the viewer; once they are, nothing is let through. A dialog made for the question is asked, once. */
let shared = null;
async function learnShared() {
  if (shared) return;
  const probe = fn => page.evaluate(fn);
  await page.evaluate(() => document.body.insertAdjacentHTML('beforeend', '<div class="dlg-back" id="sharedProbe"><div class="dlg vdlg"><div class="acts"><button class="btn">Bekor qiliş</button></div><div class="vd-acts"><button class="btn">Bekor qiliş</button><button class="btn primary">Saqlaş</button></div></div></div>'));
  const high = () => probe(() => document.querySelector('#sharedProbe .acts .btn').getBoundingClientRect().height);
  await L.setPhone(page, 1); const at100 = await high();
  await L.setPhone(page, .85); const at85 = await high();
  await L.setPhone(page, 2); const wrap = await probe(() => getComputedStyle(document.querySelector('#sharedProbe .vd-acts')).flexWrap === 'wrap');
  await L.setPhone(page, 1); await probe(() => document.querySelector('#sharedProbe').remove());
  shared = { wrap, keep: at85 > at100 - .5 };
}
const noButtons = line => !shared.wrap && /button\.btn/.test(line);
const lowerButton = line => !shared.keep && /^smaller: the control button(?!#editDone)\S*\.btn\b.* px high, /.test(line);          // the edit bar's button is the viewer's to keep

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
    { what: 'go to page', root: '.vdlg', arrange: () => menuRow('page'), ignore: noButtons, langs: UZ },
    { what: 'go to page, a wrong number', root: '.vdlg', arrange: wrong, ignore: noButtons },
    { what: 'file facts', root: '.vdlg', arrange: () => menuRow('info'), ignore: noButtons },
    { what: 'find bar, empty', root: '#findBar', arrange: () => find('') },
    { what: 'find bar, hits', root: '#findBar', arrange: () => find('a'), langs: UZ },
    { what: 'find bar, nothing found', root: '#findBar', arrange: () => find('zzzzqq'), langs: UZ },
    // a long file: the counter, and the same count as the value of a menu row
    { what: 'pdf page counter of a long file', root: '.pgwrap', arrange: () => pill('1024 / 2048'), langs: UZ },
    { what: 'pdf menu of a long file', root: '.vsheet', arrange: async () => { await pill('1024 / 2048'); await openMenu(); }, langs: WORD },
    // the phone lies on its side: menu and dialogs are higher than the screen and scroll; every row and button can be reached
    { what: 'pdf menu, lying', root: '.vsheet', arrange: openMenu, langs: WORD, phones: LYING },
    { what: 'go to page, lying', root: '.vdlg', arrange: wrong, ignore: noButtons, langs: WORD, phones: LYING },
    { what: 'file facts, lying', root: '.vdlg', arrange: () => menuRow('info'), ignore: noButtons, langs: WORD, phones: LYING },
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
     is broken, and is called broken although "it would fit": only on the narrowest phone at 200 % of Android 7-13, in Russian and Karakalpak. */
  const BESIDE_ICON = [/^broken word: .* in button#u(With|Share)\.btn/];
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
    return { left: p.left, right: p.right, high: p.height, top: document.querySelector('.rdpill').getBoundingClientRect().top, lines: new Set(bs.map(b => Math.round(b.top))).size, lastLine: end.bottom, host: document.querySelector('.docxhost').getBoundingClientRect().height };
  });
  const at100 = await state();
  assert.ok(at100.lines === 1 && at100.high === 56 && at100.lastLine <= at100.top, JSON.stringify(at100));
  for (const [scale, android, lines] of [[2, 15, 2], [2, 13, 3]]) {
    await L.setPhone(page, scale, { android }); await frames();
    const s = await state();
    assert.equal(s.lines, lines, `Russian at ${scale} on Android ${android}: ${JSON.stringify(s)}`);
    assert.ok(s.left >= 8 - .6 && s.right <= 312 + .6, `on the screen: ${JSON.stringify(s)}`);
    assert.ok(near((s.left + s.right) / 2, 160, 1), 'in the middle');
    assert.ok(s.lastLine <= s.top + .6, `the last line of the document ends at ${s.lastLine}, the switch begins at ${s.top}`);
    assert.equal(s.host, at100.host, 'the document itself is what it was');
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
  const bar = () => page.evaluate(() => { const q = s => document.querySelector(s).getBoundingClientRect(), t = document.querySelector('.editbar span'), s = q('.editbar span'), d = q('#editDone'), b = q('.editbar'); return { beside: d.left >= s.right, under: d.top >= s.bottom, right: b.right - 16 - d.right, words: s.height, all: t.scrollHeight, scrolls: getComputedStyle(t).overflowY, bar: b.height, table: q('#vbody').height }; });
  let b = await bar();
  assert.ok(b.beside && b.words >= b.all - 1, `at 100 %: ${JSON.stringify(b)}`);
  await L.setPhone(page, 2, { android: 13 }); b = await bar();
  assert.ok(b.under && near(b.right, 0), `the button at 200 %: ${JSON.stringify(b)}`);
  assert.ok(b.words <= 160 + .6 && b.all > b.words && b.scrolls === 'auto', `the words take a quarter of the screen at most and scroll: ${JSON.stringify(b)}`);
  assert.ok(b.table > 150, `${b.table} px are left for the table`);
  await setLang('uz'); await setScreen(360, 740); await L.setPhone(page, 1.3);
  await page.click('#editDone'); await page.click('#editBtn'); await page.waitForSelector('.editbar'); b = await bar();
  assert.ok(b.beside && near(b.right, 0), `with room, beside the words: ${JSON.stringify(b)}`);
  await page.click('#editDone');
  await home();
});

test('full screen: at any font size the bars are gone and come back', T, async () => {
  await home(); await n.open('qidiruv.docx'); await page.waitForSelector('.rdpill');
  const seen = () => page.evaluate(() => ['.v-top', '#findBar', '#vfoot', '.rdpill', '.editbar', '.cellbar'].filter(s => { const e = document.querySelector(s); return e && e.checkVisibility(); }));
  for (const scale of [1, 2]) {
    await L.setPhone(page, scale);
    assert.deepEqual(await seen(), ['.v-top', '.rdpill']);
    await page.mouse.click(180, 300); await page.waitForFunction(() => document.querySelector('#viewer').classList.contains('full'));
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
