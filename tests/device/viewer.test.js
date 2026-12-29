'use strict';
/* The native bars and windows over an open document (PhoneViewer.kt, :feature:viewer): what only a phone shows of them together with the page under them. What they say
   to each other is in tests/web/viewerbars.test.js and ViewerTest, how they look in tests/parity. Run: tests/device/run.sh viewer, on an emulator only. */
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
let env, p, ui;

const PDF = s => s.has('qidiruv.pdf') && s.has('1 / 3');
const row = (s, file) => s.find(new RegExp('^' + file.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '(?![\\w.])'));
const notes = re => d.appNotes().filter(l => re.test(l));
const all = (s, label) => s.nodes.filter(n => n.pkg === PKG && (n.text || n.desc).trim() === label && s.onScreen(n));
const field = s => s.nodes.find(n => n.pkg === PKG && n.cls === 'android.widget.EditText' && s.onScreen(n));
const isMenu = s => s.has(ui('Fayl haqida')) && s.has(ui('Hujjatdan qidiriş'));
const hasBar = s => s.onScreen(s.find(ui('Boşqa amallar')));
/** Whether the phone's own status bar is there: the window manager's first word about it. What cannot be read is an error, not a "no". */
function statusBar() {
  const line = d.sh(`dumpsys window displays | grep -E 'InsetsSource .*(type=statusBars|ITYPE_STATUS_BAR)' | grep -m1 -i visible`, { allowFail: true }), m = line.match(/visible=(true|false)/i);
  if (!m) throw new Error('the window manager says nothing of the status bar: ' + line.slice(0, 200));
  return m[1] === 'true';
}

function scenario(name, fn) {
  test('native viewer: ' + name, { timeout: 240000 }, async t => {
    let log;
    try {
      await d.reset();
      await fn(t);
      log = d.readLog();
      assert.deepEqual(d.problems(log), [], 'crash or ANR in the log');
      d.processIsThere();
      assert.deepEqual(d.appNotes(log).filter(l => /(home|store): failed|viewer: odd/.test(l)), [], 'the native side reported a failure');
      assert.ok(!d.appNotes(log).some(l => /qidiruv|kelishuv|content:/.test(l)), 'a name or a word in the app\'s log lines');
    } catch (e) {
      t.diagnostic(`evidence: ${path.relative(ROOT, d.capture('failures/native viewer ' + name, log))}`);
      throw e;
    }
  });
}

/** From the recent list of the native home page, so that every bar is native. */
async function open(file = 'qidiruv.pdf', shown = PDF) {
  d.sendFromCaller(file, { persist: true });
  await d.waitScreen('the file from another app', shown);
  d.back();
  await d.waitResumed(CALLER);
  await p.enter();
  await p.tapOn('the file in the recent list', row(await d.waitScreen('the recent list', s => p.isHome(s) && s.onScreen(row(s, file))), file).text || file, p.isHome);
  const s = await d.waitScreen('the file under the native bars', s => shown(s) && hasBar(s));
  await d.waitResumed(MAIN);
  assert.equal(notes(/^viewer: native bars$/).length, 1, 'the bars are native: ' + JSON.stringify(d.appNotes()));
  assert.equal(all(s, ui('Boşqa amallar')).length, 1, 'and the page\'s own are not there besides');
  return s;
}
const homeAgain = (file = 'qidiruv.pdf') => d.waitScreen('the home page again', s => p.isHome(s) && s.onScreen(row(s, file)));
const openMenu = () => p.tapOn('the ⋮ button', ui('Boşqa amallar')).then(() => d.waitScreen('the menu', isMenu));
const closed = what => d.waitScreen(what, s => PDF(s) && hasBar(s) && !isMenu(s) && !field(s));
const middle = () => { const [, w, h] = d.sh('wm size').match(/(\d+)x(\d+)\s*$/).map(Number); return `${w >> 1} ${Math.round(h * .6)}`; };

