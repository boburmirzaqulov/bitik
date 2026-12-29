'use strict';
/* What stands in the document's place: the list of an archive, the question for a password, the card of a file that does not open. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const app = require('../lib/app');
const { zip } = require('../lib/archives');
const { ole, oldWord } = require('../lib/oldoffice');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const settled = page => page.waitForFunction(() => { const v = document.querySelector('#vbody'); return v.firstElementChild && !v.querySelector('.loading'); }, null, { timeout: 60000 });
async function start(name, buffer, opts) { const page = await app.open(browser, 'index.html', opts); await page.setInputFiles('#fileIn', { name, mimeType: 'application/octet-stream', buffer }); await settled(page); return page; }
const names = page => page.locator('.arc-list b').allTextContents();
/* what a screen reader is told of what has the focus */
async function said(page) {
  const cdp = await page.context().newCDPSession(page), { nodes } = await cdp.send('Accessibility.getFullAXTree');
  const n = nodes.find(n => (n.properties || []).some(p => p.name === 'focused' && p.value.value) && n.role.value !== 'RootWebArea'); await cdp.detach();
  return n && { role: n.role.value, name: n.name.value, description: n.description ? n.description.value : '', invalid: ((n.properties.find(p => p.name === 'invalid') || {}).value || {}).value };
}

test('the list of an archive with the keyboard: into a folder, a file, and back', { timeout: 60000 }, async () => {
  const page = await start('a.zip', zip([{ name: 'papka/ikki.txt', data: 'ikkinçi' }, { name: 'bir.txt', data: 'birinçi' }]));
  await page.focus('.crumbs button'); await page.keyboard.press('Tab');
  let s = await said(page); assert.equal(s.role, 'button'); assert.match(s.name, /^papka 1 ta fayl/);
  await page.keyboard.press('Tab'); assert.match((await said(page)).name, /bir\.txt/);
  await page.keyboard.press('Shift+Tab'); await page.keyboard.press('Enter'); assert.deepEqual(await names(page), ['ikki.txt']);
  await page.focus('.arc-list li'); await page.keyboard.press('Space'); await page.waitForFunction(() => document.querySelector('pre.src')); assert.equal(await app.text(page), 'ikkinçi');
  assert.deepEqual(page.errors, []); await page.context().close();
});

test('the list of an archive is in the order of localeCompare, and does not ask it for every pair', { timeout: 60000 }, async () => {
  const some = ['10.txt', '9.txt', 'a.txt', 'B.txt', 'Ö.txt', 'o.txt', 'ş.txt', 's.txt', 'Ғ.txt', 'г.txt', '_.txt', 'é.txt', 'e.txt', 'A2.txt', 'a10.txt'];
  const seed = 'window.__compared = 0; { const own = String.prototype.localeCompare; String.prototype.localeCompare = function (...a) { window.__compared++; return own.apply(this, a); }; }';
  const page = await start('a.zip', zip([...some, ...some.map(n => n.replace('.txt', '/x.txt'))].map(name => ({ name, data: 'x' }))), { seed });
  assert.equal(await page.evaluate(() => window.__compared), 0);
  const want = await page.evaluate(l => l.sort((x, y) => x.localeCompare(y, undefined, { numeric: true })), some);
  assert.deepEqual(await names(page), [...want.map(n => n.replace('.txt', '')).sort((x, y) => x.localeCompare(y, 'en', { numeric: true })), ...want]);
  assert.deepEqual(page.errors, []); await page.context().close();
});

test('the question for a password says what it is for, and what was wrong', { timeout: 60000 }, async () => {
  const files = [{ name: 'bir.txt', data: 'birinçi', enc: 'aes', pw: 'sir' }];
  for (const [name, buffer, what] of [['a.zip', zip(files), 'Arxiv parol bilan himoyalangan'], ['a.pdf', fs.readFileSync(app.sample('parol.pdf')), 'PDF parol bilan himoyalangan']]) {
    const page = await start(name, buffer), focused = () => page.waitForFunction(() => document.activeElement.id === 'pwIn' && !document.activeElement.value);
    await focused(); assert.deepEqual(await said(page), { role: 'textbox', name: 'Parol', description: what, invalid: 'false' }, name);
    await page.fill('#pwIn', 'xato'); await page.keyboard.press('Enter'); await page.waitForSelector('#pwSays'); await focused();
    const s = await said(page); assert.equal(s.name, 'Parol'); assert.ok(s.description.startsWith(what + ' Parol notöğri'), s.description); assert.equal(s.invalid, 'true');
    await page.context().close();
  }
});

test('an Office file with a password is not called damaged, and an old one under a new name opens', { timeout: 120000 }, async () => {
  const locked = ole([['EncryptionInfo', Buffer.alloc(64, 4)], ['EncryptedPackage', Buffer.alloc(5000, 7)]]);
  for (const name of ['a.docx', 'a.pptx', 'a.xlsx', 'a.doc', 'a.ppt', 'a.xls']) {
    const page = await start(name, locked), text = await app.text(page);
    assert.match(text, /Fayl parol bilan himoyalangan/, name); assert.doesNotMatch(text, /buzilgan/, name); await page.context().close();
  }
  const page = await start('eski.docx', oldWord('eski hujjat matni')); assert.match(await app.text(page), /eski hujjat matni/); await page.context().close();
});
