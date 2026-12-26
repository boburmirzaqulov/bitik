'use strict';
/* The ordinary paths must keep working under the CSP and the markup guard, with no errors in the console. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const clean = (page, what) => assert.deepEqual(page.errors, [], what + ': errors in the console');

test('home: loads, the language menu in Settings lists five languages', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html');
  assert.match(await app.text(page, '#home'), /Fayl o/);
  await page.click('#setBtn');
  await page.click('#langRow');
  await page.waitForTimeout(300);
  assert.equal(await page.locator('.bk-langmenu button').count(), 5);
  clean(page, 'home');
  await page.context().close();
});

for (const [lang, expected] of [['uzc', /Файл очиш/], ['ru', /Открыть файл/], ['en', /Open a file/], ['kaa', /Fayl/]]) {
  test(`home: interface in "${lang}"`, { timeout: 60000 }, async () => {
    const page = await app.open(browser, 'index.html', { lang });
    assert.match(await app.text(page, '#home'), expected);
    clean(page, 'home ' + lang);
    await page.context().close();
  });
}

test('archive: .tar through libarchive (WebAssembly worker), file inside opens', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'arxiv.tar', 4000);
  const list = await app.text(page);
  assert.ok(list.includes('data.json') && list.includes('papka'), 'archive listing: ' + list);
  await page.getByText('data.json', { exact: true }).first().click();
  await page.waitForTimeout(2500);
  assert.ok((await app.text(page)).includes('"a": 1'), 'JSON from the archive was not shown pretty-printed');
  clean(page, 'tar');
  await page.context().close();
});

test('archive: .zip folder navigation', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'arxiv.zip', 2500);
  await page.getByText('ichki', { exact: true }).first().click();
  await page.waitForTimeout(600);
  assert.ok((await app.text(page)).includes('evil.docx'));
  await page.getByText('readme.txt', { exact: true }).count();
  clean(page, 'zip');
  await page.context().close();
});

test('PDF: page is drawn; a protected PDF asks for the password and opens with it', { timeout: 120000 }, async () => {
  let page = await app.open(browser, 'index.html');
  await app.openFile(page, 'normal.pdf');
  assert.ok(await page.locator('#vbody canvas').count() >= 1, 'no PDF page was drawn');
  clean(page, 'pdf');
  await page.context().close();

  page = await app.open(browser, 'index.html');
  await app.openFile(page, 'parol.pdf', 3000);
  assert.equal(await page.locator('#pwForm').count(), 1, 'the password form did not appear');
  await page.fill('#pwIn', '1234');
  await page.press('#pwIn', 'Enter');
  await page.waitForTimeout(3500);
  assert.ok(await page.locator('#vbody canvas').count() >= 1, 'the PDF did not open with the right password');
  assert.equal(await page.evaluate(() => location.pathname), '/index.html', 'submitting the password form navigated');
  clean(page, 'password pdf');
  await page.context().close();
});

test('Word and PowerPoint are rendered', { timeout: 120000 }, async () => {
  let page = await app.open(browser, 'index.html');
  await app.openFile(page, 'evil.docx');
  assert.ok(await page.locator('#vbody section.docx').count() >= 1, 'docx-preview rendered no page');
  await page.context().close();

  page = await app.open(browser, 'index.html');
  await app.openFile(page, 'evil.pptx', 5000);
  assert.equal(await page.locator('.pptx-preview-slide-wrapper').count(), 1, 'the slide was not rendered');
  assert.ok((await app.text(page)).includes('Slayd'));
  await page.context().close();
});

test('Excel: sheet is shown, edit mode saves an .xlsx', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'normal.xlsx', 3000);
  const sheet = await app.text(page);
  assert.ok(sheet.includes('Olma') && sheet.includes('12000'), 'sheet content: ' + sheet);
  await page.locator('#editBtn, #editLbl').first().click();
  await page.waitForTimeout(600);
  const download = page.waitForEvent('download', { timeout: 8000 });
  await page.getByText('Saqlaş', { exact: true }).first().click();
  assert.equal((await download).suggestedFilename(), 'normal.xlsx');
  clean(page, 'xlsx');
  await page.context().close();
});

test('JSON is pretty-printed and shown as text, not as markup', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'data.json', 2000);
  const shown = await app.text(page);
  assert.ok(shown.includes('"a": 1') && shown.includes('<img src=x'), 'JSON view: ' + shown);
  assert.equal(await page.locator('#vbody img').count(), 0);
  clean(page, 'json');
  await page.context().close();
});

test('editor: script conversion both ways and .docx export', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'editor.html');
  await page.evaluate(() => { document.querySelector('#doc').innerHTML = '<p>Oʻzbekiston Respublikasi. Shahar choʻli, togʻ.</p>'; });
  await page.click('[data-tab="lang"]');
  const step = async (act) => { await page.click(`[data-act="${act}"]`); await page.waitForTimeout(250); return (await app.text(page, '#doc')); };
  assert.equal(await step('toNew'), 'Özbekiston Respublikasi. Şahar çöli, toğ.');
  assert.equal(await step('toCyr'), 'Ўзбекистон Республикаси. Шаҳар чўли, тоғ.');
  assert.equal(await step('toLat'), 'Özbekiston Respublikasi. Şahar çöli, toğ.');
  assert.equal(await step('toOld'), 'Oʻzbekiston Respublikasi. Shahar choʻli, togʻ.');
  const download = page.waitForEvent('download', { timeout: 10000 });
  await page.locator('.btn.primary[data-act="saveDocx"]').click();
  assert.match((await download).suggestedFilename(), /\.docx$/);
  clean(page, 'editor');
  await page.context().close();
});

test('licenses page opens', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'licenses.html');
  assert.ok((await page.evaluate(() => document.body.innerText.length)) > 200);
  clean(page, 'licenses');
  await page.context().close();
});
