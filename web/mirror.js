/* Bitik mirror: the Android side keeps a copy of the lists and settings that the app stores in localStorage, so that its
   native screens can read them one day. localStorage stays the one source of truth: nothing is read back from the
   copy, and nothing on any page may change, slow down or break because of it.
     - at every page start all of it is sent (mirrorSnapshot): the copy converges whatever was missed before;
     - every setItem / removeItem / clear of such a key is sent after it has succeeded (mirrorSet, mirrorRemove).
   The bridge calls only queue their work and return.
   Loaded second on every page that stores something, right after safe.js: the hooks must be there before the first
   write. Without the Android side (a plain browser) this file does nothing.
   Plain ES2015 on purpose, no "catch {" or newer: it then also runs on the WebView of 2016 in the Android 7 emulator,
   which cannot run the pages themselves, and so tests the native store there. Keep it plain ASCII. */
(function(){
'use strict';
/* What is copied: these keys and no others, the same list as WebKeys in :core:data, which refuses the rest. Not the editor's
   draft (bitik.doc.v1): it is the user's document itself, up to megabytes, written at every pause in typing; and not
   the error journal (bitik.errlog.v1). No native screen needs either.
   LISTS and OBJECTS hold records, which are counted; any other key counts as one. */
const FAVS = 'bitik.fav.v1', RECENTS = 'bitik.recent.v1', PLACES = 'bitik.pos.v1', THUMBS = 'bitik.thumbs.v1';
const LISTS = [FAVS, RECENTS], OBJECTS = [PLACES, THUMBS];
const KEYS = LISTS.concat(OBJECTS, ['bitik.lang', 'bitik.theme', 'bitik.night', 'bitik.awake', 'bitik.thumbs', 'bitik.read', 'bitik.readsize', 'bitik.fullHint', 'bitik.fav.gone']);
const MAX = 512 * 1024;              // UTF-16 units, 1 MB: nothing longer crosses the bridge (MAX_TEXT in :core:data)
const N = window.BitikAndroid;
let LS = null; try { LS = window.localStorage; } catch (e) { /* storage switched off: nothing to copy */ }
if (!N || !LS || typeof N.mirrorSnapshot !== 'function') return;

/* The journal hears of a failing bridge once per page, by the kind of the error only, and later: it is loaded after this file */
let told = false;
function failed(e){
  if (told) return;
  told = true;
  const name = e && typeof e.name === 'string' ? e.name : 'Error';
  const tell = () => setTimeout(() => { if (window.logErr) window.logErr('bridge.mirror', { name: name, message: '' }); }, 0);
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', tell); else tell();
}

/* the text to copy; null if there is none, or if it is too long: then the key is not in the copy at all (an old text
   there would be a wrong one), and it counts as one failure */
const tooLong = new Set();
function textOf(key){
  const v = LS.getItem(key);         // what is stored now, not what somebody asked to store
  tooLong.delete(key);
  if (v === null || v.length <= MAX) return v;
  tooLong.add(key); failed({ name: 'RangeError' });
  return null;
}
function changed(name){
  try {
    const key = String(name); if (KEYS.indexOf(key) < 0) return;
    const v = textOf(key);
    if (v === null) N.mirrorRemove(key); else N.mirrorSet(key, v);
  } catch (e) { failed(e); }
}
function snapshot(){
  try {
    const now = {};
    KEYS.forEach(k => { const v = textOf(k); if (v !== null) now[k] = v; });
    N.mirrorSnapshot(JSON.stringify(now));
  } catch (e) { failed(e); }
}

const P = Storage.prototype, set = P.setItem, remove = P.removeItem, empty = P.clear;          // sessionStorage has the same methods: "this" tells them apart
P.setItem = function setItem(key, value){ const r = set.apply(this, arguments); if (this === LS) changed(key); return r; };
P.removeItem = function removeItem(key){ const r = remove.apply(this, arguments); if (this === LS) changed(key); return r; };
P.clear = function clear(){ const r = empty.apply(this, arguments); if (this === LS) snapshot(); return r; };
snapshot();

/* ---------- does the copy agree? (Diagnostika) ---------- */
/* a fingerprint of a text; the same as digest() in :core:data, so both sides can compare without sending what they hold */
function digest(s){
  let a = 0x811C9DC5 | 0, b = 0x1B873593;
  for (let i = 0; i < s.length; i++) { const c = s.charCodeAt(i); a = Math.imul(a ^ c, 0x01000193); b = Math.imul(b ^ c, 0x5BD1E995); b ^= b >>> 15; }
  const hex = v => ('0000000' + (v >>> 0).toString(16)).slice(-8);
  return hex(a) + hex(b);
}
function records(key, text){
  const list = LISTS.indexOf(key) >= 0; if (!list && OBJECTS.indexOf(key) < 0) return 1;
  let v = null; try { v = JSON.parse(text); } catch (e) { return 0; }
  return !v || typeof v !== 'object' || Array.isArray(v) !== list ? 0 : Object.keys(v).length;
}
/* ask(method): a bridge call that is answered later (a promise; null: no answer). Resolves with { same, differ, failures, at,
   favs, recents, places, other }, the last four as [here, in the copy]; or null if there was no usable answer. */
const check = ask => new Promise(done => {
  const mine = {}, has = (o, k) => Object.prototype.hasOwnProperty.call(o, k);
  KEYS.forEach(k => { const v = LS.getItem(k); if (v !== null) mine[k] = [records(k, v), digest(v)]; });
  done(ask('mirrorState').then(st => {          // everything sent so far is written before it answers
    if (!st || !st.stores || typeof st.stores !== 'object') return null;
    const his = st.stores, all = Array.from(new Set(Object.keys(mine).concat(Object.keys(his))));
    const differ = all.filter(k => !has(mine, k) || !has(his, k) || mine[k][0] !== his[k][0] || mine[k][1] !== his[k][1]).length;
    const pair = k => [has(mine, k) ? mine[k][0] : 0, has(his, k) ? his[k][0] : 0], rest = o => Object.keys(o).filter(k => k !== FAVS && k !== RECENTS && k !== PLACES).length;
    return { same: !differ, differ: differ, failures: (st.failures || 0) + tooLong.size, at: st.snapshot || 0,
      favs: pair(FAVS), recents: pair(RECENTS), places: pair(PLACES), other: [rest(mine), rest(his)] };
  }));
});
window.BitikMirror = { check: check, digest: digest, keys: KEYS.slice(), max: MAX };
})();
