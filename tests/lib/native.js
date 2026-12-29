'use strict';
/* A stand-in for the Android side, closer to the phone than app.js's FAKE_BRIDGE: files are handed to the page the
   way the phone does (a token, served at /__file/<token>, with a content:// address, so they enter the recent list
   and can become favourites), favAdd answers like a lasting reference, and the home page pictures (thumbPut / Drop /
   Clear / List, /__thumb/<id>) are kept here in Node with the same checks AppFiles makes, so a test can see
   every call and the bytes the page sent. So is the store of the lists and settings (storeOpen / Set / Remove / Get / State): a plain
   model of :core:data's PageStore, whose own tests are in core/data/src/test. Its answers are awaited by the page's script as on
   the phone: a request that blocks. */
const fs = require('fs');
const path = require('path');
const app = require('./app');

const ID = /^[0-9a-f]{24}$/;
const MAX = 80 * 1024, B64_MAX = Math.ceil(MAX / 3) * 4 + 16;
const MIME = { pdf: 'application/pdf', docx: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document', doc: 'application/msword', xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', txt: 'text/plain', json: 'application/json', jpg: 'image/jpeg', png: 'image/png', svg: 'image/svg+xml', pptx: 'application/vnd.openxmlformats-officedocument.presentationml.presentation', rtf: 'application/rtf', odt: 'application/vnd.oasis.opendocument.text' };

const BRIDGE = `(() => {
  const files = {}, nat = (...a) => window.__nat ? window.__nat(...a) : new Promise(() => {}), cb = (id, v) => setTimeout(() => window.bitikCb && window.bitikCb(id, JSON.stringify(v)), 5);
  const ask = (...a) => { if (window.__leaving) return ''; const x = new XMLHttpRequest(); x.open('POST', '/__store', false); x.send(JSON.stringify(a)); return x.responseText; };
  const own = {
    favAdd(token, id) { const f = files[token]; cb(id, f ? { uri: f.uri, name: f.name, mime: f.mime, size: f.size, copied: false } : { error: 'gone' }); },
    favCheck(json, id) { cb(id, JSON.parse(json).map(() => true)); },
    openUri(uri) { const f = Object.values(files).find(x => x.uri === uri); return f ? JSON.stringify({ token: f.token, url: '/__file/' + f.token, name: f.name, mime: f.mime, size: f.size, uri }) : ''; },
    thumbPut(id, b64, cbId) { nat('put', id, b64).then(r => cb(cbId, r)); },
    thumbDrop(ids) { nat('drop', ids); },
    thumbClear() { nat('clear'); },
    thumbList(cbId) { nat('list').then(r => cb(cbId, r)); },
    storeOpen(said) { return ask('open', said); },
    storeSet(key, old, text) { return ask('set', key, old, text); },
    storeRemove(key, old) { return ask('set', key, old, null); },
    storeGet(key) { return ask('get', key); },
    storeState(cbId) { (window.__asked = window.__asked || []).push(cbId); const a = ask('state'); if (a) cb(cbId, JSON.parse(a)); }
  };
  window.__natFiles = files;
  window.BitikAndroid = new Proxy(own, { get: (t, k) => k in t ? t[k] : () => {} });
})();`;

