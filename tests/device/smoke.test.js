'use strict';
/* Smoke tests on a real Android system (emulator in CI): intents, the back stack, the file server,
   content URI permissions, the activity lifecycle. Run: tests/device/run.sh (see README). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const d = require('./lib/device');
const { PKG, MAIN, OPEN, CALLER } = d;

const ROOT = path.resolve(__dirname, '..', '..');
const BITIK_APK = process.env.BITIK_APK || path.join(ROOT, 'Bitik-sinov.apk');
const CALLER_APK = process.env.CALLER_APK || path.join(__dirname, 'out', 'caller.apk');
const VERSION = fs.readFileSync(path.join(ROOT, 'build.sh'), 'utf8').match(/^VERSION_NAME=(\S+)/m)[1];
let env;
const ui = uz => d.ui(uz, env.locale);

/* Bitik's two screens, as the accessibility tree shows them. The viewer shows the file name in its top bar;
   the home screen's section titles exist only while it is visible (hidden elements are not exposed). */
const isHome = s => s.has(d.ci(ui('Sönggi fayllar'))) && s.has(ui('Fayl oçiş'));
const PDF = s => s.has('qidiruv.pdf') && s.has('1 / 3');                          // page counter: pdf.js read all 3 pages
const TXT = s => s.has('qidiruv.txt') && s.has({ contains: 'Qator 1: oddiy matn' });
const DOCX = s => s.has('qidiruv.docx') && s.has({ contains: 'Toshkent shahri hokimligi qarori' });

/** Each scenario starts from a known state and ends with a health check; a failure leaves its evidence in out/failures/. */
function scenario(name, fn, opts = {}) {
  test(name, { timeout: 240000, ...opts }, async t => {
    let log;
    try {
      await d.reset();
      await fn();
      log = d.readLog();
      const bad = d.problems(log);
      assert.deepEqual(bad, [], 'crash or ANR in the log');
      assert.ok(d.pidof(PKG), 'Bitik\'s process is gone at the end of the scenario');
      if (process.env.BITIK_DEVICE_EVIDENCE) d.capture('passed/' + name, log);      // to look at what a green run saw
    } catch (e) {
      t.diagnostic(`evidence: ${path.relative(ROOT, d.capture('failures/' + name, log))}`);
      throw e;
    }
  });
}

/** Opens a document inside Bitik's own (launcher) task: a file manager hands it over with a lasting permission,
 *  then the user starts Bitik and taps it in the recent list. Returns Bitik's pid. */
async function openInMain(file, done) {
  d.sendFromCaller(file, { persist: true });
  await d.waitScreen(`${file} in the viewer`, done);
  d.back();
  await d.waitResumed(CALLER);
  d.launch(MAIN);
  const s = await d.waitScreen(`${file} in the recent list`, s => isHome(s) && s.onScreen(s.find(file)));
  d.tap(s, s.find(file));
  await d.waitScreen(`${file} reopened from the recent list`, done);
  await d.waitResumed(MAIN);
  assert.equal(d.creations('MainActivity'), 1);
  return d.pidof(PKG);
}

before(async () => {
  for (const f of [BITIK_APK, CALLER_APK]) assert.ok(fs.existsSync(f), `missing ${f} (see tests/device/run.sh)`);
  env = await d.prepareDevice({ bitikApk: BITIK_APK, callerApk: CALLER_APK });
  console.log(`# device: API ${env.sdk}, WebView ${env.webview}, locale ${env.locale}, launcher ${env.launcher}`);
});

after(async () => { try { await d.rotate(0, { display: false }); } catch {} });

scenario('cold start shows the home page', async () => {
  const out = d.launch(MAIN);
  assert.match(out, /Status: ok/);
  const s = await d.waitScreen('the home page', isHome);
  assert.ok(s.has({ contains: ui('Har qanday hujjatni oçiş') }), 'the subtitle under the app name');
  assert.ok(s.has(d.ci(ui('Tanlanganlar'))), 'favourites section');
  assert.ok(s.has(`Bitik ${VERSION}`), `version ${VERSION} in the footer: the APK under test is this build`);
  await d.waitResumed(MAIN);
});

