'use strict';
/* The lists and settings of a user, through what a browser and a JVM cannot show: the update from a released version, a kill in the middle of
   writing, a phone set to Uzbek in Cyrillic, Android's own backup. Run: tests/device/run.sh upgrade, on an emulator only: it needs the APKs of
   three old versions beside the new one, built by CI, and "su": 3.12.5, whose lists are in the page (BITIK_OLD_APK, else Bitik-old.apk), 3.13.0, whose
   lists are in the store and whose home page is still the web one (BITIK_MID_APK, else Bitik-mid.apk), and 3.14.0, the one before this, with the native
   home page (BITIK_LAST_APK, else Bitik-last.apk). All are signed again with one throwaway key, so that the new one is installed over the old one's data,
   as an update is.
   The data goes in, and is asked for, through the page itself (start-time.js: fillHome, inPage). What the user sees after the update is the native home page, never the
   question about the language: that is for whoever is new. The page is made behind it, a moment later (waitForPage). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const d = require('./lib/device');
const { inPage, fillHome, signAlike } = require('./start-time');
const { pages } = require('./lib/nativehome');
const png = require('../parity/lib/png');
const { PKG, MAIN, sh, adb } = d;

const ROOT = path.resolve(__dirname, '..', '..');
const NEW = process.env.BITIK_APK || path.join(ROOT, 'Bitik-sinov.apk'), OLD = process.env.BITIK_OLD_APK || path.join(ROOT, 'Bitik-old.apk');
const MID = process.env.BITIK_MID_APK || path.join(ROOT, 'Bitik-mid.apk'), LAST = process.env.BITIK_LAST_APK || path.join(ROOT, 'Bitik-last.apk');
const DATA = `/data/data/${PKG}`, FAV = 'bitik.fav.v1', THUMBS = 'bitik.thumbs.v1', LISTS = [FAV, 'bitik.recent.v1', 'bitik.pos.v1', THUMBS];
let env, old, mid, last, now, speaks;          // speaks: the language of the app in this scenario
const isHome = s => pages(speaks).isHome(s);
const isFull = s => isHome(s) && s.has({ contains: 'Tanlangan 1' }) && s.has({ contains: 'Hujjat 1.' });
const root = cmd => sh(`su 0 sh -c '${cmd}'`);
const notes = re => d.appNotes().filter(l => re.test(l));

/** What the native page is drawn on, beside its lists. */
const isDark = () => { const p = png.decode(adb(['exec-out', 'screencap', '-p'], { binary: true })); return png.at(p, 4, p.h >> 1).slice(0, 3).every(c => c < 64); };

/** Runs a function in the app's page, with values that JSON can carry. */
async function page(fn, ...args) {
  const port = adb(['forward', 'tcp:0', 'localabstract:webview_devtools_remote_' + d.pidof(PKG)]).trim();
  try { return await inPage(port, `() => (${fn})(${args.map(a => JSON.stringify(a)).join(', ')})`); } finally { adb(['forward', '--remove', 'tcp:' + port], { allowFail: true }); }
}
/** The same for a page that is only just starting. */
const pageSoon = (what, fn) => d.waitFor(what, async () => { try { return await page(fn) || new d.Miss('nothing yet'); } catch (e) { return new d.Miss(e.message); } }, { interval: 1000 });
/** After a start of the new version. */
const waitForPage = () => pageSoon('the page behind the home page', () => document.readyState === 'complete' && !!window.BitikAndroid && !!window.I18N);
const lists = async () => Object.fromEntries(Object.entries(await page(keys => Object.fromEntries(keys.map(k => [k, localStorage.getItem(k)])), LISTS)).map(([k, t]) => [k, JSON.parse(t)]));
/** What Diagnostika asks: the store against its two files. */
const state = () => page(() => new Promise(ok => {
  const was = window.bitikCb; window.bitikCb = (id, json) => { if (id !== 'upgrade') return was(id, json); window.bitikCb = was; ok(JSON.parse(json)); };
  window.BitikAndroid.storeState('upgrade');
}));
const inStep = s => assert.deepEqual([s.differ, s.failures], [0, 0], 'the store and its files: ' + JSON.stringify(s));
/** The language of the page, and what the user chose. For page(). */
const chosen = () => [I18N.lang, localStorage.getItem('bitik.lang'), localStorage.getItem('bitik.theme')];
/** The files of the pictures: names and checksums. The index alone would also name pictures that are gone. */
const pictures = () => root(`cd ${DATA}/no_backup/thumbs 2>/dev/null && md5sum * 2>/dev/null; true`).trim();
const copies = () => +root(`ls ${DATA}/files/fav | wc -l`).trim();
const install = apk => adb(['install', '-r', apk], { timeout: 180000 });
const fresh = apk => { adb(['uninstall', PKG], { allowFail: true }); install(apk); };

