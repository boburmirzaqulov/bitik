'use strict';
/* Shared harness: runs the built web app (assets/) in Chromium on the app's real origin.
   The Content-Security-Policy names https://appassets.androidplatform.net, so the pages are served there
   through request interception: what the tests see is what the phone's WebView gets. */
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');
const reference = require('./reference');

const ASSETS = process.env.BITIK_ASSETS || path.join(__dirname, '..', '..', 'assets');   // BITIK_ASSETS: test another build
const SAMPLES = path.join(__dirname, '..', '.samples');
const BASE = 'https://appassets.androidplatform.net/';
const MIME = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.mjs': 'text/javascript', '.css': 'text/css', '.woff2': 'font/woff2', '.wasm': 'application/wasm', '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png' };

function requireBuild() {
  for (const f of ['index.html', 'editor.html', 'i18n.js']) {
    if (!fs.existsSync(path.join(ASSETS, f))) throw new Error('assets/' + f + ' is missing: run ./setup-libs.sh and ./build.sh --assets first');
  }
  if (!fs.existsSync(path.join(SAMPLES, 'evil.docx'))) throw new Error('tests/.samples is missing: run python3 tests/make_samples.py first');
}
const sample = name => path.join(SAMPLES, name);

/* What the app really offers the pages (Bridge.java). A stand-in answers undefined for every other name, as the WebView does, so a page that calls what is gone fails here too:
   `get: (t, k) => ${GONE} ? undefined : ...`. */
const METHODS = [...fs.readFileSync(path.join(__dirname, '../../app/src/main/kotlin/uz/bitik/muharrir/Bridge.java'), 'utf8').matchAll(/@JavascriptInterface\s+public \S+ (\w+)\(/g)].map(m => m[1]);
const GONE = `!${JSON.stringify(METHODS)}.includes(k)`;

/* A minimal stand-in for the Android bridge: nothing does anything. */
const FAKE_BRIDGE = `window.BitikAndroid = new Proxy({}, { get: (t, k) =>
  ${GONE} ? undefined : k === 'openUri' ? () => '' : () => {} });`;

/**
 * Opens an app page in a fresh browser context (opts: before(context), touch, lang, bridge, seed, reducedMotion, viewport, colorScheme or dark;
 * reference: true: index.html is the frozen page that still has the web home page, reference.js).
 * The returned page carries what happened on it:
 *   page.hits   values a hostile payload reported (window.PWNED = n); must stay empty
 *   page.ext    addresses outside the app that the page tried to open (the phone asks the user first)
 *   page.navs   main-frame navigations inside the app, as "/path?query"
 *   page.errors uncaught errors and console errors, including CSP violations
 */
async function open(browser, pageName, opts = {}) {
  const ctx = opts.context || await browser.newContext({ viewport: opts.viewport || { width: 420, height: 860 }, acceptDownloads: true, hasTouch: !!opts.touch, reducedMotion: opts.reducedMotion ? 'reduce' : 'no-preference', colorScheme: opts.colorScheme || (opts.dark ? 'dark' : 'light') });
  if (!opts.context) {
    await ctx.route(/^https:\/\/appassets\.androidplatform\.net\//, route => {
      const u = new URL(route.request().url());
      const file = path.join(ASSETS, decodeURIComponent(u.pathname === '/' ? '/index.html' : u.pathname)), frozen = opts.reference ? reference.serve(u.pathname) : null;
      if (frozen !== null) return route.fulfill({ status: 200, body: frozen, headers: { 'content-type': MIME[path.extname(file)], 'cache-control': 'no-cache' } });
      fs.readFile(file, (err, body) => err ? route.fulfill({ status: 404, body: '' })
        : route.fulfill({ status: 200, body, headers: { 'content-type': MIME[path.extname(file)] || 'application/octet-stream', 'cache-control': 'no-cache' } }));
    });
    await ctx.exposeBinding('__bitikHit', ({ page }, v) => { if (page && page.hits) page.hits.push(String(v)); });
    await ctx.addInitScript(`try { if (!localStorage.getItem('bitik.lang')) localStorage.setItem('bitik.lang', ${JSON.stringify(opts.lang || 'uz')}); } catch (e) {}
      Object.defineProperty(window, 'PWNED', { configurable: true, get() {}, set(v) { window.__bitikHit(v); } });
      ${opts.bridge ? FAKE_BRIDGE : ''}`);
    if (opts.before) await opts.before(ctx);
    if (opts.seed) await ctx.addInitScript(opts.seed);
  }
  const page = await ctx.newPage();
  page.hits = []; page.ext = []; page.navs = []; page.errors = [];
  await page.route(/^(?!https:\/\/appassets\.androidplatform\.net\/)https?:/, route => { page.ext.push(route.request().url()); route.fulfill({ status: 204, body: '' }); });   // 204: the page stays where it is
  page.on('framenavigated', f => { if (f === page.mainFrame() && f.url().startsWith(BASE)) { const u = new URL(f.url()); page.navs.push(u.pathname + u.search); } });
  page.on('pageerror', e => page.errors.push('error: ' + e.message));
  page.on('console', m => { if (m.type() === 'error' && !/Failed to load resource|ERR_FAILED|sandboxed and the 'allow-scripts'/.test(m.text())) page.errors.push('console: ' + m.text().slice(0, 200)); });
  await page.goto(BASE + pageName);
  await page.waitForTimeout(700);
  page.navs.length = 0;
  return page;
}

