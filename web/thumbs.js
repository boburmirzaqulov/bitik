/* Small pictures for the home page: the cover of a favourite document (the top of its first page) and a small
   picture of a photo in the recent list. Nothing else ever gets one: a document that is not a favourite is never
   drawn (a privacy line, not a limitation).

   Contract with the home page:
     BitikThumbs.src(key)  an <img> URL, or '' (key = name + '|' + (size || 0), the key of bitik.pos.v1)
     BitikThumbs.key(entry) that key for a favourite or recent entry ({ name, size })
     'bitik:thumb' on document, detail { key }: a picture appeared, changed or went away
     localStorage 'bitik.thumbs' = '0': off (the Settings switch dispatches 'bitik:thumbs' { on }); off makes nothing,
       answers '' and deletes everything already kept.
   index.html hands over its data layer once (init) and calls shown() / faved() / sync() from a few one-line hooks.

   How a picture is made, per viewer (always the true first page: no night filter, zoom, scroll, turn or overlay):
     PDF     page 1 drawn again by pdf.js into a small canvas (the viewer's own canvases may be released or turned)
     photo   the viewer's decoded picture: its screen copy (big photos, already upright) or the blob decoded off the
             main thread by createImageBitmap, EXIF orientation applied as the viewer shows it
     others  (Word in both modes, old Word / RTF / ODT / Word-HTML, sheets, text, slides) the first page's DOM, cloned
             with a node and text budget, with only the CSS rules that can match it, as an SVG <foreignObject> image in
             a data: URL (a blob: one taints the canvas), drawn into a canvas
   Work starts when the browser is idle after the document is shown, yields between steps, gives up silently on a time
   budget and stops as soon as the viewer shows something else. Any failure means "no picture", never an error.

   Where pictures live: with the Android side, files in getNoBackupFilesDir()/thumbs named by a random id (24 hex
   digits, nothing of the file name), served at /__thumb/<id>; the index is localStorage 'bitik.thumbs.v1'
   { key: { id, t, k: 'c' cover | 'p' photo, w, h } }. Without it (a plain browser, the tests) object URLs for this
   session only. */
