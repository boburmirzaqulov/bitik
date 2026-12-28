'use strict';
/* Changes of a table that are in no file yet. They are asked about before another file takes the place of the table (another app can send one at any time), they count
   as saved only when the file that was written has them, and the phone goes on taking the table for the open document as long as it is on the screen. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');
const { openNative } = require('../lib/native');
const { zip } = require('../lib/archives');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const QUESTION = 'Jadvaldagi özgarişlar saqlanmagan.', table = word => `ism;soni\n${word};5\n`;
/** A table with one change, on a screen with a native home page: `said` has what the phone hears, in order. */
async function changed({ file, open } = {}) {
  const { page, lib } = await openNative(browser, { seed: `window.__said = []; for (const k of ['saveFile', 'setOpenDoc', 'documentIsShown', 'homeIsWanted', 'finishView']) BitikAndroid[k] = (...a) => { window.__said.push([k, ...a]); }; BitikAndroid.nativeHome = () => true;` });
  page.setDefaultTimeout(8000);
  const settled = async () => { await page.waitForFunction(() => { const v = document.querySelector('#vbody'); return v.firstChild && !v.querySelector('.loading'); }); await page.waitForTimeout(100); };
  const give = (name, data, more = {}) => page.evaluate(([name, b64, more]) => { const u = Uint8Array.from(atob(b64), c => c.charCodeAt(0)); window.bitikIncoming(JSON.stringify({ url: URL.createObjectURL(new Blob([u])), name, size: u.length, uri: 'content://test.files/' + name, token: 'token-' + name, ...more })); }, [name, Buffer.from(data).toString('base64'), more]);
  const edit = async v => { await page.click('td[data-a="B2"]'); await page.fill('#cellIn', v); await page.click('#cellOk'); };
  const t = { page, lib, give, edit, settled,
    name: () => page.textContent('#vName'), cell: () => page.textContent('td[data-a="B2"]'), asked: () => page.locator('.dlg-back', { hasText: QUESTION }).count(), press: label => page.locator('.dlg-back').getByText(label, { exact: true }).click(),
    back: () => page.evaluate(() => window.bitikBack()), saved: (ok, n = 'a.csv') => page.evaluate(([ok, n]) => window.bitikSaved(ok, n), [ok, n]),
    files: () => page.evaluate(() => window.__said.filter(x => x[0] === 'saveFile').map(x => new TextDecoder().decode(Uint8Array.from(atob(x[3]), c => c.charCodeAt(0))))),
    said: async () => page.evaluate(() => window.__said.splice(0)), written: n => page.waitForFunction(n => window.__said.filter(x => x[0] === 'saveFile').length === n, n) };
  await give(...(file || ['jadval.csv', table('olma')])); await settled(); if (open) { await open(t); await settled(); }
  await page.click('#editBtn'); await edit('7'); return t;
}
const end = t => t.page.context().close();