/** Gives a file to the page the way the file picker does and waits for the viewer or editor to show it. */
async function openFile(page, name, wait = 3500) {
  await page.setInputFiles('#fileIn', sample(name));
  await page.waitForTimeout(wait);
}

/** Taps every link in the document area, plus a few points of the screen (for invisible full-screen links). */
async function tapEverything(page) {
  const links = page.locator('#vbody a, #doc a');
  const n = await links.count();
  for (let i = 0; i < n; i++) await links.nth(i).click({ timeout: 1200, force: true }).catch(() => {});
  for (const t of ['EVIL1', 'EVIL2', 'EVIL3', 'EVIL4', 'EVILP', 'EVILH1', 'EVILH2', 'EVILH3', 'EVILH4', 'EVILF', 'EVILS', 'havola', 'OVERLAY', 'REL', 'SELF1', 'SELF2', 'SELF3', 'SELF4']) {
    const l = page.getByText(t, { exact: true });
    if (await l.count().catch(() => 0)) await l.first().click({ timeout: 1200, force: true }).catch(() => {});
  }
  if (await page.locator('#vbody').count()) for (const [x, y] of [[210, 300], [210, 500], [100, 220], [300, 700]]) await page.mouse.click(x, y).catch(() => {});
  await page.waitForTimeout(600);
  return n;
}

/** A two-finger pinch around (x, y): the fingers go from `from` px apart to `to` px apart; release: lift them.
 *  Needs a page opened with { touch: true }. */
async function pinch(page, x, y, from, to, { steps = 8, release = true } = {}) {
  const cdp = page.__cdp || (page.__cdp = await page.context().newCDPSession(page));
  const pts = d => [{ x: x - d / 2, y, id: 1 }, { x: x + d / 2, y, id: 2 }];
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: pts(from) });
  for (let i = 1; i <= steps; i++) { await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: pts(from + (to - from) * i / steps) }); await page.waitForTimeout(20); }
  if (release) await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
}
async function liftFingers(page) { await page.__cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] }); }

const text = (page, sel = '#vbody') => page.evaluate(s => { const e = document.querySelector(s); return e ? e.innerText.replace(/\s+/g, ' ').trim() : ''; }, sel);

/* Flags for a browser that lays a page out as a phone's WebView does, for the tests that compare it with Android pixel by pixel.
   - The pixel ratio is the browser's own, not a context's deviceScaleFactor (which only enlarges a layout made at 1x).
   - Letters are not hinted. Android never hints; headless Chromium does unless it is told not to, and what it does when it
     is not told differs from build to build (the one on CI hints fully, the one on a developer's machine may not). Hinting
     moves every letter's width to whole pixels: a line of 30 letters came out 3 px shorter on CI than on Android. */
const phoneArgs = dpr => ['--force-device-scale-factor=' + dpr, '--font-render-hinting=none'];

/* CSS zoom is counted in another way before Chromium 128, and such WebViews are in use: Android 15's emulator has 124. BITIK_OLD_ZOOM=1 runs a test file with that. */
const OLD_ZOOM = ['--disable-blink-features=StandardizedBrowserZoom'];
const launch = ({ oldZoom = process.env.BITIK_OLD_ZOOM === '1' } = {}) => chromium.launch({ args: oldZoom ? OLD_ZOOM : [] });

module.exports = { BASE, ASSETS, METHODS, GONE, launch, phoneArgs, requireBuild, sample, open, openFile, tapEverything, text, pinch, liftFingers };
