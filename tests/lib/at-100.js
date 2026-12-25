'use strict';
/* "At 100 % nothing changes" as a property of the LAYOUT, on a phone's screen: every box of every state of Settings, the language
   menu, Diagnostika, the licences page, the editor and the viewer (each kind of file with its bars, the find bar, the ⋮ menu, the
   dialogs, a table being edited, the reading view, full screen), as numbers that two builds, or a build and itself with the
   style sheet of 3.11.0 (lib/css-at-100.js, baseVariant), can be compared by.

   It is made as a phone lays out, because a browser's own way hides what a phone shows:
     - the device pixel ratio is the browser's own (--force-device-scale-factor; 2.625 and 3 are what phones of 420 and 480 dpi
       have). A line of 13 px letters is 15.6 px high and Chromium rounds that to whole DEVICE pixels: 16 px at one device px to
       the px, 15.67 at three. A tab is 33 px high on the machine that runs the tests and 32.67 on that phone, and a
       "min-height:33px" that changes nothing here makes every tab of that phone a third of a px higher, and the page being
       written lower. (A context's deviceScaleFactor does not do: it enlarges a layout that was made at one.) So the page takes its
       size from the window, and there is one browser for each width, height and ratio.
     - with the interface's font and with another (--ui set to Roboto, the phone's own font, which stands in where a letter is
       missing): another font has other line heights, and a number that was read off one is wrong for the other.

   For two builds (the comparison that the fix rounds after the reviews of 3.12.0 were accepted by; the full list of states, one
   file for each build, ratio and font; 22a5617 is 3.11.0 as released):
     git archive 22a5617 | tar -x -C /tmp/base && (cd /tmp/base && ln -s <repo>/libs libs && bash build.sh --assets)
     BITIK_ASSETS=/tmp/base/assets node tests/lib/at-100.js --dpr 3 --font roboto --out /tmp/base-3-roboto.json
     node tests/lib/at-100.js --dpr 3 --font roboto --out /tmp/head-3-roboto.json
     node tests/lib/at-100.js --diff /tmp/base-3-roboto.json /tmp/head-3-roboto.json
   (--part viewer: one part only. --sizes: with each box the font size that its element has, which the layout need not show.)
   (--scale 1.3 [--android 13] walks the same states at another font size of the phone: to see what a change did there.)
   (A difference that is not there in a second run is the browser's choice of a font for a sign the page's font lacks: see `same`.)
   Two things are meant to differ between 3.11.0 and now, and the walk sets them aside: the three texts of the licences page
   that were written in the old alphabet are measured with their old words (words: 'old'), and Diagnostika in a window too low for
   it has a name that ends in "(scrolls now)". */
const fs = require('fs');
const { chromium } = require('playwright');
const app = require('./app');
const { openNative } = require('./native');
const L = require('./textsize');
const C = require('./css-at-100');

const HIGH = 640;
/** A browser with a window of this size, the phone's way of drawing letters (lib/textsize.js, launch) and this many device px to the px. */
const launch = (dpr, width, height = HIGH) => chromium.launch({ args: [`--blink-settings=minimumFontSize=${L.SMALLEST},minimumLogicalFontSize=${L.SMALLEST}`, ...app.phoneArgs(dpr), `--window-size=${width},${height}`] });
const windowed = browser => ({ newContext: o => browser.newContext({ ...o, viewport: null }) });

/* Runs in the page: every box that is laid out, in the order of the page. Not the letters of the document being written (they are
   the document's: tests/textsize.test.js), not the inside of a picture. A document that the viewer shows is in it, with all its
   boxes. Classes are left out: 3.12.0 gave some elements a new one. sizes: with the font size of each element behind its box. */
