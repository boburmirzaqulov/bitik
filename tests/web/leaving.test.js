'use strict';
/* A document that was left while it was still being read or drawn (Back, another file) must not come back over the next one: up to 3.14.0 its viewer
   went on after its wait and drew, named and measured on whatever was on the screen by then.
   Every wait counts, not only the reading of the file. So the page of these tests is the real one with one change: each `await` of its script can be
   held. For each kind of file: open it and note which waits its viewer comes to; then for each of them open it again, stop there, go somewhere else,
   let it go on, and compare. The screen has to be what it is without that file, nothing may be in the error journal, and no object URL or worker
   may be left. A new viewer needs a line in KINDS, a new `await` in an old one needs nothing. */
const { test, describe, before, after } = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const app = require('../lib/app');
const parser = require('../lib/parser');
const { openNative } = require('../lib/native');
const { rar5, zip, sevenZip, tar } = require('../lib/archives');

let browser, held;
before(async () => { app.requireBuild(); browser = await app.launch(); held = heldPage(); });
after(async () => { await browser.close(); });

/** index.html, where `await x` is `await __at('line', x)`; its hash in the policy is that of the new script. */
function heldPage() {
  const html = fs.readFileSync(path.join(app.ASSETS, 'index.html'), 'utf8'), [, js] = /<script>([^]*?)<\/script>/.exec(html), from = html.slice(0, html.indexOf(js)).split('\n').length - 1;
  const hash = s => 'sha256-' + crypto.createHash('sha256').update(s).digest('base64');
  const put = []; for (const [at, a, b] of parser.awaits(js)) { const line = from + js.slice(0, at).split('\n').length, n = put.filter(p => p[2] === line).length; put.push([a, `__at('${line}${n ? '.' + n : ''}', `, line], [b, ')']); }
  let out = js; put.map((p, i) => [...p, i]).sort((x, y) => y[0] - x[0] || (x[1] === ')') - (y[1] === ')') || y[3] - x[3]).forEach(([i, s]) => { out = out.slice(0, i) + s + out.slice(i); });
  assert.ok(put.length > 200 && html.includes(hash(js)));
  return html.replace(js, () => out).replace(hash(js), hash(out));
}
const SEED = `(() => {
  const H = window.__held = { hits: [], stop: null, on: false, go: null };
  window.__at = async (n, x) => {
    let v, bad = false; try { v = await x; } catch (e) { v = e; bad = true; }
    if (!H.hits.includes(n)) H.hits.push(n);
    if (H.stop === n) { H.stop = null; H.on = true; await new Promise(ok => { H.go = ok; }); }
    if (bad) throw v; return v;
  };
  const urls = H.urls = new Set(), make = URL.createObjectURL, drop = URL.revokeObjectURL;
  URL.createObjectURL = b => { const u = make.call(URL, b); urls.add(u); return u; }; URL.revokeObjectURL = u => { urls.delete(u); drop.call(URL, u); };
  const workers = H.workers = new Set(); window.Worker = new Proxy(Worker, { construct(W, a) { const w = new W(...a), end = w.terminate; workers.add(String(a[0])); w.terminate = function () { workers.delete(String(a[0])); return end.call(w); }; return w; } });
})();`;

