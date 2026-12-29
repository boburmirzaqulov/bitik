'use strict';
/* Drives an Android device or emulator from the host with adb only: no instrumentation APK.
   The screen is read through tests/device/reader, an accessibility service that stays connected, or where there is none (API 24) through
   `uiautomator dump`; both include the WebView's accessibility tree
   (page text, button labels); the activity stack through `dumpsys activity`. Every wait polls with a deadline. */
const { spawnSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const PKG = 'uz.bitik.muharrir';
const MAIN = PKG + '/.MainActivity';
const OPEN = PKG + '/.OpenActivity';
const CALLER_PKG = 'uz.bitik.devtest';
const CALLER = CALLER_PKG + '/.Caller';
const READER_PKG = CALLER_PKG + '.reader';
const ROOT = path.resolve(__dirname, '..', '..', '..');
const OUT = path.resolve(__dirname, '..', 'out');

const sleep = ms => new Promise(r => setTimeout(r, ms));

/** The line to the emulator is down: it is offline, or gone from the list for a moment. The computer says so itself, before anything has reached the phone. */
const LOST = /^(adb|error): (device offline|device '[^']*' not found|no devices\/emulators found)\s*$/m;
function adb(args, { timeout = 60000, allowFail = false, binary = false } = {}) {
  const run = () => spawnSync('adb', args, { encoding: binary ? 'buffer' : 'utf8', timeout, maxBuffer: 256 << 20 });
  let r = run();
  // A busy emulator drops the line for a moment now and then. adb says so before it has run anything, so the same command can follow once the line is back.
  if (!r.error && r.status !== 0 && LOST.test(String(r.stderr))) {
    console.log(`# adb: the emulator was away for a moment (${args[0]})`);
    spawnSync('adb', ['wait-for-device'], { timeout: 60000 });
    r = run();
  }
  if (r.error) throw new Error(`adb ${args.join(' ')}: ${r.error.message}`);
  if (r.status !== 0 && !allowFail) throw new Error(`adb ${args.join(' ')} exited ${r.status}: ${String(r.stderr || r.stdout).trim()}`);
  return binary ? r.stdout : String(r.stdout).replace(/\r\n/g, '\n');
}
const sh = (cmd, opts) => adb(['shell', cmd], opts);
/** What a question to the phone brings, for questions whose empty answer means something ("no such process", "no such line"). An answer that never came looks the same,
 *  and on CI's machines some do not come: a process was "gone" that was there, a line "missing" that stood in the log since seconds. whole says whether all of it has
 *  arrived; if not it is asked again, a question changes nothing, and in the end it is a failure of the line and not of the app. */
function ask(args, whole, opts) {
  for (let i = 1; ; i++) {
    const r = spawnSync('adb', args, { encoding: 'utf8', timeout: 60000, maxBuffer: 256 << 20, ...opts }), out = String(r.stdout || '').replace(/\r\n/g, '\n');
    if (!r.error && whole(out, r.status)) return out;
    const how = `${args.slice(0, 2).join(' ').slice(0, 60)}: status ${r.status}, ${out.length} letters, ${String(r.error ? r.error.message : r.stderr).trim().slice(0, 200) || 'nothing said'}`;
    if (i === 5) throw new Error(`adb has no answer, five times: ${how}`);
    console.log(`# adb: an answer did not arrive (${how})`);
    spawnSync('adb', ['wait-for-device'], { timeout: 60000 }); spawnSync('sleep', ['0.5']);
  }
}
const END = '-- all of it --';
/** The same for a command in the phone's shell, also one that fails: the last line proves that everything before it is there. */
const shAsk = cmd => ask(['shell', `${cmd}; echo; echo '${END}'`], out => out.trimEnd().endsWith(END)).trimEnd().slice(0, -END.length).trimEnd();

/** Installs an APK, over the one that is there. On CI's machines this takes 2 to 5 seconds, and once it had no end at all: adb hung until its limit and every scenario of
 *  the run failed, before the app had been started. Installing over is the same twice, so an install that does not end, or finds the emulator offline, is begun again,
 *  three times at most. What Android refuses (INSTALL_FAILED_...) is an answer, and fails at once. */
function install(apk, { limit = 60000, wait = 30000 } = {}) {
  for (let i = 1; ; i++) {
    const r = spawnSync('adb', ['install', '-r', apk], { encoding: 'utf8', timeout: limit, maxBuffer: 64 << 20 }), said = String(r.stderr || r.stdout || '').trim();
    if (!r.error && r.status === 0) return;
    const hung = !!r.error && r.error.code === 'ETIMEDOUT', lost = hung || (!r.error && LOST.test(said));
    const how = hung ? `no end within ${limit / 1000} s` : r.error ? r.error.message : `exited ${r.status}: ${said}`;
    if (!lost || i === 3) throw new Error(`adb install -r ${path.basename(apk)}: ${how}${lost ? ', three times' : ''}`);
    console.log(`# adb: an install did not arrive (${path.basename(apk)}: ${how}), once more`);
    spawnSync('adb', ['wait-for-device'], { timeout: wait });
    // "device" is what adb last knew of the emulator. A line on which nothing comes back any more has to be made anew.
    const line = spawnSync('adb', ['shell', 'echo there'], { encoding: 'utf8', timeout: wait / 3 });
    if (!/^there/m.test(String(line.stdout))) { console.log('# adb: the line is dead, it is made anew'); spawnSync('adb', ['reconnect'], { timeout: wait / 3 }); spawnSync('sleep', ['1']); spawnSync('adb', ['wait-for-device'], { timeout: wait }); }
  }
}

/** Polls fn until it returns something truthy; on timeout the error says what was awaited and what was last seen. */
async function waitFor(what, fn, { timeout = 30000, interval = 400, show = v => String(v) } = {}) {
  const end = Date.now() + timeout;
  let last;
  for (;;) {
    last = await fn();
    if (last && !(last instanceof Miss)) return last;
    if (Date.now() > end) throw new Error(`timed out after ${timeout / 1000}s waiting for ${what}\n  last seen: ${last instanceof Miss ? last.seen : show(last)}`);
    await sleep(interval);
  }
}
/** A falsy poll result that still carries what was seen, for the timeout message. */
class Miss { constructor(seen) { this.seen = seen; } }

/* ---------------- screen ---------------- */

const ENT = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'" };
const unxml = s => s.replace(/&(#x[0-9a-f]+|#\d+|\w+);/gi, (m, e) => e[0] === '#' ? String.fromCodePoint(e[1] === 'x' || e[1] === 'X' ? parseInt(e.slice(2), 16) : +e.slice(1)) : (ENT[e] ?? m));

class Screen {
  constructor(xml) {
    this.xml = xml;
    this.nodes = [];
    this.focus = unxml((xml.match(/<hierarchy focus="([^"]*)"/) || [])[1] || '');          // what the reader stands on
    /** The phone's keyboard is there, also while it goes: it takes the Back key until it has gone. */
    this.keyboard = /<hierarchy [^>]*keyboard="true"/.test(xml);
    for (const m of xml.matchAll(/<node\b([^>]*?)\/?>/g)) {
      const a = {};
      for (const [, k, v] of m[1].matchAll(/([\w-]+)="([^"]*)"/g)) a[k] = unxml(v);
      const b = (a.bounds || '').match(/\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]/);
      this.nodes.push({ text: a.text || '', desc: a['content-desc'] || '', id: a['resource-id'] || '', cls: a.class || '', pkg: a.package || '', focused: a.focused === 'true',          // the keys are there
        bounds: b ? b.slice(1).map(Number) : [0, 0, 0, 0] });
    }
    const r = this.nodes[0] ? this.nodes[0].bounds : [0, 0, 0, 0];
    this.landscape = r[2] - r[0] > r[3] - r[1];
  }
  /** Visible labels: a WebView exposes element text and aria-labels as `text` (sometimes `content-desc`). */
  labels(pkg) { return this.nodes.filter(n => !pkg || n.pkg === pkg).map(n => (n.text || n.desc).trim()).filter(Boolean); }
  /** m: exact string, RegExp, or { contains: string }. Nodes with empty bounds (scrolled far away) count too. */
  find(m, pkg = PKG) {
    const ok = typeof m === 'string' ? l => l === m : m instanceof RegExp ? l => m.test(l) : l => l.includes(m.contains);
    return this.nodes.find(n => (!pkg || n.pkg === pkg) && ok((n.text || n.desc).trim())) || null;
  }
  has(m, pkg) { return !!this.find(m, pkg); }
  /** Laid out inside the window (not scrolled away, not caught mid-layout), so a tap lands on it. */
  onScreen(n) {
    const [x1, y1, x2, y2] = n ? n.bounds : [0, 0, 0, 0], r = this.nodes[0].bounds;
    return x2 > x1 && y2 > y1 && x1 >= r[0] && y1 >= r[1] && x2 <= r[2] && y2 <= r[3];
  }
  byId(id) { return this.nodes.find(n => n.id === id) || null; }
  toString() { const l = this.labels(); return l.length ? l.slice(0, 40).map(x => JSON.stringify(x.length > 60 ? x.slice(0, 60) + '…' : x)).join(' ') : '(no labelled nodes; packages: ' + [...new Set(this.nodes.map(n => n.pkg))].join(',') + ')'; }
}

/** Case-insensitive whole-label match: CSS text-transform (section titles in capitals) reaches accessibility as shown. */
const ci = str => new RegExp('^' + str.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '$', 'iu');

/** One accessibility snapshot of the screen, or null while the UI is not idle enough to dump. */
let listens = false;          // the reader is on; uiautomator must not run then, Android disconnects the services for it
function screen() {
  if (listens) return look();
  try {
    const msg = sh('uiautomator dump /sdcard/bitik-ui.xml', { allowFail: true, timeout: 30000 });
    if (!/dumped to/i.test(msg)) return null;                 // e.g. "could not get idle state": try again
    const xml = adb(['exec-out', 'cat', '/sdcard/bitik-ui.xml'], { allowFail: true });
    return xml.includes('<hierarchy') ? new Screen(xml) : null;
  } catch {
    return null;                                              // a hung dump timed out: the caller's deadline decides
  }
}

/** What the reader answers, once it answers the same twice, 0.3 s apart: a sheet that is still sliding in, or grows by an answer that comes later, would be tapped beside the mark. That is
 *  longer than any movement of the app's, for a page tells the reader at once where a thing will be, not where it is. kept: from its memory, as TalkBack; stand: it goes there first; windows: all that the
 *  app has on the screen (Reader.java). once: the first answer will do, for a screen where a clock runs and that is never the same twice. */
function look({ kept = false, stand = '', windows = false, once = false } = {}) {
  const how = (kept ? ' --ez kept true' : '') + (windows ? ' --ez windows true' : '') + (stand ? ` --es stand '${stand.replace(/'/g, `'\\''`)}'` : '');
  let last = null;
  for (let i = 0; i < 6; i++) {
    const m = sh((i ? 'sleep 0.3; ' : '') + 'am broadcast -f 0x10000000 -a uz.bitik.devtest.LOOK' + how, { allowFail: true, timeout: 30000 }).match(/data="(<hierarchy[\s\S]*<\/hierarchy>)"/), xml = m && m[1];
    if (xml && (once || xml === last)) { last = xml; break; }
    last = xml;
  }
  return last && new Screen(last);
}
/** What the reader answers to something that it is to do: a single word at the end tells whether it was done. */
async function readerDoes(what, how, done) {
  await waitFor(what, () => { const out = sh(`am broadcast -f 0x10000000 ${how}`, { allowFail: true, timeout: 30000 }), said = (out.match(/data="([^"]*)"/) || [])[1]; return said === done || new Miss(said || out.slice(0, 200)); }, { timeout: 15000, interval: 500 });
}
/** One step of TalkBack on the slider of this name, on or back. Taken once: what is not there yet refuses it. */
const step = (name, back = false) => readerDoes(`a step on "${name}"`, `-a uz.bitik.devtest.LOOK --es step '${name.replace(/'/g, `'\\''`)}' --ez back ${back}`, 'stepped true');
/** Another app takes the phone's sound: for 'good', for a 'while', for a 'word'; null gives it back. */
const sound = how => readerDoes('another app to have the sound', `-a uz.bitik.devtest.SOUND --ei gain ${how ? { good: 1, while: 2, word: 3 }[how] : 0}`, 'sound 1');
const readerLog = () => sh('logcat -d -v raw -s BitikReader:I', { allowFail: true }).split('\n');
/** Once after it was installed: until then Android takes it for a stopped app, whose services it does not bind. */
const startReader = () => sh(`am start -W -n ${READER_PKG}/android.app.Activity; input keyevent KEYCODE_HOME`);
/** Turns the reader on (it must be installed) or off: a phone where TalkBack is on, or not. */
async function readerOn() {
  readerOff();
  const had = readerLog().filter(l => l === 'listens').length, name = READER_PKG + '/.Reader';
  await waitFor('the reader to listen', () => {
    if (readerLog().filter(l => l === 'listens').length > had) return true;
    // just after the installation Android may put its own list back, without the reader: then once more
    if (!sh('settings get secure enabled_accessibility_services', { allowFail: true }).includes(READER_PKG)) sh(`settings put secure enabled_accessibility_services ${name}; settings put secure accessibility_enabled 1`);
    return new Miss(sh(`dumpsys package ${READER_PKG} | grep -o 'stopped=[a-z]*'; settings get secure enabled_accessibility_services; dumpsys accessibility | grep -E '(Bound|Enabled|Crashed) services'`, { allowFail: true }));
  }, { interval: 1000 });
  listens = true;
}
function readerOff() { listens = false; sh('settings put secure accessibility_enabled 0; settings delete secure enabled_accessibility_services', { allowFail: true }); }
/** What web pages have said by themselves since the log was cleared: the types of the events. */
const webSaid = () => readerLog().filter(l => l.startsWith('web ')).map(l => l.slice(4));

/** Waits until pred(screen) holds; returns that screen. */
function waitScreen(what, pred, opts = {}) {
  return waitFor(what, () => { const s = screen(); return s && pred(s) ? s : new Miss(s ? s.toString() : '(no dump)'); }, { timeout: 30000, interval: 300, ...opts });
}

/** Taps the middle of a node found in a dump (positions come from the dump, never from fixed coordinates). */
function tap(scr, node) {
  if (!scr.onScreen(node)) throw new Error('cannot tap a node outside the window: ' + JSON.stringify(node));
  const [x1, y1, x2, y2] = node.bounds;
  sh(`input tap ${(x1 + x2) >> 1} ${(y1 + y2) >> 1}`);
}

/* ---------------- activities and processes ---------------- */

/** Component and task of the activity the user sees, e.g. { component: 'uz.bitik.muharrir/.MainActivity', task: 12 }. */
function resumed() {
  const dump = sh('dumpsys activity activities');
  // Android 10 and later name it topResumedActivity; before that (the oldest Android the app runs on is 7) mFocusedActivity
  const m = dump.match(/topResumedActivity=ActivityRecord\{\w+ u\d+ (\S+) t(\d+)/) || dump.match(/mFocusedActivity: ActivityRecord\{\w+ u\d+ (\S+) t(\d+)/);
  return m ? { component: m[1], task: +m[2] } : null;
}
function waitResumed(component, opts) {
  const ok = typeof component === 'function' ? component : c => c === component;
  return waitFor(`resumed activity ${typeof component === 'function' ? '(condition)' : component}`, () => { const r = resumed(); return r && ok(r.component) ? r : new Miss(JSON.stringify(r)); }, { timeout: 20000, ...opts });
}
/** Live (not finishing) activity records of a package, from the activity manager's task list. Only the tasks'
 *  own history lines count: the dump also names records that are long gone (e.g. in the display's rotation history). */
function activities(pkg = PKG) {
  const seen = new Map();
  for (const m of sh('dumpsys activity activities').matchAll(/\* Hist\s+#\d+: ActivityRecord\{(\w+) u\d+ ([\w.]+\/[\w.$]+) t(\d+)( f)?\}/g)) {
    if (m[2].startsWith(pkg + '/') && !m[4]) seen.set(m[1], { component: m[2], task: +m[3] });
  }
  return [...seen.values()];
}
/* Old systems have no pidof, and their `ps` lists every process (the new one needs -A): the name is the last column. */
let hasPidof = null;
function pidof(pkg) {
  if (hasPidof === null) hasPidof = /^\/system\/bin\/pidof$/m.test(shAsk('ls /system/bin/pidof'));
  if (hasPidof) return shAsk(`pidof ${pkg}`).trim();
  let rows = shAsk('ps -A').split('\n');
  if (rows.length < 5) rows = shAsk('ps').split('\n');
  return rows.map(l => l.trim().split(/\s+/)).filter(c => c[c.length - 1] === pkg).map(c => c[1]).join(' ');
}
/** The end of a scenario: the app's process must still be there. If not, the log is read anew: what ended the process stands there. */
function processIsThere(pkg = PKG) {
  if (pidof(pkg)) return;
  const name = pkg.replace(/\./g, '\\.'), end = readLog().split('\n').filter(l => new RegExp(`(am_proc_died|am_kill|am_crash).*[,: ]${name}\\b|Process ${name} .*has died|Killing \\d+:${name}\\b|>>> ${name} <<<|Fatal signal`).test(l));
  throw new Error(`Bitik's process is gone at the end of the scenario\n  the log: ${end.slice(-8).join('\n           ') || '(says nothing of its end)'}`);
}

const home = () => sh('input keyevent KEYCODE_HOME');
/** Back at a person's pace, when nothing on the screen moves any more. In CI, with a Back a few hundredths of a second behind it on a busy machine, a tap on the row of a menu was lost.
 *  Probably Back overtook it, because a tap goes through the page's queue of touches first; a later run did not show it. Whoever wants to be quick sends the key itself. */
const back = () => { if (listens) look(); sh((listens ? '' : 'sleep 0.4; ') + 'input keyevent KEYCODE_BACK'); };
/** Starts an app exactly as the launcher icon does (brings its task to the front if it exists). */
const launchCmd = component => `am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n ${component}`;
const launch = component => sh(launchCmd(component));
const forceStop = pkg => sh(`am force-stop ${pkg}`);
/** What the system does to an app in the background under memory pressure: the process dies, its tasks and
 *  their saved state stay. `am kill` only takes a process the system already ranks as background, which an app
 *  left a moment ago may not be yet: another app is brought up and left first, and the kill is repeated until
 *  it takes. Returns once the process is gone. */
/** Lines the app wrote to the log under its own tag (Log.i("Bitik", ...)): no file names in them. */
const appNotes = (log = readLog()) => log.split('\n').filter(l => /\bI Bitik\s*: /.test(l)).map(l => l.replace(/^.*?\bI Bitik\s*: /, ''));
async function killInBackground(pkg, { via = 'caller' } = {}) {
  const pid = pidof(pkg);
  if (via === 'settings') {          // when the app's screen sits in the caller's task, the caller would bring it back
    sh('am start -W -a android.settings.SETTINGS');
    await waitResumed(c => c.startsWith('com.android.settings/'));
  } else {
    launch(CALLER);
    await waitResumed(CALLER);
  }
  home();
  await waitResumed(launcher());
  await waitFor(`${pkg} to be killed in the background`, () => {
    sh(`am kill ${pkg}`);
    const now = pidof(pkg);
    return (now === '' || now !== pid) || new Miss(sh('dumpsys activity processes', { allowFail: true }).split('\n').filter(l => l.includes(pkg)).slice(0, 4).join(' | '));
  }, { timeout: 30000, interval: 1000 });
}

let homeComponent = null;
const launcher = () => homeComponent;

/** Rotation 0 = portrait, 1 = landscape (90°), auto-rotate off. `display` also waits for the screen to turn,
 *  which happens only while an app that follows the user rotation is in front (the launcher stays portrait). */
async function rotate(r, { display = true } = {}) {
  sh(`wm user-rotation lock ${r}`, { allowFail: true });                 // Android 12+
  sh(`settings put system accelerometer_rotation 0; settings put system user_rotation ${r}`);
  const want = `ROTATION_${r * 90}`;
  await waitFor(`rotation ${r * 90}°`, () => {
    const w = sh('dumpsys window displays'), u = w.match(/mUserRotation=(\w+)/), c = w.match(/mCurrentRotation=(\w+)/);
    const ok = (!u || u[1] === want || u[1] === String(r)) && (!display || (c && c[1] === want));
    return ok || new Miss(`${u ? u[0] : '(no mUserRotation)'} ${c ? c[0] : '(no mCurrentRotation)'}`);
  }, { timeout: 10000 });
}

/** Turns the screen for whoever follows the sensor alone, as the video player does (fullSensor): the emulator lies still, and rotate() is not asked there. While it is on, rotate() is all that counts. */
const obeyRotate = on => sh(`wm fixed-to-user-rotation ${on ? 'enabled' : 'default'}`);

/** The phone's font size (Settings › Display › Font size), as a factor. The system tells the running screens by itself, a
 *  moment later. A phone on which it was never touched has no value at all: that is 1. */
const fontScale = () => parseFloat(sh('settings get system font_scale', { allowFail: true })) || 1;
async function setFontScale(v) {
  sh(`settings put system font_scale ${v}`);
  await waitFor(`the font size setting ${v}`, () => fontScale() === v || new Miss(String(fontScale())), { timeout: 10000 });
}

/** Device pixels in one CSS px (= one dp) of the screen: 2.625 at 420 dpi. The accessibility tree gives its boxes in whole CSS px. */
function density() {
  const out = sh('wm density', { allowFail: true }), m = out.match(/Override density: (\d+)/) || out.match(/Physical density: (\d+)/);
  if (!m) throw new Error('cannot read the display density from "wm density": ' + JSON.stringify(out.trim()));
  return +m[1] / 160;
}

/* ---------------- handing files to the app ---------------- */

/** The test caller app (tests/device/caller) sends a bundled sample to Bitik with a read grant, from its own task.
 *  It is started with the launcher's intent (extras aside), so its launcher icon later resumes this same task.
 *  over: the caller lives on, and the screen of Bitik that is over it gets this file too, as a new intent. For that a second screen of the caller comes up in the
 *  same task (without the launcher's category it is not the same intent, which would only bring the task to the front) and is closed by Android as it sends. */
function sendFromCaller(file, { action = 'view', source = 'files', persist = false, long = 0, over = false } = {}) {
  if (over) return sh(`am start -a android.intent.action.MAIN -n ${CALLER} --es file ${file} --es action ${action} --es source ${source} --ez over true`);
  forceStop(CALLER_PKG);
  return sh(`am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${CALLER} --es file ${file} --es action ${action} --es source ${source} --ez persist ${persist}${long ? ' --ei long ' + long : ''}`);
}

/** Puts a sample into Download/ and returns its MediaStore URI (what a file manager hands over). */
async function mediaUri(file) {
  adb(['push', path.join(ROOT, 'tests', '.samples', file), '/sdcard/Download/' + file]);
  const id = await waitFor(`MediaStore row for ${file}`, () => {
    const m = sh(`content query --uri content://media/external/file --projection _id --where "_display_name='${file}'"`, { allowFail: true }).match(/_id=(\d+)/);
    return m && m[1];
  }, { timeout: 15000 });
  return `content://media/external/file/${id}`;
}
/** Opens a URI in Bitik from the shell, like "Open with" from a file manager; the shell grants the read permission. */
const viewCmd = (uri, mime) => `am start -W -a android.intent.action.VIEW -d '${uri}' -t ${mime} -n ${OPEN} --grant-read-uri-permission`;
const viewFromShell = (uri, mime) => sh(viewCmd(uri, mime));

/** Starts Bitik in a new process with `cmd` and presses Back as soon as its window is there, before the page in it can answer: both
 *  in one command, so that no round trip to the phone lies between them. The app says in its log if Back came that early; if
 *  the page was quicker, or the key met no window yet, once more. */
async function backBeforeReady(cmd) {
  for (let i = 0; i < 5; i++) {
    forceStop(PKG);
    clearLog();
    sh(`${cmd}; input keyevent KEYCODE_BACK`);
    await sleep(1500);
    if (appNotes().includes('back: the home page is not ready')) return;
  }
  throw new Error('Back never came before the page was ready, in 5 starts: this scenario has shown nothing');
}

/* ---------------- logs, health, artifacts ---------------- */

const clearLog = () => adb(['logcat', '-b', 'all', '-c'], { allowFail: true });
/* never empty: each buffer that holds a line begins with "beginning of", and the system writes all the time */
const readLog = () => ask(['logcat', '-b', 'all', '-d', '-v', 'threadtime'], (out, status) => status === 0 && /^-+ beginning of /m.test(out) && out.endsWith('\n'));

/** Android asks an app in the background for memory. It asks each process only for more than the last time: BACKGROUND, then MODERATE, then COMPLETE. */
const trim = (pkg, level = 'BACKGROUND') => waitFor('Android to pass on that memory is short', () => { const out = sh(`am send-trim-memory ${pkg} ${level} 2>&1`, { allowFail: true }); return !/rror|xception/.test(out) || new Miss(out.slice(0, 200)); }, { interval: 1000 });

/** How often an activity of the app was created since the scenario began (event log: wm_on_create_called, logged
 *  by the app's own process; before Android 9 only the system said so, under other names). A relaunch after a configuration change or process death creates it again. */
function creations(activity, log = readLog()) {
  const pk = PKG.replace(/\./g, '\\.'), re = new RegExp(`wm_on_create_called: \\[\\d+,${pk}\\.${activity},|am_(restart|relaunch|relaunch_resume)_activity: \\[[^\\]]*,${pk}/\\.${activity}\\]`);
  return log.split('\n').filter(l => re.test(l)).length;
}

/** Crashes and ANRs of the app (and of the test caller) in this scenario's log. */
function problems(log) {
  const pk = p => p.replace(/\./g, '\\.');
  const out = [];
  for (const p of [PKG, CALLER_PKG]) {
    const re = new RegExp(`Process: ${pk(p)}, PID|ANR in ${pk(p)}\\b|>>> ${pk(p)} <<<|am_crash.*\\b${pk(p)}\\b|am_anr.*\\b${pk(p)}\\b`);
    for (const l of log.split('\n')) if (re.test(l)) out.push(l.trim());
  }
  return out;
}
/** Log lines of the app's processes (the pids the activity manager started for it, plus the current one). */
function appLog(log) {
  const pids = new Set([...log.matchAll(new RegExp(`Start proc (\\d+):${PKG.replace(/\./g, '\\.')}[/:]`, 'g'))].map(m => m[1]));
  const cur = pidof(PKG); if (cur) pids.add(cur);
  return log.split('\n').filter(l => { const m = l.match(/^\S+ \S+\s+(\d+)\s/); return (m && pids.has(m[1])) || l.includes(PKG); }).join('\n');
}

function capture(name, log) {
  const dir = path.join(OUT, ...name.split('/').map(x => x.replace(/[^\w.-]+/g, '_').slice(0, 80)));
  fs.mkdirSync(dir, { recursive: true });
  const save = (f, fn) => { try { fs.writeFileSync(path.join(dir, f), fn()); } catch (e) { fs.writeFileSync(path.join(dir, f + '.error'), String(e)); } };
  save('screen.png', () => adb(['exec-out', 'screencap', '-p'], { binary: true }));
  save('ui.xml', () => { const s = screen(); return s ? s.xml : '(uiautomator could not dump)'; });
  save('activities.txt', () => sh('dumpsys activity activities'));
  try { log = log || readLog(); } catch (e) { log = String(e); }          // the scenario's own failure must stay the one that is told
  save('logcat-app.txt', () => appLog(log));
  save('logcat.txt', () => log);
  return dir;
}

/* ---------------- device setup ---------------- */

/** Everything here reinstalls Bitik and clears its data: the callers must know that no real phone is on the cable. */
const isEmulator = () => sh('getprop ro.kernel.qemu').trim() === '1' || sh('getprop ro.boot.qemu').trim() === '1';

/** callerApk may be left out by a test that needs no other app to send a file. readerApk: from now on the screen is read through the reader. */
async function prepareDevice({ bitikApk, callerApk, readerApk }) {
  adb(['wait-for-device'], { timeout: 180000 });
  await waitFor('boot completed', () => sh('getprop sys.boot_completed', { allowFail: true }).trim() === '1', { timeout: 300000, interval: 2000 });
  await waitFor('package manager', () => /package:/.test(sh('pm path android', { allowFail: true })), { timeout: 120000, interval: 2000 });
  // The tests clear Bitik's data. Refuse to do that on a real phone unless asked to.
  if (!isEmulator() && process.env.BITIK_DEVICE_WIPE !== '1') {
    throw new Error('This is not an emulator: the tests uninstall Bitik and clear its data. Set BITIK_DEVICE_WIPE=1 to allow it on this device.');
  }
  readerOff();
  for (const k of ['window_animation_scale', 'transition_animation_scale', 'animator_duration_scale']) sh(`settings put global ${k} 0`);
  // Android explains full screen ("Viewing full screen… Got it") the first time that an app goes there, over the whole app.
  sh('settings put secure immersive_mode_confirmations confirmed');
  // A busy first boot often leaves "Pixel Launcher isn't responding" on screen; such dialogs would cover the app.
  // Crashes and ANRs are still caught from the log (problems()).
  sh('settings put global hide_error_dialogs 1');
  adb(['logcat', '-G', '16M'], { allowFail: true });          // a whole scenario's log must fit (creations(), problems())
  sh('svc power stayon true; input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard', { allowFail: true });
  for (let i = 0; i < 5; i++) {
    const s = screen();
    const wait = s && (s.byId('android:id/aerr_wait') || s.byId('android:id/aerr_close'));
    if (!wait) break;
    tap(s, wait);
    await sleep(1000);
  }
  // reinstall from scratch: an installed copy signed with another key could not be updated
  for (const p of [PKG, CALLER_PKG, READER_PKG]) adb(['uninstall', p], { allowFail: true });
  for (const apk of [bitikApk, callerApk, readerApk]) if (apk) install(apk);
  if (readerApk) { startReader(); await readerOn(); }
  homeComponent = sh('cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME', { allowFail: true }).trim().split('\n').pop();
  if (!/^[\w.]+\/[\w.$]+$/.test(homeComponent)) {            // an old system cannot be asked: Home shows which one it is
    home();
    homeComponent = (await waitFor('the launcher after Home', () => { const r = resumed(); return r && !r.component.startsWith(PKG + '/') && r; }, { timeout: 20000 })).component;
  }
  let wv = (sh('dumpsys webviewupdate', { allowFail: true }).match(/Current WebView package \(name, version\): \((.*)\)/) || [])[1];
  for (const p of wv ? [] : ['com.google.android.webview', 'com.android.webview']) {      // an old system does not say: ask the package
    const v = (sh(`dumpsys package ${p}`, { allowFail: true }).match(/versionName=(\S+)/) || [])[1];
    if (v) { wv = `${p}, ${v}`; break; }
  }
  const locale = sh('getprop persist.sys.locale').trim() || sh('getprop ro.product.locale').trim();
  return { sdk: sh('getprop ro.build.version.sdk').trim(), webview: wv || '?', locale, launcher: homeComponent };
}

/** A known state before every scenario: nothing of ours running, no app data, portrait, the launcher in front. */
async function reset() {
  forceStop(PKG);
  forceStop(CALLER_PKG);
  sh(`pm clear ${PKG}`);
  await rotate(0, { display: false });             // a failed rotation scenario may have left it in landscape
  if (fontScale() !== 1) await setFontScale(1);    // and a run that was killed, with large text
  home();
  await waitResumed(launcher());
  clearLog();
}

/* ---------------- UI strings ---------------- */

/* The UI language follows the system locale (web/i18n-core.js pick(); app data is cleared before every
   scenario, so no saved choice). Labels are looked up in the app's own dictionary for that language. */
let D = null;
function dict() {
  if (!D) { const ctx = { window: {} }; vm.runInNewContext(fs.readFileSync(path.join(ROOT, 'web', 'i18n-dict.js'), 'utf8'), ctx); D = ctx.window.BITIK_DICT; }
  return D;
}
function langOf(locale) {
  const n = (locale || '').toLowerCase();
  if (n.startsWith('uz-cyrl')) return 'uzc';
  if (n.startsWith('kaa')) return 'kaa';
  if (n.startsWith('ru')) return 'ru';
  if (n.startsWith('en')) return 'en';
  return 'uz';
}
/** The label the app shows for an Uzbek source string in the device's language. */
function ui(uz, locale) {
  const lang = langOf(locale);
  if (lang === 'uz') return uz;
  if (lang === 'uzc') throw new Error('uz-Cyrl locale: labels are transliterated at runtime; run the tests in another locale');
  const t = dict()[lang][uz];
  if (t == null) throw new Error(`no ${lang} translation for "${uz}" in web/i18n-dict.js`);
  return t;
}

module.exports = {
  Screen, ci, PKG, MAIN, OPEN, CALLER_PKG, CALLER, OUT, sleep, adb, sh, install, waitFor, Miss, screen, waitScreen, tap, resumed, waitResumed, activities, pidof, processIsThere,
  home, back, launch, launchCmd, viewCmd, backBeforeReady, forceStop, killInBackground, launcher, rotate, obeyRotate, setFontScale, density, sendFromCaller, mediaUri, viewFromShell,
  look, step, sound, startReader, readerOn, readerOff, webSaid, trim, clearLog, readLog, creations, problems, appLog, appNotes, capture, isEmulator, prepareDevice, reset, ui
};
