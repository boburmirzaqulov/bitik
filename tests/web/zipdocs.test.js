'use strict';
/* Documents that are ZIPs (web/safe.js, part 3): a few KB can become gigabytes. A part that is larger than it says, or a document that says
   itself that it is too large, is refused before a library unpacks it; everything else opens as before.
   What is unpacked is counted where it is made: JSZip (three copies of it) and SheetJS make arrays of 16 KB or of the length they expect, the browser's
   inflate gives its pieces to a reader. */
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('crypto');
const app = require('../lib/app');
const { zip } = require('../lib/archives');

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
/* A small document of each kind. fill: goes into its main part, between two elements, as so many blanks or as it is; main: how that part is packed; more: other parts. */
const DOC = {
  docx: { part: 'word/document.xml', xml: () => X + `<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>salom</w:t></w:r></w:p>`, end: '</w:body></w:document>', rest: [{ name: '[Content_Types].xml', data: types([['/word/document.xml', 'wordprocessingml.document.main']]) }, { name: '_rels/.rels', data: rels('officeDocument', 'word/document.xml') }] },
  odt: { part: 'content.xml', xml: () => X + `<office:document-content xmlns:office="${O}office:1.0" xmlns:text="${O}text:1.0"><office:body><office:text><text:p>salom</text:p>`, end: '</office:text></office:body></office:document-content>', rest: [{ name: 'mimetype', data: 'application/vnd.oasis.opendocument.text' }] },
  vsdx: { part: 'visio/pages/page1.xml', xml: () => X + '<PageContents xmlns="http://schemas.microsoft.com/office/visio/2012/main"><Shapes><Shape><Text>salom</Text></Shape></Shapes>', end: '</PageContents>', rest: [{ name: '[Content_Types].xml', data: types([]) }] },
  xps: { part: 'Documents/1/Pages/1.fpage', xml: () => X + '<FixedPage xmlns="http://schemas.microsoft.com/xps/2005/06"><Glyphs UnicodeString="salom"/>', end: '</FixedPage>', rest: [{ name: '[Content_Types].xml', data: types([]) }] },
  xlsx: { part: 'xl/worksheets/sheet1.xml', xml: () => X + `<worksheet xmlns="${S}"><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>salom</t></is></c></row>`, end: '</sheetData></worksheet>', rest: [{ name: '[Content_Types].xml', data: types([['/xl/workbook.xml', 'spreadsheetml.sheet.main'], ['/xl/worksheets/sheet1.xml', 'spreadsheetml.worksheet']]) }, { name: '_rels/.rels', data: rels('officeDocument', 'xl/workbook.xml') }, { name: 'xl/workbook.xml', data: X + `<workbook xmlns="${S}" xmlns:r="${R}"><sheets><sheet name="A" sheetId="1" r:id="rId1"/></sheets></workbook>` }, { name: 'xl/_rels/workbook.xml.rels', data: rels('worksheet', 'worksheets/sheet1.xml') }] },
  ods: { part: 'content.xml', xml: () => X + `<office:document-content xmlns:office="${O}office:1.0" xmlns:text="${O}text:1.0" xmlns:table="${O}table:1.0"><office:body><office:spreadsheet><table:table table:name="A"><table:table-row><table:table-cell office:value-type="string"><text:p>salom</text:p></table:table-cell></table:table-row></table:table>`, end: '</office:spreadsheet></office:body></office:document-content>', rest: [{ name: 'mimetype', data: 'application/vnd.oasis.opendocument.spreadsheet' }, { name: 'styles.xml', data: X + `<office:document-styles xmlns:office="${O}office:1.0"/>` }, { name: 'META-INF/manifest.xml', data: X + `<manifest:manifest xmlns:manifest="${O}manifest:1.0"><manifest:file-entry manifest:full-path="/" manifest:media-type="application/vnd.oasis.opendocument.spreadsheet"/><manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml"/></manifest:manifest>` }] }
};
const make = (kind, { fill = 0, main = {}, more = [] } = {}) => { const d = DOC[kind]; return zip([...d.rest.map(e => ({ deflate: true, ...e })), { name: d.part, data: Buffer.concat([Buffer.from(d.xml()), Buffer.isBuffer(fill) ? fill : Buffer.alloc(fill, 32), Buffer.from(d.end)]), deflate: true, ...main }, ...more]); };

