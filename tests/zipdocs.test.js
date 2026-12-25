'use strict';
/* Documents that are ZIPs (web/safe.js, part 3): a few KB can become gigabytes. A part that is larger than it says, or a document that says
   itself that it is too large, is refused before a library unpacks it; everything else opens as before.
   What is unpacked is counted where it is made: JSZip (three copies of it) and SheetJS make arrays of 16 KB or of the length they expect, the browser's
   inflate gives its pieces to a reader. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('crypto');
const app = require('./lib/app');
const { zip } = require('./lib/archives');

let browser;
before(async () => { app.requireBuild(); browser = await app.launch(); });
after(async () => { await browser.close(); });

const MB = 2 ** 20, BROKEN = /Bu faylni oçişda xato böldi/, BIG = /Fayl juda katta/;
const COUNT = `window.__made = 0; window.__max = 0; window.Uint8Array = new Proxy(window.Uint8Array, { construct(T, a) { if (a[0] === 16384) window.__made += 16384; if (typeof a[0] === 'number') window.__max = Math.max(window.__max, a[0]); return Reflect.construct(T, a); } });
  { const R = ReadableStreamDefaultReader.prototype, read = R.read; R.read = async function () { if (window.__slow) await new Promise(ok => setTimeout(ok, window.__slow)); const r = await read.call(this); if (r.value) window.__made += r.value.length; return r; }; }`;
const OLD = COUNT + 'delete window.DecompressionStream;', SLOW = COUNT + 'window.__slow = 3;';

const X = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>', R = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships', S = 'http://schemas.openxmlformats.org/spreadsheetml/2006/main', O = 'urn:oasis:names:tc:opendocument:xmlns:', TYPE = 'application/vnd.openxmlformats-officedocument.';
const types = list => X + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>' + list.map(([p, t]) => `<Override PartName="${p}" ContentType="${TYPE}${t}+xml"/>`).join('') + '</Types>';
const rels = (type, target) => X + `<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="${R}/${type}" Target="${target}"/></Relationships>`;
/* A small document of each kind. fill: goes into its main part, between two elements; main: how that part is packed; more: other parts. */
const DOC = {
  docx: { part: 'word/document.xml', xml: () => X + `<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>salom</w:t></w:r></w:p>`, end: '</w:body></w:document>', rest: [{ name: '[Content_Types].xml', data: types([['/word/document.xml', 'wordprocessingml.document.main']]) }, { name: '_rels/.rels', data: rels('officeDocument', 'word/document.xml') }] },
  odt: { part: 'content.xml', xml: () => X + `<office:document-content xmlns:office="${O}office:1.0" xmlns:text="${O}text:1.0"><office:body><office:text><text:p>salom</text:p>`, end: '</office:text></office:body></office:document-content>', rest: [{ name: 'mimetype', data: 'application/vnd.oasis.opendocument.text' }] },
  vsdx: { part: 'visio/pages/page1.xml', xml: () => X + '<PageContents xmlns="http://schemas.microsoft.com/office/visio/2012/main"><Shapes><Shape><Text>salom</Text></Shape></Shapes>', end: '</PageContents>', rest: [{ name: '[Content_Types].xml', data: types([]) }] },
  xps: { part: 'Documents/1/Pages/1.fpage', xml: () => X + '<FixedPage xmlns="http://schemas.microsoft.com/xps/2005/06"><Glyphs UnicodeString="salom"/>', end: '</FixedPage>', rest: [{ name: '[Content_Types].xml', data: types([]) }] },
  xlsx: { part: 'xl/worksheets/sheet1.xml', xml: () => X + `<worksheet xmlns="${S}"><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>salom</t></is></c></row>`, end: '</sheetData></worksheet>', rest: [{ name: '[Content_Types].xml', data: types([['/xl/workbook.xml', 'spreadsheetml.sheet.main'], ['/xl/worksheets/sheet1.xml', 'spreadsheetml.worksheet']]) }, { name: '_rels/.rels', data: rels('officeDocument', 'xl/workbook.xml') }, { name: 'xl/workbook.xml', data: X + `<workbook xmlns="${S}" xmlns:r="${R}"><sheets><sheet name="A" sheetId="1" r:id="rId1"/></sheets></workbook>` }, { name: 'xl/_rels/workbook.xml.rels', data: rels('worksheet', 'worksheets/sheet1.xml') }] },
  ods: { part: 'content.xml', xml: () => X + `<office:document-content xmlns:office="${O}office:1.0" xmlns:text="${O}text:1.0" xmlns:table="${O}table:1.0"><office:body><office:spreadsheet><table:table table:name="A"><table:table-row><table:table-cell office:value-type="string"><text:p>salom</text:p></table:table-cell></table:table-row></table:table>`, end: '</office:spreadsheet></office:body></office:document-content>', rest: [{ name: 'mimetype', data: 'application/vnd.oasis.opendocument.spreadsheet' }, { name: 'styles.xml', data: X + `<office:document-styles xmlns:office="${O}office:1.0"/>` }, { name: 'META-INF/manifest.xml', data: X + `<manifest:manifest xmlns:manifest="${O}manifest:1.0"><manifest:file-entry manifest:full-path="/" manifest:media-type="application/vnd.oasis.opendocument.spreadsheet"/><manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml"/></manifest:manifest>` }] }
};
const make = (kind, { fill = 0, main = {}, more = [] } = {}) => { const d = DOC[kind]; return zip([...d.rest.map(e => ({ deflate: true, ...e })), { name: d.part, data: Buffer.concat([Buffer.from(d.xml()), Buffer.alloc(fill, 32), Buffer.from(d.end)]), deflate: true, ...main }, ...more]); };

