/* Bitik link & markup guard.
   Documents are untrusted: a .docx/.pptx/Word-HTML file can carry javascript: links, inline event
   handlers, SVG tricks or links back into the app itself. This file is loaded first on every page and
   1) cleans every element that is added to the page (whatever library rendered it),
   2) checks every link tap: the app's own links work; links inside a document may only scroll (#...)
      or go to http(s)/mailto/tel through the native side, which asks the user before leaving the app.
   3) looks at a document that is a ZIP (docx, pptx, odt, xlsx...) before a library unpacks it into memory.
   The page's Content-Security-Policy is the outer wall; this is the inner one.
   Keep this file plain ASCII. */
(function(){
'use strict';
/* DOM access through saved prototype methods: a <form> with a control named "attributes", "matches" or
   "nodeType", or an <img name="createElement">, shadows those properties on the element / document. */
const getter = (proto, k) => Object.getOwnPropertyDescriptor(proto, k).get;
const EP = Element.prototype, NP = Node.prototype;
const typeOf = getter(NP, 'nodeType'), connected = getter(NP, 'isConnected'), attrsOf = getter(EP, 'attributes'), nameOf = getter(EP, 'localName');
const getA = EP.getAttribute, hasA = EP.hasAttribute, setA = EP.setAttribute, remA = EP.removeAttribute;
const matches = EP.matches, closest = EP.closest, removeEl = EP.remove, contains = NP.contains;
const qsaEl = EP.querySelectorAll, qsaFrag = DocumentFragment.prototype.querySelectorAll;
const qsa = (root, sel) => (typeOf.call(root) === 11 ? qsaFrag : qsaEl).call(root, sel);
const createEl = Document.prototype.createElement;
const HEAD = document.head;
const CONTENT = '#vbody,#doc';               // where the viewer and the editor put document content

// invisible characters a browser ignores inside a URL ("java<TAB>script:"), given as code points
const IGNORED = [[0x00, 0x20], [0x7f, 0x9f], [0xad, 0xad], [0x200b, 0x200f], [0x2028, 0x2029], [0xfeff, 0xfeff]];
const CTRL = new RegExp('[' + IGNORED.map(([a, b]) => String.fromCharCode(a) + '-' + String.fromCharCode(b)).join('') + ']', 'g');
const squash = v => String(v == null ? '' : v).replace(CTRL, '');
const EXT = /^(https?|mailto|tel):$/;

/* 'hash' (scrolls inside the page) | 'self' (the app's own pages) | 'ext' | 'bad' */
function classify(raw){
  const v = squash(raw);
  if (v[0] === '#') return 'hash';
  let u; try { u = new URL(v, location.href); } catch { return 'bad'; }
  if (u.origin === location.origin && /^https?:$/.test(u.protocol)) return 'self';
  return EXT.test(u.protocol) ? 'ext' : 'bad';
}
const URLISH = /^(href|xlink:href|src|srcset|action|formaction|data|poster|background|lowsrc|dynsrc|ping|codebase|cite|longdesc|usemap|manifest|xml:base|to|from|values|by)$/;
const BADVAL = /^(javascript|vbscript|livescript|mocha):|^data:(text\/html|application\/(x-)?(javascript|ecmascript|xhtml)|image\/svg)/i;
// elements whose name="" becomes a property of document or of their form
const NAMED = /^(img|form|embed|object|iframe|input|select|textarea|button|fieldset|output)$/;
// only sandbox="" iframes (no scripts, no navigation) may stay; the app uses one to show .html files
const DROP = 'iframe:not([sandbox=""]),frame,frameset,object,embed,applet,base,meta,portal';
// <script> and <form> are only stripped from markup that is still detached (imports, paste). In the live page
// the app's own scripts and its password form sit in <body>; foreign scripts cannot run there anyway:
// innerHTML never executes scripts and the CSP allows nothing but the app's files and its hashed inline script.
const DROP_DETACHED = DROP + ',script,form';

function cleanEl(el){
  try {
    if (typeOf.call(el) !== 1) return;
    const ln = nameOf.call(el);
    for (const a of [...attrsOf.call(el)]) {
      const n = a.name.toLowerCase();
      if (n.startsWith('on')) { remA.call(el, a.name); continue; }
      if (n === 'name' && NAMED.test(ln)) { remA.call(el, a.name); continue; }
      if (n === 'srcdoc' && !(ln === 'iframe' && getA.call(el, 'sandbox') === '')) { remA.call(el, a.name); continue; }
      if (URLISH.test(n) || n.endsWith(':href')) {
        if (BADVAL.test(squash(a.value))) { remA.call(el, a.name); continue; }
        if ((n === 'href' || n.endsWith(':href')) && (ln === 'a' || ln === 'area') && classify(a.value) === 'bad') remA.call(el, a.name);
      }
    }
    if (ln === 'iframe' && getA.call(el, 'sandbox') !== '') { removeEl.call(el); return; }
    // SVG <animate>/<set> can rewrite href into javascript: after cleaning
    if ((ln === 'animate' || ln === 'set') && /href/i.test(getA.call(el, 'attributeName') || '')) { removeEl.call(el); return; }
    if (ln === 'a' || ln === 'area') { remA.call(el, 'target'); remA.call(el, 'ping'); if (hasA.call(el, 'href')) setA.call(el, 'rel', 'noopener noreferrer'); }
  } catch (err) {
    try { removeEl.call(el); } catch {}       // anything that cannot be inspected does not stay
  }
}
function clean(root){
  if (!root) return root;
  const t = typeOf.call(root);
  if (t !== 1 && t !== 11) return root;
  const drop = connected.call(root) ? DROP : DROP_DETACHED;
  if (t === 1 && matches.call(root, drop)) { removeEl.call(root); return root; }
  qsa(root, drop).forEach(e => removeEl.call(e));
  if (t === 1) cleanEl(root);
  qsa(root, '*').forEach(cleanEl);
  return root;
}
/* string in, safe HTML string out (used by the editor for imports and paste) */
function cleanHtml(html){ const t = createEl.call(document, 'template'); t.innerHTML = html; clean(t.content); return t.innerHTML; }

/* 1) every element the page gains is cleaned. <head> belongs to the app (its scripts, styles, CSP). */
new MutationObserver(ms => {
  for (const m of ms) {
    if (m.type === 'childList') m.addedNodes.forEach(n => { if (typeOf.call(n) === 1 && !contains.call(HEAD, n)) clean(n); });
    else if (m.type === 'attributes' && typeOf.call(m.target) === 1 && !contains.call(HEAD, m.target)) cleanEl(m.target);
  }
}).observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['href', 'xlink:href', 'src', 'action', 'formaction', 'data', 'srcdoc', 'target', 'sandbox', 'name'] });