/** An old version, 3.12.5 if nothing else is said, with 12 favourites (private copies) and 40 recent files, and what its page has. */
let hadPictures = '';
async function oldWithData({ from = old, damaged = false, lang = null } = {}) {
  fresh(from);
  await pages(speaks).enter();          // 3.14.0 asks for the language first, and has the page behind its home page a moment later
  await pageSoon('the page of the old version', () => document.readyState === 'complete' && !!window.bitikCb && !!window.I18N);
  if (from === last) await d.sleep(4000);          // 3 s after the page's start the private copies that no list names are tidied away, and fillHome names them only at its end
  await page(fillHome);
  await page(() => { const l = JSON.parse(localStorage.getItem('bitik.fav.v1')); l[2].title = 'Ijara şartnomasi'; localStorage.setItem('bitik.fav.v1', JSON.stringify(l)); localStorage.setItem('bitik.readsize', '130'); return 1; });
  // what the user chose, which until 3.13 only the page knew: the first thing the new version draws has to be like that
  if (lang) { await page(l => { I18N.setLang(l); localStorage.setItem('bitik.theme', 'dark'); return 1; }, lang); speaks = lang; await d.waitScreen('the old version in the other language', isHome); }
  const had = await lists(); hadPictures = pictures();
  assert.deepEqual([had[FAV].length, had['bitik.recent.v1'].length, hadPictures.split('\n').length], [12, 40, 20], 'the data of the old version');
  // 3.12.5 puts a damaged list beside the new one: the new version has to give back what is whole in it
  const lost = { ...had[FAV][11], id: 'yoqolgan', uri: had['bitik.recent.v1'][6].uri, copied: false, t: had[FAV][11].t - 1000 };
  if (damaged) { await page(t => { localStorage.setItem('bitik.fav.v1.bad', t); return 1; }, JSON.stringify([lost, lost]).slice(0, -9)); had[FAV].push(lost); }
  d.home();
  await d.sleep(8000);                  // WebView writes localStorage to the disk a few seconds later
  d.forceStop(PKG);
  return had;
}
/** The new version over it: everything is there at the first start, and again at the next one. restored: from a backup, which leaves the pictures
 *  out (they are in no_backup and can be drawn again): the page then empties their index a moment after its start. */
async function newHasAll(had, t, { restored = false } = {}) {
  if (restored) had = { ...had, [THUMBS]: null };
  d.clearLog();
  for (const start of ['first', 'second']) {
    const before = notes(/^home: native$/).length;
    d.launch(MAIN);
    const s = await d.waitScreen(`the full Home at the ${start} start`, s => isFull(s) || (isHome(s) && s.has(d.ui('Birinçi faylni oçing', speaks))) || pages(env.locale).isAsking(s) || (pages(env.locale).isHome(s) && !isHome(s)));
    // without its lists the home page may stand there for a moment: until the page has told what only it knows (HomeModel.waitForPage)
    assert.ok(isFull(s), `the ${start} start shows an empty Home, another language or the question about it: ${s}`);
    assert.ok(notes(/^home: native$/).length > before, 'the native one');
    await waitForPage();
    if (restored) await d.waitFor('an index without pictures', async () => (await lists())[THUMBS] === null || new d.Miss('still there'));
    assert.deepEqual(await lists(), had, `the ${start} start: a record is missing or another one`);
    assert.equal(await page(() => localStorage.getItem('bitik.readsize')), '130');
    const c = await state(); inStep(c); const favs = had[FAV].length; assert.deepEqual([c.favs, c.recents], [[favs, favs], [40, 40]]);
    await d.sleep(6000);                // the private copies are tidied up 3 s after the start
    assert.equal(copies(), 12, 'the private copies'); assert.equal(pictures(), restored ? '' : hadPictures, `the ${start} start: the files of the pictures`);
    t.diagnostic(`${start} start: ${notes(/^store: (answered|not yet)/).join(', ')}`);          // "not yet": this machine is slow, and the page showed its own lists meanwhile
    d.home(); await d.waitResumed(d.launcher()); d.forceStop(PKG);
  }
  assert.deepEqual(notes(/^store: (failed|refused)/), []);
}

