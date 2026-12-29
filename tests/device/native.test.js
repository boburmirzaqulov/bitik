'use strict';
/* The native home page and Settings over the WebView (MainActivity, Front.kt, PhoneHome.kt): what only a phone shows of the two together, and the way to the old
   home page and back (HomeLook.kt). Run: tests/device/run.sh native, on an emulator only. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const d = require('./lib/device');
const native = require('./lib/nativehome');
const { PKG, MAIN, OPEN, CALLER, CALLER_PKG } = d;

const ROOT = path.resolve(__dirname, '..', '..');
const BITIK_APK = process.env.BITIK_APK || path.join(ROOT, 'Bitik-sinov.apk');
const CALLER_APK = process.env.CALLER_APK || path.join(__dirname, 'out', 'caller.apk'), READER_APK = path.join(__dirname, 'out', 'reader.apk');
const VERSION = fs.readFileSync(path.join(ROOT, 'version.properties'), 'utf8').match(/^VERSION_NAME=(\S+)/m)[1];
let env, p, ui;

const PDF = s => s.has('qidiruv.pdf') && s.has('1 / 3');
const row = (s, file) => s.find(new RegExp('^' + file.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '(?![\\w.])'));
const notes = re => d.appNotes().filter(l => re.test(l));

function scenario(name, fn) {
  test('native home: ' + name, { timeout: 240000 }, async t => {
    let log;
    try {
      await d.reset();
      await fn(t);
      log = d.readLog();
      assert.deepEqual(d.problems(log), [], 'crash or ANR in the log');
      d.processIsThere();
      assert.deepEqual(d.appNotes(log).filter(l => /(home|store): failed/.test(l)), [], 'the native side reported a failure');
      assert.ok(!d.appNotes(log).some(l => /qidiruv|content:/.test(l)), 'a name in the app\'s log lines');
    } catch (e) {
      t.diagnostic(`evidence: ${path.relative(ROOT, d.capture('failures/native ' + name, log))}`);
      throw e;
    }
  });
}

/** A PDF that a file manager handed over with a lasting permission is in the list of the home page. */
async function withFile() {
  d.sendFromCaller('qidiruv.pdf', { persist: true });
  await d.waitScreen('the PDF in the viewer', PDF);
  await d.waitResumed(OPEN);
  d.back();
  await d.waitResumed(CALLER);
  await p.enter();
  return d.waitScreen('the PDF in the recent list', s => p.isHome(s) && s.onScreen(row(s, 'qidiruv.pdf')));
}
async function open(s) {
  d.tap(s, row(s, 'qidiruv.pdf'));
  const t = await d.waitScreen('the PDF, opened from the native home page', PDF);
  assert.ok(!p.isHome(t), 'the home page is not there any more');
  await d.waitResumed(MAIN);
}
const homeAgain = (what = 'the native home page again') => d.waitScreen(what, s => p.isHome(s) && s.onScreen(row(s, 'qidiruv.pdf')));

before(async () => {
  for (const f of [BITIK_APK, CALLER_APK, READER_APK]) assert.ok(fs.existsSync(f), `missing ${f} (see tests/device/run.sh)`);
  env = await d.prepareDevice({ bitikApk: BITIK_APK, callerApk: CALLER_APK, readerApk: READER_APK });
  p = native.pages(env.locale); ui = p.ui;
  console.log(`# device: API ${env.sdk}, WebView ${env.webview}, locale ${env.locale}`);
});
after(async () => { d.readerOff(); try { await d.rotate(0, { display: false }); } catch {} });

scenario('a new user chooses the language first; Back leaves and chooses nothing; then the welcome, Settings, a sheet, the licences', async () => {
  d.launch(MAIN);
  await d.waitScreen('the question about the language', p.isAsking);
  d.back();
  await d.waitResumed(d.launcher());
  const s = await p.enter();          // it is asked again
  assert.ok(s.has(ui('Birinçi faylni oçing')), 'the welcome');
  await p.tapOn('the home page', ui('Sozlamalar'), p.isHome);
  const t = await d.waitScreen('Settings', p.isSettings);
  assert.ok(t.has({ contains: `Bitik ${VERSION}` }));
  await p.languageMenu();
  await p.tapOn('Settings without the menu', ui('Diagnostika'), p.isSettings);
  await d.waitScreen('the diagnostics', s => s.has({ contains: `Bitik ${VERSION}` }) && s.has({ contains: `(API ${env.sdk})` }));
  d.back();
  await p.tapOn('Settings without the sheet', ui('Litsenziyalar'), s => p.isSettings(s) && !s.has({ contains: `(API ${env.sdk})` }));
  await d.waitScreen('the licences, a web page', s => s.has({ contains: 'PDF.js' }) && !s.has(ui('Diagnostika')));
  d.back();
  await d.waitScreen('Settings after the licences', p.isSettings);
  d.back();
  await d.waitScreen('the home page after Settings', p.isHome);
  d.back();
  await d.waitResumed(d.launcher());
  assert.equal(d.creations('MainActivity'), 1, 'one screen all the time');
  d.forceStop(PKG); d.launch(MAIN);
  const again = await d.waitScreen('the next start', s => p.isHome(s) || p.isAsking(s));
  assert.ok(p.isHome(again), 'nobody is asked twice');
});

