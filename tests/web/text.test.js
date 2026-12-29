'use strict';
/* Plain text and JSON: in which letters a file is written, the beginning of one that is too large, and the colours of JSON. The files are made here. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const app = require('../lib/app');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const utf16 = (s, be) => { const b = Buffer.from('\ufeff' + s, 'utf16le'); return be ? b.swap16() : b; };
async function show(name, buffer) {
  const page = await app.open(browser, 'index.html');
  await page.setInputFiles('#fileIn', { name, mimeType: 'application/octet-stream', buffer });
  await page.waitForFunction(() => { const v = document.querySelector('#vbody'); return v.firstElementChild && !v.querySelector('.loading'); }, null, { timeout: 60000 });
  return page;
}
const shown = page => page.evaluate(() => { const e = document.querySelector('pre.src'); return e && e.textContent; });

test('a file of more than 4 MB that is cut in the middle of a letter stays in its own letters', { timeout: 120000 }, async () => {
  const line = 'Ўзбекистон — кириллча матн\n';
  for (const [what, buffer] of [['UTF-8', Buffer.from('a' + line.repeat(110000))], ['UTF-8, one more', Buffer.from('ab' + line.repeat(110000))], ['UTF-16', utf16('😀'.repeat(1100000))]]) {
    assert.ok(buffer.length > 4 * 1024 * 1024);
    const page = await show('katta.txt', buffer), text = await shown(page);
    if (what === 'UTF-16') assert.match(text, /^(😀)+$/u, what); else { assert.ok(text.includes(line), what); assert.doesNotMatch(text, /Ð|Р…|СЃ|�/, what); }
    assert.ok(await page.locator('.note').count(), 'it is said that only the beginning is shown');
    assert.deepEqual(page.errors, []); await page.context().close();
  }
});

test('UTF-16 opens under any name, Windows-1251 as before, and what is no text does not become text', { timeout: 120000 }, async () => {
  const cp1251 = Buffer.from([...'Салом, дунё'].map(c => { const n = c.codePointAt(0); return n === 0x451 ? 0xB8 : n >= 0x410 ? n - 0x350 : n; }));
  for (const [name, buffer, want] of [['a.srt', utf16('Hello, салом\n'), 'Hello, салом\n'], ['b.nomalum', utf16('Hello, салом\n', true), 'Hello, салом\n'], ['c.txt', cp1251, 'Салом, дунё'],
    ['d.nomalum', Buffer.concat([Buffer.from([0xff, 0xfe]), Buffer.alloc(400)]), null], ['e.nomalum', Buffer.from([1, 2, 0, 4, 5, 0, 7, 8]), null]]) {
    const page = await show(name, buffer);
    assert.equal(await shown(page), want, name); assert.deepEqual(page.errors, []); await page.context().close();
  }
});

test('JSON: every kind of word has its colour, and nothing of the file becomes markup', { timeout: 60000 }, async () => {
  const page = await show('a.json', Buffer.from('{"k<b>":"v&\\"<i>","n":-1.5e3,"yes":true,"no":null,"list":[1,{}]}'));
  const got = await page.evaluate(() => {
    const src = document.querySelector('pre.src'), css = getComputedStyle(document.documentElement), name = {}, out = []; let last;
    for (const v of ['key', 'str', 'num', 'lit', 'punc']) { const e = document.createElement('i'); e.style.color = css.getPropertyValue('--c-' + v); document.body.append(e); name[getComputedStyle(e).color] = v; e.remove(); }
    const w = document.createTreeWalker(src, NodeFilter.SHOW_TEXT); let n; while ((n = w.nextNode())) { const t = n.nodeValue.replace(/\s/g, ''); if (!t) continue; const c = name[getComputedStyle(n.parentElement).color]; if (c === last) out[out.length - 1] += t; else out.push(c + ' ' + t); last = c; }
    return { out, tags: [...new Set([...src.querySelectorAll('*')].map(e => e.tagName))] };
  });
  assert.deepEqual(got.tags, ['SPAN']);
  assert.deepEqual(got.out, ['punc {', 'key "k<b>"', 'punc :', 'str "v&\\"<i>"', 'punc ,', 'key "n"', 'punc :', 'num -1.5e3', 'punc ,', 'key "yes"', 'punc :', 'lit true', 'punc ,', 'key "no"', 'punc :', 'lit null',
    'punc ,', 'key "list"', 'punc :[', 'num 1', 'punc ,{}]}']);
  assert.deepEqual(page.errors, []); await page.context().close();
});

test('JSON with hundreds of thousands of words: whole, but only its beginning in colours', { timeout: 120000 }, async () => {
  const data = Array.from({ length: 30000 }, (_, i) => ({ id: i, ok: true })), page = await show('katta.json', Buffer.from(JSON.stringify(data)));
  const got = await page.evaluate(() => { const s = document.querySelector('pre.src'); return { spans: s.querySelectorAll('span').length, same: JSON.stringify(JSON.parse(s.textContent)), rest: getComputedStyle(s.querySelector('span.src')).color === getComputedStyle(document.querySelector('#viewer')).color }; });
  assert.equal(got.same, JSON.stringify(data)); assert.equal(got.spans, 60001); assert.equal(got.rest, true);
  assert.deepEqual(page.errors, []); await page.context().close();
});
