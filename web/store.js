/* Bitik store: the lists and settings of the app are kept by the Android side (PageStore.kt, LibraryStore.kt in :core:data), and
   localStorage is only a copy of them. The rest of the pages does not notice: it goes on calling localStorage, and for the keys
   below this file answers.
     - At the start of a page everything localStorage has is handed over in one call, and what holds from now on is the answer to that
       call. The script stands still until then, so nothing is ever drawn from the wrong list; the Android side answers within
       a time limit, in the usual case as fast as the database is read.
     - getItem answers from what the store said, not from localStorage: a full localStorage (the editor's draft) cannot take a change,
       and a page that read the old text there would write it over the new one.
     - A write goes to the store as a difference: what this page had read and what it wants. The store may know more by then and answers with
       another text. What it cannot read it refuses, and setItem throws, as it does when localStorage is full.
     - Somebody else changed a key (another page, a native screen): changed() is told the key and its revision only, and the value is
       asked for here, so a message that was long on its way cannot put an old value back. The page hears of it as a "storage" event.
   While the store has not answered yet ("mine" is null), localStorage is read and written as before, and what is written is
   passed on as a difference all the same.
   Loaded second on every page that stores something, right after safe.js where there is one: before the first read. Without the
   Android side (a plain browser) this file does nothing.
   Plain ES2015 on purpose, no "catch {" or newer: it then also runs on the WebView of 2016 in the Android 7 emulator,
   which cannot run the pages themselves, and so tests the store there. Keep it plain ASCII. */