/* ---------- the files ---------- */
const S = n => fs.readFileSync(app.sample(n)), X = '<?xml version="1.0" encoding="UTF-8"?>', O = 'urn:oasis:names:tc:opendocument:xmlns:';
const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
const odf = body => zip([{ name: 'Pictures/a.png', data: png }, { name: 'content.xml', deflate: true, data: `${X}<office:document-content xmlns:office="${O}office:1.0" xmlns:text="${O}text:1.0" xmlns:table="${O}table:1.0" xmlns:draw="${O}drawing:1.0" xmlns:xlink="http://www.w3.org/1999/xlink"><office:body>${body}</office:body></office:document-content>` }]);
const picture = '<draw:frame><draw:image xlink:href="Pictures/a.png"/></draw:frame>';
const wav = () => { const n = 8000, b = Buffer.alloc(44 + n, 128); b.write('RIFF', 0); b.writeUInt32LE(36 + n, 4); b.write('WAVEfmt ', 8); b.writeUInt32LE(16, 16); b.writeUInt16LE(1, 20); b.writeUInt16LE(1, 22); b.writeUInt32LE(8000, 24); b.writeUInt32LE(8000, 28); b.writeUInt16LE(1, 32); b.writeUInt16LE(8, 34); b.write('data', 36); b.writeUInt32LE(n, 40); return b; };
/** A file of the old Office: a compound file with these streams, by the library that reads it. */
const ole = streams => { const { CFB } = require(path.join(app.ASSETS, 'xlsx.full.min.js')), c = CFB.utils.cfb_new(); for (const [n, b] of streams) CFB.utils.cfb_add(c, '/' + n, b); return Buffer.from(CFB.write(c, { type: 'buffer' })); };
function oldWord(text) {
  const t = Buffer.from(text.replace(/\n/g, '\r'), 'latin1'), wd = Buffer.alloc(2048 + t.length); wd.writeUInt16LE(0xA5EC, 0); wd.writeInt32LE(t.length, 0x4C); wd.writeUInt32LE(0, 0x1A2); wd.writeUInt32LE(21, 0x1A6); t.copy(wd, 2048);
  const tb = Buffer.alloc(4096); tb[0] = 2; tb.writeUInt32LE(16, 1); tb.writeUInt32LE(0, 5); tb.writeUInt32LE(t.length, 9); tb.writeUInt32LE((2048 * 2 | 0x40000000) >>> 0, 15);
  return ole([['WordDocument', wd], ['0Table', tb]]);
}
function oldSlides(text) { const t = Buffer.from(text, 'latin1'), rec = (ver, type, b) => { const h = Buffer.alloc(8); h.writeUInt16LE(ver, 0); h.writeUInt16LE(type, 2); h.writeUInt32LE(b.length, 4); return Buffer.concat([h, b]); }; return ole([['PowerPoint Document', Buffer.concat([rec(15, 0x03EE, rec(0, 0x0FA8, t)), Buffer.alloc(4096)])]]); }
const mht = Buffer.from('MIME-Version: 1.0\r\nContent-Type: multipart/related; boundary="BB"\r\n\r\n--BB\r\nContent-Type: text/html; charset="utf-8"\r\n\r\n<html><body><p>arxiv sahifa</p><img src="a.png"></body></html>\r\n--BB\r\nContent-Type: image/png\r\nContent-Transfer-Encoding: base64\r\nContent-Location: a.png\r\n\r\n' + png.toString('base64') + '\r\n--BB--\r\n');
const inside = [{ name: 'papka/ichki.txt', data: 'arxivdagi matn' }, { name: 'ikki.txt', data: 'yana matn' }], locked = inside.map(e => ({ ...e, pw: 'sir' }));
const enter = pw => async page => { await page.fill('#pwIn', pw); await page.click('#pwForm button'); };
const tap = name => page => page.locator('.arc-list li', { hasText: name }).first().click();
/* name, bytes, and what is done once it is there: its waits count too. drawn: what the screen has to show at the end, so that a file that only gives an error is noticed */
const KINDS = {
  docx: ['a.docx', () => S('oqish.docx'), '.docxhost section'],
  'docx in .doc': ['a.doc', () => S('qidiruv.docx'), '.docxhost section'],
  doc: ['a.doc', () => oldWord('Eski hujjat\nikkinçi satr'.replace('ç', 'c')), '.paper p'],
  'html in .doc': ['a.doc', () => S('lex.doc'), '.paper.wdoc'],
  'mht in .doc': ['a.doc', () => mht, '.paper.wdoc img'],
  'text in .doc': ['a.doc', () => Buffer.from('oddiy matn\n'.repeat(20)), '.code'],
  rtf: ['a.rtf', () => S('xat.rtf'), '.paper'],
  odt: ['a.odt', () => odf(`<office:text><text:p>salom ${picture}</text:p><text:p>${picture}</text:p></office:text>`), '.paper img'],
  odp: ['a.odp', () => odf(`<office:presentation><draw:page><text:p>slayd ${picture}</text:p></draw:page></office:presentation>`), '.slide-card img'],
  pptx: ['a.pptx', () => S('taqdimot.pptx'), '.pptx-preview-slide-wrapper'],
  ppt: ['a.ppt', () => oldSlides('Eski slayd'), '.slide-card'],
  xlsx: ['a.xlsx', () => S('kop-varaq.xlsx'), 'table.grid'],
  csv: ['a.csv', () => Buffer.from('ism;soni\nolma;5\n'), 'table.grid'],
  text: ['a.txt', () => S('qidiruv.txt'), '.code'],
  'a long text': ['a.log', () => Buffer.from('uzun matn satri\n'.repeat(300000)), '.note'],
  json: ['a.json', () => S('data.json'), '.code'],
  html: ['a.html', () => Buffer.from('<p>sahifa'), 'iframe'],
  photo: ['a.jpg', () => S('foto-kichik.jpg'), '#stage #pic'],
  'a large photo': ['a.jpg', () => S('foto-katta.jpg'), '#stage canvas#pic'],
  'no photo': ['a.png', () => Buffer.from('bu rasm emas'), '.info-card'],
  audio: ['a.wav', wav, '#aud'],
  'no video': ['a.mp4', () => Buffer.from('bu video emas'), '.info-card'],
  pdf: ['a.pdf', () => S('kitob.pdf'), '.pdfpage canvas'],
  'a locked pdf': ['a.pdf', () => S('parol.pdf'), '.pdfpage canvas', enter('1234')],
  'a locked pdf, a wrong password': ['a.pdf', () => S('parol.pdf'), '#pwForm', enter('xato')],
  'a broken pdf': ['a.pdf', () => Buffer.from('%PDF-1.4 buzuq'), '.info-card'],
  vsdx: ['a.vsdx', () => zip([1, 2].map(n => ({ name: `visio/pages/page${n}.xml`, data: `${X}<P xmlns="u"><Text>shakl ${n}</Text></P>` }))), '.slide-card'],
  xps: ['a.xps', () => zip([1, 2].map(n => ({ name: `Documents/1/Pages/${n}.fpage`, data: `${X}<P xmlns="u"><Glyphs UnicodeString="bet ${n}"/></P>` }))), '.slide-card'],
  unknown: ['a.xyz', () => Buffer.from([0, 1, 2, 3, 0, 5, 6, 255]), '.info-card'],
  'text of an unknown kind': ['a.xyz', () => Buffer.from('matn ekan\n'.repeat(9)), '.code'],
  zip: ['a.zip', () => zip(inside), '.arc-list li'],
  'a file in a zip': ['a.zip', () => zip(inside), '.code', tap('ikki.txt')],
  'a sheet in a zip': ['a.zip', () => zip([{ name: 'j.xlsx', data: S('normal.xlsx') }]), 'table.grid', tap('j.xlsx')],
  'a broken file in a zip': ['a.zip', () => zip([{ name: 'ikki.txt', data: 'matn '.repeat(99), deflate: true, spoil: b => { b[4] ^= 255; return b; } }]), '.arc-list li', tap('ikki.txt')],
  'a locked zip': ['a.zip', () => zip(locked.map(e => ({ ...e, enc: 'aes' }))), '.arc-list li', enter('sir')],
  rar: ['a.rar', () => rar5(inside), '.arc-list li'],
  'a file in a rar': ['a.rar', () => rar5(inside), '.code', tap('ikki.txt')],
  'a locked rar': ['a.rar', () => rar5(locked, { headerPw: 'sir' }), '.arc-list li', enter('sir')],
  '7z': ['a.7z', () => sevenZip(inside), '.arc-list li'],
  tar: ['a.tar', () => tar(inside), '.arc-list li'],
  'tar.gz': ['a.tar.gz', () => require('node:zlib').gzipSync(tar(inside)), '.arc-list li'],
  gz: ['a.txt.gz', () => require('node:zlib').gzipSync('yakka fayl\n'.repeat(50)), '.code'],
  'a broken gz': ['a.txt.gz', () => Buffer.concat([require('node:zlib').gzipSync('yakka fayl'), Buffer.from('ortiqça')]).subarray(0, 20), '.info-card'],
};
const NEXT = { name: 'keyingi.txt', mimeType: 'text/plain', buffer: Buffer.from('keyingi hujjat\n'.repeat(120)) };

