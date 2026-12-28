'use strict';
/* Smoke tests on a real Android system (emulator in CI): intents, the back stack, the file server,
   content URI permissions, the activity lifecycle. Run: tests/device/run.sh (see README). */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const d = require('./lib/device');
const native = require('./lib/nativehome');
const { PKG, MAIN, OPEN, CALLER } = d;

const ROOT = path.resolve(__dirname, '..', '..');
const BITIK_APK = process.env.BITIK_APK || path.join(ROOT, 'Bitik-sinov.apk');
const CALLER_APK = process.env.CALLER_APK || path.join(__dirname, 'out', 'caller.apk'), READER_APK = path.join(__dirname, 'out', 'reader.apk');
const VERSION = fs.readFileSync(path.join(ROOT, 'version.properties'), 'utf8').match(/^VERSION_NAME=(\S+)/m)[1];
let env, p;
const ui = uz => d.ui(uz, env.locale);

/* Bitik's screens, as the accessibility tree shows them. The home page and Settings are native ones (what is theirs alone is in native.test.js) with the same words as the
   old ones, the page's own, which are there for one more version: the scenarios that say so begin with those. The viewer shows the file name in its top bar. The home
   page, on first run and with files, has the floating "Fayl oçiş" button at the bottom and the settings button (an
   icon: found by its aria-label) at the top; neither exists while the viewer or Settings show (hidden elements are
   not exposed). Settings: its rows; "Fayl oçiş" is gone. */
const isHome = s => s.has(ui('Fayl oçiş')) && s.has(ui('Sozlamalar'));
const isSettings = s => s.has({ contains: ui('Ilova tili') }) && s.has(ui('Diagnostika')) && !s.has(ui('Fayl oçiş'));          // the language row's name also holds the language
/* a recent file's row: its accessible name is the file name, but a WebView may also hand over the meta line */
const fileRow = (s, file) => s.find(file) || s.find(new RegExp('^' + file.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '\\b'));
/* page counter: pdf.js read all 3 pages. The floating "1 / 3" pill fades a few seconds after opening, so this is
   found in its visually hidden copy (#pgNow), which stays in the accessibility tree. */
const PDF = s => s.has('qidiruv.pdf') && s.has('1 / 3');
const TXT = s => s.has('qidiruv.txt') && s.has({ contains: 'Qator 1: oddiy matn' });
const DOCX = s => s.has('qidiruv.docx') && s.has({ contains: 'Toshkent shahri hokimligi qarori' });