scenario('a file from the list: opened, turned, closed, left and come back to; Back in the search closes the search alone', async () => {
  await open(await withFile());
  try { await d.rotate(1); await d.waitScreen('the document in landscape', s => s.landscape && PDF(s)); } finally { await d.rotate(0); }
  await d.waitScreen('the document in portrait', s => !s.landscape && PDF(s));
  d.back();
  await homeAgain();
  // its label is a hint, which the dump of the screen leaves out: found by what it is
  const field = s => s.nodes.find(n => n.pkg === PKG && n.cls === 'android.widget.EditText');
  const s = await d.waitScreen('the search field', s => p.isHome(s) && s.onScreen(field(s)));
  d.tap(s, field(s));
  d.sh('input text zzz');
  await d.waitScreen('a search that finds nothing', s => s.has(ui('Heç narsa topilmadi')));
  for (let i = 0; i < 2 && !d.screen()?.has('qidiruv.pdf'); i++) d.back();          // the keyboard takes the first one, where there is one
  await homeAgain('the list without a search');
  await d.waitResumed(MAIN);
  d.home(); await d.waitResumed(d.launcher()); d.launch(MAIN);
  await open(await homeAgain());
  assert.equal(d.creations('MainActivity'), 1);
});

scenario('process death: the document comes back without the home page, and Back leads to that', async () => {
  await open(await withFile());
  d.home(); await d.waitResumed(d.launcher());
  await d.killInBackground(PKG);
  d.launch(MAIN);
  await d.waitScreen('the document restored', PDF);
  assert.ok(notes(/^restore: "opened"$/).length === 1, JSON.stringify(d.appNotes()));
  d.back();
  await homeAgain();
});

scenario('the page\'s renderer dies: the document is there again on the same screen', async () => {
  await open(await withFile());
  const pid = d.pidof(PKG);
  d.sh(`su 0 pkill -9 -f '[w]ebview:sandboxed_process'`, { allowFail: true });
  await d.waitFor('the app to hear of it', () => notes(/^renderer gone: /).length === 1 || new d.Miss(JSON.stringify(d.appNotes().slice(-6))));
  await d.waitScreen('the document again', PDF);
  assert.equal(d.pidof(PKG), pid, 'the same process'); assert.equal(d.creations('MainActivity'), 1, 'and the same screen');
  d.back();
  await open(await homeAgain());
});

scenario('memory is short: a text in the editor stays where it is; a page that shows nothing is given up and comes back for the next file', async () => {
  await withFile();
  await p.tapOn('the home page', ui('Yangi hujjat yoziş'), p.isHome);
  const e = await d.waitScreen('the editor', s => !p.isHome(s) && s.has(ui('Word fayli sifatida saqlaş (Ctrl+S)')));
  const [, , w, h] = e.nodes[0].bounds;
  d.sh(`input tap ${w >> 1} ${Math.round(h * .4)}`);
  await d.sleep(1000);
  d.sh('input text Salomlar7');
  await d.waitScreen('the text', s => s.has({ contains: 'Salomlar7' }));
  const pid = d.pidof(PKG);
  d.home(); await d.waitResumed(d.launcher());
  await d.trim(PKG); await d.sleep(2000);
  assert.deepEqual(notes(/given up/), [], 'the editor is no idle page');
  d.launch(MAIN);
  await d.waitScreen('the text is still there', s => s.has({ contains: 'Salomlar7' }));
  for (let i = 0; i < 3 && !(d.screen() && p.isHome(d.screen())); i++) d.back();          // the keyboard, the editor
  await homeAgain();
  await d.sleep(2000);                    // the page is loaded once more, for the next document
  d.home(); await d.waitResumed(d.launcher());
  await d.trim(PKG, 'MODERATE');
  await d.waitFor('the page to be given up', () => notes(/^home: the page is given up$/).length === 1 || new d.Miss(JSON.stringify(d.appNotes().slice(-6))));
  d.launch(MAIN);
  await open(await homeAgain());
  assert.equal(d.pidof(PKG), pid, 'the same process'); assert.equal(d.creations('MainActivity'), 1);
});