/* ---------- the screen, in words ---------- */
const screen = () => {
  const q = s => document.querySelector(s), all = s => document.querySelectorAll(s).length, v = q('#viewer'), box = q('#vbody');
  const s = { home: !q('#home').hidden, viewer: !v.hidden };
  if (v.hidden) return { ...s, body: box.innerHTML, foot: q('#vfoot').innerHTML, bars: all('.rdbar,.cellbar,.editbar,.pgwrap') };
  const shape = {}; box.querySelectorAll('*').forEach(e => { const k = e.tagName + '.' + e.className; shape[k] = (shape[k] || 0) + 1; });
  q('#moreBtn').click(); const menu = [...document.querySelectorAll('.vsheet [data-row]')].map(b => b.textContent.trim()); window.bitikBack();
  return { ...s, name: q('#vName').textContent, facts: q('#vMeta').textContent, tag: q('#vTag').textContent, photo: v.classList.contains('photo'), full: v.classList.contains('full'),
    edit: [q('#editBtn').hidden, q('#editBtn').className, q('#editLbl').textContent], foot: [q('#vfoot').hidden, q('#vfoot').innerHTML], bars: all('.rdbar,.cellbar,.editbar,.pgwrap'), dialogs: all('.dlg-back'),
    shape, text: box.innerText.slice(0, 3000), zoom: __bitikViewer.zoom(), scale: q('#zin') && q('#zin').style.zoom, menu };
};
const settled = async page => { await page.waitForFunction(() => !document.querySelector('#vbody .loading'), null, { timeout: 30000 }); await page.waitForTimeout(150); };
const journal = page => page.evaluate(() => { const e = window.BitikErr ? BitikErr.entries() : []; if (window.BitikErr) BitikErr.clear(); return e.map(x => `${x.w} ${x.e} ${x.m}`); });
const left = page => page.evaluate(() => ({ urls: __held.urls.size, workers: [...__held.workers] }));
const goHome = async page => { for (let i = 0; i < 4 && await page.evaluate(() => !document.querySelector('#viewer').hidden && (window.bitikBack(), true)); i++) await page.waitForTimeout(60); await page.waitForTimeout(60); };