/* 2) every link tap is checked before any library sees it */
function openExternal(url){
  // the native WebViewClient intercepts this, shows the address and asks before opening another app
  try { location.assign(url); } catch {}
}
addEventListener('click', e => {
  const t = e.target;
  if (!t || typeOf.call(t) !== 1) return;
  const a = closest.call(t, 'a,area');
  if (!a) return;
  const href = getA.call(a, 'href'), xhref = getA.call(a, 'xlink:href');
  const raw = href != null ? href : xhref;
  if (raw == null) return;
  const inDoc = !!closest.call(a, CONTENT);
  const stop = () => { e.preventDefault(); e.stopImmediatePropagation(); };
  if (!inDoc) {                                  // the app's own interface
    if (hasA.call(a, 'download') && /^blob:/i.test(squash(raw))) return;   // "save" links
    const k = classify(raw);
    if (k === 'hash' || k === 'self') return;
    stop(); if (k === 'ext') openExternal(new URL(squash(raw), location.href).href);
    return;
  }
  // a link that came with a document: it may scroll or, after the native prompt, open a web/mail/phone address.
  // It may never navigate inside the app (editor.html?open=..., index.html, /__file/...).
  const k = classify(raw);
  if (k === 'hash') return;
  stop();
  if (k !== 'ext' || closest.call(a, '[contenteditable]:not([contenteditable="false"])')) return;   // in the editor a tap only places the caret
  openExternal(new URL(squash(raw), location.href).href);
}, true);

/* 3) A few KB of ZIP can become gigabytes, and the page dies of it. The libraries set no limit: JSZip keeps all that comes out and compares
   the length with the directory at the end. So the lengths in the directory are limited, and it is found out whether they are true. */
