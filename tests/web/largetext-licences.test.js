'use strict';
/* Large text on the licences page and in the language menu, which the editor opens (docs/large-text.md, "Layout rules"). (Settings and Diagnostika are native:
   the layout tests of the gallery and tests/parity.)
   Every state is opened at 85, 130 and 200 % on a 320 and a 360 px wide phone, light and dark, and
   judged by tests/lib/textsize.js: nothing clipped, overlapping, off the screen, out of reach or harder to tap than at 100 %;
   and by tests/lib/textsize-more.js: no pane that scrolls sideways now, no text that newly ends in "…", no icon of another size.
   One page serves a whole test: language, width, theme and the phone's font size are changed on it.
   At the end, 100 %: the rules that apply there are those of the version before large text (tests/lib/css-at-100.js reads the
   sources), and the page is laid out as with those rules on a phone's screen (tests/lib/at-100.js).
   LT_SHOTS=<folder> writes a picture of every state at every size (to look at; never committed). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('../lib/app');
const L = require('../lib/textsize');
const { judge } = require('../lib/textsize-more');
const C = require('../lib/css-at-100');
const A = require('../lib/at-100');

let browser;
before(async () => { app.requireBuild(); browser = await L.launch(); if (SHOTS) fs.mkdirSync(SHOTS, { recursive: true }); });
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
test('the language menu: inside the screen at every size, and it scrolls when the screen is too low for it', T, async () => {
  const page = await L.openAt(browser, 'editor.html', 1, { viewport: { width: 360, height: HIGH }, touch: true, bridge: true });
  await matrix(page, async name => {
    await page.click('.top .bk-langbtn'); await page.waitForSelector('.bk-langmenu');
    await judge(page, '.bk-langmenu', { scales: SCALES, shot: shot('langmenu-' + name) });
    await judge(page, '.bk-langmenu', { scales: [2], android: 13 });
    await page.keyboard.press('Escape');
  }, { langs: ['uz', 'ru'] });
  // a phone lying on its side: five rows of 54 px do not fit into 240 px
  await page.setViewportSize({ width: 520, height: 240 }); await L.setPhone(page, 2);
  await page.click('.top .bk-langbtn'); await page.waitForSelector('.bk-langmenu');
  const m = await page.evaluate(() => { const e = document.querySelector('.bk-langmenu'), r = e.getBoundingClientRect(); return { t: r.top, b: r.bottom, l: r.left, r: r.right, scrolls: e.scrollHeight > e.clientHeight + 1, over: getComputedStyle(e).overflowY }; });
  assert.ok(m.t >= 8 - .6 && m.b <= 240 - 8 + .6 && m.l >= 8 - .6 && m.r <= 520 - 8 + .6 && m.scrolls, JSON.stringify(m));
  await page.locator('.bk-langmenu button').last().click();          // the last one can be reached and chosen
  assert.equal(await page.evaluate(() => I18N.lang), 'en');
  // a name wider than the menu can be (a language yet to come; on Android 7-13 at 200 % the present ones come near): broken inside
  // its row, the menu does not scroll sideways and stays on the screen
  await page.setViewportSize({ width: 320, height: HIGH }); await page.click('.top .bk-langbtn'); await page.waitForSelector('.bk-langmenu');
  await page.evaluate(() => { document.querySelector('.bk-langmenu button:nth-child(3) span').textContent = 'Qaraqalpaqshaqaraqalpaqshaqaraqalpaqsha'; document.dispatchEvent(new CustomEvent('bitik:text')); });
  const name = await page.evaluate(() => { const m = document.querySelector('.bk-langmenu'), b = m.querySelector('button:nth-child(3)'), s = b.querySelector('span'), r = e => e.getBoundingClientRect();
    return { menu: [r(m).left, r(m).right], sideways: m.scrollWidth - m.clientWidth, button: r(b).right, span: [r(s).right, r(s).height, parseFloat(getComputedStyle(s).fontSize)] }; });
  assert.ok(name.menu[0] >= 8 - .6 && name.menu[1] <= 320 - 8 + .6 && name.sideways <= 0 && name.span[0] <= name.button - 12 + .6 && name.span[1] > 2 * name.span[2], JSON.stringify(name));
  await page.keyboard.press('Escape');
  // opened on a phone that is already at 200 %, it is placed by its real size
  await page.setViewportSize({ width: 320, height: HIGH }); await page.click('.top .bk-langbtn');
  const at = await page.evaluate(() => { const r = document.querySelector('.bk-langmenu').getBoundingClientRect(); return [r.left, r.right, r.top, r.bottom]; });
  assert.ok(at[0] >= 8 - .6 && at[1] <= 320 - 8 + .6 && at[2] >= 8 && at[3] <= HIGH - 8 + .6, String(at));
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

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
  // The title, the first line and the second heading are written in the alphabet of the rest of the app (ç, ş: since 3.2.0; this
  // page had kept "Ochiq", "shriftlardan" and "Shriftlar"). That is also how the dictionary knows them, so they are in the
  // language of the app now, like the page's other heading always was.
  const words = async lang => { await page.evaluate(l => I18N.setLang(l), lang); return page.evaluate(() => [document.querySelector('.top h1').textContent, document.querySelector('p.intro').textContent.split(' ').slice(0, 4).join(' '), ...[...document.querySelectorAll('main h2')].map(h => h.textContent)]); };
  assert.deepEqual(await words('uz'), ['Oçiq kodli litsenziyalar', 'Bitik quyidagi oçiq kodli', 'Kutubxonalar', 'Şriftlar']);
  assert.deepEqual(await words('ru'), ['Лицензии открытого ПО', 'Bitik использует следующие программы', 'Библиотеки', 'Шрифты']);
  assert.doesNotMatch(await page.evaluate(() => document.querySelector('.top').textContent + document.querySelector('p.intro').textContent + [...document.querySelectorAll('main h2')].map(h => h.textContent)), /[Oo]chiq|[Ss]hrift/);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});
const innerWidth = page => page.viewportSize().width;

/* ================= 100 % ================= */