before(async () => {
  for (const f of [BITIK_APK, CALLER_APK, READER_APK]) assert.ok(fs.existsSync(f), `missing ${f} (see tests/device/run.sh)`);
  env = await d.prepareDevice({ bitikApk: BITIK_APK, callerApk: CALLER_APK, readerApk: READER_APK });
  p = native.pages(env.locale); ui = p.ui;
  console.log(`# device: API ${env.sdk}, WebView ${env.webview}, locale ${env.locale}`);
});
after(async () => { d.readerOff(); try { await d.rotate(0, { display: false }); } catch {} });

scenario('the menu and its windows: Back closes one thing at a time, then the document', async () => {
  await open();
  await openMenu();
  d.back();
  await closed('the document without the menu');
  await openMenu();
  await p.tapOn('the menu', ui('Fayl haqida'));
  await d.waitScreen('about the file, answered by the page', s => s.has(ui('Yopiş')) && s.has('PDF') && !s.has(ui('Hujjatdan qidiriş')));
  d.back();
  await closed('the document without the window');
  await openMenu();
  await p.tapOn('the menu', ui('Sahifaga ötiş'));
  await d.waitScreen('the page dialog and its field', s => field(s) && s.has(ui('Ötiş')));
  d.sh('input text 3');
  await p.tapOn('the page dialog', ui('Ötiş'));
  await d.waitScreen('the third page', s => s.has('3 / 3') && !field(s));
  d.back();
  await homeAgain();
  assert.equal(d.creations('MainActivity'), 1);
});

scenario('find: the keyboard comes with it and goes with it, the hits are the page\'s; Back closes it before the document', async () => {
  await open();
  await openMenu();
  await p.tapOn('the menu', ui('Hujjatdan qidiriş'));
  await d.waitScreen('the find bar with the keyboard', s => field(s) && s.keyboard);
  d.sh('input text kelishuv');
  await d.waitScreen('both hits are counted', s => s.has('1 / 2'));
  d.sh('input keyevent ENTER');
  await d.waitScreen('the second hit', s => s.has('2 / 2'));
  await p.tapOn('the find bar', ui('Yopiş'));
  await d.waitScreen('neither the bar nor the keyboard', s => hasBar(s) && !field(s) && !s.keyboard);
  await openMenu();
  await p.tapOn('the menu', ui('Hujjatdan qidiriş'));
  await d.waitScreen('the find bar again', s => field(s) && s.keyboard);
  for (let i = 0; i < 2 && field(d.screen() || await d.waitScreen('the screen', () => true)); i++) d.back();          // the keyboard takes the first one, where there is one
  await d.waitScreen('the document, still open', s => hasBar(s) && !field(s) && !p.isHome(s));
  await d.waitResumed(MAIN);
});

scenario('full screen: a tap takes every bar away, a window does not bring the phone\'s back, and Back ends it before the document', async () => {
  await open();
  assert.ok(statusBar(), 'the phone\'s bar is there to begin with, or this scenario shows nothing');
  d.sh('input tap ' + middle());
  const full = s => !hasBar(s) && s.has({ contains: '/ 3' }) && !p.isHome(s);
  if ((await d.waitScreen('no bar', s => full(s) || s.has('Got it'))).has('Got it')) { await p.tapOn('Android\'s own word about full screen', 'Got it'); await d.waitScreen('no bar', full); }
  await d.waitFor('the phone\'s bars to go too', () => !statusBar());
  await d.sleep(4000);                    // the first explanation has gone, and the counter
  d.sh('input swipe ' + `${middle()} ${middle().replace(/\d+$/, y => Math.round(y * .4))} 300`);          // the counter is seen while the pages move
  const s = await d.waitScreen('the counter', s => s.onScreen(s.find(/^\d-|Page \d/)));
  d.tap(s, s.find(/^\d-|Page \d/));
  await d.waitScreen('the page dialog', s => field(s) && s.has(ui('Ötiş')));
  await d.sleep(1000);
  assert.ok(!statusBar(), 'the dialog has brought the phone\'s bars back');
  for (let i = 0; i < 2 && field(d.screen() || await d.waitScreen('the screen', () => true)); i++) d.back();
  await d.waitScreen('full screen again', s => !field(s) && !hasBar(s) && !p.isHome(s));
  await d.waitFor('the phone\'s bars to stay away', () => !statusBar());
  d.back();
  await d.waitScreen('the bars again', s => hasBar(s) && !p.isHome(s));
  await d.waitFor('the phone\'s bars again', statusBar);
  d.back();
  await homeAgain();
});

