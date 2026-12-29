#!/usr/bin/env node
'use strict';
/* Photographs and measures pieces of the REAL web app (built into assets/), for the people who rebuild them in Compose; pieces of the home page,
   Settings and Diagnostics, which the app no longer has as web pages, from the frozen one (tests/parity/reference/).
     node capture.js                       everything in targets.js
     node capture.js btn-primary toast     only these targets
     node capture.js --variant w360-light-t100-uz   only this variant (may be repeated)
     node capture.js --large-text          also the optional variants at 200 % (130 % is always captured; the text sizes of Android 15 and later)
     node capture.js --phone               also the optional variants at other densities (394 dp at 3.25 px per dp, 360 dp at 3); with both, also 130 and 200 % on those two
   For each target and variant: out/web/<target>/<variant>.png (the element at the preview renderer's 2.625 px per dp) and
   <variant>.json (the spec sheet). See README.md. */
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');
const app = require('../lib/app');
const { openNative } = require('../lib/native');
const png = require('./lib/png');
const { moveAside, settleRings, specSheet } = require('./lib/sheet');
const { setPhone } = require('../lib/textsize');
const { webHash, assetsMatchWeb } = require('./lib/fresh');
const reference = require('../lib/reference');
const T = require('./targets');

const DPR = T.DPR;          // 420 dpi, what the Compose previews are rendered at; a variant may say another one (dpr)
const dprOf = v => v.dpr || DPR;
const OUT = process.env.PARITY_WEB || path.join(__dirname, 'out', 'web');

const STEPS = {
  open: (n, file, name) => n.open(file, { name, uri: 'content://test.files/document/' + (name || file) }),
  click: (n, sel) => n.page.click(sel),
  hold: (n, sel) => n.page.locator(sel).dispatchEvent('contextmenu'),
  fill: (n, sel, text) => n.page.fill(sel, text),
  focus: (n, sel) => n.page.focus(sel),
  press: (n, sel, key) => n.page.press(sel, key),
  // only the text itself, not an icon beside it, and never two texts at once: nothing may go missing unnoticed
  text: (n, sel, s) => n.page.locator(sel).evaluate((e, s) => {
    const w = document.createTreeWalker(e, NodeFilter.SHOW_TEXT), l = []; while (w.nextNode()) if (w.currentNode.data.trim()) l.push(w.currentNode);
    if (l.length !== 1) throw new Error(`the element has ${l.length} texts, not one`); l[0].data = s;
  }, s),
  say: async (n, sel, s) => STEPS.text(n, sel, await n.page.evaluate(s => I18N.T(s), s)),
  top: (n, sel) => n.page.locator(sel).evaluate(e => { e.scrollTop = 0; }),
  mark: (n, sel, name) => n.page.locator(sel).evaluate((e, name) => e.classList.add(name), name),
  wait: (n, sel) => n.page.waitForSelector(sel, { state: 'visible' })
};

/* The pixel ratio must be the browser's own (--force-device-scale-factor), as on a phone. The usual way in tests, a
   context's deviceScaleFactor, only enlarges the finished layout: there a 1px border is 3 px wide and line heights are
   rounded to whole CSS px, while a phone lays out in device pixels (border 2 px, a 15 px line 17.5 instead of 18).
   With its own ratio the page must take its size from the window, so there is one browser per width and ratio. */
const launch = (width, dpr) => chromium.launch({ args: [...app.phoneArgs(dpr), '--disable-lcd-text', `--window-size=${width},${T.HEIGHT[width]}`] });   // without hinting: lib/app.js; and without the coloured edges that a computer's screen gives small letters at 2 px per dp, a phone's never
/* the tests' harness decides the rest of the page's surroundings; the time and the time zone are added here */
const withDevice = browser => ({
  newContext: async o => {
    const ctx = await browser.newContext({ ...o, viewport: null, locale: 'uz-UZ', timezoneId: 'Asia/Tashkent' });
    await ctx.clock.setFixedTime(new Date(T.NOW));          // Date stands still, timers run
    return ctx;
  }
});