const idle = async page => { await page.waitForFunction(() => !document.querySelector('#vbody .loading'), null, { timeout: 60000 }); await page.waitForTimeout(100); };
const give = async (page, name, buffer) => { await page.evaluate(() => { window.__made = 0; window.__max = 0; }); await page.setInputFiles('#fileIn', { name, mimeType: 'application/octet-stream', buffer }); await page.waitForTimeout(80); await idle(page); };
const start = (seed = COUNT) => app.open(browser, 'index.html', { seed });
const made = page => page.evaluate(() => window.__made), quiet = page => assert.deepEqual(page.errors.filter(e => /^error/.test(e)), []);
const markup = n => Buffer.alloc(n, '<a x="1"/>');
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
  // slides may have more XML than a .docx: outlines of maps
  const entries = await page.evaluate(async a => { const z = await JSZip.loadAsync(new Uint8Array(a)), out = []; for (const f of Object.values(z.files)) if (!f.dir) out.push([f.name, await f.async('base64')]); return out; }, [...good]);
  await give(page, 'x.pptx', zip([...entries.map(([name, b]) => ({ name, data: Buffer.from(b, 'base64'), deflate: true })), { name: 'ppt/xarita.xml', data: markup(70 * MB), deflate: true }])); await page.waitForFunction(() => /slayd/.test(document.querySelector('#vMeta').textContent) || document.querySelector('.info-card')); assert.doesNotMatch(await app.text(page), BIG); await page.evaluate(() => window.bitikBack());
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
  // mammoth's older JSZip takes names as they are, and entries that ours does not: it is given what was looked at, and nothing else
  const twice = (lies, good, { count, main = lies, last } = {}) => {          // count: how many entries the directory says it has
    const d = DOC.docx, bad = { name: lies, data: Buffer.concat([Buffer.from(d.xml()), Buffer.alloc(150 * MB, 32), Buffer.from(d.end)]), deflate: true, said: 1000 }, b = zip([d.rest[0], { name: '_rels/.rels', data: rels('officeDocument', main) }, ...last ? [] : [bad], { name: good, data: d.xml().replace('salom', 'halol') + d.end }, ...last ? [bad] : []]);
    if (count) for (const at of [8, 10]) b.writeUInt16LE(count, b.length - 22 + at);
    return b;
  }, W = 'word/document.xml', A = 'a/../' + W;
  const junk = main => { const b = make('docx', { ...main, more: [{ name: 'junk', data: 'x' }] }), at = b.lastIndexOf('junk') - 46; assert.equal(b.readUInt32LE(at), 0x02014b50); b.writeUInt32LE(0x41ed0000, at + 38); return b; };          // the Unix mode of a folder, and no slash: our JSZip does not open that
  const lie = { fill: 150 * MB, main: { said: 1000 } }, bound = async what => { await page.waitForTimeout(400); const n = await made(page); assert.ok(n <= BOUND, `${what}: ${n / MB} MB were unpacked`); };
  for (const [what, buf] of [['a lie', make('docx', lie)], ['too large', make('docx', { main: { said: 401 * MB } })], ['two names, the lie counts', twice(A, W, { last: true })], ['what we cannot open', junk(lie)], ['no ZIP', Buffer.from('matn')],
    ['a name that would be too long in the new archive', make('docx', { more: [{ name: 'é'.repeat(30000), data: 'x' }] })]]) {
    await open(buf, 'bölmadi'); await bound(what); assert.match(await page.textContent('#doc'), /salom/, what);
  }
  assert.match(await toast(), /Bu faylni oçib bölmadi/);
  for (const [what, buf] of [['hidden', twice(W, A)], ['hidden by a dot', twice(W, './' + W)], ['hidden, the other order', twice(A, W)], ['hidden, 3 entries said', twice(W, A, { count: 3 })], ['hidden, 1 entry said', twice(W, A, { count: 1 })]]) {
    await open(make('docx'), 'oçildi'); await open(buf, 'oçildi'); await bound(what); assert.match(await page.textContent('#doc'), /halol/, what);
  }
  // one name twice, or written with a dot, is no reason
  const d = DOC.docx, whole = { name: d.part, data: d.xml().replace('salom', 'butun') + d.end };
  for (const list of [[whole, whole], [{ ...whole, name: './' + W }]]) { await open(make('docx'), 'oçildi'); await open(zip([...d.rest.slice(0, 1), { name: '_rels/.rels', data: rels('officeDocument', list[0].name) }, ...list]), 'oçildi'); assert.match(await page.textContent('#doc'), /butun/); }
  quiet(page); await page.context().close();
});