const menu = async label => { await p.tapOn('the ⋮ button', ui('Boşqa amallar')); await p.tapOn('the document menu', ui(label)); await d.waitScreen('the document menu closed: the page has heard the tap', s => !s.has(ui('Fayl haqida'))); };
/** The open document becomes a favourite, under its own name. */
async function star() {
  await menu('Tanlanganlarga qöşiş');
  await p.tapOn('the name dialog', ui('Saqlaş'), s => s.has(ui('Nomi')));
  await d.waitScreen('the name dialog closed, and no keyboard that would take Back', s => !s.has(ui('Saqlaş')) && !s.keyboard);
}

scenario('a favourite taken off in a document is brought back on the home page', async () => {
  await open(await withFile());
  await star();
  const isFavourite = s => p.isHome(s) && s.has(d.ci(ui('Tanlanganlar')));
  // It is offered for 5 s, and every look at the screen takes one or two of them: when this machine is too slow it is made a favourite and taken off again
  for (let i = 1; ; i++) {
    await menu('Tanlanganlardan olib taşlaş');
    d.back();
    const s = d.screen(), undo = s && p.isHome(s) && s.find(ui('Qaytariş'));
    if (undo && s.onScreen(undo)) {
      d.tap(s, undo);
      try { await d.waitScreen('the favourite on the shelf', isFavourite, { timeout: 8000 }); break; } catch (e) { if (i === 4) throw e; }
    }
    assert.ok(i < 4, 'the home page never offered "Qaytariş" in time: ' + s);
    await open(await homeAgain());
    await star();
  }
  await d.sleep(7000);                    // the page has counted to its end by now
  assert.ok(isFavourite(d.screen() || await d.waitScreen('the home page', p.isHome)), 'and it stays');
});

scenario('a file tapped and Back before there is a page: the home page stays, nothing comes later; tapped again it opens', async () => {
  const s = await withFile(), [x1, y1, x2, y2] = row(s, 'qidiruv.pdf').bounds, at = `${(x1 + x2) >> 1} ${(y1 + y2) >> 1}`;
  let early = false;
  // The list must be there already, the page not yet: that is about half a second, and each "input" takes a fifth of it to start. So both start almost together.
  for (const wait of ['0.1', '0.2', '0', '0.3', '0.5', '0.8', '1.2', '0.1', '0.2', '0', '0.3', '0.5']) {
    d.forceStop(PKG); d.clearLog();
    d.sh(`${d.launchCmd(MAIN)}; sleep ${wait}; input tap ${at} & sleep 0.06; input keyevent KEYCODE_BACK; wait`);
    await d.sleep(4000);
    if (notes(/^back: the page is not ready$/).length) { early = true; break; }
  }
  assert.ok(early, 'Back never came between the tap and the page: this scenario has shown nothing');
  await d.waitResumed(MAIN);
  const t = await homeAgain('the home page, without the file');
  assert.ok(!PDF(t));
  await open(t);
});

/* Taken off, a favourite that Bitik had to copy loses the copy a few seconds later, and the page that took it off counts those seconds. "Qaytariş" on the home page has
   to stop that as well. A shelf does not show it: the favourite is opened again. */
scenario('a favourite that is a copy of Bitik\'s own: brought back on the home page, it can still be opened when the page has counted to its end', async () => {
  const PAGES = s => s.has('1 / 3'), cover = s => s.find(/^qidiruv(?![\w.])/), isShelf = s => p.isHome(s) && s.has(d.ci(ui('Tanlanganlar'))) && s.onScreen(cover(s));
  for (let i = 1; ; i++) {          // as above: the whole way once more when the machine is too slow
    d.sendFromCaller('qidiruv.pdf', { source: 'telegram' });
    await d.waitScreen('the PDF in the viewer', PDF);
    await d.waitResumed(OPEN);
    await star();
    await d.sleep(1500);
    d.back();
    await d.waitResumed(CALLER);
    await p.enter();
    let s = await d.waitScreen('the favourite on the shelf', isShelf);
    d.tap(s, cover(s));
    await d.waitScreen('the copy, opened', s => PAGES(s) && !p.isHome(s));
    await menu('Tanlanganlardan olib taşlaş');
    d.back();
    s = d.screen(); const undo = s && p.isHome(s) && s.find(ui('Qaytariş'));
    if (undo && s.onScreen(undo)) {
      d.tap(s, undo);
      try { await d.waitScreen('the favourite on the shelf again', isShelf, { timeout: 8000 }); break; } catch (e) { if (i === 4) throw e; }
    }
    assert.ok(i < 4, 'the home page never offered "Qaytariş" in time: ' + s);
    await d.sleep(7000);
  }
  await d.sleep(9000);
  const s = await d.waitScreen('the shelf, later', isShelf);
  d.tap(s, cover(s));
  await d.waitScreen('the copy is still there', s => PAGES(s) && !p.isHome(s));
});