const openHeld = (seed = '') => app.open(browser, 'index.html', { seed: SEED + seed, before: ctx => ctx.route(/\/index\.html$/, r => r.fulfill({ status: 200, body: held, headers: { 'content-type': 'text/html; charset=utf-8' } })) });

async function leaveEverywhere(kind) {
  const [name, make, drawn, then] = KINDS[kind], file = { name, mimeType: '', buffer: make() }, wrong = [];
  const page = await openHeld();
  const open = async stop => {
    await page.evaluate(s => { __held.stop = s; __held.on = false; __held.hits.length = 0; }, stop);
    await page.setInputFiles('#fileIn', file);
    const stopped = () => page.waitForFunction(() => __held.on || !document.querySelector('#vbody .loading'), null, { timeout: 30000 }).then(() => page.evaluate(() => __held.on));
    if (then && !await stopped()) { await page.waitForTimeout(60); if (!await page.evaluate(() => __held.on)) await then(page); }
    await page.waitForFunction(() => __held.on || !document.querySelector('#vbody .loading'), null, { timeout: 30000 });
    if (!stop) { await settled(page); return false; }
    const on = await page.waitForFunction(() => __held.on, null, { timeout: 5000 }).then(() => true, () => false);          // some waits come after the loading sign has gone
    await journal(page); page.errors.length = 0;          // what went wrong while it was on the screen is told rightly
    return on;
  };
  await page.setInputFiles('#fileIn', NEXT); await settled(page); const alone = await page.evaluate(screen); assert.ok(alone.menu.length > 1, 'the menu is not read'); await goHome(page); const home = await page.evaluate(screen);
  await open(null); if (drawn.includes('canvas')) await page.waitForSelector(drawn, { timeout: 20000 }); assert.ok(await page.locator(drawn).count(), `${kind}: not drawn at all: ` + await app.text(page));
  await goHome(page);
  const rest = await left(page); if (rest.urls || rest.workers.length) wrong.push(`${kind}, closed when it was drawn: ${JSON.stringify(rest)}`);
  await open(null); const hits = await page.evaluate(() => [...__held.hits]); await goHome(page); assert.ok(hits.length > 1, kind + ': no waits seen');          // the second time: a library is loaded once
  await page.evaluate(() => { __held.urls.clear(); __held.workers.clear(); }); await journal(page); page.errors.length = 0;
  for (const hit of hits) for (const way of ['another file', 'Back']) {
    const at = `${kind}, stopped at line ${hit}, ${way}: `;
    if (!await open(hit)) { wrong.push(at + 'the viewer did not come to it again'); await goHome(page); continue; }
    if (way === 'Back') { await goHome(page); await page.evaluate(() => __held.go()); await page.waitForTimeout(200); }
    else { await page.setInputFiles('#fileIn', NEXT); await settled(page); await page.evaluate(() => __held.go()); await page.waitForTimeout(250); }
    const now = await page.evaluate(screen), was = way === 'Back' ? home : alone, differs = Object.keys(was).filter(k => JSON.stringify(was[k]) !== JSON.stringify(now[k]));
    if (differs.length) wrong.push(at + differs.map(k => `${k} ${JSON.stringify(now[k]).slice(0, 90)}`).join('; '));
    await goHome(page);
    const j = await journal(page), l = await left(page); if (j.length) wrong.push(at + 'journal: ' + j.join(' | ')); if (l.urls || l.workers.length) wrong.push(at + 'left behind: ' + JSON.stringify(l));
    if (page.errors.length) wrong.push(at + 'errors: ' + page.errors.join(' | ').slice(0, 200));
    page.errors.length = 0; await page.evaluate(() => { __held.urls.clear(); __held.workers.clear(); });
  }
  await page.context().close();
  return { waits: hits.length, wrong };
}
describe('a viewer that was left never touches the next document', { concurrency: 4 }, () => {
  for (const kind of Object.keys(KINDS)) test(kind, { timeout: 240000 }, async t => {
    const { waits, wrong } = await leaveEverywhere(kind); t.diagnostic(waits + ' waits');
    assert.deepEqual(wrong, []);
  });
});

