'use strict';
/* The Android part of the app on the oldest Android it supports (minSdk 24, Android 7.0). Run: tests/device/run.sh oldest

   What this can and cannot show. The emulator image of Android 7 carries the WebView it shipped with in 2016, and
   nothing can update it there; a real Android 7 phone has a much newer one from the Play Store. That old WebView
   cannot run the app's pages, so nothing here looks at the page. One script of it is written so that it does run there
   (web/store.js: ES2015, loaded before the first one that fails), and with it the native store. What is tested is everything below it, which is
   exactly what a new compiler, R8 or a new library can break on an old system and what no browser test sees:
   the package installs, every class the app touches loads and verifies on Android 7's runtime, the activities
   start from the launcher and from another app's VIEW and SEND, they land in the right task, Back and rotation
   work, the player plays, and nothing crashes. The home page and Settings are native (Compose): their code runs here too. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const d = require('./lib/device');
const native = require('./lib/nativehome');
const { inPage } = require('./start-time');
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
      d.processIsThere();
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
     nothing                                      web/store.js did not run (a syntax this WebView does not know?) or found no bridge
     "store: a page asks"                         it ran and called; the native side has not finished
     "store: failed <place> ..."                  the native side failed
     "store: not yet after <n> ms"                it was too slow for the page, which is told and asks again
     "store: answered after <n> ms"               the database took what the page has, and the page got its answer */
scenario('the page hands its lists to the native store, the database of this Android takes them, and the page reads from the store', async t => {
  const store = () => notes(/^store: /);
  const DONE = /^store: answered after \d+ ms$/, BAD = /^store: (failed|refused)/;
  assert.match(d.launch(MAIN), /Status: ok/);
  await d.waitResumed(MAIN);
  try {
    await d.waitFor('the outcome of the page\'s question', () => store().some(l => DONE.test(l) || BAD.test(l)) || new d.Miss(JSON.stringify(store())), { timeout: 45000, interval: 1000 });
  } catch { /* said more clearly below */ }
  const said = store();
  if (!said.length) {
    const page = d.appLog(d.readLog()).split('\n').filter(l => /CONSOLE|store\.js/.test(l)).slice(0, 5).map(l => l.slice(0, 240));
    assert.fail('THE SCRIPT DID NOT RUN: web/store.js never called the native side. The page said: ' + (page.join(' | ') || '(nothing)'));
  }
  assert.deepEqual(said.filter(l => BAD.test(l)), [], 'THE NATIVE SIDE FAILED (the script ran and called it)');
  assert.ok(said.some(l => DONE.test(l)), 'THE NATIVE SIDE DID NOT FINISH (the script ran and called it): ' + JSON.stringify(said));
  t.diagnostic(said.join(' | '));
  // does this old WebView let the script answer for getItem? A text put into localStorage past it must not be seen. Asked through DevTools, if this image has them.
  const socket = 'webview_devtools_remote_' + d.pidof(PKG);
  if (!d.sh('cat /proc/net/unix', { allowFail: true }).includes(socket)) return t.diagnostic('getItem: NOT CHECKED, the WebView of this image has no DevTools');
  const port = d.adb(['forward', 'tcp:0', 'localabstract:' + socket]).trim();
  try {
    const seen = await inPage(port, () => { localStorage.setItem('bitik.readsize', '115'); localStorage['bitik.readsize'] = '90'; return localStorage.getItem('bitik.readsize'); });
    assert.equal(seen, '115', 'THE PAGE READS ITS OWN localStorage, not what the store said');
  } finally { d.adb(['forward', '--remove', 'tcp:' + port], { allowFail: true }); }
  // and a new process has it from the database
  await d.sleep(1000); d.forceStop(PKG); const before = store().length;
  d.launch(MAIN); await d.waitFor('the answer in a new process', () => store().slice(before).some(l => DONE.test(l)) || new d.Miss(JSON.stringify(store())), { timeout: 45000, interval: 1000 });
  assert.deepEqual(store().filter(l => BAD.test(l)), []);
});