/* The app that has the file takes long to answer: the page is ready long before there is anything to show on it. */
scenario('a file that is slow to come: Back leaves it, the home page works on, and nothing comes later', async () => {
  const slow = async ms => { d.forceStop(CALLER_PKG); d.sh(`am start -W -n ${CALLER} --ei slow ${ms}`); await d.waitResumed(CALLER); };
  const s = await withFile(), [x1, y1, x2, y2] = row(s, 'qidiruv.pdf').bounds, at = `${(x1 + x2) >> 1} ${(y1 + y2) >> 1}`;
  let looked = false;
  // The list must be there already, the page not yet: less than half a second, and where it lies differs from start to start. One tap was a matter of luck, ten starts with one each have missed it. So the row
  // is tapped again and again, from the app's word that its home page comes up until it says that the page is ready; when one has hit, the others fall on "Opening…", where there is nothing to tap.
  // Without -W: that waits until the screen is drawn and answers late.
  const taps = `i=0; until logcat -d -s Bitik:I | grep -q 'home: the page is ready' || [ $i -ge 60 ]; do input tap ${at}; i=$((i+1)); done`;
  for (let start = 0; start < 5 && !looked; start++) {
    d.forceStop(PKG); await slow(9000); d.clearLog();
    d.sh(`${d.launchCmd(MAIN).replace(' -W', '')}; timeout 15 logcat -s -m 1 -e '^home: native$' Bitik:I > /dev/null; ${taps}`);
    try { await d.waitFor('the page to be ready before the file is there', () => notes(/^home: the page is ready, a file is looked up$/).length === 1 || new d.Miss(JSON.stringify(d.appNotes().slice(-6))), { timeout: 6000, interval: 300 }); looked = true; } catch { /* another start */ }
  }
  assert.ok(looked, 'the page was never ready while the file was looked up: this scenario has shown nothing');
  d.back();
  const t = await homeAgain('the home page, without the file');
  await d.waitResumed(MAIN);                    // Back closed what was opening, not the app
  await p.tapOn('a home page that hears', ui('Sozlamalar'), p.isHome); await d.waitScreen('Settings', p.isSettings);
  d.back(); await homeAgain();
  await d.sleep(10000);
  assert.ok(!PDF(await homeAgain('the home page, when the answer has long been there')) && !PDF(t));
  await d.waitResumed(MAIN);
  await slow(0); d.launch(MAIN);
  await open(await homeAgain());
});

/* ---- the old home page (HomeLook.kt), for one more version ---- */

const chooses = async label => { await p.diagnosis(); await p.tapOn('the sheet', ui(label)); };
const lastLook = () => notes(/^home: (native|the (old|new) one is chosen)$/).pop();

scenario('"Eski boş sahifa" in Diagnostika: the old home page with the same files, now and at the next start; "Yangi boş sahifa" there leads back', async () => {
  await withFile();
  await chooses('Eski boş sahifa');
  await homeAgain('the old home page with the file');
  assert.equal(lastLook(), 'home: the old one is chosen', JSON.stringify(d.appNotes()));
  d.forceStop(PKG); d.launch(MAIN);
  const s = await homeAgain('the old home page at the next start');
  assert.equal(lastLook(), 'home: the old one is chosen');
  await open(s);
  d.back();
  await homeAgain('the old home page after a document');
  await chooses('Yangi boş sahifa');
  await d.waitFor('the native one', () => lastLook() === 'home: native' || new d.Miss(JSON.stringify(d.appNotes().slice(-6))));
  await open(await homeAgain());
});