const idle = async page => { await page.waitForFunction(() => !document.querySelector('#vbody .loading'), null, { timeout: 60000 }); await page.waitForTimeout(100); };
const give = async (page, name, buffer) => { await page.evaluate(() => { window.__made = 0; window.__max = 0; }); await page.setInputFiles('#fileIn', { name, mimeType: 'application/octet-stream', buffer }); await page.waitForTimeout(80); await idle(page); };
const start = (seed = COUNT) => app.open(browser, 'index.html', { seed });
const made = page => page.evaluate(() => window.__made), quiet = page => assert.deepEqual(page.errors.filter(e => /^error/.test(e)), []);
/* one piece of the ZIP is 16 MB at most, and what the small parts come to */
const BOUND = 17 * MB;

test('a part that is larger than it says is refused before a library has it', { timeout: 240000 }, async () => {
  const lie = { fill: 150 * MB, main: { said: 1000 } };
  for (const [what, seed] of [['the inflate of the browser', COUNT], ['an old WebView', OLD], ['a slow reader', SLOW]]) {
    const page = await start(seed);
    for (const kind of what === 'an old WebView' ? ['docx', 'odt', 'vsdx', 'xps'] : ['docx', 'odt']) {
      await give(page, 'x.' + kind, make(kind, lie)); await page.waitForTimeout(400); const n = await made(page);
      assert.match(await app.text(page), BROKEN, kind); assert.ok(n > 1000, 'the counter saw nothing'); assert.ok(n <= BOUND, `${kind}, ${what}: ${n / MB} MB were unpacked`);
      await page.evaluate(() => window.bitikBack());
    }
    quiet(page); await page.context().close();
  }
});

test('.pptx, whose library has a JSZip of its own: the same, also for a picture', { timeout: 120000 }, async () => {
  const fs = require('fs'), page = await start(), good = fs.readFileSync(app.sample('taqdimot.pptx'));
  await give(page, 'x.pptx', good); await page.waitForFunction(() => /slayd/.test(document.querySelector('#vMeta').textContent)); await page.evaluate(() => window.bitikBack());
  for (const name of ['ppt/presentation.xml', 'ppt/media/image1.png']) {
    await give(page, 'x.pptx', zip([{ name: '[Content_Types].xml', data: types([['/ppt/presentation.xml', 'presentationml.presentation.main']]) }, { name: 'ppt/presentation.xml', data: '<a/>' }, { name, data: Buffer.alloc(150 * MB), deflate: true, said: 1000 }]));
    await page.waitForTimeout(1500); const n = await made(page); assert.ok(n <= BOUND, `${name}: ${n / MB} MB were unpacked`); assert.match(await app.text(page), BROKEN, name); await page.evaluate(() => window.bitikBack());
  }
  await page.context().close();
});

test('the editor refuses such a .docx too, and keeps what is open', { timeout: 120000 }, async () => {
  const page = await app.open(browser, 'editor.html', { seed: COUNT }), toast = () => page.evaluate(() => (document.querySelector('.toast') || {}).textContent || '');
  const open = async (buffer, end) => { await page.evaluate(() => { window.__made = 0; }); await page.setInputFiles('#fileIn', { name: 'x.docx', mimeType: 'application/octet-stream', buffer }); await page.waitForFunction(s => new RegExp(s).test((document.querySelector('.toast') || {}).textContent), end, { timeout: 60000 }); };
  await open(make('docx'), 'oçildi'); assert.match(await page.textContent('#doc'), /salom/);
  for (const [what, o] of [['a lie', { fill: 150 * MB, main: { said: 1000 } }], ['too large', { main: { said: 65 * MB } }]]) {
    await open(make('docx', o), 'bölmadi'); await page.waitForTimeout(400); const n = await made(page); assert.ok(n <= BOUND, `${what}: ${n / MB} MB were unpacked`); assert.match(await page.textContent('#doc'), /salom/, what);
  }
  assert.match(await toast(), /Bu faylni oçib bölmadi/); quiet(page); await page.context().close();
});

