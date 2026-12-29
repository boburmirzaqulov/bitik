'use strict';
/* A favourite's own name. Phone and messenger file names say nothing ("2_5287…313.pdf"), so starring asks what to
   call the favourite (the file's name filled in: one tap keeps it) and the name can be changed later, here from the viewer's
   ⋮ menu (on the home page, which is native: HomeModelTest). It is a label inside Bitik: the file keeps its name. */
const test = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');
const { openNative } = require('../lib/native');

let browser;
test.before(async () => { browser = await app.launch(); });
test.after(async () => { await browser.close(); });

const uriOf = f => 'content://docs/' + encodeURIComponent(f);
async function start(opts = {}) {
  const n = await openNative(browser, { viewport: { width: 360, height: 740 }, ...opts });
  n.openAs = (file, o = {}) => n.open(file, { uri: uriOf(file), ...o });
  return n;
}
const favs = page => page.evaluate(() => JSON.parse(localStorage.getItem('bitik.fav.v1') || '[]').map(f => ({ name: f.name, title: f.title })));
const home = async page => { while (await page.evaluate(() => !document.querySelector('#viewer').hidden)) { await page.evaluate(() => window.bitikBack()); await page.waitForTimeout(350); } };
const starFromMenu = async page => { await page.click('#moreBtn'); await page.click('.vs-row[data-row="fav"]'); await page.waitForSelector('.vdlg #fnIn'); };
const dlg = page => page.evaluate(() => {
  const b = document.querySelector('.vdlg'), i = b && b.querySelector('#fnIn'); if (!b) return null;
  return { title: b.querySelector('h2').textContent, value: i.value, placeholder: i.placeholder, focus: document.activeElement === i ? 'field' : document.activeElement.dataset.a || document.activeElement.tagName,
    selected: i.value.slice(i.selectionStart, i.selectionEnd), hint: b.querySelector('.vd-hint').textContent, ok: b.querySelector('[data-a="ok"]').textContent, clr: !b.querySelector('[data-a="clr"]').hidden };
});
const rename = async page => { await page.click('#moreBtn'); await page.click('.vs-row[data-row="name"]'); await page.waitForSelector('.vdlg #fnIn'); };