/* The phone's font size on Android 7, where it is a plain factor: 14 sp are 18.2 dp at 130 % (from Android 14 on, 18.8).
   web/textsize.js asks at the start of a page; like store.js it is written so that it runs on this old WebView. The log says what
   the app gave the page ("text: phone 1.3, used 1.3, 14 sp = 18.2 dp"), and what the Android side noticed of a change and did
   about it ("font: ...", MainActivity.syncText): numbers and fixed words. A page that starts again would ask the store
   again: that is how a recreated screen would show.

   Android 7 does not always tell a screen that the font size changed. Read from its sources: a screen that is started at any
   font size is noted at 1.0, so a change to exactly 100 % is "no change" and onConfigurationChanged is not called; that is the
   change the first run of this scenario in CI waited 45 s for. The app therefore also listens to the application's callback,
   and looks again when it comes to the front. Whichever of them works, these scenarios say so in the run's output; and if none
   does, verdict() says how far it came. */
const FONT = JSON.parse(fs.readFileSync(path.join(ROOT, 'tests', 'fixtures', 'font-scale.json'), 'utf8'));
/** The line for a page that was given its sizes on a phone set to `phone`, where the interface has the text of `used`: Android 7's plain factor. */
const textLine = (phone, used = phone) => `text: phone ${phone.toFixed(1)}, used ${used.toFixed(1)}, 14 sp = ${FONT.dp[13][String(used)][FONT.sp.indexOf(14)].toFixed(1)} dp`;
const notes = re => d.appNotes().filter(l => re.test(l));
const fontNotes = () => notes(/^(text|font): /);
/** How far a change of the font size came, from the app's lines since the change. */
function verdict(lines) {
  const font = lines.filter(l => l.startsWith('font: ')), answered = font.filter(l => l.startsWith('font: the page answered ')).pop();
  if (!font.length) return 'NOT DELIVERED. The app noticed nothing: not the application\'s callback, not onConfigurationChanged, not onResume, not the window focus saw another font size than the page has';
  if (!font.some(l => l.endsWith(': asking the page'))) return 'DELIVERED, BUT THE SCREEN\'S OWN RESOURCES STILL HAVE THE OLD FONT SIZE (the "screen" number in the lines): the page was not asked';
  if (!answered) return 'DELIVERED, THE SCRIPT WAS NOT RUN: the page was asked (evaluateJavascript) and nothing came back';
  if (answered.endsWith(' none')) return 'DELIVERED, THE PAGE HAS NO BitikText: web/textsize.js did not get to its end when the page started';
  if (!lines.some(l => l.startsWith('text: '))) return 'THE SCRIPT RAN, THE BRIDGE WAS NOT CALLED: BitikText.refresh() came back without a "text:" line from textSizes';
  return 'THE BRIDGE ANSWERED, but not with the line that was expected';
}
/** Waits until the last "text:" line among those written since `mark` is `line`; otherwise fails with how far it came. */
async function told(what, line, mark = 0) {
  const since = () => fontNotes().slice(mark);
  try { await d.waitFor(what, () => since().filter(l => l.startsWith('text: ')).pop() === line || new d.Miss(JSON.stringify(since())), { timeout: 45000, interval: 1000 }); }
  catch (e) {
    const page = d.appLog(d.readLog()).split('\n').filter(l => /CONSOLE|textsize\.js/.test(l)).slice(0, 5).map(l => l.slice(0, 240));
    assert.fail(`${e.message}\n  ${mark ? verdict(since()) : 'AT THE START OF THE PAGE'}\n  expected: ${line}\n  The page said: ${page.join(' | ') || '(nothing)'}`);
  }
  return since();
}

scenario('the phone\'s font size: a plain factor on this Android; a change while the app is in front reaches the page and does not restart it', async t => {
  try {
    await d.setFontScale(1.3);
    assert.match(d.launch(MAIN), /Status: ok/);
    await d.waitResumed(MAIN);
    await told('the page to ask for its text sizes at 130 %', textLine(1.3));
    const pid = d.pidof(PKG);
    await d.sleep(SETTLE);
    const starts = notes(/^store: a page asks$/).length;
    let mark = fontNotes().length;
    await d.setFontScale(1);                            // the change this Android does not report to the screen
    t.diagnostic('130 % -> 100 % in front: ' + JSON.stringify(await told('the page to be told that the font size is back at 100 %', textLine(1), mark)));
    mark = fontNotes().length;
    await d.setFontScale(1.3);                          // and one that it does report
    t.diagnostic('100 % -> 130 % in front: ' + JSON.stringify(await told('the page to be told that the font size is 130 % again', textLine(1.3), mark)));
    await staysUp(MAIN, pid);
    assert.equal(notes(/^store: a page asks$/).length, starts, 'the page did not start again');
  } finally {
    await d.setFontScale(1);
  }
});