function scenario(name, fn) {
  test(name, { timeout: 360000 }, async t => {
    let log;
    try {
      await d.reset(); speaks = env.locale;
      await fn(t);
      log = d.readLog();
      assert.deepEqual(d.problems(log), [], 'crash or ANR in the log');
      assert.ok(!d.appNotes(log).some(l => /Tanlangan|Hujjat|Ijara|content:/.test(l)), 'a name in the app\'s log lines');
    } catch (e) {
      t.diagnostic(`evidence: ${path.relative(ROOT, d.capture('failures/' + name, log))}`);
      throw e;
    }
  });
}

before(async () => {
  for (const f of [NEW, OLD, MID, LAST]) assert.ok(fs.existsSync(f), `missing ${f} (see the top of this file)`);
  if (!d.isEmulator()) throw new Error('This is not an emulator: these tests uninstall Bitik with its data. They never run on a phone.');
  [old, mid, last, now] = signAlike([OLD, MID, LAST, NEW], path.join(d.OUT, 'upgrade-apks'));
  env = await d.prepareDevice({ bitikApk: now, callerApk: process.env.CALLER_APK || path.join(__dirname, 'out', 'caller.apk'), readerApk: path.join(__dirname, 'out', 'reader.apk') });
  assert.match(root('id'), /uid=0/, 'an emulator image with su (google_apis, not google_play)');
  console.log(`# device: API ${env.sdk}, WebView ${env.webview}, locale ${env.locale}`);
});
after(() => { d.readerOff(); adb(['uninstall', PKG], { allowFail: true }); });

scenario('the update from the released version keeps every favourite, recent file, reading position and picture', async t => {
  const had = await oldWithData({ damaged: true });
  install(now);
  await newHasAll(had, t);
});

/* The store is the source there already and nothing is handed over: what the native home page shows is what that version left in it. 3.14.0 is where most people come
   from. Its home page is the native one, and so is that of the new version (newHasAll): an update does not lead back to the old one, nor ask for the language again. */
for (const [version, isNative] of [['3.13.0', false], ['3.14.0', true]]) {
  scenario(`the update from ${version}, whose lists are in the store: everything is there, in the language and the theme that were chosen`, async t => {
    const had = await oldWithData({ from: isNative ? last : mid, lang: 'ru' });
    assert.match(sh(`dumpsys package ${PKG}`), new RegExp(`versionName=${version.replace(/\./g, '\\.')}\\b`), 'another old version: this test would prove nothing');
    assert.equal(notes(/^home: native$/).length > 0, isNative, 'the home page of the old version');
    install(now);
    await newHasAll(had, t);
    d.launch(MAIN); await d.waitScreen('the full Home', isFull);
    assert.ok(isDark(), 'the dark theme is drawn');
    await waitForPage(); assert.deepEqual(await page(chosen), ['ru', 'ru', 'dark'], 'what was chosen');
  });
}

/* A version older than 3.11.0 had no database: all there is stands in the page's localStorage. */
scenario('the update from a version without a database', async t => {
  const had = await oldWithData({ lang: 'ru' });
  assert.match(root(`ls ${DATA}/databases`), /bitik\.db/, 'the old version has a database: without deleting it this test would prove nothing');
  root(`rm -rf ${DATA}/databases`);
  install(now);
  await newHasAll(had, t);
  d.launch(MAIN); await d.waitScreen('the full Home', isFull);
  assert.ok(isDark(), 'the dark theme is drawn');
  await waitForPage(); assert.deepEqual(await page(chosen), ['ru', 'ru', 'dark'], 'what was chosen');
});

/** The process and its screen: a start that comes in between is handed to the screen that is about to go, and goes with it. */
const isGone = async pid => { await d.waitFor('the process to be gone', () => d.pidof(PKG) !== pid || new d.Miss(pid)); await d.waitResumed(d.launcher()); };