test('starring asks for a name: the file\'s own is filled in and one tap keeps it; nothing is added when backing out', { timeout: 120000 }, async () => {
  const n = await start(); const p = n.page;
  await n.openAs('qidiruv.pdf');
  await starFromMenu(p);
  // adding: the button has the focus (no keyboard jumps up), the field shows the name without the extension
  assert.deepEqual(await dlg(p), { title: 'Tanlanganlarga qöşiş', value: 'qidiruv', placeholder: 'qidiruv', focus: 'ok', selected: '',
    hint: 'Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi.', ok: 'Saqlaş', clr: true });
  // backing out in each way adds nothing
  for (const out of [() => p.keyboard.press('Escape'), () => p.evaluate(() => window.bitikBack()), () => p.click('.vdlg [data-a="no"]'), () => p.mouse.click(5, 5)]) {
    await out(); await p.waitForTimeout(250);
    assert.equal(await p.locator('.vdlg').count(), 0, 'the dialog stayed');
    assert.deepEqual(await favs(p), []);
    assert.equal(await p.evaluate(() => document.querySelector('#viewer').hidden), false, 'backing out of the question must not close the document');
    await starFromMenu(p);
  }
  await p.click('.vdlg [data-a="ok"]'); await p.waitForTimeout(400);
  assert.deepEqual(await favs(p), [{ name: 'qidiruv.pdf', title: undefined }], 'the file\'s own name is not stored as a title');
  assert.match(await app.text(p, '.toast'), /Tanlanganlarga qöşildi/);
  assert.equal(await p.textContent('#vName'), 'qidiruv.pdf');
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('a name of one\'s own: touching the field selects it all; the top bar goes by it, now and when the file is opened again; the file keeps its name', { timeout: 120000 }, async () => {
  const n = await start(); const p = n.page;
  await n.openAs('qidiruv.pdf');
  await starFromMenu(p);
  await p.click('#fnIn');
  assert.equal((await dlg(p)).selected, 'qidiruv', 'typing should replace the suggestion');
  await p.keyboard.type('  Ijara   şartnomasi  ');
  await p.keyboard.press('Enter'); await p.waitForTimeout(400);
  assert.deepEqual(await favs(p), [{ name: 'qidiruv.pdf', title: 'Ijara şartnomasi' }], 'spaces are tidied');
  // the viewer: the top bar says the favourite's name, "Fayl haqida" has both
  assert.equal(await p.textContent('#vName'), 'Ijara şartnomasi');
  await p.click('#moreBtn'); await p.click('.vs-row[data-row="info"]');
  const facts = await p.$$eval('.vd-facts dt', ds => Object.fromEntries(ds.map(d => [d.textContent, d.nextElementSibling.textContent])));
  assert.equal(facts['Nomi'], 'Ijara şartnomasi'); assert.equal(facts['Fayl nomi'], 'qidiruv.pdf');
  await p.keyboard.press('Escape');
  // sharing still goes by the file: the token, not the label
  await p.click('#moreBtn'); assert.equal(await p.locator('.vs-row[data-row="name"]').count(), 1);
  await p.keyboard.press('Escape'); await p.waitForTimeout(300);
  await home(p);
  // opened again: the top bar keeps the name, the reading position and cover key still go by the file
  await n.openAs('qidiruv.pdf'); assert.equal(await p.textContent('#vName'), 'Ijara şartnomasi');
  // the label never reaches the error journal
  const leak = await p.evaluate(() => { window.logErr('test.where', new Error('could not draw Ijara şartnomasi here')); return JSON.stringify(window.BitikErr.entries()); });
  assert.ok(!leak.includes('Ijara') && !leak.includes('qidiruv'), leak);
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('renaming later from the viewer\'s menu; an empty field takes the file\'s name back', { timeout: 120000 }, async () => {
  const n = await start(); const p = n.page;
  await n.openAs('qidiruv.docx');
  await starFromMenu(p); await p.click('.vdlg [data-a="ok"]'); await p.waitForTimeout(400);
  // the viewer's menu
  await p.click('#moreBtn');
  assert.deepEqual(await p.$$eval('.vs-row', rs => rs.map(r => r.dataset.row).filter(x => x === 'fav' || x === 'name')), ['fav', 'name']);
  assert.equal(await p.textContent('.vs-row[data-row="name"] .vs-lbl'), 'Nomini özgartiriş');
  await p.click('.vs-row[data-row="name"]'); await p.waitForSelector('.vdlg #fnIn');
  // renaming: the field has the focus with everything selected
  assert.deepEqual(await dlg(p), { title: 'Nomini özgartiriş', value: 'qidiruv', placeholder: 'qidiruv', focus: 'field', selected: 'qidiruv',
    hint: 'Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi.', ok: 'Saqlaş', clr: true });
  await p.keyboard.type('Qaror'); await p.click('.vdlg [data-a="ok"]'); await p.waitForTimeout(300);
  assert.equal(await p.textContent('#vName'), 'Qaror');
  assert.equal(await p.evaluate(() => document.activeElement.id), 'moreBtn', 'the focus should return to the ⋮ button');
  // the X empties the field and keeps the keyboard; the placeholder says what an empty name means
  await rename(p); assert.equal((await dlg(p)).value, 'Qaror'); await p.click('.vdlg [data-a="clr"]');
  assert.deepEqual([(await dlg(p)).value, (await dlg(p)).focus, (await dlg(p)).clr, (await dlg(p)).placeholder], ['', 'field', false, 'qidiruv']);
  await p.keyboard.press('Enter'); await p.waitForTimeout(300);
  assert.deepEqual(await favs(p), [{ name: 'qidiruv.docx', title: undefined }], 'an empty name is the file\'s own'); assert.equal(await p.textContent('#vName'), 'qidiruv.docx');
  // a very long name is cut at 80 characters
  await rename(p); await p.fill('#fnIn', 'x'.repeat(200)); assert.equal((await dlg(p)).value.length, 80);
  await p.fill('#fnIn', 'Uzun nom'); await p.click('.vdlg [data-a="ok"]'); await p.waitForTimeout(300); assert.equal(await p.textContent('#vName'), 'Uzun nom');
  // backing out of a rename changes nothing
  await rename(p); await p.fill('#fnIn', 'Boşqa'); await p.keyboard.press('Escape'); await p.waitForTimeout(250);
  assert.deepEqual(await favs(p), [{ name: 'qidiruv.docx', title: 'Uzun nom' }]);
  // unstarring and undoing brings the name back with the favourite
  await p.click('#moreBtn'); await p.click('.vs-row[data-row="fav"]'); await p.waitForTimeout(200); assert.deepEqual(await favs(p), []); assert.equal(await p.textContent('#vName'), 'qidiruv.docx');
  await p.click('.toast .tact'); await p.waitForTimeout(400);
  assert.deepEqual(await favs(p), [{ name: 'qidiruv.docx', title: 'Uzun nom' }]); assert.equal(await p.textContent('#vName'), 'Uzun nom');
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('the picture of a favourite goes by the file, not by the name: it stays through a rename', { timeout: 120000 }, async () => {
  const n = await start(), p = n.page, key = await n.openAs('qidiruv.pdf'), src = () => p.evaluate(k => window.BitikThumbs.src(k), key);
  await starFromMenu(p); await p.fill('#fnIn', 'Pasport nusxasi'); await p.click('.vdlg [data-a="ok"]');
  await p.waitForFunction(k => window.BitikThumbs.src(k), key, { timeout: 15000 }); const was = await src();
  await rename(p); await p.fill('#fnIn', 'Pasport'); await p.keyboard.press('Enter'); await p.waitForTimeout(400);
  assert.deepEqual(await favs(p), [{ name: 'qidiruv.pdf', title: 'Pasport' }]); assert.equal(await src(), was);
  await home(p); await n.openAs('qidiruv.pdf'); await p.waitForTimeout(800); assert.equal(await src(), was);
  assert.deepEqual(p.errors, []);
  await p.context().close();
});

test('the dialog: fits a small screen, big enough buttons, follows the language without losing what was typed', { timeout: 120000 }, async () => {
  for (const [w, h] of [[360, 740], [640, 330]]) {          // a phone, and the room left above a keyboard in landscape
    const n = await start({ viewport: { width: w, height: h } }); const p = n.page;
    await n.openAs('qidiruv.txt');
    await starFromMenu(p); await p.click('#fnIn'); await p.keyboard.type('Eslatma');
    const g = await p.evaluate(() => { const r = e => { const b = document.querySelector(e).getBoundingClientRect(); return { l: b.left, t: b.top, r: b.right, b: b.bottom, w: b.width, h: b.height }; };
      return { W: innerWidth, H: innerHeight, box: r('.vdlg'), ok: r('.vdlg [data-a="ok"]'), no: r('.vdlg [data-a="no"]'), clr: r('.vdlg [data-a="clr"]'), inp: r('#fnIn') }; });
    assert.ok(g.box.l >= 0 && g.box.r <= g.W && g.box.t >= 0 && g.box.b <= g.H, `${w}×${h}: the dialog is off the screen: ${JSON.stringify(g.box)}`);
    for (const k of ['ok', 'no', 'clr', 'inp']) assert.ok(g[k].h >= 44 && g[k].w >= 44, `${w}×${h}: ${k} is too small to tap: ${JSON.stringify(g[k])}`);
    assert.ok(g.ok.b <= g.H && g.ok.t >= 0, `${w}×${h}: the button is out of reach`);
    if (w === 360) {
      await p.evaluate(() => window.I18N.setLang('en')); await p.waitForTimeout(400);
      assert.deepEqual([(await dlg(p)).title, (await dlg(p)).ok, (await dlg(p)).value], ['Add to favourites', 'Save', 'Eslatma']);
      assert.equal((await dlg(p)).hint, 'This name is shown only in Bitik. The file itself is not renamed.');
      await p.evaluate(() => window.I18N.setLang('uz')); await p.waitForTimeout(300);
    }
    await p.keyboard.press('Enter'); await p.waitForTimeout(300);
    assert.deepEqual(await favs(p), [{ name: 'qidiruv.txt', title: 'Eslatma' }]);
    assert.deepEqual(p.errors, []);
    await p.context().close();
  }
});

/* The answers of the Android side come later and by number. The page that asked may be gone by then: another one in its place must not take
   the answer for its own (an array from favCheck once taken for what favAdd saved would be a favourite without an address). */
test('an answer to the page before this one, or to a number that others would use, is not taken for this page\'s own', { timeout: 60000 }, async () => {
  const n = await start({ seed: "Object.defineProperty(window.BitikAndroid, 'favAdd', { value: (token, id) => { window.__favAsked = id; } });" }), p = n.page;
  const ask = async () => { await n.openAs('qidiruv.pdf'); await starFromMenu(p); await p.click('.vdlg [data-a="ok"]'); return p.evaluate(() => window.__favAsked); };
  const answer = (id, v) => p.evaluate(([id, v]) => window.bitikCb(id, JSON.stringify(v)), [id, v]);
  const saved = { uri: uriOf('qidiruv.pdf'), name: 'qidiruv.pdf', mime: 'application/pdf', size: 1, copied: false };
  const old = await ask();
  await p.reload(); await p.waitForTimeout(500);
  const mine = await ask();
  assert.notEqual(old, mine);
  for (const id of [old, ...Array.from({ length: 60 }, (_, i) => 'cb' + i)]) await answer(id, [true]);
  await p.waitForTimeout(200); assert.deepEqual(await favs(p), []);
  await answer(mine, saved); await p.waitForTimeout(200);
  assert.deepEqual(await favs(p), [{ name: 'qidiruv.pdf', title: undefined }]);
  await answer(mine, { ...saved, uri: 'content://docs/x' }); await p.waitForTimeout(200); assert.equal((await favs(p)).length, 1, 'and it is taken once');
  assert.deepEqual(p.errors, []);
  await p.context().close();
});
