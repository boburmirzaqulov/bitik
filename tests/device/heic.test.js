'use strict';
/* A HEIC photo, which no WebView reads: Android unpacks it and the page shows it (AppFiles.servePhoto, HeicDecoder). Only a phone shows whether its decoder, the stream into the WebView and
   the page's viewer fit together; the rest is in PhonePhotosTest and tests/web/heic.test.js. Not every Android has the decoder. So the helper app unpacks the same picture first,
   without any code of Bitik's (lib/heic.js): where there is no decoder Bitik has to show its card, and the scenarios say that they were skipped; on CI that is a failure. Where it goes well a card
   is a fault of Bitik's.
   The picture is synthetic (tests/fixtures/heic/make.py). Run: tests/device/run.sh heic, on an emulator only. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const d = require('./lib/device');
const native = require('./lib/nativehome');
const { canUnpack } = require('./lib/heic');
const { MAIN, OPEN, CALLER } = d;

const ROOT = path.resolve(__dirname, '..', '..');
const BITIK_APK = process.env.BITIK_APK || path.join(ROOT, 'Bitik-sinov.apk');
const CALLER_APK = process.env.CALLER_APK || path.join(__dirname, 'out', 'caller.apk'), READER_APK = path.join(__dirname, 'out', 'reader.apk');
let env, p, ui, probe, can;

const hasBar = s => s.onScreen(s.find(ui('Boşqa amallar')));
const isCard = s => s.has({ contains: ui('HEIC rasm formatini bu yerda körsatib bölmaydi. «Boşqa ilovada oçiş»ni tanlang.') });
const unpacked = () => d.appNotes().filter(l => /^photo: 480x640 unpacked as 480x640 in \d+ ms$/.test(l)).length;
const COLOURS = { red: [220, 30, 30], green: [30, 160, 60], blue: [30, 60, 200], white: [240, 240, 240], black: [0, 0, 0] };
/** The colours of the four quarters of the photo in the middle of the screen, from the screen itself: above left and right, below left and right. */
function quarters() {
  const raw = d.adb(['exec-out', 'screencap'], { binary: true }), w = raw.readUInt32LE(0), h = raw.readUInt32LE(4), from = raw.length - w * h * 4;          // before the pixels: 12 or 16 bytes
  const at = (x, y) => { const i = from + (Math.round(h / 2 + y * w) * w + Math.round(w / 2 + x * w)) * 4, far = c => c.reduce((n, v, k) => n + Math.abs(v - raw[i + k]), 0);
    const [name, c] = Object.entries(COLOURS).sort((a, b) => far(a[1]) - far(b[1]))[0]; return far(c) < 90 ? name : `${raw[i]},${raw[i + 1]},${raw[i + 2]}`; };
  return [at(-.2, -.2), at(.2, -.2), at(-.2, .2), at(.2, .2)].join(' ');
}
const UPRIGHT = 'blue red white green', LEFT = 'red green blue white';
const seen = (what, want) => d.waitFor(what, () => { const q = quarters(); return q === want || new d.Miss(q); });
const shown = async (what, n = 1) => {
  await d.waitFor(`${what}: Android to unpack it`, () => unpacked() >= n || new d.Miss(JSON.stringify(d.appNotes())));
  await seen(`${what}: the photo, upright`, UPRIGHT);
};

function scenario(name, fn) {
  test('heic: ' + name, { timeout: 240000 }, async t => {
    let log;
    try {
      await d.reset();
      if (can) await fn(t);
      else {
        d.sendFromCaller('foto.heic');
        await d.waitScreen('the card, for this Android has no decoder', s => isCard(s) && hasBar(s));
        t.skip(`this Android has no decoder, Bitik shows the card (${probe})`);
      }
      log = d.readLog();
      assert.deepEqual(d.problems(log), [], 'crash or ANR in the log');
      d.processIsThere();
      assert.ok(!d.appNotes(log).some(l => /foto|nomi|kesik|content:/.test(l)), 'a name in the app\'s log lines');
    } catch (e) {
      t.diagnostic(`the picture without Bitik: ${probe}`);
      t.diagnostic(`evidence: ${path.relative(ROOT, d.capture('failures/heic ' + name, log))}`);
      throw e;
    }
  });
}

before(async () => {
  for (const f of [BITIK_APK, CALLER_APK, READER_APK]) assert.ok(fs.existsSync(f), `missing ${f} (see tests/device/run.sh)`);
  env = await d.prepareDevice({ bitikApk: BITIK_APK, callerApk: CALLER_APK, readerApk: READER_APK });
  p = native.pages(env.locale); ui = p.ui;
  d.clearLog();
  d.sh(`am start -W -n ${CALLER} --es probe foto.heic`);
  probe = await d.waitFor('the helper app to try the picture', () => (d.readLog().match(/BitikCaller\s*: probe: (.*)/) || [])[1], { timeout: 60000 });
  console.log(`# device: API ${env.sdk}, WebView ${env.webview}, locale ${env.locale}, HEIC without Bitik: ${probe}`);
  can = canUnpack(probe, { sdk: +env.sdk, ci: !!process.env.CI });
});
after(() => d.readerOff());

scenario('from another app: upright and in its colours, it is turned, says its size, and Back leads to that app', async () => {
  d.sendFromCaller('foto.heic');
  await d.waitResumed(OPEN);
  await shown('from another app');
  await p.tapOn('the page\'s ⋮ button', ui('Boşqa amallar'));
  await p.tapOn('the menu', ui('Çapga buriş'));
  d.back();
  await d.waitScreen('the photo without the menu', s => hasBar(s) && !s.has(ui('Çapga buriş')));
  await seen('the photo, turned to the left', LEFT);
  await p.tapOn('the page\'s ⋮ button', ui('Boşqa amallar'));
  await p.tapOn('the menu', ui('Fayl haqida'));
  await d.waitScreen('its size among the facts', s => s.has({ contains: '480 × 640' }));
  d.back();
  await d.waitScreen('the photo without the window', s => hasBar(s) && !s.has(ui('Yopiş')));
  d.back();
  await d.waitResumed(CALLER);
});

scenario('under the name of a JPEG: it opens, is on the home page with a small picture, and opens from there', async () => {
  const row = s => s.find(/^nomi-jpg\.jpg(?![\w.])/);
  d.sendFromCaller('nomi-jpg.jpg', { persist: true });
  await shown('from another app');
  await d.waitFor('its small picture', () => d.appNotes().some(l => /^thumb: saved \d+ B$/.test(l)) || new d.Miss(JSON.stringify(d.appNotes())));
  d.back();
  await d.waitResumed(CALLER);
  await p.enter();
  await p.tapOn('the photo in the recent list', row(await d.waitScreen('the recent list', s => p.isHome(s) && s.onScreen(row(s)))).text || 'nomi-jpg.jpg', p.isHome);
  await d.waitResumed(MAIN);
  await shown('from the recent list', 2);
  d.back();
  await d.waitScreen('the home page again', s => p.isHome(s) && s.onScreen(row(s)));
});

scenario('a damaged one gets the card, and the next one opens', async () => {
  d.sendFromCaller('kesik.heic');
  await d.waitScreen('the card', s => isCard(s) && hasBar(s));
  assert.equal(unpacked(), 0);
  d.back();
  await d.waitResumed(CALLER);
  d.sendFromCaller('foto.heic');
  await shown('after the damaged one');
});