test('the archive that mammoth gets has the same parts, each packed as it was', { timeout: 60000 }, async () => {
  const page = await app.open(browser, 'editor.html'), open = async buffer => { await page.evaluate(() => { const t = document.querySelector('.toast'); if (t) t.textContent = ''; }); await page.setInputFiles('#fileIn', { name: 'x.docx', mimeType: 'application/octet-stream', buffer }); await page.waitForFunction(() => /oçildi|bölmadi/.test((document.querySelector('.toast') || {}).textContent), null, { timeout: 30000 }); };
  await open(make('docx'));
  await page.evaluate(() => { const was = mammoth.convertToHtml; mammoth.convertToHtml = function (o) { window.__got = o.arrayBuffer.slice(0); return was.apply(this, arguments); }; });
  const noise = Buffer.from(crypto.createHash('shake256', { outputLength: 3e5 }).update('rasm').digest('hex')), png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64');
  const a = '<w:p><w:r><w:drawing><wp:inline xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"><wp:docPr id="1" name="a"/><a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:blipFill><a:blip xmlns:r="' + R + '" r:embed="rId1"/></pic:blipFill></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>';
  const buf = make('docx', { fill: Buffer.from(a), more: [{ name: 'word/_rels/document.xml.rels', data: rels('image', 'media/1.png'), deflate: true }, { name: 'word/media/1.png', data: png }, { name: 'word/media/2.bin', data: noise, deflate: true }, { name: 'word/media/3.bin', data: noise }, { name: 'word/rasm şöğ.bin', data: 'x', deflate: true }, { name: 'word/bosh.bin', data: '' }, { name: 'word/papka/', data: '' }] });
  await open(buf); assert.match(await page.textContent('.toast'), /oçildi/); assert.equal(await page.locator('#doc img[src^="data:image/png"]').count(), 1, 'the picture');
  const [was, got, folders] = await page.evaluate(async bytes => { const list = async b => { const z = await JSZip.loadAsync(b), out = {}; for (const f of Object.values(z.files)) if (!f.dir) { const c = f._data.compressedContent; out[f.name] = [c ? f._data.compression.magic : '', c ? [...new Uint8Array(await crypto.subtle.digest('SHA-256', c))].join() : '', f._data.uncompressedSize]; } return out; }; return [await list(new Uint8Array(bytes)), await list(window.__got), Object.values((await JSZip.loadAsync(window.__got)).files).filter(f => f.dir).length]; }, [...buf]);
  assert.equal(Object.keys(was).length, 9); assert.deepEqual(got, was); assert.equal(folders, 0); quiet(page); await page.context().close();
});

test('a document that says itself that it is too large is refused, and one below the limit is not', { timeout: 240000 }, async () => {
  const page = await start(), refused = async (name, buf, most, what) => { await give(page, name, buf); assert.match(await app.text(page), BIG, what); assert.match(await app.text(page), /\d MB/, 'the size it unpacks to'); const n = await made(page); assert.ok(n <= most, `${what}: ${n / MB} MB were unpacked`); await page.evaluate(() => window.bitikBack()); };
  // where the length alone tells, nothing is unpacked
  for (const [kind, said] of [['docx', 401], ['odt', 401], ['vsdx', 401], ['xps', 401], ['ods', 101], ['xlsx', 401]]) await refused('x.' + kind, make(kind, { main: { said: said * MB } }), MB, kind + ' ' + said);
  for (const kind of ['docx', 'xlsx']) await refused('x.' + kind, make(kind, { more: [{ name: 'word/media/1.bmp', data: 'BM', deflate: true, said: 401 * MB }] }), MB, kind + ', pictures');
  await refused('x.xlsx', make('ods', { main: { said: 101 * MB } }), MB, 'a sheet of the other kind under this name');
  // XML over 64 MB is looked at first: it is the markup that costs
  for (const kind of ['docx', 'odt', 'vsdx', 'xps']) await refused('x.' + kind, make(kind, { fill: markup(66 * MB) }), 82 * MB, kind + ', markup');
  await refused('x.docx', make('docx', { more: Array.from({ length: 5 }, (_, i) => ({ name: `word/header${i}.xml`, data: markup(13 * MB), deflate: i > 0 })) }), 82 * MB, 'several parts of a .docx, which are all held');
  // a "picture" that is the document itself
  const d = DOC.docx; await refused('x.docx', zip([{ name: '[Content_Types].xml', data: types([['/word/a.png', 'wordprocessingml.document.main']]) }, { name: '_rels/.rels', data: rels('officeDocument', 'word/a.png') }, { name: 'word/a.png', data: Buffer.concat([Buffer.from('\ufeff \n' + d.xml()), Buffer.alloc(100 * MB, 32), Buffer.from(d.end)]), deflate: true }]), BOUND, 'a picture that is none');
  // as large as it may be: SheetJS and docx-preview open it, and pictures that nothing shows do not stand in the way
  for (const [kind, o] of [['xlsx', { fill: 70 * MB }], ['docx', { fill: 30 * MB }], ['docx', { more: [{ name: 'word/media/1.bmp', data: Buffer.alloc(100 * MB), deflate: true }] }]]) { await give(page, 'x.' + kind, make(kind, o)); assert.match(await app.text(page), /salom/, kind); await page.evaluate(() => window.bitikBack()); }
  quiet(page); await page.context().close();
});

