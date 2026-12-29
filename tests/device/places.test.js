'use strict';
/* What stands where a document would, and the player: the place that phase 4 gives to native pieces (docs/native-migration.md). Written against the web pieces and Android's
   own video buttons, so that whatever comes instead is held to the same: where Back leads, what goes on after an interruption, what a question answers. How the player's
   buttons are found is in one function. Run: tests/device/run.sh places, on an emulator only. */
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
const PLAYER = PKG + '/.PlayerActivity', AUTOFILL = 'secure autofill_service';
let env, p, ui, autofill;

const row = (s, file) => s.find(new RegExp('^' + file.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '(?![\\w.])'));
const notes = re => d.appNotes().filter(l => re.test(l));
const field = s => s.nodes.find(n => n.pkg === PKG && n.cls === 'android.widget.EditText' && s.onScreen(n));
const hasBar = s => s.onScreen(s.find(ui('Boşqa amallar')));

function scenario(name, fn) {
  test('places: ' + name, { timeout: 240000 }, async t => {
    let log;
    try {
      await d.reset();
      await fn(t);
      log = d.readLog();
      assert.deepEqual(d.problems(log), [], 'crash or ANR in the log');
      d.processIsThere();
      assert.deepEqual(d.appNotes(log).filter(l => /(home|store): failed|viewer: odd/.test(l)), [], 'the native side reported a failure');
      assert.ok(!d.appNotes(log).some(l => /video[.-]|ovoz|jildli|xatlar|hisob\.|parol|stest|buzuq|xato77|content:/.test(l)), 'a name or a password in the app\'s log lines');
    } catch (e) {
      t.diagnostic(`evidence: ${path.relative(ROOT, d.capture('failures/places ' + name, log))}`);
      throw e;
    }
  });
}

/** From the recent list of the native home page, on the screen where every bar is native. It stands in that list once another app has sent it. */
async function open(file, shown) {
  d.sendFromCaller(file, { persist: true });
  await d.waitScreen('the file from another app', shown);
  await p.enter();
  await openAgain(file);
  await d.waitResumed(MAIN);
  return d.waitScreen('the file under the native bars', s => shown(s) && hasBar(s));
}
const homeAgain = file => d.waitScreen('the home page again', s => p.isHome(s) && s.onScreen(row(s, file)));
async function openAgain(file) { const h = await homeAgain(file); d.tap(h, row(h, file)); }

/** Another app's screen is in front: the phone's list of apps, or the one app that would do. Back from there leads to where Bitik was; an app may want more than one.
 *  Stopping that app instead would close Bitik's screen too: Android then finishes everything below in the same task. */
async function elsewhere(from) {
  let { component } = await d.waitResumed(c => !c.startsWith(PKG + '/') && c !== d.launcher() && c !== CALLER);
  for (let i = 0; i < 5 && component !== from; i++) {
    const was = component;
    d.back();
    try { ({ component } = await d.waitResumed(c => c !== was, { timeout: 5000 })); } catch { /* it had something of its own to close */ }
  }
  await d.waitResumed(from);
}

/* ---------------- the player ---------------- */

const onPlayer = () => (d.resumed() || {}).component === PLAYER;
const seconds = t => t.split(':').reduce((sum, n) => sum * 60 + +n, 0);
/** What the buttons say, or null while they are not there, all of them with the length of the video. label: of the button that holds the video or lets it go on. */
function buttons(s) {
  const time = s.find(/^\d+(:\d\d)+\D+\d+(:\d\d)+/), key = s.nodes.find(n => n.pkg === PKG && [ui('Pauza'), ui('Ijro etiş')].includes(n.desc) && s.onScreen(n));
  if (!time || !key) return null;
  const [at, all] = time.text.match(/\d+(:\d\d)+/g).map(seconds);
  return { at, all, label: key.desc, key, s };
}
/** Every button, the slider and the times lie on the screen, beside the hole of the camera. Android's own were as wide as the screen but began beside it: the length was outside.
 *  turn: 1 has the upper edge of the phone, and the camera in it, on the left, 3 on the right.
 *  This needs a phone with such a hole, as CI's is (pixel_6): without one, or when Android words it in another way, it would show nothing, and says so. */