const LISTS = ['bitik.recent.v1', 'bitik.fav.v1'], MAPS = ['bitik.pos.v1', 'bitik.thumbs.v1'], GONE = 'bitik.fav.gone';
const KEYS = [...LISTS, ...MAPS, GONE, 'bitik.lang', 'bitik.theme', 'bitik.night', 'bitik.awake', 'bitik.thumbs', 'bitik.read', 'bitik.readsize', 'bitik.fullHint'];          // WebKeys.ALL
const LANGS = ['uz', 'uzc', 'kaa', 'ru', 'en'];
/** The records of a text by what tells them apart; null if it cannot be read or not all of it. */
function records(key, text) {
  let v = null; try { v = JSON.parse(text || (LISTS.includes(key) || key === GONE ? '[]' : '{}')); } catch { return null; }
  if (!v || typeof v !== 'object' || Array.isArray(v) === MAPS.includes(key)) return null;
  const all = Array.isArray(v) ? v.map(x => [key === GONE ? x : x && x.uri, x]) : Object.entries(v);
  return all.every(([id, x]) => id && x) ? new Map(all) : null;
}
const textOf = (key, m) => key === GONE && !m.size ? null : JSON.stringify(MAPS.includes(key) ? Object.fromEntries(m) : [...m.values()]);
/** What the store takes from a text that cannot be read as a whole: the records before the damage (JsonText.readable). */
function healed(key, text) {
  if (!text || records(key, text)) return text;
  const list = LISTS.includes(key) || key === GONE, isGood = x => x && (LISTS.includes(key) ? x.uri : true);
  for (let end = text.length; end > 0; end = Math.max(text.lastIndexOf('}', end - 1), text.lastIndexOf('"', end - 1), 0)) {
    for (const close of ['', list ? ']' : '}']) {
      let v = null; try { v = JSON.parse(text.slice(0, end + (close ? 1 : 0)) + close); } catch { continue; }
      if (v && typeof v === 'object' && Array.isArray(v) === list) return JSON.stringify(list ? v.filter(isGood) : Object.fromEntries(Object.entries(v).filter(([, x]) => isGood(x))));
    }
  }
  return list ? '[]' : '{}';
}
/** The records of the text put beside that the good one has not; the newest first, as the store merges them. */
function withMissing(key, text, bad) {
  const has = records(key, text), more = [...records(key, healed(key, bad))].filter(([id]) => !has.has(id));
  if (!more.length) return text;
  const all = new Map([...has, ...more]);
  return textOf(key, LISTS.includes(key) ? new Map([...all].sort((a, b) => (b[1].t || 0) - (a[1].t || 0))) : all);
}
const isRecords = key => LISTS.includes(key) || MAPS.includes(key) || key === GONE;
/** What PageStore answers, without its finer rules (Merge.kt): data (Map key -> { r, t }), calls (all of them, in order, as [op, ...arguments]), moved.
 *  Knobs: ready = false: the store does not answer in time; refuse: every change is refused; silent: storeState never answers;
 *  speaks: the language when none is chosen, whatever the page heard of the phone;
 *  onState(answer) may change what Diagnostika is told; navigator: what the pages say of the phone's language. */