(function(){
'use strict';
/* MEASUREMENT ONLY: the steps of a start, told to the log in one line when the first page of a file is on the screen */
const T = window.__trace = { list: [], variant: 0, late: null, mark(step){ T.list.push(step + ' ' + Date.now()); }, drawn(){
  if (!T.list) return;
  T.mark('page');
  requestAnimationFrame(() => setTimeout(() => {
    if (!T.list) return;
    T.mark('frame'); console.log('trace-page ' + T.list.join(' ')); T.list = null; T.mark = () => {};
    if (T.late) { const f = T.late; T.late = null; setTimeout(f, 300); }
  }, 0));
} };
T.mark('js');
document.addEventListener('DOMContentLoaded', () => T.mark('js-dcl<'));
/* These keys and no others, the same list as WebKeys in :core:data, which refuses the rest. Not the editor's draft (bitik.doc.v1): it is
   the user's document itself, up to megabytes, written at every pause in typing; and not the error journal (bitik.errlog.v1). */
const KEYS = ['bitik.fav.v1', 'bitik.recent.v1', 'bitik.pos.v1', 'bitik.thumbs.v1', 'bitik.fav.gone', 'bitik.lang', 'bitik.theme', 'bitik.night', 'bitik.awake', 'bitik.thumbs', 'bitik.read', 'bitik.readsize', 'bitik.fullHint'];
/* Which revision the text in localStorage is, by key: [revision, digest of that text]. The digest makes the two one entry: whichever of
   them did not fit or did not reach the disk, a text beside a revision that is not its own counts as a text of no known revision. */
const MARKS = 'bitik.store', BAD = '.bad';          // BAD: a damaged list that index.html put beside the new one
const N = window.BitikAndroid;
let LS = null; try { LS = window.localStorage; } catch (e) { /* storage switched off: the pages do without, as ever */ }
if (!N || !LS || typeof N.storeOpen !== 'function') return;
const P = Storage.prototype, get = P.getItem, set = P.setItem, remove = P.removeItem, empty = P.clear;          // sessionStorage has the same methods: "this" tells them apart

let mine = null;             // key -> { r: revision, t: text or null }, as the store said; null: it is not the source yet
let marks = {}, language = '';

/* The journal hears of a failing bridge once per page, by the kind of the error only, and later: it is loaded after this file */
let told = false;
function failed(e){
  if (told) return;
  told = true;
  const name = e && typeof e.name === 'string' ? e.name : 'Error';
  const tell = () => setTimeout(() => { if (window.logErr) window.logErr('bridge.store', { name: name, message: '' }); }, 0);
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', tell); else tell();
}
/* a fingerprint of a text; the same as digest() in :core:data */
function digest(s){
  let a = 0x811C9DC5 | 0, b = 0x1B873593;
  for (let i = 0; i < s.length; i++) { const c = s.charCodeAt(i); a = Math.imul(a ^ c, 0x01000193); b = Math.imul(b ^ c, 0x5BD1E995); b ^= b >>> 15; }
  const hex = v => ('0000000' + (v >>> 0).toString(16)).slice(-8);
  return hex(a) + hex(b);
}
const sign = t => t === null ? '' : digest(t);

/* ---------- the copy in localStorage ---------- */
function readMarks(){
  let m = null; try { m = JSON.parse(get.call(LS, MARKS)); } catch (e) { /* none */ }
  marks = m && typeof m === 'object' && !Array.isArray(m) ? m : {};
}
const markOf = (k, t) => { const m = marks[k]; return Array.isArray(m) && m[0] > 0 && m[1] === sign(t) ? m[0] : 0; };
function writeMarks(){ try { set.call(LS, MARKS, JSON.stringify(marks)); } catch (e) { /* full: the old marks do not fit the new texts, and that is noticed */ } }
/* The text first; its revision only if the text is there. Full: the copy stays behind, nobody reads it while the store answers. */
function copy(k){
  const v = mine[k];
  try {
    const was = get.call(LS, k);
    if (was === v.t && markOf(k, was) === v.r) return false;
    if (was !== v.t) { if (v.t === null) remove.call(LS, k); else set.call(LS, k, v.t); }
    marks[k] = [v.r, sign(v.t)];
    return true;
  } catch (e) { return false; }
}

/* ---------- the start of the page ---------- */
/* Answers whether the store is the source now. */
function open(){
  const said = { lang: navigator.language || '', values: null, bad: {} };
  let a = null;
  try {
    readMarks();
    const has = {};
    KEYS.forEach(k => {
      const t = get.call(LS, k), b = get.call(LS, k + BAD);
      if (t !== null) has[k] = [markOf(k, t), t];
      if (b !== null) said.bad[k] = b;
    });
    said.values = has;
  } catch (e) { failed(e); }          // "not read" is another thing than "empty"
  T.mark('js-open<');
  try { a = JSON.parse(N.storeOpen(JSON.stringify(said)) || 'null'); } catch (e) { failed(e); }
  T.mark('js-open>'); T.variant = a && a.variant || 0;
  if (a && typeof a.lang === 'string') language = a.lang;
  if (!a || !a.values) return false;
  mine = {};
  KEYS.forEach(k => { const v = a.values[k]; mine[k] = v ? { r: v[0], t: v[1] } : { r: 0, t: null }; });
  if (KEYS.filter(copy).length) writeMarks();
  try { Object.keys(said.bad).forEach(k => remove.call(LS, k + BAD)); } catch (e) { /* the next time */ }          // the store has taken what was in it
  return true;
}

/* ---------- reading and writing ---------- */
function tell(k, was, now){
  setTimeout(() => dispatchEvent(new StorageEvent('storage', { key: k, oldValue: was, newValue: now, storageArea: LS, url: location.href })), 0);
}
/* '': taken, but the store has not answered in time; null: it was not reached at all */
function send(k, old, t){
  T.mark('js-set<');
  try { return String((t === null ? N.storeRemove(k, old || '') : N.storeSet(k, old || '', t)) || ''); } catch (e) { failed(e); return null; } finally { T.mark('js-set>'); }
}
function write(k, t){
  const was = mine[k]; if (was.t === t) return;
  const a = send(k, was.t, t);
  if (a === 'no') { const e = new Error('the store refused it'); e.name = 'Refused'; throw e; }
  const v = a ? JSON.parse(a) : [was.r];          // no answer: the old revision with another text says at the next start that this page knows more
  mine[k] = { r: v[0], t: v.length > 1 ? v[1] : t };
  if (copy(k)) writeMarks();
  if (mine[k].t !== t) tell(k, t, mine[k].t);          // there was more to it than this page knew
}
/* Not the source yet: localStorage is, and has been written already. The new text keeps the revision that the old one had, unless the store has
   confirmed another: if nobody took the change before the process ended, the next start says that this page knows more. A text of no known
   revision stays one. The marks are read again first: another page may work without the store too, and its marks are not to be undone. */
function pass(k, was, t){
  if (was === t) return;
  readMarks();
  const r = markOf(k, was), a = send(k, was, t);
  if (a === 'no') return;
  const v = a ? JSON.parse(a) : [r];
  if (v.length === 1 && v[0] > 0) { marks[k] = [v[0], sign(t)]; writeMarks(); }
}
const ours = (s, k) => s === LS && KEYS.indexOf(k) >= 0;
P.getItem = function getItem(key){
  if (mine && arguments.length) { const k = String(key); if (ours(this, k)) return mine[k].t; }
  return get.apply(this, arguments);
};
P.setItem = function setItem(key, value){
  const k = arguments.length > 1 ? String(key) : ''; if (!ours(this, k)) return set.apply(this, arguments);
  const t = String(value);
  if (mine) { write(k, t); return undefined; }
  const was = get.call(LS, k); set.call(LS, k, t); pass(k, was, t);
  return undefined;
};
P.removeItem = function removeItem(key){
  const k = arguments.length ? String(key) : ''; if (!ours(this, k)) return remove.apply(this, arguments);
  if (mine) { write(k, null); return undefined; }
  const was = get.call(LS, k); remove.call(LS, k); pass(k, was, null);
  return undefined;
};
P.clear = function clear(){
  if (this === LS) KEYS.forEach(k => this.removeItem(k));
  return empty.apply(this, arguments);
};

/* ---------- changed elsewhere ---------- */
/* The Android side calls this with { key: revision }; also when the store became the source after this page had started without it */
function changed(now){
  try {
    if (!mine) {
      const was = KEYS.map(k => get.call(LS, k));
      if (open()) KEYS.forEach((k, i) => { if (was[i] !== mine[k].t) tell(k, was[i], mine[k].t); });
      return;
    }
    const news = KEYS.filter(k => now && now[k] > mine[k].r).filter(k => {
      const a = N.storeGet(k); if (!a) return false;
      const v = JSON.parse(a), was = mine[k].t;
      mine[k] = { r: v[0], t: v[1] };
      if (was !== v[1]) tell(k, was, v[1]);
      return copy(k);
    });
    if (news.length) writeMarks();
  } catch (e) { failed(e); }
}

open();
T.mark('js-store');
/* The pages are written in Uzbek Latin and are translated when they are whole (i18n-core.js, which takes this away again): until then whoever
   reads another language would see that for a moment. "load": should that script be missing. */
if (language && language !== 'uz') {
  const cover = document.createElement('style'); cover.id = 'bk-cover'; cover.textContent = 'body>*{visibility:hidden}';
  document.head.appendChild(cover); addEventListener('load', () => cover.remove());
}
/* lang: the language to start in: what the user chose, else the phone's. One place decides, the Android side (Lang.pick) */
window.BitikStore = { changed: changed, digest: digest, keys: KEYS.slice(), get lang(){ return language; } };
})();