(() => {
'use strict';
const IKEY = 'bitik.thumbs.v1', SKEY = 'bitik.thumbs';
const ID_RE = /^[0-9a-f]{24}$/;
const MAX_N = 80, MAX_BYTES = 80 * 1024;
const CW = 258, CH = 336;            // a favourite's cover: ~86 x 112 CSS px at 3x
const PS = 144;                      // a recent photo: its short side
const DELAY = 1200;                  // after the document is shown: the reading position settles first
const BUDGET = 10000;                // ms for one picture, idle waits included
const GRACE = 6000;                  // an unstarred favourite keeps its picture while "Qaytariş" (undo) is offered
const CANCEL = { cancel: 1 }, LATE = { late: 1 };

const log = (where, e) => { try { if (window.logErr) window.logErr(where, e); } catch (_) { /* never throws */ } };
const NAT = () => { const n = window.BitikAndroid; return n && typeof n.thumbPut === 'function' ? n : null; };
const nat = (m, ...a) => { const n = NAT(); if (n) try { n[m](...a); } catch (e) { log('bridge.' + m, e); } };
const sleep = ms => new Promise(r => setTimeout(r, ms));
const idle = () => new Promise(r => window.requestIdleCallback ? requestIdleCallback(() => r(), { timeout: 400 }) : setTimeout(r, 16));
const keyOf = r => r && typeof r.name === 'string' && r.name ? r.name + '|' + (r.size || 0) : '';

let A = null;                        // index.html's data layer (init)
let onPref = null;                   // the setting as last announced; null: read storage
const on = () => { if (onPref !== null) return onPref; try { return localStorage.getItem(SKEY) !== '0'; } catch { return true; } };

/* ---------- the index ---------- */
let idx = null;                      // Android: the parsed index (null: read it again)
const mem = new Map();               // no Android side: key -> { url, t, k, w, h }, this session only
function readIdx(){
  if (idx) return idx;
  let o = null; try { o = JSON.parse(localStorage.getItem(IKEY) || 'null'); } catch { o = null; }     // a broken index is an empty one
  idx = Object.create(null);
  if (o && typeof o === 'object' && !Array.isArray(o)) for (const k of Object.keys(o)) {
    const e = o[k]; if (e && typeof e.id === 'string' && ID_RE.test(e.id)) idx[k] = { id: e.id, t: +e.t || 0, k: e.k === 'p' ? 'p' : 'c', w: +e.w || 0, h: +e.h || 0 };
  }
  return idx;
}
function writeIdx(){ try { if (Object.keys(idx).length) localStorage.setItem(IKEY, JSON.stringify(idx)); else localStorage.removeItem(IKEY); } catch (e) { log('thumbs.index', e); } }
const fresh = () => { idx = null; return readIdx(); };          // another Bitik screen may have written it
const entry = key => NAT() ? readIdx()[key] || null : mem.get(key) || null;
const keysNow = () => NAT() ? Object.keys(readIdx()) : [...mem.keys()];
const emit = key => { try { document.dispatchEvent(new CustomEvent('bitik:thumb', { detail: { key } })); } catch (e) { log('thumbs.event', e); } };

function src(key){
  if (typeof key !== 'string' || !on()) return '';
  const e = entry(key);
  return !e ? '' : NAT() ? '/__thumb/' + e.id : e.url;
}
function info(key){
  if (typeof key !== 'string' || !on()) return null;
  const e = entry(key); return e ? { w: e.w, h: e.h, kind: e.k === 'p' ? 'photo' : 'cover' } : null;
}

function drop(keys){
  const gone = [];
  if (NAT()) {
    const o = fresh(), ids = [];
    for (const k of keys) if (o[k]) { ids.push(o[k].id); delete o[k]; gone.push(k); }
    if (!gone.length) return;
    writeIdx(); nat('thumbDrop', JSON.stringify(ids));
  } else for (const k of keys) { const m = mem.get(k); if (m) { URL.revokeObjectURL(m.url); mem.delete(k); gone.push(k); } }
  gone.forEach(emit);
}
/* everything, the files on the phone included (the setting was switched off) */
function clearAll(){
  cancel();
  const keys = new Set(keysNow()); mem.forEach((m, k) => keys.add(k));
  if (NAT() || idx) { idx = Object.create(null); try { localStorage.removeItem(IKEY); } catch (e) { log('thumbs.index', e); } }
  nat('thumbClear');
  mem.forEach(m => URL.revokeObjectURL(m.url)); mem.clear();
  keys.forEach(emit);
}

/* a JPEG or WebP no bigger than MAX_BYTES, checked by its first bytes as well as its type */
async function isPicture(blob){
  if (!blob || !(blob.size > 0) || blob.size > MAX_BYTES || !/^image\/(jpeg|webp)$/.test(blob.type)) return false;
  const b = new Uint8Array(await blob.slice(0, 12).arrayBuffer()), s = String.fromCharCode(...b);
  return (b[0] === 0xFF && b[1] === 0xD8 && b[2] === 0xFF) || (s.slice(0, 4) === 'RIFF' && s.slice(8, 12) === 'WEBP');
}
const newId = () => [...crypto.getRandomValues(new Uint8Array(12))].map(x => x.toString(16).padStart(2, '0')).join('');
const b64of = blob => new Promise((res, rej) => { const r = new FileReader(); r.onload = () => res(String(r.result).split(',')[1] || ''); r.onerror = () => rej(r.error); r.readAsDataURL(blob); });
/* the oldest pictures beyond MAX_N leave; answers what left, as [key, entry] */
function evict(o){
  const ks = Object.keys(o); if (ks.length <= MAX_N) return [];
  return ks.sort((a, b) => o[a].t - o[b].t).slice(0, ks.length - MAX_N).map(k => { const e = o[k]; delete o[k]; return [k, e]; });
}
/* keeps one picture under each target key: [{ key, k }] */
async function store(targets, blob, w, h){
  if (!targets.length || !(await isPicture(blob)) || !on()) return false;
  const n = NAT();
  if (n) {
    const b64 = await b64of(blob);
    for (const tg of targets) {
      const id = newId(), r = await call('thumbPut', id, b64);
      if (!r || r.ok !== true) return false;           // refused, failed or no answer: no picture
      if (!on()) { nat('thumbDrop', JSON.stringify([id])); return false; }      // switched off meanwhile
      const o = fresh(), old = o[tg.key];
      o[tg.key] = { id, t: Date.now(), k: tg.k, w, h };
      const out = evict(o); writeIdx();
      const ids = out.map(x => x[1].id); if (old) ids.push(old.id);
      if (ids.length) nat('thumbDrop', JSON.stringify(ids));
      emit(tg.key); out.forEach(x => emit(x[0]));
    }
  } else {
    for (const tg of targets) {
      const old = mem.get(tg.key); if (old) URL.revokeObjectURL(old.url);
      mem.set(tg.key, { url: URL.createObjectURL(blob), t: Date.now(), k: tg.k, w, h });
      const o = Object.fromEntries(mem), out = evict(o);
      out.forEach(([k, e]) => { URL.revokeObjectURL(e.url); mem.delete(k); });
      emit(tg.key); out.forEach(x => emit(x[0]));
    }
  }
  return true;
}
/* a bridge call answered through window.bitikCb; a missing answer is no answer, not a hang */
const call = (m, ...a) => A && A.call && NAT() ? Promise.race([A.call(m, ...a), sleep(15000).then(() => null)]) : Promise.resolve(null);

/* ---------- which pictures may exist ----------
   The favourites (covers) and the photos of the recent list; everything else is deleted. An unstarred favourite
   waits GRACE ms first, so "Qaytariş" (undo) brings the card back with its cover. */
const grace = new Map();             // key -> until
let lastFav = null, graceT = 0;
function allowed(){
  const ok = new Set();
  for (const f of A.favs()) ok.add(keyOf(f));
  for (const r of A.recents()) if (r && A.kind(r.name, r.mime) === 'image') ok.add(keyOf(r));
  ok.delete('');
  return ok;
}
function reconcile(){
  if (!A || A.keptElsewhere) return;          // the native home page sees to it: it may just be offering a favourite back that this page never knew of
  const ok = allowed(), now = Date.now();
  for (const [k, u] of grace) if (u <= now) grace.delete(k);
  const out = keysNow().filter(k => !ok.has(k) && !grace.has(k));
  if (out.length) drop(out);
}
/* the favourites or the recent list were written */
function sync(){
  if (!A) return;
  try {
    const favs = new Set(A.favs().map(keyOf));
    if (lastFav) for (const k of lastFav) if (!favs.has(k)) grace.set(k, Date.now() + GRACE);
    lastFav = favs;
    reconcile();
    if (grace.size) { clearTimeout(graceT); graceT = setTimeout(reconcile, GRACE + 100); }
  } catch (e) { log('thumbs.sync', e); }
}
/* At start (bounded): forget pictures whose file is gone, delete files nobody points to. A file younger than a minute
   may belong to a picture another Bitik screen is saving right now, so it is left for the next start. */
async function sweep(){
  const t = Date.now(), list = await call('thumbList');
  if (!Array.isArray(list)) return;
  const disk = new Map();
  for (const x of list.slice(0, 1000)) if (Array.isArray(x) && typeof x[0] === 'string' && ID_RE.test(x[0])) disk.set(x[0], +x[1] || 0);
  const o = fresh(), mine = new Set(), lost = [];
  for (const k of Object.keys(o)) { if (disk.has(o[k].id)) mine.add(o[k].id); else if (o[k].t < t - 5000) lost.push(k); }
  if (lost.length) { lost.forEach(k => delete o[k]); writeIdx(); lost.forEach(emit); }
  const orphans = [...disk].filter(([id, age]) => !mine.has(id) && age >= 60).map(x => x[0]);
  if (orphans.length) nat('thumbDrop', JSON.stringify(orphans.slice(0, 500)));
}

/* ---------- making pictures ---------- */
let job = null;                      // { me, timer, running, again, dead, abort }
function cancel(){ if (!job) return; job.dead = true; clearTimeout(job.timer); if (job.abort) job.abort(); job = null; }
function schedule(delay){
  if (!A || !on()) return;
  const me = A.cur(); if (!me) return;
  if (job && job.me === me) {
    if (job.running) { job.again = true; return; }        // starred while a photo's picture is being made: look again after
    clearTimeout(job.timer);
  } else { cancel(); job = { me }; }
  const j = job;
  j.timer = setTimeout(() => { j.timer = 0; run(j); }, delay);
}
/* what this document should have: a cover as a favourite, a photo picture as a photo of the recent list */
function targets(me){
  const out = [], fav = A.favOf(me), kind = me.d && me.d.kind;
  if (fav && kind !== 'html') out.push({ key: keyOf(fav), k: 'c' });     // a web page is shown in a sandbox: never drawn
  if (kind === 'image' && me.uri && !me.inArchive) {
    const r = A.recents().find(x => x && x.uri === me.uri), k = keyOf(r);
    if (k && !out.some(t => t.key === k)) out.push({ key: k, k: 'p' });
  }
  return out.filter(t => { if (!t.key) return false; const e = entry(t.key); return !e || (t.k === 'c' && e.k !== 'c'); });
}
async function run(j){
  if (j.dead || job !== j) return;
  const me = j.me, t0 = performance.now();
  const alive = () => !j.dead && job === j && on() && A.cur() === me;
  const step = async () => { await idle(); if (!alive()) throw CANCEL; if (performance.now() - t0 > BUDGET) throw LATE; };
  let c = null;
  j.running = true;
  try {
    await step();
    const tg = targets(me); if (!tg.length) return;
    c = await make(me, tg.some(t => t.k === 'c'), step, j);
    if (!c || !c.width || !c.height) return;
    await step();
    if (blankish(c, me.d.kind === 'image')) return;
    const blob = await encode(c);
    c.width = c.height = 0; c = null;
    if (!blob || !alive()) return;
    if (await store(targets(me), blob, blob.w, blob.h)) reconcile();          // unstarred meanwhile: gone again
  } catch (e) {
    // given up (closed, too slow), a page that could not be drawn (tainted, cancelled), or anything a closing viewer
    // throws at a picture half made (pdf.js: the document was destroyed): no picture, nothing to report
    if (alive() && e !== CANCEL && e !== LATE && !(e && /^(SecurityError|RenderingCancelledException)$/.test(e.name))) log('thumbs.' + ((me.d && me.d.kind) || 'make'), e);
  } finally {
    if (c) c.width = c.height = 0;
    j.running = false; j.abort = null;
    if (job === j) { if (j.again && alive()) { j.again = false; schedule(300); } else job = null; }
  }
}
function make(me, cover, step, j){
  const v = document.getElementById('vbody'); if (!v || v.querySelector('.loading,.pw,.info-card')) return null;
  if (me.d.kind === 'image') return v.querySelector('#stage #pic') ? photo(v.querySelector('#stage #pic'), cover, step) : null;
  if (!cover) return null;
  if (me.d.kind === 'pdf') return me.thumbPdf ? pdfCover(me.thumbPdf, step, j) : null;
  return domCover(v, step);
}
const canvas = (w, h) => { const c = document.createElement('canvas'); c.width = w; c.height = h; return c; };

/* PDF: page 1 as the file has it (its own rotation, not the reader's turn), as wide as a cover */
async function pdfCover(pdf, step, j){
  const page = await pdf.getPage(1);
  await step();
  const v1 = page.getViewport({ scale: 1 }); if (!(v1.width > 0 && v1.height > 0)) return null;
  const vp = page.getViewport({ scale: CW / v1.width }), c = canvas(CW, Math.max(1, Math.min(CH, Math.floor(vp.height))));
  const task = page.render({ canvasContext: c.getContext('2d', { alpha: false }), viewport: vp });      // pdf.js draws in short slices
  j.abort = () => { try { task.cancel(); } catch { /* finished */ } };
  try { await task.promise; } catch (e) { c.width = c.height = 0; throw e; }
  return c;
}

/* A photo: a favourite gets the shelf's portrait cover, a recent photo a small square-ish picture (short side PS,
   sides at most 4:3), both cut from the middle and never larger than the photo itself. */
async function photo(pic, cover, step){
  const isC = pic.tagName === 'CANVAS', W = isC ? pic.width : pic.naturalWidth, H = isC ? pic.height : pic.naturalHeight;
  if (!(W > 0 && H > 0)) return null;
  let tw, th;
  if (cover) { tw = CW; th = CH; }
  else { const r = Math.max(3 / 4, Math.min(4 / 3, W / H)); [tw, th] = r >= 1 ? [Math.round(PS * r), PS] : [PS, Math.round(PS / r)]; }
  const up = Math.max(tw / W, th / H); if (up > 1) { tw = Math.max(1, Math.floor(tw / up)); th = Math.max(1, Math.floor(th / up)); }
  const s = Math.max(tw / W, th / H), rw = Math.max(tw, Math.round(W * s)), rh = Math.max(th, Math.round(H * s));
  let bm = null;
  if (window.createImageBitmap) {
    try {
      // the screen copy of a big photo is already upright; a smaller photo is decoded again from its blob, which the
      // browser does off the main thread, turned by its EXIF note the way the <img> on screen is
      if (isC) bm = await createImageBitmap(pic, { resizeWidth: rw, resizeHeight: rh, resizeQuality: 'high' });
      else if (/^blob:/.test(pic.src)) {
        bm = await createImageBitmap(await (await fetch(pic.src)).blob(), { imageOrientation: 'from-image', resizeWidth: rw, resizeHeight: rh, resizeQuality: 'high' });
        if (Math.abs(bm.width / bm.height - W / H) > 0.02) { bm.close(); bm = null; }     // turned differently from the screen
      }
    } catch { bm = null; }          // e.g. an SVG: drawn from the element below
  }
  try {
    await step();
    const c = canvas(tw, th), g = c.getContext('2d'), sw = bm ? bm.width : W, sh = bm ? bm.height : H, k = Math.max(tw / sw, th / sh);
    g.imageSmoothingEnabled = true; g.imageSmoothingQuality = 'high';
    g.drawImage(bm || pic, (sw - tw / k) / 2, (sh - th / k) / 2, tw / k, th / k, 0, 0, tw, th);
    return c;
  } finally { if (bm) bm.close(); }
}

/* ---------- DOM viewers: the first page as an SVG image ---------- */
const SKIP = /^(SCRIPT|STYLE|LINK|META|NOSCRIPT|TEMPLATE|IFRAME|FRAME|OBJECT|EMBED|VIDEO|AUDIO|SOURCE|TRACK|BUTTON|INPUT|SELECT|TEXTAREA|DIALOG)$/;
const BAD_XML = /[\u0000-\u0008\u000B\u000C\u000E-\u001F\uFFFE\uFFFF]|[\uD800-\uDBFF](?![\uDC00-\uDFFF])|(?<![\uD800-\uDBFF])[\uDC00-\uDFFF]/g;
const pxOf = v => { const m = /^([\d.]+)(pt|px|in|cm|mm)$/.exec(String(v || '').trim()); return m ? +m[1] * { pt: 4 / 3, px: 1, in: 96, cm: 96 / 2.54, mm: 9.6 / 2.54 }[m[2]] : 0; };
/* A copy of el's subtree within a budget of elements and characters, depth first, so a 300-page document costs what
   its first page costs. Pictures that only this page can see (blob:) or that are huge become small data: URLs. */
function capClone(el, b, depth = 0){
  const out = el.cloneNode(false);
  if (out.nodeType === 1) {
    out.removeAttribute('id');
    if (out.tagName === 'IMG') fixImg(out, el, b);
  }
  for (let ch = el.firstChild; ch && b.n > 0 && b.c > 0; ch = ch.nextSibling) {
    if (ch.nodeType === 3) { let t = ch.nodeValue; if (t.length > b.c) t = t.slice(0, b.c); b.c -= t.trim() ? t.length : 0; out.appendChild(document.createTextNode(t.replace(BAD_XML, ' '))); }
    else if (ch.nodeType === 1 && !SKIP.test(ch.tagName) && depth < 60) {
      b.n--;
      if (ch.tagName === 'CANVAS') { const im = canvasImg(ch, b); if (im) out.appendChild(im); }
      else out.appendChild(capClone(ch, b, depth + 1));
    }
  }
  return out;
}
function shrunk(src, w, h){
  const k = Math.min(1, 600 / Math.max(w, h, 1)), c = canvas(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
  try { c.getContext('2d').drawImage(src, 0, 0, c.width, c.height); return c.toDataURL('image/jpeg', 0.8); } catch { return ''; } finally { c.width = c.height = 0; }
}
function fixImg(out, el, b){
  out.removeAttribute('srcset'); out.removeAttribute('loading');
  const s = el.currentSrc || el.src || '';
  if (/^data:image\/(png|jpe?g|gif|webp|bmp)[;,]/i.test(s) && s.length <= 400000) return;
  const d = b.img-- > 0 && el.complete && el.naturalWidth ? shrunk(el, el.naturalWidth, el.naturalHeight) : '';
  if (d) out.setAttribute('src', d); else out.removeAttribute('src');
}
function canvasImg(cv, b){
  if (b.img-- <= 0 || !cv.width || !cv.height || cv.width * cv.height > 4e6) return null;
  const d = shrunk(cv, cv.width, cv.height); if (!d) return null;
  const im = document.createElement('img'); im.setAttribute('src', d);
  im.setAttribute('style', (cv.getAttribute('style') || '') + `;width:${cv.style.width || cv.width + 'px'};height:${cv.style.height || cv.height + 'px'}`);
  if (cv.className) im.className = cv.className;
  return im;
}
/* What to draw for the viewer on screen: the element to copy, the page's width and height in CSS px, and how to wrap
   the copy so the viewer's own CSS rules still match it. Found by what is drawn, not by the file's extension. */
function pageOf(v){
  const W0 = (w, ratio) => ({ W: w, H: Math.round(w * (ratio || CH / CW)) });
  const sec = v.querySelector('#docxHost section.docx');
  if (sec) {          // Word: one sheet of paper, whatever the reading mode makes of it on screen
    const W = Math.round(pxOf(sec.style.width) || 794), ph = pxOf(sec.style.minHeight) || W * 1.414;
    return { el: sec, ...W0(W, Math.min(ph / W, CH / CW)), wrap: c => wrapIn(c, 'docxhost', 'docx-wrapper'),
      css: '.docxhost .docx-wrapper{padding:0!important;background:#fff!important;display:block!important}.docxhost .docx-wrapper>section.docx{margin:0!important;box-shadow:none!important;min-height:0!important;overflow:hidden}' };
  }
  const paper = v.querySelector('.paper');
  if (paper) return { el: paper, ...W0(680), css: '.paper{margin:0!important;max-width:none!important;box-shadow:none!important;border-radius:0!important;min-height:100%;overflow:hidden!important;zoom:1!important}', fix: c => { c.classList.remove('rdp'); c.style.zoom = ''; c.style.width = '680px'; } };
  const pre = v.querySelector('.code pre.src');
  if (pre) return { el: pre, ...W0(560), build: b => codePage(pre, b), css: '.code{min-height:100%}.code pre{padding:14px 16px}' };
  const grid = v.querySelector('#szin table.grid');
  if (grid) return { el: grid, ...W0(600), build: b => gridPage(grid, b), css: 'table.grid{min-width:100%}' };
  const slide = v.querySelector('#pptxHost .pptx-preview-slide-wrapper');
  if (slide) {
    const cs = getComputedStyle(slide), w = parseFloat(cs.width), h = parseFloat(cs.height);
    if (w > 0 && h > 0) return { el: slide, W: Math.round(w), H: Math.round(Math.min(h, w * CH / CW)), wrap: c => { c.style.margin = '0'; return c; } };
    return null;
  }
  const card = v.querySelector('.slides .slide-card');
  if (card) return { el: card, ...W0(520), css: '.slide-card{box-shadow:none!important;border-radius:0!important;min-height:100%}' };
  return null;
}
function wrapIn(c, ...classes){
  let top = c;
  for (const cl of classes.reverse()) { const d = document.createElement('div'); d.className = cl; d.appendChild(top); top = d; }
  return top;
}
/* text: the first lines only, in the wrapped (pretty) form, highlighting kept */
function codePage(pre, b){
  const out = document.createElement('pre'); out.className = 'src'; let lines = 0;
  for (let ch = pre.firstChild; ch && lines < 80 && b.n > 0 && b.c > 0; ch = ch.nextSibling) {
    const t = ch.textContent; let cut = -1;          // where the 80th line ends, if inside this node
    for (let i = t.indexOf('\n'); i >= 0; i = t.indexOf('\n', i + 1)) if (++lines >= 80) { cut = i; break; }
    if (cut < 0 && ch.nodeType === 1 && t.length <= b.c) { b.n--; out.appendChild(capClone(ch, b)); continue; }      // a coloured token
    const s = t.slice(0, Math.min(cut < 0 ? t.length : cut, b.c));          // a text node, or the token the page ends in
    out.appendChild(document.createTextNode(s.replace(BAD_XML, ' '))); b.c -= s.length;
  }
  const box = document.createElement('div'); box.className = 'code wrap'; box.appendChild(out);
  return box;
}
/* a sheet: the top-left corner, at most 40 rows and 10 columns, with the letters and numbers around it */
function gridPage(grid, b){
  const t = grid.cloneNode(false);
  for (const part of grid.children) {
    if (!/^T(HEAD|BODY)$/.test(part.tagName)) continue;
    const p = part.cloneNode(false); t.appendChild(p);
    let rows = 0;
    for (const tr of part.children) {
      if (rows++ >= 40) break;
      const r = tr.cloneNode(false); p.appendChild(r);
      let cols = 0;
      for (const cell of tr.children) { if (cols++ > 10) break; b.n--; r.appendChild(capClone(cell, b)); }
    }
  }
  return t;
}
/* Only the rules that can match the copy go into the image: the viewer's stylesheets are big (a .docx brings its
   whole style table), and the image parses whatever it is given on the main thread. Rules for ids, the night
   filter, the dark palette (@media), hover and focus are left out, so the copy is drawn as the page itself is. */
async function cssFor(root, step){
  const cls = new Set();
  for (const e of [root, ...root.querySelectorAll('[class]')]) for (const c of e.classList || []) cls.add(c);
  const fits = s => !/[#]|:(hover|active|focus|focus-visible|focus-within|has)\b|::highlight|::selection|::-webkit/.test(s) && (s.match(/\.[A-Za-z_][\w-]*/g) || []).every(c => cls.has(c.slice(1)));
  const out = []; let n = 0, t = performance.now();
  for (const sh of document.styleSheets) {
    let rules; try { rules = sh.cssRules; } catch { continue; }
    for (const r of rules) {
      if (++n % 400 === 0 && performance.now() - t > 8) { await step(); t = performance.now(); }
      if (r.type !== 1) continue;                     // @media (the dark palette), @font-face (cannot load in an image)
      const parts = r.selectorText.split(','), keep = parts.filter(fits);
      if (keep.length) out.push(keep.length === parts.length ? r.cssText : keep.join(',') + '{' + r.style.cssText + '}');
    }
  }
  return out.join('\n');
}
async function domCover(v, step){
  const pg = pageOf(v); if (!pg || !(pg.W > 0 && pg.H > 0)) return null;
  const b = { n: 1500, c: 7000, img: 6 };
  let body = pg.build ? pg.build(b) : capClone(pg.el, b);
  if (pg.fix) pg.fix(body);
  if (pg.wrap) body = pg.wrap(body);
  await step();
  const root = document.createElement('div');
  root.setAttribute('style', `width:${pg.W}px;height:${pg.H}px;overflow:hidden;background:#fff;color:#111;margin:0;padding:0;position:relative;font:15px sans-serif`);
  root.appendChild(body);
  const css = await cssFor(root, step);
  const st = document.createElement('style'); st.textContent = css + '\n' + (pg.css || ''); root.prepend(st);
  let svg = new XMLSerializer().serializeToString(root);
  if (svg.length > 2.5e6) return null;                // embedded pictures too big: no picture rather than a slow one
  svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${pg.W}" height="${pg.H}"><foreignObject x="0" y="0" width="${pg.W}" height="${pg.H}">${svg}</foreignObject></svg>`;
  await step();
  const img = new Image();
  try {
    await Promise.race([new Promise((ok, no) => { img.onload = ok; img.onerror = () => no(new Error('svg')); img.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svg); }), sleep(5000).then(() => { throw LATE; })]);
    svg = '';
    await step();
    const ch = Math.max(1, Math.round(CW * pg.H / pg.W)), c = canvas(CW, Math.min(CH, ch)), g = c.getContext('2d');
    g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height);
    g.drawImage(img, 0, 0, CW, ch);
    return c;
  } catch (e) { if (e && e.message === 'svg') return null; throw e; }       // could not be drawn as an image: no picture
  finally { img.onload = img.onerror = null; img.removeAttribute('src'); }
}

/* A picture that shows nothing is worse than none: a page that came out empty, or black (a failed draw). */
function blankish(c, isPhoto){
  const d = c.getContext('2d').getImageData(0, 0, c.width, c.height).data, n = d.length / 4;
  const r0 = d[0], g0 = d[1], b0 = d[2]; let sum = 0, diff = 0;
  for (let i = 0; i < d.length; i += 4) {
    sum += d[i] * 0.299 + d[i + 1] * 0.587 + d[i + 2] * 0.114;
    if (Math.abs(d[i] - r0) + Math.abs(d[i + 1] - g0) + Math.abs(d[i + 2] - b0) > 60) diff++;
  }
  return diff < Math.max(12, n * 0.0005) || (!isPhoto && sum / n < 24);
}
/* WebP where the WebView can write it (smaller), JPEG otherwise; at most MAX_BYTES */
async function encode(c){
  for (const q of [0.72, 0.5]) {
    let b = await new Promise(r => c.toBlob(r, 'image/webp', q));
    if (!b || b.type !== 'image/webp') b = await new Promise(r => c.toBlob(r, 'image/jpeg', q));
    if (b && b.size <= MAX_BYTES) { b.w = c.width; b.h = c.height; return b; }
  }
  return null;
}

/* ---------- hooks from index.html ---------- */
function init(adapter){
  if (A || !adapter) return;
  A = adapter;
  try {
    lastFav = new Set(A.favs().map(keyOf));
    if (!on()) { clearAll(); return; }          // switched off: nothing may stay, also after a failed delete
    reconcile();
    if (NAT()) sweep().catch(e => log('thumbs.sweep', e));
  } catch (e) { log('thumbs.init', e); }
}
/* the viewer has drawn the document */
function shown(){ try { schedule(DELAY); } catch (e) { log('thumbs.shown', e); } }
/* fav (the new favourite) was just added for f; if f is the document on screen, its cover is made now */
function faved(fav, f){
  try { const me = A && A.cur(); if (me && f && (me === f || (me.uri && me.uri === f.uri)) && A.favOf(me)) schedule(300); } catch (e) { log('thumbs.faved', e); }
}

document.addEventListener('bitik:thumbs', e => {
  const v = e && e.detail && e.detail.on; if (typeof v !== 'boolean') return;
  onPref = v; if (!v) clearAll();
});
/* another Bitik screen (a file opened from another app has its own page) changed the setting or the index */
addEventListener('storage', e => {
  if (e.key === SKEY || e.key === null) { onPref = null; if (!on()) { clearAll(); return; } }
  if (e.key === IKEY || e.key === null) {
    if (!NAT()) return;
    const before = idx ? { ...idx } : null, after = fresh();
    if (!before) return;
    for (const k of new Set([...Object.keys(before), ...Object.keys(after)])) if ((before[k] || {}).id !== (after[k] || {}).id) emit(k);
  }
});

/* _put: the tests' way in (store a picture under a key with all the checks a made one gets) */
const _put = (key, blob, kind) => store([{ key, k: kind === 'photo' ? 'p' : 'c' }], blob, 0, 0);
window.BitikThumbs = Object.freeze({ src, key: keyOf, info, init, shown, faved, sync, clear: clearAll, _put });
})();
