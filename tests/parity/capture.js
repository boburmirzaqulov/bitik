#!/usr/bin/env node
'use strict';
/* Photographs and measures pieces of the REAL web app (built into assets/), for the people who rebuild them in Compose.
     node capture.js                       everything in targets.js
     node capture.js btn-primary toast     only these targets
     node capture.js --variant w360-light-t100-uz   only this variant (may be repeated)
   For each target and variant: out/web/<target>/<variant>.png (the element at the preview renderer's 2.625 px per dp) and
   <variant>.json (the spec sheet). See README.md. */
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');
const app = require('../lib/app');
const { openNative } = require('../lib/native');
const png = require('./lib/png');
const { setTextSize, specSheet } = require('./lib/sheet');
const T = require('./targets');

const DPR = 2.625;          // 420 dpi, what the Compose previews are rendered at
const OUT = path.join(__dirname, 'out', 'web');

const STEPS = {
  open: (n, file) => n.open(file, { uri: 'content://test.files/document/' + file }),
  click: (n, sel) => n.page.click(sel),
  hold: (n, sel) => n.page.locator(sel).dispatchEvent('contextmenu'),
  fill: (n, sel, text) => n.page.fill(sel, text),
  focus: (n, sel) => n.page.focus(sel),
  press: (n, sel, key) => n.page.press(sel, key),
  wait: (n, sel) => n.page.waitForSelector(sel, { state: 'visible' })
};

/* The pixel ratio must be the browser's own (--force-device-scale-factor), as on a phone. The usual way in tests, a
   context's deviceScaleFactor, only enlarges the finished layout: there a 1px border is 3 px wide and line heights are
   rounded to whole CSS px, while a phone lays out in device pixels (border 2 px, a 15 px line 17.5 instead of 18).
   With its own ratio the page must take its size from the window, so there is one browser per width. */
const launch = width => chromium.launch({ args: ['--force-device-scale-factor=' + DPR, `--window-size=${width},${T.HEIGHT[width]}`] });
/* the tests' harness decides the rest of the page's surroundings; the time and the time zone are added here */
const withDevice = browser => ({
  newContext: async o => {
    const ctx = await browser.newContext({ ...o, viewport: null, locale: 'uz-UZ', timezoneId: 'Asia/Tashkent' });
    await ctx.clock.setFixedTime(new Date(T.NOW));          // Date stands still, timers run
    return ctx;
  }
});

/** Opens the app in a state. The returned page is at rest: no animation, no pending timer, fonts loaded. */
async function reach(browser, stateName, { width, lang }) {
  const st = T.STATES[stateName];
  const seed = 'window.__firstTimer = setTimeout(() => {});' + (st.seed === 'lists' ? Object.entries(T.LISTS).map(([k, v]) => `if (!localStorage.getItem(${JSON.stringify(k)})) localStorage.setItem(${JSON.stringify(k)}, ${JSON.stringify(JSON.stringify(v))});`).join('') : '');
  const n = await openNative(withDevice(browser), { lang, seed, reducedMotion: true });
  const page = n.page;
  const got = await page.evaluate(() => [innerWidth, innerHeight, devicePixelRatio]);
  if (got.join() !== [width, T.HEIGHT[width], DPR].join()) throw new Error(`the page is ${got.join(' × ')}, not ${width} × ${T.HEIGHT[width]} × ${DPR}`);
  await page.evaluate(() => {          // a constructed sheet: the page's security policy has nothing against it
    const s = new CSSStyleSheet(); s.replaceSync('*,*::before,*::after{transition:none!important;animation:none!important;caret-color:transparent!important}');
    document.adoptedStyleSheets = [...document.adoptedStyleSheets, s];
  });
  for (const [verb, ...args] of st.steps) await STEPS[verb](n, ...args);
  await page.waitForTimeout(400);          // what the last step started (a list drawn again, a sheet's first frame)
  await page.evaluate(keep => {
    for (let i = setTimeout(() => {}); i >= window.__firstTimer; i--) clearTimeout(i);          // a toast and the page pill would leave by themselves: they stay
    if (!keep && document.activeElement) document.activeElement.blur();
  }, !!st.keepFocus);
  return n;
}

/** Which font files the browser used for each text of the last spec sheet (a fallback font is a finding, not a detail). */
async function usedFonts(cdp) {
  const { result } = await cdp.send('Runtime.evaluate', { expression: '__parityText.length', returnByValue: true }), out = [];
  await cdp.send('DOM.getDocument', { depth: 0 });
  for (let i = 0; i < result.value; i++) {
    const o = await cdp.send('Runtime.evaluate', { expression: `__parityText[${i}]` });
    const { nodeId } = await cdp.send('DOM.requestNode', { objectId: o.result.objectId });
    const { fonts } = await cdp.send('CSS.getPlatformFontsForNode', { nodeId });
    for (const f of fonts) { const s = `${f.postScriptName || f.familyName}${f.isCustomFont ? '' : ' (system)'}`; if (!out.includes(s)) out.push(s); }
  }
  return out;
}

