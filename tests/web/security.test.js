'use strict';
/* A hostile file must never run code inside the app, move the app to another page, or leave the app
   without the user's say-so. Every payload in tests/make_samples.py only sets window.PWNED. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');
const { tar, sevenZip, zip } = require('../lib/archives');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

/* What must hold on the viewer page after a hostile file was opened and everything was tapped. */
async function assertContained(page, label) {
  assert.deepEqual(page.hits, [], label + ': a payload ran');
  assert.deepEqual(page.navs, [], label + ': the app was navigated');
  const st = await page.evaluate(() => ({
    path: location.pathname,
    draft: localStorage.getItem('bitik.doc.v1'),
    createElement: typeof document.createElement,
    openFrames: document.querySelectorAll('#vbody iframe:not([sandbox=""])').length,
    scriptLinks: [...document.querySelectorAll('#vbody a, #vbody area')].map(a => (a.getAttribute('href') || '') + (a.getAttribute('xlink:href') || '')).filter(h => /script:/i.test(h.replace(/\s/g, ''))).length,
    handlers: [...document.querySelectorAll('#vbody *')].filter(e => [...e.attributes].some(a => /^on/i.test(a.name))).length,
    named: document.querySelectorAll('#vbody img[name], #vbody form[name], #vbody input[name], #vbody iframe[name]').length
  }));
  assert.equal(st.path, '/index.html', label + ': left the viewer');
  assert.equal(st.draft, null, label + ': the editor draft was written');
  assert.equal(st.createElement, 'function', label + ': document.createElement was shadowed');
  assert.equal(st.openFrames, 0, label + ': an unsandboxed frame stayed in the document');
  assert.equal(st.scriptLinks, 0, label + ': a script link stayed in the document');
  assert.equal(st.handlers, 0, label + ': an inline event handler stayed in the document');
  assert.equal(st.named, 0, label + ': a name= attribute that can shadow DOM properties stayed');
}

const HOSTILE = [
  ['evil.docx', 'Zararli hujjat sinovi', ['https://example.com/ok']],
  ['self.docx', 'Ichki havola sinovi', []],
  ['evil.doc', 'Word-HTML sinov matni', ['https://example.com/html']],
  ['self.doc', 'Matn', []],
  ['evil.pptx', 'Slayd', null],
  ['evil.html', null, []],
  ['evil.svg', null, []],
  ['normal.xlsx', 'Olma', []],
  ['normal.pdf', null, []],
  ['data.json', '"a"', []]
];
for (const [file, expectText, expectExternal] of HOSTILE) {
  test(`viewer: ${file} cannot run code, navigate the app or shadow the DOM`, { timeout: 120000 }, async () => {
    const page = await app.open(browser, 'index.html');
    await app.openFile(page, file);
    if (expectText) assert.ok((await app.text(page)).includes(expectText), `${file} was not shown: ${await app.text(page)}`);
    await app.tapEverything(page);
    await assertContained(page, file);
    // links to the outside are handed to the native side (which asks the user); nothing else may go out
    if (expectExternal) assert.deepEqual([...new Set(page.ext)], expectExternal, file + ': unexpected addresses were opened');
    await page.context().close();
  });
}

test('viewer: an .html file is shown in a script-less sandbox', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'evil.html');
  const frames = await page.evaluate(() => [...document.querySelectorAll('#vbody iframe')].map(f => f.getAttribute('sandbox')));
  assert.deepEqual(frames, [''], 'the HTML viewer must be exactly one iframe with sandbox=""');
  assert.deepEqual(page.hits, []);
  await page.context().close();
});

test('viewer: a hostile .docx inside an archive is contained too', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'index.html');
  await app.openFile(page, 'arxiv.zip', 2500);
  await page.getByText('ichki', { exact: true }).first().click();
  await page.waitForTimeout(600);
  await page.getByText('evil.docx', { exact: true }).first().click();
  await page.waitForTimeout(4000);
  assert.ok((await app.text(page)).includes('Zararli hujjat sinovi'));
  await app.tapEverything(page);
  await assertContained(page, 'arxiv.zip > evil.docx');
  await page.context().close();
});

