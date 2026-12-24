'use strict';
/* Large text on Settings, the language menu, Diagnostika and the licences page (docs/large-text.md, "Layout rules").
   Every state is opened at 85, 130 and 200 % on a 320 and a 360 px wide phone, light and dark, in the five languages, and
   judged by tests/lib/textsize.js: nothing clipped, overlapping, off the screen, out of reach or harder to tap than at 100 %;
   and by tests/lib/textsize-more.js: no pane that scrolls sideways now, no text that newly ends in "…", no icon of another size.
   What neither can see is asserted beside it: where the value of a row stands, that a switch stays where it is, how the
   theme buttons and the buttons of Diagnostika wrap, that a dialog taller than the screen scrolls.
   One page serves a whole test: language, width, theme and the phone's font size are changed on it.
   LT_SHOTS=<folder> writes a picture of every state at every size (to look at; never committed). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('./lib/app');
const { openNative } = require('./lib/native');
const L = require('./lib/textsize');
const { judge } = require('./lib/textsize-more');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); if (SHOTS) fs.mkdirSync(SHOTS, { recursive: true }); });
after(async () => { await browser.close(); });

const T = { timeout: 600000 };
const SHOTS = process.env.LT_SHOTS;
const LANGS = ['uz', 'uzc', 'kaa', 'ru', 'en'], WIDTHS = [320, 360], THEMES = ['light', 'dark'], SCALES = [.85, 1.3, 2];
const HIGH = 640;
const shot = name => SHOTS ? scale => path.join(SHOTS, `${name}-${Math.round(scale * 100)}.png`) : undefined;

/** Every language x width x theme on one page; `each` gets a name for the combination. */
async function matrix(page, each, { langs = LANGS, widths = WIDTHS, themes = THEMES, height = HIGH } = {}) {
  for (const theme of themes) {
    await page.emulateMedia({ colorScheme: theme });
    for (const width of widths) {
      await page.setViewportSize({ width, height });
      for (const lang of langs) {
        await page.evaluate(l => I18N.setLang(l), lang);
        await each(`${lang}-${width}-${theme}`, { lang, width, theme });
      }
    }
  }
}
const boxes = `const q = (s, e = document) => e.querySelector(s), box = e => { const r = e.getBoundingClientRect(); return { l: r.left, r: r.right, t: r.top, b: r.bottom, w: r.width, h: r.height, mid: (r.top + r.bottom) / 2 }; };`;
const near = (a, b, by = .6) => Math.abs(a - b) <= by;

/* ================= Settings ================= */

const openSettings = async (opts = {}) => { const page = await L.openAt(browser, 'index.html', 1, { viewport: { width: 360, height: HIGH }, ...opts }); await page.click('#setBtn'); return page; };