async function shoot(page, cdp, id, target, v, version) {
  const what = `${id} ${T.variantId(v)}`;
  const count = await page.locator(target.sel).filter({ visible: true }).count();
  if (count !== 1) throw new Error(`${what}: "${target.sel}" matches ${count} visible elements, not one`);
  await page.evaluate(([sel, hide]) => {
    window.__hidden = hide.flatMap(s => { const l = [...document.querySelectorAll(s)]; if (!l.length) throw new Error('nothing to hide at ' + s); return l; }); window.__hidden.forEach(e => { e.style.visibility = 'hidden'; });
    document.querySelector(sel).scrollIntoView({ block: 'nearest' });
  }, [target.sel, target.hide || []]);
  await page.evaluate(async () => { await document.fonts.ready; await new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))); if (document.fonts.status !== 'loaded') throw new Error('fonts are still loading'); });
  const s = await page.evaluate(specSheet, target.sel), fonts = await usedFonts(cdp);
  // something lying over the element would be photographed as part of it
  const over = await page.evaluate(sel => {
    const el = document.querySelector(sel), r = el.getBoundingClientRect(), bad = [];
    for (const fx of [.02, .25, .5, .75, .98]) for (const fy of [.1, .5, .9]) { const t = document.elementsFromPoint(r.left + r.width * fx, r.top + r.height * fy).find(e => getComputedStyle(e).pointerEvents !== 'none'); if (t && !el.contains(t) && !t.contains(el)) bad.push(t.id || t.className); }
    return bad;
  }, target.sel);
  if (over.length) throw new Error(`${what}: covered by ${[...new Set(over)].join(', ')}`);
  const shot = png.decode(await page.screenshot({ animations: 'disabled', caret: 'hide' }));
  // the browser paints a box on whole device pixels: from the rounded left edge to the rounded right edge
  const { rect } = s, bleed = Math.round((target.bleed || 0) * DPR), x0 = Math.round(rect.x * DPR), y0 = Math.round(rect.y * DPR), w = Math.round((rect.x + rect.w) * DPR) - x0, h = Math.round((rect.y + rect.h) * DPR) - y0;
  let img; try { img = png.crop(shot, x0 - bleed, y0 - bleed, w + 2 * bleed, h + 2 * bleed); } catch (e) { throw new Error(`${what}: not wholly on the screen (${e.message})`); }
  await page.evaluate(() => window.__hidden.forEach(e => { e.style.visibility = ''; }));
  const dir = path.join(OUT, id); fs.mkdirSync(dir, { recursive: true });
  const base = path.join(dir, T.variantId(v));
  fs.writeFileSync(base + '.png', png.encode(img));
  fs.writeFileSync(base + '.json', JSON.stringify({
    target: id, variant: { id: T.variantId(v), ...v }, selector: target.sel, state: target.state, app: version,
    units: 'dp (= CSS px); boxes are relative to the element; colours "#RRGGBB @alpha"',
    picture: { px: [img.w, img.h], perDp: DPR, bleedDp: target.bleed || 0, elementPx: [w, h] },
    // where the element starts inside its first pixel, for turning the boxes below into pixels of the picture
    origin: { x: +(rect.x * DPR - x0 + bleed).toFixed(3), y: +(rect.y * DPR - y0 + bleed).toFixed(3) },
    // behind: the first ancestor with a background; corners: what the picture really has at the element's four corners
    size: s.root.box.w + ' × ' + s.root.box.h, behind: s.behind, corners: [[0, 0], [w - 1, 0], [w - 1, h - 1], [0, h - 1]].map(([x, y]) => png.hexAt(img, x + bleed, y + bleed)), fontsUsed: fonts, spec: s.root
  }, null, 1) + '\n');
}

async function main(argv) {
  const ids = [], only = [];
  for (let i = 0; i < argv.length; i++) if (argv[i] === '--variant') only.push(argv[++i]); else ids.push(argv[i]);
  for (const id of ids) if (!T.TARGETS[id]) throw new Error(`no target "${id}" in targets.js`);
  app.requireBuild();
  const version = /VERSION_NAME=(\S+)/.exec(fs.readFileSync(path.join(__dirname, '..', '..', 'version.properties'), 'utf8'))[1];
  // one page per state, width and language; colour scheme and text size are switched in place
  const jobs = new Map();
  for (const [id, target] of Object.entries(T.TARGETS)) {
    if (ids.length && !ids.includes(id)) continue;
    for (const v of T.variantsOf(target)) {
      if (only.length && !only.includes(T.variantId(v))) continue;
      const key = [target.state, v.width, v.lang].join(' ');
      if (!jobs.has(key)) jobs.set(key, []);
      jobs.get(key).push([id, target, v]);
    }
  }
  if (!jobs.size) throw new Error('nothing to capture: no target has the variant ' + only.join(', '));
  const t0 = Date.now(), browsers = {}; let done = 0;
  try {
    for (const list of jobs.values()) {
      const { width } = list[0][2], browser = browsers[width] || (browsers[width] = await launch(width));
      const n = await reach(browser, list[0][1].state, list[0][2]), page = n.page, cdp = await page.context().newCDPSession(page);
      await cdp.send('DOM.enable'); await cdp.send('CSS.enable');
      const looks = [...new Set(list.map(([, , v]) => v.scheme + ' ' + v.text))];
      for (const look of looks) {
        const [scheme, text] = look.split(' ');
        await page.emulateMedia({ colorScheme: scheme, reducedMotion: 'reduce' });
        await page.evaluate(setTextSize, +text);
        for (const [id, target, v] of list) if (v.scheme + ' ' + v.text === look) { await shoot(page, cdp, id, target, v, version); done++; }
      }
      if (page.errors.length) throw new Error(`${list[0][1].state}: errors on the page: ${page.errors.join('; ')}`);
      await page.context().close();
    }
  } finally { for (const b of Object.values(browsers)) await b.close(); }
  console.log(`${done} pictures and spec sheets in ${((Date.now() - t0) / 1000).toFixed(0)} s: ${path.relative(process.cwd(), OUT)}`);
}

if (require.main === module) main(process.argv.slice(2)).catch(e => { console.error('capture: ' + e.message); process.exit(1); });
module.exports = { DPR, OUT };
