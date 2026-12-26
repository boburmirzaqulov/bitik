'use strict';
/* How long Bitik takes to start, from outside: the same number for the web Home and for a native one, also for a
   release that knows nothing of this file (docs/native-migration.md, phase 2). An emulator only.
     node tests/device/start-time.js                                  Bitik-sinov.apk alone, short: CI, after the smoke tests
     node tests/device/start-time.js --rounds 5 old.apk new.apk       two versions in turns (.github/workflows/start-time.yml)
   --compile speed|speed-profile|verify: how Android compiles the app first; without it, as an install by adb leaves it.
   Needs adb, Node 22 and the samples (tests/make_samples.py); for two APKs also apksigner and keytool.

   "Usable" is what an eye would say: the picture of the screen is the finished one from here on. lib/watch.sh photographs the
   screen on the device without a pause; the moment lies between the last picture that was different and the first that was not,
   and the middle is taken. "Picture step" in the table is that distance, the error of one start; the median of many is better
   than that, as the pictures fall at random. The finished picture is recognized once by its texts (uiautomator), then by its
   checksum. reportFullyDrawn would be exact, but no released version calls it, and a web page and a native screen would each
   decide for themselves when to. Taking pictures slows every start down a little, the same for all versions: these numbers
   compare versions on one machine, they are not those of a phone.

   Two versions are both signed again with one throwaway key, so that each is installed over the FIRST one's data, as an update
   is: the data is put in through the first one's web page (WebView can be debugged on an emulator image of type userdebug), so
   the first must be a version whose Home is the web page. */
const fs = require('node:fs');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const { parseArgs } = require('node:util');
const d = require('./lib/device');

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
  return { t0, ms: (from + to) / 2 - t0, step: to - from, picture: last, changes, frame: num('TotalTime'), ok: /^Status: ok/m.test(out), state: (out.match(/^LaunchState: (\w+)/m) || [])[1] || '' };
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

async function fillApp(isHome) {
  d.launch(MAIN);
  await d.waitScreen('the empty Home', isHome);
  const port = adb(['forward', 'tcp:0', 'localabstract:webview_devtools_remote_' + d.pidof(PKG)]).trim();
  try { await inPage(port, fillHome); } finally { adb(['forward', '--remove', 'tcp:' + port], { allowFail: true }); }
  d.home();
  await sleep(8000);                    // WebView writes localStorage to the disk a few seconds later
}

/* ---------------- measuring ---------------- */