test('Settings: nothing is clipped, overlaps, leaves the screen or gets harder to tap, in every language, width and theme', T, async () => {
  const page = await openSettings();
  await matrix(page, async name => {
    const r = await judge(page, '#settings', { scales: SCALES, shot: shot('settings-' + name) });
    // a word may be cut only when it is wider than a whole line: the judge lists those for a person. Looked at: the Russian
    // "конфиденциальности" from 130 % on; no button of the theme may be among them (they go under each other instead)
    for (const [percent, { look }] of Object.entries(r)) assert.deepEqual(look.filter(l => !/^broken: "конфиденциальности" in span\.s-l/.test(l)), [], `${name} at ${percent} %`);
  });
  if (SHOTS) for (const lang of ['ru', 'kaa']) for (const scale of [1.3, 2]) {          // the whole list in one picture: the screen is too short for it
    await page.evaluate(l => I18N.setLang(l), lang); await page.setViewportSize({ width: 320, height: 1500 }); await L.setPhone(page, scale);
    await page.screenshot({ path: path.join(SHOTS, `settings-whole-${lang}-320-${scale * 100}.png`) });
  }
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('Settings on Android 7-13, where a title is twice as large at 200 %', T, async () => {
  const page = await openSettings();
  await matrix(page, async name => {
    const r = await judge(page, '#settings', { scales: [1.3, 2], android: 13, shot: shot('settings-a13-' + name) });
    // looked at: at 200 % a title of 44 px is wider than a 320 px screen in three languages, the Cyrillic "Литсензиялар" than its row,
    // and "Qaraqalpaqsha" (28 px letters after its flag) than the 230 px from where the text begins to the row's right padding
    for (const [percent, { look }] of Object.entries(r)) assert.deepEqual(look.filter(l => !/^broken: "(конфиденциальности|Литсензиялар)" in span\.s-l|^broken: "(Созламалар|Sozlamalar|Настройки|Sazlawlar)" in h1#setTitle|^broken: "Qaraqalpaqsha" in span is/.test(l)), [], `${name} at ${percent} %`);
    // ... and such a title is cut in two inside its own box: it does not run on through the 16 px at the screen's edge
    await L.setPhone(page, 2, { android: 13 });
    const t = await page.evaluate(() => { const h = document.querySelector('#setTitle'), g = document.createRange(); g.selectNodeContents(h); return [g.getBoundingClientRect().right, h.getBoundingClientRect().right, innerWidth]; });
    assert.ok(t[0] <= t[1] + .6 && t[1] <= t[2] - 16 + .6, `${name}: the title's letters end at ${t[0]}, its box at ${t[1]}`);
    await L.setPhone(page, 1);
  }, { themes: ['light'] });
  await page.context().close();
});

/* Where the pieces of the language row are, and how wide the text would be in one line. */
const langRow = page => page.evaluate(`(() => { ${boxes}
  const row = q('#langRow'), text = q('.s-l', row), value = q('.s-v', row), cs = getComputedStyle(text), cv = document.createElement('canvas').getContext('2d');
  cv.font = cs.fontWeight + ' ' + cs.fontSize + ' ' + cs.fontFamily;
  return { row: box(row), text: box(text), value: box(value), flag: box(q('.s-v svg', row)), icon: box(q('.s-ic svg', row)), arrow: box(q('.s-chev svg', row)), oneLine: cv.measureText(text.textContent).width, words: text.textContent + ' / ' + value.textContent };
})()`);

test('a row with a value: above 100 % the value goes under the text when the text has no room on one line beside it', T, async () => {
  const page = await openSettings();
  const seen = { beside: 0, under: 0 };
  await matrix(page, async name => {
    for (const scale of [1, .85, 1.15, 1.3, 1.5, 2]) {
      await L.setPhone(page, scale);
      const g = await langRow(page), what = `${name} at ${scale}: ${g.words}`;
      // the parts that never move or grow: the icon 14 px from the left, the arrow 12 px from the right, both in the middle of the text
      assert.ok(near(g.icon.l, g.row.l + 14) && near(g.icon.w, 20) && near(g.icon.h, 20), `${what}: the icon ${JSON.stringify(g.icon)}`);
      assert.ok(near(g.arrow.r, g.row.r - 12) && near(g.arrow.w, 18) && near(g.arrow.h, 18), `${what}: the arrow ${JSON.stringify(g.arrow)}`);
      assert.ok(near(g.flag.w, 22) && near(g.flag.h, 15), `${what}: the flag ${JSON.stringify(g.flag)}`);
      assert.ok(near(g.text.l, g.row.l + 46), `${what}: the text begins at ${g.text.l - g.row.l}`);
      // room for text, gap and value: the row without icon (14 + 20 + 12) and arrow (12 + 18 + 12)
      const room = g.row.w - 46 - 42, need = g.oneLine + 12 + g.value.w, beside = near(g.value.mid, g.text.mid, 1) && g.value.l > g.text.l + 1;
      if (scale <= 1) {
        assert.ok(beside && near(g.value.r, g.row.r - 42), `${what}: at 100 % and below the value stays beside the text`);
      } else if (Math.abs(need - room) > 1.5) {          // nearer than that, a rounding decides
        assert.equal(beside, need < room, `${what}: the text needs ${need.toFixed(1)} px with its value, the row has ${room.toFixed(1)}`);
      }
      if (beside) {
        seen.beside++;
        assert.ok(near(g.value.r, g.row.r - 42) && near(g.icon.mid, g.text.mid) && near(g.arrow.mid, g.text.mid), `${what}: beside: ${JSON.stringify(g)}`);
      } else {
        seen.under++;
        assert.ok(near(g.value.l, g.text.l), `${what}: the value begins at ${g.value.l}, the text at ${g.text.l}`);
        assert.ok(near(g.value.t, g.text.b + 2), `${what}: the value is ${(g.value.t - g.text.b).toFixed(1)} px under the text, not 2`);
        assert.ok(g.value.r <= g.row.r - 12 + .6, `${what}: the value ends in the row's right padding`);
        assert.ok(near(g.icon.mid, g.text.mid) && near(g.arrow.mid, g.text.mid), `${what}: icon ${g.icon.mid} and arrow ${g.arrow.mid} are not in the middle of the text ${g.text.mid}`);
        assert.ok(g.row.b - g.value.b >= 6 - .6 && g.text.t - g.row.t >= 6 - .6, `${what}: the row keeps its 6 px above and below`);
      }
    }
  }, { themes: ['light'] });
  assert.ok(seen.beside > 20 && seen.under > 20, JSON.stringify(seen));
  // a value that is wider than the text column may go on under the arrow, and wraps only at the row's right padding
  await page.setViewportSize({ width: 320, height: HIGH }); await page.evaluate(() => I18N.setLang('ru')); await L.setPhone(page, 2);
  const fit = await page.evaluate(() => {          // a value that is 15 px wider than the text column: letters until it is
    const s = document.querySelector('#langVal span'), c = getComputedStyle(s), cv = document.createElement('canvas').getContext('2d'), row = document.querySelector('#langRow');
    cv.font = c.fontWeight + ' ' + c.fontSize + ' ' + c.fontFamily;
    let v = 'Qaraqalpaq'; while (30 + cv.measureText(v).width < row.getBoundingClientRect().width - 46 - 42 + 15) v += 'a';
    return v;
  });
  for (const [value, lines] of [[fit, 1], ['Qaraqalpaqsha tili (lotin yozuvida)', 3]]) {
    await page.evaluate(v => { document.querySelector('#langVal span').textContent = v; }, value);
    const g = await langRow(page), high = await page.evaluate(() => { const s = document.querySelector('#langVal span'); return Math.round(s.getBoundingClientRect().height / (parseFloat(getComputedStyle(s).fontSize) * 1.2)); });
    assert.ok(g.value.r <= g.row.r - 12 + .6 && near(g.value.l, g.text.l), `${value}: ${JSON.stringify(g.value)} in ${JSON.stringify(g.row)}`);
    if (lines === 1) assert.ok(g.value.r > g.row.r - 42 + 5 && high === 1, `${value}: one line that goes on under the arrow: ${g.value.r - g.row.r}, ${high} line(s)`);
    else assert.ok(high >= 2, `${value}: wraps (${high} lines)`);
  }
  // text and value stay together in the middle of a row that is higher than they need (a size just above 100 %, where both lines are lower than the row's 52 px)
  await page.evaluate(() => { document.querySelector('#langVal span').textContent = 'Русский'; document.querySelector('#langRow').style.minHeight = '140px'; });
  const g = await langRow(page);
  assert.ok(near(g.value.t, g.text.b + 2) && near(g.text.t - g.row.t, g.row.b - g.value.b, 1.5), `in a row of 140 px: ${JSON.stringify([g.row, g.text, g.value])}`);
  await page.context().close();
});

test('a switch never moves, and icons, switches and the Back button do not grow', T, async () => {
  const page = await openSettings();
  const measure = () => page.evaluate(`(() => { ${boxes}
    return { rows: [...document.querySelectorAll('.s-sw')].map(r => ({ row: box(r), tog: box(q('.s-tog', r)), text: box(q('.s-t', r)) })), back: box(q('#setBack')),
      icons: [...document.querySelectorAll('.s-row')].map(r => [box(q('.s-ic svg', r)), box(q('.s-chev svg', r)), box(r)]) }; })()`);
  await matrix(page, async name => {
    for (const scale of [1, ...SCALES]) {
      await L.setPhone(page, scale);
      const m = await measure(), what = `${name} at ${scale}`;
      for (const { row, tog, text } of m.rows) {
        assert.ok(near(tog.w, 52) && near(tog.h, 32) && near(tog.r, row.r - 14) && near(tog.mid, row.mid, 1), `${what}: the switch ${JSON.stringify(tog)} in ${JSON.stringify(row)}`);
        assert.ok(text.r <= tog.l - 12 + .6 && row.h >= 64 - .6, `${what}: the text ends 12 px before the switch, the row is at least 64 px`);
      }
      assert.ok(near(m.back.w, 44) && near(m.back.h, 44), `${what}: Back ${JSON.stringify(m.back)}`);
      for (const [icon, arrow, row] of m.icons) assert.ok(near(icon.w, 20) && near(arrow.w, 18) && near(icon.l, row.l + 14) && near(arrow.r, row.r - 12) && row.h >= 52 - .6, `${what}: ${JSON.stringify([icon, arrow, row])}`);
    }
  }, { themes: ['light'], langs: ['uz', 'ru'] });
  await page.context().close();
});

test('the theme buttons: three beside each other or three under each other, and no word of them is cut', T, async () => {
  const page = await openSettings();
  const seg = () => page.evaluate(`(() => { ${boxes}
    const g = q('.s-seg'), cs = getComputedStyle(g);
    return { inner: box(g).w - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight), buttons: [...g.querySelectorAll('button')].map(b => { const cv = document.createElement('canvas').getContext('2d'), c = getComputedStyle(b);
      cv.font = '600 ' + c.fontSize + ' ' + c.fontFamily;
      return { ...box(b), word: Math.max(...b.textContent.split(' ').map(w => cv.measureText(w).width)), room: box(b).w - parseFloat(c.paddingLeft) - parseFloat(c.paddingRight), text: b.textContent }; }) }; })()`);
  const seen = { row: 0, stack: 0 };
  await matrix(page, async (name, { lang }) => {
    for (const scale of [1, .85, 1.15, 1.3, 1.5, 2]) {
      await L.setPhone(page, scale);
      const { inner, buttons: b } = await seg(), what = `${name} at ${scale}: ${JSON.stringify(b.map(x => [x.text, Math.round(x.l), Math.round(x.t), Math.round(x.w)]))}`;
      const row = b.every(x => near(x.t, b[0].t)), stack = b.every(x => near(x.l, b[0].l) && near(x.w, inner)) && b[1].t >= b[0].b && b[2].t >= b[1].b;
      assert.ok(row !== stack, `${what}: neither a row nor a stack`);
      if (row) assert.ok(near(b[0].w, b[1].w, 1) && near(b[1].w, b[2].w, 1) && near(b[1].l - b[0].r, 4) && near(b[2].l - b[1].r, 4), `${what}: three equal columns 4 px apart`);
      else assert.ok(near(b[1].t - b[0].b, 4) && near(b[2].t - b[1].b, 4), `${what}: 4 px between the lines`);
      for (const x of b) assert.ok(x.h >= 44 - .6, `${what}: 44 px to tap`);
      if (scale <= 1) assert.ok(row, `${what}: at 100 % and below they stay as they were`);
      // the longest word of every button has room, also when the button is the chosen (bold) one. (Karakalpak ǵ is not in the
      // app's font: its width here is this machine's, and the rule leaves room for it: 5 em.)
      else for (const x of b) assert.ok(x.word <= x.room + .6, `${what}: "${x.text}" needs ${x.word.toFixed(1)} px and has ${x.room.toFixed(1)}`);
      seen[row ? 'row' : 'stack']++;
    }
  }, { themes: ['light'] });
  assert.ok(seen.row > 20 && seen.stack > 20, JSON.stringify(seen));
  // choosing works in both forms, and the choice is the one that looks chosen
  await page.setViewportSize({ width: 320, height: HIGH }); await L.setPhone(page, 2);
  await page.click('[data-theme-opt="dark"]');
  assert.equal(await page.evaluate(() => [document.documentElement.dataset.theme, document.querySelector('[data-theme-opt="dark"]').getAttribute('aria-pressed')].join()), 'dark,true');
  await page.click('[data-theme-opt="system"]');
  await page.context().close();
});

/* ================= the language menu ================= */

test('the language menu: inside the screen at every size, and it scrolls when the screen is too low for it', T, async () => {
  const page = await openSettings();
  await matrix(page, async name => {
    await page.click('#langRow'); await page.waitForSelector('.bk-langmenu');
    await judge(page, '.bk-langmenu', { scales: SCALES, shot: shot('langmenu-' + name) });
    await judge(page, '.bk-langmenu', { scales: [2], android: 13 });
    await page.keyboard.press('Escape');
  }, { langs: ['uz', 'ru'] });
  // a phone lying on its side: five rows of 54 px do not fit into 240 px
  await page.setViewportSize({ width: 520, height: 240 }); await L.setPhone(page, 2);
  await page.click('#langRow'); await page.waitForSelector('.bk-langmenu');
  const m = await page.evaluate(() => { const e = document.querySelector('.bk-langmenu'), r = e.getBoundingClientRect(); return { t: r.top, b: r.bottom, l: r.left, r: r.right, scrolls: e.scrollHeight > e.clientHeight + 1, over: getComputedStyle(e).overflowY }; });
  assert.ok(m.t >= 8 - .6 && m.b <= 240 - 8 + .6 && m.l >= 8 - .6 && m.r <= 520 - 8 + .6 && m.scrolls, JSON.stringify(m));
  await page.locator('.bk-langmenu button').last().click();          // the last one can be reached and chosen
  assert.equal(await page.evaluate(() => I18N.lang), 'en');
  // opened on a phone that is already at 200 %, it is placed by its real size
  await page.setViewportSize({ width: 320, height: HIGH }); await page.click('#langRow');
  const at = await page.evaluate(() => { const r = document.querySelector('.bk-langmenu').getBoundingClientRect(); return [r.left, r.right, r.top, r.bottom]; });
  assert.ok(at[0] >= 8 - .6 && at[1] <= 320 - 8 + .6 && at[2] >= 8 && at[3] <= HIGH - 8 + .6, String(at));
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

/* ================= Diagnostika ================= */

/* A phone's answers: what it is, and two errors of its own with long lines. */
const DIAG = `Object.defineProperty(window.BitikAndroid, 'diagInfo', { value: () => JSON.stringify({ app: '3.12.0', code: 31200, android: '15', sdk: 35, maker: 'samsung', model: 'SM-A556E', webview: 'com.google.android.webview', webviewVersion: '143.0.7499.146', locale: 'uz-UZ',
  journal: [{ t: Date.now() - 6e5, n: 3, l: Date.now() - 1e5, p: 'main', w: 'open.stream', e: 'java.io.FileNotFoundException', m: 'open failed: ENOENT (No such file or directory)', s: 'at libcore.io.IoBridge.open(IoBridge.java:574)\\nat java.io.FileInputStream.<init>(FileInputStream.java:160)' },
    { t: Date.now() - 9e5, n: 1, p: 'main', w: 'thumb.put', e: 'IllegalArgumentException', m: 'bad id' }] }) });`;
async function openDiag(opts = {}) {
  const n = await openNative(browser, { viewport: { width: 360, height: HIGH }, ...opts, seed: L.seed(1) + DIAG + (opts.seed || '') }), page = n.page;
  await page.click('#setBtn');
  return { page, n };
}
const diagButtons = page => page.evaluate(`(() => { ${boxes}
  const d = q('.dlg.diag'), a = q('.diag-acts');
  return { dlg: box(d), acts: box(a), scrolls: d.scrollHeight > d.clientHeight + 1, buttons: [...a.querySelectorAll('.btn')].map(b => ({ ...box(b), text: b.textContent, wide: b.scrollWidth })) }; })()`);

test('Diagnostika: the texts, the journal and the buttons at every size; a dialog taller than the screen scrolls and its buttons can be reached', T, async () => {
  const { page, n } = await openDiag();
  // the longest form of every text: errors of the page and of the phone, and a copy of the data that differs
  await page.evaluate(() => { logErr('viewer.pdf', new Error('Invalid PDF structure: the cross-reference table could not be read')); logErr('thumbs.draw', new TypeError('Cannot read properties of undefined')); });
  n.mirror.drop = () => true; await page.click('#nightSw'); await page.click('#nightSw');
  await matrix(page, async (name, { lang }) => {
    await page.click('#diagBtn'); await page.waitForSelector('[data-sync]:not([hidden])', { timeout: 12000 });
    if (lang === 'uz') assert.match(await page.textContent('[data-sync]'), /^Maʼlumotlar nusxasi farq qiladi/);
    await judge(page, '.dlg.diag', { scales: SCALES, shot: shot('diag-' + name) });
    for (const scale of [1.3, 2]) {
      await L.setPhone(page, scale);
      const m = await diagButtons(page), what = `${name} at ${scale}: ${JSON.stringify(m.buttons.map(b => [b.text, Math.round(b.l), Math.round(b.t), Math.round(b.w)]))} in ${Math.round(m.acts.l)}..${Math.round(m.acts.r)}`;
      // the dialog stays on the screen, 16 px from its edges; what does not fit is reached by scrolling it
      assert.ok(m.dlg.t >= 16 - .6 && m.dlg.b <= HIGH - 16 + .6, `${what}: the dialog is at ${m.dlg.t}..${m.dlg.b}`);
      // the buttons: as wide as their words, lines that end at the right edge, 8 px between lines and between neighbours
      const lines = []; for (const b of m.buttons) { const l = lines.find(l => near(l[0].t, b.t)); if (l) l.push(b); else lines.push([b]); }
      for (const [i, line] of lines.entries()) {
        assert.ok(near(line[line.length - 1].r, m.acts.r), `${what}: line ${i + 1} does not end at the right edge`);
        line.forEach((b, j) => { if (j) assert.ok(near(b.l - line[j - 1].r, 8), `${what}: 8 px between neighbours`); assert.ok(near(b.h, line[0].h), `${what}: one height in a line`); });
        if (i) assert.ok(near(line[0].t - lines[i - 1][0].b, 8), `${what}: 8 px between the lines`);
        assert.ok(line.reduce((w, b) => w + b.w, 0) + 8 * (line.length - 1) <= m.acts.w + .6, `${what}: a line is wider than the dialog`);
      }
      for (const b of m.buttons) assert.ok(b.wide <= Math.ceil(b.w), `${what}: "${b.text}" is cut`);
      // the journal's box shows as many lines as at 100 % at least (96 px of 12 px letters: four and a bit), however tall the rest is
      const box = await page.evaluate(() => { const e = document.querySelector('.diag-text'); return e.clientHeight / parseFloat(getComputedStyle(e).lineHeight); });
      assert.ok(box >= 4, `${what}: ${box.toFixed(1)} lines of the journal`);
      if (lines.length > 1) assert.ok(lines[0][0].l > m.acts.l + 1 || lines[0].length === 1, `${what}: the buttons are not stretched over the line`);
    }
    await L.setPhone(page, 1); await page.keyboard.press('Escape');
  });
  // 320 px at 200 %, Russian: taller than the screen. It scrolls, the last button comes into view and works
  await page.emulateMedia({ colorScheme: 'light' }); await page.setViewportSize({ width: 320, height: HIGH }); await page.evaluate(() => I18N.setLang('ru')); await L.setPhone(page, 2);
  await page.click('#diagBtn'); await page.waitForSelector('[data-sync]:not([hidden])', { timeout: 12000 });
  let m = await diagButtons(page);
  assert.ok(m.scrolls && m.buttons[2].t > m.dlg.b, 'this case is meant to be taller than the screen: ' + JSON.stringify(m));
  assert.deepEqual(m.buttons.map(b => near(b.r, m.acts.r)), [true, true, true], 'each button on a line of its own, at the right');
  await page.locator('.diag-acts [data-a="close"]').scrollIntoViewIfNeeded();
  m = await diagButtons(page);
  assert.ok(m.buttons[2].b <= m.dlg.b + .6 && m.buttons[2].t >= m.dlg.t, 'the last button is inside the dialog after scrolling');
  await page.click('.diag-acts [data-a="close"]');
  assert.equal(await page.locator('.dlg.diag').count(), 0);
  // at 100 % the buttons fill the line as before
  await L.setPhone(page, 1); await page.setViewportSize({ width: 600, height: HIGH }); await page.click('#diagBtn');
  m = await diagButtons(page);
  assert.ok(near(m.buttons[0].l, m.acts.l) && near(m.buttons[2].r, m.acts.r) && near(m.buttons[0].t, m.buttons[2].t), JSON.stringify(m.buttons));
  // and above it, when all three fit, they are one line at the right
  await L.setPhone(page, 1.3);
  m = await diagButtons(page);
  assert.ok(m.buttons[0].l > m.acts.l + 1 && near(m.buttons[2].r, m.acts.r) && near(m.buttons[0].t, m.buttons[2].t), JSON.stringify(m.buttons));
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('Diagnostika on a low screen and on Android 7-13: still inside the screen, everything in reach', T, async () => {
  const { page } = await openDiag();
  await page.click('#diagBtn'); await page.waitForSelector('.dlg.diag');
  await judge(page, '.dlg.diag', { scales: [1.3, 2], android: 13 });
  await page.setViewportSize({ width: 640, height: 320 });
  await judge(page, '.dlg.diag', { scales: SCALES, shot: shot('diag-low') });
  await L.setPhone(page, 2);
  const m = await diagButtons(page);
  assert.ok(m.dlg.t >= 16 - .6 && m.dlg.b <= 320 - 16 + .6 && m.scrolls, JSON.stringify(m.dlg));
  await page.context().close();
});

/* ================= the licences page ================= */

test('the licences page: the Back button keeps its size, the title wraps, a licence can be opened and read', T, async () => {
  const page = await L.openAt(browser, 'licenses.html', 1, { viewport: { width: 360, height: HIGH } });
  await page.evaluate(() => { document.querySelector('details').open = true; });
  await matrix(page, async name => {
    await judge(page, 'body', { scales: SCALES, shot: shot('licences-' + name), ignore: [
      // a line that had two rows of text at 100 % has one at 85 %: lower, but no lower than a line of one row at 100 % (asserted below)
      /^smaller: the control summary .* is 46\.5 px high/,
      // a web address is one run without a space, wider than the line: cut where the line ends, as at 100 %
      /^broken word: .* in p\.src/ ] });
    for (const scale of SCALES) {
      await L.setPhone(page, scale);
      const m = await page.evaluate(() => { const r = e => e.getBoundingClientRect(), a = document.querySelector('.top a'), h = document.querySelector('.top h1');
        return { back: [r(a).width, r(a).height, r(a).left], title: [r(h).left, r(h).right], rows: Math.min(...[...document.querySelectorAll('summary')].map(s => r(s).height)), wide: document.documentElement.scrollWidth }; });
      assert.deepEqual(m.back, [42, 42, 12], `${name} at ${scale}: the Back button`);
      assert.ok(m.title[0] >= 62 - .6 && m.title[1] <= innerWidth(page) - 12 + .6, `${name} at ${scale}: the title ${m.title}`);
      assert.ok(m.rows >= 46.5 - .1, `${name} at ${scale}: a line of ${m.rows} px`);
      assert.ok(m.wide <= innerWidth(page), `${name} at ${scale}: the page moves sideways`);
    }
  }, { langs: ['uz', 'ru', 'kaa'] });
  await judge(page, 'body', { scales: [2], android: 13, ignore: [/^broken word: .* in p\.src/] });
  assert.deepEqual(page.errors, []);
  await page.context().close();
});
const innerWidth = page => page.viewportSize().width;
