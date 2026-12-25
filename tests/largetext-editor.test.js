'use strict';
/* Large text in the editor (docs/large-text.md): everything around the page being written. The top bar, the tabs, the ribbon of
   every tab, find and replace, the status line, every popover, the toast, the bar of a picture and the language menu are opened
   at 85, 130 and 200 % on a 320 and a 360 px wide phone, in the five languages, light and dark, and judged (tests/lib/textsize.js
   and textsize-more.js). Beside it, what a judge cannot know: where the document's name goes, that the ribbon still scrolls and
   leaves room for the page, that letters have buttons that hold them, that a popover stays on the screen.
   That the page being written does not change is tests/textsize.test.js.
   At the end, 100 %: the rules that apply there are those of the version before large text (tests/lib/css-at-100.js reads the
   source), and the editor is laid out as with those rules on a phone's screen (tests/lib/at-100.js).
   The phone is a phone: a finger (pointer:coarse) and the app around the page (the Back button is there).
   LT_SHOTS=<folder> writes a picture of every state at every size (to look at; never committed). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('./lib/app');
const L = require('./lib/textsize');
const { judge } = require('./lib/textsize-more');
const C = require('./lib/css-at-100');
const A = require('./lib/at-100');

let browser;
before(async () => { app.requireBuild(); browser = await L.launch(); if (SHOTS) fs.mkdirSync(SHOTS, { recursive: true }); });
after(async () => { await browser.close(); });

const T = { timeout: 900000 };
const SHOTS = process.env.LT_SHOTS;
const LANGS = ['uz', 'uzc', 'kaa', 'ru', 'en'], WIDTHS = [320, 360], SCALES = [.85, 1.3, 2];
const HIGH = 640, { TABS, POPS, openPop } = A;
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

test('the small steps, 115 and 150 %: the bands, the ribbon of every tab and find and replace', T, async () => {
  // a rule that gives way at a length of so many letters (the name's own line, the word "Bitik", the zoom buttons under the
  // counts) does so at 115 % on one phone and at 150 % on another: the sizes between 100 and 200 % are not only 130
  const page = await openEditor(), scales = [1.15, 1.5];
  await matrix(page, async name => {
    await judge(page, '.top', { scales, shot: shot('top-' + name) });
    await judge(page, '#tabs', { scales, sideways: STRIPS });
    await judge(page, '.status', { scales, dots: [/in span#info/] });
    for (const tab of TABS) { await page.click(`[data-tab="${tab}"]`); await judge(page, '#ribbon', { scales, sideways: STRIPS, shot: shot(`${tab}-${name}`) }); }
    await page.click('[data-tab="home"]'); await page.click('[data-act="find"]');
    await judge(page, '#findbar', { scales, shot: shot('find-' + name) });
    await page.click('[data-act="findClose"]');
  }, { langs: ['ru', 'kaa'], dark: [] });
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
        assert.ok(m.high <= HIGH * .3 + 1, `${what}: the ribbon takes more than three tenths of the screen`);
        // the page being written: at 200 % on a 640 px screen it has 200 px and more (a third; 154 px while the ribbon could take
        // two fifths for a hint), at 130 % more than two fifths
        assert.ok(m.desk >= (scale === 2 ? 200 : 250), `${what}: the page being written has ${m.desk} px left`);
        // a hint is read without pushing the ribbon to and fro: never wider than the screen
        for (const w of m.hints) assert.ok(w <= page.viewportSize().width - 32 + .6, `${what}: a hint of ${w} px`);
      }
      // ... and breaks its lines where it does at 100 %, where the screen is wide enough for that: it is as wide as its letters make
      // 170 px (221 px at 130 %). Its width is asserted, not its lines: the Russian hint of "Fayl" has a line that is 0.4 px
      // from breaking, and whether it does is another font's or another machine's rounding.
      const wide = () => page.evaluate(() => [...document.querySelectorAll('#ribbon .panel:not([hidden]) .hint')].map(h => [h.getBoundingClientRect().width, parseFloat(getComputedStyle(h).maxWidth), parseFloat(getComputedStyle(h).fontSize)]));
      await L.setPhone(page, 1); const was = await wide(); await L.setPhone(page, 1.3); const now = await wide();
      was.forEach(([w, max, font], i) => {
        assert.deepEqual([max, font], [170, 11.5], `${tab}, ${name}: a hint at 100 %`);
        const grown = Math.min(170 * now[i][2] / 11.5, page.viewportSize().width - 32);
        assert.ok(near(now[i][1], grown, .1) && (w < 170 - .6 || near(now[i][0], grown, .1)), `${tab}, ${name}: a hint of ${w} px at 100 % is ${now[i][0]} px wide at 130 % and may be ${now[i][1]}; letters of ${now[i][2]} px make it ${grown}`);
      });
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
    out.words = all('.rb.wide').map(e => { const g = document.createRange(); g.selectNodeContents(e); return [e.getBoundingClientRect().height, g.getBoundingClientRect().height]; });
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
      // ... and is as wide as at 100 % times what its own letters grew by (a finger's are 15 sp, a mouse's 13); below 100 % it keeps its width
      now.selects.forEach(([w, , , font], i) => { const [w0, , , font0] = was.selects[i]; assert.ok(near(w, scale < 1 ? w0 : w0 * font / font0, .1), `${what}: a list of ${w} px, ${w0} px at 100 %, letters of ${font} px for ${font0}`); });
      // a button with words is as high as their line (31 px under a mouse at 200 % on Android 13, in a button of 30 px)
      now.words.forEach(([h, line]) => assert.ok(h >= line - .1 && h >= list - .1, `${what}: a button of ${h} px for a line of ${line} px`));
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
      const m = await page.evaluate(() => [...document.querySelectorAll('#findbar input[type=text]')].map(e => { const r = e.getBoundingClientRect(), c = getComputedStyle(e); return [r.height, parseFloat(c.fontSize), r.left, r.right, parseFloat(c.flexBasis)]; }));
      for (const [h, font, l, r, basis] of m) {
        assert.ok(h >= font * 1.2 + 6 && h >= 38 && l >= 16 - .6 && r <= page.viewportSize().width - 16 + .6, `${name} at ${scale}, Android ${android}: a field ${JSON.stringify([h, font, l, r])}`);
        // it asks for the room of as many letters as at 100 % (190 px of its own 16 px letters), not more: what it takes decides in which line the buttons are
        assert.ok(near(basis, 190 * font / 16, .1), `${name} at ${scale}, Android ${android}: a field that asks for ${basis} px with letters of ${font} px`);
      }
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

test('find and replace in the place of tabs and ribbon: no popover is left behind, Esc brings the ribbon back from the page too, and the bar says what it is', T, async () => {
  const page = await openEditor({ touch: false, lang: 'ru' });
  const state = () => page.evaluate(() => ({ find: !document.querySelector('#findbar').hidden, pop: document.querySelectorAll('.pop').length, menu: document.querySelectorAll('.bk-langmenu').length, ribbon: document.querySelector('#ribbon').checkVisibility(), finding: document.querySelector('#app').classList.contains('finding') }));
  for (const scale of [1, 2]) {
    await L.setPhone(page, scale);
    // a popover that is open when Ctrl+F is pressed: its button is in the ribbon, which goes (it stayed, and jumped to the
    // screen's corner at the next change of the size)
    await openPop(page, 'spacing'); await page.keyboard.press('Control+f');
    assert.deepEqual(await state(), { find: true, pop: 0, menu: 0, ribbon: scale === 1, finding: true }, `Ctrl+F with a popover open, at ${scale}`);
    // Esc in the name's field is the field's, and Esc with the language menu open closes the menu and nothing else
    await page.focus('#title'); await page.keyboard.press('Escape');
    assert.equal((await state()).find, true, `Esc in the name's field at ${scale}`);
    await page.click('.top .bk-langbtn'); await page.waitForSelector('.bk-langmenu'); await page.keyboard.press('Escape');
    assert.deepEqual(await state(), { find: true, pop: 0, menu: 0, ribbon: scale === 1, finding: true }, `Esc with the language menu open, at ${scale}`);
    // Esc with the caret in the page: with larger text the ribbon is gone while find is open, and this brings it back. At 100 %
    // it does what it always did: nothing (there Esc closes find from its two fields only)
    await page.click('#doc p'); await page.keyboard.press('Escape');
    assert.deepEqual(await state(), scale === 1 ? { find: true, pop: 0, menu: 0, ribbon: true, finding: true } : { find: false, pop: 0, menu: 0, ribbon: true, finding: false }, `Esc in the page at ${scale}`);
    if (scale === 1) { await page.focus('#findIn'); await page.keyboard.press('Escape'); assert.deepEqual(await state(), { find: false, pop: 0, menu: 0, ribbon: true, finding: false }, 'Esc in the field at 100 %'); }
    else {          // ... and from a button of the bar, where the focus is after a tap on "next"
      await page.keyboard.press('Control+f'); await page.fill('#findIn', 'a'); await page.click('[data-act="findNext"]'); await page.focus('[data-act="findNext"]'); await page.keyboard.press('Escape');
      assert.deepEqual(await state(), { find: false, pop: 0, menu: 0, ribbon: true, finding: false }, 'Esc on a button of the bar at 200 %');
      // Back closes it as ever (window.bitikBack is what the Android side calls)
      await page.keyboard.press('Control+f'); assert.equal(await page.evaluate(() => window.bitikBack()), true);
      assert.deepEqual(await state(), { find: false, pop: 0, menu: 0, ribbon: true, finding: false }, 'Back at 200 %');
    }
  }
  // a popover with Esc: only the popover goes, find stays (a popover can be open beside find at 100 %, where the ribbon stays)
  await L.setPhone(page, 1); await page.keyboard.press('Control+f'); await openPop(page, 'spacing'); await page.keyboard.press('Escape');
  assert.deepEqual(await state(), { find: true, pop: 0, menu: 0, ribbon: true, finding: true });
  // a screen reader: tabs and ribbon leave its tree without a word, so the bar is a named place of the page, and the focus that
  // goes into it is announced as "find and replace", in the language of the app
  assert.deepEqual(await page.evaluate(() => { const f = document.querySelector('#findbar'); return [f.getAttribute('role'), f.getAttribute('aria-label')]; }), ['search', 'Найти и заменить']);
  await page.keyboard.press('Control+f');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'findIn', 'opening it puts the focus into it');
  const tree = await page.locator('#findbar').ariaSnapshot();
  assert.match(tree, /^- search "Найти и заменить":/);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('find and replace with the keyboard open (a window of 360 px and less in height): the page in which the words are looked for stays in sight', T, async () => {
  // 320 x 360 is a 640 px phone with its keyboard. Before, the bar's row could not give way and the top bar stayed: of the page's
  // 24 px of desk and its paper, 11 px were on the screen at 200 % and 56 at 130 %. 320 x 300 is lower than any phone's: there
  // the bar itself has to scroll.
  let scrolled = 0;
  for (const [width, height] of [[320, 360], [360, 380], [320, 300]]) {
    const page = await openEditor({ viewport: { width, height }, lang: 'ru' });
    await page.click('[data-tab="home"]'); await page.click('[data-act="find"]'); await page.fill('#findIn', 'Bitik'); await page.fill('#replIn', 'Qp'); await page.waitForTimeout(350);
    const look = () => page.evaluate(() => { const r = e => document.querySelector(e).getBoundingClientRect(), v = e => document.querySelector(e).checkVisibility(), f = document.querySelector('#findbar');
      return { desk: [r('#desk').top, r('#desk').bottom, r('#desk').height], find: [r('#findbar').top, r('#findbar').height, f.scrollHeight - f.clientHeight, f.scrollWidth - f.clientWidth], shown: ['.top', '#tabs', '#ribbon', '.status'].filter(v).join() }; });
    const at100 = await look();
    assert.equal(at100.shown, '.top,#tabs,#ribbon,.status', 'at 100 % everything stays, as it always did');
    await judge(page, '#findbar', { scales: [1.3, 2], shot: shot(`find-keyboard-${width}`) });
    await judge(page, '#findbar', { scales: [2], android: 13 });
    for (const [scale, android] of [[1.15, 15], [1.3, 15], [1.5, 15], [2, 15], [2, 13]]) {
      await L.setPhone(page, scale, { android });
      const m = await look(), what = `${width} x ${height} at ${scale}, Android ${android}: ${JSON.stringify(m)}`;
      assert.equal(m.shown, '', `${what}: the bands make room`);
      assert.ok(near(m.find[0], 0) && near(m.desk[0], m.find[1]) && near(m.desk[1], height), `${what}: the bar at the top, the page from under it to the window's end`);
      // the page has its quarter of the window at least, and up to 150 % a third and more (186 to 130 px of 360)
      assert.ok(m.desk[2] >= height / 4 - .6 && m.find[3] <= 0, what);
      if (height >= 360 && android === 15 && scale <= 1.5) assert.ok(m.desk[2] >= height / 3, `${what}: a third of the window for the page up to 150 %`);
      if (m.find[2] > 0) assert.ok(near(m.desk[2], height / 4, 1), `${what}: the bar scrolls only when the page is down to its quarter`);
      scrolled += m.find[2] > 0;
    }
    // what scrolls is reached: the last button of the bar can be tapped at the largest size (the judge has looked at each above)
    await page.click('[data-act="findClose"]');
    assert.equal((await look()).shown, '.top,#tabs,#ribbon,.status', 'closing it brings every band back');
    await L.setPhone(page, 1);
    assert.deepEqual(page.errors, []);
    await page.context().close();
  }
  assert.ok(scrolled >= 2, 'the bar that scrolls was met: ' + scrolled);
});

/* ================= popovers ================= */

