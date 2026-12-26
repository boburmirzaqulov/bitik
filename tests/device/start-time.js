'use strict';
/* How long Bitik takes to start, from outside: the same number for the web Home and for a native one, also for a
   release that knows nothing of this file (docs/native-migration.md, phase 2). An emulator only.
     node tests/device/start-time.js                                  Bitik-sinov.apk alone, short: CI, after the smoke tests
     node tests/device/start-time.js --rounds 5 old.apk new.apk       two versions in turns (.github/workflows/start-time.yml)
   --compile speed|speed-profile|verify: how Android compiles the app first; without it, as an install by adb leaves it.
   Needs adb, Node 22, the samples (tests/make_samples.py) and the caller app (tests/device/build-caller.sh); for two APKs also apksigner and keytool.

   "Usable" is what an eye would say: the picture of the screen is the finished one from here on. lib/watch.sh photographs the
   screen on the device without a pause; the moment lies between the last picture that was different and the first that was not,
   and the middle is taken. "Picture step" in the table is that distance, the error of one start; the median of many is better
   than that, as the pictures fall at random. The finished picture is recognized once by its texts (uiautomator), then by its
   checksum. reportFullyDrawn would be exact, but no released version calls it, and a web page and a native screen would each
   decide for themselves when to. Taking pictures slows every start down a little, the same for all versions: these numbers
   compare versions on one machine, they are not those of a phone.

   Beside the starts, on the full Home alone (what an empty one has to show for it is little):
     - a file from the recent list, tapped as soon as Home is there and 10 s later: with a native Home the page that shows it is made only then, or just before;
     - the memory once more, 10 s after Home was there and in the background after Android has asked for some: when Home is finished, a native one has its
       WebView still before it;
     - the longest frame while Home is scrolled in the first seconds. A thread that stands still before the first frame of the scroll is not in it, so the time until that
       frame is told too; it has the time in it that the shell takes to put down a finger, the same for all.

   Two versions are both signed again with one throwaway key, so that each is installed over the FIRST one's data, as an update
   is: the data is put in through the first one's web page (WebView can be debugged on an emulator image of type userdebug), so
   the first must be a version whose Home is the web page. */
const fs = require('node:fs');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const { parseArgs } = require('node:util');
const d = require('./lib/device');
const { pages } = require('./lib/nativehome');

const { PKG, MAIN, OPEN, sh, adb, sleep } = d;
const ROOT = path.resolve(__dirname, '..', '..');
const WATCH = '/data/local/tmp/bitik-watch.sh';
const QUIET = 6;                        // seconds without a change that end a start whose finished picture is not known yet
const NO_PICTURE = 'd41d8cd98f00b204e9800998ecf8427e';          // the checksum of nothing: screencap failed
const FILE = 'qidiruv.pdf';

/* ---------------- reading what the device said ---------------- */

/** From watch.sh: `ms` from the start until the screen showed its last picture for good, `step` how exact that is; `changes`:
 *  when each new picture was first seen (only for the JSON: it tells what a surprising number waited for). */
function readWatch(out) {
  const t0 = +(out.match(/^start (\d+)$/m) || [])[1] / 1e6;
  const pics = [...out.matchAll(/^(\d+) ([0-9a-f]{32})$/gm)].map(m => ({ t: +m[1] / 1e6, h: m[2] }));
  if (!t0 || !pics.length || pics.some(p => p.h === NO_PICTURE)) throw new Error('no pictures of the screen: ' + out.slice(0, 300));
  const last = pics[pics.length - 1].h;
  let i = pics.length - 1;
  while (i > 0 && pics[i - 1].h === last) i--;
  const from = i ? pics[i - 1].t : t0, to = pics[i].t;
  const num = k => { const m = out.match(new RegExp(`^${k}: (\\d+)`, 'm')); return m ? +m[1] : null; };
  const changes = pics.filter((p, k) => !k || p.h !== pics[k - 1].h).map(p => Math.round(p.t - t0));
  const tap = (out.match(/^tap (\d+)$/m) || [])[1], ms = (from + to) / 2 - t0;
  return { ms, tapped: tap ? ms + t0 - tap / 1e6 : null, step: to - from, picture: last, changes, frame: num('TotalTime'), ok: /^Status: ok/m.test(out), state: (out.match(/^LaunchState: (\w+)/m) || [])[1] || '' };
}
/** From `cat /proc/uptime` as the scroll begins and `dumpsys gfxinfo <package> framestats`, several times, for it remembers only the last 120 frames. A frame lasts from
 *  when it was due until it is on the screen. */