/** Measures the APKs in turns (A B, B A, A B...). Answers { env, samples }; one sample is one start. */
async function run({ apks, rounds, count, compile, fill = fillApp, pause = 1500, log = console.log, trace = null }) {
  adb(['wait-for-device'], { timeout: 180000 });
  if (!d.isEmulator()) throw new Error('This is not an emulator: the measurement uninstalls Bitik and its data. It never runs on a phone.');
  const env = await d.prepareDevice({ bitikApk: apks[0].file });
  await d.rotate(0, { display: false });
  adb(['push', path.join(__dirname, 'lib', 'watch.sh'), WATCH]);
  const uri = await d.mediaUri(FILE);
  const [, w, h] = sh('wm size').match(/(\d+)x(\d+)\s*$/).map(Number);
  // a tenth at the top is left out (the clock), a fifth at the bottom (a PDF's page number, which fades after a while);
  // 16 bytes stand before the first pixel
  const area = `${16 + w * 4 * Math.round(h * 0.1) + 1} ${w * 4 * Math.round(h * 0.7)}`;
  const watch = (cmd, known = [], quiet = QUIET) => readWatch(sh(`sh ${WATCH} ${area} ${quiet} '${known.join(' ')}' ${cmd}`, { timeout: 90000 }));

  const ui = t => d.ui(t, env.locale);
  const isHome = s => s.has(ui('Fayl oçiş')) && s.has(ui('Sozlamalar'));
  const HOME = `am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n ${MAIN}`;
  const VIEW = `am start -W -a android.intent.action.VIEW -d ${uri} -t application/pdf -n ${OPEN} --grant-read-uri-permission`;
  const screens = {
    empty: s => isHome(s) && s.has(ui('Birinçi faylni oçing')),
    full: s => isHome(s) && s.has({ contains: 'Tanlangan 1' }) && s.has({ contains: 'Hujjat 1.' }) && !s.has({ contains: ui('Oçib bölmaydi') }),
    file: s => s.has(FILE) && s.has('1 / 3')
  };
  const renderers = () => sh('ps -A -o PID,NAME').split('\n').filter(l => /webview.*sandboxed_process/.test(l)).map(l => l.trim().split(/\s+/)[0]);
  const pss = p => readPss(sh('dumpsys meminfo ' + p, { allowFail: true }));

  const samples = [];
  /** MEASUREMENT ONLY (start-trace.js). One start with a PDF, the lists full: the times of its steps, in ms from the start. */
  async function traced(where, variant, known, counts) {
    for (let cut = 0; ; cut++) {
      d.home(); await sleep(1500);        // the lists are written when the app goes to the background, and only then is it stopped
      d.forceStop(PKG); await sleep(pause);
      d.clearLog();
      const r = watch(`${VIEW} --ei bitik.variant ${variant}`, [...known]);
      if (!r.ok || (r.state && r.state !== 'COLD')) throw new Error(`file: not the start that was asked for (ok ${r.ok}, ${r.state})`);
      if (!known.has(r.picture)) {
        await d.waitScreen('file, full', screens.file);
        const now = watch('true', [], 0).picture;
        known.add(now);
        if (now !== r.picture) { if (cut > 2) throw new Error('file, full: the finished screen looks different every time'); continue; }
      }
      if (counts) samples.push({ ...where, variant, usable: r.ms, frame: r.frame, step: r.step, changes: r.changes, steps: trace.read(sh('logcat -d -v raw -s Bitik:I', { allowFail: true }), r.t0) });
      return;
    }
  }

  /** One kind of start, `n` times and `skip` more before that which do not count. */
  async function measure(where, kind, cmd, n, skip, known, shown) {
    for (let got = -skip, cut = 0; got < n;) {
      d.home();
      if (kind !== 'back') d.forceStop(PKG);
      await sleep(pause);               // the launcher settles, and the renderer of the stopped app goes
      const before = renderers();
      if ((d.pidof(PKG) === '') === (kind === 'back')) throw new Error(`${kind}: Bitik's process should ${kind === 'back' ? 'still' : 'not'} run`);
      const r = watch(cmd, [...known]);
      if (!r.ok || (kind !== 'back' && r.state && r.state !== 'COLD')) throw new Error(`${kind}: not the start that was asked for (ok ${r.ok}, ${r.state})`);
      const app = pss(PKG), web = renderers().filter(p => !before.includes(p)).map(pss).reduce((a, b) => a + b, 0);
      if (!known.has(r.picture)) {      // a picture not seen before: is it the finished screen? (asked only now, uiautomator costs time)
        await d.waitScreen(`${kind}, ${where.state}`, shown);
        const now = watch('true', [], 0).picture;
        known.add(now);
        if (now !== r.picture) {        // the screen stood still for a while and went on: this start was cut short
          if (++cut > 3) throw new Error(`${kind}, ${where.state}: the finished screen looks different every time`);
          continue;
        }
      }
      if (got++ >= 0) samples.push({ ...where, kind, usable: r.ms, frame: r.frame, step: r.step, changes: r.changes, ...(kind === 'back' ? {} : { app, web }) });
    }
  }

  try {
    for (let round = 0; round < rounds; round++) {
      for (const apk of round % 2 ? [...apks].reverse() : apks) {
        for (const state of trace ? ['full'] : ['empty', 'full']) {
          adb(['uninstall', PKG], { allowFail: true });
          adb(['install', '-r', apks[0].file], { timeout: 180000 });
          if (state === 'full') await fill(isHome);
          adb(['install', '-r', apk.file], { timeout: 180000 });          // also the first one over itself: all are treated alike
          if (compile) sh(`cmd package compile -f -m ${compile} ${PKG}`, { timeout: 180000 });
          apk.version = (sh(`dumpsys package ${PKG}`).match(/versionName=(\S+)/) || [])[1];
          const where = { apk: apk.label, state, round }, known = new Set();
          if (trace) {
            const variants = apk.label === 'before' ? Array(trace.before).fill(0) : trace.order(round);
            await traced(where, 0, known, false); await traced(where, 0, known, false);
            for (const v of variants) {
              await traced(where, v, known, true);
              if (v === 5) await traced(where, 0, known, false);          // what the page wrote without the store is taken over now, and not in the next one's time
            }
            log(`# round ${round + 1}/${rounds}: ${apk.label}: done, ${samples.length} starts`);
            continue;
          }
          await measure(where, 'home', HOME, count.home, 1, known, screens[state]);
          await measure(where, 'back', HOME, count.back, 0, known, screens[state]);
          await measure(where, 'file', VIEW, count.file, 1, new Set(), screens.file);          // last: the file enters the recent list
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

const KINDS = { home: 'Cold start, Home', back: 'Return to Home', file: 'Cold start with a PDF' };
const VALUES = { usable: 'usable, ms', frame: 'first frame (am start -W), ms', step: 'picture step, ms', app: 'memory of the app, MB', web: 'memory of WebView\'s process, MB' };

/** One row per kind, state and value; `by` holds the statistics of every APK. */
function summarize(apks, samples) {
  const rows = [];
  for (const kind of Object.keys(KINDS)) for (const state of ['empty', 'full']) for (const value of Object.keys(VALUES)) {
    const by = apks.map(a => stats(samples.filter(s => s.apk === a.label && s.kind === kind && s.state === state && s[value] !== undefined)
      .map(s => s[value] !== null && /app|web/.test(value) ? s[value] / 1024 : s[value])));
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
  const apks = files.map((f, i) => ({ label: files.length === 2 ? ['before', 'after'][i] : 'this build', file: use[i], bytes: fs.statSync(f).size }));
  const count = files.length === 2 ? { home: 4, back: 3, file: 3 } : { home: 3, back: 2, file: 2 };
  const { env, samples } = await run({ apks, rounds, count, compile: o.compile });
  const rows = summarize(apks, samples), minutes = ((Date.now() - began) / 60000).toFixed(1);
  const text = `### Start time\n\nMedian (quartiles), number of starts. API ${env.sdk}, WebView ${env.webview}, compiled: ${o.compile || 'as installed'}, ${rounds} round(s), ${minutes} min.\n\n${table(apks, rows)}\n`;
  fs.mkdirSync(d.OUT, { recursive: true });
  fs.writeFileSync(path.join(d.OUT, 'start-time.json'), JSON.stringify({ env, compile: o.compile || null, rounds, apks: apks.map(({ label, version, bytes }) => ({ label, version, bytes })), rows, samples }, null, 1));
  console.log(text);
  if (process.env.GITHUB_STEP_SUMMARY) fs.appendFileSync(process.env.GITHUB_STEP_SUMMARY, text);
}

module.exports = { readWatch, readPss, stats, summarize, table, signAlike, inPage, fillHome, run };
if (require.main === module) main().catch(e => { console.error(e); process.exitCode = 1; });
