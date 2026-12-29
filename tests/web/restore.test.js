'use strict';
/* Coming back after Android stopped the app in the background: the page reports which document is on screen, and
   the phone hands it back through window.bitikRestore once the page is ready again (here: a reload = a new process,
   same storage, every old /__file/ token dead). The Android half (saved state, guards) is described in MainActivity. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('../lib/app');
const { rar4, rar5 } = require('../lib/archives');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const MIME = { '.txt': 'text/plain', '.pdf': 'application/pdf', '.docx': 'application/vnd.openxmlformats-officedocument.wordprocessingml.document', '.zip': 'application/zip' };
const NAMES = ['qidiruv.txt', 'qidiruv.pdf', 'qidiruv.docx', 'arxiv.zip', 'ichma-ich.zip', 'video.mp4', 'video.ts'];
const flip = b => { const c = Buffer.from(b); c[1] ^= 1; return c; };
const TWINS = [{ name: 'papka/bir.txt', data: 'birinchi' }, { name: 'papka/bir.txt', data: 'ikkinchi matn' }, { name: 'buzuq/xato.txt', data: 'buzilgan fayl', spoil: flip }];
const MADE = { 'egizak4.rar': rar4(TWINS), 'egizak5.rar': rar5(TWINS) };          // written here; the others are samples
/* A stream as a camera writes it, one that begins in the middle of a packet, and what else ends in .ts */
const CLIPS = {}, STREAM = fs.readFileSync(app.sample('video.ts')).subarray(0, 188 * 40);
CLIPS['kamera.mts'] = Buffer.concat(Array.from({ length: 40 }, (_, i) => Buffer.concat([Buffer.from([0, 1, 2, i]), STREAM.subarray(188 * i, 188 * (i + 1))])));
CLIPS['kesik.ts'] = STREAM.subarray(77);
CLIPS['kod.ts'] = Buffer.from('// Ğalaba\nexport const G: number = 0x47;\n'.repeat(60)); CLIPS['kichik.mts'] = Buffer.from('export {};\n'); CLIPS['bosh.ts'] = Buffer.alloc(0);
/* packets that hold nothing but letters: only the marks tell */ CLIPS['matndek.ts'] = Buffer.from(('G' + 'a'.repeat(187)).repeat(30)); CLIPS['shovqin.ts'] = Buffer.from(Array.from({ length: 4000 }, (_, i) => i * 7919 % 251));
const bytesOf = n => MADE[n] || CLIPS[n] || fs.readFileSync(app.sample(n));
let FILES;
const uriOf = name => 'content://test.files/' + name;

/* A recording bridge that also stands in for the phone's file registry: openUri answers like register() for the
   sample files (a fresh random token each time, as in a new process) and '' for anything else. */
const bridge = () => `(() => {
  const FILES = ${JSON.stringify(FILES)};
  const hex = (v, n) => v.toString(16).padStart(n, '0');
  const reg = uri => { const i = FILES.findIndex(f => f.uri === uri); if (i < 0) return '';
    const token = hex(i, 4) + hex(Math.floor(Math.random() * 2 ** 32), 8) + hex(Math.floor(Math.random() * 65536), 4), f = FILES[i];
    return JSON.stringify({ token, url: '/__file/' + token, name: f.name, mime: f.mime, size: f.size, uri }); };
  window.__calls = []; window.__reg = name => reg(${JSON.stringify(uriOf(''))} + name);
  window.BitikAndroid = new Proxy({}, { get: (t, k) => ${app.GONE} ? undefined : (...a) => { window.__calls.push([k, ...a]);
    if (k === 'openUri') return reg(a[0]); } });
})();`;

async function start() {
  if (!FILES) FILES = [...NAMES, ...Object.keys(MADE), ...Object.keys(CLIPS)].map(n => ({ name: n, uri: uriOf(n), mime: MIME[path.extname(n)] || 'application/octet-stream', size: bytesOf(n).length }));
  const page = await app.open(browser, 'index.html', { seed: bridge() });
  await page.route(/^https:\/\/appassets\.androidplatform\.net\/__file\/([0-9a-f]{16})$/, route => {
    const token = new URL(route.request().url()).pathname.slice(8), f = FILES[parseInt(token.slice(0, 4), 16)];
    route.fulfill({ status: 200, body: bytesOf(f.name), headers: { 'content-type': f.mime, 'content-security-policy': 'sandbox', 'x-content-type-options': 'nosniff' } });
  });
  return page;
}
/* the phone hands a file over (picker, recent list, another app): same path as window.bitikIncoming */
const incoming = (page, name, wait = 2500) => page.evaluate(n => window.bitikIncoming(window.__reg(n)), name).then(() => page.waitForTimeout(wait));
const reports = page => page.evaluate(() => window.__calls.filter(c => c[0] === 'setOpenDoc').map(c => c.slice(1)));
const lastReport = async page => (await reports(page)).pop();
const calls = (page, k) => page.evaluate(k => window.__calls.filter(c => c[0] === k).map(c => c.slice(1)), k);
const restore = (page, r) => page.evaluate(j => window.bitikRestore(j), typeof r === 'string' ? r : JSON.stringify(r));
const back = page => page.evaluate(() => window.bitikBack());
const shown = page => page.evaluate(() => ({ viewer: !document.querySelector('#viewer').hidden, name: document.querySelector('#vName').textContent }));
const toastShown = page => page.evaluate(() => { const t = document.querySelector('.toast'); return !!t && !t.hidden; });
/** Android stopped the app: a new process loads the page again (storage kept, tokens gone) and it says it is ready. */
async function relaunch(page) {
  await page.reload(); await page.waitForTimeout(800);
  assert.equal((await calls(page, 'ready')).length, 1, 'the page did not say it was ready');
  assert.equal((await shown(page)).viewer, false);
}