test('another file over a table with unsaved changes: it is asked first, and "Bekor qiliş" keeps everything as it was', { timeout: 60000 }, async () => {
  const t = await changed(); await t.said();
  await t.give('yangi.txt', 'yangi hujjat'); assert.equal(await t.asked(), 1); assert.equal(await t.name(), 'jadval.csv'); assert.equal(await t.cell(), '7');
  // the phone had covered the page for the new file and would show that again after a restart: it hears that the table is what there is
  assert.deepEqual(await t.said(), [['setOpenDoc', 'token-jadval.csv', '[]'], ['documentIsShown']]);
  await t.press('Bekor qiliş'); assert.equal(await t.asked(), 0); assert.equal(await t.cell(), '7'); assert.deepEqual(await t.said(), [], 'nothing was opened, closed or saved');
  assert.deepEqual(JSON.parse(t.lib.text('bitik.recent.v1')).map(r => r.name), ['jadval.csv'], 'a file that was not opened is no recent one');
  await t.edit('8'); await t.back(); assert.equal(await t.asked(), 1, 'the changes are still unsaved ones'); assert.equal(await t.name(), 'jadval.csv');
  await end(t);
});
test('"Saqlamasdan çiqiş" opens the new file at once, and the phone hears of it', { timeout: 60000 }, async () => {
  const t = await changed(); await t.give('yangi.txt', 'yangi hujjat', { external: true }); await t.said();
  await t.press('Saqlamasdan çiqiş'); await t.settled(); assert.equal(await t.name(), 'yangi.txt'); assert.match(await t.page.textContent('#vbody'), /yangi hujjat/); assert.equal(await t.asked(), 0);
  const s = await t.said(); assert.deepEqual(s.filter(x => x[0] === 'setOpenDoc').pop(), ['setOpenDoc', 'token-yangi.txt', '[]']); assert.ok(!s.some(x => x[0] === 'saveFile'));
  await t.back(); assert.ok((await t.said()).some(x => x[0] === 'finishView'), 'Back goes to the app that sent it');
  await end(t);
});
test('"Saqlaş" saves, and the new file opens when it is saved; when it is not, the table stays', { timeout: 60000 }, async () => {
  const t = await changed();
  await t.give('yangi.txt', 'yangi hujjat'); await t.press('Saqlaş'); await t.written(1); assert.equal(await t.name(), 'jadval.csv', 'not before the answer'); assert.match((await t.files())[0], /olma[;,]7/);
  await t.saved(false); await t.page.waitForTimeout(100); assert.equal(await t.name(), 'jadval.csv'); assert.equal(await t.cell(), '7');
  await t.back(); assert.equal(await t.asked(), 1, 'still unsaved'); await t.press('Bekor qiliş');
  await t.give('yangi.txt', 'yangi hujjat'); await t.press('Saqlaş'); await t.written(2); await t.saved(true); await t.settled(); assert.equal(await t.name(), 'yangi.txt');
  await end(t);
});
test('one more file while the question is on the screen: the newest is the one that comes', { timeout: 60000 }, async () => {
  const t = await changed(); await t.give('ikki.txt', 'ikkinchi'); await t.give('uch.txt', 'uchinchi'); assert.equal(await t.asked(), 1);
  await t.press('Saqlamasdan çiqiş'); await t.settled(); assert.equal(await t.name(), 'uch.txt');
  await end(t);
});
test('without unsaved changes nothing is asked', { timeout: 60000 }, async () => {
  const t = await changed(); await t.page.click('#editBtn'); await t.written(1); await t.saved(true);
  await t.give('yangi.txt', 'yangi hujjat'); await t.settled(); assert.equal(await t.asked(), 0); assert.equal(await t.name(), 'yangi.txt');
  await end(t);
});
test('Back that was quicker than the question does not throw the changes away', { timeout: 60000 }, async () => {
  const t = await changed(); await t.give('yangi.txt', 'yangi hujjat'); await t.page.evaluate(() => window.bitikHome());          // the native home page is in front, and wants the page to be empty
  assert.equal(await t.page.evaluate(() => window.bitikIdle()), false, 'the page may not be given up');
  await t.give('uch.txt', 'uchinchi'); assert.equal(await t.asked(), 1); assert.equal(await t.cell(), '7'); assert.deepEqual((await t.said()).pop(), ['documentIsShown']);
  await end(t);
});

test('changes made while the file is being written are not saved with it', { timeout: 60000 }, async () => {
  for (const how of ['the button', 'the question']) {
    const t = await changed(); if (how === 'the button') await t.page.click('#editBtn'); else { await t.back(); await t.press('Saqlaş'); }
    await t.written(1); await t.edit('8'); await t.saved(true); await t.page.waitForTimeout(100);
    assert.equal(await t.name(), 'jadval.csv', how + ': the table stays'); assert.equal(await t.cell(), '8'); assert.equal(await t.page.textContent('#editLbl'), 'Saqlaş');
    await t.back(); assert.equal(await t.asked(), 1, how + ': they are asked about'); await t.press('Saqlaş'); await t.written(2); assert.match((await t.files())[1], /olma[;,]8/);
    await t.saved(true); await t.page.waitForTimeout(100); assert.equal(await t.page.locator('#viewer').isVisible(), false, how + ': and now everything is saved');
    await end(t);
  }
});
test('two saves under way: an answer never stands for more than what was surely saved', { timeout: 60000 }, async () => {
  for (const answers of [[false, true], [true, false]]) {          // the second was called off in the phone's window, while the first was still being written or after that
    const t = await changed(); await t.page.click('#editBtn'); await t.written(1); await t.edit('8'); await t.page.click('#editBtn'); await t.written(2);
    for (const ok of answers) await t.saved(ok); await t.page.waitForTimeout(50);
    await t.back(); assert.equal(await t.asked(), 1, '8 is in no file: ' + answers);
    await t.press('Saqlaş'); await t.written(3); await t.saved(true); await t.page.waitForTimeout(100); assert.equal(await t.page.locator('#viewer').isVisible(), false);
    await end(t);
  }
});

