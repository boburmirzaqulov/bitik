'use strict';
/* The native design system (core/design) against the real browser. A text of the home page or of Settings, which are native only, is measured on the
   page as it was when it had them (tests/parity/reference), every other one on the page of today: lines of text must be as wide and as tall in Compose as
   the web app's own CSS makes them, borders as thin, shadows as dark, and pressed elements the same colour. The Compose side is the committed pictures of the gallery module
   (:gallery:updateDebugScreenshotTestDefaultTestSuite draws them again); the values of the tokens are compared with the
   CSS by CssDriftTest in core/design, not here. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');
const app = require('../lib/app');
const reference = require('../lib/reference');

const GALLERY = path.join(__dirname, '..', '..', 'gallery', 'src');
const DPR = 2.625;                                   // 420 dpi, the density of the pictures
/* the web element that has each style (type.<name>), as the app nests it: tag.classes, "+tag" for the next sibling,
   "=css" for a style on the element itself (an <input> cannot hold the text) */
const ELEMENTS = {
  body: [], bodyStrong: ['span.rn'], coverName: ['span.cov-n'], homeTitle: ['div.h-top', 'h1'], fineNumeric: ['span.rm'],
  dialogText: ['div.dlg', 'p'], coverTag: ['span.cov-gen', 'b'], firstRunHint: ['div.h-first', 'p', '+p'], note: ['div.note'],
  pdfPageNumber: ['div.pdfpage', 'span.pn'], viewerMeta: ['div.v-top', 'div.tt', 'span'], archiveMeta: ['div.arc-list', 'div.nm', 'span'],
  fine: ['p.s-ver'], small: ['div.seg', 'button'], secondary: ['span.s-v'], facts: ['dl.vd-facts'], viewerTitle: ['div.v-top', 'div.tt', 'b'],
  large: ['button.vs-row'], buttonPrimary: ['button.btn.primary'], dialogTitle: ['div.vdlg', 'h2'], field: ['div', '=font:18px var(--ui)'],
  settingsTitle: ['div.s-top', 'h1'],
};

/* the ones whose CSS has no line height */
const NORMAL = new Set(['pdfPageNumber', 'viewerMeta', 'archiveMeta', 'fine', 'small', 'secondary', 'facts', 'body', 'viewerTitle', 'large', 'buttonPrimary', 'dialogTitle', 'field', 'settingsTitle']);

/* styles whose element today's page does not have any more; a test below holds this list to the page */
const OLD = new Set(['bodyStrong', 'coverName', 'homeTitle', 'fineNumeric', 'coverTag', 'firstRunHint', 'fine', 'secondary', 'settingsTitle']);

