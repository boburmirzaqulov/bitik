'use strict';
/* A stand-in for the Android side, closer to the phone than app.js's FAKE_BRIDGE: files are handed to the page the
   way the phone does (a token, served at /__file/<token>, with a content:// address, so they enter the recent list
   and can become favourites), favAdd answers like a lasting reference, and the home page pictures (thumbPut / Drop /
   Clear / List, /__thumb/<id>) are kept here in Node with the same checks AppFiles makes, so a test can see
   every call and the bytes the page sent. So is the native copy of localStorage (mirrorSnapshot / Set / Remove / State):
   a plain model of :core:data's MirrorStore, whose own tests are in core/data/src/test. */
const fs = require('fs');
const path = require('path');
const app = require('./app');

const ID = /^[0-9a-f]{24}$/;
const MAX = 80 * 1024, B64_MAX = Math.ceil(MAX / 3) * 4 + 16;
const MIME = { pdf: 'application/pdf', docx: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document', doc: 'application/msword', xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', txt: 'text/plain', json: 'application/json', jpg: 'image/jpeg', png: 'image/png', svg: 'image/svg+xml', pptx: 'application/vnd.openxmlformats-officedocument.presentationml.presentation', rtf: 'application/rtf', odt: 'application/vnd.oasis.opendocument.text' };

const BRIDGE = `(() => {
  const files = {}, nat = (...a) => window.__nat ? window.__nat(...a) : new Promise(() => {}), cb = (id, v) => setTimeout(() => window.bitikCb && window.bitikCb(id, JSON.stringify(v)), 5);
  const own = {
    favAdd(token, id) { const f = files[token]; cb(id, f ? { uri: f.uri, name: f.name, mime: f.mime, size: f.size, copied: false } : { error: 'gone' }); },
    favCheck(json, id) { cb(id, JSON.parse(json).map(() => true)); },
    openUri(uri) { const f = Object.values(files).find(x => x.uri === uri); return f ? JSON.stringify({ token: f.token, url: '/__file/' + f.token, name: f.name, mime: f.mime, size: f.size, uri }) : ''; },
    thumbPut(id, b64, cbId) { nat('put', id, b64).then(r => cb(cbId, r)); },
    thumbDrop(ids) { nat('drop', ids); },
    thumbClear() { nat('clear'); },
    thumbList(cbId) { nat('list').then(r => cb(cbId, r)); },
    // the real ones take strings and return at once; what the queue behind them does, the page never sees
    mirrorSnapshot(values) { nat('mirror', 'snapshot', values); },
    mirrorSet(key, text) { nat('mirror', 'set', key, text); },
    mirrorRemove(key) { nat('mirror', 'remove', key); },
    mirrorState(cbId) { (window.__asked = window.__asked || []).push(cbId); nat('mirror', 'state').then(r => { if (r) cb(cbId, r); }); }
  };
  window.__natFiles = files;
  window.BitikAndroid = new Proxy(own, { get: (t, k) => k in t ? t[k] : () => {} });
})();`;

/* the fingerprint as :core:data computes it (Digest.kt), written once more on purpose: the page's own is under test */
function digest(text) {
  let a = 0x811C9DC5, b = 0x1B873593;
  for (let i = 0; i < text.length; i++) { const c = text.charCodeAt(i); a = Math.imul(a ^ c, 0x01000193); b = Math.imul(b ^ c, 0x5BD1E995); b ^= b >>> 15; }
  return [a, b].map(v => (v >>> 0).toString(16).padStart(8, '0')).join('');
}
const LISTS = ['bitik.recent.v1', 'bitik.fav.v1'], MAPS = ['bitik.pos.v1', 'bitik.thumbs.v1'];
const COPIED = [...LISTS, ...MAPS, 'bitik.lang', 'bitik.theme', 'bitik.night', 'bitik.awake', 'bitik.thumbs', 'bitik.read', 'bitik.readsize', 'bitik.fullHint', 'bitik.fav.gone'];          // WebKeys.ALL
function recordsOf(key, text) {
  if (!LISTS.includes(key) && !MAPS.includes(key)) return 1;
  try { const v = JSON.parse(text); return v && typeof v === 'object' && Array.isArray(v) === LISTS.includes(key) ? Object.keys(v).length : 0; } catch { return 0; }
}
/** What MirrorStore keeps: data (Map key -> text), calls (in order, with their arguments), lastSnapshot, failures.
 *  drop(call) -> true loses a call on its way, as a process killed at that moment does; silent: mirrorState never answers. */