test('a document that says itself that it is too large is refused at once, and one below the limit is not', { timeout: 240000 }, async () => {
  const page = await start(), media = said => ({ more: [{ name: 'word/media/1.bmp', data: 'BM', deflate: true, said }] });
  for (const [kind, o] of [['docx', { main: { said: 65 * MB } }], ['odt', { main: { said: 65 * MB } }], ['vsdx', { main: { said: 65 * MB } }], ['ods', { main: { said: 101 * MB } }], ['xlsx', { main: { said: 401 * MB } }], ['docx', media(401 * MB)], ['xlsx', media(401 * MB)],
    ['docx', { more: Array.from({ length: 5 }, (_, i) => ({ name: `word/header${i}.xml`, data: '<a/>', said: 13 * MB })) }]]) {
    await give(page, 'x.' + kind, make(kind, o)); assert.match(await app.text(page), BIG, kind + JSON.stringify(o).slice(0, 60)); assert.ok(await made(page) < MB, kind); assert.match(await app.text(page), /\d MB/, 'the size it unpacks to'); await page.evaluate(() => window.bitikBack());
  }
  // a sheet of the other kind under this name; and a "picture" that is the document itself
  await give(page, 'x.xlsx', make('ods', { main: { said: 101 * MB } })); assert.match(await app.text(page), BIG); await page.evaluate(() => window.bitikBack());
  const d = DOC.docx, sly = zip([{ name: '[Content_Types].xml', data: types([['/word/a.png', 'wordprocessingml.document.main']]) }, { name: '_rels/.rels', data: rels('officeDocument', 'word/a.png') }, { name: 'word/a.png', data: Buffer.concat([Buffer.from('\ufeff \n' + d.xml()), Buffer.alloc(100 * MB, 32), Buffer.from(d.end)]), deflate: true }]);
  await give(page, 'x.docx', sly); assert.match(await app.text(page), BIG); assert.ok(await made(page) <= BOUND); await page.evaluate(() => window.bitikBack());
  // as large as it may be: SheetJS and docx-preview open it, and pictures that nothing shows do not stand in the way
  for (const [kind, o] of [['xlsx', { fill: 70 * MB }], ['docx', { fill: 30 * MB }], ['docx', { more: [{ name: 'word/media/1.bmp', data: Buffer.alloc(100 * MB), deflate: true }] }]]) { await give(page, 'x.' + kind, make(kind, o)); assert.match(await app.text(page), /salom/, kind); await page.evaluate(() => window.bitikBack()); }
  quiet(page); await page.context().close();
});

test('sheets: a length that only follows the part does not let SheetJS take whatever comes', { timeout: 240000 }, async () => {
  const page = await start(), most = () => page.evaluate(() => window.__max);
  for (const kind of ['xlsx', 'ods']) {
    await give(page, 'x.' + kind, make(kind, { fill: 3 * MB, main: { stream: true } })); assert.match(await app.text(page), /salom/, kind + ', as Google writes it'); await page.evaluate(() => window.bitikBack());
    await give(page, 'x.' + kind, make(kind, { fill: 150 * MB, main: { stream: true, said: 1000 } })); const n = await most(); assert.ok(n < 20 * MB, `${kind}: an array of ${n / MB} MB`); await page.evaluate(() => window.bitikBack());
    await give(page, 'x.' + kind, make(kind, { fill: 150 * MB, main: { stream: true, said: 0 } })); assert.ok(await most() < 20 * MB, kind + ', no length at all'); assert.match(await app.text(page), BROKEN, kind); await page.evaluate(() => window.bitikBack());
  }
  // an empty part has no length either, and is right
  await give(page, 'x.xlsx', make('xlsx', { more: [{ name: 'xl/bosh.bin', data: '', deflate: true, stream: true }] })); assert.match(await app.text(page), /salom/);
  quiet(page); await page.context().close();
});

test('Back while a document is looked through ends it', { timeout: 120000 }, async () => {
  const page = await start(OLD), data = Buffer.from(crypto.createHash('shake256', { outputLength: 20 * MB }).update('docx').digest('hex'));
  await page.setInputFiles('#fileIn', { name: 'x.docx', mimeType: 'application/octet-stream', buffer: make('docx', { more: [{ name: 'word/media/1.bmp', data, deflate: true }] }) });
  await page.waitForFunction(() => window.__made > 1048576, null, { polling: 5 }); await page.evaluate(() => { window.bitikBack(); }); await page.waitForTimeout(100);
  const at = await made(page); assert.ok(at < data.length, 'it was over before Back'); await page.waitForTimeout(700); assert.equal(await made(page), at, 'it went on after Back'); assert.equal(await page.locator('#home').isVisible(), true); quiet(page); await page.context().close();
});