/* POPS (name: [tab, what opens it, something to do before]) and openPop are in lib/at-100.js, which opens the same popovers at 100 %. */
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
  // At 100 % a popover is opened as it always was: its place is written once (left and top). Placing it again, where it is
  // measured anew with the whole screen as its room, is for a change of the font size and for larger text.
  const writes = () => page.evaluate(async () => { let n = 0; const o = new MutationObserver(l => { n += l.filter(m => m.target.classList.contains('pop')).length; });
    o.observe(document.body, { subtree: true, attributes: true, attributeFilter: ['style'] }); document.querySelector('.big[data-act="symbols"]').click(); await new Promise(r => setTimeout(r, 100)); o.disconnect(); document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' })); return n; });
  await page.click('[data-tab="insert"]');
  assert.equal(await writes(), 2, 'style writes for one popover at 100 %');
  await L.setPhone(page, 2); assert.ok(await writes() > 2, 'and with larger text it is placed again when its words are in'); await L.setPhone(page, 1);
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
    if (what === 'mouse') {          // "−" and "+" grow from a mouse's 26 x 24 px as they do from a finger's 34 x 32
      const zoom = async scale => { await L.setPhone(page, scale); return page.evaluate(() => [...document.querySelectorAll('.zoom button:not(.txt)')].map(b => { const r = b.getBoundingClientRect(); return [r.width, r.height]; })); };
      assert.deepEqual(await zoom(1), [[26, 24], [26, 24]]);
      for (const [w, h] of await zoom(2)) assert.ok(w > 26 * 1.3 && h > 24 * 1.3 && w < 26 * 1.5, `a mouse's zoom button of ${w} x ${h} px at 200 %`);
      await L.setPhone(page, 1);
    }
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
      // a window with room for nothing (lying on its side with the keyboard open: 160 px, where the bands alone are higher at
      // 100 % too): a ribbon that has given way altogether is not there. It was a band 1 px high, its border.
      await page.setViewportSize({ width: 640, height: 160 });
      assert.equal(await page.evaluate(() => document.querySelector('#ribbon').getBoundingClientRect().height), 0);
      await page.setViewportSize({ width: 640, height: 320 });
      // ... and where it is there, the line under it is: the last px of the ribbon has the colour of the line, edge to edge
      const line = await page.evaluate(() => { const r = document.querySelector('#ribbon'), c = getComputedStyle(r); return [c.borderBottomWidth, c.boxShadow, getComputedStyle(document.documentElement).getPropertyValue('--line')]; });
      assert.ok(line[0] === '0px' && /0px -1px 0px 0px inset$/.test(line[1]), 'the line under the ribbon: ' + line);
    }
    assert.deepEqual(page.errors, [], what);
    await page.context().close();
  }
});