test('what the viewer reads part by part is limited part by part, and what it does not read not at all', { timeout: 240000 }, async () => {
  const page = await start(), opens = async (kind, buf, what) => { await give(page, 'x.' + kind, buf); assert.match(await app.text(page), /salom/, what); const meta = await page.textContent('#vMeta'); await page.evaluate(() => window.bitikBack()); return meta; };
  for (const kind of ['xps', 'vsdx']) {
    const d = DOC[kind], pages = [1, 2, 3].map(i => ({ name: d.part.replace(/1(\.\w+)$/, i + '$1'), data: d.xml() + ' '.repeat(30 * MB) + d.end, deflate: true }));
    assert.match(await opens(kind, zip([...d.rest, ...pages]), kind + ', 3 pages of 30 MB'), /3 sahifa/);
  }
  await opens('odt', make('odt', { more: [1, 2, 3].map(i => ({ name: `Object ${i}/content.xml`, data: markup(30 * MB), deflate: true })) }), 'objects in an .odt, which are not shown');
  // pictures inside the XML as text: long, and cheap
  const picture = Buffer.from('<!--' + 'iVBORw0KGgoAAAANSUhEUgAA'.repeat(3e6) + '-->'); assert.ok(picture.length > 68 * MB);
  for (const kind of ['docx', 'odt']) await opens(kind, make(kind, { fill: picture }), kind + ', a picture as text');
  await opens('docx', make('docx', { fill: Buffer.from('<w:p><w:r><w:pict><w:binData w:name="wordml://1.png">' + ('iVBORw0KGgoAAAANSUhEUgAA'.repeat(3) + '\r\n').repeat(1e6) + '</w:binData></w:pict></w:r></w:p>') }), 'a picture as Word writes it, in lines');
  await opens('odt', zip([...DOC.odt.rest, { name: 'content.xml', data: '\ufeff' + DOC.odt.xml() + DOC.odt.end, deflate: true }]), 'a byte order mark');
  // but long text is drawn, whatever its length
  const refused = async (name, buf, size, what) => { await give(page, name, buf); const t = await app.text(page); assert.match(t, BIG, what); assert.match(t, size, what); await page.evaluate(() => window.bitikBack()); };
  for (const t of ['matn '.repeat(840), 'matn-'.repeat(840), '<![CDATA[' + 'matn '.repeat(840) + ']]>']) await refused('x.docx', make('docx', { fill: Buffer.alloc(70 * MB, '<w:p><w:r><w:t>' + t + '</w:t></w:r></w:p>') }), /70 MB/, 'long paragraphs, ' + t.slice(0, 12));
  // the text of all pages is held: the size that is told is that of all of them
  const v = DOC.vsdx; await refused('x.vsdx', zip([...v.rest, ...[1, 2, 3].map(i => ({ name: `visio/pages/page${i}.xml`, data: v.xml() + '<Text>' + 'matn '.repeat(8 * MB) + '</Text>' + v.end, deflate: true }))]), /120 MB/, 'the text of three pages');
  // a picture longer than it says is a fault of the document, not of an archive
  await give(page, 'x.odt', make('odt', { fill: Buffer.from(`<text:p><draw:frame xmlns:draw="${O}drawing:1.0" xmlns:xlink="http://www.w3.org/1999/xlink"><draw:image xlink:href="Pictures/a.png"/></draw:frame></text:p>`), more: [{ name: 'Pictures/a.png', data: Buffer.alloc(9000, 'png'), deflate: true, said: 1000 }] }));
  assert.match(await app.text(page), BROKEN); assert.doesNotMatch(await app.text(page), /Arxiv buzilgan/); assert.deepEqual(await page.evaluate(() => BitikErr.entries().map(e => e.m)).then(m => m.slice(-1)), ['zip damaged']); await page.evaluate(() => window.bitikBack());
  quiet(page); await page.context().close();
});

