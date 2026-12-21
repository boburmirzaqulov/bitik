'use strict';
/* A stand-in for the Android side, closer to the phone than app.js's FAKE_BRIDGE: files are handed to the page the
   way the phone does (a token, served at /__file/<token>, with a content:// address, so they enter the recent list
   and can become favourites), favAdd answers like a lasting reference, and the home page pictures (thumbPut / Drop /
   Clear / List, /__thumb/<id>) are kept here in Node with the same checks MainActivity makes, so a test can see
   every call and the bytes the page sent. */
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
    thumbList(cbId) { nat('list').then(r => cb(cbId, r)); }
  };
  window.__natFiles = files;
  window.BitikAndroid = new Proxy(own, { get: (t, k) => k in t ? t[k] : () => {} });
})();`;

/**
 * Opens index.html with the stand-in (opts as app.open, plus quiet: true to leave thumbPut unanswered).
 * Returns { page, calls, store, open(file), put(id, bytes, ageS) }:
 *   calls  every thumb call in order: ['put', id, b64Length, answer] / ['drop', ids] / ['clear'] / ['list']
 *   store  Map id -> { bytes, t } (what is "on disk")
 *   open   hands a sample file to the page as the phone would (opts: name, uri, wait); resolves with its key
 *          (name|size) once the viewer has drawn it
 */
async function openNative(browser, opts = {}) {
  const calls = [], store = new Map(), files = new Map();
  const page = await app.open(browser, 'index.html', { ...opts, seed: BRIDGE + (opts.seed || '') });
  await page.exposeBinding('__nat', (src, op, a, b) => {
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
  return { page, calls, store, open, put };
}

module.exports = { openNative, MIME };