/** Waits until the page has stopped changing: the same DOM, the same places and nothing animated or loading for 300 ms
 *  (longer than the app's own short delays), after which what the last step started is done. */
async function atRest(page) {
  await page.evaluate(async () => {
    const look = () => document.body.outerHTML.length + '|' + [...document.querySelectorAll('body *')].map(e => { const r = e.getBoundingClientRect(); return [r.left, r.top, r.width, r.height, getComputedStyle(e).opacity].join(); }).join(';')
      + '|' + document.getAnimations().length + '|' + document.fonts.status + '|' + [...document.images].filter(i => !i.complete).length;
    const now = () => performance.now(), t0 = now(); let was = look(), since = now();
    while (now() - since < 300) { if (now() - t0 > 15000) throw new Error('the page does not come to rest'); await new Promise(r => setTimeout(r, 50)); const is = look(); if (is !== was) { was = is; since = now(); } }
  });
}

/** Opens the app in a state. The returned page is at rest: no animation, no pending timer, fonts loaded. */
async function reach(browser, stateName, { width, lang, dpr = DPR }) {
  const st = T.STATES[stateName];
  const seed = 'window.__firstTimer = setTimeout(() => {});' + (st.seed === 'lists' ? Object.entries({ ...T.LISTS, ...st.lists }).map(([k, v]) => `if (!localStorage.getItem(${JSON.stringify(k)})) localStorage.setItem(${JSON.stringify(k)}, ${JSON.stringify(JSON.stringify(v))});`).join('') : '');
  const n = await openNative(withDevice(browser), { lang, seed, reducedMotion: true, reference: !!st.reference });
  const page = n.page;
  const got = await page.evaluate(() => [innerWidth, innerHeight, devicePixelRatio]);
  if (got.join() !== [width, T.HEIGHT[width], dpr].join()) throw new Error(`the page is ${got.join(' × ')}, not ${width} × ${T.HEIGHT[width]} × ${dpr}`);
  await page.evaluate(() => {          // a constructed sheet: the page's security policy has nothing against it
    const s = new CSSStyleSheet(); s.replaceSync('*,*::before,*::after{transition:none!important;animation:none!important;caret-color:transparent!important}::selection{background-color:rgba(51,181,229,.4)}');
    document.adoptedStyleSheets = [...document.adoptedStyleSheets, s];
  });
  // (::selection: the page has none, and what is selected has the browser's colour: here that of Chromium for Android, as in BitikColors.selection, and not this machine's)
  // Android's font of `monospace`, which this machine lacks: the previews' renderer has the same file (fonts/, README)
  if (st.mono) await page.evaluate(async b64 => {
    const f = new FontFace('Droid Sans Mono', Uint8Array.from(atob(b64), c => c.charCodeAt(0))); document.fonts.add(await f.load());
    const s = new CSSStyleSheet(); s.replaceSync(':root{--mono:"Droid Sans Mono"!important}'); document.adoptedStyleSheets = [...document.adoptedStyleSheets, s];
  }, fs.readFileSync(path.join(__dirname, 'fonts', 'DroidSansMono.ttf')).toString('base64'));
  for (const [verb, ...args] of st.steps) await STEPS[verb](n, ...args);
  await atRest(page);
  await page.evaluate(keep => {
    for (let i = setTimeout(() => {}); i >= window.__firstTimer; i--) try { clearTimeout(i); } catch { /* the number of a requestIdleCallback (thumbs.js), which the clock of the tests does not let go this way */ }          // a toast and the page pill would leave by themselves: they stay
    if (!keep && document.activeElement) document.activeElement.blur();
  }, !!st.keepFocus);
  return n;
}