const MB = 1024 * 1024;
/* Memory of the page (measured on a PC, peak) while documents of real shape are drawn:
     docx  1000 pages, 20 MB of XML: 1.8 GB; with verbose markup 28 MB: 1.2 GB; 3000 pages, 60 MB: 3.9 GB. The editor takes about half
     odt   18 MB of XML: 1.4 GB; 73 MB: 4.6 GB.      ods  50,000 rows, 82 MB: 2.5 GB; 150,000 rows: the page dies
     xlsx  10 columns, 300,000 rows, 134 MB: 1.3 GB; 500,000 rows, 224 MB: 1.6 GB; 800,000 rows, 360 MB: 2.3 GB
     pptx  60 photos, 200 MB: 2.0 GB; 110, 370 MB: 3.8 GB.      40 slides with maps drawn as outlines, 54 MB of XML: 0.8 GB
   Each limit is where even a PC needs 2.5 to 4 GB, well above the 1.5 GB that a good phone may still have: none of these is refused before there is
   no chance. Pictures: as much as a file may have at all, and not looked at whether anything shows them.
   What costs that much is the markup. Pictures and fonts that stand inside the XML as text take a tenth of it, so where the XML is over the limit, long
   runs that nobody draws count for a quarter: inside a tag (CDATA is text), or in an element for binary data. Text that is drawn costs more than markup.
   It is a rough guide, not a wall: text inside <w:t><w:binData> is drawn and counts for a quarter, and 63 MB of plain text is under the limit anyway. */
const XML_MAX = 64 * MB, SLIDES_MAX = 200 * MB, SHEET_MAX = 400 * MB, ODS_MAX = 100 * MB, MEDIA_MAX = 400 * MB, TEXT_MAX = 400 * MB, RUN = 4096;          // TEXT_MAX: a string of JavaScript ends at 512 MB
const RATIO = 1032, FREE = 64 * MB;          // deflate makes at most 1032 bytes of one; what cannot come to more than FREE in all is not unpacked to be measured
const tooBig = size => Object.assign(new Error('toobig'), { size });          // what it unpacks to: the file itself may be small
const isXml = name => /\.(xml|rels|vml|fpage|xaml|rdf)$/i.test(name);

/* Unpacks f, a file of JSZip, and counts what comes where it comes: past the length in the directory, or past most, nothing is kept and the
   source stops. JSZip gives 16 KB of the ZIP at a time, which are 16 MB at most, and those cannot be stopped half way. A length that is not reached
   is JSZip's to refuse. stopped: asked with each piece, the file has left the screen. see: gets each piece, and then nothing is kept. */
function unzip(f, most, stopped, see){
  const said = f._data && f._data.uncompressedSize;
  if (said == null) return f.async('blob');          // no packed bytes at all: an empty file
  return new Promise((ok, no) => {
    const s = f.internalStream('uint8array'); let total = 0, held = 0, parts = [], blobs = [], over = false;
    const end = e => { over = true; parts = blobs = []; s.pause(); no(e); };
    s.on('data', b => {
      if (over) return;
      if (stopped && stopped()) return end(new Error('encrypt closed'));
      total += b.length; if (total > Math.min(said, most)) return end(new Error(total > most ? 'toobig' : 'arc damaged'));
      if (see) { try { see(b); } catch (e) { end(e); } return; }
      parts.push(b); held += b.length; if (held > 8 * MB) { blobs.push(new Blob(parts)); parts = []; held = 0; }          // out of the page's own memory
    }).on('error', e => { if (!over) { over = true; parts = blobs = []; no(e); } }).on('end', () => { if (!over) ok(see ? null : new Blob(blobs.concat(parts))); }).resume();
  });
}
/* The same count by the browser's own inflate, which is several times faster than JSZip: a deck of photos is unpacked twice, here and by its library.
   false: this WebView has none, or it stopped at something, so that JSZip has to tell. The pieces are as small as JSZip's, for the same reason. */