scenario('turning the phone keeps the document, its menu and one screen', async () => {
  await open();
  await openMenu();
  try { await d.rotate(1); await d.waitScreen('the menu in landscape', s => s.landscape && s.has(ui('Fayl haqida'))); d.back(); await d.waitScreen('the document in landscape', s => s.landscape && PDF(s) && hasBar(s) && !isMenu(s)); }
  finally { await d.rotate(0); }
  await closed('the document in portrait');
  assert.equal(d.creations('MainActivity'), 1);
});

scenario('the page\'s renderer dies with the menu open: the menu is not left over the next document, which has its bars', async () => {
  await open();
  await openMenu();
  const pid = d.pidof(PKG);
  d.sh(`su 0 pkill -9 -f '[w]ebview:sandboxed_process'`, { allowFail: true });
  await d.waitFor('the app to hear of it', () => notes(/^renderer gone: /).length === 1 || new d.Miss(JSON.stringify(d.appNotes().slice(-6))));
  await closed('the document again, without the menu');
  assert.equal(d.pidof(PKG), pid, 'the same process');
  await openMenu(); d.back();
  await closed('the bars work');
  d.back();
  await homeAgain();
});

scenario('the keys of a keyboard: Ctrl+F opens find, Escape closes it and then the document', async () => {
  if (env.sdk < 31) return;          // `input keycombination` came with Android 12
  await open();
  d.sh('input keycombination CTRL_LEFT F');
  await d.waitScreen('the find bar', field);
  // as with Back, the keyboard on the screen takes the first one, where there is one
  for (let i = 0; i < 2 && field(await d.waitScreen('the document', hasBar)); i++) { d.sh('input keyevent ESCAPE'); await d.sleep(1500); }
  await d.waitScreen('no find bar', s => hasBar(s) && !field(s) && !p.isHome(s));
  d.sh('input keyevent ESCAPE');
  await homeAgain();
});

scenario('whoever hears the screen: the bar, then the document, then the counter; under the home page nothing of them', async () => {
  await open();
  await d.readerOn();
  const s = await d.waitScreen('the document', s => PDF(s) && s.has(ui('Boşqa amallar')) && s.nodes.some(n => n.cls === 'android.webkit.WebView'));
  const at = ok => s.nodes.findIndex(ok), bar = at(n => n.desc === ui('Boşqa amallar') || n.text === ui('Boşqa amallar')), web = at(n => n.cls === 'android.webkit.WebView'), count = at(n => n.text === '1 / 3');
  assert.ok(bar >= 0 && bar < web && web < count, `the order: bar ${bar}, document ${web}, counter ${count}`);
  d.back();
  const h = await homeAgain();
  assert.ok(!h.has(ui('Boşqa amallar')) && !h.has('1 / 3'), 'the bars are hidden with the page');
});

/* The bar at the bottom and the reading buttons. What the document has become is read from the page itself or from what it says of itself in the bar above. */
const DOCX = s => s.has('qidiruv.docx') && s.has({ contains: 'Toshkent shahri hokimligi qarori' });
const lines = n => s => s.has({ contains: ui('{n} qator').replace('{n}', n).replace(/^1 rows$/, '1 row') });
const up = (from, to) => d.sh(`input swipe ${middle().replace(/\d+$/, y => Math.round(y * from))} ${middle().replace(/\d+$/, y => Math.round(y * to))} 300`);
/** What has this label stands wholly above [other]. */
const above = (s, label, other) => s.find(label).bounds[3] <= s.find(other).bounds[1];