let browser, page, old;
before(async () => {
  app.requireBuild();
  /* A real scale factor, as on a phone, not Playwright's deviceScaleFactor: with that emulation Chromium rounds borders and
     the font's ascent and descent in CSS px and scales the result (a 16 px line is 52.5 device pixels instead of 50). */
  browser = await chromium.launch({ args: [...app.phoneArgs(DPR), '--window-size=1000,1700'] });   // unhinted letters too: lib/app.js
  const open = async frozen => { const context = await browser.newContext({ viewport: null });
  await context.route(/^https:\/\/appassets\.androidplatform\.net\//, route => {
    const u = new URL(route.request().url()), was = frozen ? reference.serve(u.pathname) : null;
    if (was !== null) return route.fulfill({ status: 200, body: was, contentType: /\.js$/.test(u.pathname) ? 'text/javascript' : 'text/html; charset=utf-8' });
    fs.readFile(path.join(app.ASSETS, u.pathname), (err, body) => err ? route.fulfill({ status: 404, body: '' })
      : route.fulfill({ status: 200, body, contentType: { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.woff2': 'font/woff2' }[path.extname(u.pathname)] || 'application/octet-stream' }));
  });
  return app.open(browser, 'index.html', { context }); };
  old = await open(true); page = await open(false);
  assert.equal(await page.evaluate(() => devicePixelRatio), DPR);
});
after(async () => { if (browser) await browser.close(); });

/* the picture of a preview: its file name ends with a hash of the preview's parameters */
function picture(file, preview) {
  const dir = path.join(GALLERY, 'screenshotTestDefaultDebug', 'reference', 'uz', 'bitik', 'gallery', file + 'Kt');
  const found = fs.readdirSync(dir).filter(f => f.startsWith(preview + '_') && f.endsWith('.png'));
  assert.equal(found.length, 1, `one picture of ${preview} in ${dir}, found: ${found}`);
  return fs.readFileSync(path.join(dir, found[0])).toString('base64');
}
function kotlinList(name) {
  const src = fs.readFileSync(path.join(GALLERY, 'screenshotTest', 'kotlin', 'uz', 'bitik', 'gallery', 'TextWidths.kt'), 'utf8');
  const list = [...new RegExp(`val ${name} = listOf\\(([^)]*)\\)`).exec(src)[1].matchAll(/"([^"]*)"/g)].map(m => m[1]);
  assert.ok(list.length >= 4, `${name} was not read from TextWidths.kt`);
  return list;
}

/* lays every string out in every element (a chain of tags and classes) inside the app's own page: width of the text or
   height of the lines, in CSS px */
const measure = (page, strings, elements, what) => page.evaluate(async ([strings, elements, what]) => {
  await Promise.all([...document.fonts].filter(f => /Golos/.test(f.family)).map(f => f.load()));
  const out = [];
  for (const chain of elements) for (const s of strings) {
    const first = document.createElement('div'); first.style.cssText = 'position:fixed;left:0;top:0;width:900px'; document.body.append(first);
    let at = first;
    for (const c of chain) { 
      if (c[0] === '=') { at.style.cssText = c.slice(1); continue; }
      const [tag, ...cls] = c.replace('+', '').split('.'), e = document.createElement(tag); e.className = cls.join(' ');
      if (c[0] === '+') at.after(e); else at.append(e);
      at = e;
    }
    /* only the text's own box: no room around it, no fixed height, no line clamp */
    at.style.cssText += ';white-space:pre;padding:0;border:0;height:auto;min-height:0;flex:none;' + (at === first ? first.style.cssText : 'display:block'); at.textContent = s;
    if (what === 'height') out.push(at.getBoundingClientRect().height);
    else {
      const r = document.createRange(); r.selectNodeContents(at.firstChild);
      /* the Android 16 that draws the pictures leaves out the letter spacing after the last letter, the browser adds it */
      out.push(r.getBoundingClientRect().width - (parseFloat(getComputedStyle(at).letterSpacing) || 0));
    }
    first.remove();
  }
  return out;
}, [strings, elements, what]);
/** The same for styles, each on the page that has its element. */
async function onTheWeb(strings, styles, what) { const out = []; for (const s of styles) out.push(...await measure(OLD.has(s) ? old : page, strings, [ELEMENTS[s]], what)); return out; }
/* the lengths of the black bars in a picture, in device pixels: 8 dp high, one every 16 dp from 4 dp */
const bars = (file, preview, n) => page.evaluate(async ([png, n, dpr]) => {
  const i = new Image(); i.src = 'data:image/png;base64,' + png; await i.decode();
  const c = document.createElement('canvas'); c.width = i.width; c.height = i.height;
  const x = c.getContext('2d'); x.drawImage(i, 0, 0);
  return Array.from({ length: n }, (_, k) => { const d = x.getImageData(0, Math.round((8 + 16 * k) * dpr), i.width, 1).data; let w = 0; for (let p = 0; p < d.length; p += 4) if (d[p] < 230) w += 1 - d[p] / 255; return w; });     // (a dialog's own shadow is lighter)
}, [picture(file, preview), n, DPR]);

test('a style is measured on the page of today wherever that still has its element', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'web', 'index.html'), 'utf8'), has = c => new RegExp(`\\.${c}(?![\\w-])`).test(html);
  const gone = Object.keys(ELEMENTS).filter(s => ELEMENTS[s].some(e => e[0] !== '=' && e.replace('+', '').split('.').slice(1).some(c => !has(c))));
  assert.deepEqual(gone.sort(), [...OLD].sort());
});