function areWhole(b, turn) {
  const wide = b.s.nodes[0].bounds[2], holes = [...d.sh('dumpsys window displays; dumpsys display').matchAll(/DisplayCutout\{insets=Rect\((\d+), (\d+) - (\d+), (\d+)\)/g)].flatMap(m => m.slice(1).map(Number));
  const hole = Math.max(0, ...holes);
  assert.ok(hole > 0, 'no cutout found: is this emulator a pixel_6, and does dumpsys still say "DisplayCutout{insets=Rect(...)"?');
  const left = turn === 1 ? hole : 0, right = turn === 3 ? hole : 0;
  for (const name of [ui('Orqaga'), ui('10 soniya orqaga'), b.label, ui('10 soniya oldinga'), ui('Ijro joyi'), /^\d+(:\d\d)+\D+\d+(:\d\d)+/]) {
    const n = b.s.find(name);
    assert.ok(n && b.s.onScreen(n) && n.bounds[0] >= left && n.bounds[2] <= wide - right, `${name}: ${n ? n.bounds : 'not there'} on a screen ${wide} wide, the camera takes ${left} and ${right}`);
  }
}
const lookOnce = () => d.look({ windows: true, once: true });
/** The buttons have gone: then the picture is a button that brings them back. */
const isBare = s => s.has(ui('Tugmalarni körsatiş'));
/** Taps the middle of the screen, where the picture is. The largest window is the first. */
const tapPicture = s => { const [x1, y1, x2, y2] = s.nodes[0].bounds; d.sh(`input tap ${(x1 + x2) >> 1} ${(y1 + y2) >> 1}`); };
/** Waits until the buttons say what [ok] wants. They go by themselves after three and a half seconds, and a tap on the picture brings them back: only then, for otherwise it would meet the button in its middle.
 *  from, till: between these two moments (Date.now) lies the one at which the player was where it says. */
function player(what, ok = () => true) {
  let tapped = 0;
  return d.waitFor(what, () => {
    const from = Date.now(), s = lookOnce(), b = s && buttons(s);
    if (b) return ok(b) ? Object.assign(b, { from, till: Date.now() }) : new d.Miss(`${b.at} of ${b.all} s, "${b.label}"`);
    if (s && isBare(s) && Date.now() - tapped > 1500 && onPlayer()) { tapPicture(s); tapped = Date.now(); }
    return new d.Miss(s ? s.toString() : '(no answer)');
  }, { timeout: 45000 });
}
const plays = async what => { const a = await player(what); return player(what + ', and it goes on', b => b.at >= a.at + 2); };
/** So far on that a video which began again could not be taken for one that went on. */
const wellOn = () => player('the video, well on its way', b => b.at >= 10);
async function leavePlayer(to) {
  d.back();
  await d.waitResumed(to);
}
const CARD = file => s => s.has(file) && s.has({ contains: ui('telefon pleyerida oçiladi') }) && s.onScreen(s.find(ui('Ijro etiş')));
/* which of them, the decoder of the phone decides */
const BROKEN = s => [ui('Bu telefon bu videoni ijro eta olmadi. Boşqa ilova oça olişi mumkin.'), ui('Video buzilgan: uni ijro etib bölmaydi.')].some(t => s.has(t)) && s.onScreen(s.find(ui('Boşqa ilovada oçiş')));

before(async () => {
  for (const f of [BITIK_APK, CALLER_APK, READER_APK]) assert.ok(fs.existsSync(f), `missing ${f} (see tests/device/run.sh)`);
  env = await d.prepareDevice({ bitikApk: BITIK_APK, callerApk: CALLER_APK, readerApk: READER_APK });
  p = native.pages(env.locale); ui = p.ui;
  // Android may offer to keep a password that was typed: a sheet of another app over Bitik, whenever that likes
  autofill = d.sh(`settings get ${AUTOFILL}`).trim();
  d.sh(`settings put ${AUTOFILL} null`);
  console.log(`# device: API ${env.sdk}, WebView ${env.webview}, locale ${env.locale}`);
});
after(async () => {
  d.readerOff();
  try { d.obeyRotate(false); await d.rotate(0, { display: false }); if (autofill && autofill !== 'null') d.sh(`settings put ${AUTOFILL} '${autofill}'`); } catch {}
});

scenario('a video from another app: it plays by itself, stands still when it is held, Back leads to its card and from there to that app', async () => {
  d.sendFromCaller('video.mp4');
  await d.waitResumed(PLAYER);
  const b = await plays('the video');
  assert.equal(b.all, 120, 'its length');
  assert.ok(b.s.has('video.mp4'), 'its name is over it');
  const held = await press(b);
  await d.sleep(4000);          // that it does not go on, only the time can tell
  const later = await player('the video still held');
  assert.ok(later.label === held.label && later.at - held.at <= 1, `"${held.label}" at ${held.at} s, "${later.label}" at ${later.at} s`);
  await leavePlayer(OPEN);
  await p.tapOn('the card, and the button on it', ui('Ijro etiş'), CARD('video.mp4'));
  await d.waitResumed(PLAYER);
  await plays('the video, from the card');
  await leavePlayer(OPEN);
  await d.waitScreen('the card again', CARD('video.mp4'));
  d.back();
  await d.waitResumed(CALLER);
});

scenario('a video from the recent list: turning the phone neither stops it nor begins it again; Back leads to its card and then home', async () => {
  d.sendFromCaller('video.mp4', { persist: true });
  await d.waitResumed(PLAYER);
  await player('the video');
  await leavePlayer(OPEN);
  await p.enter();
  await openAgain('video.mp4');
  await d.waitResumed(PLAYER);
  const upright = await wellOn(), made = d.creations('PlayerActivity');
  assert.ok(!upright.s.landscape);
  try {
    d.obeyRotate(true);
    await d.rotate(1);
    let b = await player('the video in landscape', c => c.s.landscape);
    assert.ok(b.at >= upright.at, `at ${b.at} s, before that at ${upright.at} s`);
    assert.equal(b.all, 120); areWhole(b, 1);
    await d.rotate(3);          // the camera is on the other side now
    b = await player('the video in landscape, the other way round', c => c.s.landscape && c.at > b.at);
    assert.equal(b.all, 120); areWhole(b, 3);
    await player('it goes on', c => c.at >= b.at + 2);
  } finally { await d.rotate(0); d.obeyRotate(false); }
  await plays('the video in portrait');
  assert.equal(d.creations('PlayerActivity'), made, 'the same screen');
  await leavePlayer(MAIN);
  await d.waitScreen('the card under the native bars', s => CARD('video.mp4')(s) && hasBar(s));
  d.back();
  await homeAgain('video.mp4');
});

scenario('a video in the background stands still, and goes on where it was', async () => {
  d.sendFromCaller('video.mp4');
  await d.waitResumed(PLAYER);
  const a = await wellOn();
  d.home(); await d.waitResumed(d.launcher());
  const left = Date.now();
  await d.sleep(8000);          // so long that a video which played on would be further than the clock of the screen allows
  const away = Date.now() - left;
  d.launch(CALLER);          // the task that the player is in
  await d.waitResumed(PLAYER);
  const b = await player('the video again'), most = (b.till - a.from - away) / 1000 + 1;
  // it may be two seconds back: before Android 8 it goes to the last whole picture
  assert.ok(b.at >= a.at - 3 && b.at - a.at <= most, `at ${a.at} s before, at ${b.at} s after ${away} ms in the background; ${most.toFixed(1)} s at most could have been seen`);
  await player('it plays by itself', c => c.at >= b.at + 2);
});

scenario('a video in a transport stream (.ts) plays too', async () => {
  d.sendFromCaller('video.ts');
  await d.waitResumed(PLAYER);
  await plays('the video');
});

scenario('a video whose end is missing: the player says so and offers another app; Back leads to the card', async () => {
  d.sendFromCaller('video-kesik.mp4');
  await d.waitResumed(PLAYER);
  await p.tapOn('the message of the player', ui('Boşqa ilovada oçiş'), BROKEN);
  await elsewhere(PLAYER);
  await d.waitScreen('the message again', BROKEN);
  d.back();
  await d.waitResumed(OPEN);
  await d.waitScreen('the card', CARD('video-kesik.mp4'));
  d.back();
  await d.waitResumed(CALLER);
});

/** Presses the button that holds the video or lets it go on, until it says something else than [b] did. */
async function press(b) {
  let pressed = 0;
  return player(`the button after "${b.label}"`, a => {
    if (a.label !== b.label) return true;
    if (Date.now() - pressed > 3000) { d.tap(a.s, a.key); pressed = Date.now(); }          // the buttons may just have gone
    return false;
  });
}
const gone = () => d.waitFor('the picture without the buttons', () => { const s = lookOnce(); return s && isBare(s) && !buttons(s) || new d.Miss(String(s)); }, { timeout: 15000 });

scenario('a tap on the picture puts the buttons away and brings them back, also while it is held; by themselves they go only while it plays', async () => {
  d.sendFromCaller('video.mp4');
  await d.waitResumed(PLAYER);
  const b = await player('the video');
  await gone();          // nobody has touched it
  const held = await press(b);
  await d.sleep(6000);
  const s = await d.waitFor('an answer', lookOnce);
  assert.ok(buttons(s), 'held, they stay');
  const [x1, y1, x2, y2] = s.nodes[0].bounds, beside = `input tap ${(x1 + x2) >> 1} ${y1 + ((y2 - y1) >> 2)}`;          // not on a button
  d.sh(beside); await gone();
  await d.sleep(5000); await gone();
  d.sh(beside);
  const again = await d.waitFor('the buttons again', () => { const s = lookOnce(); return s && buttons(s); });
  assert.ok(again.label === held.label && Math.abs(again.at - held.at) <= 1, `"${held.label}" at ${held.at} s, "${again.label}" at ${again.at} s`);
});

scenario('a screen reader takes the slider a step on and back; the keys of a keyboard and the button of the headphones do what the buttons do', async () => {
  d.sendFromCaller('video.mp4');
  await d.waitResumed(PLAYER);
  const on = await wellOn(), held = await press(on);
  await d.step(ui('Ijro joyi'));          // a twentieth of two minutes
  const forth = await player('the video a step on', b => b.at !== held.at);
  assert.ok(Math.abs(forth.at - held.at - 6) <= 1, `from ${held.at} s to ${forth.at} s`);
  await d.step(ui('Ijro joyi'), true);
  await player('the video a step back', b => Math.abs(b.at - held.at) <= 1);
  d.sh('input keyevent KEYCODE_DPAD_RIGHT');
  await player('ten seconds on', b => Math.abs(b.at - held.at - 10) <= 1);
  d.sh('input keyevent KEYCODE_SPACE');
  await player('the video, after Space', b => b.label === on.label);
  d.sh('input keyevent KEYCODE_HEADSETHOOK');
  await player('the video held by the headphones', b => b.label === held.label);
  // a finger has been on the screen: then hardly anything can have the focus, and the key must arrive all the same
  await press(await press(held));
  d.sh('input keyevent KEYCODE_MEDIA_PLAY_PAUSE');
  await player('the video goes on by the headphones', b => b.label === on.label);
  assert.equal(d.resumed().component, PLAYER);
});

scenario('another app takes the sound: for a while, and the video waits for it; for good, and it does not go on by itself', async () => {
  d.sendFromCaller('video-ovoz.mp4');
  await d.waitResumed(PLAYER);
  const on = await plays('the video with a sound');
  try {
    await d.sound('while');
    const away = await player('the video, waiting', b => b.label !== on.label);
    await d.sleep(3000);
    const still = await player('the video, still waiting');
    assert.ok(still.label === away.label && still.at - away.at <= 1, `"${away.label}" at ${away.at} s, "${still.label}" at ${still.at} s`);
    await d.sound(null);
    await player('it goes on by itself', b => b.label === on.label && b.at >= still.at + 1);
    await d.sound('word');
    await d.sleep(1500);
    assert.equal((await player('the video under a word of another app')).label, on.label);
    await d.sound(null);
    await d.sound('good');
    const lost = await player('the video without the sound', b => b.label !== on.label);
    await d.sound(null);
    await d.sleep(3000);
    assert.equal((await player('the video, held')).label, lost.label);
    assert.equal((await press(lost)).label, on.label);
  } finally { await d.sound(null); }
});

scenario('Android stops the app behind the player: the video goes on where it was, and one Back leads to its card', async () => {
  d.sendFromCaller('video.mp4');
  await d.waitResumed(PLAYER);
  const a = await wellOn();
  await d.killInBackground(PKG, { via: 'settings' });
  d.launch(CALLER);          // the task that the player is in
  await d.waitResumed(PLAYER);
  const b = await player('the video again');
  assert.ok(b.at >= a.at - 3, `at ${a.at} s before, at ${b.at} s after`);
  await leavePlayer(OPEN);
  await d.waitScreen('the card', CARD('video.mp4'));
  await d.sleep(2000);
  assert.equal(d.resumed().component, OPEN, 'the card does not lead into the player again');
  d.back();
  await d.waitResumed(CALLER);
});

/* A sound stays in the page today. Whether it can be heard nobody can say here: the emulator has no sound. The picture is stored on its side (EXIF), 1200 × 900. */
scenario('a sound is opened with its length, a picture stored on its side stands upright', async () => {
  d.sendFromCaller('ovoz.wav');
  await d.waitScreen('the sound', s => s.has('ovoz.wav') && s.has({ contains: '0:05' }));
  await d.waitResumed(OPEN);
  d.back();
  await d.waitResumed(CALLER);
  d.sendFromCaller('foto-kichik.jpg');
  await d.waitScreen('the picture', s => s.has('foto-kichik.jpg') && s.has({ contains: '900 × 1200' }));
  d.back();
  await d.waitResumed(CALLER);
});

/* ---------------- an archive ---------------- */

/* A row says its type, its name and its size in one breath; what is looked for stands in no other name. */
const names = (s, there, away) => there.every(n => s.has({ contains: n })) && !away.some(n => s.has({ contains: n }));
const TOP = s => s.has('jildli.zip') && names(s, ['xatlar', 'hisob.txt'], ['belgi.bin', 'xat.txt']);
const FOLDER = s => s.has('jildli.zip') && names(s, ['xatlar', 'belgi.bin', 'xat.txt'], ['hisob.txt']);
const LETTER = s => s.has('xat.txt') && s.has({ contains: 'Jild ichidagi xat' });
async function openLetter() {
  await open('jildli.zip', TOP);
  await p.tapOn('the list', { contains: 'xatlar' }, TOP);
  await p.tapOn('the folder', { contains: 'xat.txt' }, FOLDER);
  return d.waitScreen('the file in the folder', s => LETTER(s) && hasBar(s));
}
/** Back, step by step, from the open file to the home page. */
async function upFromLetter() {
  d.back(); await d.waitScreen('the folder again', FOLDER);
  d.back(); await d.waitScreen('the list again', TOP);
  d.back(); await homeAgain('jildli.zip');
}

scenario('an archive: the list, a folder, a file; the path above and Back lead up again; what cannot be shown can be saved', async () => {
  await openLetter();
  d.back();
  await p.tapOn('the folder again', { contains: 'belgi.bin' }, FOLDER);
  const s = await d.waitScreen('the card of what cannot be shown', s => s.has({ contains: ui('Bu turdagi faylni içida körsatib bölmaydi.') }) && s.onScreen(s.find(ui('Qurilmaga saqlaş'))));
  assert.ok(!s.has(ui('Boşqa ilovada oçiş')), 'a file that is only in the archive cannot be handed to another app');
  d.back();
  const f = await d.waitScreen('the folder once more', FOLDER);
  d.tap(f, f.nodes.filter(n => n.pkg === PKG && (n.text || n.desc).trim() === 'jildli.zip' && f.onScreen(n)).pop());          // the first is the title
  await d.waitScreen('the list, by the path above it', TOP);
  await p.tapOn('the list', { contains: 'xatlar' }, TOP);
  await p.tapOn('the folder', { contains: 'xat.txt' }, FOLDER);
  await d.waitScreen('the file', LETTER);
  await upFromLetter();
  assert.equal(d.creations('MainActivity'), 1);
});

scenario('Android stops the app inside an archive: the file is there again, and Back leads up as before', async () => {
  await openLetter();
  d.home(); await d.waitResumed(d.launcher());
  await d.killInBackground(PKG, { via: 'settings' });          // the archive came from the caller, whose task has a screen of Bitik's on top
  d.launch(MAIN);
  await d.waitScreen('the file in the folder, restored', LETTER);
  assert.equal(notes(/^restore: "opened"$/).length, 1, JSON.stringify(d.appNotes()));
  await upFromLetter();
});

/* ---------------- a password ---------------- */

const ASKS = title => s => s.has(ui(title)) && field(s);
const WRONG = title => s => ASKS(title)(s) && s.has(ui('Parol notöğri. Qayta kiriting.'));
async function answer(asked, password) {
  const s = await d.waitScreen('the question for the password', asked);
  d.tap(s, field(s));
  await d.waitScreen('the keyboard', s => asked(s) && s.keyboard);
  d.sh('input text ' + password);
  await p.tapOn('the question and its button', ui('Oçiş'), asked);
}

scenario('a PDF with a password: Back leaves the question; a wrong one is said to be wrong, the right one opens it', async () => {
  const title = 'PDF parol bilan himoyalangan', asks = ASKS(title), n = ui('{n} sahifa').replace('{n}', 1).replace(/^1 pages$/, '1 page');
  await open('parol.pdf', asks);
  await d.sleep(1500);          // the field asks for the keyboard by itself: whether that comes is up to the WebView, and then it takes the first Back
  if ((await d.waitScreen('the question', asks)).keyboard) { d.back(); await d.waitScreen('the question without the keyboard', s => asks(s) && !s.keyboard); }
  d.back();
  await openAgain('parol.pdf');
  await answer(asks, 'xato77');
  await answer(WRONG(title), '1234');
  await d.waitScreen('the PDF', s => s.has('parol.pdf') && s.has({ contains: n }) && !field(s) && !s.keyboard);
  d.back();
  await homeAgain('parol.pdf');
});

scenario('an archive with a password: a wrong one is said to be wrong, the right one opens the list and every file in it', async () => {
  const title = 'Arxiv parol bilan himoyalangan', list = s => !field(s) && !s.keyboard && names(s, ['stest1.txt', 'stest2.txt'], []);
  await open('rar5-psw.rar', ASKS(title));
  await answer(ASKS(title), 'xato77');
  await answer(WRONG(title), 'password');
  await p.tapOn('the list', { contains: 'stest1.txt' }, list);
  await d.waitScreen('a file of the archive', s => s.has('stest1.txt') && s.has(/^000/));
  d.back();
  await p.tapOn('the list again, without a question', { contains: 'stest2.txt' }, list);
  await d.waitScreen('the other file', s => s.has('stest2.txt') && s.has(/^000/));
  d.back(); await d.waitScreen('the list once more', list);
  d.back(); await homeAgain('rar5-psw.rar');
});

/* ---------------- the card of a file that does not open ---------------- */

scenario('a broken file: its card says so and has two buttons, another app and sharing; Back leads home', async () => {
  const card = s => s.has('buzuq.docx') && s.has({ contains: ui('Bu faylni oçişda xato böldi. Fayl buzilgan yoki format qöllab-quvvatlanmaydi.') }) && s.onScreen(s.find(ui('Ulaşiş')));
  await open('buzuq.docx', card);
  for (const button of [ui('Boşqa ilovada oçiş'), ui('Ulaşiş')]) {
    await p.tapOn('the card', button, card);
    await elsewhere(MAIN);
  }
  await d.waitScreen('the card once more', card);
  d.back();
  await homeAgain('buzuq.docx');
});
