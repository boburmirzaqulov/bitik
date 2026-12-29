'use strict';
/* The viewer's chrome: one ⋮ bottom sheet for every format (rows only where the viewer supports them, in a fixed
   order), the floating PDF page counter with "go to page", the zoom HUD, photos on black with floating buttons,
   "File info", night reading, and the edit button that turns into an icon on narrow phones. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const MIME = { '.txt': 'text/plain', '.pdf': 'application/pdf', '.docx': 'application/vnd.openxmlformats-officedocument.wordprocessingml.document', '.xlsx': 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', '.jpg': 'image/jpeg', '.zip': 'application/zip' };
const NAMES = ['qidiruv.txt', 'qidiruv.pdf', 'qidiruv.docx', 'kop-varaq.xlsx', 'foto-katta.jpg', 'arxiv.zip'];
const uriOf = name => 'content://test.files/' + name;
let FILES;

/* A recording stand-in for the Android bridge that also hands out files the way the phone does (a token and a
   /__file/ address), and answers favAdd like the phone: the file becomes a favourite. */
const bridge = () => `(() => {
  const FILES = ${JSON.stringify(FILES)};
  const hex = (v, n) => v.toString(16).padStart(n, '0');
  const reg = uri => { const i = FILES.findIndex(f => f.uri === uri); if (i < 0) return '';
    const token = hex(i, 4) + hex(Math.floor(Math.random() * 2 ** 32), 8) + hex(Math.floor(Math.random() * 65536), 4), f = FILES[i];
    return JSON.stringify({ token, url: '/__file/' + token, name: f.name, mime: f.mime, size: f.size, uri }); };
  window.__calls = []; window.__reg = name => reg(${JSON.stringify(uriOf(''))} + name);
  window.BitikAndroid = new Proxy({}, { get: (t, k) => (...a) => { window.__calls.push([k, ...a]);
    if (k === 'openUri') return reg(a[0]);
    if (k === 'favAdd') setTimeout(() => window.bitikCb(a[1], JSON.stringify({ uri: 'content://test.files/fav-' + a[0].slice(0, 4), name: '', size: 1 })), 5);
    if (k === 'favCheck') setTimeout(() => window.bitikCb(a[1], JSON.stringify(JSON.parse(a[0]).map(() => true))), 5); } });
})();`;
async function start(opts = {}) {
  if (!FILES) FILES = NAMES.map(n => ({ name: n, uri: uriOf(n), mime: MIME[path.extname(n)], size: fs.statSync(app.sample(n)).size }));
  const page = await app.open(browser, 'index.html', { ...opts, seed: bridge() + (opts.seed || '') });
  await page.route(/^https:\/\/appassets\.androidplatform\.net\/__file\/([0-9a-f]{16})$/, route => {
    const token = new URL(route.request().url()).pathname.slice(8), f = FILES[parseInt(token.slice(0, 4), 16)];
    route.fulfill({ status: 200, body: fs.readFileSync(app.sample(f.name)), headers: { 'content-type': f.mime } });
  });
  return page;
}
/* the phone hands a file over (picker, recent list, another app) */
const incoming = (page, name, wait = 2500) => page.evaluate(n => window.bitikIncoming(window.__reg(n)), name).then(() => page.waitForTimeout(wait));
const calls = (page, k) => page.evaluate(k => window.__calls.filter(c => c[0] === k).map(c => c.slice(1)), k);
async function openMenu(page) { await page.click('#moreBtn'); await page.waitForSelector('.vsheet-back.open'); await page.waitForTimeout(250); }
async function closedMenu(page) { await page.waitForFunction(() => !document.querySelector('.vsheet-back'), null, { timeout: 2000 }); }
const rowIds = page => page.evaluate(() => [...document.querySelectorAll('.vs-row')].map(b => b.dataset.row));
const rowText = (page, id) => page.evaluate(i => { const b = document.querySelector(`.vs-row[data-row="${i}"]`); return b ? [...b.querySelectorAll('.vs-lbl,.vs-val')].map(x => x.textContent).join(' ') : null; }, id);
const isFull = page => page.evaluate(() => document.querySelector('#viewer').classList.contains('full'));
const dlgText = page => page.evaluate(() => { const d = document.querySelector('.dlg-back .dlg'); return d ? d.innerText : null; });

