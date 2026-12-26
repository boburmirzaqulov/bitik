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
  say(`pill ${b}, empty place at y ${y} (the view is 160 dp high)`, JSON.stringify(await state()), JSON.stringify(notes()));
  sh(`input swipe ${w >> 1} ${y} ${w >> 1} ${y - Math.round(250 * dp)} 400`); await sleep(1200);
  say('after a swipe from the empty part', JSON.stringify(await state()));
  sh(`input tap ${w >> 2} ${y}`); await sleep(1200);
  say('after a tap on the empty part (full must be true)', JSON.stringify(await state()));
  sh(`input tap ${w >> 1} ${h >> 1}`); await sleep(1500);
  say('after a tap on the page (full must be false)', JSON.stringify(await state()));
  let n = notes().length;
  sh(`input tap ${cx} ${cy}`);
  say('a tap on the pill:', JSON.stringify(await since(n)), JSON.stringify(await state()));
  const spread = (y1, y2) => [[w * 0.42, y1, w * 0.12, y1], [w * 0.58, y2, w * 0.88, y2]];
  say('pinch, both fingers on the empty part:', await gesture(spread(y, y)), JSON.stringify(await state()));
  await page(() => { document.querySelector('#vbody').scrollLeft = 0; });
  say('pinch, one finger on the empty part and one on the page:', await gesture([[w * 0.5, y, w * 0.5, y + 10 * dp], [w * 0.5, y - 150 * dp, w * 0.5, y - 400 * dp]]), JSON.stringify(await state()));
  n = notes().length;
  say('pinch, the first finger on the pill:', await gesture([[cx, cy, cx, cy + 4], [w * 0.3, cy - 200 * dp, w * 0.1, cy - 420 * dp]]), JSON.stringify(await state()), JSON.stringify(await since(n)));
  n = notes().length;
  say('pinch, the second finger on the pill:', await gesture([[w * 0.3, cy - 200 * dp, w * 0.1, cy - 420 * dp], [cx, cy, cx, cy + 4]]), JSON.stringify(await state()), JSON.stringify(await since(n)));
  say('a swipe that begins on the pill:'); const was = await state();
  sh(`input swipe ${cx} ${cy} ${cx} ${cy - Math.round(200 * dp)} 400`); await sleep(1000);
  say(`  top ${was.top} -> ${(await state()).top}`, JSON.stringify(await since(n)));
}

async function order() {
  await openFile(1, false);
  const show = s => s.nodes.filter(n => n.pkg === PKG && ((n.text || n.desc).trim() || n.before || n.after || /WebView/.test(n.cls)))
    .map(n => `${n.cls.replace(/.*\./, '')} "${(n.text || n.desc).trim().slice(0, 24)}"${n.before ? ' BEFORE<' + n.before + '>' : ''}${n.after ? ' AFTER<' + n.after + '>' : ''}`);
  for (const how of ['none', 'bars', 'page', 'room']) {
    await probe('order:' + how); await sleep(1500);
    say(`reader, ${how}:`, show(d.look()).join(' | '));
  }
  await probe('order:none');
}

async function tabs() {
  await openFile(1, false);
  const n = notes().length, seen = [];
  for (let i = 0; i < 9; i++) { sh('input keyevent 61'); await sleep(500); const l = notes().slice(n).filter(x => x.startsWith('focus ')), s = await state(); seen.push(`${(l[l.length - 1] || 'focus ?').slice(6)}${s.hasFocus ? '(' + s.active + ')' : ''}`); }
  say('Tab, one after the other:', seen.join(' > '));
}

async function field() {
  await openFile(1, false);
  let n = notes().length;
  await probe('find:on');
  await d.waitFor('the keyboard', () => { const s = d.look(); return s && s.keyboard || new d.Miss('no keyboard'); }, { timeout: 15000 }).catch(e => say('no keyboard by itself: ' + e.message.slice(0, 80)));
  say('field shown:', JSON.stringify(await since(n)), JSON.stringify(await state()));
  sh('input text matn'); await probe('word'); say('after typing:', JSON.stringify(await since(n)));
  for (const q of ['a', 'qidiruv']) {
    await page(`() => window.__bitikViewer.trial.find(${JSON.stringify(q)})`); await sleep(800);
    say(`found in the page for ${q.length} letters:`, JSON.stringify(await state()), 'keyboard', d.look().keyboard);
  }
  await page(() => window.__bitikViewer.trial.find('a')); await page(() => window.__bitikViewer.trial.step(1)); await sleep(800);
  sh('input text z'); await sleep(500); n = notes().length; await probe('word');
  say('a step on and a letter more:', JSON.stringify(await state()), JSON.stringify(await since(n)), 'keyboard', d.look().keyboard);
  d.back(); await sleep(1000);
  say('Back closed the keyboard:', JSON.stringify(await state()), 'keyboard', d.look().keyboard);
}

async function frames() {
  for (let i = 0; i < 4; i++) { await openFile(1, true); say('open, bars made early:', JSON.stringify((await since(0, 3000)).filter(l => /^(sample|bars made|bar drawn|top is|strip is)/.test(l)))); }
  for (let i = 0; i < 4; i++) { await openFile(2, true); say('open, bars made at the tap:', JSON.stringify((await since(0, 3000)).filter(l => /^(sample|bars made|bar drawn|top is|strip is)/.test(l)))); }
  for (const way of ['at once', 'visual']) {
    await probe('way:' + way);
    for (let i = 0; i < 6; i++) {
      const n = notes().length, to = i % 2 ? 'comes back' : 'goes';
      await probe('sample:full'); await sleep(600);
      sh(`input tap ${w >> 1} ${h >> 1}`);
      const l = await since(n, 5500);
      say(`full screen, ${way}, the bar ${to}:`, JSON.stringify(l.filter(x => /^(sample|bars )/.test(x))), (await state()).full);
    }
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
  d.home(); await sleep(8000);
  await part('touches', touches); await part('reader order', order); await part('Tab', tabs); await part('field', field); await part('frames', frames);
  say('problems in the log:', JSON.stringify(d.problems()).slice(0, 1500));
})().catch(e => say('NOT CARRIED OUT: ' + e.stack)).finally(() => { try { d.readerOff(); } catch { /* the emulator goes anyway */ } });
