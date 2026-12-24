/* Bitik mirror: the Android side keeps a copy of everything the app stores in localStorage (keys "bitik.*"), so that
   its native screens can read it one day. localStorage stays the one source of truth: nothing is read back from the
   copy, and nothing on any page may change, slow down or break because of it.
     - at every page start the whole content is sent (mirrorSnapshot): the copy converges whatever was missed before;
     - every setItem / removeItem / clear of such a key is sent after it has succeeded (mirrorSet, mirrorRemove).
   The bridge calls only queue their work and return. Long values (in practice the editor's draft, written after every
   pause in typing) are sent at most every LATE ms, and at once when the page is being left.
   Loaded second on every page that stores something, right after safe.js: the hooks must be there before the first
   write. Without the Android side (a plain browser) this file does nothing.
   Plain ES2015 on purpose, no "catch {" or newer: it then also runs on the WebView of 2016 in the Android 7 emulator,
   which cannot run the pages themselves, and so tests the native store there. Keep it plain ASCII. */
(function(){
'use strict';
const PRE = 'bitik.', LONG = 65536, LATE = 1500, WAIT = 8000;
/* the keys whose records the copy counts, and whether they are a list ([]) or an object ({}); any other key counts as one */
const KINDS = { 'bitik.recent.v1': 'list', 'bitik.fav.v1': 'list', 'bitik.pos.v1': 'object', 'bitik.thumbs.v1': 'object' };
const N = window.BitikAndroid;
let LS = null; try { LS = window.localStorage; } catch (e) { /* storage switched off: nothing to copy */ }
if (!N || !LS || typeof N.mirrorSnapshot !== 'function') return;

/* The journal hears of a failing bridge once per page, by the kind of the error only, and later: it writes to
   localStorage itself, which would lead straight back here. */
let told = false;
function failed(e){
  if (told) return;
  told = true;
  const name = e && typeof e.name === 'string' ? e.name : 'Error';
  const tell = () => setTimeout(() => { if (window.logErr) window.logErr('bridge.mirror', { name: name, message: '' }); }, 0);
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', tell); else tell();          // errlog.js is loaded after this file
}

const late = new Set();              // keys with a long value that the Android side does not have yet
let timer = 0, leaving = false;
function send(key){
  const v = LS.getItem(key);         // what is stored now, not what somebody asked to store
  if (v === null) N.mirrorRemove(key); else N.mirrorSet(key, v);
}
function flush(){
  clearTimeout(timer); timer = 0;
  const keys = Array.from(late); late.clear();
  keys.forEach(k => { try { send(k); } catch (e) { failed(e); } });
}
function postpone(key){ late.add(key); if (leaving) flush(); else if (!timer) timer = setTimeout(flush, LATE); }
function changed(key){
  try {
    if (key.indexOf(PRE) !== 0) return;
    const v = LS.getItem(key);
    if (v !== null && v.length > LONG) { postpone(key); return; }
    late.delete(key);
    send(key);
  } catch (e) { failed(e); }
}
function snapshot(){
  try {
    const now = Object.create(null), follow = [];
    late.clear();
    for (let i = 0; i < LS.length; i++) {
      const k = LS.key(i); if (k === null || k.indexOf(PRE) !== 0) continue;
      const v = LS.getItem(k); if (v === null) continue;
      if (v.length > LONG) follow.push(k); else now[k] = v;
    }
    N.mirrorSnapshot(JSON.stringify(now), JSON.stringify(follow));
    follow.forEach(postpone);        // after the snapshot: a key it does not name is one that no longer exists
  } catch (e) { failed(e); }
}

const P = Storage.prototype, set = P.setItem, remove = P.removeItem, clear = P.clear;          // sessionStorage has the same methods: "this" tells them apart
P.setItem = function setItem(key, value){ const r = set.apply(this, arguments); if (this === LS) changed(String(key)); return r; };
P.removeItem = function removeItem(key){ const r = remove.apply(this, arguments); if (this === LS) changed(String(key)); return r; };
P.clear = function(){ const r = clear.apply(this, arguments); if (this === LS) snapshot(); return r; };
snapshot();
addEventListener('pagehide', () => { leaving = true; flush(); });          // a later listener may still write: then without delay
addEventListener('pageshow', () => { leaving = false; });
document.addEventListener('visibilitychange', () => { leaving = document.hidden; if (leaving) flush(); });

/* ---------- does the copy agree? (Diagnostika) ---------- */
/* a fingerprint of a text; the same as digest() in :core:data, so both sides can compare without sending what they hold */
function digest(s){
  let a = 0x811C9DC5 | 0, b = 0x1B873593;
  for (let i = 0; i < s.length; i++) { const c = s.charCodeAt(i); a = Math.imul(a ^ c, 0x01000193); b = Math.imul(b ^ c, 0x5BD1E995); b ^= b >>> 15; }
  const hex = v => ('0000000' + (v >>> 0).toString(16)).slice(-8);
  return hex(a) + hex(b);
}
function records(key, text){
  if (!KINDS[key]) return 1;
  let v = null; try { v = JSON.parse(text); } catch (e) { return 0; }
  return !v || typeof v !== 'object' || Array.isArray(v) !== (KINDS[key] === 'list') ? 0 : Object.keys(v).length;
}
/* ask(method): a bridge call that is answered later (a promise). Resolves with { same, differ, failures, at,
   favs, recents, places, other }, the last four as [here, in the copy]; or null if there was no usable answer. */
const check = ask => new Promise(done => {
  flush();
  const mine = Object.create(null);
  for (let i = 0; i < LS.length; i++) { const k = LS.key(i); if (k.indexOf(PRE) === 0) { const v = LS.getItem(k); mine[k] = [records(k, v), digest(v)]; } }
  const answer = ask('mirrorState');          // everything sent so far is written before it answers
  done(Promise.race([answer, new Promise(r => setTimeout(() => r(null), WAIT))]).then(st => {
    if (!st || !st.stores || typeof st.stores !== 'object') return null;
    const his = st.stores, has = (o, k) => Object.prototype.hasOwnProperty.call(o, k);
    const all = Array.from(new Set(Object.keys(mine).concat(Object.keys(his))));
    const differ = all.filter(k => !(k in mine) || !has(his, k) || mine[k][0] !== his[k][0] || mine[k][1] !== his[k][1]).length;
    const pair = k => [k in mine ? mine[k][0] : 0, has(his, k) ? his[k][0] : 0];
    const main = ['bitik.fav.v1', 'bitik.recent.v1', 'bitik.pos.v1'], rest = o => Object.keys(o).filter(k => main.indexOf(k) < 0).length;
    return { same: !differ, differ: differ, failures: st.failures || 0, at: st.snapshot || 0,
      favs: pair(main[0]), recents: pair(main[1]), places: pair(main[2]), other: [rest(mine), rest(his)] };
  }));
});
window.BitikMirror = { check: check, digest: digest };
})();