test('the menu holds what each viewer supports, always in the same order', { timeout: 180000 }, async () => {
  const page = await start();
  const expect = {
    'qidiruv.pdf': ['find', 'page', 'rot', 'fav', 'share', 'with', 'info'],
    'qidiruv.docx': ['find', 'land', 'fav', 'share', 'with', 'edit', 'info'],
    'qidiruv.txt': ['find', 'fav', 'share', 'with', 'edit', 'info'],
    'kop-varaq.xlsx': ['find', 'fav', 'share', 'with', 'edit', 'info'],
    'foto-katta.jpg': ['rot', 'fav', 'share', 'with', 'info']
  };
  for (const [name, rows] of Object.entries(expect)) {
    await incoming(page, name, name.endsWith('.jpg') ? 4000 : 2500);
    await openMenu(page);
    assert.deepEqual(await rowIds(page), rows, name);
    const a11y = await page.evaluate(() => { const s = document.querySelector('.vsheet'); return { role: s.getAttribute('role'), modal: s.getAttribute('aria-modal'), label: s.getAttribute('aria-label'), expanded: document.querySelector('#moreBtn').getAttribute('aria-expanded'), minH: Math.min(...[...s.querySelectorAll('.vs-row')].map(b => b.getBoundingClientRect().height)), buttons: [...s.querySelectorAll('.vs-row')].every(b => b.tagName === 'BUTTON') }; });
    assert.deepEqual(a11y, { role: 'dialog', modal: 'true', label: 'Hujjat menyusi', expanded: 'true', minH: a11y.minH, buttons: true });
    assert.ok(a11y.minH >= 44, name + ': rows must be at least 44 px tall: ' + a11y.minH);
    await page.keyboard.press('Escape'); await closedMenu(page);
    await page.evaluate(() => window.bitikBack());
  }
  // a file inside an archive can be saved to the phone; the PDF row shows where the reader is
  await incoming(page, 'arxiv.zip');
  await page.getByText('readme.txt', { exact: true }).click(); await page.waitForTimeout(1500);
  await openMenu(page);
  assert.deepEqual(await rowIds(page), ['find', 'fav', 'save', 'edit', 'info']);          // a favourite of it is kept as a private copy
  await page.click('.vs-row[data-row="save"]');
  await page.waitForFunction(() => window.__calls.some(c => c[0] === 'saveFile'), null, { timeout: 5000 });
  assert.equal((await calls(page, 'saveFile')).map(c => c[0]).join(), 'readme.txt');
  // in a browser (no Android side): no favourites, sharing or landscape
  const plain = await app.open(browser, 'index.html');
  await app.openFile(plain, 'qidiruv.pdf');
  await openMenu(plain);
  assert.deepEqual(await rowIds(plain), ['find', 'page', 'rot', 'info']);
  assert.equal(await rowText(plain, 'page'), 'Sahifaga ötiş 1 / 3');
  assert.deepEqual(page.errors, []); assert.deepEqual(plain.errors, []);
  await plain.context().close();
  await page.context().close();
});

