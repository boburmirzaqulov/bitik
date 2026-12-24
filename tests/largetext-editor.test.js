'use strict';
/* Large text in the editor (docs/large-text.md): everything around the page being written. The top bar, the tabs, the ribbon of
   every tab, find and replace, the status line, every popover, the toast, the bar of a picture and the language menu are opened
   at 85, 130 and 200 % on a 320 and a 360 px wide phone, in the five languages, light and dark, and judged (tests/lib/textsize.js
   and textsize-more.js). Beside it, what a judge cannot know: where the document's name goes, that the ribbon still scrolls and
   leaves room for the page, that letters have buttons that hold them, that a popover stays on the screen.
   That the page being written does not change is tests/textsize.test.js.
   The phone is a phone: a finger (pointer:coarse) and the app around the page (the Back button is there).
   LT_SHOTS=<folder> writes a picture of every state at every size (to look at; never committed). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('./lib/app');
const L = require('./lib/textsize');
const { judge } = require('./lib/textsize-more');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); if (SHOTS) fs.mkdirSync(SHOTS, { recursive: true }); });
after(async () => { await browser.close(); });

const T = { timeout: 900000 };
const SHOTS = process.env.LT_SHOTS;
const LANGS = ['uz', 'uzc', 'kaa', 'ru', 'en'], WIDTHS = [320, 360], SCALES = [.85, 1.3, 2];
const HIGH = 640, TABS = ['file', 'home', 'insert', 'page', 'lang'];
const shot = name => SHOTS ? scale => path.join(SHOTS, `editor-${name}-${Math.round(scale * 100)}.png`) : undefined;
const near = (a, b, by = .6) => Math.abs(a - b) <= by;
const boxes = `const q = (s, e = document) => e.querySelector(s), box = e => { const r = e.getBoundingClientRect(); return { l: r.left, r: r.right, t: r.top, b: r.bottom, w: r.width, h: r.height, mid: (r.top + r.bottom) / 2 }; };`;

const openEditor = (opts = {}) => L.openAt(browser, 'editor.html', 1, { viewport: { width: 360, height: HIGH }, touch: true, bridge: true, ...opts });
/** Every language x width (x theme) on one page. Dark changes no size: it is looked at where the texts are longest. */
async function matrix(page, each, { langs = LANGS, widths = WIDTHS, height = HIGH, dark = [['ru', 320]] } = {}) {
  for (const theme of ['light', 'dark']) {
    await page.emulateMedia({ colorScheme: theme });
    for (const width of widths) for (const lang of langs) {
      if (theme === 'dark' && !dark.some(([l, w]) => l === lang && w === width)) continue;
      await page.setViewportSize({ width, height });
      await page.evaluate(l => I18N.setLang(l), lang);
      await each(`${lang}-${width}-${theme}`, { lang, width, theme });
    }
  }
  await page.emulateMedia({ colorScheme: 'light' });
}
/* The ribbon and the tabs scroll sideways at every text size, and are meant to: a finger pushes them. */
const STRIPS = [/^div#ribbon/, /^nav#tabs/];

/* ================= the bands around the page ================= */

test('the top bar, the tabs and the status line: every language, width and theme', T, async () => {
  const page = await openEditor();
  await matrix(page, async name => {
    await judge(page, '.top', { scales: SCALES, shot: shot('top-' + name) });
    await judge(page, '#tabs', { scales: SCALES, sideways: STRIPS });
    // the counts end in "…" when the line is too short for them, at 100 % too (Russian on 320 px)
    await judge(page, '.status', { scales: SCALES, dots: [/in span#info/] });
  });
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

const topBar = page => page.evaluate(`(() => { ${boxes}
  const top = q('.top'), word = q('.mark span'), kids = [...top.children].filter(e => e.checkVisibility() && e.id !== 'title' && !e.classList.contains('sp')).map(box);
  return { top: box(top), title: box(q('#title')), sign: box(q('.mark svg')), word: word.checkVisibility() ? box(word) : null, others: kids, labels: [...top.querySelectorAll('.btn .lbl')].filter(e => e.checkVisibility()).length, wide: innerWidth }; })()`);

test('the top bar: with larger text the document\'s name takes a line of its own, and the word "Bitik" gives way before a button does', T, async () => {
  const page = await openEditor();
  for (const width of [320, 360, 412]) {
    await page.setViewportSize({ width, height: HIGH });
    for (const scale of [1, .85, 1.15, 1.3, 2]) {
      await L.setPhone(page, scale);
      const m = await topBar(page), what = `${width} px at ${scale}: ${JSON.stringify(m)}`, row = Math.max(...m.others.map(o => o.b));
      assert.ok(near(m.sign.w, 22) && near(m.sign.h, 22), `${what}: the sign`);
      if (scale <= 1) {          // as it was: one line, the name between the sign and the buttons
        assert.ok(m.title.t < row && m.word && m.title.l >= m.word.r, `${what}: at 100 % and below nothing moves`);
        continue;
      }
      for (const o of m.others) assert.ok(o.l >= 16 - .6 && o.r <= width - 16 + .6, `${what}: something leaves the bar`);
      assert.ok(m.title.t >= row && near(m.title.l, 16) && near(m.title.r, width - 16) && m.title.h >= 29, `${what}: the name has a line of its own, from edge to edge`);
      assert.ok(near(m.title.t - row, 4), `${what}: 4 px under the buttons`);
      // the word is there only where everything fits beside it: 272 px of buttons, sign, gaps and paddings
      const need = 272 + (m.word ? m.word.w : 0);
      if (m.word) assert.ok(need <= width + .6, `${what}: the word is shown and the bar needs ${need} px`);
    }
  }
  const word = async (width, scale) => { await page.setViewportSize({ width, height: HIGH }); await L.setPhone(page, scale); return !!(await topBar(page)).word; };
  assert.deepEqual([await word(320, 2), await word(360, 2), await word(320, 1.15), await word(360, 1.3), await word(412, 2)], [false, true, false, true, true]);
  // a wide screen: the buttons have their words where these fit, counted in letters (640 px at 100 %, 1189 px at 200 %)
  const labels = async (width, scale) => { await page.setViewportSize({ width, height: HIGH }); await L.setPhone(page, scale); const m = await topBar(page); assert.ok(m.others.every(o => o.r <= width - 16 + .6), `${width} at ${scale}: ${JSON.stringify(m.others)}`); return [m.labels, m.title.t < Math.max(...m.others.map(o => o.b))]; };
  assert.deepEqual(await labels(700, 1), [2, true]);
  assert.deepEqual(await labels(700, 2), [0, true], 'at 200 % 700 px are a narrow screen: no words on the buttons');
  assert.deepEqual(await labels(1300, 2), [2, true]);
  assert.deepEqual(await labels(520, 2), [0, false], 'the name under the bar');
  await page.context().close();
});

test('the status line: the zoom buttons go under the counts when these would get less than half of the line', T, async () => {
  const page = await openEditor();
  const status = () => page.evaluate(`(() => { ${boxes} return { line: box(q('.status')), info: box(q('#info')), zoom: box(q('.zoom')), buttons: [...document.querySelectorAll('.zoom button')].map(box) }; })()`);
  await matrix(page, async name => {
    for (const scale of [1, 1.3, 2]) {
      await L.setPhone(page, scale);
      const m = await status(), what = `${name} at ${scale}: ${JSON.stringify([m.info, m.zoom])}`, beside = m.zoom.t < m.info.b && m.zoom.l >= m.info.r;
      const inner = m.line.w - 32;
      assert.ok(near(m.zoom.r, m.line.r - 16), `${what}: the zoom buttons end at the right`);
      if (scale === 1) assert.ok(beside, `${what}: one line at 100 %`);
      else if (beside) assert.ok(m.info.w >= inner / 2 - .6, `${what}: the counts have ${m.info.w} of ${inner} px`);
      else assert.ok(m.zoom.t >= m.info.b && near(m.info.w, inner) && m.zoom.w + 12 > inner / 2, `${what}: under the counts, which have the whole line`);
      for (const b of m.buttons) assert.ok(b.w >= 34 - .6 && b.h >= 32 - .6, `${what}: a button of ${b.w} x ${b.h}`);
      // "−" and "+" are letters: their buttons grow by half of what the letters grow by (34 x 32 at 100 %)
      if (scale === 2) assert.ok(m.buttons[0].w > 45 && m.buttons[0].h > 43 && m.buttons[1].w > 45, `${what}: ${JSON.stringify(m.buttons.slice(0, 2))}`);
    }
  }, { dark: [] });
  await page.context().close();
});

/* ================= the ribbon ================= */

test('the ribbon of every tab: nothing clipped or on top of something else; it scrolls sideways and leaves the page its room', T, async () => {
  const page = await openEditor();
  await matrix(page, async name => {
    for (const tab of TABS) {
      await page.click(`[data-tab="${tab}"]`);
      await judge(page, '#ribbon', { scales: SCALES, sideways: STRIPS, shot: shot(`${tab}-${name}`) });
      for (const scale of [1.3, 2]) {
        await L.setPhone(page, scale);
        const m = await page.evaluate(() => { const r = document.querySelector('#ribbon'), d = document.querySelector('#desk'), c = getComputedStyle(r);
          return { high: r.getBoundingClientRect().height, wide: r.scrollWidth - r.clientWidth, tall: r.scrollHeight - r.clientHeight, over: c.overflowX + ' ' + c.overflowY, desk: d.getBoundingClientRect().height, hints: [...r.querySelectorAll('.panel:not([hidden]) .hint')].map(h => h.getBoundingClientRect().width) }; });
        const what = `${tab}, ${name} at ${scale}: ${JSON.stringify(m)}`;
        assert.equal(m.over, 'auto auto', what);
        assert.ok(m.high <= HIGH * .4 + 1, `${what}: the ribbon takes more than two fifths of the screen`);
        assert.ok(m.desk >= 120, `${what}: the page being written has ${m.desk} px left`);
        // a hint is read without pushing the ribbon to and fro: never wider than the screen
        for (const w of m.hints) assert.ok(w <= page.viewportSize().width - 32 + .6, `${what}: a hint of ${w} px`);
      }
      // ... and has the lines it has at 100 % where the screen is wide enough for that (170 px at 100 %, 221 at 130 %)
      const lines = () => page.evaluate(() => [...document.querySelectorAll('#ribbon .panel:not([hidden]) .hint')].map(h => Math.round(h.getBoundingClientRect().height / parseFloat(getComputedStyle(h).lineHeight))));
      await L.setPhone(page, 1); const was = await lines(); await L.setPhone(page, 1.3);
      assert.deepEqual(await lines(), was, `${tab}, ${name}: the lines of a hint at 130 %`);
    }
    await L.setPhone(page, 1);
  });
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('letters, signs and style cards have buttons that hold them; icons and their buttons stay as they are', T, async () => {
 // a finger's buttons are 40 x 38 px and its lists 38 px high, a mouse's 32 x 30 and 30
 for (const [touch, icon, list] of [[true, [40, 38], 38], [false, [32, 30], 30]]) {
  const page = await openEditor({ viewport: { width: 320, height: HIGH }, lang: 'ru', touch });
  const sizes = () => page.evaluate(() => {
    const out = {}, all = s => [...document.querySelectorAll(s)].filter(e => e.checkVisibility());
    const size = e => { const r = e.getBoundingClientRect(), t = e.querySelector('.t') || e; return [r.width, r.height, parseFloat(getComputedStyle(t).fontSize)]; };
    out.letters = all('.rb.ch').map(size); out.chips = all('.chip').map(size); out.cards = all('.sty').map(size); out.icons = all('.rb:not(.ch):not(.wide)').map(size);
    out.selects = all('.sel').map(e => { const cv = document.createElement('canvas').getContext('2d'), c = getComputedStyle(e); cv.font = `${c.fontWeight} ${c.fontSize} ${c.fontFamily}`;
      return [e.getBoundingClientRect().width, Math.max(...[...e.options].map(o => cv.measureText(o.text).width)), e.getBoundingClientRect().height, parseFloat(c.fontSize)]; });
    out.signs = all('.big .t').map(e => { const r = e.getBoundingClientRect(); return [r.height, parseFloat(getComputedStyle(e).fontSize), r.bottom, e.parentElement.lastChild.nodeType === 3 ? (() => { const g = document.createRange(); g.selectNode(e.parentElement.lastChild); return g.getBoundingClientRect().top; })() : 0]; });
    return out;
  });
  for (const tab of ['home', 'insert', 'lang']) {
    await page.click(`[data-tab="${tab}"]`);
    await L.setPhone(page, 1); const was = await sizes();
    for (const [w, h] of was.letters) assert.deepEqual([w, h], icon, `${tab}: at 100 % a letter's button is an icon's`);
    for (const [w, h] of was.chips) assert.ok(h === list - 2 && w >= list, `${tab}: at 100 % a sign's button is ${w} x ${h}`);
    for (const [scale, android] of [[.85, 15], [1.3, 15], [2, 15], [2, 13]]) {
      await L.setPhone(page, scale, { android }); const now = await sizes(), what = `${tab} at ${scale}, Android ${android}, ${touch ? 'finger' : 'mouse'}`;
      for (const kind of ['letters', 'chips']) now[kind].forEach(([w, h, font], i) => {
        const [w0, h0, font0] = was[kind][i];
        // (under a mouse a button of two signs, 31 px at 100 %, falls back to the least width of 30 px with smaller text: no finger misses it)
        assert.ok(w >= w0 - (touch ? .1 : 1.5) && h >= h0 - .1, `${what}: a ${kind} button of ${w} x ${h}, ${w0} x ${h0} at 100 %`);
        // as much room around the letter as half of what it had at 100 %, at least
        assert.ok(h - font * 1.2 >= (h0 - font0 * 1.2) / 2 - .6 && w >= font * 1.2, `${what}: ${kind}: letters of ${font} px in ${w} x ${h}`);
        if (scale > 1) assert.ok(w > w0 + 2 && h > h0 + 2, `${what}: ${kind} do not grow`);
      });
      now.icons.forEach(([w, h], i) => assert.deepEqual([w, h], icon, `${what}: an icon's button`));
      now.cards.forEach(([w, h], i) => assert.ok(h >= 56 - .1 && (scale < 1 || w >= 84 - .1), `${what}: a style card of ${w} x ${h}`));
      // the widest choice of a list is whole in it (14 px are the list's paddings and border), and the list is as high as its letters need
      now.selects.forEach(([w, text, h, font]) => assert.ok(text + 14 <= w + .6 && h >= Math.max(list, font * 1.2 + 6) - .6, `${what}: a list of ${w} x ${h} px for ${text} px of ${font} px letters`));
      now.signs.forEach(([h, font, bottom, label]) => assert.ok(h >= font * 1.15 && h >= 24 - .1 && label >= bottom - .6, `${what}: a sign of ${font} px in ${h} px, its words begin at ${label}, it ends at ${bottom}`));
    }
  }
  await page.context().close();
 }
});

/* ================= find and replace ================= */

test('find and replace: the fields hold their text and their placeholder, the buttons wrap inside the screen', T, async () => {
  const page = await openEditor();
  await page.click('[data-tab="home"]'); await page.click('[data-act="find"]'); await page.fill('#findIn', 'a'); await page.waitForTimeout(350);
  await matrix(page, async name => {
    await page.fill('#replIn', '');
    await judge(page, '#findbar', { scales: SCALES, shot: shot('find-' + name) });
    await page.fill('#replIn', 'Qp');
    for (const [scale, android] of [[1.3, 15], [2, 15], [2, 13]]) {
      await L.setPhone(page, scale, { android });
      const m = await page.evaluate(() => [...document.querySelectorAll('#findbar input[type=text]')].map(e => { const r = e.getBoundingClientRect(); return [r.height, parseFloat(getComputedStyle(e).fontSize), r.left, r.right]; }));
      for (const [h, font, l, r] of m) assert.ok(h >= font * 1.2 + 6 && h >= 38 && l >= 16 - .6 && r <= page.viewportSize().width - 16 + .6, `${name} at ${scale}, Android ${android}: a field ${JSON.stringify([h, font, l, r])}`);
      // while it is open with larger text, tabs and ribbon make room: the page in which the words are looked for keeps a third of the screen
      const m2 = await page.evaluate(() => ({ desk: document.querySelector('#desk').getBoundingClientRect().height, tabs: document.querySelector('#tabs').checkVisibility(), ribbon: document.querySelector('#ribbon').checkVisibility() }));
      assert.deepEqual([m2.tabs, m2.ribbon, m2.desk >= (scale === 2 ? 120 : HIGH / 3)], [false, false, true], `${name} at ${scale}: ${JSON.stringify(m2)}`);
    }
    await L.setPhone(page, 1);
  });
  // at 100 % the ribbon stays over it, as it always did; and closing it brings tabs and ribbon back at every size
  assert.deepEqual(await page.evaluate(() => [document.querySelector('#tabs').checkVisibility(), document.querySelector('#ribbon').checkVisibility()]), [true, true]);
  await L.setPhone(page, 2); await page.click('[data-act="findClose"]');
  assert.ok(await page.isHidden('#findbar'));
  assert.deepEqual(await page.evaluate(() => [document.querySelector('#tabs').checkVisibility(), document.querySelector('#ribbon').checkVisibility()]), [true, true]);
  await page.context().close();
});

/* ================= popovers ================= */

/* name: [tab, what opens it, something to do before] */
const POPS = {
  colour: ['home', '[data-act="color"]'], marker: ['home', '[data-act="hilite"]'], spacing: ['home', '[data-act="lineSpacing"]'],
  table: ['insert', '.big[data-act="table"]'], link: ['insert', '.big[data-act="link"]'], symbols: ['insert', '.big[data-act="symbols"]'],
  // the caret in a link: the form has a second, long button ("Havolani olib taşlaş")
  linked: ['insert', '.big[data-act="link"]', () => { const a = document.querySelector('#doc a') || (() => { const p = document.querySelector('#doc p'); p.insertAdjacentHTML('beforeend', ' <a href="https://example.uz">havola</a>'); return p.querySelector('a'); })(); const r = document.createRange(); r.selectNodeContents(a); r.collapse(true); const s = getSelection(); s.removeAllRanges(); s.addRange(r); document.dispatchEvent(new Event('selectionchange')); }],
  newDoc: ['file', '.big[data-act="newDoc"]'], margins: ['page', '[data-act="marginCustom"]'],
};
async function openPop(page, name) {
  const [tab, sel, first] = POPS[name];
  await page.click(`[data-tab="${tab}"]`);
  if (first) { await page.evaluate(first); await page.waitForTimeout(50); }
  await page.locator(sel).scrollIntoViewIfNeeded(); await page.click(sel); await page.waitForSelector('.pop');
}
const popBox = page => page.evaluate(() => { const e = document.querySelector('.pop'), r = e.getBoundingClientRect(); return { l: r.left, r: r.right, t: r.top, b: r.bottom, tall: e.scrollHeight - e.clientHeight, wide: e.scrollWidth - e.clientWidth }; });

test('every popover: on the screen at every size, also when the size changes while it is open; taller than the screen it scrolls', T, async () => {
  const page = await openEditor();
  await matrix(page, async (name, { width }) => {
    for (const pop of Object.keys(POPS)) {
      await openPop(page, pop);
      await judge(page, '.pop', { scales: SCALES, shot: shot(`pop-${pop}-${name}`) });
      for (const [scale, android] of [[2, 15], [2, 13]]) {
        await L.setPhone(page, scale, { android });
        const m = await popBox(page), what = `${pop}, ${name} at ${scale}, Android ${android}: ${JSON.stringify(m)}`;
        assert.ok(m.l >= 8 - .6 && m.r <= width - 8 + .6 && m.t >= 8 - .6 && m.b <= HIGH - 8 + .6, `${what}: not on the screen`);
        assert.ok(m.wide <= 1, `${what}: scrolls sideways`);
      }
      await L.setPhone(page, 1); await page.keyboard.press('Escape');
      assert.equal(await page.locator('.pop').count(), 0);
    }
  }, { langs: ['uz', 'ru', 'kaa'] });
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('popovers: the signs in fewer columns on a narrow screen, buttons that wrap at the right, and a popover opened at 200 % on a low screen', T, async () => {
  const page = await openEditor({ viewport: { width: 320, height: HIGH }, lang: 'ru' });
  // the signs: eight in a line at 100 %, as many as fit at 200 %, every one a button that holds its sign and can be reached
  await openPop(page, 'symbols');
  const grid = () => page.evaluate(() => { const b = [...document.querySelectorAll('.symgrid button')].map(e => e.getBoundingClientRect()); return { columns: b.filter(r => Math.abs(r.top - b[0].top) < 1).length, w: b[0].width, h: b[0].height, n: b.length, font: parseFloat(getComputedStyle(document.querySelector('.symgrid button')).fontSize) }; });
  assert.deepEqual(await grid(), { columns: 8, w: 32, h: 32, n: 52, font: 16 });
  await L.setPhone(page, 2);
  let g = await grid(), m = await popBox(page);
  assert.ok(g.columns >= 4 && g.columns < 8 && g.h >= g.font * 1.4 && g.w >= g.h - .6, JSON.stringify(g));
  assert.ok(m.b <= HIGH - 8 + .6 && m.t >= 8 - .6 && m.wide <= 1, JSON.stringify(m));
  await page.keyboard.press('Escape');
  // on a phone lying on its side the lines of signs are taller than the screen: the popover scrolls, and the last sign is reached
  await page.setViewportSize({ width: 640, height: 320 }); await openPop(page, 'symbols');
  m = await popBox(page);
  assert.ok(m.tall > 0 && m.b <= 320 - 8 + .6 && m.t >= 8 - .6, JSON.stringify(m));
  await page.locator('.symgrid button').last().click();
  assert.match(await page.evaluate(() => document.querySelector('#doc').textContent), /π/);
  await page.keyboard.press('Escape'); await page.setViewportSize({ width: 320, height: HIGH }); await L.setPhone(page, 1);
  // buttons of a form: beside each other at 100 %; at 200 % the second under the first, both at the right, 6 px apart
  const acts = () => page.evaluate(() => { const a = document.querySelector('.pop .acts').getBoundingClientRect(); return [...document.querySelectorAll('.pop .acts .btn')].map(b => { const r = b.getBoundingClientRect(); return { l: r.left - a.left, r: a.right - r.right, t: r.top, b: r.bottom, cut: b.scrollWidth > Math.ceil(r.width) }; }); });
  for (const pop of ['linked', 'newDoc']) {
    await openPop(page, pop);
    if (pop === 'newDoc') {          // its question is as wide as its letters allow (260 px at 100 %), up to the screen
      const wide = async scale => { await L.setPhone(page, scale); return page.evaluate(() => document.querySelector('.confirm p').getBoundingClientRect().width); };
      assert.ok(await wide(1) <= 260 + .6 && await wide(2) >= 320 - 16 - 22 - .6, 'the question of "Yangi hujjat"');
      await L.setPhone(page, 1);
    }
    let b = await acts();
    assert.ok(near(b[0].t, b[1].t) && near(b[1].r, 0), `${pop} at 100 %: ${JSON.stringify(b)}`);
    await L.setPhone(page, 2); b = await acts();
    assert.ok(near(b[0].r, 0) && near(b[1].r, 0) && near(b[1].t - b[0].b, 6) && !b[0].cut && !b[1].cut && b[0].l >= -.6 && b[1].l >= -.6, `${pop} at 200 %: ${JSON.stringify(b)}`);
    await page.keyboard.press('Escape'); await L.setPhone(page, 1);
  }
  // a button whose words are wider than the screen wraps: the popover is not pushed sideways
  await openPop(page, 'marker'); await L.setPhone(page, 2);
  await page.evaluate(() => { document.querySelector('.pop .wide-btn').textContent = 'Ajratişni butunlay olib taşlaş va tozalaş'; });
  await page.evaluate(() => document.dispatchEvent(new CustomEvent('bitik:text')));
  m = await popBox(page);
  assert.ok(m.wide <= 1 && m.l >= 8 - .6 && m.r <= 320 - 8 + .6, 'a long button: ' + JSON.stringify(m));
  assert.ok(await page.evaluate(() => { const b = document.querySelector('.pop .wide-btn'); return b.getBoundingClientRect().height > 2 * parseFloat(getComputedStyle(b).fontSize) * 1.2 && b.scrollWidth <= b.clientWidth + 1; }), 'its words are in two lines, all of them in it');
  await page.keyboard.press('Escape'); await L.setPhone(page, 1);
  // opened on a phone that is at 200 % and lies on its side: placed by its real size, inside the screen, and it scrolls
  await page.setViewportSize({ width: 640, height: 320 }); await L.setPhone(page, 2);
  for (const pop of ['spacing', 'symbols', 'margins', 'linked']) {
    await openPop(page, pop);
    m = await popBox(page);
    assert.ok(m.l >= 8 - .6 && m.r <= 640 - 8 + .6 && m.t >= 8 - .6 && m.b <= 320 - 8 + .6 && m.wide <= 1, `${pop} on a low screen: ${JSON.stringify(m)}`);
    await page.keyboard.press('Escape');
  }
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

/* ================= the toast, the bar of a picture, the language menu ================= */

test('the toast, the bar of a picture and the language menu', T, async () => {
  const page = await openEditor();
  await page.evaluate(() => { const p = document.querySelector('#doc p'); p.insertAdjacentHTML('afterend', '<p><img src="data:image/svg+xml,%3Csvg xmlns=%22http://www.w3.org/2000/svg%22 width=%22200%22 height=%22120%22%3E%3Crect width=%22200%22 height=%22120%22 fill=%22%230F6E7A%22/%3E%3C/svg%3E" style="width:50%"></p>'); p.dispatchEvent(new Event('input', { bubbles: true })); });
  await page.waitForTimeout(400);
  await matrix(page, async (name, { width }) => {
    // the longest message of the editor, and it stays while it is looked at
    await page.click('[data-tab="lang"]'); await page.click('[data-act="fixApos"]'); await page.waitForSelector('.toast:not([hidden])');
    await page.evaluate(() => { const t = document.querySelector('.toast'); t.textContent = window.T('Rasmni oçib bölmadi. PNG yoki JPG faylni tanlang.'); });
    await judge(page, '.toast', { scales: SCALES, shot: shot('toast-' + name) });
    await L.setPhone(page, 2);
    const t = await page.evaluate(() => { const r = document.querySelector('.toast').getBoundingClientRect(); return [r.left, r.right, r.width]; });
    assert.ok(t[0] >= 16 - .6 && t[1] <= width - 16 + .6 && near(t[0], width - t[1], 1) && t[2] > width * .6, `${name}: the toast at ${t}: in the middle, with the whole width to wrap in`);
    const over = await page.evaluate(() => [document.querySelector('.toast').getBoundingClientRect().bottom, document.querySelector('.status').getBoundingClientRect().top]);
    assert.ok(over[0] <= over[1] + .6, `${name}: the toast ends at ${over[0]}, the status line (two lines now) begins at ${over[1]}`);
    await L.setPhone(page, 1);
    await page.click('.top .bk-langbtn'); await page.waitForSelector('.bk-langmenu');
    await judge(page, '.bk-langmenu', { scales: SCALES, shot: shot('langmenu-' + name) });
    await page.keyboard.press('Escape');
    await page.evaluate(() => { document.querySelector('.toast').hidden = true; document.querySelector('#doc img').click(); }); await page.waitForSelector('.imgbar');
    await judge(page, '.imgbar', { scales: SCALES, shot: shot('imgbar-' + name) });
    for (const scale of [1.3, 2]) {          // in the page, over the picture, also after the size changed while it was shown
      await L.setPhone(page, scale);
      const b = await page.evaluate(() => { const r = e => e.getBoundingClientRect(), bar = r(document.querySelector('.imgbar')), sheet = r(document.querySelector('#sheet')), img = r(document.querySelector('#doc img')); return { l: bar.left - sheet.left, r: sheet.right - bar.right, over: img.top - bar.bottom, lines: new Set([...document.querySelectorAll('.imgbar button')].map(x => Math.round(r(x).top))).size }; });
      assert.ok(b.l >= 0 && b.r >= 0 && b.over >= 0, `${name} at ${scale}: the bar of a picture ${JSON.stringify(b)}`);
      if (scale === 2) assert.ok(b.lines > 1, `${name}: eight buttons of 23 px letters in one line of a 288 px page?`);
    }
    await L.setPhone(page, 1);
    await page.evaluate(() => document.querySelector('#doc p').click());
  }, { langs: ['uz', 'ru'] });
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

/* ================= other phones ================= */

test('Android 7-13 (everything twice as large at 200 %), a mouse instead of a finger, and a phone lying on its side', T, async () => {
  for (const [what, opts, android] of [['a13', {}, 13], ['mouse', { touch: false }, 15], ['low', { viewport: { width: 640, height: 320 } }, 15]]) {
    const page = await openEditor({ viewport: { width: 320, height: HIGH }, lang: 'ru', ...opts });
    const scales = [1.3, 2];
    await judge(page, '.top', { scales, android, shot: shot(`top-${what}`) });
    await judge(page, '.status', { scales, android, dots: [/in span#info/] });
    for (const tab of TABS) { await page.click(`[data-tab="${tab}"]`); await judge(page, '#ribbon', { scales, android, sideways: STRIPS, shot: shot(`${tab}-${what}`) }); }
    await page.click('[data-tab="home"]'); await page.click('[data-act="find"]');
    await judge(page, '#findbar', { scales, android, shot: shot(`find-${what}`) });
    if (what === 'low') {          // find and replace on a low screen: the status line makes room as well, and the page keeps its quarter
      await L.setPhone(page, 2);
      const f = await page.evaluate(() => ({ status: document.querySelector('.status').checkVisibility(), desk: document.querySelector('#desk').getBoundingClientRect().height, end: document.querySelector('#desk').getBoundingClientRect().bottom }));
      assert.ok(!f.status && f.desk >= 80 - .6 && f.end <= 320 + .6, JSON.stringify(f));
      await L.setPhone(page, 1);
    }
    await page.click('[data-act="findClose"]');
    for (const pop of ['symbols', 'linked', 'margins', 'newDoc']) { await openPop(page, pop); await judge(page, '.pop', { scales, android }); await page.keyboard.press('Escape'); }
    if (what === 'low') {          // the ribbon gives the page its room here too, and all of it is reached by scrolling it up and down
      await L.setPhone(page, 2); await page.click('[data-tab="file"]');
      const m = await page.evaluate(() => { const r = document.querySelector('#ribbon'), t = document.querySelector('#tabs'), h = e => e.getBoundingClientRect().height, s = document.querySelector('.status').getBoundingClientRect();
        return { ribbon: h(r), scrolls: r.scrollHeight - r.clientHeight, tabs: [h(t), t.scrollHeight], desk: h(document.querySelector('#desk')), status: [s.bottom, h(document.querySelector('#info')), s.height] }; });
      assert.ok(m.ribbon <= 320 * .4 + 1 && m.ribbon >= 60 && m.scrolls > 0, JSON.stringify(m));
      assert.ok(m.tabs[0] >= m.tabs[1] && m.desk >= 80 - .6 && near(m.status[0], 320), 'the tabs are whole, the page has a quarter of the screen, the status line is on it: ' + JSON.stringify(m));
      assert.ok(m.status[2] < m.status[1] * 2.5, 'the status line is one line on a low screen: ' + JSON.stringify(m));
      // lower and narrower still (the name has its own line): the ribbon gives way, the tabs keep their height and the status line its place
      await page.setViewportSize({ width: 520, height: HIGH });
      const roomy = await page.evaluate(() => document.querySelector('#tabs').getBoundingClientRect().height);
      await page.setViewportSize({ width: 520, height: 300 });
      const t = await page.evaluate(() => ({ tabs: document.querySelector('#tabs').getBoundingClientRect().height, ribbon: document.querySelector('#ribbon').getBoundingClientRect().height, status: document.querySelector('.status').getBoundingClientRect().bottom }));
      assert.ok(near(t.tabs, roomy) && t.ribbon < 60 && near(t.status, 300), `the tabs are ${roomy} px high where there is room: ${JSON.stringify(t)}`);
      await page.setViewportSize({ width: 640, height: 320 });
    }
    assert.deepEqual(page.errors, [], what);
    await page.context().close();
  }
});