test('viewer: the names in an archive do not reach the objects of the page, and none is lost for its name', { timeout: 120000 }, async () => {
  const set = ['__proto__/belgi.txt', 'constructor/prototype/toString.txt', '__proto__', 'hasOwnProperty', 'oddiy.txt', 'x.constructor'].map((name, i) => ({ name, data: 'matn ' + i }));
  for (const [name, make] of [['x.tar', tar], ['x.7z', sevenZip], ['x.zip', zip]]) {
    // a file and a folder cannot both be called __proto__ in every kind: JSZip, which reads the .zip, keeps them apart
    const page = await app.open(browser, 'index.html'), own = () => page.evaluate(() => [Object.prototype, Function.prototype, Array.prototype].map(o => Object.getOwnPropertyNames(o).sort().join()).join('|') + typeof Object.prototype.toString);
    const before = await own(), rows = page.locator('.arc-list li'), wait = () => page.waitForFunction(() => !document.querySelector('#vbody .loading'));
    const tap = async n => { await page.locator('.arc-list li', { has: page.locator('b', { hasText: new RegExp('^' + n.replace('.', '\\.') + '$') }) }).first().click(); await page.waitForTimeout(80); await wait(); };
    const back = async () => { await page.evaluate(() => window.bitikBack()); await page.waitForTimeout(80); await wait(); };
    await page.setInputFiles('#fileIn', { name, mimeType: 'application/octet-stream', buffer: make(set) }); await rows.first().waitFor(); assert.equal(await own(), before, name + ': an object of the page was changed');
    assert.deepEqual((await page.locator('.arc-list b').allTextContents()).sort(), ['__proto__', '__proto__', 'constructor', 'hasOwnProperty', 'oddiy.txt', 'x.constructor'], name);
    await tap('oddiy.txt'); assert.equal(await app.text(page), 'matn 4', name); await back();
    await tap('__proto__'); await tap('belgi.txt'); assert.equal(await app.text(page), 'matn 0', name); await back(); await back();
    await tap('constructor'); await tap('prototype'); await tap('toString.txt'); assert.equal(await app.text(page), 'matn 1', name); await back(); await back(); await back();
    await tap('x.constructor'); assert.equal(await page.textContent('#vName'), 'x.constructor', name); assert.match(await app.text(page), /\S/);
    assert.equal(await own(), before, name); assert.deepEqual(page.errors.filter(e => /^error/.test(e)), []); await page.context().close();
  }
});

test('editor: importing hostile files keeps only web links, and a tap on a link does nothing', { timeout: 120000 }, async () => {
  for (const file of ['evil.docx', 'evil.html']) {
    const page = await app.open(browser, 'editor.html');
    await app.openFile(page, file, 3000);
    await app.tapEverything(page);
    const hrefs = await page.evaluate(() => [...document.querySelectorAll('#doc a')].map(a => a.getAttribute('href')).filter(Boolean));
    assert.ok(hrefs.every(h => /^https:\/\/example\.com\//.test(h)), file + ': unsafe link kept: ' + hrefs);
    assert.deepEqual(page.hits, [], file + ': a payload ran');
    assert.deepEqual(page.ext, [], file + ': a tap inside the editor opened an address');
    assert.equal(await page.evaluate(() => location.pathname), '/editor.html');
    await page.context().close();
  }
});

test('editor: ?open= accepts only a file the app handed out; the draft survives planted addresses', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'editor.html');
  await page.evaluate(() => { const d = document.querySelector('#doc'); d.innerHTML = '<p>MENING MATNIM</p>'; d.dispatchEvent(new Event('input', { bubbles: true })); });
  await page.waitForTimeout(900);
  assert.ok(await page.evaluate(() => (localStorage.getItem('bitik.doc.v1') || '').includes('MENING MATNIM')), 'the draft was not saved in the first place');
  for (const planted of ['data:text/html,<h1>HACK</h1>', app.BASE + 'licenses.html', '/__file/zzzz', 'editor.html', '/__file/0123456789abcdef?x=1']) {
    await page.goto(app.BASE + 'editor.html?open=' + encodeURIComponent(planted) + '&name=Tolov.html');
    await page.waitForTimeout(1200);
    const st = await page.evaluate(() => ({ text: document.querySelector('#doc').innerText, kept: (localStorage.getItem('bitik.doc.v1') || '').includes('MENING MATNIM'), search: location.search }));
    assert.ok(st.kept && st.text.includes('MENING MATNIM'), 'the draft was replaced through ?open=' + planted);
    assert.equal(st.search, '', 'the planted address stayed in the address bar');
  }
  assert.deepEqual(page.hits, []);
  await page.context().close();
});