scenario('under a text: each button does what it says', async () => {
  const first = await open('data.json', s => s.has('data.json') && lines('10')(s) && s.onScreen(s.find(ui('Nusxa'))));
  assert.equal(all(first, ui('Nusxa')).length, 1, 'the page\'s own button is not there besides');
  await p.tapOn('the bar', ui('Asl'));
  await d.waitScreen('the text as it is in the file', lines('1'));
  await p.tapOn('the bar', ui('Çiroyli'));
  await d.waitScreen('the text as it is meant to be read', lines('10'));
  await p.tapOn('the bar', ui('Nusxa'));
  await d.waitScreen('the answer to the copy', s => s.has(ui('Nusxa olindi')));
  d.back();
  await homeAgain('data.json');
});

scenario('under a workbook: the other sheet comes, its last row is seen above the tabs, and they go with the document', async () => {
  const s = await open('kop-varaq.xlsx', s => s.has('Yanvar 1-qator') && s.onScreen(s.find('Fevral')));
  assert.equal(all(s, 'Fevral').length, 1, 'the page\'s own tabs are not there besides');
  await p.tapOn('the tabs', 'Fevral');
  const t = await d.waitScreen('the second sheet', s => s.has('Fevral 1-qator') && !s.has('Yanvar 1-qator'));
  // whoever hears the screen is told of the rows under the tabs too, so where the sheet ends is seen only at its last row
  assert.ok(above(t, 'Fevral 1-qator', 'Fevral'));
  const end = s => s.onScreen(s.find('Fevral 100-qator')) && above(s, 'Fevral 100-qator', 'Fevral');
  for (let i = 0; i < 15 && !end(await d.waitScreen('the sheet', s => s.has('Fevral'))); i++) up(1, .4);
  await d.waitScreen('the last row above the tabs', end);
  await p.tapOn('the tabs', 'Yanvar');
  await d.waitScreen('the first sheet again', s => s.has('Yanvar 1-qator'));
  d.back();
  const h = await homeAgain('kop-varaq.xlsx');
  assert.ok(!h.has('Fevral'), 'the tabs are hidden with the page');
});

scenario('the reading view: its buttons, the sizes, and a finger beside them that closes them', async () => {
  const s = await open('qidiruv.docx', s => DOCX(s) && s.onScreen(s.find(ui('Öqiş'))) && s.onScreen(s.find(ui('Matn ölçami'))));
  assert.equal(all(s, ui('Öqiş')).length, 1, 'the page\'s own buttons are not there besides');
  const at = ok => s.nodes.findIndex(ok), bar = at(n => (n.desc || n.text) === ui('Boşqa amallar')), web = at(n => n.cls === 'android.webkit.WebView'), read = at(n => n.text === ui('Öqiş'));
  assert.ok(bar >= 0 && bar < web && web < read, `the order in which it is read: bar ${bar}, document ${web}, reading buttons ${read}`);
  const line = s => s.find({ contains: 'Toshkent shahri hokimligi qarori' }).bounds, high = s => line(s)[3] - line(s)[1];
  await p.tapOn('the reading buttons', ui('Matn ölçami'));
  await p.tapOn('the sizes', ui('Kattaroq matn'), s => s.has('100%'));
  const large = await d.waitScreen('a larger text', t => t.has('115%') && high(t) > high(s));
  // the finger is drawn along beside the sizes: a tap there would take the bars away besides
  d.sh(`input swipe ${middle()} ${middle().replace(/\d+$/, y => Math.round(y * .8))} 300`);
  await d.waitScreen('the sizes are closed, the bars are there', t => !t.has('115%') && t.has(ui('Öqiş')) && hasBar(t));
  await p.tapOn('the reading buttons', ui('Matn ölçami'));
  await d.waitScreen('the sizes again', t => t.has('115%'));
  await p.tapOn('the open sizes', ui('Matn ölçami'));
  await d.waitScreen('closed by the button that opened them, and not opened again by it', t => !t.has('115%') && t.has(ui('Öqiş')));
  // back to the beginning, or the heading would be of another height only because an edge cuts it
  d.sh(`input swipe ${middle().replace(/\d+$/, y => Math.round(y * .6))} ${middle()} 300`);
  await d.waitScreen('the heading, whole again', t => DOCX(t) && high(t) === high(large));
  await p.tapOn('the reading buttons', ui('Sahifa'));
  // by how much there is of the text, not by the heading: a WebView before 128 counts CSS zoom in another way, and there the text does not stay where it was
  const much = t => t.nodes.filter(n => /^Band \d+\./.test(n.text) && t.onScreen(n)).length;
  await d.waitScreen('the page as it is printed', t => much(t) > 1.5 * much(large));
  // while somebody types the keyboard leaves little enough of the document
  await openMenu();
  await p.tapOn('the menu', ui('Hujjatdan qidiriş'));
  await d.waitScreen('the find bar without the reading buttons', t => field(t) && !t.has(ui('Öqiş')));
  await p.tapOn('the find bar', ui('Yopiş'));
  await d.waitScreen('the reading buttons again', t => !field(t) && t.onScreen(t.find(ui('Öqiş'))));
});