function boxes(sizes) {
  const out = [];
  for (const e of document.body.querySelectorAll('*')) {
    if (/^(script|style|option)$/.test(e.localName) || (e.localName !== 'svg' && e.closest('svg')) || (e.id !== 'doc' && e.closest('#doc'))) continue;
    if (!e.checkVisibility()) continue;
    const r = e.getBoundingClientRect();
    out.push(`${e.localName}${e.id ? '#' + e.id : ''} ${r.x.toFixed(2)} ${r.y.toFixed(2)} ${r.width.toFixed(2)} ${r.height.toFixed(2)}${sizes ? ' ' + getComputedStyle(e).fontSize : ''}`);
  }
  return out;
}

/* The popovers of the editor: name -> [tab, what opens it, something to do before]. */
const POPS = {
  colour: ['home', '[data-act="color"]'], marker: ['home', '[data-act="hilite"]'], spacing: ['home', '[data-act="lineSpacing"]'],
  table: ['insert', '.big[data-act="table"]'], link: ['insert', '.big[data-act="link"]'], symbols: ['insert', '.big[data-act="symbols"]'],
  // the caret in a link: the form has a second, long button ("Havolani olib taşlaş")
  linked: ['insert', '.big[data-act="link"]', () => { const a = document.querySelector('#doc a') || (() => { const p = document.querySelector('#doc p'); p.insertAdjacentHTML('beforeend', ' <a href="https://example.uz">havola</a>'); return p.querySelector('a'); })(); const r = document.createRange(); r.selectNodeContents(a); r.collapse(true); const s = getSelection(); s.removeAllRanges(); s.addRange(r); document.dispatchEvent(new Event('selectionchange')); }],
  newDoc: ['file', '.big[data-act="newDoc"]'], margins: ['page', '[data-act="marginCustom"]'],
};
/** Opens a popover as a finger does. quiet: without the tap itself (see walk: a tap may push the ribbon aside on its way). */
async function openPop(page, name, { quiet = false } = {}) {
  const [tab, sel, first] = POPS[name];
  await page.click(`[data-tab="${tab}"]`);
  if (first) { await page.evaluate(first); await page.waitForTimeout(50); }
  await page.locator(sel).scrollIntoViewIfNeeded();
  if (quiet) await page.locator(sel).dispatchEvent('click'); else await page.click(sel);
  await page.waitForSelector('.pop');
}
const PICTURE = '<p><img src="data:image/svg+xml,%3Csvg xmlns=%22http://www.w3.org/2000/svg%22 width=%22200%22 height=%22120%22%3E%3Crect width=%22200%22 height=%22120%22 fill=%22%230F6E7A%22/%3E%3C/svg%3E" style="width:50%"></p>';
const TABS = ['file', 'home', 'insert', 'page', 'lang'];
const LONG = 'Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa)';          // a name that is longer than the viewer's bar
const JOURNAL = Array.from({ length: 14 }, (_, i) => `2026-12-25 10:${10 + i}  viewer.pdf  Error: Invalid PDF structure: the cross-reference table could not be read (${i})`).join('\n');

/**
 * Opens every state at 100 % in a window of width x height and hands each to `see(name, boxes)`.
 *   dpr      device px to the px (1, 2.625, 3)
 *   font     'golos' (the interface's own) or 'roboto'
 *   langs    default uz, ru, kaa
 *   part     'editor' | 'settings' | 'licences' | 'viewer' (default: all four)
 *   pointer  the editor under 'finger' and 'mouse' (default: both)
 *   dark     also the dark theme, where the texts are longest (default true)
 *   variant  file -> html: the page to serve in the place of the built one (baseVariant of lib/css-at-100.js)
 *   words    'old': the licences page with the three texts as 3.11.0 has them
 *   scale    the phone's font size, where it is not 100 %: to compare two builds at another size (what a change that is meant
 *            for 100 % only, or for one size only, did to the others); android: whose sizes (13, 14, 15)
 *   sizes    with each box the font size of its element (boxes)
 */