/* What a user does: Bitik is open, the font size is changed in the phone's settings, the user comes back. */
scenario('the phone\'s font size is changed while the app is in the background: the page has it when the user comes back', async t => {
  /** Home, the setting, and back to the app by its icon. */
  const change = async (to, what) => {
    d.home();
    await d.waitResumed(d.launcher());
    const mark = fontNotes().length;
    await d.setFontScale(to);
    d.launch(MAIN);
    await d.waitResumed(MAIN);
    t.diagnostic(`${what}: ` + JSON.stringify(await told(`the page to have the sizes of ${to * 100} % after coming back`, textLine(to), mark)));
  };
  try {
    await d.setFontScale(1.3);
    assert.match(d.launch(MAIN), /Status: ok/);
    await d.waitResumed(MAIN);
    await told('the page to ask for its text sizes at 130 %', textLine(1.3));
    const pid = d.pidof(PKG);
    await d.sleep(SETTLE);
    const starts = notes(/^store: a page asks$/).length;
    await change(1, '130 % -> 100 % in the background');          // again the change that the screen is not told of
    await change(1.3, '100 % -> 130 % in the background');
    await staysUp(MAIN, pid);
    assert.equal(notes(/^store: a page asks$/).length, starts, 'the page did not start again');
    assert.deepEqual(d.activities(PKG).map(a => a.component), [MAIN], 'one screen, the same one');
  } finally {
    await d.setFontScale(1);
  }
});

/* Beyond 200 % the interface stays at 200 % (TextSetting.MOST): the sizes then come from a context that the app makes for that
   font size, another way through Android than above. The phone's own setting is passed on too (Diagnostika shows both). */