test('a line of text is as wide in Compose as in the browser', { timeout: 60000 }, async () => {
  const strings = kotlinList('WIDTH_STRINGS'), styles = kotlinList('WIDTH_STYLES');
  const web = await onTheWeb(strings, styles, 'width');
  const native = await bars('TextWidths', 'TextWidths', web.length);
  assert.equal(web.length, strings.length * styles.length);
  const rows = web.map((w, k) => ({ style: styles[Math.floor(k / strings.length)], text: strings[k % strings.length], web: +(w * DPR).toFixed(1), compose: +native[k].toFixed(1), diff: +(native[k] - w * DPR).toFixed(1) }));
  if (process.env.BITIK_TABLE) console.table(rows);
  for (const r of rows) assert.ok(r.web > 200, `the browser measured nothing: ${JSON.stringify(r)}`);
  /* all of them at once: one line says little about whether a font, a script or this machine's browser is the cause */
  const off = rows.filter(r => Math.abs(r.diff) > 2);
  assert.equal(off.length, 0, `differ by more than 2 device pixels (${off.length} of ${rows.length}):\n` + off.map(r => JSON.stringify(r)).join('\n'));
});

test('lines are as tall in Compose as in the browser', { timeout: 60000 }, async () => {
  const styles = kotlinList('HEIGHT_STYLES'), strings = ['Ağ', 'Ağ\nЎқ\nÓş'];
  const web = await onTheWeb(strings, styles, 'height');
  const native = await bars('TextWidths', 'TextHeights', web.length);
  assert.equal(web.length, 2 * styles.length);
  const rows = web.map((w, k) => ({ style: styles[k >> 1], lines: k % 2 ? 3 : 1, web: +(w * DPR).toFixed(2), compose: native[k], diff: +(native[k] - w * DPR).toFixed(2) }));
  if (process.env.BITIK_TABLE) console.table(rows);
  for (const r of rows) {
    assert.ok(r.web > 20, `the browser measured nothing: ${JSON.stringify(r)}`);
    /* never lower than on the web, and higher by less than a device pixel a line: Compose rounds a line height that is set up
       to whole pixels (known, see BitikType); without one ("normal") both round the font's own height the same way */
    assert.ok(r.diff >= -.05 && r.diff <= (NORMAL.has(r.style) ? .05 : r.lines), `not as high as on the web: ${JSON.stringify(r)}`);
  }
});

test('a pressed row has the web colour, hover and focus change nothing', { timeout: 60000 }, async () => {
  for (const dark of [false, true]) {
    await page.evaluate(d => document.documentElement.setAttribute('data-theme', d ? 'dark' : 'light'), dark);
    const web = await page.evaluate(() => ['--chrome', '--chrome-2'].map(v => { const e = document.createElement('i'); e.style.background = `var(${v})`; document.body.append(e); const c = getComputedStyle(e).backgroundColor; e.remove(); return c; }));
    /* five rows (no choice, fill, button, fab, cover) of four boxes (rest, pressed, hovered, focused): a point in the corner
       region, inside every box, away from its text; and its left edge, which moves when it shrinks */
    const seen = await page.evaluate(async ([png, dpr]) => {
      const i = new Image(); i.src = 'data:image/png;base64,' + png; await i.decode();
      const c = document.createElement('canvas'); c.width = i.width; c.height = i.height;
      const x = c.getContext('2d'); x.drawImage(i, 0, 0);
      const at = (a, b) => { const d = x.getImageData(Math.round(a), Math.round(b), 1, 1).data; return `rgb(${d[0]}, ${d[1]}, ${d[2]})`; };
      const box = (411 - 32 - 36) / 4, out = [];
      for (let row = 0; row < 5; row++) out.push([0, 1, 2, 3].map(n => {
        const left = (16 + n * (box + 12)) * dpr, y = (92.5 + row * 79.6) * dpr, desk = at(2, y);
        let edge = Math.round(left) - 3; while (at(edge, y) === desk) edge++;
        return { fill: at(left + 14 * dpr, y), edge };
      }));
      return out;
    }, [picture('Behaviour', dark ? 'PressDark' : 'PressLight'), DPR]);
    if (process.env.BITIK_TABLE) console.log(dark ? 'dark' : 'light', web, JSON.stringify(seen));
    seen.forEach((row, r) => row.forEach((s, n) => {
      assert.equal(s.fill, web[r === 1 && n === 1 ? 1 : 0], `row ${r}, box ${n}`);
      const width = (411 - 32 - 36) / 4 * DPR, scale = n === 1 ? { 2: .99, 3: .97, 4: .97 }[r] || 1 : 1;
      const moved = s.edge - seen[0][n].edge;          // against the row that never changes
      assert.equal(moved, Math.floor(width * (1 - scale) / 2 + 1e-6), `row ${r}, box ${n}: how far its edge moved`);
    }));
  }
});