class Store {
  constructor() { this.data = new Map(KEYS.map(k => [k, { r: 0, t: null }])); this.calls = []; this.moved = false; this.ready = true; this.refuse = false; this.silent = false; this.onState = x => x; this.pages = new Set(); }
  text(key) { return this.data.get(key).t; }
  /** Changed by somebody who is no page: a native screen. The pages are told as StoreHost does. */
  async put(key, text) { this.data.set(key, { r: this.data.get(key).r + 1, t: text }); await this.tell([key]); }
  async tell(keys, but) {
    const list = Object.fromEntries(keys.map(k => [k, this.data.get(k).r]));
    for (const p of this.pages) if (p !== but && !p.isClosed()) await p.evaluate(l => { if (window.BitikStore) BitikStore.changed(l); }, list).catch(() => {});
  }
  handle(page, op, a, b, c) {
    this.calls.push([op, a, b, c].filter(x => x !== undefined));
    if (![a, b].every(x => x === undefined || typeof x === 'string')) throw new Error('the bridge takes strings: ' + op);
    if (op === 'open') {
      const said = JSON.parse(a), lang = l => { const s = LANGS.includes(l) ? l : (this.navigator = said.lang).toLowerCase(); return LANGS.includes(l) ? l : this.speaks || (s.startsWith('uz-cyrl') ? 'uzc' : ['kaa', 'ru', 'en'].find(x => s.startsWith(x)) || 'uz'); };
      for (const k of Object.keys(said.values || {})) if (!KEYS.includes(k)) throw new Error('none of the store\'s business: ' + k);
      const page = said.values || {}, own = page['bitik.lang'];
      if (!this.ready || (!this.moved && !said.values)) return JSON.stringify({ lang: lang(own && own[1]) });
      for (const k of KEYS) {
        const has = this.data.get(k), p = page[k];
        if (!this.moved) {
          let t = p ? p[1] : has.t; const bad = said.bad[k];
          if (isRecords(k)) { t = healed(k, t); if (bad) t = withMissing(k, t, bad); }
          this.data.set(k, { r: has.r + 1, t }); if (bad) (this.bad = this.bad || {})[k] = bad;
        } else if (p && p[0] >= has.r && p[0] > 0 && p[1] !== has.t) this.data.set(k, { r: p[0] + 1, t: isRecords(k) ? textOf(k, new Map([...records(k, p[1]), ...records(k, has.t)])) : p[1] });
      }
      this.moved = true;
      return JSON.stringify({ lang: lang(this.text('bitik.lang')), values: Object.fromEntries([...this.data].map(([k, v]) => [k, [v.r, v.t]])) });
    }
    if (op === 'set') {
      if (!KEYS.includes(a)) throw new Error('refused by the native side: ' + a);
      if (this.refuse || (c !== null && isRecords(a) && !records(a, c))) return 'no';
      const has = this.data.get(a); let t = c;
      if (isRecords(a)) {
        const now = records(a, has.t), old = records(a, b) || new Map(), next = records(a, c);
        for (const id of old.keys()) if (!next.has(id)) now.delete(id);
        const news = [...next].filter(([id, x]) => JSON.stringify(old.get(id)) !== JSON.stringify(x)), added = news.filter(([id]) => !now.has(id));
        for (const [id, x] of news) if (now.has(id)) now.set(id, x);
        t = has.t === (b || null) ? c : c === null && !now.size ? null : textOf(a, new Map([...added, ...now]));
      }
      if (t !== has.t) { this.data.set(a, { r: has.r + 1, t }); if (this.moved) setTimeout(() => this.tell([a], page), 0); }
      const v = this.data.get(a);
      return !this.moved || !this.ready ? '' : v.t === c ? `[${v.r}]` : JSON.stringify([v.r, v.t]);
    }
    if (op === 'get') { const v = this.data.get(a); return this.moved ? JSON.stringify([v.r, v.t]) : ''; }
    if (this.silent) return '';
    const n = k => { const m = records(k, this.text(k)); return [m ? m.size : 0, m ? m.size : 0]; }, other = KEYS.filter(k => !LISTS.includes(k) && k !== MAPS[0] && this.text(k) !== null).length;
    return JSON.stringify(this.onState(!this.moved ? {} : { differ: 0, failures: 0, favs: n(LISTS[1]), recents: n(LISTS[0]), places: n(MAPS[0]), other: [other, other] }));
  }
}

/** Opens a document that has the address of [entry], a favourite or a recent file, and takes a row of its ⋮ menu: 'fav' (star or unstar) or 'name'. That is how this page changes
 *  the lists; the home page is native. */
async function fromMenu(page, entry, row) {
  await page.evaluate(uri => window.bitikIncoming(JSON.stringify({ url: 'data:text/plain,salom', name: 'a.txt', mime: 'text/plain', size: 5, uri, token: '0123456789abcdef' })), entry.uri);
  await page.waitForFunction(() => !document.querySelector('#viewer').hidden && !document.querySelector('#vbody .loading') && document.querySelector('#vName').textContent);
  await page.click('#moreBtn'); await page.click(`.vs-row[data-row="${row}"]`);
}
/** Back until no document is on the page. */
async function leave(page) { while (await page.evaluate(() => !document.querySelector('#viewer').hidden)) { await page.evaluate(() => window.bitikBack()); await page.waitForTimeout(250); } }