scenario('a PDF opened from a file manager (MediaStore URI, shell grant) is shown', async () => {
  const uri = await d.mediaUri('qidiruv.pdf');
  assert.match(d.viewFromShell(uri, 'application/pdf'), /Status: ok/);
  const s = await d.waitScreen('the PDF in the viewer', PDF);
  assert.ok(!isHome(s), 'the home page is hidden behind the viewer');
  await d.waitResumed(OPEN);
});

scenario('text and Word files sent by another app are shown', async () => {
  d.sendFromCaller('qidiruv.txt');
  await d.waitScreen('the text file', TXT);
  await d.waitResumed(OPEN);
  d.back();
  await d.waitResumed(CALLER);
  d.sendFromCaller('qidiruv.docx');
  await d.waitScreen('the Word file', DOCX);
  await d.waitResumed(OPEN);
});

scenario('a file shared to Bitik (SEND) is shown', async () => {
  d.sendFromCaller('qidiruv.docx', { action: 'send' });
  await d.waitScreen('the shared Word file', DOCX);
  await d.waitResumed(OPEN);
});

scenario('Back from a file opened by another app returns to that app', async () => {
  d.sendFromCaller('qidiruv.pdf');
  await d.waitScreen('the PDF in the viewer', PDF);
  const shown = await d.waitResumed(OPEN);
  const callerTask = d.activities(d.CALLER_PKG)[0];
  assert.equal(shown.task, callerTask && callerTask.task, 'Bitik\'s screen sits in the caller\'s task');
  d.back();
  await d.waitResumed(CALLER);
  await d.waitScreen('the caller app', s => s.has('Bitik test caller', d.CALLER_PKG));
  await d.waitFor('Bitik\'s file screen to be destroyed', () => d.activities(PKG).length === 0 || new d.Miss(JSON.stringify(d.activities(PKG))));
});

scenario('Back from a file opened from the shell leaves Bitik (no home page left on top)', async () => {
  const uri = await d.mediaUri('qidiruv.pdf');
  d.viewFromShell(uri, 'application/pdf');
  await d.waitScreen('the PDF in the viewer', PDF);
  d.back();
  await d.waitResumed(d.launcher());
  await d.waitFor('no Bitik activity left', () => d.activities(PKG).length === 0 || new d.Miss(JSON.stringify(d.activities(PKG))));
});

scenario('recent list: a file manager\'s file is listed and reopens, a Telegram temp file is not listed', async () => {
  d.sendFromCaller('qidiruv.txt', { source: 'telegram' });
  await d.waitScreen('the Telegram text file', TXT);
  d.back();
  await d.waitResumed(CALLER);
  await openInMain('qidiruv.pdf', PDF);              // listed, and the kept permission lets it reopen
  d.back();                                          // viewer -> home page, same screen
  const s = await d.waitScreen('the home page again', isHome);
  assert.ok(s.has('qidiruv.pdf'), 'the file manager\'s file stays in the list');
  assert.ok(!s.has('qidiruv.txt'), 'a file from Telegram\'s temporary cache is not listed');
});

scenario('HOME and back to Bitik keeps the open document (warm resume)', async () => {
  const pid = await openInMain('qidiruv.pdf', PDF);
  d.home();
  await d.waitResumed(d.launcher());
  const out = d.launch(MAIN);
  assert.match(out, /brought to the front/, 'the existing task is resumed, not started again');
  const s = await d.waitScreen('the same document', PDF);
  assert.ok(!isHome(s));
  assert.equal(d.pidof(PKG), pid, 'same process');
  assert.equal(d.creations('MainActivity'), 1, 'the screen was not created again');
});