/* The page changes the list as fast as it can and the process is shot in between, also in the foreground, where nobody was told to save. */
scenario('killed in the middle of writing: the lists are whole, and all but the last moment is there', async t => {
  const had = await oldWithData();
  install(now);
  d.launch(MAIN);
  await d.waitScreen('the full Home', isFull); await waitForPage();
  const change = () => page(() => { let i = 0; window.__at = [0]; window.__timer = setInterval(() => { const l = JSON.parse(localStorage.getItem('bitik.fav.v1')); l[2].title = 'Nom ' + (++i); localStorage.setItem('bitik.fav.v1', JSON.stringify(l)); window.__at[i] = Date.now(); }, 5); return 1; });
  for (let round = 1; round <= 4; round++) {
    await change();
    await d.sleep(700 + 333 * round);
    const pid = d.pidof(PKG), at = await page(() => window.__at), seen = at.length - 1;
    root(`kill -9 ${pid}`);
    await isGone(pid);
    assert.ok(seen > 20, `only ${seen} changes: this test would prove nothing`);
    d.launch(MAIN);
    await d.waitScreen(`the full Home after kill ${round}`, isFull); await waitForPage();
    const has = await lists(), n = +(has[FAV][2].title.match(/^Nom (\d+)$/) || [])[1];
    // Every change is written at once, but behind the page: how many are lost depends on how long the disk takes for one, and that may be long on a busy machine.
    const lost = n >= seen ? 0 : at[seen] - at[n + 1];
    t.diagnostic(`kill ${round}: ${seen} changes seen before it, ${n} there after it, ${lost} ms lost`);
    assert.ok(n > 0 && lost <= 500, `${seen} changes were made, the last one that is there: ${n}, ${lost} ms before the last one seen`);
    assert.deepEqual(has[FAV].map(f => f.uri), had[FAV].map(f => f.uri)); assert.deepEqual(has['bitik.recent.v1'], had['bitik.recent.v1']);
    inStep(await state());
  }
  // The last change of all: no later one writes it as well, so not a moment of it may be missing.
  await change(); await d.sleep(1000);
  const last = await page(() => { clearInterval(window.__timer); return window.__at.length - 1; }), pid = d.pidof(PKG);
  await d.sleep(1500);
  root(`kill -9 ${pid}`); await isGone(pid);
  d.launch(MAIN); await d.waitScreen('the full Home after the last kill', isFull); await waitForPage();
  assert.equal((await lists())[FAV][2].title, `Nom ${last}`, 'the change after which nothing came for 1.5 s');
  assert.equal(copies(), 12);
  assert.deepEqual(notes(/^store: (failed|refused)/), []);
});

/* What a WebView tells its page has no script: Chromium makes the tag of the language and the country alone (LocaleUtils.toLanguageTag), so the page hears
   "uz-UZ" and Bitik speaks Uzbek in Latin letters on such a phone, as every version did. The Android side sees two other things: the phone's list
   starts with uz-Cyrl-UZ, and Locale.getDefault() is English, as this app has no words of its own in Uzbek among its resources. Whoever decides by one of
   those changes the language of the app. */
scenario('a phone in Uzbek Cyrillic: the update does not change the language the app speaks', async t => {
  fresh(old);
  sh(`cmd locale set-app-locales ${PKG} --user 0 --locales uz-Cyrl-UZ`);
  assert.match(sh(`cmd locale get-app-locales ${PKG} --user 0`), /uz-Cyrl-UZ/); assert.doesNotMatch(env.locale, /^uz/, 'the setting has to change something');
  const speaks = () => ({ lang: I18N.lang, chosen: localStorage.getItem('bitik.lang'), tag: navigator.language });
  d.launch(MAIN);
  const was = await pageSoon('the page of the old version', speaks);
  d.forceStop(PKG);
  install(now);
  d.launch(MAIN);
  const is = await pageSoon('the page of the new version', speaks), line = notes(/^store: language /).pop() || '';
  t.diagnostic(`old: ${JSON.stringify(was)}, new: ${JSON.stringify(is)}, ${line}`);
  assert.equal(was.chosen, null, 'nobody chose a language: it is the phone\'s'); assert.deepEqual(is, was);
  assert.match(was.tag, /^uz\b/, 'the page does not see the setting: this test would prove nothing');
  assert.equal(was.lang, /cyrl/i.test(was.tag) ? 'uzc' : 'uz');
  assert.equal(line, `store: language ${was.lang}, the phone's, page ${was.tag}, phone uz-Cyrl-UZ`, 'the app sees the setting, and both sides speak one language');
});

/* The same phone, where nobody had Bitik before: Cyrillic from the first start on, also when that is killed as soon as the WebView's folder is there, which is
   the sign by which an older Bitik is known. */