/** Which font files the browser used for each text of the last spec sheet. */
async function usedFonts(cdp) {
  const { result } = await cdp.send('Runtime.evaluate', { expression: '__parityText.length', returnByValue: true }), out = [];
  await cdp.send('DOM.getDocument', { depth: 0 });
  for (let i = 0; i < result.value; i++) {
    const { result: { objectId } } = await cdp.send('Runtime.evaluate', { expression: `__parityText[${i}]` });
    const { nodeId } = await cdp.send('DOM.requestNode', { objectId }), ids = [nodeId];
    // the text of a field is in the browser's own tree under the <input>
    const { node } = await cdp.send('DOM.describeNode', { objectId, depth: -1, pierce: true }), deep = []; (function walk(n) { for (const k of [...(n.shadowRoots || []), ...(n.children || [])]) { deep.push(k.backendNodeId); walk(k); } })(node.nodeName === 'INPUT' ? node : {});
    if (deep.length) ids.push(...(await cdp.send('DOM.pushNodesByBackendIdsToFrontend', { backendNodeIds: deep })).nodeIds);
    let n = 0;
    for (const id of ids) for (const f of (await cdp.send('CSS.getPlatformFontsForNode', { nodeId: id }).catch(() => ({ fonts: [] }))).fonts) { n++; const s = `${f.postScriptName || f.familyName}${f.isCustomFont ? '' : ' (system)'}`; if (!out.includes(s)) out.push(s); }
    if (!n) throw new Error('the browser does not say which font drew text ' + i);
  }
  return out;
}

