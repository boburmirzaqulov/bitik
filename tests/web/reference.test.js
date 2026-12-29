'use strict';
/* The frozen page (tests/parity/reference/, tests/lib/reference.js): the native home page, Settings and Diagnostics are compared with it, so a change of
   it would move the measure itself without anybody noticing. And it is no part of the app. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const app = require('../lib/app');
const reference = require('../lib/reference');
const { openNative } = require('../lib/native');
const T = require('../parity/targets');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { if (browser) await browser.close(); });

test('the reference is as it was frozen', () => {
  assert.equal(reference.changed(), null, 'on purpose? tests/parity/README.md, "The reference", says what goes with it');
  const file = path.join(reference.DIR, 'index.html'), was = fs.readFileSync(file);
  try { fs.appendFileSync(file, '\n'); assert.equal(reference.changed(), 'index.html', 'a change is not seen'); } finally { fs.writeFileSync(file, was); }
});

test('nothing of it is in the app: not a file, and no home page on the page', () => {
  const page = fs.readFileSync(path.join(app.ASSETS, 'index.html'), 'utf8');
  for (const [name, has] of Object.entries({ 'the home page': /id="home"/, Settings: /id="settings"/, Diagnostics: /diagText/ })) {
    assert.match(reference.read('index.html'), has, 'this test looks for the wrong thing: ' + name);
    assert.doesNotMatch(page, has, name);
  }
  assert.doesNotMatch(fs.readFileSync(path.join(__dirname, '../../build.sh'), 'utf8'), /tests\/parity/);
});

test('it still opens, with the words of today, and has every screen that is measured on it', { timeout: 60000 }, async () => {
  const n = await openNative(browser, { reference: true, lang: 'en' }), page = n.page;
  assert.equal(await page.locator('#hFirst').isVisible(), true);
  assert.equal(await page.textContent('#openBtn span'), await page.evaluate(() => I18N.T('Fayl oçiş')));
  await page.click('#setBtn'); await page.waitForSelector('#awakeSw'); await page.click('#diagBtn'); await page.waitForSelector('.diag');
  assert.equal(await page.locator('.diag [data-a="home"]').count(), 0, 'there is no other home page to go to');
  assert.deepEqual(page.errors, []); await page.context().close();
  const on = r => new Set(Object.values(T.TARGETS).filter(t => !!T.STATES[t.state].reference === r).map(t => t.state));
  assert.ok(on(true).size > 20 && on(false).size > 20); for (const s of on(false)) assert.doesNotMatch(JSON.stringify(T.STATES[s].steps), /#recent|#favList|#setBtn|#hq/, s + ' needs the reference');
});