/** Each scenario starts from a known state and ends with a health check; a failure leaves its evidence in out/failures/. */
function scenario(name, fn, opts = {}) {
  test(name, { timeout: 240000, ...opts }, async t => {
    let log;
    try {
      await d.reset();
      await fn(t);
      log = d.readLog();
      const bad = d.problems(log);
      assert.deepEqual(bad, [], 'crash or ANR in the log');
      d.processIsThere();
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
  await p.enter();
  const s = await d.waitScreen(`${file} in the recent list`, s => isHome(s) && s.onScreen(fileRow(s, file)));
  d.tap(s, fileRow(s, file));
  await d.waitScreen(`${file} reopened from the recent list`, done);
  await d.waitResumed(MAIN);
  assert.equal(d.creations('MainActivity'), 1);
  return d.pidof(PKG);
}

before(async () => {
  for (const f of [BITIK_APK, CALLER_APK, READER_APK]) assert.ok(fs.existsSync(f), `missing ${f} (see tests/device/run.sh)`);
  env = await d.prepareDevice({ bitikApk: BITIK_APK, callerApk: CALLER_APK, readerApk: READER_APK });
  p = native.pages(env.locale);
  console.log(`# device: API ${env.sdk}, WebView ${env.webview}, locale ${env.locale}, launcher ${env.launcher}`);
});

after(async () => { d.readerOff(); try { await d.rotate(0, { display: false }); } catch {} try { await d.setFontScale(1); } catch {} });

scenario('the old home page: a cold start shows it (first run), Settings open from it and Back returns', async () => {
  native.oldHome();
  const out = d.launch(MAIN);
  assert.match(out, /Status: ok/);
  const s = await d.waitScreen('the home page', isHome);
  assert.ok(s.has(ui('Birinçi faylni oçing')), 'the first-run welcome (app data is cleared before every scenario)');
  assert.ok(s.has(ui('Yangi hujjat yoziş')), 'the new-document button (an icon: found by its aria-label)');
  assert.ok(!s.has(ui('Fayl nomi böyiça qidiriş')), 'nothing to search on first run (the field is hidden)');
  d.tap(s, s.find(ui('Sozlamalar')));
  const t = await d.waitScreen('Settings', isSettings);
  assert.ok(t.has({ contains: `Bitik ${VERSION}` }), `version ${VERSION} in Settings: the APK under test is this build`);
  d.back();
  await d.waitScreen('the home page again', isHome);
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
  // a phone-sized screen opens Word in the reading view: the switch is there and the text fits the screen's width
  // (this also runs the reflow on the emulator's older WebView)
  const s = await d.waitScreen('the Word file in the reading view', s => DOCX(s) && s.has(ui('Öqiş')) && s.has(ui('Sahifa')));
  await d.waitResumed(OPEN);
  const line = s.find({ contains: 'Toshkent shahri hokimligi qarori' }), [x0, , x1] = line.bounds, [, , w] = s.nodes[0].bounds;
  assert.ok(x0 >= 0 && x1 <= w && x1 - x0 > w * 0.4, `the first line should fit the screen and be large: ${JSON.stringify(line.bounds)} of ${w}`);
});

scenario('a file shared to Bitik (SEND) is shown', async () => {
  d.sendFromCaller('qidiruv.docx', { action: 'send' });
  await d.waitScreen('the shared Word file', DOCX);
  await d.waitResumed(OPEN);
});

/* The page alone is tested in tests/web/unsaved.test.js. Here the second file really comes to the screen that shows the table, and that screen, which had covered the
   page for the new file, shows the table again. */
scenario('one more file sent to a table with an unsaved change: it is asked first; "Bekor qiliş" keeps the table, "Saqlamasdan çiqiş" opens the file', async () => {
  const question = ui('Jadvaldagi özgarişlar saqlanmagan.'), leave = ui('Saqlamasdan çiqiş'), stay = ui('Bekor qiliş');
  const tapOn = async (what, label, ready = () => true) => { const s = await d.waitScreen(what, s => s.onScreen(s.find(label)) && ready(s)); d.tap(s, s.find(label)); };
  const changed = s => s.has('jadval.csv') && s.has('olma') && s.has('9999') && !s.has(question) && !s.has('OK');
  d.sendFromCaller('jadval.csv', { action: 'send' });
  await tapOn('the table, and its button', ui('Tahrirlaş'), s => s.has('jadval.csv') && s.has('4711'));
  await tapOn('the table while it is edited', '4711', s => s.has(ui('Tugatiş')));
  await d.waitScreen('the field of the cell', s => s.onScreen(s.find('OK')));
  d.sh('input text 9999');                            // what was in the field is selected
  await tapOn('the new value in the field', 'OK', s => s.has('9999'));
  await d.waitScreen('the changed table, and no keyboard', s => changed(s) && !s.keyboard);
  for (const answer of [stay, leave]) {
    d.sendFromCaller('qidiruv.txt', { action: 'send', over: true });
    await tapOn('the question over the table', answer, s => s.has(question));
    if (answer === stay) await d.waitScreen('the table with its change', changed);
  }
  const s = await d.waitScreen('the new file', TXT);
  assert.ok(!s.has(question));
  await d.waitResumed(OPEN);
  assert.equal(d.creations('OpenActivity'), 1, 'one screen got all the files');
  d.back();
  await d.waitResumed(CALLER);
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

scenario('the old home page: Back before it is ready leaves Bitik in the background, and it comes back with its home page', async () => {
  native.oldHome();
  await d.backBeforeReady(d.launchCmd(MAIN));
  await d.waitResumed(d.launcher());
  const pid = d.pidof(PKG);
  assert.ok(pid, 'left, not closed');
  d.launch(MAIN);
  await d.waitScreen('the home page', isHome);
  assert.equal(d.pidof(PKG), pid, 'the same process');
  assert.equal(d.creations('MainActivity'), 1, 'and the same screen');
});

scenario('Back before the page is ready: a file just tapped is closed, and nothing of it comes later; tapped again it is shown', async () => {
  const uri = await d.mediaUri('qidiruv.pdf');
  await d.backBeforeReady(d.viewCmd(uri, 'application/pdf'));
  await d.waitResumed(d.launcher());
  await d.waitFor('no Bitik activity left', () => d.activities(PKG).length === 0 || new d.Miss(JSON.stringify(d.activities(PKG))));
  await d.sleep(3000);                    // the page's own answers, if any are still on their way
  await d.waitResumed(d.launcher());
  d.viewFromShell(uri, 'application/pdf');
  await d.waitScreen('the PDF in the viewer', PDF);
  await d.waitResumed(OPEN);
});

scenario('recent list: a file manager\'s file is listed and reopens, a Telegram temp file is not listed', async () => {
  d.sendFromCaller('qidiruv.txt', { source: 'telegram' });
  await d.waitScreen('the Telegram text file', TXT);
  d.back();
  await d.waitResumed(CALLER);
  await openInMain('qidiruv.pdf', PDF);              // listed, and the kept permission lets it reopen
  d.back();                                          // viewer -> home page, same screen
  const s = await d.waitScreen('the home page again', isHome);
  assert.ok(fileRow(s, 'qidiruv.pdf'), 'the file manager\'s file stays in the list');
  assert.ok(!s.has({ contains: 'qidiruv.txt' }), 'a file from Telegram\'s temporary cache is not listed');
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

/* The phone's font size (web/textsize.js, TextSizes.kt, MainActivity.syncText, docs/large-text.md). The app says in the log what
   it gave a page ("text: phone 1.3, used 1.3, 14 sp = 18.8 dp"): on this Android that must be the number the browser tests work
   with. That the page uses it is seen on the screen: the file's name in the top bar grows, the document under it does not.
   "font: ..." lines say what the Android side noticed and did; they are printed with every run, to be read. */
const FONT = JSON.parse(fs.readFileSync(path.join(ROOT, 'tests', 'fixtures', 'font-scale.json'), 'utf8'));
const textNotes = () => d.appNotes().filter(l => l.startsWith('text: '));
const fontNotes = () => d.appNotes().filter(l => /^(text|font): /.test(l));
/** 14 sp in dp at a font size, as this Android makes it (the table of the browser tests). */
const sp14 = v => FONT.dp[+env.sdk >= 35 ? 15 : +env.sdk === 34 ? 14 : 13][String(v)][FONT.sp.indexOf(14)].toFixed(1);
const textNote = v => `text: phone ${v.toFixed(1)}, used ${v.toFixed(1)}, 14 sp = ${sp14(v)} dp`;
const tall = n => n.bounds[3] - n.bounds[1], wide = n => n.bounds[2] - n.bounds[0];
/** What is measured on a Word file's screen: how high its name in the bar is; of the document, the box of its first line (in the
 *  reading view every paragraph of this file is one line) and how far below its top the fourteenth line begins. */
function wordSizes(s) {
  const name = s.find('qidiruv.docx'), line = s.find({ contains: 'Toshkent shahri hokimligi qarori' }), far = s.find({ contains: 'Band 10. ' });
  if (!(name && line && far && tall(name) > 0 && wide(line) > 0 && s.onScreen(line) && s.onScreen(far))) return null;
  return { name: tall(name), wide: wide(line), high: tall(line), run: far.bounds[1] - line.bounds[1], top: line.bounds[1], bottom: line.bounds[3] };
}
/* The document is the same when its first line is as wide and as high as before, and the fourteenth line begins as far below it.
   "As high" and "as far" to ONE CSS PIXEL, and this is why. The accessibility tree gives every box as the smallest rectangle of
   whole CSS px around the text, times the density (2.625 here): in one and the same picture of this file the lines, all alike, have
   boxes of 73, 74 and 76 device px (28 or 29 CSS px), depending on where the line's top falls (seen in CI). And the bar over the
   document can grow by a fraction of a pixel with its text. Measured in a desktop Chromium that lays out at this density: at 130 %
   on Android 15 the name and the facts under it are 111 device px high together, the buttons beside them 110.25, so the bar
   grows by 0.75 device px, every line under it moves down by that, and the first line's box goes from 21 to 22 CSS px.
   In CI it went from 73 to 76 device px (28 to 29 CSS px), and no line of the document had changed: the browser tests compare every
   line box of every kind of document to a thousandth of a px (tests/web/textsize.test.js). One CSS px is ceil(density) device px,
   and one more for the rounding of the box's two edges. Nothing else is let through: a document that took the phone's size
   would be 30 % larger, 8 CSS px in the line and more than 150 in the run. Each run prints where the line was (report). */
let cssPx = 0;
const onePx = () => cssPx || (cssPx = Math.ceil(d.density()) + 1);
const sameLine = (a, b) => Math.abs(a.wide - b.wide) <= 2 && Math.abs(a.high - b.high) <= onePx() && Math.abs(a.run - b.run) <= onePx();
const show = o => JSON.stringify(o);
/** Waits until the name in the bar has grown (or is back) and the document is what it was; answers what was measured then. */
const waitText = (what, was, ok) => d.waitFor(what, () => {
  const s = d.screen(), n = s && DOCX(s) && wordSizes(s);
  return (n && ok(n) && sameLine(n, was) && n) || new d.Miss(`${show(n)}, before the change ${show(was)} (device px; the document may differ by ${onePx()}); ${show(fontNotes())}; ${s || '(no dump)'}`);
}, { timeout: 30000, interval: 700 });
const grown = was => n => n.name > was.name * 1.15 && n.name < was.name * 1.5;          // 15.5 sp: 15.5 -> 19.85
/** For whoever reads the run: where the document's first line was before and after, and what the Android side wrote. */
const report = (t, was, now) => t.diagnostic(`the document's first line, device px: ${was.top}-${was.bottom} at 100 %, ${now.top}-${now.bottom} at 130 %; the run of 13 lines ${was.run} and ${now.run}; the name ${was.name} and ${now.name}; one CSS px is ${d.density()}; ${show(fontNotes())}`);

scenario('font size: changed while Bitik is in the background, the text is larger and the same document is still open', async t => {
  const pid = await openInMain('qidiruv.docx', DOCX);
  const was = wordSizes(await d.waitScreen('the Word file, laid out', s => DOCX(s) && !!wordSizes(s)));
  assert.equal(textNotes().pop(), textNote(1), 'what the page was told at its start');
  d.home();
  await d.waitResumed(d.launcher());
  try {
    await d.setFontScale(1.3);
    d.launch(MAIN);
    await d.waitResumed(MAIN);
    report(t, was, await waitText('a larger name over the unchanged document', was, grown(was)));
    assert.equal(textNotes().pop(), textNote(1.3), 'the size of a text is what the browser tests take it for on this Android');
    assert.equal(d.pidof(PKG), pid, 'same process');
    assert.equal(d.creations('MainActivity'), 1, 'configChanges: the font size does not recreate the screen');
  } finally {
    await d.setFontScale(1);
  }
  await waitText('the text as it was', was, n => Math.abs(n.name - was.name) <= 2);
  assert.equal(d.creations('MainActivity'), 1, 'nor does setting it back');
});

scenario('font size: changed while a file from another app is on the screen; a screen opened later has it from the start', async t => {
  d.sendFromCaller('qidiruv.docx');
  await d.waitResumed(OPEN);
  const was = wordSizes(await d.waitScreen('the Word file, laid out', s => DOCX(s) && !!wordSizes(s)));
  try {
    await d.setFontScale(1.3);
    report(t, was, await waitText('a larger name over the unchanged document', was, grown(was)));
    await d.waitResumed(OPEN);
    assert.equal(d.creations('OpenActivity'), 1, 'configChanges: the font size does not recreate the file screen');
    const notes = textNotes().length;
    await p.enter();                                  // Bitik's own icon: its home page, and behind it a new page
    await d.waitFor('the new page', () => textNotes().length > notes || new d.Miss(show(fontNotes())), { timeout: 30000, interval: 700 });
    assert.deepEqual([...new Set(textNotes().slice(notes))], [textNote(1.3)], 'the new page was told the same');
  } finally {
    await d.setFontScale(1);
  }
});

/* Beyond 200 % the interface stays at 200 % (TextSetting.MOST). The sizes of 200 % then come from a context that the app makes for
   that font size: another way through Android than the one the scenarios above take, and the phone's own setting is said too. */
scenario('font size: on a phone set to 250 % the interface has the text of 200 %', async () => {
  const want = `text: phone 2.5, used 2.0, 14 sp = ${sp14(2)} dp`;
  try {
    await d.setFontScale(2.5);
    assert.match(d.launch(MAIN), /Status: ok/);
    await d.waitResumed(MAIN);
    // the last line counts: a screen that started in the moment before Android passed the new setting on is told twice
    await d.waitFor(`the page to be given the sizes of 200 % ("${want}")`, () => textNotes().pop() === want || new d.Miss(show(fontNotes())), { timeout: 30000, interval: 700 });
  } finally {
    await d.setFontScale(1);
  }
});

/* "Yozuv kattaligi" in Settings: the size of the app's text, whatever the phone is set to (TextSizes.kt). The page is told both numbers. */
const chosenNote = (used, phone = 1) => `text: phone ${phone.toFixed(1)}, used ${used.toFixed(1)}, 14 sp = ${sp14(used)} dp`;
const toldLast = (what, want) => d.waitFor(what, () => textNotes().pop() === want || new d.Miss(`expected "${want}"; ${show(fontNotes())}`), { timeout: 30000, interval: 700 });
const intoSettings = () => p.tapOn('the home page', ui('Sozlamalar'), isHome);

scenario('text size: chosen in Settings it shows at once; the next start, a document and its return after process death have it; the document itself stays', async t => {
  await openInMain('qidiruv.docx', DOCX);
  const was = wordSizes(await d.waitScreen('the Word file, laid out', s => DOCX(s) && !!wordSizes(s)));
  d.back();
  await intoSettings();
  const title = await p.titleOfSettings();
  const largest = await p.chooseText('200%');
  assert.ok(largest > title * 1.4, `the title of Settings is ${largest} px high at 200 %, ${title} at 100 %`);
  await toldLast('the page behind Settings to be told of 200 %', chosenNote(2));
  const chosen = await p.chooseText('130%');          // from 200 %, and without scrolling
  assert.ok(chosen < largest && chosen > title * 1.05, `the title of Settings is ${chosen} px high at 130 %, ${largest} at 200 %, ${title} at 100 %`);
  await toldLast('the page behind Settings to be told of 130 %', chosenNote(1.3));
  assert.equal(d.creations('MainActivity'), 1, 'the same screen all the time');

  // a cold start: right from the first, not corrected afterwards
  d.forceStop(PKG); d.clearLog();
  d.launch(MAIN);
  const s = await d.waitScreen('the home page of the next start', s => isHome(s) && s.onScreen(fileRow(s, 'qidiruv.docx')));
  d.tap(s, fileRow(s, 'qidiruv.docx'));
  report(t, was, await waitText('a larger name over the unchanged document', was, grown(was)));
  assert.deepEqual([...new Set(textNotes())], [chosenNote(1.3)], 'no page was ever told another size');
  assert.deepEqual(d.appNotes().filter(l => l.startsWith('font: ')), [], 'and nothing had to be told again');

  d.home(); await d.waitResumed(d.launcher());
  await d.killInBackground(PKG);
  d.launch(MAIN);
  await waitText('the document restored, under a name as large as before', was, grown(was));
  assert.equal(textNotes().pop(), chosenNote(1.3));
  d.back();
  await intoSettings();
  assert.ok(Math.abs(await p.titleOfSettings() - chosen) <= 2, 'Settings after process death are as large as they were');
});

scenario('text size: a file from another app has the chosen one, whatever becomes of the phone\'s; "as on the phone" takes it back', async t => {
  const send = async () => { d.sendFromCaller('qidiruv.docx'); await d.waitResumed(OPEN); };
  const leave = async () => { d.back(); await d.waitResumed(CALLER); };
  await send();
  const was = wordSizes(await d.waitScreen('the Word file, laid out', s => DOCX(s) && !!wordSizes(s)));
  await leave();
  await p.enter(); await intoSettings();
  await p.chooseText('130%');
  await send();
  const now = await waitText('a larger name over the unchanged document', was, grown(was));
  report(t, was, now);
  assert.equal(textNotes().pop(), chosenNote(1.3));
  try {
    await d.setFontScale(1.5);
    await toldLast('the page to be told of the phone\'s new font size, and to keep the chosen one', chosenNote(1.3, 1.5));
    await waitText('the text as it was chosen', was, n => Math.abs(n.name - now.name) <= 2);
    await leave();
    d.launch(MAIN);
    await d.waitScreen('Settings again', s => s.has({ contains: ui('Yozuv kattaligi') }));
    await p.chooseText('Telefondagidek');
    await toldLast('the page to be told of the phone\'s own size', textNote(1.5));
  } finally {
    await d.setFontScale(1);
  }
  await send();
  await waitText('the text as it was at first', was, n => Math.abs(n.name - was.name) <= 2);
  assert.equal(textNotes().pop(), textNote(1));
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

scenario('the old home page: Settings › Diagnostika shows the phone\'s details; Back closes the sheet, Back again returns home', async () => {
  native.oldHome();
  d.launch(MAIN);
  const h = await d.waitScreen('the home page', s => isHome(s) && s.onScreen(s.find(ui('Sozlamalar'))));
  d.tap(h, h.find(ui('Sozlamalar')));
  const s = await d.waitScreen('Settings', s => isSettings(s) && s.onScreen(s.find(ui('Diagnostika'))));
  d.tap(s, s.find(ui('Diagnostika')));
  // these lines come from the Android side (diagInfo): the bridge answers on a real phone
  await d.waitScreen('the diagnostics text', s => s.has({ contains: `Bitik ${VERSION}` }) && s.has({ contains: `(API ${env.sdk})` }) && s.has({ contains: 'WebView com.' }));
  d.back();
  const t = await d.waitScreen('Settings without the sheet', s => isSettings(s) && !s.has({ contains: `(API ${env.sdk})` }));
  assert.ok(t.has(ui('Diagnostika')));
  d.back();
  await d.waitScreen('the home page', isHome);
  await d.waitResumed(MAIN);
});

/* Home page pictures (web/thumbs.js + MainActivity's thumb store) on a real WebView: starring the open document from
   the ⋮ menu makes its cover from the first page and the Android side keeps it ("thumb: saved <n> B" in the log, a size
   only). A PDF is drawn by pdf.js; a Word page goes through an SVG <foreignObject> image, the path most likely to
   behave differently on an older WebView. Unstarring deletes the file once the undo window has passed. */
scenario('starring a PDF and a Word file keeps a cover for each; unstarring deletes it', async () => {
  const notes = re => d.appNotes().filter(l => re.test(l));
  const SAVED = /^thumb: saved \d+ B$/;
  const star = async (label, next) => {
    const s = await d.waitScreen('the ⋮ button', s => s.onScreen(s.find(ui('Boşqa amallar'))));
    d.tap(s, s.find(ui('Boşqa amallar')));
    const m = await d.waitScreen('the document menu', s => s.onScreen(s.find(ui(label))));
    d.tap(m, m.find(ui(label)));
    if (next) await d.waitScreen('the menu closed', s => !s.has(ui(label)));
  };
  /* starring asks what to call the favourite, the file's own name filled in: the button keeps it */
  const starNew = async () => {
    await star('Tanlanganlarga qöşiş', false);
    const q = await d.waitScreen('the name dialog', s => s.has(ui('Nomi')) && s.onScreen(s.find(ui('Saqlaş'))));
    d.tap(q, q.find(ui('Saqlaş')));
    await d.waitScreen('the name dialog closed', s => !s.has(ui('Saqlaş')));
  };
  for (const [file, shown] of [['qidiruv.pdf', PDF], ['qidiruv.docx', DOCX]]) {
    const before = notes(SAVED).length;
    d.sendFromCaller(file, { persist: true });
    await d.waitScreen(`${file} in the viewer`, shown);
    await d.waitResumed(OPEN);
    await starNew();
    await d.waitFor(`the cover of ${file} to be saved`, () => notes(SAVED).length > before || new d.Miss(JSON.stringify(d.appNotes().slice(-6))), { timeout: 30000, interval: 1000 });
    const size = +notes(SAVED).pop().match(/\d+/)[0];
    assert.ok(size > 500 && size <= 80 * 1024, `a real picture, within the cap: ${size} B`);
    if (file === 'qidiruv.docx') {
      await star('Tanlanganlardan olib taşlaş', true);
      await d.waitFor('the cover to be deleted after the undo window', () => notes(/^thumb: dropped 1$/).length > 0 || new d.Miss(JSON.stringify(d.appNotes().slice(-6))), { timeout: 30000, interval: 1000 });
    }
    d.back();
    await d.waitResumed(CALLER);
  }
  assert.ok(!d.appNotes().some(l => /qidiruv/.test(l)), 'no file name in the app\'s log lines');
});

/* What the user has is kept by the native store (web/store.js -> the bridge -> the Room database of :core:data), on a real device:
   Diagnostika compares the store with both of its files and says "in step" only if all of it agrees. That alone would not show that the
   lists come from there: the page has a copy of them in localStorage. So the WebView's folder is deleted after the process, and what
   the next one shows can only come from the store. */
scenario('the lists are in the store: after starring and renaming, and in a new process without the page\'s own copy', async () => {
  const plain = x => x.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const line = new RegExp(ui('Maʼlumotlar nusxasi mos: tanlanganlar {f}, sönggi fayllar {r}, öqiş joylari {p}, boşqalar {o}').split(/\{\w\}/).map(plain).join('(\\d+)'));
  const tapOn = async (what, label, ready = () => true) => {
    const s = await d.waitScreen(what, s => s.onScreen(s.find(ui(label))) && ready(s));
    d.tap(s, s.find(ui(label)));
  };
  /** Settings › Diagnostika from the home page and back: the counts of the "in step" line. */
  const counts = async () => {
    await tapOn('the home page', 'Sozlamalar', isHome);
    await tapOn('Settings', 'Diagnostika', isSettings);
    const t = await d.waitScreen('the line that the copy is in step', s => s.has(line));          // on a difference the timeout shows the line that was there
    const n = t.find(line), [favs, recents, places, other] = (n.text || n.desc).match(line).slice(1).map(Number);
    d.back();
    await d.waitScreen('Settings without the sheet', s => isSettings(s) && !s.has(line));
    d.back();
    await d.waitScreen('the home page again', isHome);
    return { favs, recents, places, other };
  };
  const pid = await openInMain('qidiruv.pdf', PDF);
  await tapOn('the ⋮ button', 'Boşqa amallar');
  await tapOn('the document menu', 'Tanlanganlarga qöşiş');
  await tapOn('the name dialog', 'Saqlaş', s => s.has(ui('Nomi')));
  await d.waitScreen('the name dialog closed', s => !s.has(ui('Saqlaş')));
  await tapOn('the ⋮ button again', 'Boşqa amallar');
  await tapOn('the document menu of a favourite', 'Nomini özgartiriş');
  // The field comes with the old name in it: its own clear button empties it and gives it the focus, then goes away.
  // The dialog is still moving when it first shows (it slides in, then the keyboard pushes it up), and a tap aimed at
  // where the button was a moment ago lands beside it: aim again, at the button's present place, until it is gone.
  await d.waitFor('the emptied field', () => {
    const s = d.screen();
    if (!s || !(s.has(ui('Nomi')) && s.has(ui('Saqlaş')))) return new d.Miss(s ? s.toString() : '(no dump)');
    const clear = s.find(ui('Tozalaş'));
    if (!clear) return s;
    if (s.onScreen(clear)) d.tap(s, clear);
    return new d.Miss(s.toString());
  }, { interval: 1200 });
  d.sh('input text Shartnoma7');
  await tapOn('the new name alone in the field, the button in reach', 'Saqlaş', s => s.has(/^Shartnoma7\b/) && s.keyboard);
  await d.waitScreen('the new name in the top bar, and no keyboard that would take Back', s => s.has('Shartnoma7') && !s.has(ui('Saqlaş')) && !s.keyboard);
  d.back();
  await d.waitScreen('the favourite on the shelf', s => isHome(s) && s.has({ contains: 'Shartnoma7' }));
  const first = await counts();
  assert.deepEqual([first.favs, first.recents], [1, 1], JSON.stringify(first));

  await d.killInBackground(PKG);
  if (d.isEmulator()) { d.sh(`su 0 rm -rf /data/data/${PKG}/app_webview`); assert.equal(d.sh(`su 0 ls /data/data/${PKG}`).includes('app_webview'), false, 'the page\'s own copy is gone'); }
  d.launch(MAIN);
  await d.waitScreen('the favourite after the restart', s => isHome(s) && s.has({ contains: 'Shartnoma7' }));
  assert.notEqual(d.pidof(PKG), pid, 'a new process');
  const second = await counts();
  assert.deepEqual([second.favs, second.recents, second.places], [first.favs, first.recents, first.places], 'the same after the restart');
  const notes = d.appNotes();
  assert.deepEqual(notes.filter(l => /^store: (failed|refused)/.test(l)), [], 'the native side reported a failure');
  assert.ok(notes.some(l => /^store: answered after \d+ ms$/.test(l)), JSON.stringify(notes));
  assert.ok(!notes.some(l => /Shartnoma7|qidiruv/.test(l)), 'no name in the app\'s log lines');
});