const SIDES = ['left', 'top', 'right', 'bottom'];
async function shoot(page, cdp, id, target, v) {
  const what = `${id} ${T.variantId(v)}`, all = page.locator(target.sel).filter({ visible: true }), count = await all.count();
  if (count !== 1) throw new Error(`${what}: "${target.sel}" matches ${count} visible elements, not one`);
  const el = await all.elementHandle();          // from here on this element, not whatever the selector finds first
  const missing = await el.evaluate((e, expect) => {
    const flat = s => s.replace(/\s+/g, ' ').trim(), T = window.I18N.T, text = flat(e.textContent);
    if (Array.isArray(expect)) return expect.filter(t => !text.includes(flat(t)) && !text.includes(flat(T(t))));
    return [e, ...e.querySelectorAll('*')].some(x => [expect.label, T(expect.label)].includes(x.getAttribute('aria-label'))) ? [] : [expect.label];
  }, target.expect);
  if (missing.length) throw new Error(`${what}: this is not the expected element, it lacks "${missing.join('", "')}"`);
  await page.evaluate(([root, hide, move]) => {
    window.__hidden = hide.flatMap(s => { const l = [...document.querySelectorAll(s)]; if (!l.length) throw new Error('nothing to hide at ' + s); return l; }); window.__hidden.forEach(e => { e.style.visibility = 'hidden'; });
  }, [el, target.hide || []]);
  try { return await photograph(page, cdp, id, target, v, el, what); }
  // also after a failure: the next piece is taken from the same page
  finally { await page.evaluate(() => { (window.__hidden || []).forEach(e => { e.style.visibility = ''; }); for (const [e, was] of (window.__moved || []).reverse()) if (was === null) e.removeAttribute('style'); else e.setAttribute('style', was); window.__moved = []; }); }
}
async function photograph(page, cdp, id, target, v, el, what) {
  const DPR = dprOf(v);
  for (const m of [].concat(target.move || [])) await el.evaluate(moveAside, m);
  await el.evaluate(e => e.scrollIntoView({ block: 'nearest' }));
  await el.evaluate(settleRings, { whole: target.whole || false, top: target.wholeTop || false, cut: !!target.cut, noLayer: !!target.noLayer });          // after the scrolling, which decides where the piece lies
  await page.evaluate(async () => { await document.fonts.ready; await new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))); if (document.fonts.status !== 'loaded') throw new Error('fonts are still loading'); });
  const s = await el.evaluate(specSheet, target.screen || target.cut ? { over: target.over || [], asPicture: target.asPicture || [] } : null), fonts = await usedFonts(cdp);
  // something lying over the element would be photographed as part of it
  const over = await el.evaluate(el => {
    const r = el.getBoundingClientRect(), bad = [];
    for (const fx of [.02, .25, .5, .75, .98]) for (const fy of [.1, .5, .9]) { const t = document.elementsFromPoint(r.left + r.width * fx, r.top + r.height * fy).find(e => getComputedStyle(e).pointerEvents !== 'none'); if (t && !el.contains(t) && !t.contains(el)) bad.push(t.id || t.className); }
    return bad;
  });
  if (over.length && !target.screen) throw new Error(`${what}: covered by ${[...new Set(over)].join(', ')}`);
  const shot = png.decode(await page.screenshot({ animations: 'disabled', caret: 'hide' }));
  // what the capture saw goes with a complaint about it: a person will want to look
  const seen = message => Object.assign(new Error(message), { shot });
  // The browser paints a box on whole device pixels: from the rounded left edge to the rounded right edge. It rounds what it counts in,
  // 64ths of a device pixel, so that is rounded to first: an edge at exactly half a pixel comes to JavaScript as 1652.4999999 and was
  // taken for pixel 1652, where the browser paints from 1653 (a toast at 130 %: the picture began a row above the toast).
  const edge = v => Math.round(Math.round(v * DPR * 64) / 64);
  const { rect } = s, x0 = edge(rect.x), y0 = edge(rect.y), w = edge(rect.x + rect.w) - x0, h = edge(rect.y + rect.h) - y0;
  const room = { left: x0, top: y0, right: shot.w - x0 - w, bottom: shot.h - y0 - h }, bleed = {}, cutAt = [];
  for (const k of SIDES) { bleed[k] = Math.round(s.reach[k] * DPR); if (bleed[k] > room[k]) { if (!target.atEdge) throw seen(`${what}: the shadow or the outline reaches past the ${k} edge of the screen: give the target a "move"`); bleed[k] = room[k]; cutAt.push(k); } }
  if (room.left < 0 || room.top < 0 || room.right < 0 || room.bottom < 0) throw seen(`${what}: not wholly on the screen`);
  const img = png.crop(shot, x0 - bleed.left, y0 - bleed.top, w + bleed.left + bleed.right, h + bleed.top + bleed.bottom);
  // around a piece with a shadow the picture must end in the plain background; otherwise the shadow is cut off or a neighbour is in it
  const behind = [1, 3, 5].map(i => parseInt(s.behind.slice(i, i + 2), 16));
  for (const k of SIDES) if (bleed[k] && !cutAt.includes(k)) for (let i = 0, n = k === 'left' || k === 'right' ? img.h : img.w; i < n; i++) {
    const p = k === 'left' ? png.at(img, 0, i) : k === 'right' ? png.at(img, img.w - 1, i) : png.at(img, i, k === 'top' ? 0 : img.h - 1);
    if (cutAt.length && (k === 'top' || k === 'bottom' ? i < 2 || i > n - 3 : false)) continue;
    if (Math.max(...behind.map((v, c) => Math.abs(v - p[c]))) > 1) throw seen(`${what}: the ${k} edge of the picture is ${png.hex(p)}, not the background ${s.behind}`);
  }
  const system = fonts.filter(f => f.endsWith('(system)')), known = target.systemFont && target.systemFont[v.lang];
  if (system.length && !known) throw new Error(`${what}: drawn with a font of this machine, ${system.join(', ')}: not what a phone shows. Is web/fonts complete? If the app's font really lacks these letters, say so in systemFont`);
  if (known && !system.length) throw new Error(`${what}: the app's own font draws all of it now: remove its systemFont`);
  const dir = path.join(OUT, id); fs.mkdirSync(dir, { recursive: true });
  const base = path.join(dir, T.variantId(v)), dp = o => Object.fromEntries(SIDES.map(k => [k, +(o[k] / DPR).toFixed(2)]));
  fs.writeFileSync(base + '.png', png.encode(img));
  const sheet = JSON.stringify({
    target: id, variant: { id: T.variantId(v), ...v }, selector: target.sel, state: target.state, made: webHash(id), browser: page.context().browser().browserType().name() + ' ' + page.context().browser().version(),
    // whose text sizes these are, and what the page itself has made of them: compare.js refuses a pair whose two sides stand for different Androids
    ...(v.text !== 100 ? { textSizes: { android: T.ANDROID, percent: v.text, sp14: await page.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue('--sp14').trim()) } } : {}),
    ...(known ? { notComparable: `${known}; drawn with ${system.join(', ')}` } : {}),
    units: 'dp (= CSS px); boxes are relative to the element; colours "#RRGGBB @alpha"',
    picture: { px: [img.w, img.h], perDp: DPR, elementPx: [w, h], bleedPx: bleed, bleedDp: dp(bleed), ...(cutAt.length ? { cutAtScreenEdge: cutAt } : {}) },
    // where the element starts inside its first pixel, for turning the boxes below into pixels of the picture
    origin: { x: +(rect.x * DPR - x0 + bleed.left).toFixed(4), y: +(rect.y * DPR - y0 + bleed.top).toFixed(4) },
    size: s.root.box.w + ' × ' + s.root.box.h, ...(target.screen ? { leftToThePicture: s.leftOut, coloursLeft: s.leftColours } : target.cut ? { cutOff: s.leftOut, coloursLeft: s.leftColours } : {}), behind: s.behind, fontsUsed: fonts, spec: s.root
  }, null, 1).replace(/\[[^[\]{}]*\]/g, m => m.replace(/\n\s*/g, ' ')).replace(/\{[^[\]{}]*\}/g, m => m.length < 160 ? m.replace(/\n\s*/g, ' ') : m);          // short lists and boxes on one line
  fs.writeFileSync(base + '.json', sheet + '\n');
  return known ? `${what}: ${known}` : null;
}