/* ================= 100 % ================= */

test('at 100 % the rules of the editor are those of the version before large text', () => {
  // the source is read: what is not behind :root[data-text="larger"] or "smaller" (or in a container query for a container
  // that is one with larger text only) is the text of 8db2da0. tests/lib/css-at-100.js says why the text is compared and not
  // only the boxes, and lists the differences that are allowed, each with its reason.
  assert.deepEqual(C.check('editor-src.html'), []);
  // ... and that comparison can fail. The first five were in the source when 3.12.0 was reviewed: least heights read off a text
  // (a third of a px more on a phone with three device px to the px) and sums that a WebView before 79 cannot do (no padding at all)
  const text = C.read('editor-src.html');
  for (const [change, message] of [
    [s => s.replace('.tab{border:0;background:none;padding:7px 12px 8px', '.tab{border:0;background:none;min-height:33px;padding:7px 12px 8px'), /\.tab: "min-height:33px" applies at 100 %/],
    [s => s.replace('.tab{border:0;background:none;padding:7px 12px 8px', '.tab{border:0;background:none;padding:7px max(12px,calc(12px + (1 - var(--x13,1)) * 24px)) 8px'), /\.tab: "padding:7px max\(12px,calc\(12px \+ \(1 - 1\) \* 24px\)\) 8px" applies at 100 %/],
    [s => s.replace('.symgrid{display:grid;grid-template-columns:repeat(8,32px);gap:3px}', '.symgrid{display:grid;grid-template-columns:repeat(auto-fill,minmax(max(32px,calc(32px * var(--x16,1))),1fr));gap:3px}'), /\.symgrid: "grid-template-columns:repeat\(auto-fill/],
    [s => s.replace(':root[data-text="smaller"] .menu button{min-height:31px}', '.menu button{min-height:31px}'), /the rule "\.menu button \{min-height:31px\}" applies at 100 %|\.menu button: "min-height:31px"/],
    [s => s.replace(':root[data-text="larger"] .app.finding .tabs,:root[data-text="larger"] .app.finding .ribbon{display:none}', ':root[data-text="larger"] .app:has(.find:not([hidden])) :is(.tabs,.ribbon),.app.finding .tabs{display:none}'), /applies at 100 % and is not in 8db2da0: put it behind/],
    // a container query counts as "not at 100 %" only while its container is one with larger text only
    [s => s.replace(':root[data-text="larger"] .app{container:app/inline-size;', '.app{container:app/inline-size;'), /@container app \(max-width:45\.7em\) \.top \.bk-langbtn span \{display:none\}" applies at 100 %/],
    [s => s.replace('.zoom .zv{min-width:38px;text-align:right}', '.zoom .zv{min-width:38px}'), /\.zoom \.zv: "text-align:right" of 8db2da0 is gone/],
    [s => s.replace('.rb{width:32px;height:30px;', '.rb{width:32px;min-height:30px;'), /\.rb: "min-height:30px" applies at 100 %/],          // a height that becomes a least height is allowed rule by rule, not as a kind
    [s => s.replace('min-height:24px">Ö<', 'min-height:26px">Ö<'), /style="[^"]*min-height:26px" is in the markup 1 time\(s\) more/],
  ]) {
    const other = change(text);
    assert.notEqual(other, text, 'this change changes nothing: ' + change);
    assert.match(C.check('editor-src.html', other).join('\n'), message);
  }
});

/* The boxes, on a phone's screen: the editor with exactly the rules of 8db2da0 in the place of its own, compared box by box with
   itself as it is. With 2.625 and 3 device px to the px and with Roboto as well as the interface's font: that is where a rule
   that is "equal at 100 %" on the machine of the tests is not (tests/lib/at-100.js tells how 374 of 521 states came to differ on a
   phone while none did here). Every tab, find and replace, the nine popovers, the language menu, the toast and the bar of a picture. */
test('at 100 % the editor is laid out as with the rules before large text: 2.625 and 3 device px, two fonts, finger and mouse', T, async () => {
  await browser.close();          // one browser at a time: each of these has its own window and pixel ratio
  try {
    // (Two of the twelve combinations of ratio, font and width that lib/at-100.js walks through when it is run by hand, where
    // it also has the real build of 8db2da0 to compare with: these keep the suite short and have both ratios and both fonts.)
    const base = A.baseVariants(), walked = [];
    for (const [dpr, width, font, pointer] of [[3, 360, 'golos', 'finger'], [2.625, 320, 'roboto', 'mouse']]) {
      const now = {}, was = {}, opts = { dpr, width, font, langs: ['ru'], dark: false, part: 'editor', pointer: [pointer] };
      await A.walk((n, b) => { now[n] = b; }, opts); await A.walk((n, b) => { was[n] = b; }, { ...opts, variant: base });
      assert.equal(Object.keys(now).length, 18, Object.keys(now).join());
      assert.deepEqual(A.diff(was, now), [], `${width} px, ${dpr} device px to the px, ${font}, ${pointer}`);
      assert.ok(Object.values(now).some(b => b.some(l => /\.(33|67|38|62)( |$)/.test(l))), 'no box with a third or an eighth of a px: is the pixel ratio the browser\'s own?');
      walked.push([opts, was]);
    }
    // ... and the comparison notices what the review found: a tab's least height of 33 px, which is its height on this machine
    const html = fs.readFileSync(path.join(app.ASSETS, 'editor.html'), 'utf8'), bad = html.replace('.tab{border:0;background:none;padding:7px 12px 8px', '.tab{border:0;background:none;min-height:33px;padding:7px 12px 8px');
    assert.notEqual(bad, html);
    const now = {}, [opts, was] = walked[0];
    await A.walk((n, b) => { now[n] = b; }, { ...opts, variant: { 'editor.html': bad } });
    const found = A.diff(was, now);
    assert.equal(found.length, 18, 'every state has the tabs: ' + found.join('\n'));
    assert.match(found[0], /nav#tabs 0\.00 46\.00 360\.00 33\.67 {2}-> {2}nav#tabs 0\.00 46\.00 360\.00 34\.00/);
  } finally { browser = await L.launch(); }
});