const EDITOR = () => ui('Word fayli sifatida saqlaş (Ctrl+S)');
/** Back from the editor to what comes after it: once, or twice where the keyboard is there to take the first one. */
async function leaveEditor(what, there) {
  await d.waitScreen('the editor, without anything of the viewer', s => s.has(EDITOR()) && !s.has(ui('Öqiş')) && !hasBar(s));
  await d.sleep(1500);
  if ((await d.waitScreen('the editor', s => s.has(EDITOR()))).keyboard) { d.back(); await d.waitScreen('the editor without the keyboard', s => s.has(EDITOR()) && !s.keyboard); }
  d.back();
  return d.waitScreen(what, there);
}

scenario('into the editor and back to the home page: nothing of the bars is left over either, and the next document has them once', async () => {
  const shown = s => DOCX(s) && hasBar(s) && s.onScreen(s.find(ui('Öqiş')));
  await open('qidiruv.docx', shown);
  await p.tapOn('the button in the native bar', ui('Tahrirlaş'));
  const h = await leaveEditor('the home page', s => p.isHome(s) && s.onScreen(row(s, 'qidiruv.docx')));
  assert.ok(!h.has(ui('Öqiş')) && !hasBar(h), 'the bars are hidden with the page');
  d.tap(h, row(h, 'qidiruv.docx'));
  const s = await d.waitScreen('the document again', shown);
  assert.equal(all(s, ui('Öqiş')).length, 1, 'the reading buttons are there once');
  await p.tapOn('the reading buttons', ui('Matn ölçami'));
  await d.waitScreen('and they work', s => s.has('100%'));
  await p.tapOn('the open sizes', ui('Matn ölçami'));
  await d.waitScreen('the sizes closed', s => shown(s) && !s.has('100%'));
  // once more: neither document was touched, and WebView.goBack() would leave out the second and lead to the editor of the first
  await p.tapOn('the button in the native bar', ui('Tahrirlaş'));
  await leaveEditor('the home page again', s => p.isHome(s) && !hasBar(s));
});

scenario('a file from another app, into the editor from the native menu: Back leads to the file, and then to that app', async () => {
  const shown = s => DOCX(s) && hasBar(s) && !isMenu(s) && !s.has(EDITOR());
  d.sendFromCaller('qidiruv.docx', { persist: true });
  await d.waitScreen('the file from another app', shown);
  await p.tapOn('the page\'s ⋮ button', ui('Boşqa amallar'));
  await p.tapOn('the menu', ui('Bitik muharririda tahrirlaş'), isMenu);
  await leaveEditor('the file again', shown);
  await d.waitResumed(OPEN);
  d.back();
  await d.waitResumed(CALLER);
});