test('"Saqlamasdan tugatiş" on a table from an archive: it is still in the archive, and Back leads to its list', { timeout: 60000 }, async () => {
  const t = await changed({ file: ['a.zip', zip([{ name: 'papka/jadval.csv', data: table('olma') }]), { external: true }], open: async t => { await t.page.locator('.arc-list li').first().click(); await t.page.waitForTimeout(100); await t.page.locator('.arc-list li', { hasText: 'jadval.csv' }).click(); } });
  const facts = async () => (await t.page.textContent('#vMeta')).split(' · ')[0]; assert.equal(await facts(), 'a.zip içida');
  await t.page.click('#editDone'); await t.press('Saqlamasdan tugatiş'); await t.page.waitForTimeout(100); await t.settled(); assert.equal(await t.cell(), '5'); assert.equal(await facts(), 'a.zip içida');
  assert.deepEqual((await t.said()).filter(x => x[0] === 'setOpenDoc').pop(), ['setOpenDoc', 'token-a.zip', '["papka/jadval.csv"]']);
  await t.back(); await t.settled(); assert.equal(await t.name(), 'a.zip'); assert.equal(await t.page.locator('.arc-list li', { hasText: 'jadval.csv' }).count(), 1);
  await end(t);
});
test('and on a table that another app sent, Back still leads there', { timeout: 60000 }, async () => {
  const t = await changed({ file: ['jadval.csv', table('olma'), { external: true }] }); await t.page.click('#editDone'); await t.press('Saqlamasdan tugatiş'); await t.page.waitForTimeout(100); await t.settled(); await t.said();
  await t.back(); assert.ok((await t.said()).some(x => x[0] === 'finishView')); await end(t);
});

const type = async (t, v) => { await t.page.click('td[data-a="B2"]'); await t.page.fill('#cellIn', v); }, gone = async t => { await t.page.waitForTimeout(100); return !await t.page.locator('#viewer').isVisible(); };
/** The change to 7 is saved, and the table is still being edited. */
const clean = async opts => { const t = await changed(opts); await t.page.click('#editBtn'); await t.written(1); await t.saved(true); return t; };
test('a value typed in a cell and not confirmed with OK is a change like any other', { timeout: 120000 }, async () => {
  const asks = { Back: t => t.back(), 'another file': t => t.give('yangi.txt', 'yangi hujjat'), 'the native home page': t => t.page.evaluate(() => window.bitikHome()).then(() => t.back()) };
  for (const [how, go] of Object.entries(asks)) {
    const t = await clean(); await type(t, '99'); await go(t); assert.equal(await t.asked(), 1, how); assert.equal(await t.cell(), '99', how);
    await t.press('Saqlaş'); await t.written(2); assert.match((await t.files())[1], /olma[;,]99/, how); await end(t);
  }
  let t = await clean(); await type(t, '99'); await t.page.click('#editBtn'); await t.written(2); assert.match((await t.files())[1], /olma[;,]99/, 'the button'); await t.saved(true); await t.back(); assert.equal(await gone(t), true); await end(t);
  t = await clean(); await type(t, '99'); await t.page.click('#editDone'); assert.equal(await t.page.locator('.dlg-back', { hasText: 'Özgarişlar saqlanmagan.' }).count(), 1, '"Tugatiş"'); await t.press('Saqlaş'); await t.written(2); assert.match((await t.files())[1], /olma[;,]99/); await end(t);
  t = await clean(); await type(t, '99'); await t.page.click('td[data-a="A2"]'); assert.equal(await t.cell(), '99', 'another cell'); await t.back(); assert.equal(await t.asked(), 1); await end(t);
});
test('a cell that was only selected, or a value given up with Escape, is no change', { timeout: 60000 }, async () => {
  const lines = 'ism;soni\n"olma\nqizil";5\n';          // the field cannot show the line break: that is no change either
  for (const go of [t => t.back(), t => t.page.click('#editDone'), t => t.give('yangi.txt', 'yangi hujjat')]) {
    const t = await clean({ file: ['jadval.csv', lines] }); await t.page.click('td[data-a="A2"]'); assert.equal(await t.page.inputValue('#cellIn'), 'olmaqizil');
    await go(t); await t.page.waitForTimeout(100); assert.equal(await t.page.locator('.dlg-back').count(), 0); await end(t);
  }
  const t = await clean(); await type(t, '99'); await t.page.press('#cellIn', 'Escape'); assert.equal(await t.cell(), '7'); await t.back(); assert.equal(await t.asked(), 0); assert.equal(await gone(t), true); await end(t);
});
test('a value typed while the file is being written keeps the table on the screen', { timeout: 60000 }, async () => {
  const t = await changed(); await t.back(); await t.press('Saqlaş'); await t.written(1); await type(t, '99'); await t.saved(true);
  assert.equal(await gone(t), false); assert.equal(await t.cell(), '99'); await t.back(); assert.equal(await t.asked(), 1); await end(t);
});