test('XML over the limit: what is drawn counts in full, and what is not does not stand in the way', { timeout: 240000 }, async () => {
  // 7 MB in one value: the browser's XML reader refuses 10
  const page = await start(), picture = 'iVBORw0KGgoAAAANSUhEUgAA'.repeat(3e5), ten = x => Buffer.from(x.repeat(10)), words = 'matn '.repeat(840), p = x => '<w:p><w:r>' + x + '</w:r></w:p>', P = 'xmlns:pkg="urn:x"';
  const says = async (kind, buf) => { await give(page, 'x.' + kind, buf); const t = await app.text(page); await page.evaluate(() => window.bitikBack()); return t; };
  const item = rel => make('docx', { more: [{ name: 'word/_rels/document.xml.rels', data: rel }, { name: 'customXml/item1.xml', data: `<d xmlns="urn:x">${`<f>${picture}</f>`.repeat(10)}</d>`, deflate: true }] });
  const own = rels('customXml', '../customXml/item1.xml');
  for (const [what, kind, buf] of [
    ['a ">" in a value', 'docx', make('docx', { fill: ten(p(`<w:pict title="a > b" data="${picture}"/>`)) })],
    ["a '>' in a value, and the other quote", 'xps', make('xps', { fill: ten(`<Path Name='a">b' Data="${picture}"/>`) })],
    ['a comment with a tag in it', 'odt', make('odt', { fill: ten(`<!-- <a> it's ${picture} -->`) })],
    ['the data of a field', 'docx', make('docx', { fill: ten(p(`<w:fldChar w:fldCharType="begin"><w:fldData xml:space="preserve">${picture}</w:fldData></w:fldChar>`)) })],
    ['data of another program', 'docx', item(own)],
  ]) assert.match(await says(kind, buf), /salom/, what);
  const header = Buffer.from(rels('header', '../customXml/item1.xml')), at = header.indexOf('Xml/item1'), over = Buffer.concat([header.subarray(0, at), Buffer.from([0xc1, 0x98]), header.subarray(at + 1)]);
  const many = x => make('docx', { fill: Buffer.alloc(70 * MB, p(x)) });
  for (const [what, buf] of [
    ['CDATA that begins like the end of a tag', many(`<w:t><![CDATA[><${words}]]></w:t>`)],
    ['CDATA with a quote and an end of a comment', many(`<w:t><![CDATA[">--><${words}]]></w:t>`)],
    ['an empty element for binary data', many(`<w:t><w:binData/>${words}</w:t>`)],
    ['a comment that seems to end at once', many(`<w:t><!--><a b=" -->${words}</w:t>`)],
    ['a <?...?> with an end of a tag in it', many(`<w:t><?a ><b c="?>${words}</w:t>`)],
    // a library goes where a relationship leads, whatever the folder is called
    ['the part of another program as a header', item(rels('header', '../customXml/item1.xml'))],
    ['the same, written otherwise', item(rels('header', '../custom&#10;Xml/item1.xml'))],
    // the bytes C1 98 are an "X" for JSZip and for no one else
    ['the same, in bytes that are no UTF-8', item(over)], ['the same, in UTF-16', item(Buffer.from('\ufeff' + rels('header', '../customXml/item1.xml'), 'utf16le'))], ['the same, in UTF-16 without a byte order mark', item(Buffer.from(rels('header', '../customXml/item1.xml'), 'utf16le'))],
    ['the same, after a byte order mark and with detours', item('\ufeff' + rels('header', 'x/../../customXml/./item1.xml'))],
    // the library drops everything up to the last ?> of the line, and with it the beginning of this comment
    ['a second <?...?> in a comment that is none', zip([...DOC.docx.rest, { name: 'word/document.xml', data: Buffer.concat([Buffer.from(X + '<!--<?x ?>' + DOC.docx.xml().slice(X.length)), Buffer.alloc(70 * MB, 32), Buffer.from('<!-- -->' + DOC.docx.end)]), deflate: true }])],
    ['a first <?...?> with an end of a tag in it', zip([...DOC.docx.rest, { name: 'word/document.xml', data: Buffer.concat([Buffer.from('<?a ><b c="?>' + DOC.docx.xml().slice(X.length).replaceAll('"', "'")), Buffer.alloc(70 * MB, 32), Buffer.from(DOC.docx.end)]), deflate: true }])],
    ['the same, of two types', item(own.replace(' Type=', ` ${P} pkg:Type="${R}/header" Type=`))],
  ]) assert.match(await says('docx', buf), BIG, what);
  // what does not count is still measured, wherever a relationship leads
  const d = DOC.docx, lie = { name: 'customXml/item1.xml', data: Buffer.concat([Buffer.from(d.xml()), Buffer.alloc(150 * MB, 32), Buffer.from(d.end)]), deflate: true, said: 1000 };
  assert.match(await says('docx', make('docx', { more: [{ name: 'word/_rels/document.xml.rels', data: own }, lie, { name: 'customXml/item2.xml', data: Buffer.alloc(65 * MB, 32), deflate: true }] })), BROKEN); assert.ok(await made(page) <= 65 * MB + BOUND, await made(page) / MB + ' MB');
  quiet(page); await page.context().close();
});