/**
 * Opens index.html with the stand-in (opts as app.open, plus quiet: true to leave thumbPut unanswered).
 * Returns { page, calls, store, lib, open(file), put(id, bytes, ageS) }:
 *   calls  every thumb call in order: ['put', id, b64Length, answer] / ['drop', ids] / ['clear'] / ['list']
 *   store  Map id -> { bytes, t } (what is "on disk")
 *   lib    the store of the lists and settings (class Store); opts.lib: one that is there already, opts.context: another page beside it; opts.disk: [[id, bytes, ageS]]: pictures
 *          that are on the disk before the page asks
 *   open   hands a sample file to the page as the phone would (opts: name, uri, wait, external: another app sent it); resolves with its key
 *          (name|size) once the viewer has drawn it
 */
async function openNative(browser, opts = {}) {
  const calls = [], store = new Map((opts.disk || []).map(([id, bytes, ageS]) => [id, { bytes, t: Date.now() - ageS * 1000 }])), files = new Map(), lib = opts.lib || new Store();
  const nat = (src, op, a, b, c) => {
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
  };
  // before the page: its first call comes from its first script
  const before = async ctx => {
    await ctx.exposeBinding('__nat', nat);
    await ctx.route(app.BASE + '__store', route => {
      const p = route.request().frame().page(); lib.pages.add(p);
      let body = ''; try { body = lib.handle(p, ...JSON.parse(route.request().postData())); } catch (e) { p.errors && p.errors.push('store: ' + e.message); }
      route.fulfill({ status: 200, body, headers: { 'content-type': 'text/plain; charset=utf-8' } });
    });
    await ctx.route(/^https:\/\/appassets\.androidplatform\.net\/__(file|thumb)\//, route => {
      const u = new URL(route.request().url()), [, kind, id] = u.pathname.split('/');
      if (kind === '__thumb') {
        const v = ID.test(id) && store.get(id);
        return v ? route.fulfill({ status: 200, body: v.bytes, headers: { 'content-type': v.bytes[0] === 0xFF ? 'image/jpeg' : 'image/webp', 'cache-control': 'no-store', 'x-content-type-options': 'nosniff' } }) : route.fulfill({ status: 404, body: '' });
      }
      const f = files.get(id);
      return f ? route.fulfill({ status: 200, body: fs.readFileSync(f), headers: { 'content-type': MIME[path.extname(f).slice(1)] || 'application/octet-stream' } }) : route.fulfill({ status: 404, body: '' });
    });
  };
  const page = await app.open(browser, 'index.html', { ...opts, before, seed: BRIDGE + (opts.seed || '') });
  // a request of the page's script that is still being answered when the page is left can stop the browser for good: the last thing the old page does is to ask no more
  for (const go of ['reload', 'goto']) { const real = page[go].bind(page); page[go] = async (...a) => { await page.evaluate(() => { window.__leaving = true; }); return real(...a); }; }
  let n = 0;
  async function open(file, { wait = true, name, uri, external = false } = {}) {
    const p = app.sample(file), token = (++n).toString(16).padStart(16, '0'), nm = name || file, ext = path.extname(file).slice(1);
    files.set(token, p);
    const f = { token, name: nm, mime: MIME[ext] || 'application/octet-stream', size: fs.statSync(p).size, uri: uri || 'content://test.files/document/' + token };
    await page.evaluate(([f, external]) => { window.__natFiles[f.token] = f; const g = { ...f, url: '/__file/' + f.token }; if (external) window.bitikIncoming(JSON.stringify({ ...g, external })); else window.bitikPicked(JSON.stringify(g)); }, [f, external]);
    if (wait) await page.waitForFunction(() => { const v = document.querySelector('#vbody'); return v && v.firstChild && !v.querySelector('.loading') && !document.querySelector('#viewer').hidden; }, null, { timeout: 30000 });
    return f.name + '|' + f.size;
  }
  /** a file "on disk" without the page having made it (index/file mismatch tests) */
  const put = (id, bytes, ageS = 0) => store.set(id, { bytes, t: Date.now() - ageS * 1000 });
  return { page, calls, store, lib, open, put };
}

module.exports = { openNative, fromMenu, leave, Store, MIME, KEYS };