/* The page behind the home page is visible for Android, or it could not get ready there; nobody else is to notice it. All other scenarios are read with the reader on. */
scenario('whoever hears the screen: of the page behind the home page nothing; turned on only when a document is open, that whole', async t => {
  const s = await withFile(), webs = s => s.nodes.filter(n => n.cls === 'android.webkit.WebView').length;
  d.clearLog();
  d.launch(MAIN);
  await d.sleep(6000);                    // the page has come and got ready (WarmUp.kt)
  assert.equal(webs(await homeAgain()), 0, 'a web page among what there is to hear');
  assert.deepEqual(d.webSaid(), [], 'said by itself');
  d.readerOff(); await d.sleep(1500);
  d.tap(s, row(s, 'qidiruv.pdf')); await d.sleep(4000);
  await d.readerOn();
  const doc = await d.waitScreen('the document that came up while nobody listened', s => PDF(s) && s.has(ui('Boşqa amallar')));
  assert.ok(webs(doc) > 0 && !p.isHome(doc));
  // A page of the document, and not a button of the bar: Compose lets a reader stand on its things only with touch exploration on, and then the taps of these tests would not be taps any more
  const page = '1';
  // Back from it: whoever goes by memory, as TalkBack does, is told that it has gone, and stands on nothing of it
  assert.equal(d.look({ stand: page }).focus, page, 'the reader stands on a page of the document');
  d.back();
  const kept = await d.waitFor('the home page, in the memory of the reader', () => { const s = d.look({ kept: true }); return s && p.isHome(s) && s.onScreen(row(s, 'qidiruv.pdf')) ? s : new d.Miss(String(s)); });
  assert.equal(webs(kept), 0, 'the document is still in its memory'); assert.notEqual(kept.focus, page, 'it still stands on the page');
  await open(await homeAgain());
  t.diagnostic(`a document says by itself: ${[...new Set(d.webSaid())].join(', ')}`);
  assert.ok(d.webSaid().length, 'a web page is never heard of: this scenario has shown nothing');
});

