'use strict';
/* The Android part of the app on the oldest Android it supports (minSdk 24, Android 7.0). Run: tests/device/run.sh oldest

   What this can and cannot show. The emulator image of Android 7 carries the WebView it shipped with in 2016, and
   nothing can update it there; a real Android 7 phone has a much newer one from the Play Store. That old WebView
   cannot run the app's pages, so nothing here looks at the page. One script of it is written so that it does run there
   (web/mirror.js: ES2015, loaded before the first one that fails), and with it the native store. What is tested is everything below it, which is
   exactly what a new compiler, R8 or a new library can break on an old system and what no browser test sees:
   the package installs, every class the app touches loads and verifies on Android 7's runtime, the activities
   start from the launcher and from another app's VIEW and SEND, they land in the right task, Back and rotation
   work, and nothing crashes. From the day a screen becomes native (Compose), its code runs here too. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const d = require('./lib/device');
const { PKG, MAIN, OPEN, CALLER, CALLER_PKG } = d;

const ROOT = path.resolve(__dirname, '..', '..');
const BITIK_APK = process.env.BITIK_APK || path.join(ROOT, 'Bitik-sinov.apk');
const CALLER_APK = process.env.CALLER_APK || path.join(__dirname, 'out', 'caller.apk');
const SETTLE = 6000;     // the WebView starts and asks for its page; a crash at start-up shows within this time
let env;

/* A class or method that is missing or does not verify on this Android surfaces as one of these, in the app's own
   log lines, sometimes without killing the process (a caught Throwable, a listener that is never called again). */
const LINKAGE = /java\.lang\.(VerifyError|NoSuchMethodError|NoSuchFieldError|NoClassDefFoundError|ClassNotFoundException|IncompatibleClassChangeError|AbstractMethodError|IllegalAccessError|UnsatisfiedLinkError|ExceptionInInitializerError)/;

/* The WebView runs inside the app's process and logs under tags of its own; what it misses in itself (the old one
   looks for an optional class of its own at every start) is not the app's. */
const WEBVIEW_OWN = /^\S+ \S+\s+\d+\s+\d+ \w (cr_\w+|chromium|WebViewFactory)\s*:/;

function scenario(name, fn) {
  test(name, { timeout: 240000 }, async t => {
    let log;
    try {
      await d.reset();
      await fn(t);
      log = d.readLog();
      assert.deepEqual(d.problems(log), [], 'crash or ANR in the log');
      assert.deepEqual(d.appLog(log).split('\n').filter(l => LINKAGE.test(l) && !WEBVIEW_OWN.test(l)).slice(0, 5), [], 'a class or method of the app did not load on this Android');
      assert.ok(d.pidof(PKG), 'Bitik\'s process is gone at the end of the scenario');
      if (process.env.BITIK_DEVICE_EVIDENCE) d.capture('passed/' + name, log);
    } catch (e) {
      t.diagnostic(`evidence: ${path.relative(ROOT, d.capture('failures/' + name, log))}`);
      throw e;
    }
  });
}

/** The screen turned: the input system reports the display's orientation on every Android version. */
async function turn(r) {
  d.sh(`settings put system accelerometer_rotation 0; settings put system user_rotation ${r}`);
  await d.waitFor(`the display at ${r * 90}°`, () => {
    const m = d.sh('dumpsys input', { allowFail: true }).match(/SurfaceOrientation: (\d)/);
    return (m && +m[1] === r) || new d.Miss(m ? m[0] : '(no SurfaceOrientation in dumpsys input)');
  }, { timeout: 15000 });
}

/** Still in front, and its process is the same one, after the time a start-up crash would need. */
async function staysUp(component, pid) {
  await d.sleep(SETTLE);
  assert.equal((d.resumed() || {}).component, component, `${component} is still the screen in front`);
  assert.equal(d.pidof(PKG), pid, 'the same process: it did not die and come back');
}

before(async () => {
  for (const f of [BITIK_APK, CALLER_APK]) assert.ok(fs.existsSync(f), `missing ${f} (see tests/device/run.sh)`);
  env = await d.prepareDevice({ bitikApk: BITIK_APK, callerApk: CALLER_APK });      // installing is the first check
  console.log(`# device: API ${env.sdk}, WebView ${env.webview}, locale ${env.locale}, launcher ${env.launcher}`);
});

after(async () => { try { d.sh('settings put system user_rotation 0'); } catch {} try { await d.setFontScale(1); } catch {} });

scenario('starts from the launcher and stays up; Back leaves it running in the background', async t => {
  assert.match(d.launch(MAIN), /Status: ok/);
  const r = await d.waitResumed(MAIN);
  const pid = d.pidof(PKG);
  assert.ok(pid, 'the process is running');
  await staysUp(MAIN, pid);
  // what the old WebView made of the page, for whoever reads the log of this run (not asserted: see the top of the file)
  const said = d.appLog(d.readLog()).split('\n').filter(l => /chromium|CONSOLE/.test(l)).slice(0, 3).map(l => l.replace(/^.*?: /, '').slice(0, 160));
  t.diagnostic(`API ${env.sdk}, WebView ${env.webview}; the WebView said: ${said.length ? said.join(' | ') : '(nothing)'}`);
  d.back();                                           // the launcher task goes to the back, it is not finished
  await d.waitResumed(d.launcher());
  assert.equal(d.pidof(PKG), pid, 'Back from the home screen keeps the process');
  assert.match(d.launch(MAIN), /Status: ok/);
  const again = await d.waitResumed(MAIN);
  assert.equal(again.task, r.task, 'the launcher icon brings the same task back');
});