scenario('HOME and back to the other app keeps Bitik\'s file screen on top of it', async () => {
  d.sendFromCaller('qidiruv.docx');
  await d.waitScreen('the Word file', DOCX);
  const pid = d.pidof(PKG);
  d.home();
  await d.waitResumed(d.launcher());
  d.launch(CALLER);                                   // the caller's launcher icon
  await d.waitResumed(OPEN);
  await d.waitScreen('the same Word file', DOCX);
  assert.equal(d.pidof(PKG), pid, 'same process');
  assert.equal(d.creations('OpenActivity'), 1, 'the file screen was not created again');
});

scenario('rotation keeps the open document (no restart)', async () => {
  const pid = await openInMain('qidiruv.pdf', PDF);
  try {
    await d.rotate(1);
    const s = await d.waitScreen('the document in landscape', s => s.landscape && PDF(s));
    assert.ok(!isHome(s));
    assert.equal(d.pidof(PKG), pid, 'same process');
    await d.waitResumed(MAIN);
  } finally {
    await d.rotate(0);
  }
  await d.waitScreen('the document in portrait', s => !s.landscape && PDF(s));
  assert.equal(d.creations('MainActivity'), 1, 'configChanges: rotating does not recreate the screen');
});

/* What Android does to a background app when memory is short: the process dies, the task and the screen's saved
   state stay. Coming back must show what was on screen, not the home page. */
scenario('process death: the open document comes back; a stopped app starts on the home page', async () => {
  await openInMain('qidiruv.pdf', PDF);
  d.home();
  await d.waitResumed(d.launcher());
  await d.killInBackground(PKG);
  d.launch(MAIN);
  await d.waitScreen('the document restored', PDF);
  await d.waitResumed(MAIN);
  assert.equal(d.creations('MainActivity'), 2, 'recreated in a new process');
  assert.ok(d.appNotes().includes('restore: "opened"'), 'the screen reported the restore: ' + JSON.stringify(d.appNotes()));
  // the user stopping the app (or swiping it away) is not a restore: Android drops the saved state
  d.forceStop(PKG);
  d.launch(MAIN);
  const s = await d.waitScreen('the home page after a stop', isHome);
  assert.ok(!PDF(s));
  assert.equal(d.appNotes().filter(l => l.startsWith('restore:')).length, 1, 'no second restore');
});

scenario('process death: a file opened from another app comes back in that app\'s task', async () => {
  d.sendFromCaller('qidiruv.docx');
  await d.waitScreen('the Word file', DOCX);
  await d.waitResumed(OPEN);
  d.home();
  await d.waitResumed(d.launcher());
  await d.killInBackground(PKG, { via: 'settings' });
  d.launch(CALLER);                                   // the caller's launcher icon: its task, with Bitik's screen on top
  await d.waitResumed(OPEN);
  await d.waitScreen('the same Word file', DOCX);
  assert.equal(d.creations('OpenActivity'), 2, 'recreated in a new process');
  d.back();                                           // still a file from another app: Back returns there
  await d.waitResumed(CALLER);
  await d.waitFor('no Bitik activity left', () => d.activities(PKG).length === 0 || new d.Miss(JSON.stringify(d.activities(PKG))));
});

scenario('Diagnostika: the sheet shows the phone\'s details and Back closes it', async () => {
  d.launch(MAIN);
  const s = await d.waitScreen('the home page', s => isHome(s) && s.onScreen(s.find(ui('Diagnostika'))));
  d.tap(s, s.find(ui('Diagnostika')));
  // these lines come from the Android side (diagInfo): the bridge answers on a real phone
  await d.waitScreen('the diagnostics text', s => s.has({ contains: `Bitik ${VERSION}` }) && s.has({ contains: `(API ${env.sdk})` }) && s.has({ contains: 'WebView com.' }));
  d.back();
  const t = await d.waitScreen('the home page without the sheet', s => isHome(s) && !s.has({ contains: `(API ${env.sdk})` }));
  assert.ok(t.has(ui('Diagnostika')));
  await d.waitResumed(MAIN);
});