function readFrames(out) {
  const from = (out.match(/^(\d+\.\d+) \d+\.\d+$/m) || [])[1] * 1e9, frames = new Map();
  for (const part of out.split('---PROFILEDATA---')) {
    const [head, ...lines] = part.trim().split('\n').map(l => l.split(',')), due = head.indexOf('IntendedVsync'), done = head.indexOf('FrameCompleted');
    if (due >= 0 && done >= 0) for (const l of lines) if (+l[due] >= from && +l[done] > +l[due] && +l[done] < 9e18) frames.set(l[due], { due: +l[due], done: +l[done] });
  }
  const all = [...frames.values()].sort((a, b) => a.due - b.due);
  if (!from || all.length < 5) throw new Error(`only ${all.length} frames while Home was scrolled: ` + out.slice(0, 300));
  return { longest: Math.max(...all.map(f => f.done - f.due)) / 1e6, answer: (all[0].done - from) / 1e6, frames: all.length };
}
/** Total PSS in KB from `dumpsys meminfo <process>`. */
function readPss(out) { const m = out.match(/TOTAL PSS:\s+(\d+)/) || out.match(/^\s*TOTAL:?\s+(\d+)/m); return m ? +m[1] : null; }

/** Median, quartiles and extremes. */
function stats(values) {
  const v = values.filter(x => x !== null).sort((a, b) => a - b);
  if (!v.length) return null;
  const at = q => { const p = (v.length - 1) * q, i = Math.floor(p); return v[i] + ((v[i + 1] ?? v[i]) - v[i]) * (p - i); };
  return { n: v.length, median: at(0.5), q1: at(0.25), q3: at(0.75), min: v[0], max: v[v.length - 1] };
}

/* ---------------- a realistic Home ---------------- */

/* Runs inside the web page (its source is sent there). 12 favourites with covers, all of them private copies; 40 recent
   files, the most the page keeps, eight of them photos with pictures, some with a reading place. The same keys and bridge calls
   as the page's own code uses, and dates of past days, so that no label changes while we measure. */