test('each row does its job: find, share, another app, favourites, edit, file info', { timeout: 120000 }, async () => {
  const page = await start();
  await incoming(page, 'qidiruv.pdf');
  const token = await page.evaluate(() => window.__calls.filter(c => c[0] === 'setOpenDoc').pop()[1]);
  await openMenu(page); await page.click('.vs-row[data-row="share"]'); await closedMenu(page);
  await openMenu(page); await page.click('.vs-row[data-row="with"]'); await closedMenu(page);
  assert.deepEqual([await calls(page, 'share'), await calls(page, 'openWith')], [[[token]], [[token]]]);
  await openMenu(page); await page.click('.vs-row[data-row="find"]'); await closedMenu(page);
  assert.equal(await page.locator('#findBar').isVisible(), true);
  assert.equal(await page.evaluate(() => document.activeElement.id), 'findIn');
  await page.evaluate(() => window.bitikBack());
  // favourites: the star row adds, says so, and next time offers to remove
  await openMenu(page);
  assert.equal(await rowText(page, 'fav'), 'Tanlanganlarga qöşiş');
  await page.click('.vs-row[data-row="fav"]'); await closedMenu(page);
  await page.click('.vdlg [data-a="ok"]'); await page.waitForTimeout(300);          // the name it asks for: the file's own (favname.test.js)
  assert.equal((await calls(page, 'favAdd')).length, 1);
  assert.match(await app.text(page, '.toast'), /Tanlanganlarga qöşildi/);
  await openMenu(page);
  assert.equal(await rowText(page, 'fav'), 'Tanlanganlardan olib taşlaş');
  assert.equal(await page.evaluate(() => document.querySelector('.vs-row[data-row="fav"] .vs-ic').classList.contains('fill')), true, 'the star should be filled');
  await page.click('.vs-row[data-row="fav"]'); await closedMenu(page);
  assert.deepEqual(await page.evaluate(() => JSON.parse(localStorage.getItem('bitik.fav.v1'))), []);
  await openMenu(page);
  assert.equal(await rowText(page, 'fav'), 'Tanlanganlarga qöşiş');
  await page.keyboard.press('Escape'); await closedMenu(page);
  await page.evaluate(() => window.bitikBack());
  // a sheet: the edit row starts editing like the edit button
  await incoming(page, 'kop-varaq.xlsx', 3000);
  await openMenu(page);
  assert.equal(await rowText(page, 'edit'), 'Jadvalni tahrirlaş');
  await page.click('.vs-row[data-row="edit"]'); await closedMenu(page);
  assert.equal(await page.locator('.editbar').isVisible(), true, 'editing did not start');
  assert.equal(await page.evaluate(() => document.querySelector('#editBtn').classList.contains('on')), true);
  await page.click('#editDone'); await page.evaluate(() => window.bitikBack());
  // text: the edit row hands the file to the editor
  await incoming(page, 'qidiruv.txt');
  page.navs.length = 0;
  await openMenu(page); await page.click('.vs-row[data-row="edit"]'); await page.waitForTimeout(800);
  assert.match(page.navs[0] || '', /^\/editor\.html\?open=/);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('Back, the scrim and Escape close the sheet; focus goes back to ⋮; taps in it never toggle full screen', { timeout: 120000 }, async () => {
  const page = await start({ touch: true });
  await incoming(page, 'qidiruv.docx');
  const box = await page.locator('#vbody').boundingBox();
  // tap on the scrim (over the document): closes the sheet and nothing else
  await openMenu(page);
  await page.touchscreen.tap(box.x + box.width / 2, box.y + 80); await closedMenu(page);
  await page.waitForTimeout(600);
  assert.equal(await isFull(page), false, 'a tap on the scrim toggled full screen');
  // taps inside the sheet (handle, a switch) neither close it nor toggle full screen
  await openMenu(page);
  const h = await page.locator('.vs-handle').boundingBox();
  await page.touchscreen.tap(h.x + h.width / 2, h.y + h.height / 2);
  await page.locator('.vs-row[data-row="land"]').tap();
  await page.waitForTimeout(600);
  assert.equal(await page.locator('.vsheet-back.open').count(), 1, 'a tap inside the sheet closed it');
  assert.equal(await isFull(page), false);
  assert.deepEqual(await calls(page, 'setImmersive'), [], 'Android was asked to hide its bars');
  // Escape: closed, and the focus is back on ⋮
  await page.keyboard.press('Escape'); await closedMenu(page);
  assert.equal(await page.evaluate(() => document.activeElement.id), 'moreBtn');
  assert.equal(await page.getAttribute('#moreBtn', 'aria-expanded'), 'false');
  // Tab stays inside the sheet
  await openMenu(page);
  const n = await page.locator('.vs-row').count();
  for (let i = 0; i < n; i++) await page.keyboard.press('Tab');
  assert.equal(await page.evaluate(() => document.activeElement.closest('.vsheet') !== null), true, 'Tab left the sheet');
  assert.equal(await page.evaluate(() => document.activeElement.dataset.row), 'find', 'Tab after the last row goes back to the first');
  // Back closes the sheet and keeps the document
  assert.equal(await page.evaluate(() => window.bitikBack()), true);
  await closedMenu(page);
  assert.equal(await page.locator('#viewer').isVisible(), true);
  // with reduced motion the sheet goes at once
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await openMenu(page);
  await page.evaluate(() => window.bitikBack());
  assert.equal(await page.locator('.vsheet-back').count(), 0, 'with reduced motion the sheet should close without a transition');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('Back goes dialog / sheet → find → full screen → document', { timeout: 120000 }, async () => {
  const page = await start();
  await incoming(page, 'qidiruv.pdf');
  const back = () => page.evaluate(() => window.bitikBack());
  await page.keyboard.press('Control+f');
  await openMenu(page);
  assert.equal(await back(), true); await closedMenu(page);
  assert.equal(await page.locator('#findBar').isVisible(), true, 'Back closed the find bar before the sheet');
  await openMenu(page);
  await page.click('.vs-row[data-row="info"]'); await closedMenu(page);
  assert.notEqual(await dlgText(page), null, 'file info did not open');
  assert.equal(await back(), true); assert.equal(await dlgText(page), null, 'Back did not close the dialog first');
  assert.equal(await page.locator('#findBar').isVisible(), true, 'Back closed the find bar before the dialog');
  assert.equal(await back(), true); assert.equal(await page.locator('#findBar').isVisible(), false);
  const b = await page.locator('#vbody').boundingBox();
  await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2); await page.waitForTimeout(600);
  assert.equal(await isFull(page), true);
  assert.equal(await back(), true); assert.equal(await isFull(page), false);
  assert.equal(await back(), true); assert.equal(await page.locator('#viewer').isHidden(), true);
  await page.context().close();
});

test('narrow phone: the edit button is an icon, the name and meta keep their room', { timeout: 120000 }, async () => {
  for (const [w, iconOnly] of [[360, true], [412, true], [420, false]]) {
    const page = await app.open(browser, 'index.html', { viewport: { width: w, height: 740 } });
    await app.openFile(page, 'kop-varaq.xlsx', 3000);
    const st = await page.evaluate(() => {
      const b = document.querySelector('#editBtn').getBoundingClientRect(), lbl = document.querySelector('#editLbl').getBoundingClientRect(), name = document.querySelector('#vName'), meta = document.querySelector('#vMeta');
      const probe = document.createElement('span'); probe.style.cssText = getComputedStyle(meta).font ? `font:${getComputedStyle(meta).font};position:absolute;white-space:nowrap` : ''; probe.textContent = 'Excel · 11 KB · 2 varaq'; document.body.appendChild(probe);
      const need = probe.getBoundingClientRect().width; probe.remove();
      return { btnW: b.width, btnH: b.height, lblW: lbl.width, nameCut: name.scrollWidth > name.clientWidth, metaRoom: meta.clientWidth, need };
    });
    assert.equal(await page.getByRole('button', { name: 'Tahrirlaş', exact: true }).count(), 1, w + ': the edit button lost its name');
    if (iconOnly) {
      assert.ok(st.lblW <= 1 && st.btnW <= 44 && st.btnH >= 40, `${w}: the edit button should be an icon: ${JSON.stringify(st)}`);
      assert.equal(st.nameCut, false, w + ': the file name is cut');
      assert.ok(st.metaRoom >= st.need, `${w}: the meta line should show at least "Excel · 11 KB · 2 varaq": ${st.metaRoom} < ${st.need}`);
    } else assert.ok(st.lblW > 20, `${w}: wide enough for the label: ${JSON.stringify(st)}`);
    // the edit icon turns into "save" while editing; the accessible name follows
    await page.click('#editBtn'); await page.waitForTimeout(300);
    assert.equal(await page.getByRole('button', { name: 'Saqlaş', exact: true }).count(), 1);
    assert.equal(await page.evaluate(() => getComputedStyle(document.querySelector('#editBtn .ic-save')).display), 'block');
    await page.context().close();
  }
});

test('PDF: the page counter floats, fades, and opens "go to page" (valid, invalid, Enter)', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await page.setInputFiles('#fileIn', app.sample('qidiruv.pdf'));
  await page.waitForSelector('#pgPill.show', { timeout: 5000 });
  await page.waitForFunction(() => +getComputedStyle(document.querySelector('#pgPill')).opacity > 0.5, null, { timeout: 2000 });      // it fades in
  const pill = () => page.evaluate(() => { const p = document.querySelector('#pgPill'), cs = getComputedStyle(p); return { text: p.textContent, shown: cs.visibility === 'visible' && +cs.opacity > 0.5, hidden: document.querySelector('#pgNow').textContent, label: p.getAttribute('aria-label') }; });
  assert.deepEqual(await pill(), { text: '1 / 3', shown: true, hidden: '1 / 3', label: '1-sahifa, jami 3. Sahifaga ötiş' });
  assert.equal(await page.locator('#vfoot').isVisible(), false, 'a PDF has no footer');
  const geo = await page.evaluate(() => { const p = document.querySelector('#pgPill').getBoundingClientRect(), v = document.querySelector('#vbody').getBoundingClientRect(); return { centred: Math.abs((p.left + p.right) / 2 - (v.left + v.right) / 2) < 2, nearBottom: v.bottom - p.bottom > 8 && v.bottom - p.bottom < 60, h: p.height }; });
  assert.deepEqual(geo, { centred: true, nearBottom: true, h: 44 });
  await page.waitForTimeout(3200);
  assert.equal((await pill()).shown, false, 'the counter should fade while reading');
  assert.equal((await pill()).hidden, '1 / 3', 'the count must stay readable for screen readers');
  // scrolling brings it back with the new page
  await page.evaluate(() => { const v = document.querySelector('#vbody'), p = document.querySelector('.pdfpage[data-p="2"]'); v.scrollTop += p.getBoundingClientRect().top - v.getBoundingClientRect().top + 30; });
  await page.waitForTimeout(200);
  assert.deepEqual(await pill(), { text: '2 / 3', shown: true, hidden: '2 / 3', label: '2-sahifa, jami 3. Sahifaga ötiş' });
  // a tap opens "go to page", filled with the current page
  await page.click('#pgPill');
  assert.equal(await page.inputValue('#pgIn'), '2');
  assert.equal(await page.getAttribute('#pgIn', 'inputmode'), 'numeric');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'pgIn');
  for (const bad of ['0', '4', 'abc', '', '-1', '1.5']) {
    await page.fill('#pgIn', bad); await page.press('#pgIn', 'Enter');
    assert.equal(await page.isVisible('#pgErr'), true, `"${bad}" should be refused`);
    assert.equal(await page.getAttribute('#pgIn', 'aria-invalid'), 'true');
    assert.match(await page.textContent('#pgErr'), /1 dan 3 gaça/);
  }
  await page.fill('#pgIn', '3');
  assert.equal(await page.isVisible('#pgErr'), false, 'typing should clear the error');
  await page.press('#pgIn', 'Enter'); await page.waitForTimeout(300);
  assert.equal(await dlgText(page), null, 'Enter with a valid page should close the dialog');
  assert.equal((await pill()).text, '3 / 3');
  assert.ok(await page.evaluate(() => { const p = document.querySelector('.pdfpage[data-p="3"]').getBoundingClientRect(), v = document.querySelector('#vbody').getBoundingClientRect(); return p.top < v.bottom - 40 && p.bottom > v.top + 40; }), 'page 3 is not on screen');
  // the menu row shows the page and opens the same dialog; the button jumps, Cancel does not
  await openMenu(page);
  assert.equal(await rowText(page, 'page'), 'Sahifaga ötiş 3 / 3');
  await page.click('.vs-row[data-row="page"]');
  await page.fill('#pgIn', '1'); await page.click('.vdlg [data-a="go"]'); await page.waitForTimeout(300);
  assert.equal((await pill()).text, '1 / 3');
  assert.ok(await page.evaluate(() => Math.abs(document.querySelector('.pdfpage[data-p="1"]').getBoundingClientRect().top - document.querySelector('#vbody').getBoundingClientRect().top) < 20), 'page 1 should be at the top');
  await page.click('#pgPill', { force: true }); await page.fill('#pgIn', '2'); await page.click('.vdlg [data-a="no"]');
  assert.equal((await pill()).text, '1 / 3', 'Cancel moved the document');
  // the jump is remembered as the reading place
  await page.click('#pgPill', { force: true }); await page.fill('#pgIn', '3'); await page.press('#pgIn', 'Enter');
  await page.evaluate(() => window.bitikBack());
  await app.openFile(page, 'qidiruv.pdf');
  assert.equal(await page.textContent('#pgLbl'), '3 / 3', 'the page reached by "go to page" was not remembered');
  // the counter belongs to the document: gone after closing
  await page.evaluate(() => window.bitikBack());
  assert.equal(await page.locator('#pgPill, #pgNow').count(), 0);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('zoom: no buttons anywhere, a HUD shows the percentage while zooming and fades', { timeout: 120000 }, async () => {
  // Word in Page mode: its reading mode has no zoom, the same gestures and keys change the text size there (below)
  const page = await app.open(browser, 'index.html', { seed: `localStorage.setItem('bitik.read', 'page');` });
  for (const f of ['qidiruv.pdf', 'qidiruv.docx', 'qidiruv.txt']) {
    await app.openFile(page, f);
    assert.equal(await page.locator('#zIn, #zOut, #zLbl, #landBtn, #rotL, #rotR').count(), 0, f);
    const b = await page.locator('#vbody').boundingBox();
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    await page.keyboard.down('Control'); await page.mouse.wheel(0, -120); await page.mouse.wheel(0, -120); await page.keyboard.up('Control');
    await page.waitForTimeout(100);
    const hud = await page.evaluate(() => { const h = document.querySelector('#zHud'); return { text: h.textContent, shown: +getComputedStyle(h).opacity > 0.5 }; });
    assert.ok(hud.shown && /^1[2-3]\d%$/.test(hud.text), f + ': ' + JSON.stringify(hud));
    await page.waitForTimeout(1200);
    assert.equal(await page.evaluate(() => +getComputedStyle(document.querySelector('#zHud')).opacity), 0, f + ': the HUD did not fade');
    await page.evaluate(() => window.bitikBack());
  }
  await page.context().close();
});

test('Word reading mode: + and − change the text size, 0 puts it back', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html', { seed: `localStorage.setItem('bitik.read', 'read');` });
  await app.openFile(page, 'qidiruv.docx');
  const size = () => page.evaluate(() => +localStorage.getItem('bitik.readsize') || 100);
  const font = () => page.evaluate(() => { const p = document.querySelector('#docxHost article p'); return p.getBoundingClientRect().height; });
  const h0 = await font();
  await page.keyboard.press('+'); await page.waitForTimeout(400);
  assert.equal(await size(), 115);
  assert.ok(await font() > h0, 'the text did not grow');
  await page.keyboard.press('-'); await page.keyboard.press('-'); await page.waitForTimeout(400);
  assert.equal(await size(), 85);
  await page.keyboard.press('0'); await page.waitForTimeout(400);
  assert.equal(await size(), 100);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('photo: on black edge to edge, Back and ⋮ float over it, one tap hides them with the system bars', { timeout: 120000 }, async () => {
  for (const scheme of ['light', 'dark']) {
    const page = await start({ colorScheme: scheme });
    await incoming(page, 'foto-katta.jpg', 4000);
    const st = await page.evaluate(() => {
      const vis = s => { const e = document.querySelector(s); return !!e && getComputedStyle(e).display !== 'none' && e.getBoundingClientRect().width > 2; };
      const v = document.querySelector('#viewer'), body = document.querySelector('#vbody').getBoundingClientRect(), b = document.querySelector('#backBtn').getBoundingClientRect();
      return { viewerBg: getComputedStyle(v).backgroundColor, stageBg: getComputedStyle(document.querySelector('#stage')).backgroundColor, bodyTop: Math.round(body.top), bodyBottom: Math.round(innerHeight - body.bottom),
        back: vis('#backBtn'), more: vis('#moreBtn'), tag: vis('#vTag'), name: vis('#vName'), foot: vis('#vfoot'), round: getComputedStyle(document.querySelector('#backBtn')).borderRadius, size: [b.width, b.height], overPhoto: b.top >= body.top };
    });
    assert.deepEqual(st, { viewerBg: 'rgb(0, 0, 0)', stageBg: 'rgb(0, 0, 0)', bodyTop: 0, bodyBottom: 0, back: true, more: true, tag: false, name: false, foot: false, round: '22px', size: [44, 44], overPhoto: true }, scheme);
    assert.equal(await page.getByRole('button', { name: 'Orqaga' }).count(), 1);
    assert.deepEqual((await calls(page, 'setBars')).pop(), ['#000000', '#000000'], scheme + ': the system bars should be black');
    // one tap: buttons and system bars go; another: they come back
    const box = await page.locator('#vbody').boundingBox();
    await page.mouse.click(box.x + box.width / 2, box.y + box.height / 2); await page.waitForTimeout(600);
    assert.equal(await page.locator('#backBtn').isVisible(), false);
    await page.mouse.click(box.x + box.width / 2, box.y + box.height / 2); await page.waitForTimeout(600);
    assert.equal(await page.locator('#backBtn').isVisible(), true);
    assert.deepEqual(await calls(page, 'setImmersive'), [[true], [false]]);
    // the ⋮ button opens the same menu
    await page.click('#moreBtn'); await page.waitForSelector('.vsheet-back.open');
    assert.ok((await rowIds(page)).includes('rot'));
    await page.keyboard.press('Escape'); await closedMenu(page);
    // leaving the photo gives the bars their colour back and the viewer its top bar
    await page.evaluate(() => window.bitikBack());
    await incoming(page, 'qidiruv.txt', 1500);
    assert.notDeepEqual((await calls(page, 'setBars')).pop(), ['#000000', '#000000']);
    assert.equal(await page.evaluate(() => document.querySelector('#viewer').classList.contains('photo')), false);
    assert.equal(await page.locator('#vName').isVisible(), true);
    assert.deepEqual(page.errors, []);
    await page.context().close();
  }
});

test('file info: name, type, size and what is known; never a path, an address or a token', { timeout: 120000 }, async () => {
  const page = await start();
  const info = async () => { await openMenu(page); await page.click('.vs-row[data-row="info"]'); await page.waitForSelector('.vdlg'); const t = await dlgText(page); await page.keyboard.press('Escape'); return t.replace(/\s+/g, ' ').trim(); };
  await incoming(page, 'qidiruv.pdf');
  let t = await info();
  assert.match(t, /^Fayl haqida Nomi qidiruv\.pdf Turi PDF Hajmi [\d,]+ KB Sahifalar 3 Yopiş$/, t);
  assert.equal(await page.evaluate(() => document.activeElement.id), 'moreBtn', 'focus should return to ⋮ when the dialog closes');
  await page.evaluate(() => window.bitikBack());
  await incoming(page, 'foto-katta.jpg', 4000);
  t = await info();
  assert.match(t, /Turi Rasm \(JPG\)/); assert.match(t, /Ölçamlari 6000 × 4500/);
  await page.evaluate(() => window.bitikBack());
  await incoming(page, 'kop-varaq.xlsx', 3000);
  assert.match(await info(), /Turi Excel \(XLSX\) Hajmi [\d,]+ KB Varaqlar 2/);
  await page.evaluate(() => window.bitikBack());
  // a file two folders deep in an archive: only its own name
  await incoming(page, 'arxiv.zip');
  assert.match(await info(), /Nomi arxiv\.zip .*Fayllar 2/);
  await page.getByText('ichki', { exact: true }).click(); await page.waitForTimeout(400);
  await page.getByText('evil.docx', { exact: true }).click(); await page.waitForTimeout(2500);
  t = await info();
  assert.match(t, /Nomi evil\.docx Turi Word \(DOCX\)/);
  const tokens = (await calls(page, 'setOpenDoc')).map(c => c[0]).filter(Boolean);
  for (const bad of ['ichki/', 'content://', '/__file/', 'blob:', ...tokens]) assert.ok(!t.includes(bad), 'file info shows ' + bad + ': ' + t);
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

/* night reading: only in the dark theme, only for pages (PDF, Word); photos and themed views are left alone */
const nightState = page => page.evaluate(() => {
  // Word: the pages in Page mode; in the reading view the white column behind the text (the wrapper) is what turns dark
  const c = document.querySelector('.pdfpage canvas'), host = document.querySelector('.docxhost'), sec = host && host.querySelector(host.classList.contains('rd') ? '.docx-wrapper' : 'section.docx');
  return { on: document.querySelector('#viewer').classList.contains('night'), filter: getComputedStyle(c || sec).filter, row: !!document.querySelector('.vs-row[data-row="night"]'), checked: (document.querySelector('.vs-row[data-row="night"]') || { getAttribute: () => null }).getAttribute('aria-checked'), stored: localStorage.getItem('bitik.night') };
});
const COUNT_NIGHT = `document.addEventListener('bitik:night', e => { (window.__night = window.__night || []).push(e.detail.on); });`;

test('night reading: the menu switch works in the dark theme only, and follows Settings, data-theme and the system', { timeout: 180000 }, async () => {
  // light system theme: no switch, and a stored "on" changes nothing
  let page = await app.open(browser, 'index.html', { colorScheme: 'light', seed: `localStorage.setItem('bitik.night', '1');` });
  await app.openFile(page, 'qidiruv.pdf');
  await openMenu(page);
  let s = await nightState(page);
  assert.deepEqual([s.on, s.row, s.filter], [false, false, 'none'], 'light theme: ' + JSON.stringify(s));
  // the app forced dark by the theme setting: the stored "on" applies
  await page.evaluate(() => { document.documentElement.dataset.theme = 'dark'; document.dispatchEvent(new CustomEvent('bitik:theme')); });
  s = await nightState(page);
  assert.deepEqual([s.on, s.row, s.checked], [true, true, 'true'], 'data-theme=dark: ' + JSON.stringify(s));
  assert.match(s.filter, /invert/);
  await page.context().close();

  // dark system theme: off by default; the switch turns it on and tells Settings
  page = await app.open(browser, 'index.html', { colorScheme: 'dark', seed: COUNT_NIGHT });
  await app.openFile(page, 'qidiruv.pdf');
  await openMenu(page);
  s = await nightState(page);
  assert.deepEqual([s.on, s.row, s.checked, s.stored, s.filter], [false, true, 'false', null, 'none']);
  assert.equal(await page.getAttribute('.vs-row[data-row="night"]', 'role'), 'switch');
  await page.click('.vs-row[data-row="night"]');
  s = await nightState(page);
  assert.deepEqual([s.on, s.checked, s.stored], [true, 'true', '1']);
  assert.match(s.filter, /invert\(0\.86\) hue-rotate\(180deg\)/);
  assert.deepEqual(await page.evaluate(() => window.__night), [true], 'the switch must dispatch bitik:night');
  assert.equal(await page.locator('.vsheet-back.open').count(), 1, 'the menu stays open after the switch');
  // the page turns a dark surface, not pure black, with light text
  const px = await page.evaluate(() => { const c = document.querySelector('.pdfpage[data-p="1"]'), r = c.getBoundingClientRect(); return [r.left + 10, r.top + 10]; });
  await page.keyboard.press('Escape'); await closedMenu(page);
  const shot = await page.screenshot({ clip: { x: px[0], y: px[1], width: 4, height: 4 } });
  const rgb = await page.evaluate(b64 => new Promise(res => { const i = new Image(); i.onload = () => { const c = document.createElement('canvas'); c.width = i.width; c.height = i.height; const g = c.getContext('2d'); g.drawImage(i, 0, 0); res([...g.getImageData(1, 1, 1, 1).data.slice(0, 3)]); }; i.src = 'data:image/png;base64,' + b64; }), shot.toString('base64'));
  assert.ok(rgb.every(v => v > 20 && v < 60), 'a night page should be a dark grey surface, not white or pure black: ' + rgb);
  // Settings changes it while the document is open (and the menu follows)
  await openMenu(page);
  await page.evaluate(() => { localStorage.setItem('bitik.night', '0'); document.dispatchEvent(new CustomEvent('bitik:night', { detail: { on: false } })); });
  s = await nightState(page);
  assert.deepEqual([s.on, s.checked], [false, 'false'], 'bitik:night from Settings was not applied');
  await page.evaluate(() => { localStorage.setItem('bitik.night', '1'); document.dispatchEvent(new CustomEvent('bitik:night', { detail: { on: true } })); });
  assert.equal((await nightState(page)).on, true);
  // the theme forced light: off and no switch; back to the system (dark): on again
  await page.evaluate(() => { document.documentElement.dataset.theme = 'light'; document.dispatchEvent(new CustomEvent('bitik:theme')); });
  s = await nightState(page);
  assert.deepEqual([s.on, s.row], [false, false]);
  await page.evaluate(() => { delete document.documentElement.dataset.theme; document.dispatchEvent(new CustomEvent('bitik:theme')); });
  assert.equal((await nightState(page)).on, true);
  // the system switches to light
  await page.emulateMedia({ colorScheme: 'light' }); await page.waitForTimeout(100);
  assert.equal((await nightState(page)).on, false, 'the media query change was not followed');
  await page.emulateMedia({ colorScheme: 'dark' }); await page.waitForTimeout(100);
  assert.equal((await nightState(page)).on, true);
  await page.keyboard.press('Escape'); await closedMenu(page);
  // find marks stay visible over the dark page
  await page.keyboard.press('Control+f'); await page.fill('#findIn', 'kelishuv'); await page.waitForTimeout(900);
  assert.deepEqual(await page.evaluate(() => { const m = getComputedStyle(document.querySelector('.pdfhl i')); return [m.mixBlendMode, +m.opacity >= 0.35]; }), ['normal', true]);
  await page.evaluate(() => window.bitikBack()); await page.evaluate(() => window.bitikBack());
  // Word pages turn dark too, pictures inside are turned back; photos and themed views are untouched
  for (const mode of ['read', 'page']) {
    await page.evaluate(m => localStorage.setItem('bitik.read', m), mode);
    await app.openFile(page, 'qidiruv.docx');
    assert.equal(await page.evaluate(() => document.querySelector('.docxhost').classList.contains('rd')), mode === 'read');
    assert.match((await nightState(page)).filter, /invert/, mode);
    // turned once, not twice: the text is light on dark in both modes
    assert.equal(await page.evaluate(() => getComputedStyle(document.querySelector('.docxhost.rd section.docx') || document.body).filter), 'none', mode);
    await page.evaluate(() => window.bitikBack());
  }
  await app.openFile(page, 'foto-katta.jpg', 4000);
  assert.equal(await page.evaluate(() => getComputedStyle(document.querySelector('#pic')).filter), 'none');
  await page.click('#moreBtn'); await page.waitForSelector('.vsheet-back.open');
  assert.ok(!(await rowIds(page)).includes('night'), 'no night switch where it does nothing');
  await page.keyboard.press('Escape'); await closedMenu(page);
  await page.evaluate(() => window.bitikBack());
  await app.openFile(page, 'qidiruv.txt', 2000);
  assert.equal(await page.evaluate(() => [...document.querySelectorAll('#vbody *')].every(e => getComputedStyle(e).filter === 'none')), true, 'the text view must not be filtered');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});

test('the language changes in place while the sheet, the page counter and a dialog are open', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'qidiruv.pdf');
  await openMenu(page);
  await page.focus('.vs-row[data-row="rot"]');
  await page.evaluate(() => I18N.setLang('en'));
  const labels = () => page.evaluate(() => [...document.querySelectorAll('.vs-row .vs-lbl')].map(x => x.textContent));
  assert.deepEqual(await labels(), ['Find in document', 'Go to page', 'Rotate left', 'File info']);
  assert.equal(await page.getAttribute('.vsheet', 'aria-label'), 'Document menu');
  assert.equal(await page.evaluate(() => document.activeElement.dataset.row), 'rot', 'the focus should stay on the same row');
  assert.equal(await page.getAttribute('#pgPill', 'aria-label'), 'Page 1 of 3. Go to page');
  await page.click('.vs-row[data-row="page"]');
  await page.fill('#pgIn', '7'); await page.press('#pgIn', 'Enter');
  await page.evaluate(() => I18N.setLang('ru'));
  assert.deepEqual(await page.evaluate(() => [document.querySelector('.vdlg h2').textContent, document.querySelector('#pgErr').textContent, document.querySelector('#pgIn').value]), ['Перейти к странице', 'Введите число от 1 до 3.', '7']);
  await page.keyboard.press('Escape');
  await openMenu(page);
  await page.evaluate(() => I18N.setLang('uz'));
  assert.deepEqual(await labels(), ['Hujjatdan qidiriş', 'Sahifaga ötiş', 'Çapga buriş', 'Fayl haqida']);
  assert.equal(await page.getAttribute('#pgPill', 'aria-label'), '1-sahifa, jami 3. Sahifaga ötiş');
  assert.deepEqual(page.errors, []);
  await page.context().close();
});