/* The native store on Android 7's own SQLite, through the real bridge. The log says how far it came:
     nothing                          web/mirror.js did not run (a syntax this WebView does not know?) or found no bridge
     "mirror: snapshot received"      it ran and called; the native side has not finished
     "mirror: failed <place> ..."     the native side failed
     "mirror: <n> keys, <m> written"  the database took it */
scenario('the page\'s snapshot reaches the native store, and the database of this Android takes it', async () => {
  const mirror = () => d.appNotes().filter(l => l.startsWith('mirror:'));
  const DONE = /^mirror: \d+ keys, \d+ written$/, FAILED = /^mirror: failed/;
  assert.match(d.launch(MAIN), /Status: ok/);
  await d.waitResumed(MAIN);
  try {
    await d.waitFor('the outcome of the snapshot', () => mirror().some(l => DONE.test(l) || FAILED.test(l)) || new d.Miss(JSON.stringify(mirror())), { timeout: 45000, interval: 1000 });
  } catch { /* said more clearly below */ }
  const said = mirror();
  if (!said.length) {
    const page = d.appLog(d.readLog()).split('\n').filter(l => /CONSOLE|mirror\.js/.test(l)).slice(0, 5).map(l => l.slice(0, 240));
    assert.fail('THE SCRIPT DID NOT RUN: web/mirror.js never called the native side. The page said: ' + (page.join(' | ') || '(nothing)'));
  }
  assert.deepEqual(said.filter(l => FAILED.test(l)), [], 'THE NATIVE SIDE FAILED (the script ran and called it)');
  assert.ok(said.some(l => DONE.test(l)), 'THE NATIVE SIDE DID NOT FINISH (the script ran and called it): ' + JSON.stringify(said));
});

/* The phone's font size on Android 7, where it is a plain factor: 14 sp are 18.2 dp at 130 % (from Android 14 on, 18.8).
   web/textsize.js asks at the start of a page; like mirror.js it is written so that it runs on this old WebView. The log says what the
   app answered. A page that starts again would send its snapshot again: that is how a recreated screen would show. */
scenario('the phone\'s font size: a plain factor on this Android, and a change does not restart the screen', async () => {
  const notes = re => d.appNotes().filter(l => re.test(l));
  const told = async (what, line) => {
    try { await d.waitFor(what, () => notes(/^text: /).pop() === line || new d.Miss(JSON.stringify(notes(/^text: /))), { timeout: 45000, interval: 1000 }); }
    catch (e) {
      const page = d.appLog(d.readLog()).split('\n').filter(l => /CONSOLE|textsize\.js/.test(l)).slice(0, 5).map(l => l.slice(0, 240));
      assert.fail(`${e.message}\n  The page said: ${page.join(' | ') || '(nothing)'}`);
    }
  };
  try {
    await d.setFontScale(1.3);
    assert.match(d.launch(MAIN), /Status: ok/);
    await d.waitResumed(MAIN);
    await told('the page to ask for its text sizes at 130 %', 'text: phone 1.3, used 1.3, 14 sp = 18.2 dp');
    const pid = d.pidof(PKG);
    await d.sleep(SETTLE);
    const starts = notes(/^mirror: snapshot received$/).length;
    await d.setFontScale(1);
    await told('the page to be told that the font size is back at 100 %', 'text: phone 1.0, used 1.0, 14 sp = 14.0 dp');
    await staysUp(MAIN, pid);
    assert.equal(notes(/^mirror: snapshot received$/).length, starts, 'the page did not start again');
  } finally {
    await d.setFontScale(1);
  }
});

scenario('a file another app opens with Bitik (VIEW) comes up on top of that app, and Back returns there', async () => {
  d.sendFromCaller('qidiruv.txt');
  const r = await d.waitResumed(OPEN);
  const caller = d.activities(CALLER_PKG);
  assert.equal(caller.length, 1, 'the calling app is still there, under Bitik');
  assert.equal(r.task, caller[0].task, 'Bitik\'s screen is in the calling app\'s task, not in one of its own');
  assert.deepEqual(d.activities(PKG).map(a => a.component), [OPEN], 'only the screen for that file: the launcher screen was not started');
  await staysUp(OPEN, d.pidof(PKG));
  d.back();
  await d.waitResumed(CALLER);
  assert.deepEqual(d.activities(PKG), [], 'Back finished Bitik\'s screen');
});

scenario('a file another app shares with Bitik (SEND) is accepted the same way', async () => {
  d.sendFromCaller('qidiruv.pdf', { action: 'send' });
  const r = await d.waitResumed(OPEN);
  assert.equal(r.task, d.activities(CALLER_PKG)[0].task, 'in the sharing app\'s task');
  await staysUp(OPEN, d.pidof(PKG));
  d.back();
  await d.waitResumed(CALLER);
});

scenario('turning the phone with a file open keeps the screen and the process', async () => {
  d.sendFromCaller('qidiruv.docx');
  await d.waitResumed(OPEN);
  const pid = d.pidof(PKG);
  await d.sleep(SETTLE);
  await turn(1);
  await staysUp(OPEN, pid);
  await turn(0);
  await staysUp(OPEN, pid);
  assert.deepEqual(d.activities(PKG).map(a => a.component), [OPEN], 'the screen was not started a second time');
});

scenario('Home and back to the app from the launcher while a file from another app is open', async () => {
  d.sendFromCaller('qidiruv.txt');
  await d.waitResumed(OPEN);
  const pid = d.pidof(PKG);
  d.home();
  await d.waitResumed(d.launcher());
  assert.match(d.launch(MAIN), /Status: ok/);          // Bitik's own icon: its own task, beside the one in the other app
  await d.waitResumed(MAIN);
  await staysUp(MAIN, pid);
  assert.deepEqual(d.activities(PKG).map(a => a.component).sort(), [MAIN, OPEN].sort(), 'both screens live, each in its task');
});