async function fillHome() {
  const N = window.BitikAndroid, waiting = new Map(), answer = window.bitikCb;
  window.bitikCb = (id, json) => waiting.has(id) ? waiting.get(id)(JSON.parse(json)) : answer(id, json);
  let n = 0;
  const ask = (method, ...args) => new Promise((ok, no) => {
    const id = 'seed' + (++n); waiting.set(id, ok); setTimeout(no, 15000, new Error('no answer from ' + method)); N[method](...args, id);
  });
  const picture = (w, h, i, photo) => {
    const c = Object.assign(document.createElement('canvas'), { width: w, height: h }), g = c.getContext('2d');
    g.fillStyle = photo ? `hsl(${i * 47} 45% 60%)` : '#fff'; g.fillRect(0, 0, w, h);
    for (let y = 14, k = i; y < h - 10; y += 9, k = (k * 73 + 41) % 199) {
      g.fillStyle = photo ? `hsl(${k * 3} 50% ${30 + k % 40}%)` : '#555';
      for (let x = 16; x < w - 16 - k % 60; x += 12) g.fillRect(x, y, 4 + (k + x) % 7, 4);
    }
    return c.toDataURL('image/jpeg', 0.85).split(',')[1];
  };
  const DAY = 864e5, now = Date.now(), covers = {}, places = {}, recents = [], favs = [];
  const keep = async (key, w, h, i, k) => {
    const id = i.toString(16).padStart(24, '0'), r = await ask('thumbPut', id, picture(w, h, i, k === 'p'));
    if (!r.ok) throw new Error('picture refused: ' + r.error);
    covers[key] = { id, t: now, k, w, h };
  };
  const MIME = { pdf: 'application/pdf', docx: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document', jpg: 'image/jpeg',
    xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', txt: 'text/plain' }, EXT = Object.keys(MIME);
  for (let i = 1; i <= 40; i++) {
    const ext = EXT[i % 5], r = { uri: 'content://uz.bitik.devtest.files/' + i, name: `Hujjat ${i}.${ext}`, mime: MIME[ext], size: 40000 + i * 12345, t: now - DAY - i * DAY / 4 };
    recents.push(r);
    if (ext === 'jpg') await keep(r.name + '|' + r.size, 144, 192, 100 + i, 'p');
    if (ext === 'pdf') places[r.name + '|' + r.size] = { p: i % 9, f: 0.1, n: 12, t: r.t };
  }
  for (let i = 1; i <= 12; i++) {
    const f = await ask('favSaveBlob', `Tanlangan ${i}.pdf`, MIME.pdf, btoa('%PDF-1.4 ' + 'x'.repeat(i)));
    if (!f.uri) throw new Error('favourite refused: ' + f.error);
    favs.push({ id: 'seed' + i, uri: f.uri, src: recents[i].uri, name: f.name, mime: f.mime, size: f.size, t: now - i * DAY, copied: true });
    await keep(f.name + '|' + f.size, 258, 336, i, 'c');
  }
  for (const [k, v] of [['recent', recents], ['fav', favs], ['pos', places], ['thumbs', covers]]) localStorage.setItem(`bitik.${k}.v1`, JSON.stringify(v));
  return favs.length + recents.length;
}

/** Runs an async function in the first page that a DevTools port shows, and answers what it returns. */
async function inPage(port, fn) {
  const pages = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
  const page = pages.find(p => p.type === 'page' && p.url.startsWith('https://appassets.androidplatform.net/'));
  if (!page) throw new Error('the app has no web page to put data in through');
  const ws = new WebSocket(`ws://127.0.0.1:${port}/devtools/page/${page.id}`);
  try {
    const reply = await new Promise((ok, no) => {
      ws.onerror = () => no(new Error('the page\'s DevTools refused the connection'));
      ws.onopen = () => ws.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate', params: { expression: `(${fn})()`, awaitPromise: true, returnByValue: true } }));
      ws.onmessage = m => { const r = JSON.parse(m.data); if (r.id === 1) ok(r); };
      setTimeout(no, 60000, new Error('no answer from the page')).unref();
    });
    const r = reply.result || {};
    if (reply.error || r.exceptionDetails) throw new Error('in the page: ' + JSON.stringify(reply.error || r.exceptionDetails).slice(0, 500));
    return r.result.value;
  } finally { ws.close(); }
}

/** Before anything is measured or filled: the first start of a new user, who is asked for a language there. */
async function firstStart(locale) { await pages(locale).enter(); }

async function fillApp() {
  const port = adb(['forward', 'tcp:0', 'localabstract:webview_devtools_remote_' + d.pidof(PKG)]).trim();
  try {
    // the native home page has the page behind it a moment later
    await d.waitFor('the page', async () => { try { return await inPage(port, () => document.readyState === 'complete' && !!window.bitikCb); } catch (e) { return new d.Miss(e.message); } }, { timeout: 60000, interval: 1000 });
    await inPage(port, fillHome);
  } finally { adb(['forward', '--remove', 'tcp:' + port], { allowFail: true }); }
  d.home();
  await sleep(8000);                    // WebView writes localStorage to the disk a few seconds later
}

/** The recent list gets a file that can be opened, which those of fillHome cannot: another app lets Bitik read it for good. */
async function addRecent() {
  d.sendFromCaller(FILE, { persist: true });
  await d.waitScreen('the file from the other app', s => s.has(FILE) && s.has('1 / 3'));
  d.home();
  await sleep(8000);                    // as in fillApp
}

/* ---------------- measuring ---------------- */

/** Measures the APKs in turns (A B, B A, A B...). Answers { env, samples }; one sample is one start. */
const TRIAL = process.env.TRIAL || 'home';
async function run({ apks, rounds, count, compile, caller, first = firstStart, fill = fillApp, add = addRecent, pause = 1500, later = 10000, log = console.log }) {
  adb(['wait-for-device'], { timeout: 180000 });
  if (!d.isEmulator()) throw new Error('This is not an emulator: the measurement uninstalls Bitik and its data. It never runs on a phone.');
  const env = await d.prepareDevice({ bitikApk: apks[0].file, callerApk: caller });
  await d.rotate(0, { display: false });
  adb(['push', path.join(__dirname, 'lib', 'watch.sh'), WATCH]);
  const uri = await d.mediaUri(FILE);
  const [, w, h] = sh('wm size').match(/(\d+)x(\d+)\s*$/).map(Number);
  // a tenth at the top is left out (the clock), a fifth at the bottom (a PDF's page number, which fades after a while);
  // 16 bytes stand before the first pixel
  const area = (top, height) => `${16 + w * 4 * Math.round(h * top) + 1} ${w * 4 * Math.round(h * height)}`;
  const watch = (cmd, known = [], quiet = QUIET, { part = area(0.1, 0.7), tap = '' } = {}) => readWatch(sh(`${tap}sh ${WATCH} ${part} ${quiet} '${known.join(' ')}' ${cmd}`, { timeout: 90000 }));

  const ui = t => d.ui(t, env.locale);
  const isHome = s => s.has(ui('Fayl oçiş')) && s.has(ui('Sozlamalar'));
  const HOME0 = `am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n ${MAIN}`;
  const HOME = HOME0;
  const VIEW = `am start -W -a android.intent.action.VIEW -d ${uri} -t application/pdf -n ${OPEN} --grant-read-uri-permission --ei probe `;
  const screens = {
    empty: s => isHome(s) && s.has(ui('Birinçi faylni oçing')),
    full: s => isHome(s) && s.has({ contains: 'Tanlangan 1' }) && s.has({ contains: 'Hujjat 1.' }) && !s.has({ contains: ui('Oçib bölmaydi') }),
    file: s => s.has(FILE) && s.has('1 / 3')
  };
  const renderers = () => sh('ps -A -o PID,NAME').split('\n').filter(l => /webview.*sandboxed_process/.test(l)).map(l => l.trim().split(/\s+/)[0]);
  const pss = p => readPss(sh('dumpsys meminfo ' + p, { allowFail: true }));

  /** The memory of the app and of the WebView processes that are there since `before`. */
  const memory = before => { const app = pss(PKG), web = renderers().filter(p => !before.includes(p)).map(pss).reduce((a, b) => a + b, 0); return { app, web, both: app === null ? null : app + web }; };
  const row = s => s.find(new RegExp('^' + FILE.replace('.', '\\.') + '(?![\\w.])'));
  const stop = async () => { d.home(); d.forceStop(PKG); await sleep(pause); };          // the launcher settles, and the renderer of the stopped app goes

  const samples = [];
  /** One kind of start, `n` times and `skip` more before that which do not count. */
  async function measure(where, kind, cmd, n, skip, known, shown) {
    for (let got = -skip, cut = 0; got < n;) {
      if (kind === 'back') { d.home(); await sleep(pause); } else await stop();
      const before = renderers();
      if ((d.pidof(PKG) === '') === (kind === 'back')) throw new Error(`${kind}: Bitik's process should ${kind === 'back' ? 'still' : 'not'} run`);
      const r = watch(cmd, [...known]);
      if (!r.ok || (kind !== 'back' && r.state && r.state !== 'COLD')) throw new Error(`${kind}: not the start that was asked for (ok ${r.ok}, ${r.state})`);
      const kb = memory(before);
      if (!await finished(r, known, `${kind}, ${where.state}`, shown)) { again(++cut, `${kind}, ${where.state}`); continue; }
      if (got++ >= 0) samples.push({ ...where, kind, usable: r.ms, frame: r.frame, step: r.step, changes: r.changes, ...(kind === 'back' ? {} : kb) });
    }
  }
  /** Is what stood still at the end the finished screen? For a picture not seen before uiautomator is asked, only now, for it costs time. false: the screen went on, this start was cut short. */
  async function finished(r, known, what, shown) {
    if (known.has(r.picture)) return true;
    await d.waitScreen(what, shown);
    const now = watch('true', [], 0).picture;
    known.add(now);
    return now === r.picture;
  }
  const again = (cut, what) => { if (cut > 3) throw new Error(`${what}: the finished screen looks different every time`); };

  /** The file on Home, tapped as soon as that is there: 'tap', and 10 s after the start: 'later', counted from the tap. */
  const drawn = (where, kind, ms) => log(`# ${where.apk} | ${kind} | ${Math.round(ms)} ms | ` + (sh('logcat -d -s Bitik', { allowFail: true }).match(/whenDrawn.*/g) || []).slice(-2).join('; '));
  async function tapped(where, count, known = new Set()) {
    const HOME = HOME0 + ' --ei probe ' + where.probe;
    let at, part, homes;
    /* The row says when the file was opened, another time after each start. So Home is known by what is above the row. */
    const learn = async () => {
      await stop(); sh(HOME);
      const s = await d.waitScreen(`Home with ${FILE}`, s => isHome(s) && s.onScreen(row(s))), [x1, y1, x2, y2] = row(s).bounds;
      if (y1 < h * 0.25) throw new Error(`the row of the file is at ${y1} of ${h}: there is nothing above it to know Home by`);
      at = `${(x1 + x2) >> 1} ${(y1 + y2) >> 1}`; part = area(0.1, y1 / h - 0.13); homes = watch('true', [], 3, { part }).picture;
    };
    await learn();
    for (let got = 0, cut = 0; got < (count.tap || 0);) {
      await stop();
      const r = watch(HOME, [...known], QUIET, { tap: `TAP='${at}' PART='${part}' HOMES=${homes} ` });
      if (r.tapped === null) { again(++cut, 'tap: Home'); await learn(); continue; }          // the day has changed, or the start hung
      if (!await finished(r, known, 'tap', screens.file)) { again(++cut, 'tap'); continue; }
      got++; samples.push({ ...where, kind: 'tap', usable: r.ms, tapped: r.tapped, step: r.step, changes: r.changes }); drawn(where, 'tap', r.tapped);
    }
    for (let got = 0, cut = 0; got < (count.later || 0);) {
      await stop(); sh(HOME); await sleep(later);
      const r = watch(`input tap ${at}`, [...known]);
      if (!await finished(r, known, 'later', screens.file)) { again(++cut, 'later'); continue; }
      got++; samples.push({ ...where, kind: 'later', tapped: r.ms, step: r.step, changes: r.changes }); drawn(where, 'later', r.ms);
    }
  }
  /** From the tap on the menu's button of a file of another app until the menu stands. */
  async function menus(where, n) {
    const known = new Set(), label = ui('Boşqa amallar'), isMenu = s => s.has(ui('Fayl haqida')) || s.has('Fayl haqida');
    let at;
    for (let got = 0, cut = 0; got < n;) {
      await stop(); sh(VIEW + where.probe);
      if (!at) { const s = await d.waitScreen('the file', s => screens.file(s) && s.onScreen(s.find(label))), b = s.find(label).bounds; at = `${(b[0] + b[2]) >> 1} ${(b[1] + b[3]) >> 1}`; } else await sleep(9000);
      await sleep(4000);
      const r = watch(`input tap ${at}`, [...known], QUIET, { part: area(0.1, 0.88) });
      if (!known.has(r.picture)) { await d.waitScreen('the menu', isMenu); const now = watch('true', [], 0, { part: area(0.1, 0.88) }).picture; known.add(now); if (now !== r.picture) { again(++cut, 'menu'); continue; } }
      got++; samples.push({ ...where, kind: 'menu', tapped: r.ms, step: r.step, changes: r.changes });
      log(`# ${where.apk} menu ${Math.round(r.ms)} ms; ` + (sh('logcat -d -s Bitik', { allowFail: true }).match(/parts there.*/g) || []).slice(-1));
    }
  }
  async function settled(where, n, known) {
    const HOME = HOME0 + ' --ei probe ' + where.probe;
    for (let i = 0; i < n; i++) {
      await stop();
      const before = renderers();
      watch(HOME, [...known]);          // not uiautomator: what it asks for would be in the memory
      await sleep(later);
      samples.push({ ...where, kind: 'settled', ...memory(before) });
      d.home();
      await d.trim(PKG); await sleep(Math.min(later, 3000));
      samples.push({ ...where, kind: 'background', ...memory(before) });
    }
  }
  async function scrolled(where, n) {
    const x = w >> 1, low = Math.round(h * 0.72), high = Math.round(h * 0.42);
    for (let i = 0; i < n; i++) {
      await stop();
      const out = sh(`${HOME} > /dev/null; cat /proc/uptime; for i in 1 2 3 4 5 6; do input swipe ${x} ${low} ${x} ${high} 250; input swipe ${x} ${high} ${x} ${low} 250; dumpsys gfxinfo ${PKG} framestats; done`, { timeout: 90000 });
      samples.push({ ...where, kind: 'scroll', ...readFrames(out) });
    }
  }

  try {
    for (let round = 0; round < rounds; round++) {
      for (const apk of round % 2 ? [...apks].reverse() : apks) {
        for (const state of [TRIAL === 'home' ? 'full' : 'empty']) {
          adb(['uninstall', PKG], { allowFail: true });
          adb(['install', '-r', apks[0].file], { timeout: 180000 });
          await first(env.locale);
          if (state === 'full') await fill();
          adb(['install', '-r', apk.file], { timeout: 180000 });          // also the first one over itself: all are treated alike
          if (compile) sh(`cmd package compile -f -m ${compile} ${PKG}`, { timeout: 180000 });
          apk.version = (sh(`dumpsys package ${PKG}`).match(/versionName=(\S+)/) || [])[1];
          const where = { apk: apk.label, state, round, probe: apk.probe }, known = new Set();
          if (state === 'full') {
            await settled(where, count.memory || 0, known);
            await scrolled(where, count.scroll || 0);
            if (count.tap || count.later) { await add(); await tapped(where, count); }
          }
          if (TRIAL === 'open') { await measure(where, 'file', VIEW + apk.probe, count.file, 1, new Set(), screens.file); await menus(where, count.menu); }          // last: the file enters the recent list
          log(`# round ${round + 1}/${rounds}: ${apk.label}, ${state}: done`);
        }
      }
    }
  } catch (e) {
    log('# evidence: ' + path.relative(ROOT, d.capture('failures/start-time')));
    throw e;
  } finally { adb(['uninstall', PKG], { allowFail: true }); }
  return { env, samples };
}

/* ---------------- the result ---------------- */

const KINDS = { home: 'Cold start, Home', back: 'Return to Home', settled: 'Home, 10 s later', background: 'In the background, memory asked for', scroll: 'Home scrolled at once',
  tap: 'Recent PDF tapped as soon as Home is there', later: 'Recent PDF tapped after 10 s', file: 'Cold start with a PDF', menu: 'Menu of a file of another app' };
const VALUES = { usable: 'usable, ms', tapped: 'usable, ms after the tap', longest: 'longest frame, ms', answer: 'first frame of the scroll, ms', frame: 'first frame (am start -W), ms', step: 'picture step, ms', app: 'memory of the app, MB', web: 'memory of WebView\'s process, MB', both: 'memory of both, MB' };
const KB = ['app', 'web', 'both'];

/** One row per kind, state and value; `by` holds the statistics of every APK. */
function summarize(apks, samples) {
  const rows = [];
  for (const kind of Object.keys(KINDS)) for (const state of ['empty', 'full']) for (const value of Object.keys(VALUES)) {
    const by = apks.map(a => stats(samples.filter(s => s.apk === a.label && s.kind === kind && s.state === state && s[value] !== undefined)
      .map(s => s[value] !== null && KB.includes(value) ? s[value] / 1024 : s[value])));
    if (by.some(Boolean)) rows.push({ kind, state, value, by });
  }
  return rows;
}
/** Markdown: median (quartiles). With two APKs the last column is the difference of the medians. */
function table(apks, rows) {
  const cell = s => s ? `**${s.median.toFixed(0)}** (${s.q1.toFixed(0)}–${s.q3.toFixed(0)}), ${s.n}×` : '–', two = apks.length === 2;
  const diff = ([a, b]) => { if (!a || !b) return '–'; const x = b.median - a.median; return (x > 0 ? '+' : '') + x.toFixed(0) + (a.median ? ` (${(x / a.median * 100).toFixed(0)} %)` : ''); };
  const line = c => `| ${c.join(' | ')} |`;
  return [line(['', ...apks.map(a => `${a.label} (${a.version})`), ...(two ? ['difference'] : [])]), line(Array(apks.length + 1 + two).fill('---')),
    ...rows.map(r => line([`${KINDS[r.kind]}, ${r.state}: ${VALUES[r.value]}`, ...r.by.map(cell), ...(two ? [diff(r.by)] : [])])),
    line(['APK, MB', ...apks.map(a => (a.bytes / 1e6).toFixed(2)), ...(two ? [((apks[1].bytes - apks[0].bytes) / 1e6).toFixed(2)] : [])])].join('\n');
}

/** Both APKs with one throwaway key: Android installs an update only over an app of the same key. */
function signAlike(files, dir) {
  const bt = path.join(process.env.ANDROID_HOME || '/opt/android', 'build-tools', '36.0.0', 'apksigner'), ks = path.join(dir, 'k.jks');
  const must = (cmd, args) => { const r = spawnSync(cmd, args, { encoding: 'utf8' }); if (r.status !== 0) throw new Error(`${path.basename(cmd)}: ${r.error || r.stderr}`); };
  fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(dir, { recursive: true });
  must('keytool', ['-genkeypair', '-keystore', ks, '-storetype', 'PKCS12', '-alias', 't', '-keyalg', 'RSA', '-keysize', '2048', '-validity', '30', '-storepass', 'testtest', '-dname', 'CN=Bitik start time']);
  return files.map((f, i) => { const out = path.join(dir, i + '.apk'); must(bt, ['sign', '--ks', ks, '--ks-pass', 'pass:testtest', '--out', out, f]); return out; });
}

async function main() {
  const { values: o, positionals } = parseArgs({ allowPositionals: true, options: { rounds: { type: 'string', default: '1' }, compile: { type: 'string' } } });
  const files = positionals.length ? positionals : [path.join(ROOT, 'Bitik-sinov.apk')], rounds = +o.rounds;
  if (files.length > 2 || !(rounds >= 1) || (o.compile && !/^[a-z-]+$/.test(o.compile))) throw new Error('usage: start-time.js [--rounds N] [--compile MODE] [first.apk [second.apk]]');
  const began = Date.now(), use = files.length === 2 ? signAlike(files, path.join(d.OUT, 'start-time-apks')) : files;
  const apks = (TRIAL === 'home' ? [[0, 'no bars'], [5, 'no bars, kept drawing'], [1, 'bars early']] : [[0, 'web alone'], [3, 'native parts after'], [4, 'native parts at the tap']]).map(([probe, label]) => ({ probe, label, file: files[0], bytes: fs.statSync(files[0]).size })); /*(({ label: files.length === 2 ? ['before', 'after'][i] : 'this build', file: use[i], bytes: fs.statSync(f).size }));*/
  const count = TRIAL === 'home' ? { memory: 1, tap: 5, later: 5 } : TRIAL === 'open' ? { file: 6, menu: 3 } : files.length === 2 ? { home: 4, back: 3, file: 3, memory: 1, scroll: 2, tap: 3, later: 1 } : { home: 3, back: 2, file: 2, memory: 1, scroll: 1, tap: 1, later: 1 };
  const caller = process.env.CALLER_APK || path.join(d.OUT, 'caller.apk');
  if (!fs.existsSync(caller)) throw new Error(`missing ${caller}: tests/device/build-caller.sh`);
  const { env, samples } = await run({ apks, rounds, count, compile: o.compile, caller });
  const rows = summarize(apks, samples), minutes = ((Date.now() - began) / 60000).toFixed(1);
  const text = `### Start time\n\nMedian (quartiles), number of starts. API ${env.sdk}, WebView ${env.webview}, compiled: ${o.compile || 'as installed'}, ${rounds} round(s), ${minutes} min.\n\n${table(apks, rows)}\n`;
  fs.mkdirSync(d.OUT, { recursive: true });
  fs.writeFileSync(path.join(d.OUT, 'start-time.json'), JSON.stringify({ env, compile: o.compile || null, rounds, apks: apks.map(({ label, version, bytes }) => ({ label, version, bytes })), rows, samples }, null, 1));
  console.log(text);
  if (process.env.GITHUB_STEP_SUMMARY) fs.appendFileSync(process.env.GITHUB_STEP_SUMMARY, text);
}

module.exports = { readWatch, readFrames, readPss, stats, summarize, table, signAlike, inPage, fillHome, run };
if (require.main === module) main().catch(e => { console.error(e); process.exitCode = 1; });