test('a document with a short or a broken part is left to its library, which does without it', { timeout: 120000 }, async () => {
  const data = Buffer.from(crypto.createHash('shake256', { outputLength: 3e5 }).update('eski').digest('hex')), broken = () => { const c = require('zlib').deflateRawSync(data, { level: 0 }); c[2 * (c.readUInt16LE(1) + 5) + 3] ^= 0xff; return c; };          // the third block denies its own length
  for (const seed of [COUNT, OLD]) {
    const page = await start(seed);
    for (const [what, e] of [['short', { said: data.length + 5 }], ['broken', { spoil: broken }], ['stored, of another length', { deflate: false, said: 5 }]]) {
      await give(page, 'x.docx', make('docx', { more: [{ name: 'word/media/eski.bin', data, deflate: true, ...e }] })); assert.match(await app.text(page), /salom/, what); await page.evaluate(() => window.bitikBack());
    }
    quiet(page); await page.context().close();
  }
});

test('sheets: a length that only follows the part does not let SheetJS take whatever comes', { timeout: 240000 }, async () => {
  const page = await start(), most = () => page.evaluate(() => window.__max);
  for (const kind of ['xlsx', 'ods']) {
    await give(page, 'x.' + kind, make(kind, { fill: 3 * MB, main: { stream: true } })); assert.match(await app.text(page), /salom/, kind + ', as Google writes it'); await page.evaluate(() => window.bitikBack());
    await give(page, 'x.' + kind, make(kind, { fill: 150 * MB, main: { stream: true, said: 1000 } })); const n = await most(); assert.ok(n < 20 * MB, `${kind}: an array of ${n / MB} MB`); await page.evaluate(() => window.bitikBack());
    await give(page, 'x.' + kind, make(kind, { fill: 150 * MB, main: { stream: true, said: 0 } })); assert.ok(await most() < 20 * MB, kind + ', no length at all'); assert.match(await app.text(page), BROKEN, kind); await page.evaluate(() => window.bitikBack());
  }
  // a ZIP64 field that is cut off is none for SheetJS; what is packed after it reads as a length, 161 MB, and is two empty blocks, a byte and another empty block
  await give(page, 'x.xlsx', make('xlsx', { fill: 150 * MB, main: { stream: true, said: 1000, ownExtra: Buffer.from([1, 0, 0, 0]), spoil: b => Buffer.concat([Buffer.from('0208a00900000000ffff', 'hex'), b]) } })); assert.ok(await most() < 20 * MB, 'a cut field: an array of ' + await most() / MB + ' MB'); await page.evaluate(() => window.bitikBack());
  // an empty part has no length either, and is right, however its writer packs nothing: zlib, Go, a flush before the end, an empty block of fixed codes first, not a byte
  for (const packed of ['0300', '010000ffff', '000000ffff0300', '020c00', '']) {
    await give(page, 'x.xlsx', make('xlsx', { more: [{ name: 'xl/bosh.bin', data: '', deflate: true, stream: true, spoil: () => Buffer.from(packed, 'hex') }] })); assert.match(await app.text(page), /salom/, packed); await page.evaluate(() => window.bitikBack());
  }
  // two ZIP64 fields in front of a part: SheetJS goes by the last one, which has no length
  const field = n => { const b = Buffer.alloc(20); b.writeUInt16LE(1, 0); b.writeUInt16LE(16, 2); b.writeUInt32LE(n, 4); return b; };
  for (const kind of ['xlsx', 'ods']) { await give(page, 'x.' + kind, make(kind, { fill: 150 * MB, main: { stream: true, said: 1000, ownExtra: Buffer.concat([field(1000), field(0)]) } })); const n = await most(); assert.ok(n < 20 * MB, `${kind}, two fields: an array of ${n / MB} MB`); await page.evaluate(() => window.bitikBack()); }
  quiet(page); await page.context().close();
});