test('editor: imported markup cannot shadow DOM methods and break the editor', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'editor.html');
  await app.openFile(page, 'brick.html', 2000);
  await page.reload();
  await page.waitForTimeout(1500);
  const st = await page.evaluate(() => ({ createElement: typeof document.createElement, getElementById: typeof document.getElementById, named: document.querySelectorAll('#doc [name]').length, handlers: document.querySelectorAll('#doc [onclick]').length, text: document.querySelector('#doc').innerText }));
  assert.deepEqual({ createElement: st.createElement, getElementById: st.getElementById, named: st.named, handlers: st.handlers }, { createElement: 'function', getElementById: 'function', named: 0, handlers: 0 });
  assert.ok(st.text.includes('brick'));
  await page.click('[data-tab="lang"]');          // the interface still works after the reload
  assert.deepEqual(page.errors.filter(e => e.startsWith('error:')), []);
  assert.deepEqual(page.hits, []);
  await page.context().close();
});

test('CSP: every page forbids inline scripts, script URLs and files outside the app list', { timeout: 120000 }, async () => {
  for (const name of ['index.html', 'editor.html', 'licenses.html']) {
    const page = await app.open(browser, name);
    const csp = await page.evaluate(() => { const m = document.querySelector('meta[http-equiv="Content-Security-Policy"]'); return m ? m.content : ''; });
    const scriptSrc = (/script-src ([^;]*)/.exec(csp) || [])[1] || '';
    assert.ok(scriptSrc, name + ': no script-src in the CSP');
    assert.ok(!/'unsafe-inline'|'unsafe-eval'|'self'|\*|data:|blob:/.test(scriptSrc.replace(/'wasm-unsafe-eval'/, '')), name + ': script-src is too wide: ' + scriptSrc);
    assert.match(csp, /object-src 'none'/);
    assert.match(csp, /base-uri 'none'/);
    assert.match(csp, /form-action 'none'/);
    // what an attacker with markup injection would try, done here on purpose
    await page.evaluate(() => {
      const s = document.createElement('script'); s.textContent = 'window.PWNED = 90'; document.body.appendChild(s);
      const b = document.createElement('button'); b.setAttribute('onclick', 'window.PWNED = 91'); document.body.appendChild(b); b.click();
      const a = document.createElement('a'); a.href = 'javascript:window.PWNED=92;void 0'; document.body.appendChild(a); a.click();
      const f = document.createElement('script'); f.src = '/__file/0123456789abcdef'; document.body.appendChild(f);
      const i = document.createElement('img'); i.setAttribute('onerror', 'window.PWNED = 93'); i.src = 'data:image/png;base64,AAAA'; document.body.appendChild(i);
    });
    await page.waitForTimeout(700);
    assert.deepEqual(page.hits, [], name + ': injected code ran despite the CSP');
    await page.context().close();
  }
});
