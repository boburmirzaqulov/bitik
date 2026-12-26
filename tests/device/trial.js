'use strict';
/* PROBE, not to be merged: native bars over the page (docs/native-migration.md, step 3.0). It judges nothing: every part says what it saw, and a part that cannot be
   carried out says so; the exit code is 0 also then. */
const path = require('node:path');
const d = require('./lib/device'), { inPage } = require('./start-time.js'), { pages } = require('./lib/nativehome');
const { PKG, MAIN, sleep, sh, adb } = d;
const FILE = 'qidiruv.pdf', ROOT = path.resolve(__dirname, '..', '..');
const say = (...a) => console.log('TRIAL', ...a);
let p, port, w, h, dp;
const PDF = s => s.has(FILE) && s.has('1 / 3') && s.has('trial pill');
const page = fn => inPage(port, fn);
const probe = cmd => page(`() => BitikAndroid.probe(${JSON.stringify(cmd)})`);
const notes = () => d.appNotes().filter(l => l.startsWith('probe ')).map(l => l.replace(/^probe \d+ /, ''));
const since = async (n, ms = 700) => { await sleep(ms); return notes().slice(n); };
const state = () => page(() => { const t = window.__bitikViewer.trial; return { zoom: window.__bitikViewer.zoom(), top: Math.round(t.top()), full: t.full(), hasFocus: document.hasFocus(), active: document.activeElement && (document.activeElement.id || document.activeElement.tagName), ...t.found() }; });
const gesture = async (strokes, ms = 600) => { const r = sh(`am broadcast -f 0x10000000 -a uz.bitik.devtest.LOOK --es strokes '${strokes.map(s => s.map(Math.round).join(',')).join(';')}' --ei ms ${ms}`); await sleep(ms + 900); return /data="true"/.test(r) ? 'sent' : 'REFUSED ' + r.slice(-120); };
async function part(name, fn) { try { say(`== ${name}`); await fn(); } catch (e) { say(`${name}: NOT CARRIED OUT: ${e.message.slice(0, 900)}`); try { d.capture('failures/trial ' + name.replace(/\W+/g, '-')); } catch { /* evidence only */ } } }

/** Bitik from the launcher's icon with the bars, and the PDF tapped in the recent list. */
async function openFile(mode, look) {
  if (port) adb(['forward', '--remove', 'tcp:' + port], { allowFail: true });
  d.home(); d.forceStop(PKG); await sleep(1500); d.clearLog();
  sh(d.launchCmd(MAIN) + ` --ei probe ${mode}${look ? ' --ez look true' : ''}`);
  const row = s => s.find(new RegExp('^qidiruv\\.pdf(?![\\w.])'));
  const s = await d.waitScreen('Home with the file', s => p.isHome(s) && s.onScreen(row(s)));
  await sleep(4000);
  d.tap(s, row(s));
  const t = await d.waitScreen('the file under the native bars', PDF, { timeout: 45000 });
  port = adb(['forward', 'tcp:0', 'localabstract:webview_devtools_remote_' + d.pidof(PKG)]).trim();
  await sleep(1500);
  return t;
}
const pill = s => s.find('trial pill').bounds;