scenario('a phone in Uzbek Cyrillic: newly installed, the app speaks it at every start, until a language is chosen', async t => {
  fresh(now);
  const phone = tag => sh(`cmd locale set-app-locales ${PKG} --user 0 --locales ${tag}`), chosen = () => localStorage.getItem('bitik.lang');
  const DONE = { uzc: 'Давом этиш', ru: d.ui('Davom etiş', 'ru') };          // the native side, which asks at every start until it has an answer
  phone('uz-Cyrl-UZ');
  d.launch(MAIN);
  await d.waitFor('the WebView\'s folder', () => /webview/.test(root(`ls ${DATA}`)) || new d.Miss('not yet'), { interval: 50 });
  root(`kill -9 ${d.pidof(PKG)}`);
  const start = async (want, chosen = false) => {
    d.forceStop(PKG); d.launch(MAIN);
    const is = await pageSoon('the page', () => document.readyState === 'complete' && window.I18N && { lang: I18N.lang, html: document.documentElement.lang, first: document.querySelector('#hFirst').innerText });
    if (chosen) await d.waitScreen('the welcome in the language that was chosen, and no question', s => pages(want).isHome(s) && s.has(d.ui('Birinçi faylni oçing', want)));
    else await d.waitScreen('the question about the language, in the language that is meant', s => s.has(DONE[want]));
    const line = notes(/^store: language /).pop() || ''; t.diagnostic(`${JSON.stringify(is)}, ${line}`);
    assert.equal(is.lang, want); assert.match(line, new RegExp(`^store: language ${want}, `)); assert.match(root(`cat ${DATA}/shared_prefs/bitik.xml`), new RegExp(`name="lang">${want}<`), 'the native messages');
    return is;
  };
  for (let i = 0; i < 2; i++) { const is = await start('uzc'); assert.equal(is.html, 'uz-Cyrl'); assert.match(is.first, /файл/i); assert.equal(await page(chosen), null); await d.sleep(1500); }
  phone('ru-RU'); await start('ru');
  phone('uz-Cyrl-UZ'); await start('uzc');
  await page(() => { I18N.setLang('kaa'); return 1; }); await d.sleep(1500);
  await start('kaa', true);
  assert.deepEqual(notes(/^store: (failed|refused)/), []);
});

/* Any app may hand over a name of any length. It is cut before anybody remembers it: the list and the reading position know the file by one name. */
scenario('a file with a name of 1200 letters: one name everywhere, and the store takes it', async () => {
  fresh(now);
  d.sendFromCaller('qidiruv.pdf', { persist: true, long: 1200 });
  await d.waitResumed(d.OPEN);
  await d.waitScreen('the PDF in the viewer', s => s.has('1 / 3'));
  await d.sleep(1500); d.back(); await d.waitResumed(d.CALLER);
  await pages(speaks).enter(); await waitForPage();
  const has = await lists(), [r] = has['bitik.recent.v1'];
  assert.deepEqual([r.name.length, r.name.endsWith('nnqidiruv.pdf')], [1000, true]);
  for (const k of Object.keys(has['bitik.pos.v1'] || {})) assert.equal(k, `${r.name}|${r.size}`, 'the reading position');
  inStep(await state()); assert.deepEqual(notes(/^store: (failed|refused)/), []);
});

/* Android's backup with the emulator's own "cloud" (LocalTransport): the database, the second file and the WebView's folder come back together. */
scenario('restored from Android\'s backup: everything is there', async t => {
  const had = await oldWithData();
  install(now);
  d.launch(MAIN);
  await d.waitScreen('the full Home', isFull);
  d.home(); await d.waitResumed(d.launcher()); await d.sleep(8000);
  const LOCAL = 'com.android.localtransport/.LocalTransport', all = sh('bmgr list transports'), used = (all.match(/^\s*\* (\S+)/m) || [])[1], was = /enabled/.test(sh('bmgr enabled'));
  assert.ok(all.includes(LOCAL), 'this image has no LocalTransport: ' + all);
  sh('bmgr enable true'); sh(`bmgr transport ${LOCAL}`);
  try {
    const said = sh(`bmgr backupnow ${PKG}`, { timeout: 180000 });
    assert.match(said, new RegExp(`${PKG.replace(/\./g, '\\.')} with result: Success`), said);
    sh(`pm clear ${PKG}`);
    assert.equal(root(`ls ${DATA}/databases 2>/dev/null | wc -l`).trim(), '0', 'the data is gone');
    const back = sh(`bmgr restore 1 ${PKG}`, { timeout: 180000 });
    assert.match(back, /restoreFinished: 0/, back);
    t.diagnostic('restored: ' + root(`ls ${DATA} ${DATA}/databases ${DATA}/files`).trim().split(/\s+/).join(' '));
    await newHasAll(had, t, { restored: true });
  } finally {
    if (used) sh(`bmgr transport ${used}`, { allowFail: true });
    if (!was) sh('bmgr enable false', { allowFail: true });
  }
});