async function walk(see, { dpr = 1, width = 360, height = HIGH, font = 'golos', langs = ['uz', 'ru', 'kaa'], part, pointer = ['finger', 'mouse'], dark = true, variant, words, scale = 1, android, sizes = false } = {}) {
  const browser = await launch(dpr, width, height);
  try {
    const open = async (name, opts) => ready(await app.open(windowed(browser), name, { ...opts, seed: L.seed(scale, { android }) }), name);
    /* a page that has just been opened: the other build's page in its place where one is given, the window that was asked for, the font */
    const ready = async (page, name) => {
      if (variant && variant[name]) { await page.route(u => u.pathname === '/' + name, r => r.fulfill({ status: 200, body: variant[name], headers: { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-cache' } })); await page.reload(); await page.waitForTimeout(700); }
      const got = await page.evaluate(() => [innerWidth, innerHeight, devicePixelRatio]);
      if (got.join() !== [width, height, dpr].join()) throw new Error(`the page is ${got.join(' x ')}, not ${width} x ${height} x ${dpr}`);
      // DejaVu Sans after it: a sign that Roboto lacks (the arrows of find and replace) then comes from a font that is named, not
      // from the one the browser happens to find (see `same`)
      if (font === 'roboto') await page.evaluate(() => document.documentElement.style.setProperty('--ui', 'Roboto, "DejaVu Sans", sans-serif'));
      // The signs that the font lacks are drawn once before anything is measured: the first text with such a sign can be laid out
      // before the browser has the font for it, and stays as it was laid out (a band that is shown for the first time, in the
      // first language: later ones are laid out again when their words are put in).
      await page.evaluate(async () => {
        const e = document.createElement('div'); e.style.cssText = 'position:fixed;left:-2000px;top:0;white-space:nowrap;font-family:var(--ui)';
        e.innerHTML = '<span>↑ ↓ ✕ − + ǵ ʼ ʻ Ўз Öz ş ç ö ğ</span><b>↑ ↓ ✕ − + ǵ ʼ ʻ Ўз Öz ş ç ö ğ</b>'; document.body.appendChild(e); e.getBoundingClientRect();
        await document.fonts.ready; await new Promise(r => setTimeout(r, 300)); e.remove();
      });
      return page;
    };
    /* What a walk leaves behind and no build decides is set back before a state is looked at: how far the tabs and the list of
       Settings were pushed. A tap scrolls what it taps into view, and when the first try finds the page busy the next one puts it
       elsewhere: two walks of one build differed by that (the first tab at 0 px or at 16 px), and a popover is opened without
       the tap for the same reason. */
    const rest = page => page.evaluate(async () => {
      for (const [sel, side] of [['#tabs', 'scrollLeft'], ['#setMain', 'scrollTop']]) { const e = document.querySelector(sel); if (e) e[side] = 0; }
      const frame = () => new Promise(r => requestAnimationFrame(r)); for (let i = 0; i < 2; i++) { document.body.getBoundingClientRect(); await document.fonts.ready; await frame(); }
    });
    const look = async (page, name) => { await rest(page); see(`${name} ${width}x${height} @${dpr} ${font}`, await page.evaluate(boxes, sizes)); };
    const themes = dark ? ['light', 'dark'] : ['light'];
    const each = async (page, f) => { for (const theme of themes) { await page.emulateMedia({ colorScheme: theme }); for (const lang of theme === 'dark' ? langs.slice(0, 1) : langs) { await page.evaluate(l => I18N.setLang(l), lang); await f(`${lang}${theme === 'dark' ? ' dark' : ''}`); } } };

    if (!part || part === 'settings') {
      const page = await open('index.html', { bridge: true });
      await page.click('#setBtn');
      await each(page, async at => {
        await look(page, `Settings ${at}`);
        await page.click('#langRow'); await page.waitForSelector('.bk-langmenu'); await look(page, `language menu ${at}`); await page.keyboard.press('Escape');
        await page.click('#diagBtn'); await page.waitForSelector('.dlg.diag');
        // a journal of its own: the real one has the time of day in it
        for (const [what, text] of [['empty', ''], ['long', JOURNAL]]) {
          await page.evaluate(t => { document.querySelector('.diag-text').textContent = t; }, text);
          const fits = await page.evaluate(() => { const d = document.querySelector('.dlg.diag'), a = [...d.querySelectorAll('.diag-acts .btn')].pop(); return a.getBoundingClientRect().bottom <= d.getBoundingClientRect().bottom - 17; });
          await look(page, `Diagnostika ${what} ${at}${fits ? '' : ' (scrolls now)'}`);
        }
        await page.keyboard.press('Escape');
      });
      await page.context().close();
    }
    if (!part || part === 'licences') {
      const page = await open('licenses.html', {});
      if (words === 'old') await page.evaluate(() => { const set = (e, s) => { e.setAttribute('data-noi18n', ''); e.textContent = s; };
        set(document.querySelector('.top h1'), 'Ochiq kodli litsenziyalar'); set(document.querySelector('p.intro'), 'Bitik quyidagi ochiq kodli dasturlar va shriftlardan foydalanadi. Ularning mualliflariga rahmat.'); set(document.querySelectorAll('main h2')[1], 'Shriftlar'); });
      await each(page, async at => {
        await page.evaluate(() => { document.querySelector('details').open = false; }); await look(page, `licences ${at}`);
        await page.evaluate(() => { document.querySelector('details').open = true; }); await look(page, `a licence open ${at}`);
      });
      await page.context().close();
    }
    if (!part || part === 'viewer') {
      /* The viewer, with every kind of file handed to it as the phone hands it over (lib/native.js): a file from the phone can
         be a favourite and be sent on, so the ⋮ menu has all its rows. Reduced motion: a sheet is there at once. */
      const n = await openNative(windowed(browser), { seed: L.seed(scale, { android }), reducedMotion: true }), page = await ready(n.page, 'index.html');
      const tidy = () => page.evaluate(() => {
        for (let i = 0; i < 6 && document.querySelector('.dlg-back,.vsheet-back'); i++) window.bitikBack();
        if (!document.querySelector('#findBar').hidden) document.querySelector('#findClose').click();
        if (document.querySelector('#viewer').classList.contains('full')) window.bitikBack();
        const t = document.querySelector('.toast'); if (t) t.hidden = true;
        document.querySelector('#zHud').classList.remove('show');
        if (document.activeElement) document.activeElement.blur();
      });
      /* A document is drawn in steps (the slides of a presentation one after the other, a picture when it is decoded), and the page says
         "shown" before the last: the document is looked at when nothing has been added to it for a moment. */
      /* The document before stays on the page until the next one takes its place, and to a slow machine that wait can look over
         before it has begun: CI once measured the table in the place of the text after it (829 boxes, the table's). So what is on the
         page is marked, and the next document is there when the mark is gone. */
      const opened = async (file, opts) => {
        await page.evaluate(() => { for (const e of document.querySelector('#vbody').children) e.setAttribute('data-before', ''); });
        await n.open(file, opts);
        await page.waitForFunction(() => !document.querySelector('#vbody > [data-before], #vbody .loading'));
      };
      const show = async (file, opts) => {
        await opened(file, opts);
        await page.evaluate(async () => { const v = document.querySelector('#vbody'), count = () => v.getElementsByTagName('*').length + [...v.querySelectorAll('img')].filter(i => i.complete).length;
          for (let was = -1, same = 0, i = 0; same < 2 && i < 100; i++) { const now = count(); same = now === was ? same + 1 : 0; was = now; await new Promise(r => setTimeout(r, 60)); } });
      };
      const menu = async () => { await tidy(); await page.click('#moreBtn'); await page.waitForSelector('.vsheet-back.open .vs-row'); };
      const row = async id => { await menu(); await page.click(`.vs-row[data-row="${id}"]`); };
      const find = async q => { await row('find'); await page.fill('#findIn', q); await page.waitForTimeout(350); await page.evaluate(() => { const t = document.querySelector('.toast'); if (t) t.hidden = true; }); };
      // the page counter leaves by itself after 2.5 s: its timer is taken away, so it stays; the zoom percentage is shown as while zooming
      const counter = text => page.evaluate(t => { for (let i = setTimeout(() => {}); i > 0; i--) clearTimeout(i); const p = document.querySelector('#pgPill'); p.classList.add('show'); p.querySelector('#pgLbl').textContent = t; const h = document.querySelector('#zHud'); h.textContent = '125%'; h.classList.add('show'); }, text);
      const card = async (file, name) => { await opened(file, { name }); await page.waitForSelector('.info-card,.audio-card,.pw'); };
      const cell = () => page.locator('table.grid td[data-a]').first().click();
      await each(page, async at => {
        const see = async (what, arrange) => { await tidy(); if (arrange) await arrange(); await look(page, `viewer: ${what} ${at}`); };
        await show('qidiruv.pdf', { name: LONG + '.pdf' });
        await see('pdf'); await see('pdf, the page counter and the zoom percentage', () => counter('1024 / 2048'));
        await see('pdf, menu', menu); await see('pdf, go to a page', () => row('page'));
        await see('pdf, a page that is not there', async () => { await row('page'); await page.fill('#pgIn', '99'); await page.click('.vdlg [data-a="go"]'); await page.waitForSelector('#pgErr:not([hidden])'); });
        await see('pdf, the facts of the file', () => row('info')); await see('pdf, the name of a favourite', async () => { await row('fav'); await page.waitForSelector('.vdlg'); });
        await see('pdf, find', () => find('')); await see('pdf, find with hits', () => find('a')); await see('pdf, find with none', () => find('zzzzqq'));
        await show('qidiruv.docx', { name: LONG + '.docx' }); await page.waitForSelector('.rdpill');
        await see('word, reading view'); await see('word, the text sizes', () => page.click('.rdaa')); await see('word, menu', menu);
        // full screen: one tap on the document (not within 200 ms of a scroll, and the tap counts after 320 ms: it could be the first of two)
        await see('word, full screen', async () => { await page.waitForTimeout(250); await page.mouse.click(width / 2, Math.min(300, height / 2)); await page.waitForFunction(() => document.querySelector('#viewer').classList.contains('full')); });
        await see('word, page view', async () => { await page.click('.rdseg [data-m="page"]'); await page.waitForFunction(() => !document.querySelector('.docxhost').classList.contains('rd')); await page.waitForTimeout(400); });
        await page.click('.rdseg [data-m="read"]'); await page.waitForFunction(() => document.querySelector('.docxhost').classList.contains('rd'));
        await show('lex.doc'); await page.waitForSelector('.rdpill'); await see('word saved as a web page');
        await show('xat.rtf'); await see('rtf');
        await show('kop-varaq.xlsx', { name: LONG + '.xlsx' });
        await see('sheet'); await see('sheet, a cell', cell);
        await see('sheet being edited', async () => { await page.click('#editBtn'); await page.waitForSelector('.editbar'); });
        await cell(); await page.waitForSelector('#cellIn'); await look(page, `viewer: sheet being edited, a cell typed in ${at}`);
        await page.fill('#cellIn', 'Yangi qiymat'); await page.click('#cellOk'); await page.click('#editDone'); await page.waitForSelector('.dlg');
        await look(page, `viewer: sheet, unsaved changes ${at}`);
        await page.locator('.dlg .acts button').nth(1).click(); await page.waitForFunction(() => !document.querySelector('.editbar,.dlg,.loading') && document.querySelector('table.grid'));
        await show('qidiruv.txt', { name: LONG + '.txt' }); await see('text');
        await show('data.json'); await see('json');
        await show('evil.html'); await see('html');
        await show('taqdimot.pptx'); await see('slides');
        await show('foto-kichik.jpg', { name: LONG + '.jpg' });
        await see('photo'); await see('photo, menu', menu);
        await show('arxiv.zip', { name: LONG + '.zip' }); await see('archive');
        await show('ichma-ich.zip'); await page.locator('.arc-list li[data-dir]').first().click(); await page.waitForFunction(() => document.querySelectorAll('.crumbs button').length > 1); await see('archive, a folder');
        await card('parol.pdf', LONG + '.pdf'); await see('password');
        await see('password, a wrong one', async () => { await page.fill('#pwIn', 'xato'); await page.press('#pwIn', 'Enter'); await page.waitForSelector('#pwForm span'); });
        await card('buzuq.docx', LONG + '.docx'); await see('a broken file');
        await card('qidiruv.txt', 'Loyiha rejasi.mpp'); await see('a kind that is not shown');
        await card('qidiruv.txt', 'Yozuv.mp3'); await see('sound');
        await card('qidiruv.txt', LONG + '.mp4'); await see('video');
        // a note over a document: what the browser says about a JSON file that is none (through the page's own file field)
        await page.setInputFiles('#fileIn', { name: 'sozlamalar.json', mimeType: 'application/json', buffer: Buffer.from('{ "til": "uz",, "mavzu": }') }); await page.waitForSelector('.note'); await see('a note over a document');
        await tidy(); await page.evaluate(() => { for (let i = 0; i < 8 && !document.querySelector('#viewer').hidden; i++) window.bitikBack(); });
      });
      // a file that cannot be read, or JSON that is none, is said in the console: nothing else may go wrong
      const errors = page.errors.filter(e => e.startsWith('error:'));
      if (errors.length) throw new Error('the page had errors: ' + errors.join('; '));
      await page.context().close();
    }
    if (!part || part === 'editor') for (const how of pointer) {
      const page = await open('editor.html', { touch: how === 'finger', bridge: true });
      await page.evaluate(html => { const p = document.querySelector('#doc p'); p.insertAdjacentHTML('afterend', html); p.dispatchEvent(new Event('input', { bubbles: true })); }, PICTURE);
      await page.waitForTimeout(400);
      await each(page, async lang => {
        const at = `${lang} ${how}`;
        for (const tab of TABS) { await page.click(`[data-tab="${tab}"]`); await look(page, `tab ${tab} ${at}`); }
        await page.click('[data-tab="home"]'); await page.click('[data-act="find"]'); await page.fill('#findIn', 'a'); await page.waitForTimeout(350);
        await look(page, `find ${at}`); await page.click('[data-act="findClose"]');
        for (const pop of Object.keys(POPS)) { await openPop(page, pop, { quiet: true }); await look(page, `popover ${pop} ${at}`); await page.keyboard.press('Escape'); }
        await page.click('.top .bk-langbtn'); await page.waitForSelector('.bk-langmenu'); await look(page, `language menu of the editor ${at}`); await page.keyboard.press('Escape');
        await page.click('[data-tab="lang"]'); await page.click('[data-act="fixApos"]'); await page.waitForSelector('.toast:not([hidden])');
        await page.evaluate(() => { const t = document.querySelector('.toast'); t.textContent = window.T('Rasmni oçib bölmadi. PNG yoki JPG faylni tanlang.'); });
        await look(page, `toast ${at}`);
        await page.evaluate(() => { document.querySelector('.toast').hidden = true; document.querySelector('#doc img').click(); }); await page.waitForSelector('.imgbar');
        await look(page, `bar of a picture ${at}`);
        await page.evaluate(() => document.querySelector('#doc p').click());
      });
      if (page.errors.length) throw new Error('the page had errors: ' + page.errors.join('; '));
      await page.context().close();
    }
  } finally { await browser.close(); }
}

/** What differs between two walks ({ name: boxes }): [] when nothing does. A state that only one has is a difference. */
function diff(a, b, skip = () => false) {
  const out = [];
  for (const name of new Set([...Object.keys(a), ...Object.keys(b)])) {
    if (skip(name)) continue;
    const x = a[name], y = b[name];
    if (!x || !y) { out.push(`${name}: only in the ${x ? 'first' : 'second'}`); continue; }
    const lines = [];
    for (let i = 0; i < Math.max(x.length, y.length); i++) if (x[i] !== y[i]) lines.push(`${x[i] || 'nothing'}  ->  ${y[i] || 'nothing'}`);
    if (lines.length) out.push(`${name}: ${lines.length} of ${x.length} boxes differ, the first: ${lines[0]}`);
  }
  return out;
}
/**
 * Two walks compared, for a test: { now, was, differ } with what differs between walk(a) and walk(b), and [] where nothing does.
 * A difference must be seen twice. For a sign that the page's font does not have ("✕" in Golos Text; "ǵ"; with Roboto the
 * arrows too) the browser looks for a font of the machine, and on a machine with many it does not find the same one in every
 * run: one walk in twelve had two buttons of find and replace a device px higher and lower than every other walk of the same
 * build. What the build does differs in every walk; so where the first comparison finds something, both are walked again and
 * only the states that differ again are reported.
 */
async function same(a, b, skip) {
  const run = async opts => { const out = {}; await walk((n, boxes) => { out[n] = boxes; }, opts); return out; };
  const now = await run(a), was = await run(b);
  let differ = diff(was, now, skip);
  if (differ.length) { const again = new Set(diff(await run(b), await run(a), skip).map(l => l.split(':')[0])); differ = differ.filter(l => again.has(l.split(':')[0])); }
  return { now, was, differ };
}
/** The built pages with the style sheet of 3.11.0 in the place of their own: { 'editor.html': html, ... } for walk's `variant`. */
const baseVariants = () => Object.fromEntries([['editor.html', 'editor-src.html'], ['licenses.html', 'web/licenses.html'], ['index.html', 'web/index.html']]
  .map(([built, file]) => [built, C.baseVariant(file, fs.readFileSync(require('path').join(app.ASSETS, built), 'utf8'))]));

module.exports = { walk, diff, same, boxes, launch, windowed, baseVariants, POPS, openPop, PICTURE, TABS };

if (require.main === module) (async () => {
  const arg = (name, or) => { const i = process.argv.indexOf('--' + name); return i < 0 ? or : process.argv[i + 1]; };
  if (process.argv.includes('--diff')) {
    const [a, b] = process.argv.slice(process.argv.indexOf('--diff') + 1, process.argv.indexOf('--diff') + 3).map(f => JSON.parse(fs.readFileSync(f, 'utf8')));
    const meant = n => / \(scrolls now\)/.test(n), d = diff(a, b, meant), m = diff(a, b, n => !meant(n));
    console.log(`${Object.keys(a).length} and ${Object.keys(b).length} states: ${d.length} differ${m.length ? `; of Diagnostika in a window too low for it, which is meant to differ, ${m.length}` : ''}`);
    for (const l of [...d, ...m.map(l => '(meant) ' + l)].slice(0, +arg('show', 40))) console.log('  ' + l);
    process.exit(d.length ? 1 : 0);
  }
  const out = {}, dpr = +arg('dpr', 1), font = arg('font', 'golos'), part = arg('part'), sizes = process.argv.includes('--sizes');
  // phones of 320, 360 and 412 px; a phone lying on its side; and upright with the keyboard open
  const only = arg('only');          // --only 360x640: one window, to try something
  for (const [width, height] of [[320, HIGH], [360, HIGH], [412, HIGH], [640, 320], [320, 360]].filter(([w, h]) => !only || only === `${w}x${h}`)) {
    const low = height < HIGH;
    await walk((name, b) => { if (out[name]) throw new Error('two states are called ' + name); out[name] = b; }, { dpr, width, height, font, part, sizes, words: 'old', langs: low ? ['ru'] : undefined, dark: !low, pointer: low ? ['finger'] : undefined, scale: +arg('scale', 1), android: +arg('android', 0) || undefined });
    console.error(`${width} x ${height}: ${Object.keys(out).length} states so far`);
  }
  fs.writeFileSync(arg('out'), JSON.stringify(out));
})().catch(e => { console.error(e); process.exit(1); });
