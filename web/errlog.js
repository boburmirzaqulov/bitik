/* Bitik error journal: the last errors of the app's pages, kept on the phone so a user can hand them over
   (home page footer -> "Diagnostika"). Nothing is ever sent anywhere.
   Privacy: an entry holds a code-location label, the error's name, message and top stack frames after scrubbing
   (no file names, paths, content:// URIs, /__file/ tokens, addresses or quoted text), the viewer kind, the file
   extension and a size bucket. Never the document, its name or anything the user typed.
   This file must never throw and never hide an error from the console: every way in is wrapped, and the global
   handlers only listen (no preventDefault). Keep it plain ASCII. */
(function(){
'use strict';
const KEY = 'bitik.errlog.v1';
const MAX = 50, MAX_MSG = 300, MAX_FRAME = 200, MAX_FRAMES = 8, MAX_STACK = 1200, MAX_BYTES = 40000;
const VERSION = '__VERSION__';          // filled in by build.sh
const PAGE = /\/editor\.html$/.test(location.pathname) ? 'editor' : 'index';
const ELL = '\u2026';

/* ---------- scrubbing ---------- */
// the app's own origin: keep the asset name (index.html:12:3, pdfjs/pdf.min.js:1:9), drop queries and anything else
const ORIGIN = /https?:\/\/appassets\.androidplatform\.net\/([^\s?#)'":]*)(?:[?#][^\s)'"]*?)?(?=:\d+(?::\d+)?(?:[\s)'"]|$)|[\s)'"]|$)/gi;
const ASSET = /^(?:[\w-]+\/)*[\w.-]+\.(?:js|mjs|html|css|wasm)$/;
const URLS = /\b(blob|https?|file|content|data|ftp|intent|javascript|mailto|tel):[^\s)'"]*/gi;
const PATHS = /(^|[\s(=:'"[,])\/(?:[^\s/()'"]+\/)+[^\s()'"]*/g;          // /storage/emulated/0/..., /data/user/...
const TOKENS = /__file\/[0-9a-f]+/gi;
const JSON_SNIP = /"[^\n]*"(?:\.\.\.)? is not valid JSON/g;          // JSON.parse quotes the start of its input
const QUOTED = /"[^"\n]*"|\u201c[^\u201d\n]*\u201d|\u00ab[^\u00bb\n]*\u00bb|'[^'\n]{41,}'/g;          // quoted text may come from a document
const DOC_EXT = 'pdf|docx?|docm|dotx?|dotm|rtf|odt|ott|fodt|xlsx?|xlsm|xlsb|xltx?|ods|numbers|csv|tsv|pptx?|pptm|ppsx?|potx?|odp|' +
  'txt|text|log|md|json|jsonl|ndjson|geojson|xml|ya?ml|ini|sql|html?|xhtml|mht|eml|msg|vcf|ics|srt|' +
  'jpe?g|jfif|png|gif|webp|bmp|ico|heic|heif|avif|svg|tiff?|mp4|m4v|webm|mkv|3gp|mov|avi|mp3|m4a|aac|wav|ogg|oga|opus|flac|amr|' +
  'zip|zipx|rar|7z|tar|gz|tgz|bz2|xz|iso|cab|apk|vsdx?|xps|oxps|pub|one|accdb|mdb';
const FILES = new RegExp('[^\\s/\\\\:"\'<>|*?()[\\]{}]+\\.(?:' + DOC_EXT + ')(?![\\w.])', 'gi');
const OWN_PAGES = /^(?:index|editor|licenses)\.html$/i;
const esc = s => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

function scrub(s, secrets){
  if (!s) return '';
  for (const x of secrets) s = s.replace(new RegExp(esc(x), 'gi'), '<name>');
  return s
    .replace(ORIGIN, (m, p) => ASSET.test(p) ? p : ELL)
    .replace(URLS, (m, sc) => sc.toLowerCase() + ':' + ELL)
    .replace(PATHS, (m, pre) => pre + '/' + ELL)
    .replace(TOKENS, '__file/' + ELL)
    .replace(JSON_SNIP, '"' + ELL + '" is not valid JSON')
    .replace(QUOTED, m => m[0] + ELL + m[m.length - 1])
    .replace(FILES, m => OWN_PAGES.test(m) ? m : '<file>' + m.slice(m.lastIndexOf('.')));
}
const clip = (s, n) => s.length > n ? s.slice(0, n - 1) + ELL : s;
const label = w => String(w == null ? '?' : w).replace(/[^\w.:-]/g, '').slice(0, 40) || '?';

/* ---------- context from the page: what is open (kind, extension, size) and which names to hide ---------- */
let provider = {};
function secretsNow(){
  const out = [];
  try {
    const list = provider.secrets && provider.secrets();
    if (Array.isArray(list)) for (const v of list) {
      if (typeof v !== 'string') continue;
      for (const part of v.split(/[/\\]/)) {
        const p = part.trim(); if (p.length < 3) continue;
        out.push(p);
        const base = p.replace(/\.[^.]+$/, ''); if (base !== p && base.length >= 4) out.push(base);
      }
    }
  } catch (x) { /* a broken provider only loses the extra scrubbing */ }
  return out.sort((a, b) => b.length - a.length).slice(0, 24);
}
function sizeBucket(n){
  if (typeof n !== 'number' || !(n >= 0)) return '';
  const MB = 1048576;
  return n < 100 * 1024 ? '<100 KB' : n < MB ? '100 KB-1 MB' : n < 10 * MB ? '1-10 MB' : n < 100 * MB ? '10-100 MB' : n < 1024 * MB ? '100 MB-1 GB' : '>1 GB';
}
/* only these fields, only these characters: nothing the page passes in can carry a name or text */
function view(extra){
  let v = {};
  try { v = Object.assign({}, provider.view && provider.view() || {}, extra && typeof extra === 'object' ? extra : {}); } catch (x) { v = {}; }
  const word = (s, n) => typeof s === 'string' && new RegExp('^[a-z0-9]{1,' + n + '}$', 'i').test(s) ? s.toLowerCase() : '';
  return { kind: word(v.kind, 12), ext: word(v.ext, 8), size: typeof v.size === 'number' ? sizeBucket(v.size) : '' };
}
function ctxText(extra){
  const v = view(extra);
  return [v.kind, v.ext && '.' + v.ext, v.size].filter(Boolean).join(' ');
}

/* ---------- reading an error without trusting it ---------- */
const str = v => typeof v === 'string' ? v : '';
function describe(e){
  let name = '', msg = '', stack = '';
  try {
    if (e && typeof e === 'object') {
      if (typeof Event !== 'undefined' && e instanceof Event) {
        const t = e.target, tag = t && typeof t.tagName === 'string' ? t.tagName.toLowerCase() : '';
        name = 'Event'; msg = str(e.type) + (tag ? ' on <' + tag + '>' : '');
      } else if ('message' in e || 'stack' in e) {
        name = str(e.name); msg = str(e.message); stack = str(e.stack);
        if (!name) { const c = Object.getPrototypeOf(e); name = c && c.constructor && str(c.constructor.name) || 'Error'; }
      } else {
        const c = Object.getPrototypeOf(e); name = (c && c.constructor && str(c.constructor.name)) || 'Object';   // never stringified: it may hold document data
      }
    } else if (e !== undefined && e !== null) {
      name = typeof e; msg = typeof e === 'symbol' ? 'Symbol' : String(e);
    } else name = String(e);
  } catch (x) { name = name || 'Unreadable'; }
  return { name, msg, stack };
}
function frames(stack, sec){
  if (!stack) return '';
  const out = [];
  for (const line of stack.split('\n')) {
    const t = line.trim();
    if (!/^at /.test(t)) continue;
    out.push(clip(scrub(t, sec), MAX_FRAME));
    if (out.length >= MAX_FRAMES) break;
  }
  return clip(out.join('\n'), MAX_STACK);
}
const keyOf = o => [o.p, o.w, o.e, o.m, String(o.s || '').split('\n')[0]].join('|');

/* ---------- storage: a ring of at most MAX entries and MAX_BYTES; repeats only count up ---------- */
function read(){
  try {
    const a = JSON.parse(localStorage.getItem(KEY) || '[]');
    return Array.isArray(a) ? a.filter(o => o && typeof o === 'object' && typeof o.t === 'number') : [];
  } catch (x) { return []; }
}
function write(list){
  let s = JSON.stringify(list);
  while (s.length > MAX_BYTES && list.length > 1) { list = list.slice(1); s = JSON.stringify(list); }
  for (let i = 0; i < 3; i++) {
    try { localStorage.setItem(KEY, s); keep(s); return; }
    catch (x) {          // storage full (the editor's draft lives there too): keep the newer half, never grow
      if (list.length <= 1) return;
      list = list.slice(Math.ceil(list.length / 2)); s = JSON.stringify(list);
    }
  }
}
/* A native Diagnostika (step 2.9 of docs/native-migration.md) shows this journal when there may be no page to ask: the Android side has a copy. */
function keep(s){ try { const b = window.BitikAndroid; if (b && b.diagKeep) b.diagKeep(s); } catch (x) { /* never throws */ } }
let pend = [], timer = 0, busy = false;
function flush(){
  if (!pend.length) return;
  const items = pend; pend = [];
  // read again before writing: the main screen and a file screen opened from another app share this storage
  let list = read();
  for (const e of items) {
    const k = keyOf(e), i = list.findIndex(o => keyOf(o) === k);
    if (i >= 0) { const o = list[i]; o.n = (o.n || 1) + e.n; o.l = e.l; if (e.x) o.x = e.x; list.splice(i, 1); list.push(o); }
    else list.push(e);
  }
  write(list.slice(-MAX));
}
function tick(){
  timer = 0;
  try { if (pend.length) { flush(); timer = setTimeout(tick, 1000); } } catch (x) { /* never throws */ }
}
/* the first error is written at once (the page may be about to die); more within a second are counted and
   written together, so an error in a loop costs one write a second */
function record(kind, where, err, extra){
  if (busy) return;          // an error raised while recording one is not recorded
  busy = true;
  try {
    const now = Date.now(), sec = secretsNow(), d = describe(err);
    const e = { t: now, l: now, n: 1, p: PAGE, k: kind, w: label(where), e: clip(scrub(d.name, sec), 60) || 'Error',
      m: clip(scrub(d.msg, sec), MAX_MSG), s: frames(d.stack, sec), x: ctxText(extra), v: VERSION };
    const k = keyOf(e), p = pend.find(o => keyOf(o) === k);
    if (p) { p.n++; p.l = now; } else { pend.push(e); if (pend.length >= MAX) flush(); }          // many different ones: write now rather than drop
    if (!timer) { flush(); timer = setTimeout(tick, 1000); }
  } catch (x) {
    /* the journal never throws */
  } finally { busy = false; }
}
const flushNow = () => { try { flush(); } catch (x) { /* never throws */ } };

/* ---------- global handlers: listen only ---------- */
addEventListener('error', ev => {
  try {
    if (typeof ErrorEvent === 'undefined' || !(ev instanceof ErrorEvent)) return;
    const err = ev.error != null ? ev.error
      : { name: 'Error', message: str(ev.message), stack: ev.filename ? 'at ' + ev.filename + ':' + ev.lineno + ':' + ev.colno : '' };
    record('error', 'window', err);
  } catch (x) { /* never throws */ }
});
addEventListener('unhandledrejection', ev => { try { record('rejection', 'promise', ev && ev.reason); } catch (x) { /* never throws */ } });
addEventListener('pagehide', flushNow);
document.addEventListener('visibilitychange', () => { if (document.hidden) flushNow(); });

const api = {
  /* logErr(where, e, extra): where is a short code-location label; extra may set { kind, ext, size } */
  log(where, e, extra){ record('caught', where, e, extra); },
  entries(){ flushNow(); return read(); },
  clear(){ pend = []; try { localStorage.removeItem(KEY); } catch (x) { /* nothing to clear */ } keep('[]'); },
  /* hands over what is there already */
  keep(){ keep(JSON.stringify(read())); },
  /* p.view() -> { kind, ext, size } of what is open; p.secrets() -> strings never to keep (the open file's name) */
  setContext(p){ provider = p && typeof p === 'object' ? p : {}; },
  /* tells the Android side what is open, so a renderer crash (the page dies with it) can say what was shown */
  noteView(){
    try { const b = window.BitikAndroid, v = view(); if (b && b.diagNote) b.diagNote(v.kind, v.ext, v.size); } catch (x) { /* best effort */ }
  },
  version: VERSION
};
window.BitikErr = api;
window.logErr = api.log;
})();