scenario('on a phone set to 250 % the interface has the text of 200 %', async () => {
  try {
    await d.setFontScale(2.5);
    assert.match(d.launch(MAIN), /Status: ok/);
    await d.waitResumed(MAIN);
    await told('the page to be given the sizes of 200 % on a phone at 250 %', textLine(2.5, 2));
    await staysUp(MAIN, d.pidof(PKG));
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

/* The player needs no page, only somebody who may start it: it is not exported, and the emulator's root is let through. The file is in the app's own folder, for root cannot pass on a
   permission to read another app's. What only Android 7 runs is the older way to ask for the sound, to go to a place in the video, to hide the bars and to hear of the headphones. The time
   is read while the video is held: a screen on which it runs is never still enough for uiautomator. Turning is not here: this screen follows the sensor alone, and an emulator lies still. */
scenario('the player: a video plays, is held where it was after Home and back, plays on, and Back closes it', async () => {
  const { ui } = native.pages(env.locale), PLAYER = PKG + '/.PlayerActivity', DATA = `/data/data/${PKG}`, there = `${DATA}/video.mp4`;
  const uid = d.sh(`su 0 stat -c %u ${DATA}`).trim(), label = (d.sh(`su 0 ls -Zd ${DATA}`).match(/u:object_r:[\w:,]+/) || [])[0];
  d.adb(['push', path.join(ROOT, 'tests', '.samples', 'video-ovoz.mp4'), '/data/local/tmp/video.mp4']);
  d.sh(`su 0 sh -c 'cp /data/local/tmp/video.mp4 ${there} && chown ${uid}:${uid} ${there} && chcon ${label} ${there}'; rm /data/local/tmp/video.mp4`);
  const start = () => d.sh(`su 0 am start -W -f 0x10000000 -n ${PLAYER} -d file://${there} --es title video.mp4 --es mime video/mp4`);
  const key = name => d.sh(`input keyevent KEYCODE_MEDIA_${name}`);
  /** Plays for a while and holds it, until it stands at [least] seconds or later. */
  const heldAt = (what, least) => d.waitFor(what, async () => {
    if (least !== null) { key('PLAY'); await d.sleep(4000); key('PAUSE'); }
    const s = d.screen(), time = s && s.find(/^\d+(:\d\d)+\D+2:00/);
    if (!time || !s.has(ui('Ijro etiş'))) return new d.Miss(String(s));
    const [, min, sec] = time.text.match(/^(\d+):(\d\d)/), at = min * 60 + +sec;
    return at >= (least || 0) ? { at } : new d.Miss(`${at} s`);
  }, { timeout: 60000 });
  start();
  await d.waitResumed(PLAYER);
  const pid = d.pidof(PKG), first = await heldAt('the video to play', 5);
  d.home();
  await d.waitResumed(d.launcher());
  await d.sleep(2000);
  start();          // its task comes to the front, as from the list of recent apps
  await d.waitResumed(PLAYER);
  const back = await heldAt('the video, held, after Home and back', null);
  assert.ok(Math.abs(back.at - first.at) <= 3, `at ${first.at} s before, at ${back.at} s after: Android 7 goes to the whole picture before that place, two seconds at most`);
  assert.equal(d.creations('PlayerActivity'), 1, 'the same screen');
  await heldAt('the video to play on', back.at + 3);
  assert.equal(d.pidof(PKG), pid, 'the same process');
  d.back();
  await d.waitResumed(c => c !== PLAYER);
  assert.deepEqual(d.activities(PKG), [], 'Back finished the player');
});

/* The native home page is Compose on the runtime of Android 7, and needs no WebView: here it can be looked at. */
scenario('the native home page: the language, Settings with a menu and a sheet; Back closes what is uppermost, one thing at a time', async () => {
  const p = native.pages(env.locale), { ui } = p;
  d.launch(MAIN);
  await d.waitScreen('the question about the language', p.isAsking);
  d.back();
  await d.waitResumed(d.launcher());
  assert.ok((await p.enter()).has(ui('Birinçi faylni oçing')), 'the welcome');
  await p.tapOn('the home page', ui('Sozlamalar'), p.isHome);
  await p.languageMenu();
  await p.tapOn('Settings without the menu', ui('Diagnostika'), p.isSettings);
  await d.waitScreen('the diagnostics', s => s.has({ contains: `(API ${env.sdk})` }) && s.has(ui('Yopiş')));
  d.back();
  await d.waitScreen('Settings without the sheet', s => p.isSettings(s) && !s.has({ contains: `(API ${env.sdk})` }));
  d.back();
  await d.waitScreen('the home page after Settings', p.isHome);
  d.back();
  await d.waitResumed(d.launcher());
  assert.equal(d.creations('MainActivity'), 1, 'one screen all the time');
  assert.deepEqual(notes(/(home|store): failed/), []);
});

scenario('the native Settings follow the phone\'s font size, also back to 100 %, of which this Android tells no screen', async () => {
  const p = native.pages(env.locale), { ui } = p;
  const title = s => { const n = s.find(ui('Sozlamalar')); return n ? n.bounds[3] - n.bounds[1] : 0; };
  try {
    await d.setFontScale(1.3);
    await p.enter();
    await p.tapOn('the home page', ui('Sozlamalar'), p.isHome);
    const large = title(await d.waitScreen('Settings at 130 %', s => p.isSettings(s) && title(s) > 0));
    await d.setFontScale(1);
    const small = title(await d.waitScreen('a smaller title at 100 %', s => p.isSettings(s) && title(s) > 0 && title(s) < large * .87));
    await d.setFontScale(1.3);
    await d.waitScreen('the title of 130 % again', s => p.isSettings(s) && Math.abs(title(s) - large) <= 2);
    assert.ok(small > 0); assert.equal(d.creations('MainActivity'), 1);
  } finally {
    await d.setFontScale(1);
  }
});

/* The sizes of a chosen font size come from a context that the app makes for it, whatever the phone is set to; the page behind the native screens gets them too. */
scenario('the size of the text is chosen in Settings: at once, for the page too, and at the next start; then the phone\'s again', async () => {
  const p = native.pages(env.locale);
  await p.enter();
  await p.tapOn('the home page', p.ui('Sozlamalar'), p.isHome);
  await told('the page to ask for its text sizes', textLine(1));
  const small = await p.titleOfSettings();
  let mark = fontNotes().length;
  const large = await p.chooseText('150%');
  assert.ok(large > small * 1.3, `the title of Settings is ${large} px high at 150 %, ${small} at 100 %`);
  await told('the page to be told of the chosen size', textLine(1, 1.5), mark);
  d.forceStop(PKG); d.clearLog();
  await p.enter();
  await told('the page of the next start to be given the chosen size', textLine(1, 1.5));
  assert.deepEqual(notes(/^font: /), [], 'right from the first, not corrected');
  await p.tapOn('the home page', p.ui('Sozlamalar'), p.isHome);
  assert.ok(Math.abs(await p.titleOfSettings() - large) <= 2);
  mark = fontNotes().length;
  assert.ok(Math.abs(await p.chooseText('Telefondagidek') - small) <= 2, 'the title is as it was');
  await told('the page to be told of the phone\'s size', textLine(1), mark);
});