test('a save that never reached the phone does not stand for the next answers', { timeout: 60000 }, async () => {
  const t = await changed(); await t.page.evaluate(() => { const real = BitikAndroid.saveFile; BitikAndroid.saveFile = () => { BitikAndroid.saveFile = real; throw new Error('Java exception was raised during method invocation'); }; });
  await t.back(); await t.press('Saqlaş'); await t.page.locator('.toast', { hasText: 'Saqlaş bekor qilindi' }).waitFor(); assert.equal(await gone(t), false);
  await t.edit('8'); await t.back(); assert.equal(await t.asked(), 1); await t.press('Saqlaş'); await t.written(1); await t.saved(true); assert.equal(await gone(t), true, 'one save, one answer');
  await end(t);
});

test('a file that came while the table was being saved is not lost to an older wish', { timeout: 120000 }, async () => {
  const back = t => t.back(), other = t => t.give('ikki.txt', 'ikkinchi');
  for (const first of [back, other]) {
    let t = await changed(); await first(t); await t.press('Saqlaş'); await t.written(1); await t.give('uch.txt', 'uchinchi'); assert.equal(await t.asked(), 1);
    await t.saved(true); await t.settled(); assert.equal(await t.name(), 'uch.txt', 'the save answers the question'); assert.equal(await t.asked(), 0); await end(t);
    for (const answers of [[true, true], [false, true]]) {
      t = await changed(); await first(t); await t.press('Saqlaş'); await t.written(1); await t.give('uch.txt', 'uchinchi'); await t.press('Saqlaş'); await t.written(2);
      for (const ok of answers) await t.saved(ok); await t.settled(); assert.equal(await t.name(), 'uch.txt', 'saved twice: ' + answers); await end(t);
    }
  }
  const t = await changed(); await other(t); await t.press('Saqlaş'); await t.written(1); await t.give('uch.txt', 'uchinchi'); await t.press('Bekor qiliş'); await t.saved(true); await t.settled(); assert.equal(await t.name(), 'ikki.txt', 'only the newer one was called off'); await end(t);
});
test('a wish of a table that was left does nothing to the next one', { timeout: 60000 }, async () => {
  const t = await changed(); await t.back(); await t.press('Saqlaş'); await t.written(1); await t.give('nok.csv', table('nok')); await t.press('Saqlamasdan çiqiş'); await t.settled();
  await t.page.click('#editBtn'); await t.edit('9'); await t.page.click('#editBtn'); await t.written(2); await t.saved(true); await t.saved(true); assert.equal(await gone(t), false); assert.equal(await t.name(), 'nok.csv');
  await t.back(); assert.equal(await t.asked(), 0, 'both were written'); assert.equal(await gone(t), true); await end(t);
});

test('the answer to "Qurilmaga saqlaş" is not one about the table', { timeout: 60000 }, async () => {
  for (const [answers, leaves] of [[[true, false], false], [[false, true], false], [[true, true], true]]) {
    const t = await changed({ file: ['a.zip', zip([{ name: 'jadval.csv', data: table('olma') }])], open: t => t.page.locator('.arc-list li').first().click() });
    await t.page.click('#moreBtn'); await t.page.click('.vs-row[data-row="save"]'); await t.written(1); assert.match((await t.files())[0], /olma;5/, 'the file as it came');
    await t.back(); await t.press('Saqlaş'); await t.written(2); for (const ok of answers) await t.saved(ok); await t.page.waitForTimeout(100); await t.settled();
    assert.equal(await t.name(), leaves ? 'a.zip' : 'jadval.csv', String(answers)); if (!leaves) { assert.equal(await t.cell(), '7'); await t.back(); assert.equal(await t.asked(), 1, 'the change is still an unsaved one'); }
    await end(t);
  }
});
