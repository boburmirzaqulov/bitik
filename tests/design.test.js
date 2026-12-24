'use strict';
/* The native design system (core/design) against the real browser: lines of text must be as wide and as tall in Compose as
   the web app's own CSS makes them, and shadows as dark. The Compose side is the committed pictures of the gallery module
   (:gallery:updateDebugScreenshotTestDefaultTestSuite draws them again); the values of the tokens are compared with the
   CSS by CssDriftTest in core/design, not here. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('./lib/app');

const GALLERY = path.join(__dirname, '..', 'gallery', 'src');
const DPR = 2.625;                                   // 420 dpi, the density of the pictures
/* the web element that has each style (type.<name>), as the app nests it */
const ELEMENTS = {
  body: [], bodyStrong: ['span.rn'], coverName: ['span.cov-n'], homeTitle: ['div.h-top', 'h1'], fineNumeric: ['span.rm'],
  dialogText: ['div.dlg', 'p'], coverTag: ['span.cov-gen', 'b'], firstRunHint: ['div.h-first', 'p', '+.p'],   // +.p: the next sibling
};

let browser, page;
before(async () => {
  app.requireBuild();
  browser = await app.launch();
  const context = await browser.newContext({ viewport: { width: 1000, height: 1600 }, deviceScaleFactor: DPR });
  await context.route(/^https:\/\/appassets\.androidplatform\.net\//, route => {
    const u = new URL(route.request().url());
    fs.readFile(path.join(app.ASSETS, u.pathname), (err, body) => err ? route.fulfill({ status: 404, body: '' })
      : route.fulfill({ status: 200, body, contentType: { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.woff2': 'font/woff2' }[path.extname(u.pathname)] || 'application/octet-stream' }));
  });
  page = await app.open(browser, 'index.html', { context });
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
const onTheWeb = (strings, elements, what) => page.evaluate(async ([strings, elements, what]) => {
  await Promise.all([...document.fonts].filter(f => /Golos/.test(f.family)).map(f => f.load()));
  const out = [];
  for (const chain of elements) for (const s of strings) {
    const first = document.createElement('div'); first.style.cssText = 'position:fixed;left:0;top:0;width:900px'; document.body.append(first);
    let at = first;
    for (const c of chain) { const [tag, cls] = c.split('.'); if (tag === '+') { at.after(at = document.createElement(cls)); continue; } const e = document.createElement(tag); if (cls) e.className = cls; at.append(e); at = e; }
    /* only the text's own box: no room around it, no fixed height, no line clamp */
    at.style.cssText = 'white-space:pre;padding:0;height:auto;' + (at === first ? first.style.cssText : 'display:block'); at.textContent = s;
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
/* the lengths of the black bars in a picture, in device pixels: 8 dp high, one every 16 dp from 4 dp */
const bars = (preview, n) => page.evaluate(async ([png, n, dpr]) => {
  const i = new Image(); i.src = 'data:image/png;base64,' + png; await i.decode();
  const c = document.createElement('canvas'); c.width = i.width; c.height = i.height;
  const x = c.getContext('2d'); x.drawImage(i, 0, 0);
  return Array.from({ length: n }, (_, k) => { const d = x.getImageData(0, Math.round((8 + 16 * k) * dpr), i.width, 1).data; let w = 0; for (let p = 0; p < d.length; p += 4) w += 1 - d[p] / 255; return w; });
}, [picture('TextWidths', preview), n, DPR]);

test('a line of text is as wide in Compose as in the browser', { timeout: 60000 }, async () => {
  const strings = kotlinList('WIDTH_STRINGS'), styles = kotlinList('WIDTH_STYLES');
  const web = await onTheWeb(strings, styles.map(s => ELEMENTS[s]), 'width');
  const native = await bars('TextWidths', web.length);
  assert.equal(web.length, strings.length * styles.length);
  const rows = web.map((w, k) => ({ style: styles[Math.floor(k / strings.length)], text: strings[k % strings.length], web: +(w * DPR).toFixed(1), compose: +native[k].toFixed(1), diff: +(native[k] - w * DPR).toFixed(1) }));
  if (process.env.BITIK_TABLE) console.table(rows);
  for (const r of rows) {
    assert.ok(r.web > 200, `the browser measured nothing: ${JSON.stringify(r)}`);
    assert.ok(Math.abs(r.diff) <= 2, `differs by more than 2 device pixels: ${JSON.stringify(r)}`);
  }
});

test('lines are as tall in Compose as in the browser', { timeout: 60000 }, async () => {
  const styles = kotlinList('HEIGHT_STYLES'), strings = ['Ağ', 'Ağ\nЎқ\nÓş'];
  const web = await onTheWeb(strings, styles.map(s => ELEMENTS[s]), 'height');
  const native = await bars('TextHeights', web.length);
  assert.equal(web.length, 2 * styles.length);
  const rows = web.map((w, k) => ({ style: styles[k >> 1], lines: k % 2 ? 3 : 1, web: +(w * DPR).toFixed(1), compose: +native[k].toFixed(1), diff: +(native[k] - w * DPR).toFixed(1) }));
  if (process.env.BITIK_TABLE) console.table(rows);
  for (const r of rows) {
    assert.ok(r.web > 20, `the browser measured nothing: ${JSON.stringify(r)}`);
    /* both sides round every line to whole pixels in their own way */
    assert.ok(Math.abs(r.diff) <= r.lines, `differs by more than a device pixel a line: ${JSON.stringify(r)}`);
  }
});

test('shadows are as dark in Compose as in the browser', { timeout: 60000 }, async () => {
  /* the order is the one of BitikShadows; the shadows themselves come from the app's rules */
  const src = fs.readFileSync(path.join(__dirname, '..', 'core', 'design', 'src', 'main', 'kotlin', 'uz', 'bitik', 'design', 'BitikShadows.kt'), 'utf8');
  const names = [...src.matchAll(/val (\w+) = BitikShadow\(/g)].map(m => m[1]);
  assert.ok(names.length >= 10, 'BitikShadows.kt was not read');
  const css = await page.evaluate(rules => {
    const all = [...document.styleSheets].flatMap(s => { try { return [...s.cssRules]; } catch { return []; } });
    return rules.map(sel => all.filter(r => r.selectorText === sel && r.style.boxShadow).map(r => r.style.boxShadow).pop());
  }, names.map(n => new RegExp(`/\\*\\* \`([^\`]+)\`[^\\n]*\\n\\s*val ${n} =`).exec(src)[1]));
  names.forEach((n, i) => assert.ok(css[i], `${n}: its rule in the comment has no box-shadow in the app`));
  const p = await page.context().newPage();
  await p.setViewportSize({ width: 411, height: 1580 });
  await p.setContent(`<body style="margin:0;background:#fff">${css.map((s, i) => `<div style="position:absolute;left:60px;top:${40 + 120 * i}px;width:100px;height:40px;border-radius:12px;background:#fff;box-shadow:${s}"></div>`).join('')}</body>`);
  const web = (await p.screenshot()).toString('base64');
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
    assert.ok(worst <= 6, `${n}: differs by ${worst} of 255\nweb     ${a[i]}\ncompose ${b[i]}`);
  });
});