class Mirror {
  constructor() { this.data = new Map(); this.calls = []; this.lastSnapshot = 0; this.failures = 0; this.drop = () => false; this.silent = false; }
  handle(op, a, b) {
    const call = [op, a, b].filter(x => x !== undefined);
    if (op !== 'state') this.calls.push(call);
    if (op !== 'state' && this.drop(call)) return null;
    // a call the real side would refuse is a mistake of the page: it shows up as an unhandled rejection in page.errors
    if (![a, b].every(x => x === undefined || typeof x === 'string')) throw new Error('the bridge takes strings: ' + op);
    const known = k => { if (!COPIED.includes(k)) throw new Error('refused by the native side: ' + k); return k; };
    if (op === 'set') this.data.set(known(a), b);
    if (op === 'remove') this.data.delete(known(a));
    if (op === 'snapshot') { this.data = new Map(Object.entries(JSON.parse(a)).map(([k, v]) => [known(k), v])); this.lastSnapshot = Date.now(); }
    if (op !== 'state' || this.silent) return null;
    return { stores: Object.fromEntries([...this.data].map(([k, v]) => [k, [recordsOf(k, v), digest(v)]])), snapshot: this.lastSnapshot, failures: this.failures };
  }
}

/**
 * Opens index.html with the stand-in (opts as app.open, plus quiet: true to leave thumbPut unanswered).
 * Returns { page, calls, store, mirror, open(file), put(id, bytes, ageS) }:
 *   calls  every thumb call in order: ['put', id, b64Length, answer] / ['drop', ids] / ['clear'] / ['list']
 *   store  Map id -> { bytes, t } (what is "on disk")
 *   mirror the native copy of localStorage (class Mirror)
 *   open   hands a sample file to the page as the phone would (opts: name, uri, wait); resolves with its key
 *          (name|size) once the viewer has drawn it
 */
async function openNative(browser, opts = {}) {
  const calls = [], store = new Map(), files = new Map(), mirror = new Mirror();
  const page = await app.open(browser, 'index.html', { ...opts, seed: BRIDGE + (opts.seed || '') });
  await page.exposeBinding('__nat', (src, op, a, b, c) => {
    if (op === 'mirror') return mirror.handle(a, b, c);
    if (op === 'put') {
      let r;
      if (typeof a !== 'string' || !ID.test(a) || typeof b !== 'string' || !b || b.length > B64_MAX) r = { error: 'bad' };
      else {
        const bytes = Buffer.from(b, 'base64');
        const jpeg = bytes[0] === 0xFF && bytes[1] === 0xD8 && bytes[2] === 0xFF, webp = bytes.slice(0, 4).toString('latin1') === 'RIFF' && bytes.slice(8, 12).toString('latin1') === 'WEBP';
        r = !bytes.length || bytes.length > MAX || !(jpeg || webp) ? { error: 'type' } : (store.set(a, { bytes, t: Date.now() }), { ok: true });
      }
      calls.push(['put', a, typeof b === 'string' ? b.length : -1, r]);
      return opts.quiet ? new Promise(() => {}) : r;
    }
    if (op === 'drop') { const ids = JSON.parse(a); calls.push(['drop', ids]); ids.forEach(id => store.delete(id)); return null; }
    if (op === 'clear') { calls.push(['clear']); store.clear(); return null; }
    if (op === 'list') { calls.push(['list']); return [...store].map(([id, v]) => [id, Math.round((Date.now() - v.t) / 1000)]); }
    return null;
  });
  await page.route(/^https:\/\/appassets\.androidplatform\.net\/__(file|thumb)\//, route => {
    const u = new URL(route.request().url()), [, kind, id] = u.pathname.split('/');
    if (kind === '__thumb') {
      const v = ID.test(id) && store.get(id);
      return v ? route.fulfill({ status: 200, body: v.bytes, headers: { 'content-type': v.bytes[0] === 0xFF ? 'image/jpeg' : 'image/webp', 'cache-control': 'no-store', 'x-content-type-options': 'nosniff' } }) : route.fulfill({ status: 404, body: '' });
    }
    const f = files.get(id);
    return f ? route.fulfill({ status: 200, body: fs.readFileSync(f), headers: { 'content-type': MIME[path.extname(f).slice(1)] || 'application/octet-stream' } }) : route.fulfill({ status: 404, body: '' });
  });
  // app.open has already loaded the page, before the binding existed: start it again so its start-up calls arrive
  await page.reload(); await page.waitForTimeout(500);
  let n = 0;
  async function open(file, { wait = true, name, uri } = {}) {
    const p = app.sample(file), token = (++n).toString(16).padStart(16, '0'), nm = name || file, ext = path.extname(file).slice(1);
    files.set(token, p);
    const f = { token, name: nm, mime: MIME[ext] || 'application/octet-stream', size: fs.statSync(p).size, uri: uri || 'content://test.files/document/' + token };
    await page.evaluate(f => { window.__natFiles[f.token] = f; window.bitikPicked(JSON.stringify({ ...f, url: '/__file/' + f.token })); }, f);
    if (wait) await page.waitForFunction(() => { const v = document.querySelector('#vbody'); return v && v.firstChild && !v.querySelector('.loading') && !document.querySelector('#viewer').hidden; }, null, { timeout: 30000 });
    return f.name + '|' + f.size;
  }
  /** a file "on disk" without the page having made it (index/file mismatch tests) */
  const put = (id, bytes, ageS = 0) => store.set(id, { bytes, t: Date.now() - ageS * 1000 });
  return { page, calls, store, mirror, open, put };
}

module.exports = { openNative, MIME, COPIED };
