'use strict';
/* The start time measurement (tests/device/start-time.js) without a device: the numbers it reads, the data it puts into the
   real page through DevTools, and a whole run against a pretended phone (fixtures/pretended-phone.sh stands in for adb and runs
   the device's commands in this computer's shell, lib/watch.sh included). What only a real Android can show is left to CI. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { chromium } = require('playwright');
const app = require('../lib/app');
const { openNative } = require('../lib/native');
const st = require('../device/start-time');

let dir;
const PATH = process.env.PATH, FAKES = 'adb am cmd content date dumpsys getprop input ls pidof pm ps screencap uiautomator wm settings svc'.split(' ');
const put = (name, text) => fs.writeFileSync(path.join(dir, name), text);
before(() => {
  dir = fs.mkdtempSync(path.join(os.tmpdir(), 'bitik-phone-'));
  fs.mkdirSync(path.join(dir, 'bin'));
  fs.copyFileSync(path.join(__dirname, '../fixtures', 'pretended-phone.sh'), path.join(dir, 'phone')); fs.chmodSync(path.join(dir, 'phone'), 0o755);
  for (const f of FAKES) fs.symlinkSync('../phone', path.join(dir, 'bin', f));
  put('boot', String(BigInt(Date.now()) * 1000000n));
  put('calls', ''); put('caller.apk', 'the other app'); put('old.apk', '1.0 2500'); put('new.apk', '2.0 600');
  process.env.PHONE = dir; process.env.PATH = path.join(dir, 'bin') + ':' + PATH;
});
after(() => { process.env.PATH = PATH; fs.rmSync(dir, { recursive: true, force: true }); });
const calls = () => fs.readFileSync(path.join(dir, 'calls'), 'utf8').split('\n');
const APKS = () => [{ label: 'before', file: path.join(dir, 'old.apk'), bytes: 6e6 }, { label: 'after', file: path.join(dir, 'new.apk'), bytes: 7e6 }];

test('usable lies between the last picture that was different and the first of those that stay', () => {
  const pic = (ms, c) => `17000000${String(ms).padStart(5, '0')}000000 ${c.repeat(32)}\n`;
  const am = 'Status: ok\nLaunchState: COLD\nTotalTime: 345\n';
  const r = st.readWatch('start 1700000000000000000\n' + pic(10, 'a') + pic(200, 'b') + pic(400, 'c') + pic(600, 'b') + pic(800, 'b') + am);
  assert.deepEqual([Math.round(r.ms), Math.round(r.step), r.picture[0], r.frame, r.ok, r.state], [500, 200, 'b', 345, true, 'COLD']);
  assert.deepEqual(r.changes, [10, 200, 400, 600]); assert.equal(r.tapped, null);
  assert.equal(Math.round(st.readWatch('start 1700000000000000000\n' + pic(10, 'a') + 'tap 1700000000150000000\n' + pic(200, 'b') + pic(400, 'c') + am).tapped), 150);
  assert.throws(() => st.readWatch('start 1700000000000000000\n1700000000010000000 d41d8cd98f00b204e9800998ecf8427e\n' + am), /no pictures/);
});

test('the longest frame of the scroll, and how long the first one was waited for', () => {
  const out = (...lines) => 'Status\n12.50 40.00\n---PROFILEDATA---\nFlags,IntendedVsync,FrameCompleted,\n' + lines.map(([a, b]) => `0,${a}000000,${b}000000,\n`).join('') + '---PROFILEDATA---\n';
  const frames = [[12000, 14000], [12600, 12620], [12620, 12650], [12650, 13000], [13000, 13016], [13016, 13030]];
  assert.deepEqual(st.readFrames(out(...frames) + out(...frames.slice(3))), { longest: 350, answer: 120, frames: 5 }, 'the one before the scroll does not count, and none counts twice');
  assert.throws(() => st.readFrames(out(...frames.slice(0, 4))), /only 3 frames/);
});

test('median and quartiles; a missing value does not count', () => {
  assert.deepEqual(st.stats([10, 1, null, 3, 2, 4]), { n: 5, median: 3, q1: 2, q3: 4, min: 1, max: 10 });
  assert.equal(st.stats([null]), null);
});

test('a real phone is refused before anything on it changes', async () => {
  put('qemu', '0'); put('calls', '');
  await assert.rejects(st.run({ apks: APKS(), rounds: 1, count: { home: 1, back: 1, file: 1 } }), /not an emulator/);
  assert.deepEqual(calls().filter(c => c && !/^wait-for-device|^shell getprop/.test(c)), []);
});

test('two versions in turns: the slower one is measured slower, a start cut short does not count', async () => {
  put('qemu', '1'); put('calls', ''); put('slow', '2');          // the first start does not count anyway, the second would
  const apks = APKS(), log = [];
  const { samples } = await st.run({ apks, rounds: 2, count: { home: 2, back: 1, file: 1 }, pause: 50, log: l => log.push(l), fill: async () => put('full', '') });
  assert.deepEqual(log.map(l => l.match(/: (\w+), (\w+)/).slice(1).join(' ')), ['before empty', 'before full', 'after empty', 'after full', 'after empty', 'after full', 'before empty', 'before full']);
  assert.equal(samples.length, 2 * 2 * 2 * 4);
  assert.ok(!fs.existsSync(path.join(dir, 'slow')), 'the start that hung on a white screen took place');
  for (const s of samples.filter(s => s.kind !== 'back')) {
    const need = s.apk === 'before' ? 2500 : 600;
    assert.ok(Math.abs(s.usable - need) <= s.step + 400, `usable ${s.usable} ms, the phone needed ${need}, step ${s.step}`);          // 400: the fake commands themselves, on the fast clock
    assert.deepEqual([s.app, s.web, s.frame], [102400, 51200, 123]);
  }
  // every measured copy was installed as an update over the first version
  const installs = calls().filter(c => /^(un)?install/.test(c)).map(c => c.startsWith('un') ? '-' : path.basename(c, '.apk'));
  assert.match(installs.join(' '), /- old old - old old - old new - old new - old new - old new - old old - old old -/);
  const rows = st.summarize(apks, samples), text = st.table(apks, rows), row = rows.find(r => r.kind === 'home' && r.state === 'full' && r.value === 'usable');
  assert.deepEqual(row.by.map(b => b.n), [4, 4]);
  assert.ok(row.by[0].median > row.by[1].median + 1000);
  assert.match(text, /\| before \(1\.0\) \| after \(2\.0\) \| difference \|/);
  assert.match(text, /Cold start, Home, full: memory of the app, MB \| \*\*100\*\* \(100–100\), 4× \| .* \| 0 \(0 %\)/);
  assert.match(text, /Cold start, Home, full: memory of both, MB \| \*\*150\*\*/);
  assert.match(text, /APK, MB \| 6\.00 \| 7\.00 \| 1\.00/);
});