/* ---------- what somebody could lose by it ---------- */
/** A page with the stand-in for the phone, a slow file already asked for: `slow` is read only when go() is called. */
async function twoFiles(opts = {}) {
  const n = await openNative(browser, { ...opts, seed: `(() => { const f = window.fetch, G = window.__gate = { on: false, open: null }; window.fetch = async (u, o) => { const r = await f(u, o); if (String(u).includes('#slow')) { G.on = true; await new Promise(ok => { G.open = ok; }); } return r; }; })();` + (opts.seed || '') });
  await n.page.evaluate(() => { window.__said = []; const real = BitikAndroid; window.__real = real; for (const k of ['saveFile', 'share', 'openWith']) Object.getPrototypeOf(real) && (real[k] = (...a) => window.__said.push([k, ...a])); });
  const give = (name, buffer, more = {}) => n.page.evaluate(([name, b64, more]) => { const u = Uint8Array.from(atob(b64), c => c.charCodeAt(0)); window.bitikPicked({ url: URL.createObjectURL(new Blob([u])) + (more.slow ? '#slow' : ''), name, size: u.length, uri: 'content://test.files/' + name, token: 'aaaaaaaaaaaaaaaa', ...more }); }, [name, buffer.toString('base64'), more]);
  return { ...n, give, slow: async (name, buffer) => { await give(name, buffer, { slow: true }); await n.page.waitForFunction(() => __gate.on); }, go: async () => { await n.page.evaluate(() => __gate.open()); await n.page.waitForTimeout(400); } };
}
const table = word => Buffer.from(`ism;soni\n${word};5\n`), rich = word => Buffer.from(`{\\rtf1 ${Array(80).fill(word + '\\par').join('\n')}}`), said = page => page.evaluate(() => window.__said);