async function countFast(f, stopped, see){
  let d; try { d = new DecompressionStream('deflate-raw'); } catch { return false; }          // WebView 102 and older
  const w = d.writable.getWriter(), r = d.readable.getReader(), b = f._data.compressedContent, said = f._data.uncompressedSize; let total = 0, why = null, whole = false;
  w.closed.catch(() => {}); r.closed.catch(() => {});
  const read = (async () => { for (;;) { const { done, value } = await r.read(); if (done) return;
    total += value.length; if (total > said) why = new Error('arc damaged'); else if (stopped && stopped()) why = new Error('encrypt closed'); else try { see(value); } catch (e) { why = e; }
    if (why) return void r.cancel().catch(() => {}); } })(); read.catch(() => {});
  try { for (let i = 0; i < b.length && !why; i += 16384) await w.write(b.subarray(i, i + 16384)); if (!why) await w.close(); await read; whole = true; } catch { /* why, or JSZip tells */ }
  if (why) throw why;
  return whole;
}
const packedLength = f => f._data.compressedContent.length, deflated = f => f._data.compression.magic === '\x08\x00';
/* Goes through f and keeps nothing: see gets each piece. Throws 'zip damaged' when it is larger than it says. One that is shorter or broken is none of
   our business: a library may do without it, or refuses the document itself. */
async function look(f, stopped, see){
  let own = null; const mine = b => { try { see(b); } catch (e) { own = e; throw e; } };
  try { if (!deflated(f)) mine(f._data.compressedContent); else if (!await countFast(f, stopped, mine)) await unzip(f, TEXT_MAX, stopped, mine); }
  catch (e) { if (own || /^(toobig|encrypt closed)$/.test(e.message)) throw own || e; if (e.message === 'arc damaged') throw new Error('zip damaged'); }
}
/* What XML costs: its length, but a long run that is not drawn for a quarter. A run is a tag, a comment, a CDATA section or the text between two of them.
   Byte by byte, so that it does not matter where the pieces are cut. A DTD or a second <?...?>, which no office program writes there, could make the
   library read something else than this does: from there on all counts in full. add: a piece of a part; end: the part is over. */
function scale(size, most){
  const head = new Uint8Array(24); let n = 0, sum = 0, run = 0, inside = false, quote = 0, last = 0, prev = 0, asked = 0, empty = false, full = false;          // head: how the last tag starts; last, prev: the bytes before
  const hidden = () => { const s = String.fromCharCode(...head.subarray(0, n)); return inside ? !s.startsWith('![CDATA[') : !empty && /^\w+:(binData|binaryData|binary-data|fldData)\b/.test(s); };
  const count = () => { sum += run >= RUN && !full && hidden() ? run / 4 : run; run = 0; if (sum > most) throw tooBig(size); };
  const closes = () => {          // does this ">" end what began with "<"?
    if (head[0] === 63) return last === 63;          // <? ?>
    if (head[0] !== 33) return true;
    if (head[1] === 45) return last === 45 && prev === 45 && run > 6;          // <!-- -->, but not <!-->
    if (head[1] === 91) return last === 93 && prev === 93;          // <![CDATA[ ]]>
    return full = true;
  };
  return { end(){ count(); n = quote = last = prev = asked = 0; inside = empty = full = false; }, add(b){
    for (let i = 0; i < b.length; i++) {
      const c = b[i];
      if (c === 62 && last === 63 && ++asked > 1) full = true;
      if (!inside && c === 60) { count(); inside = true; n = quote = 0; run = 1; }
      else {
        run++;
        if (inside) {
          if (n < 24) head[n++] = c;
          if (quote) { if (c === quote) quote = 0; }          // a ">" in a value ends nothing
          else if (c === 62) { if (closes()) { empty = last === 47; count(); inside = false; } }
          else if ((c === 34 || c === 39) && head[0] !== 33 && head[0] !== 63) quote = c;
        }
      }
      prev = last; last = c;
    }
  } };
}
/* customXml/ holds data of other programs, which the libraries for .docx never read: they go by the relationships. So it does not count, if every
   relationship that leads there is of that type and written as usual. In any other case it counts: a reference like &#10;, which a URL drops; a DTD;
   bytes that are no UTF-8, of which JSZip makes other letters than a browser does; UTF-16. What does not count is measured all the same. */
