'use strict';
/* MEASUREMENT ONLY (start-trace.js). The start time measurement (tests/device/start-time.js) without a device: the numbers it reads, the data it puts into the
   real page through DevTools, and a whole run against a pretended phone (fixtures/pretended-phone.sh stands in for adb and runs
   the device's commands in this computer's shell, lib/watch.sh included). What only a real Android can show is left to CI. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { chromium } = require('playwright');
const app = require('./lib/app');
const { openNative } = require('./lib/native');
const st = require('./device/start-time');

let dir;
const PATH = process.env.PATH, FAKES = 'adb am cmd content date dumpsys getprop input ls pidof pm ps screencap uiautomator wm settings svc logcat nproc'.split(' ');
const put = (name, text) => fs.writeFileSync(path.join(dir, name), text);
before(() => {
  dir = fs.mkdtempSync(path.join(os.tmpdir(), 'bitik-phone-'));
  fs.mkdirSync(path.join(dir, 'bin'));
  fs.copyFileSync(path.join(__dirname, 'fixtures', 'pretended-phone.sh'), path.join(dir, 'phone')); fs.chmodSync(path.join(dir, 'phone'), 0o755);
  for (const f of FAKES) fs.symlinkSync('../phone', path.join(dir, 'bin', f));
  put('boot', String(BigInt(Date.now()) * 1000000n));
  put('trace', ''); put('calls', ''); put('old.apk', '1.0 2500'); put('new.apk', '2.0 600');
  process.env.PHONE = dir; process.env.PATH = path.join(dir, 'bin') + ':' + PATH;
});
after(() => { process.env.PATH = PATH; fs.rmSync(dir, { recursive: true, force: true }); });
const calls = () => fs.readFileSync(path.join(dir, 'calls'), 'utf8').split('\n');
const APKS = () => [{ label: 'before', file: path.join(dir, 'old.apk'), bytes: 6e6 }, { label: 'after', file: path.join(dir, 'new.apk'), bytes: 7e6 }];


const tr = require('./device/start-trace');

test('a turn holds every variant once, and none always stands at the same place', () => {
  for (let r = 0; r < 6; r++) { const o = tr.order(r), n = tr.ALL.length; assert.equal(o.length, 4 * n); for (let k = 0; k < 4; k++) assert.deepEqual(o.slice(k * n, k * n + n).sort((a, b) => a - b), [...tr.ALL].sort((a, b) => a - b)); }
  for (const v of tr.ALL) assert.ok(new Set([0, 1, 2, 3, 4, 5].flatMap(r => tr.order(r).flatMap((x, i) => x === v ? [i % tr.ALL.length] : []))).size === tr.ALL.length);
});

test('a whole run against the pretended phone: every variant, its steps, the table', async () => {
  put('qemu', '1'); put('calls', ''); put('variants', '');
  const { samples } = await st.run({ apks: APKS(), rounds: 1, pause: 50, log: () => {}, fill: async () => put('full', ''), trace: { read: tr.read, order: tr.order, before: 2 } });
  assert.equal(samples.length, 2 + 20);
  assert.deepEqual(samples.slice(2).map(s => s.variant), tr.order(0));
  const seen = fs.readFileSync(path.join(dir, 'variants'), 'utf8').trim().split('\n').map(Number);
  seen.forEach((v, i) => { if (v === 5) assert.equal(seen[i + 1], 0, 'a start that does not count follows the one without the store'); });
  for (const s of samples) assert.deepEqual(Object.keys(s.steps), ['create<', 'write<', 'write< 2', 'js', 'page']);
  const s8 = samples.find(s => s.variant === 8).steps, s0 = samples.find(s => s.apk === 'after' && s.variant === 0).steps;
  assert.ok(s8['create<'] > 0 && s8['create<'] < 1500 && s0['page'] > s0['create<'], JSON.stringify([s0, s8]));
  const text = tr.report(samples);
  console.log(text);
  assert.match(text, /\| 0: as it is \| 4 \|/); assert.match(text, /\| write&lt; 2 \|/);
});

test('the real page tells its steps when the first page of a PDF is drawn; the late change comes after it', async () => {
  app.requireBuild();
  const browser = await chromium.launch();
  try {
    for (const variant of [0, 9, 10, 11]) {
      const { page } = await openNative(browser);
      await page.addInitScript(v => { const N = window.BitikAndroid, o = N.storeOpen; N.storeOpen = said => { const a = JSON.parse(o.call(N, said) || '{}'); a.variant = v; return JSON.stringify(a); }; const r = N.ready; N.ready = () => { window.__said = { atOnce: !!document.currentScript, shelf: !document.querySelector('#home').hidden }; if (r) r.call(N); }; }, variant);
      const lines = []; page.on('console', m => { if (m.text().startsWith('trace-page ')) lines.push(m.text()); });
      await page.reload(); await page.waitForTimeout(500);
      const pdf = fs.readFileSync(path.join(__dirname, '.samples', 'qidiruv.pdf')).toString('base64');
      await page.evaluate(async b => { const url = URL.createObjectURL(new Blob([Uint8Array.from(atob(b), c => c.charCodeAt(0))])); window.__bitikViewer.openFile({ name: 'qidiruv.pdf', mime: 'application/pdf', size: 1, url, uri: 'content://x/1' }); }, pdf);
      await page.waitForFunction(() => !window.__trace.list); await page.waitForTimeout(800);
      const steps = tr.read(lines.join('\n'), 0); console.log(variant, lines);
      assert.equal(lines.length, 1);
      for (const k of ['js', 'js-open<', 'js-open>', 'js-store', 'js-home<', 'js-home>', 'js-file', 'js-recent', 'js-pdfjs', 'js-bytes', 'js-end', 'js-ready', 'js-dcl<', 'js-dcl>', 'js-load', 'js-draws', 'page', 'frame']) assert.ok(k in steps, k);
      assert.deepEqual(await page.evaluate(() => window.__said), { atOnce: variant >= 10, shelf: variant !== 9 && variant !== 11 });
      assert.ok('js-set<' in steps);
      assert.match(await page.evaluate(() => localStorage.getItem('bitik.recent.v1')), /qidiruv/);
      assert.deepEqual(page.errors, []);
    }
  } finally { await browser.close(); }
});