test('a recent file tapped, the memory later and the frames of a scroll', async () => {
  put('qemu', '1'); put('calls', '');
  const apks = APKS(), { samples } = await st.run({ apks, rounds: 1, count: { home: 1, back: 0, file: 1, memory: 1, scroll: 1, tap: 2, later: 1 }, caller: path.join(dir, 'caller.apk'), pause: 50, later: 1200, log: () => {},
    fill: async () => put('full', ''), add: async () => put('recent', '') });
  const of = (kind, apk) => samples.filter(s => s.kind === kind && s.apk === apk);
  for (const [apk, need] of [['before', 2500], ['after', 600]]) {
    assert.deepEqual(['settled', 'background', 'scroll', 'tap', 'later'].map(k => of(k, apk).length), [1, 1, 1, 2, 1]);
    for (const s of of('tap', apk)) {          // its row looks different after each start, and Home is known all the same
      assert.ok(s.tapped >= 700 - s.step && s.tapped < 700 + s.step + 1000, `${s.tapped} ms after the tap, step ${s.step}`);
      assert.ok(s.usable - s.tapped >= need - 1 && s.usable - s.tapped < need + s.step + 1000, `tapped ${s.usable - s.tapped} ms after the start, Home needs ${need}`);
    }
    const [l] = of('later', apk); assert.ok(l.tapped >= 700 - l.step && l.tapped < 700 + l.step + 1000 && l.usable === undefined, JSON.stringify(l));
    assert.deepEqual(of('settled', apk).concat(of('background', apk)).map(s => [s.app, s.web, s.both]), [[102400, 51200, 153600], [102400, 51200, 153600]]);
    assert.equal(Math.round(of('scroll', apk)[0].longest), 420);
  }
  const text = st.table(apks, st.summarize(apks, samples));
  assert.match(text, /Recent PDF tapped as soon as Home is there, full: usable, ms after the tap/); assert.match(text, /Home scrolled at once, full: longest frame, ms \| \*\*420\*\*/);
  assert.match(text, /In the background, memory asked for, full: memory of both, MB \| \*\*150\*\*/); assert.doesNotMatch(text, /undefined|NaN/);
});

test('the data reaches the real page through DevTools, and Home shows it after a restart', async () => {
  app.requireBuild();
  const port = 20000 + process.pid % 20000, browser = await chromium.launch({ args: ['--remote-debugging-port=' + port] });
  try {
    const { page, store } = await openNative(browser);
    await page.evaluate(() => { window.BitikAndroid.favSaveBlob = (name, mime, b64, cb) => setTimeout(() => window.bitikCb(cb, JSON.stringify({ uri: 'content://uz.bitik.muharrir.fav/' + name, name, mime, size: atob(b64).length, copied: true })), 5); });
    assert.equal(await st.inPage(port, st.fillHome), 52);
    await assert.rejects(st.inPage(port, async () => { throw new Error('told'); }), /in the page: .*told/);
    await page.reload(); await page.waitForTimeout(1000);
    const seen = await page.evaluate(() => ({ covers: document.querySelectorAll('#favList .has-img').length, rows: document.querySelectorAll('#recent .rrow').length, photos: document.querySelectorAll('#recent .has-img').length,
      stars: document.querySelectorAll('#recent .rs').length, days: document.querySelector('#recent').innerText.includes('Bugun'), text: document.querySelector('#hMain').innerText }));
    assert.deepEqual([seen.covers, seen.rows, seen.photos, seen.stars, seen.days], [12, 40, 8, 12, false]);
    assert.match(seen.text, /Tanlangan 1\b[^]*Hujjat 1\.docx/);
    assert.equal(store.size, 20, 'the page kept every picture: none was swept away at the start');
    const kb = [...store.values()].map(v => v.bytes.length / 1024);
    assert.ok(Math.min(...kb) > 3 && Math.max(...kb) < 80, `pictures as large as real ones: ${kb.map(Math.round)}`);
    await page.screenshot({ path: path.join(process.env.SHOT || dir, 'home.png') });
    assert.deepEqual(page.errors, []);
  } finally { await browser.close(); }
});