scenario('with a keyboard: round the home page, and never to the page behind it, also when Back comes from a document', async () => {
  const flags = () => (d.sh(`dumpsys activity ${PKG}`).match(/WebView\{\S+ (.)\S* .(.)/) || []).slice(1).join('');
  const walk = when => { for (let i = 0; i <= 12; i++) { assert.equal(flags(), 'V.', `${when}, after ${i} times Tab: the page is there, visible for Android, and has not the focus`); d.sh('input keyevent TAB'); } };
  await withFile();
  d.launch(MAIN); await homeAgain();
  await d.waitFor('the page', () => flags() || new d.Miss('none yet'));
  walk('at the start');
  await open(await homeAgain());
  assert.equal(flags(), 'VF', 'the document has the keyboard');
  const round = []; for (let i = 0; i < 6; i++) { d.sh('input keyevent TAB'); round.push(flags()); }
  assert.ok(round.includes('V.') && round.includes('VF'), 'to the native bar over it and back again: ' + round);
  d.back(); await homeAgain();
  walk('after a document');
});

scenario('whoever has begun with the old home page is not asked for a language by the new one', async () => {
  native.oldHome();
  d.launch(MAIN);
  assert.ok((await d.waitScreen('a home page', s => p.isHome(s) || p.isAsking(s))).has(ui('Birinçi faylni oçing')), 'the welcome of the old one, which has no question');
  assert.deepEqual(notes(/^home: native$/), []);
  await chooses('Yangi boş sahifa');
  await d.waitFor('the native one', () => lastLook() === 'home: native' || new d.Miss(JSON.stringify(d.appNotes().slice(-6))));
  assert.ok(p.isHome(await d.waitScreen('the native home page', s => p.isHome(s) || p.isAsking(s))), 'asked after all');
});

/* `am crash` throws on the app's main thread: for the app that is what a mistake in the first drawing is. By the number of the process: a name
   also means the WebView's own process, which has the app's package, and on CI that was once the one that crashed. */
const CRASH = `am crash $(pidof ${PKG})`;
scenario('the native home page crashes as it comes up: the next start has the old one and says why in Diagnostika', async () => {
  await withFile();
  d.forceStop(PKG);
  d.sh(`${d.launchCmd(MAIN)}; ${CRASH}`);
  await d.waitFor('the crash to be noted', () => notes(/^home: failed as it came up, the old one is next$/).length === 1 || new d.Miss(JSON.stringify(d.appNotes().slice(-6))));
  d.forceStop(PKG);
  assert.equal(d.readLog().split('\n').filter(l => l.includes(`Process: ${PKG}, PID`)).length, 1, 'one crash');
  d.clearLog();                           // any other one is found at the end, as in every scenario
  d.launch(MAIN);
  await homeAgain('the old home page with the file');
  assert.deepEqual(notes(/^home: native$/), []);
  await p.diagnosis();
  await d.waitScreen('the journal\'s line', s => s.has({ contains: 'the native home page failed as it came up' }));
  await p.tapOn('the sheet', ui('Yangi boş sahifa'));
  await d.waitFor('the native one', () => lastLook() === 'home: native' || new d.Miss(JSON.stringify(d.appNotes().slice(-6))));
  await homeAgain();
});

/* The page is made when the native one has been drawn, so whoever is new, or comes from 3.13, has no page that has ever run when that fails. */
scenario('the native home page crashes at the very first start: the next one has the old one, and it stays when its page runs', async () => {
  const pageRan = () => /page\.runs/.test(d.sh(`su 0 ls /data/data/${PKG}/no_backup`, { allowFail: true }));
  for (let i = 0; ; i++) {
    d.sh(`${d.launchCmd(MAIN)}; ${CRASH}`);
    await d.waitFor('the crash to be noted', () => notes(/^home: failed as it came up, the old one is next$/).length === 1 || new d.Miss(JSON.stringify(d.appNotes().slice(-6))));
    d.forceStop(PKG);
    if (!pageRan()) break;
    assert.ok(i < 3, 'the page was always quicker than the crash: this scenario has shown nothing');
    d.sh(`pm clear ${PKG}`); d.clearLog();
  }
  d.clearLog();
  for (const start of ['next', 'one after it']) {
    d.launch(MAIN);
    assert.ok((await d.waitScreen(`a home page at the ${start}`, s => p.isHome(s) || p.isAsking(s))).has(ui('Birinçi faylni oçing')), 'the welcome of the old one, which has no question');
    await d.waitFor('its page to be noted', () => pageRan() || new d.Miss('not yet'));
    d.forceStop(PKG);
  }
  assert.deepEqual(notes(/^home: native$/), []);
  d.launch(MAIN);
  await chooses('Yangi boş sahifa');
  await d.waitFor('the native one', () => lastLook() === 'home: native' || new d.Miss(JSON.stringify(d.appNotes().slice(-6))));
});

/* ---- no WebView: Android has none for a while when it updates it, and none at all when somebody has turned it off ---- */

/** For Android's update service: does it have one? It goes on naming the last one as the current one, also when that is off. */
const hasWebView = () => / is\s+installed\/enabled for all users/.test(d.sh('dumpsys webviewupdate'));
/** Turns it off. Android turns it on again by itself, but once only. */
async function withoutWebView(name) {
  for (let i = 0; i < 4; i++) {
    d.sh(`pm disable-user --user 0 ${name}`);
    await d.sleep(3000);
    if (!hasWebView()) return;
  }
  assert.fail('this Android does not let go of its WebView: this scenario has shown nothing');
}

scenario('without a WebView the home page is there and stays; a tapped file says so and opens when there is one again', async () => {
  const name = (env.webview.match(/^[\w.]+/) || [])[0];
  assert.ok(name && hasWebView(), env.webview);
  await withFile();
  d.forceStop(PKG);
  try {
    await withoutWebView(name);
    d.clearLog();
    d.launch(MAIN);
    let s = await homeAgain('the home page without a WebView');
    const none = () => notes(/^webview: there is none$/).length, noted = n => d.waitFor(`${n} attempts to have a WebView`, () => none() >= n || new d.Miss(JSON.stringify(d.appNotes().slice(-6))));
    await noted(1);                       // behind the home page, when the app has nothing else to do
    const pid = d.pidof(PKG), before = none();
    d.tap(s, row(s, 'qidiruv.pdf'));
    await noted(before + 1);
    await d.sleep(1500);
    s = await homeAgain('the home page after the tap');
    await p.tapOn('a home page that hears', ui('Sozlamalar'), p.isHome); await d.waitScreen('Settings', p.isSettings);
    d.back(); await homeAgain();
    assert.equal(d.pidof(PKG), pid, 'the same process'); assert.equal(d.creations('MainActivity'), 1, 'and the same screen');
  } finally { d.sh(`pm enable ${name}`, { allowFail: true }); }
  await d.waitFor('the WebView to be back', () => hasWebView() || new d.Miss('not yet'));
  d.forceStop(PKG); d.launch(MAIN);
  await open(await homeAgain());
});