scenario('the Tab key: the bar above, the document, the reading buttons, and round again', async () => {
  await open('qidiruv.docx', s => DOCX(s) && s.onScreen(s.find(ui('Öqiş'))));
  // By where it is: the thing that has the focus often has no name of its own, only the text in it. And the page goes on saying that it has it when a bar has it, so the bars are asked first.
  const within = (n, x1, y1, x2, y2) => n.bounds[0] >= x1 && n.bounds[1] >= y1 && n.bounds[2] <= x2 && n.bounds[3] <= y2;
  const kind = s => {
    const on = s.nodes.filter(n => n.focused && n.cls !== 'android.webkit.WebView'), [, , right, low] = s.find(ui('Boşqa amallar')).bounds, aa = s.find(ui('Matn ölçami')).bounds, h = aa[3] - aa[1];
    if (on.some(n => within(n, 0, 0, right, low))) return 'bar';
    if (on.some(n => within(n, s.find(ui('Öqiş')).bounds[0] - h, aa[1] - h / 4, aa[2] + h / 4, aa[3] + h / 4))) return 'read';
    return s.nodes.some(n => n.focused) ? 'document' : '?';
  };
  const seen = [];
  for (let i = 0; i < 16; i++) { d.sh('input keyevent TAB'); const k = kind(await d.waitScreen('the screen', () => true)); if (seen[seen.length - 1] !== k) seen.push(k); }
  const round = seen.join(' ');
  assert.match(round, /document read bar document|read bar document read|bar document read bar/, 'the order of the keys: ' + round);
  assert.doesNotMatch(round, /bar read|read document|document bar/, 'the order of the keys: ' + round);
});

scenario('a file from another app: the menu, the windows and the questions are native, the bars are the page\'s', async () => {
  const question = ui('Jadvaldagi özgarişlar saqlanmagan.');
  d.sendFromCaller('jadval.csv', { action: 'send' });
  await d.waitScreen('the table', s => s.has('jadval.csv') && s.has('4711') && hasBar(s));
  await d.waitResumed(OPEN);
  assert.deepEqual(notes(/^viewer: native/), [], 'nothing is made before it is wanted');
  await p.tapOn('the page\'s ⋮ button', ui('Boşqa amallar'));
  await d.waitScreen('the menu', isMenu);
  assert.deepEqual(notes(/^viewer: native/), ['viewer: native windows']);
  d.back();
  await p.tapOn('the table, and its button', ui('Tahrirlaş'), s => !isMenu(s));
  await p.tapOn('the table while it is edited', '4711', s => s.has(ui('Tugatiş')));
  await d.waitScreen('the field of the cell', s => s.onScreen(s.find('OK')));
  d.sh('input text 9999');
  await p.tapOn('the new value in the field', 'OK', s => s.has('9999'));
  await d.waitScreen('the changed table', s => s.has('9999') && !s.has('OK') && !s.keyboard);
  d.back();
  await p.tapOn('the question', ui('Bekor qiliş'), s => s.has(question));
  await d.waitScreen('the table is kept', s => s.has('9999') && !s.has(question));
  await d.waitResumed(OPEN);
  d.back();
  await p.tapOn('the question again', ui('Saqlamasdan çiqiş'), s => s.has(question));
  await d.waitResumed(CALLER);
});

scenario('half a formula in a cell: "Tahrirlaş" gives the cell its keyboard back, "Formulasiz davom etiş" leaves', async () => {
  const question = ui('Formula oxirigaça yozilmagan.');
  await open('jadval.csv', s => s.has('jadval.csv') && s.has('4711'));
  await p.tapOn('the button in the native bar', ui('Tahrirlaş'));
  await p.tapOn('the table while it is edited', '4711', s => s.has(ui('Tugatiş')));
  await d.waitScreen('the field of the cell with the keyboard', s => s.onScreen(s.find('OK')) && s.keyboard);
  d.sh("input text '=1+'");
  const ask = async () => { for (let i = 0; i < 2 && !d.screen()?.has(question); i++) { d.back(); await d.sleep(700); } };          // the keyboard takes the first one
  await ask();
  await p.tapOn('the question', ui('Tahrirlaş'), s => s.has(question));
  await d.waitScreen('the cell and its keyboard again', s => s.keyboard && s.has('OK') && !s.has(question));
  d.sh('input text 2');
  await d.waitScreen('it goes on where it was', s => s.has('=1+2'));
});