test('the page reports the document on screen (its token only) and reports nothing once it is closed', { timeout: 120000 }, async () => {
  const page = await start();
  assert.deepEqual(await reports(page), [], 'nothing is reported while no document is shown');
  await incoming(page, 'qidiruv.txt');
  const [tok, p] = await lastReport(page);
  assert.match(tok, /^[0-9a-f]{16}$/, 'the token of the file the phone handed out');
  assert.equal(p, '[]');
  assert.ok(!(await reports(page)).some(r => r.join(' ').includes('content://')), 'the page never reports an address');
  await back(page);
  assert.deepEqual(await lastReport(page), ['', '[]'], 'closing the viewer reports that nothing is open');
  // a file the phone did not hand out (no token, e.g. the browser's own file input) cannot be restored
  await app.openFile(page, 'qidiruv.txt', 1500);
  assert.deepEqual(await lastReport(page), ['', '[]']);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('inside an archive: the archive token plus the entry paths, also two archives deep; Back reports each level', { timeout: 120000 }, async () => {
  const page = await start();
  await incoming(page, 'ichma-ich.zip');
  const [tok] = await lastReport(page);
  await page.click('[data-dir="ich"]'); await page.click('li[data-file]', { timeout: 3000 }); await page.waitForTimeout(1500);
  assert.deepEqual(await lastReport(page), [tok, '["ich/arxiv.zip"]']);
  await page.locator('li[data-file]', { hasText: 'readme.txt' }).click(); await page.waitForTimeout(1500);
  assert.equal((await shown(page)).name, 'readme.txt');
  assert.deepEqual(await lastReport(page), [tok, '["ich/arxiv.zip","readme.txt"]']);
  await back(page); await page.waitForTimeout(800);
  assert.deepEqual(await lastReport(page), [tok, '["ich/arxiv.zip"]']);
  await back(page); await page.waitForTimeout(800);
  assert.deepEqual(await lastReport(page), [tok, '[]']);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a restore reopens the document through openUri, at its saved reading position', { timeout: 120000 }, async () => {
  for (const [file, y] of [['qidiruv.txt', 2500], ['qidiruv.docx', 300]]) {
    const page = await start();
    await incoming(page, file);
    await page.evaluate(y => { document.querySelector('#vbody').scrollTop = y; }, y); await page.waitForTimeout(700);
    const before = await page.evaluate(() => Math.round(document.querySelector('#vbody').scrollTop));
    assert.ok(Math.abs(before - y) < 6, file + ' scrolled');
    await relaunch(page);
    assert.equal(await restore(page, { uri: uriOf(file), path: [] }), 'opened');
    await page.waitForTimeout(2500);
    assert.deepEqual(await shown(page), { viewer: true, name: file });
    assert.deepEqual(await calls(page, 'openUri'), [[uriOf(file)]], 'opened with the same checks as the recent list');
    const top = await page.evaluate(() => Math.round(document.querySelector('#vbody').scrollTop));
    assert.ok(Math.abs(top - before) <= 6, `${file}: reading position ${top} is not near ${before}`);
    const [tok] = await lastReport(page);
    assert.match(tok, /^[0-9a-f]{16}$/, 'the new token is reported again (the old one died with the process)');
    assert.equal((await calls(page, 'restoreDone')).length, 1, 'the phone is told the restore was drawn');
    assert.equal(await toastShown(page), false);
    assert.deepEqual(page.errors, []);
    await page.context().close();
  }
});

test('a restore can reopen a file two archives deep; Back walks out through the archives', { timeout: 120000 }, async () => {
  const page = await start();
  await relaunch(page);
  assert.equal(await restore(page, { uri: uriOf('ichma-ich.zip'), path: ['ich/arxiv.zip', 'readme.txt'] }), 'opened');
  await page.waitForTimeout(3500);
  assert.equal((await shown(page)).name, 'readme.txt');
  assert.match(await app.text(page), /salom/);
  assert.equal((await calls(page, 'restoreDone')).length, 1);
  const [tok, p] = await lastReport(page);
  assert.equal(p, '["ich/arxiv.zip","readme.txt"]', 'the restored place is reported again, so it survives a second stop');
  await back(page); await page.waitForTimeout(800);
  assert.match(await app.text(page), /readme\.txt/, 'Back shows the inner archive');
  await back(page); await page.waitForTimeout(800);
  assert.match(await app.text(page), /ichma-ich\.zip › ich .*arxiv\.zip/, 'then the outer archive, in the folder the inner one is in');
  assert.deepEqual(await lastReport(page), [tok, '[]']);
  await back(page); await page.waitForTimeout(300);
  assert.match(await app.text(page), /boshqa\.txt/, 'then the top of the outer archive');
  // an entry that is no longer in the archive: the archive itself is shown, without an error
  await back(page); await page.waitForTimeout(300);
  await relaunch(page);
  assert.equal(await restore(page, { uri: uriOf('arxiv.zip'), path: ['yoq/fayl.txt'] }), 'opened');
  await page.waitForTimeout(2500);
  assert.equal((await shown(page)).name, 'arxiv.zip');
  assert.match(await app.text(page), /readme\.txt/);
  assert.equal((await calls(page, 'restoreDone')).length, 1);
  assert.deepEqual(page.errors, []);
  assert.deepEqual(page.hits, []);
  await page.context().close();
});

test('a file that can no longer be read: the page stays empty, without an error or a message', { timeout: 120000 }, async () => {
  const page = await start();
  await relaunch(page);
  for (const r of [{ uri: uriOf('ochirilgan.pdf'), path: [] }, { uri: 'file:///sdcard/x.pdf' }, { uri: 42 }, '{"uri":', 'null', '[]']) {
    assert.equal(await restore(page, r), 'gone', JSON.stringify(r));
  }
  await page.waitForTimeout(500);
  assert.equal((await shown(page)).viewer, false);
  assert.equal(await toastShown(page), false);
  assert.deepEqual(await reports(page), []);
  assert.deepEqual(await calls(page, 'restoreDone'), []);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a restore inside a RAR: the second of two files of one name', { timeout: 120000 }, async () => {
  for (const rar of Object.keys(MADE)) {
    const page = await start(), rows = () => page.locator('.arc-list li');
    await incoming(page, rar, 1200); await rows().filter({ hasText: 'papka' }).click(); await page.waitForTimeout(300);
    await rows().nth(1).click(); await page.waitForTimeout(800); assert.match(await app.text(page), /ikkinchi matn/, rar);
    const place = (await lastReport(page))[1];
    await relaunch(page); assert.equal(await restore(page, { uri: uriOf(rar), path: JSON.parse(place) }), 'opened');
    await page.waitForTimeout(1500); assert.equal((await shown(page)).name, 'bir.txt'); assert.match(await app.text(page), /ikkinchi matn/, rar + ': the other file of that name');
    assert.equal((await lastReport(page))[1], place); assert.equal(await toastShown(page), false); assert.deepEqual(page.errors, []); await page.context().close();
  }
});

test('a restore of a file that does not come out of its archive: the archive is shown, and says why', { timeout: 120000 }, async () => {
  for (const rar of Object.keys(MADE)) {
    const page = await start();
    await relaunch(page); assert.equal(await restore(page, { uri: uriOf(rar), path: ['buzuq/xato.txt'] }), 'opened');
    await page.waitForTimeout(1500); assert.equal((await shown(page)).name, rar);
    assert.equal(await toastShown(page), true, rar + ': no message'); assert.match(await page.textContent('.toast'), /Bu fayl arxiv içida buzilgan/); assert.match(await app.text(page), /xato\.txt/, 'the folder of the file');
    assert.equal((await calls(page, 'restoreDone')).length, 1); assert.deepEqual(page.errors, []); await page.context().close();
  }
});

test('a file handed over by the phone wins over a restore, also while the restore is still opening', { timeout: 120000 }, async () => {
  const page = await start();
  await relaunch(page);
  await incoming(page, 'qidiruv.txt', 1500);
  assert.equal(await restore(page, { uri: uriOf('qidiruv.pdf'), path: [] }), 'skip', 'something is already on screen');
  await page.waitForTimeout(800);
  assert.equal((await shown(page)).name, 'qidiruv.txt');
  await back(page);
  // the restore of a file deep in an archive has started; a new file arrives before it is done
  await relaunch(page);
  await page.evaluate(j => { window.bitikRestore(j); window.bitikIncoming(window.__reg('qidiruv.txt')); }, JSON.stringify({ uri: uriOf('ichma-ich.zip'), path: ['ich/arxiv.zip', 'readme.txt'] }));
  await page.waitForTimeout(3500);
  assert.equal((await shown(page)).name, 'qidiruv.txt');
  assert.match((await lastReport(page))[0], /^[0-9a-f]{16}$/);
  assert.equal((await lastReport(page))[1], '[]');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('full screen and the Word landscape toggle are not restored: the bars are back', { timeout: 120000 }, async () => {
  const page = await start();
  await incoming(page, 'qidiruv.docx');
  await page.click('#moreBtn'); await page.click('.vs-row[data-row="land"]'); await page.keyboard.press('Escape'); await page.waitForTimeout(400);
  assert.deepEqual(await calls(page, 'setLandscape'), [[true]], 'the landscape toggle did not start');
  const b = await page.locator('#vbody').boundingBox();
  await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2); await page.waitForTimeout(600);
  assert.equal(await page.evaluate(() => document.querySelector('#viewer').classList.contains('full')), true, 'full screen did not start');
  await relaunch(page);
  assert.equal(await restore(page, { uri: uriOf('qidiruv.docx'), path: [] }), 'opened');
  await page.waitForTimeout(2500);
  assert.equal((await shown(page)).viewer, true);
  assert.equal(await page.evaluate(() => document.querySelector('#viewer').classList.contains('full')), false);
  assert.deepEqual((await calls(page, 'setImmersive')).filter(a => a[0] === true), []);
  assert.deepEqual((await calls(page, 'setLandscape')).filter(a => a[0] === true), []);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('the editor: a restore goes to the editor with its draft; Back closes it', { timeout: 120000 }, async () => {
  const page = await start();
  await page.evaluate(() => localStorage.setItem('bitik.doc.v1', JSON.stringify({ html: '<p>QORALAMA MATNI</p>', S: { title: 'Mening hujjatim' } })));
  await relaunch(page);
  page.navs.length = 0;
  assert.equal(await restore(page, { editor: true }), 'editor');
  await page.waitForTimeout(2000);
  assert.deepEqual(page.navs, ['/editor.html'], 'no file and no import is named: the editor reloads its own draft');
  assert.match(await app.text(page, '#doc'), /QORALAMA MATNI/);
  assert.equal(await page.inputValue('#title'), 'Mening hujjatim');
  await page.goBack(); await page.waitForTimeout(800);
  assert.equal(new URL(page.url()).pathname, '/index.html');
  assert.equal((await shown(page)).viewer, false);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a file from another app comes back as one: closing it returns to that app', { timeout: 120000 }, async () => {
  const page = await start();
  await relaunch(page);
  assert.equal(await restore(page, { uri: uriOf('qidiruv.txt'), path: [], external: true }), 'opened');
  await page.waitForTimeout(1500);
  await back(page);
  assert.equal((await calls(page, 'finishView')).length, 1);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('a video begins by itself when it is opened, but not when it is there again: Back from the player would lead into the player', { timeout: 120000 }, async () => {
  const page = await start();
  await incoming(page, 'video.mp4', 800);
  assert.equal((await calls(page, 'playMedia')).length, 1);
  await relaunch(page);
  assert.equal(await restore(page, { uri: uriOf('video.mp4'), path: [], external: true }), 'opened');
  await page.waitForSelector('#playBtn');
  await page.waitForTimeout(500);
  assert.equal((await calls(page, 'playMedia')).length, 0);
  await page.click('#playBtn'); assert.equal((await calls(page, 'playMedia')).length, 1, 'the button does');
  await incoming(page, 'video.mp4', 800); assert.equal((await calls(page, 'playMedia')).length, 2, 'and so does the same video opened anew');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('.ts and .mts: a stream of a camera or of television is played, TypeScript is a text', { timeout: 120000 }, async () => {
  const page = await start();
  let played = 0;
  for (const name of ['video.ts', 'kamera.mts', 'kesik.ts', 'matndek.ts', 'shovqin.ts', 'bosh.ts']) {
    await incoming(page, name, 600);
    assert.equal((await calls(page, 'playMedia')).length, ++played, name); assert.equal(await page.locator('pre.src').count(), 0, name);
  }
  for (const [name, text] of [['kod.ts', /export const G: number = 0x47;/], ['kichik.mts', /export \{\};/]]) {
    await incoming(page, name, 1200);
    assert.equal((await calls(page, 'playMedia')).length, played, name); assert.equal((await shown(page)).name, name); assert.match(await page.textContent('pre.src'), text, name);
    assert.ok(await page.isVisible('#editBtn'), name);
    assert.match((await lastReport(page))[0], /^[0-9a-f]{16}$/, name);
  }
  await back(page); assert.equal((await shown(page)).viewer, false, 'one Back closes it');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});