async function main(argv) {
  const ids = [], only = []; let largeText = false, phone = false;
  for (let i = 0; i < argv.length; i++) if (argv[i] === '--variant') only.push(argv[++i]); else if (argv[i] === '--large-text') largeText = true; else if (argv[i] === '--phone') phone = true; else if (argv[i].startsWith('--')) throw new Error('unknown option ' + argv[i]); else ids.push(argv[i]);
  for (const id of ids) if (!T.TARGETS[id]) throw new Error(`no target "${id}" in targets.js`);
  app.requireBuild();
  if (!assetsMatchWeb(app.ASSETS)) throw new Error('assets/ was not built from the present web/: run bash build.sh --assets');
  if (reference.changed()) throw new Error(`tests/parity/reference is not as it was frozen (${reference.changed()}): README.md, "The reference"`);
  // one page per state, width, pixel ratio and language; colour scheme and text size are switched in place
  const jobs = new Map();
  for (const [id, target] of Object.entries(T.TARGETS)) {
    if (ids.length && !ids.includes(id)) continue;
    for (const v of T.variantsOf(target, { largeText, phone })) {
      if (only.length && !only.includes(T.variantId(v))) continue;
      const key = [target.state, v.width, dprOf(v), v.lang].join(' ');
      if (!jobs.has(key)) jobs.set(key, []);
      jobs.get(key).push([id, target, v]);
    }
  }
  if (!jobs.size) throw new Error('nothing to capture: no target has the variant ' + only.join(', '));
  // One browser at a time (each is a few hundred megabytes, and a desk is shared), or as many as PARITY_BROWSERS says (CI: two): each takes
  // the next job when it is done with one. The jobs of one width and pixel ratio together: they are a browser's own.
  const many = Number(process.env.PARITY_BROWSERS || 1); if (!Number.isInteger(many) || many < 1 || many > 8) throw new Error('PARITY_BROWSERS is a number from 1 to 8');
  const browserOf = list => list[0][2].width + ' ' + dprOf(list[0][2]), order = [...jobs.values()].sort((a, b) => browserOf(a) < browserOf(b) ? -1 : browserOf(a) > browserOf(b) ? 1 : 0);
  const t0 = Date.now(), odd = [], missed = []; let done = 0, next = 0, broken = false;
  /* A piece that cannot be photographed stops the capture, as ever. Not at another font size or on another phone: there "its shadow
     does not fit on the screen" or "something lies over it" is a finding about the piece, and the pairs after it are wanted too. The
     variant gets a sheet that says why, without a picture (and the whole screen as <variant>.screen.png), and compare.js fails the
     pair with that reason. */
  const miss = async (page, id, v, e) => {
    const base = path.join(OUT, id, T.variantId(v)); fs.mkdirSync(path.dirname(base), { recursive: true }); fs.rmSync(base + '.png', { force: true });
    // the whole screen, for a person who asks why: as the capture saw it, or, if it did not get that far, as it is now
    if (e.shot) fs.writeFileSync(base + '.screen.png', png.encode(e.shot)); else await page.screenshot({ path: base + '.screen.png', animations: 'disabled', caret: 'hide' }).catch(() => {});
    fs.writeFileSync(base + '.json', JSON.stringify({ target: id, variant: { id: T.variantId(v), ...v }, made: webHash(id), cannotCapture: e.message.replace(`${id} ${T.variantId(v)}: `, '') }, null, 1) + '\n');
    missed.push(e.message);
  };
  const work = async () => { let browser = null, open = ''; try {
    while (next < order.length && !broken) {
      const list = order[next++];
      if (browserOf(list) !== open) { if (browser) await browser.close(); browser = null; browser = await launch(list[0][2].width, dprOf(list[0][2])); open = browserOf(list); }
      const n = await reach(browser, list[0][1].state, list[0][2]), page = n.page, cdp = await page.context().newCDPSession(page);
      await cdp.send('DOM.enable'); await cdp.send('CSS.enable');
      const looks = [...new Set(list.map(([, , v]) => v.scheme + ' ' + v.text))];
      for (const look of looks) {
        const [scheme, text] = look.split(' ');
        await page.emulateMedia({ colorScheme: scheme, reducedMotion: 'reduce' });
        await setPhone(page, +text / 100, { android: T.ANDROID });          // as the phone's own setting does it, with Android's sizes: web/textsize.js
        // scrolled as far as it goes, again at every text size: the page is longer then
        const end = T.STATES[list[0][1].state].end; if (end) await page.locator(end).evaluate(e => { e.scrollTop = e.scrollHeight; });
        // a sheet that writes its text again for the new size (Diagnostika) gets the state's own again
        for (const [verb, ...args] of T.STATES[list[0][1].state].steps) if (verb === 'text' || verb === 'say') await STEPS[verb](n, ...args);
        await atRest(page);
        for (const [id, target, v] of list) if (v.scheme + ' ' + v.text === look) {
          try { const o = await shoot(page, cdp, id, target, v); if (o) odd.push(o); done++; }
          catch (e) { if (!T.optionOf(T.variantId(v)) && !T.isLargeText(T.variantId(v))) throw e; await miss(page, id, v, e); }
        }
      }
      const { state } = list[0][1], { errors } = T.STATES[state], unknown = page.errors.filter(e => !errors || !errors.test(e));
      if (unknown.length) throw new Error(`${state}: errors on the page: ${unknown.join('; ')}`);
      await page.context().close();
    }
  } catch (e) { broken = true; throw e; } finally { if (browser) await browser.close(); } };
  const ends = await Promise.allSettled(Array.from({ length: many }, work)), bad = ends.find(e => e.status === 'rejected'); if (bad) throw bad.reason;
  console.log(`${done} pictures and spec sheets in ${((Date.now() - t0) / 1000).toFixed(0)} s: ${path.relative(process.cwd(), OUT)}`);
  console.log(`large text: the web side has the text sizes of Android ${T.ANDROID} and later (tests/fixtures/font-scale.json)`);
  if (odd.length) console.log(`NOT COMPARABLE (${odd.length}), drawn with a font of this machine:\n  ${odd.join('\n  ')}`);
  if (missed.length) console.log(`NOT CAPTURED (${missed.length}), optional variants; the comparison fails them with the reason:\n  ${missed.join('\n  ')}`);
}

if (require.main === module) main(process.argv.slice(2)).catch(e => { console.error('capture: ' + e.message); process.exit(1); });
module.exports = { DPR, OUT };