const FILES = ['web/licenses.html', 'web/i18n-core.js'];

test('at 100 % the rules of the language menu and the licences page are those of the version before large text', () => {
  // the sources are read: what is not behind :root[data-text="larger"] or "smaller" is the text of 3.11.0 (tests/lib/css-at-100.js
  // says why the text is compared and not only the boxes, and lists the differences that are allowed, each with its reason).
  for (const file of FILES) assert.deepEqual(C.check(file), [], file);
  // ... and that comparison can fail: each of these was in the sources once, or could be written tomorrow
  const broken = [
    ['web/licenses.html', s => s.replace('summary{padding:12px 0;', 'summary{padding:max(12px,calc(23.25px - .75em)) 0;'), /summary: "padding:max/],
    ['web/licenses.html', s => s.replace(':root[data-text="larger"] .top a{flex:none}', '.top a{flex:none}'), /the rule "\.top a \{flex:none\}" applies at 100 %/],
    ['web/i18n-core.js', s => s.replace(':root[data-text="larger"] .bk-langmenu button span{', '.bk-langmenu button span{'), /the rule "\.bk-langmenu button span /],
  ];
  for (const [file, change, message] of broken) {
    const text = C.read(file), other = change(text);
    assert.notEqual(other, text, 'this change of ' + file + ' changes nothing: ' + change);
    assert.match(C.check(file, other).join('\n'), message, file);
  }
});

/* The boxes, on a phone's screen. The rules above are equal to those of 3.11.0 up to what css-at-100.js allows (a height that
   became a least height, the mark, a rule for a container that is one only with larger text); here the pages are laid out with
   exactly the rules of 3.11.0 in their place and compared, box by box, with themselves as they are. With 2.625 and 3 device px
   to the px and with Roboto as well as the interface's font, because that is where a rule that is "equal at 100 %" on this
   machine is not: tests/lib/at-100.js tells how a tab was a third of a px higher on such a phone and on no test machine. */
test('at 100 % the licences page is laid out as with the rules before large text: 2.625 and 3 device px, two fonts', T, async () => {
  await browser.close();          // one browser at a time: each of these has its own window and pixel ratio
  try {
    // (Two of the twelve combinations of ratio, font and width that lib/at-100.js walks through when it is run by hand, where
    // it also has the real build of 3.11.0 to compare with: these keep the suite short and have both ratios and both fonts.)
    const base = A.baseVariants(), walked = [];
    for (const [dpr, width, font] of [[3, 320, 'golos'], [2.625, 360, 'roboto']]) {
      const now = {}, was = {}, opts = { dpr, width, font, langs: ['ru', 'kaa'], dark: false };
      const r = await A.same({ ...opts, part: 'licences' }, { ...opts, part: 'licences', variant: base });
      assert.deepEqual(r.differ, [], `${width} px, ${dpr} device px to the px, ${font}`);
      Object.assign(now, r.now); Object.assign(was, r.was);
      assert.equal(Object.keys(now).length, 4, Object.keys(now).join());
      assert.ok(Object.values(now).some(b => b.some(l => /\.(33|67|38|62)( |$)/.test(l))), 'no box with a third or an eighth of a px: is the pixel ratio the browser\'s own?');
      walked.push([opts, was]);
    }
    // ... and the comparison notices a rule that is right on this machine only: a line of 47 px here, a third of a px less on a phone with three device px to the px
    const html = fs.readFileSync(path.join(app.ASSETS, 'licenses.html'), 'utf8'), bad = html.replace('summary{padding:12px 0;', 'summary{min-height:47px;padding:12px 0;');
    assert.notEqual(bad, html);
    const now = {}, [opts, was] = walked[0];
    await A.walk((n, b) => { now[n] = b; }, { ...opts, part: 'licences', variant: { 'licenses.html': bad } });
    assert.equal(A.diff(was, now).length, 4, A.diff(was, now).join('\n') || 'nothing differs');
  } finally { browser = await L.launch(); }
});

test('the judge of these tests notices an icon that grows with the text', T, async () => {
  const page = await L.openAt(browser, 'licenses.html', 1, { viewport: { width: 360, height: HIGH } });
  await page.addStyleTag({ content: '.top a{font-size:var(--sp15,15px)} .top a svg{width:1.4667em!important;height:1.4667em!important}' });          // 22 px at 100 %
  await assert.rejects(judge(page, '.top', { scales: [1.3] }), /icon: svg in a is 2\d(\.\d)? x 2\d(\.\d)? px, 22 x 22 at 100 %/);
  assert.equal(await page.evaluate(() => window.BitikText.scale), 1, 'and leaves the page at the size it had');
  await page.context().close();
});