test('a dialog and a popup of the design system keep the font scale of the theme', { timeout: 60000 }, async () => {
  const [theme, popup, dialog, plain] = (await bars('Behaviour', 'WindowFontScale', 4)).map(w => w / DPR / 100);
  assert.ok(Math.abs(theme - 1) < .05 && Math.abs(popup - 1) < .05 && Math.abs(dialog - 1) < .05, `font scales: theme ${theme}, popup ${popup}, dialog ${dialog}`);
  assert.ok(Math.abs(plain - 2) < .05, `Compose's own popup should show the phone's scale of 2, else this test sees nothing: ${plain}`);
});

test('borders are as many device pixels as cssBorder says', { timeout: 60000 }, async () => {
  /* the numbers of HelpersTest.kt, which runs cssBorder */
  const src = fs.readFileSync(path.join(__dirname, '..', '..', 'core', 'design', 'src', 'test', 'kotlin', 'uz', 'bitik', 'design', 'HelpersTest.kt'), 'utf8');
  const cases = [...src.matchAll(/Triple\(([\d.]+)f, (\d+), (\d+)\)/g)].map(m => m.slice(1).map(Number));
  assert.ok(cases.length >= 5, 'HelpersTest.kt was not read');
  for (const [dpr, one, three] of cases) {
    const b = await chromium.launch({ args: app.phoneArgs(dpr) });
    try {
      const p = await (await b.newContext({ viewport: null })).newPage();
      const px = await p.evaluate(() => [1, 3].map(w => { const e = document.createElement('div'); e.style.border = w + 'px solid'; document.documentElement.append(e); return Math.round(parseFloat(getComputedStyle(e).borderTopWidth) * devicePixelRatio * 100) / 100; }));
      assert.deepEqual(px, [one, three], `at ${dpr}`);
    } finally { await b.close(); }
  }
});