test('the edit button and "save" work on the document that is on the screen, never on one that was left', { timeout: 60000 }, async () => {
  for (const back of [true, false]) {
    const { page, give, slow, go } = await twoFiles(); await slow('birinchi.csv', table('BIRINCHI')); if (back) await page.evaluate(() => window.bitikBack());
    await give('ikkinchi.csv', table('IKKINCHI')); await settled(page); await go();
    await page.click('#editBtn'); await page.click('td[data-a="B2"]'); await page.fill('#cellIn', '7'); await page.click('#cellOk'); await page.click('#editBtn'); await page.waitForFunction(() => window.__said.length);
    const [[, name, , b64]] = await said(page), text = Buffer.from(b64, 'base64').toString();
    assert.equal(name, 'ikkinchi.csv'); assert.match(text, /IKKINCHI[;,]7/); assert.doesNotMatch(text, /BIRINCHI/);
    await page.context().close();
  }
});
test('the editor is given the text of the document whose name it gets', { timeout: 60000 }, async () => {
  const { page, give, slow, go } = await twoFiles(); await slow('birinchi.rtf', rich('BIRINCHI')); await page.evaluate(() => window.bitikBack());
  await give('ikkinchi.rtf', rich('IKKINCHI')); await settled(page); await go();
  await page.route(/editor\.html/, r => r.fulfill({ status: 204, body: '' })); await page.click('#editBtn'); await page.waitForTimeout(100);
  const got = await page.evaluate(() => JSON.parse(sessionStorage.getItem('bitik.import'))); assert.equal(got.name, 'ikkinchi'); assert.match(got.html, /IKKINCHI/); assert.doesNotMatch(got.html, /BIRINCHI/);
  await page.context().close();
});
test('an answer that a file was saved is about that file: the next one keeps its unsaved changes and stays open', { timeout: 60000 }, async () => {
  const { page, give } = await twoFiles(), edit = async v => { await page.click('td[data-a="B2"]'); await page.fill('#cellIn', v); await page.click('#cellOk'); };
  await give('birinchi.csv', table('BIRINCHI')); await settled(page); await page.click('#editBtn'); await edit('7'); await page.evaluate(() => window.bitikBack()); await page.locator('.dlg-back .btn.primary').click(); await page.waitForFunction(() => window.__said.length);
  await give('ikkinchi.csv', table('IKKINCHI')); await page.getByText('Saqlamasdan çiqiş').click(); await settled(page); await page.click('#editBtn'); await edit('9');
  await page.evaluate(() => window.bitikSaved(true, 'birinchi.csv')); await page.waitForTimeout(100);
  assert.equal(await page.locator('#viewer').isVisible(), true); assert.equal(await page.textContent('#vName'), 'ikkinchi.csv');
  await page.evaluate(() => window.bitikBack()); assert.match(await page.textContent('.dlg-back'), /saqlanmagan/);
  await give('uchinchi.csv', table('UCHINCHI')); await page.getByText('Saqlamasdan çiqiş').click(); await settled(page); assert.equal(await page.locator('.dlg-back').count(), 0, 'the question goes with the document it is about');
  await page.context().close();
});
test('the reading position and the cover that are kept are those of the document itself', { timeout: 60000 }, async () => {
  const text = Buffer.from('ikkinchi hujjat\n'.repeat(400)), dark = Buffer.from(`<html><body>${'<p style="background:#000;color:#000;height:90px">BIRINCHI</p>'.repeat(40)}</body></html>`);
  const fav = `localStorage.setItem('bitik.fav.v1', JSON.stringify([{ id: 'f1', uri: 'content://test.files/ikkinchi.txt', src: '', name: 'ikkinchi.txt', mime: '', size: ${text.length}, t: 1, copied: false }]));`, key = 'ikkinchi.txt|' + text.length;
  const run = async other => {
    const { page, give, slow, go, store } = await twoFiles({ seed: `if (!localStorage.getItem('bitik.fav.v1')) ${fav}` });
    if (other) { await slow('birinchi.doc', dark); await page.evaluate(() => window.bitikBack()); }
    await give('ikkinchi.txt', text); await settled(page); if (other) await go();
    await page.waitForFunction(k => window.BitikThumbs.src(k), key, { timeout: 15000 });
    await page.evaluate(() => { const v = document.querySelector('#vbody'); v.scrollTop = 1000; }); await page.waitForTimeout(500);
    const at = await page.evaluate(k => JSON.parse(localStorage.getItem('bitik.pos.v1'))[k], key); await page.context().close();
    return { cover: [...store.values()].map(v => v.bytes.toString('base64')), y: at && at.y };
  };
  assert.deepEqual(await run(true), await run(false));
});
test('a favourite that is still being made is not the next file of the archive', { timeout: 60000 }, async () => {
  const { page, give } = await twoFiles();
  await page.evaluate(() => { BitikAndroid.favSaveBlob = (name, mime, b64, id) => { window.__done = () => window.bitikCb(id, JSON.stringify({ uri: 'content://uz.bitik.muharrir.fav/x1/' + name, name, copied: true })); }; });
  await give('a.zip', zip([{ name: 'bir.txt', data: 'birinchi' }, { name: 'ikki.txt', data: 'ikkinchi' }]), { uri: undefined, token: undefined }); await settled(page);
  await tap('bir.txt')(page); await settled(page); await page.click('#moreBtn'); await page.getByText('Tanlanganlarga qöşiş').click(); await page.getByText('Saqlaş', { exact: true }).click(); await page.waitForFunction(() => window.__done);
  await page.evaluate(() => window.bitikBack()); await settled(page); await tap('ikki.txt')(page); await settled(page); await page.evaluate(() => window.__done()); await page.waitForTimeout(150);
  await page.click('#moreBtn'); assert.equal(await page.getByText('Tanlanganlarga qöşiş').count(), 1, 'the second file is no favourite');
  await page.context().close();
});
test('a Word document that was left takes nothing from the one that is still being drawn', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: `{ let d, own; window.__ends = []; Object.defineProperty(window, 'docx', { configurable: true, set(v) { d = v; }, get() { if (!own && d && d.renderAsync) { const draw = d.renderAsync; own = { ...d, renderAsync: async (...a) => { const r = await draw(...a), no = window.__n = (window.__n || 0) + 1; setTimeout(Object.assign(() => { (window.__ran = window.__ran || []).push(no); }, { toString: () => '100pt' }), 500); await new Promise(ok => { window.__ends[no] = ok; }); return r; } }; } return own || d; } }); }` });
  const file = name => ({ name, mimeType: '', buffer: S('qidiruv.docx') }), drawn = n => page.waitForFunction(n => window.__ends[n], n);
  await page.setInputFiles('#fileIn', file('a.docx')); await drawn(1); await back(page); await page.setInputFiles('#fileIn', file('b.docx')); await drawn(2);
  await page.evaluate(() => window.__ends[1]()); await page.waitForTimeout(100); await page.evaluate(() => window.__ends[2]()); await settled(page);
  assert.ok((await page.evaluate(() => window.__ran || [])).includes(2), 'its tab stops are measured');
  await page.context().close();
});
test('two Word documents drawn at once: the tab stops of the one that stays are measured, and the clock is given back', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: `window.__clock = window.setTimeout; { let d, own; Object.defineProperty(window, 'docx', { configurable: true, set(v) { d = v; }, get() { if (!own && d && d.renderAsync) { const draw = d.renderAsync; own = { ...d, renderAsync: async (...a) => { const r = await draw(...a), f = Object.assign(() => { (window.__ran = window.__ran || []).push(f.no); }, { no: window.__n = (window.__n || 0) + 1, toString: () => '100pt' }); setTimeout(f, 500); if (f.no === 1) await new Promise(ok => { window.__first = ok; }); return r; } }; } return own || d; } }); }` });
  const file = name => ({ name, mimeType: '', buffer: S('qidiruv.docx') });
  await page.setInputFiles('#fileIn', file('a.docx')); await page.waitForFunction(() => window.__first); await page.evaluate(() => window.bitikBack());
  await page.setInputFiles('#fileIn', file('b.docx')); await settled(page); assert.ok((await page.evaluate(() => window.__ran)).includes(2));
  await page.evaluate(() => window.__first()); await page.waitForTimeout(100); assert.equal(await page.evaluate(() => window.setTimeout === window.__clock), true); assert.equal(await page.locator('.docxhost').count(), 1);
  await page.context().close();
});