test('sheets: a length is never written into another part', { timeout: 60000 }, async () => {
  const page = await start(), run = b => page.evaluate(a => { const u8 = new Uint8Array(a), was = u8.slice(); let said = ''; try { BitikSafe.checkSheet(u8); } catch (e) { said = e.message; } return [said, u8.reduce((n, x, i) => n + (x !== was[i]), 0)]; }, [...b]);
  // the first part holds what looks like the header of one without a length; the directory says that the second begins there, or where the first does
  const fake = zip([{ name: 'b.xml', data: 'matn '.repeat(20), deflate: true, stream: true }]).subarray(0, 60), good = zip([{ name: 'a.xml', data: Buffer.concat([Buffer.alloc(40, 65), fake, Buffer.alloc(40, 65)]) }, { name: 'b.xml', data: 'matn '.repeat(20), deflate: true, stream: true }]);
  const from = good.readUInt32LE(good.length - 6), second = from + 46 + 5, aim = at => { const b = Buffer.from(good); b.writeUInt32LE(at, second + 42); return b; };
  assert.deepEqual(await run(good), ['', 1], 'a healthy one: its length, 100, is written in');
  assert.deepEqual(await run(aim(30 + 5 + 40)), ['zip damaged', 0], 'into the data of the first');
  const front = Buffer.alloc(200); front.write('PK'); front.writeUInt16LE(8, 10 + 8); const far = zip([{ name: 'a.xml', data: 'matn' }, { name: 'b.xml', data: 'matn '.repeat(20), deflate: true, stream: true }], { before: front }), list = far.readUInt32LE(far.length - 6) + (far.readUInt32LE(far.readUInt32LE(far.length - 6)) === 0x02014b50 ? 0 : 200);
  far.writeUInt32LE(list, far.length - 6); far.writeUInt32LE(200, list + 42); far.writeUInt32LE(10, list + 46 + 5 + 42); assert.deepEqual(await run(far), ['zip damaged', 0], 'where nothing is, and no header either');
  const both = zip([{ name: 'a.xml', data: 'matn '.repeat(20), deflate: true, stream: true }, { name: 'b.xml', data: 'matn', deflate: true, stream: true }]), dir = both.readUInt32LE(both.length - 6); both.writeUInt32LE(0, dir + 46 + 5 + 42);
  assert.deepEqual(await run(both), ['zip damaged', 0], 'two with one header'); await page.context().close();
});

test('Back while a document is looked through ends it', { timeout: 120000 }, async () => {
  const page = await start(OLD), data = Buffer.from(crypto.createHash('shake256', { outputLength: 20 * MB }).update('docx').digest('hex'));
  await page.setInputFiles('#fileIn', { name: 'x.docx', mimeType: 'application/octet-stream', buffer: make('docx', { more: [{ name: 'word/media/1.bmp', data, deflate: true }] }) });
  await page.waitForFunction(() => window.__made > 1048576, null, { polling: 5 }); await page.evaluate(() => { window.bitikBack(); }); await page.waitForTimeout(100);
  const at = await made(page); assert.ok(at < data.length, 'it was over before Back'); await page.waitForTimeout(700); assert.equal(await made(page), at, 'it went on after Back'); assert.equal(await page.locator('#viewer').isHidden(), true); quiet(page); await page.context().close();
});