const CUSTOM = /^customXml\/(?!.*\.rels$)/, LINK = /<Relationship((?: (?:Id|Type|Target)="[^"<>&]*"){3}) ?\/>/g;
async function unread(parts, stopped){
  if (!parts.some(f => CUSTOM.test(f.name))) return false;
  try {
    for (const f of parts) if (/\.rels$/i.test(f.name)) {
      if (f._data.uncompressedSize > MB) return false;
      const left = new TextDecoder('utf-8', { fatal: true }).decode(await (await partBlob(f, MB, stopped)).arrayBuffer()).replace(LINK, (all, a) => / Type="[^"]*\/customXml(Props)?"/.test(a) ? '' : all);
      if (/customXml|&#|<!|\0/.test(left)) return false;
    }
    return true;
  } catch { return false; }          // whatever is wrong with it, the look or the library says
}
/* A .docx or .pptx before its library has it, which holds all of its XML at once: throws 'toobig', or 'zip damaged' when a part is larger than it says.
   Whatever else is wrong with it, the library says. */
async function checkZip(buf, stopped, slides){
  let z; try { z = await window.JSZip.loadAsync(buf); } catch (e) { return; }          // the viewer's libraries have the same JSZip, and read it the same way
  await measure(z, stopped, slides);
}
/* The same for a library whose JSZip is another one (mammoth): that finds parts in the file which ours does not, or not under that name. So it gets a new
   archive, of the parts that were measured and nothing else, each packed as it was. What our JSZip cannot open is refused. */
async function measuredZip(buf){
  let z; try { z = await window.JSZip.loadAsync(buf); } catch (e) { throw new Error('zip damaged'); }
  await measure(z); z.comment = null;
  for (const [name, f] of Object.entries(z.files)) {
    if (name.length > 9999) throw new Error('zip damaged');          // JSZip writes the length of a name in 16 bits: the rest of a longer one would be read as entries
    if (f.dir) delete z.files[name]; else { f.comment = null; f.options.compression = f._data.compressedContent && deflated(f) ? 'DEFLATE' : 'STORE'; }
  }
  return z.generateAsync({ type: 'arraybuffer' });
}
async function measure(z, stopped, slides){
  const parts = Object.values(z.files).filter(f => !f.dir && f._data && f._data.compressedContent), said = f => f._data.uncompressedSize;
  const most = slides ? SLIDES_MAX : XML_MAX; let xml = 0, media = 0, free = FREE, idle = () => false;
  for (const f of parts) if (isXml(f.name)) xml += said(f); else media += said(f);
  if (!slides && xml > most && await unread(parts, stopped)) { idle = f => CUSTOM.test(f.name); xml = parts.reduce((n, f) => isXml(f.name) && !idle(f) ? n + said(f) : n, 0); }
  if (xml > TEXT_MAX || media > MEDIA_MAX) throw tooBig(xml + media);
  const cost = xml > most ? scale(xml, most) : null;
  for (const f of parts.sort((a, b) => packedLength(a) - packedLength(b))) {
    if (cost && isXml(f.name) && !idle(f)) { await look(f, stopped, cost.add); cost.end(); continue; }
    if (!deflated(f)) continue;
    if (packedLength(f) * RATIO <= free) { free -= packedLength(f) * RATIO; continue; }
    let begun = isXml(f.name) || idle(f);          // the name is the file's own word: a "picture" that begins as XML does is counted as XML
    await look(f, stopped, b => { if (begun) return; const c = b.find(x => x > 32 && x !== 0xef && x !== 0xbb && x !== 0xbf && x < 0xfe); if (c === undefined) return; begun = true; if (c === 60 && (xml += said(f)) > most) throw tooBig(xml); });
  }
}
/* The XML of one part, for the kinds that the viewer reads itself and part by part (odt, vsdx, xps): only that one is held, so only that one is limited. */
async function partText(f, stopped){
  const said = f._data && f._data.uncompressedSize;
  if (said > TEXT_MAX) throw tooBig(said);
  if (said > XML_MAX) { const cost = scale(said, XML_MAX); await look(f, stopped, cost.add); cost.end(); }
  return new Response(await partBlob(f, TEXT_MAX, stopped)).text();          // without a byte order mark: with it, as JSZip gives it, an .odt was an empty page up to 3.12.3
}
async function partBlob(f, most, stopped){ try { return await unzip(f, most, stopped); } catch (e) { throw e.message === 'arc damaged' ? new Error('zip damaged') : e; } }          // a document is no archive

/* Is there nothing in what is packed at u8[at]? Writers end an empty part each in their way: 03 00, or 01 00 00 ff ff (Go), or empty blocks before those. */
function packsNothing(u8, at){
  let bit = at * 8; const take = n => { let x = 0; for (let i = 0; i < n; i++, bit++) x |= (u8[bit >> 3] >> (bit & 7) & 1) << i; return x; };
  for (const to = bit + 8 * 4096; bit < to;) {
    const last = take(1), type = take(2);
    if (type === 0) { bit = Math.ceil(bit / 8) * 8; if (take(16) !== 0 || take(16) !== 0xffff) return false; }
    else if (type !== 1 || take(7) !== 0) return false;          // 1: the fixed codes, where seven zeros are the end of the block
    if (last) return true;
  }
  return false;
}
/* A sheet that SheetJS reads. It goes by the length in front of each part and never past that, true or not; only where there is none (0: it follows
   the part, as Google, Go and Java write it) it takes whatever comes. There the length from the directory is written in, so nothing has to be unpacked
   to be measured. Everything is read as SheetJS reads it, and not with JSZip, which refuses files that SheetJS opens. .ods is one XML that takes far
   more memory. Throws 'toobig', or 'zip damaged' for a part that has no length anywhere, or when one to be written would land in another part. */
function checkSheet(u8){
  if (u8[0] !== 0x50 || u8[1] !== 0x4b) return;          // not a ZIP: .xls, .csv...
  const u16 = p => (u8[p] | u8[p + 1] << 8) >>> 0, u32 = p => (u8[p] | u8[p + 1] << 8 | u8[p + 2] << 16 | u8[p + 3] << 24) >>> 0;          // past the end: 0
  const long = (from, n) => { let size = 0; for (let q = from; q <= from + n - 4; q += 4 + u16(q + 2)) if (u16(q) === 1) size = q + 12 <= from + n ? u32(q + 4) + u32(q + 8) * 4294967296 : 0; return size; };          // ZIP64: the last such field counts, and one that is cut off is none
  let end = u8.length - 4, xml = 0, media = 0, ods = false, odd = false; while (end >= 0 && u32(end) !== 0x06054b50) end--;
  if (end < 0) return;
  const all = [];
  for (let n = u16(end + 8), p = u32(end + 16); n && p + 46 <= u8.length; n--) {
    const name = u16(p + 28), extra = u16(p + 30), at = u32(p + 42), ownName = u16(at + 26), ownExtra = u16(at + 28), data = at + 30 + ownName + ownExtra;
    const far = long(p + 46 + name, extra), said = far || u32(p + 24), own = ownExtra && (far || long(at + 30 + ownName, ownExtra)) || u32(at + 22);
    const lacks = u16(at + 8) === 8 && (!own || own === 0xffffffff), size = lacks ? said : Math.max(said, own);
    const none = lacks && !said && !far && !u32(p + 20);          // called packed, and not one byte of it: SheetJS would unpack what follows
    if (lacks && !said && !none && !packsNothing(u8, data)) throw new Error('zip damaged');
    all.push({ at, to: data + (far ? 0 : u32(p + 20)), lacks: none || lacks && said > 0, said }); if (u32(p) !== 0x02014b50) odd = true;
    const last = String.fromCharCode(...u8.subarray(p + 46, p + 46 + name).slice(-11)); if (last === 'content.xml' && name === 11) ods = true;          // whatever the file is called
    if (isXml(last)) xml += size; else media += size;
    p += 46 + name + extra + u16(p + 32);
  }
  if (xml > (ods ? ODS_MAX : SHEET_MAX) || media > MEDIA_MAX) throw odd ? new Error('zip damaged') : tooBig(xml + media);          // odd: what was read is no directory
  if (!all.some(e => e.lacks)) return;
  let before = null;          // the one that reaches furthest so far
  for (const e of all.sort((a, b) => a.at - b.at)) {
    if (e.lacks && u32(e.at) !== 0x04034b50 || before && e.at < before.to && (e.lacks || before.lacks)) throw new Error('zip damaged');
    if (!before || e.to > before.to) before = e;
  }
  const v = new DataView(u8.buffer, u8.byteOffset, u8.byteLength);
  for (const e of all) if (e.lacks) { if (e.said) v.setUint32(e.at + 22, e.said, true); else v.setUint16(e.at + 8, 0, true); }          // 0: stored, so nothing
}

window.BitikSafe = { classify, clean, cleanHtml, openExternal, unzip, checkZip, measuredZip, partText, partBlob, checkSheet, tooBig, XML_MAX };
})();