test('shadows are as dark in Compose as in the browser', { timeout: 60000 }, async () => {
  /* the order is the one of BitikShadows; the shadows themselves come from the app's rules */
  const src = fs.readFileSync(path.join(__dirname, '..', '..', 'core', 'design', 'src', 'main', 'kotlin', 'uz', 'bitik', 'design', 'BitikShadows.kt'), 'utf8');
  const names = [...src.matchAll(/val (\w+) = BitikShadow\(/g)].map(m => m[1]);
  assert.ok(names.length >= 10, 'BitikShadows.kt was not read');
  const read = (page, rules) => page.evaluate(rules => {
    const all = [...document.styleSheets].flatMap(s => { try { return [...s.cssRules]; } catch { return []; } });
    return rules.map(sel => all.filter(r => r.selectorText === sel && r.style.boxShadow).map(r => r.style.boxShadow).pop());
  }, rules);
  const rules = names.map(n => new RegExp(`/\\*\\* \`([^\`]+)\`[^\\n]*\\n\\s*val ${n} =`).exec(src)[1]), now = await read(page, rules), was = await read(old, rules), css = now.map((s, i) => s || was[i]);
  assert.ok(now.filter(Boolean).length >= 4, 'the rules of the page of today were not read');
  names.forEach((n, i) => assert.ok(css[i], `${n}: its rule in the comment has no box-shadow in the app`));
  const p = await page.context().newPage();
  await p.setContent(`<body style="margin:0;background:#fff">${css.map((s, i) => `<div style="position:absolute;left:64px;top:${40 + 120 * i}px;width:96px;height:40px;border-radius:12px;background:#fff;box-shadow:${s}"></div>`).join('')}</body>`);
  const web = (await p.screenshot({ clip: { x: 0, y: 0, width: 411, height: 1580 } })).toString('base64');
  await p.close();
  /* a vertical cut through the middle of every box and a horizontal one: the darkness every 2 px */
  const cuts = png => page.evaluate(async ([png, n, dpr]) => {
    const i = new Image(); i.src = 'data:image/png;base64,' + png; await i.decode();
    const c = document.createElement('canvas'); c.width = i.width; c.height = i.height;
    const x = c.getContext('2d'); x.drawImage(i, 0, 0);
    const at = (a, b) => 255 - x.getImageData(Math.round(a * dpr), Math.round(b * dpr), 1, 1).data[0];
    return Array.from({ length: n }, (_, k) => [...Array.from({ length: 60 }, (_, j) => at(110, 120 * k + 2 * j + 1)), ...Array.from({ length: 80 }, (_, j) => at(2 * j + 1, 60 + 120 * k))]);
  }, [png, names.length, DPR]);
  const a = await cuts(web), b = await cuts(picture('ShapeSheet', 'Shadows'));
  names.forEach((n, i) => {
    assert.ok(Math.max(...a[i]) > 5, `${n}: the browser drew no shadow`);
    const worst = Math.max(...a[i].map((v, j) => Math.abs(v - b[i][j])));
    if (process.env.BITIK_TABLE) console.log(n, 'darkest', Math.max(...a[i]), 'largest difference', worst);
    assert.ok(worst <= 5, `${n}: differs by ${worst} of 255\nweb     ${a[i]}\ncompose ${b[i]}`);
  });
});

/* The colours of a file's type on its tile are the tokens' and are drawn natively alone; where they come from is the frozen page. */
test('type tiles and cover chips: letters at least 4.5:1 on their tint, light and dark', { timeout: 90000 }, async () => {
  const files = ['a.docx', 'a.xlsx', 'a.pptx', 'a.pdf', 'a.txt', 'a.png', 'a.mp4', 'a.mp3', 'a.zip', 'a.xyz'].map((name, i) => ({ id: 'f' + i, uri: 'content://z/' + i, name, size: i, t: Date.now() }));
  for (const dark of [false, true]) {
    const page = await app.open(browser, 'index.html', { reference: true, dark, seed: `for (const k of ['bitik.recent.v1', 'bitik.fav.v1']) localStorage.setItem(k, ${JSON.stringify(JSON.stringify(files))});` });
    const r = await page.evaluate(() => {
      const lum = c => { const v = c.match(/[\d.]+/g).slice(0, 3).map(x => x / 255).map(x => x <= 0.03928 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4); return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2]; };
      const cr = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
      return [...document.querySelectorAll('#recent .ft, #favList .cov-gen b, #favList .cov-chip')].map(e => { const cs = getComputedStyle(e); return [e.textContent, cr(cs.color, cs.backgroundColor), cs.backgroundColor]; });
    });
    assert.equal(r.length, files.length * 3);
    assert.deepEqual(r.filter(([, c]) => c < 4.5).map(([t, c]) => t + ' ' + c.toFixed(2)), [], (dark ? 'dark' : 'light') + ': low contrast');
    assert.ok(new Set(r.map(x => x[2])).size >= 8, 'the types are not told apart by their tint');
    await page.context().close();
  }
});