async function touches() {
  let s = await openFile(1, false);
  const b = pill(s), y = b[1] - Math.round(50 * dp), cx = (b[0] + b[2]) >> 1, cy = (b[1] + b[3]) >> 1;
  const one = () => page(() => { document.querySelector('#vbody').scrollTop = 0; });
  await one(); let n;
  const spread = (y1, y2) => [[w * 0.42, y1, w * 0.12, y1], [w * 0.58, y2, w * 0.88, y2]];
  n = notes().length;
  say('at zoom 1: the first finger on the pill, the second on the page:', JSON.stringify(await state()), await gesture([[cx, cy, cx, cy + 4], [w * 0.3, cy - 200 * dp, w * 0.1, cy - 420 * dp]]), JSON.stringify(await state()), JSON.stringify(await since(n)));
  await one(); n = notes().length;
  say('at zoom 1: the first finger on the page, the second on the pill:', await gesture([[w * 0.3, cy - 200 * dp, w * 0.1, cy - 420 * dp], [cx, cy, cx, cy + 4]]), JSON.stringify(await state()), JSON.stringify(await since(n)));
  await one();
  say('the same movement with a finger on the empty part instead of the pill:', await gesture([[w * 0.2, cy, w * 0.2, cy + 4], [w * 0.3, cy - 200 * dp, w * 0.1, cy - 420 * dp]]), JSON.stringify(await state()));
}
async function words() {
  d.home(); d.forceStop(PKG); await sleep(1500); d.clearLog();
  sh(d.launchCmd(MAIN) + ' --ei probe 1');
  const row = s => s.find(/^qidiruv\.docx(?![\w.])/), s = await d.waitScreen('Home with the Word file', s => p.isHome(s) && s.onScreen(row(s)));
  await sleep(4000); d.tap(s, row(s));
  await d.waitScreen('the Word file under the native bars', s => s.has('qidiruv.docx') && s.has('trial more') && !p.isHome(s), { timeout: 45000 });
  await sleep(6000);
  adb(['forward', '--remove', 'tcp:' + port], { allowFail: true }); port = adb(['forward', 'tcp:0', 'localabstract:webview_devtools_remote_' + d.pidof(PKG)]).trim();
  await probe('find:on'); await sleep(2500);
  await page(() => window.__bitikViewer.trial.find('a')); await sleep(1200);
  say('Word, found, the native field with the keyboard:', JSON.stringify(await state()), 'keyboard', d.look().keyboard);
  sh('input text z'); await sleep(800); say('a letter more:', JSON.stringify(await state()));
}
async function frames() {
  await openFile(1, false); await probe('way:best');
  for (let i = 0; i < 10; i++) {
    const n = notes().length, to = i % 2 ? 'comes back' : 'goes';
    await probe('sample:full'); await sleep(600);
    sh(`input tap ${w >> 1} ${h >> 1}`);
    say(`full screen, the bar ${to}:`, JSON.stringify((await since(n, 5500)).filter(x => /^(sample|bars )/.test(x))), (await state()).full);
  }
}

/** What happens when after the tap, in ms: 8 as it is today, 7 the page without its own bar and counter and nothing native, 1 the native bars. */
async function timeline() {
  const row = s => s.find(/^qidiruv\.pdf(?![\w.])/);
  for (let i = 0; i < 6; i++) for (const mode of i % 2 ? [1, 7, 8] : [8, 7, 1]) {
    d.home(); d.forceStop(PKG); await sleep(1500); d.clearLog();
    sh(d.launchCmd(MAIN) + ` --ei probe ${mode} --ez look true`);
    const s = await d.waitScreen('Home with the file', s => p.isHome(s) && s.onScreen(row(s)));
    await sleep(7000); d.tap(s, row(s)); await sleep(8000);
    const l = d.appNotes().map(x => x.match(/^probe (\d+) (.*)/)).filter(Boolean).map(m => [+m[1], m[2]]), t0 = (l.find(x => x[1] === 'opening') || [0])[0];
    say(`timeline, mode ${mode}:`, l.filter(x => x[0] >= t0 && /^(asked|home is|a page of|sample|bar drawn)/.test(x[1])).map(x => `${x[0] - t0} ${x[1].replace(/ from (\d+)/, (a, n) => ' +' + (n - t0))}`).join('; '));
  }
}

(async () => {
  const env = await d.prepareDevice({ bitikApk: process.env.BITIK_APK || path.join(ROOT, 'Bitik-sinov.apk'), callerApk: path.join(__dirname, 'out', 'caller.apk'), readerApk: path.join(__dirname, 'out', 'reader.apk') });
  p = pages(env.locale); dp = d.density();
  [, w, h] = sh('wm size').match(/(\d+)x(\d+)\s*$/).map(Number);
  say(`API ${env.sdk}, WebView ${env.webview}, ${w}x${h}, density ${dp}`);
  await d.reset(); await p.enter();
  d.sendFromCaller(FILE, { persist: true });
  await d.waitScreen('the file from the other app', s => s.has(FILE) && s.has('1 / 3'));
  d.back(); await d.waitResumed(d.CALLER);
  d.sendFromCaller('qidiruv.docx', { persist: true }); await d.waitScreen('the Word file from the other app', s => s.has('qidiruv.docx')); await sleep(5000);
  d.home(); await sleep(8000);
  await part('touches', touches); await part('words', words); await part('frames', frames); d.readerOff(); await part('timeline', async () => { await timeline(); });
  say('problems in the log:', JSON.stringify(d.problems(d.readLog())).slice(0, 1500));
})().catch(e => say('NOT CARRIED OUT: ' + e.stack)).finally(() => { try { d.readerOff(); } catch { /* the emulator goes anyway */ } });