/* ---------- one wait each, by its place in the page ---------- */
/** The page, held at the wait that the only line with this text has: arm() before what leads there, there() when it has come, go() lets it go on. */
async function heldAt(text, seed) {
  const lines = held.split('\n'), n = lines.findIndex(l => l.includes(text)) + 1; assert.ok(n && lines.filter(l => l.includes(text)).length === 1, text);
  const label = /__at\('([\d.]+)'/.exec(lines[n - 1])[1], page = await openHeld(seed);
  const give = (name, buffer) => page.setInputFiles('#fileIn', { name, mimeType: '', buffer });
  return { page, give, arm: () => page.evaluate(l => { __held.stop = l; __held.on = false; }, label), there: () => page.waitForFunction(() => __held.on, null, { timeout: 15000 }), go: async () => { await page.evaluate(() => __held.go()); await page.waitForTimeout(300); } };
}
const back = page => page.evaluate(() => window.bitikBack());
test('an entry that comes out of the archive late does not open over the folder or the entry that the reader went on to', { timeout: 120000 }, async () => {
  const entries = [{ name: 'papka/ichki.txt', data: 'ichki matn' }, { name: 'papka/buzuq.txt', data: 'buzuq '.repeat(99), deflate: true, spoil: b => { b[4] ^= 255; return b; } }, { name: 'ikki.txt', data: 'ikkinchi matn' }];
  for (const [entry, next] of [['ichki.txt', null], ['ichki.txt', 'ikki.txt'], ['buzuq.txt', null], ['buzuq.txt', 'ikki.txt']]) {
    const { page, give, arm, there, go } = await heldAt("', f.get()); } catch (err) {"), what = `${entry}, then ${next || 'Back'}: `;
    await give('a.zip', zip(entries)); await settled(page); await tap('papka')(page); await arm(); await tap(entry)(page); await there();
    await back(page); assert.equal(await page.locator('.arc-list li', { hasText: 'ikki.txt' }).count(), 1, what + 'Back leads to the list above');
    if (next) { await tap(next)(page); await settled(page); }
    await go();
    if (next) { assert.equal(await page.textContent('#vName'), 'ikki.txt', what); assert.match(await page.textContent('#vbody'), /ikkinchi matn/, what); await back(page); await settled(page); }
    assert.equal(await page.textContent('#vName'), 'a.zip', what); assert.equal(await page.locator('.arc-list li', { hasText: 'ikki.txt' }).count(), 1, what + 'the same folder');
    await page.context().close();
  }
});
test('an entry that turns out to be locked after Back does not ask for its password over the list', { timeout: 60000 }, async () => {
  const { page, give, arm, there, go } = await heldAt("', f.get()); } catch (err) {"); await give('a.rar', rar5([{ name: 'papka/ichki.txt', data: 'ichki matn', pw: 'sir' }, { name: 'ikki.txt', data: 'ikkinchi matn' }]));
  await settled(page); await tap('papka')(page); await arm(); await tap('ichki.txt')(page); await there(); await back(page); await go();
  assert.equal(await page.locator('#pwForm').count(), 0); assert.equal(await page.locator('.arc-list li', { hasText: 'ikki.txt' }).count(), 1);
  await tap('papka')(page); await tap('ichki.txt')(page); await page.waitForSelector('#pwForm');          // when it is asked for again
  await page.context().close();
});
test('a file on its way to the editor that was closed meanwhile does not take the page along', { timeout: 60000 }, async () => {
  const { page, give, arm, there, go } = await heldAt("', idb())"); await page.route(/editor\.html/, r => { page.went = true; return r.fulfill({ status: 204, body: '' }); });
  await give('a.docx', S('qidiruv.docx')); await settled(page); await arm(); await page.click('#editBtn'); await there(); await back(page); await go();
  assert.ok(!page.went, 'the home page is there, and the editor comes over it');
  await give('a.docx', S('qidiruv.docx')); await settled(page); await page.click('#editBtn'); await page.waitForTimeout(500); assert.ok(page.went, 'and otherwise it does go there');
  await page.context().close();
});
test('a search in a PDF that was closed is no error', { timeout: 60000 }, async () => {
  const { page, give, arm, there, go } = await heldAt("', pdf.getPage(i + 1)), vp1"); await give('a.pdf', S('kitob.pdf')); await settled(page); await page.waitForSelector('.pdfpage canvas');
  await arm(); await page.keyboard.press('Control+f'); await page.locator('#findIn').fill('a'); await there();
  await page.evaluate(() => { while (!document.querySelector('#viewer').hidden) window.bitikBack(); }); await go();
  assert.deepEqual(await journal(page), []); assert.deepEqual(page.errors, []);
  await page.context().close();
});
test('slides that are closed while they are drawn are taken apart by their library', { timeout: 60000 }, async () => {
  const { page, give, arm, there, go } = await heldAt("', pv.preview(buf))", `{ let d, own; Object.defineProperty(window, 'pptxPreview', { configurable: true, set(v) { d = v; }, get() { if (!own && d && d.init) own = { ...d, init: (...a) => { const pv = d.init(...a), end = pv.destroy; window.__made = (window.__made || 0) + 1; pv.destroy = function () { window.__ended = (window.__ended || 0) + 1; return end && end.apply(this, arguments); }; return pv; } }; return own || d; } }); }`);
  await arm(); await give('a.pptx', S('taqdimot.pptx')); await there(); await back(page);
  assert.deepEqual(await page.evaluate(() => [window.__made, window.__ended]), [1, 1], 'at once, not when the drawing ends'); await go();
  await page.context().close();
});
