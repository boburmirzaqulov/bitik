/* The page's side of the native bars over a document (docs/native-migration.md, phase 3, "Xabarlar"). tests/fixtures/viewer.tsv is where both sides meet: the limits, the shape
   of everything that is said, an example of every command.
   The document stays on the page; its bars, menu, windows and toasts are native. So the page says what is there to be shown (viewerFacts and the others below) and does what it is
   told (window.bitikViewer). It is the native side that asks for that: nativeViewer() is "all" (every bar is native), "parts" (only the menu, the windows and the toasts are: a file that
   another app sent), or anything else, and then nothing of this is there and the page is what it was.
   Each document has a number, me.no: what is said names it, and what comes back for another one does nothing. */
(function(){
'use strict';
const MAX = { name: 300, title: 300, tag: 5, token: 300, sheet: 100, sheets: 1000, piece: 100, meta: 12, values: 4, value: 300, pages: 1e6, says: 4, about: 40, aboutName: 100, aboutValue: 300 };
const ROWS = ['find', 'rot', 'land', 'night', 'fav', 'name', 'save'];          // those that the page speaks for
const HOLD_MS = 400, PAGE_MS = 300, FRAME_MS = 250;

/* never half of a character */
function cut(v, max){ const s = String(v == null ? '' : v); if (s.length <= max) return s; const c = s.charCodeAt(max - 1); return s.slice(0, c >= 0xD800 && c < 0xDC00 ? max - 1 : max); }
/* what goes into a sentence: numbers stay numbers */
const cutVars = vars => Object.fromEntries(Object.entries(vars || {}).slice(0, MAX.values).map(([k, v]) => [k, typeof v === 'number' ? v : cut(v, MAX.value)]));

/* page: what it needs of the page (index.html says what). null: there are no native bars. */
window.BitikViewerBars = function(native, page){
  let mode = ''; try { mode = native && native.nativeViewer ? native.nativeViewer() : ''; } catch (e) { page.log('bridge.nativeViewer', e); }
  if (mode !== 'all' && mode !== 'parts') return null;
  const all = mode === 'all', viewer = document.getElementById('viewer'), part = s => viewer.querySelector(s);
  const call = (method, ...args) => { try { native[method](...args); } catch (e) { page.log('bridge.' + method, e); } };

  /* ---------- the document ---------- */
  let last = '', frame = 0, late = 0, count = Date.now() - 1;          // count: a page that begins anew goes on above the numbers of the one before
  let asked = null, questions = 0;
  /* a piece of text for the user: a key with what goes into it, or what is the same in every language */
  const piece = p => typeof p === 'string' ? cut(p, MAX.piece) : [p.key, cutVars(p.vars)];
  function tell(me, isNew){
    const f = page.facts(me, isNew), said = {
      look: f.look, token: f.token.length > MAX.token ? '' : f.token, full: f.full, tag: cut(f.tag, MAX.tag), fam: f.fam, name: cut(f.name, MAX.name), title: cut(f.title, MAX.title),
      meta: f.meta.slice(0, MAX.meta).map(piece),
      edit: f.edit, rows: ROWS.filter(id => f.rows.includes(id)), on: ROWS.filter(id => f.on.includes(id)), pages: Math.min(f.pages, MAX.pages),
      foot: !f.foot ? null : f.foot.seg ? { seg: f.foot.seg } : { tabs: f.foot.tabs.slice(0, MAX.sheets).map(n => cut(n, MAX.sheet)), at: Math.min(f.foot.at, MAX.sheets - 1) },
      read: f.read, place: !f.place.says ? { is: f.place.is } : { is: f.place.is, says: f.place.says.slice(0, MAX.says).map(piece), size: cut(f.place.size, MAX.piece), acts: f.place.acts },
      ask: asked && asked.me === me ? { no: asked.no, q: asked.q, of: asked.of } : null
    }, json = JSON.stringify(said);
    if (json === last && !isNew) return;
    last = json; call('viewerFacts', me.no, json);
  }
  function send(){ cancelAnimationFrame(frame); clearTimeout(late); frame = late = 0; const me = page.doc(); if (me && me.no) tell(me, false); }
  /* once in a frame, however much has changed. There are no frames while the app is out of sight or this page is covered: then a timer does it. */
  function changed(){ if (!late) { frame = requestAnimationFrame(send); late = setTimeout(send, FRAME_MS); } }
  // "Oçilmoqda…", a password, a card or the document: all of them come and go as children of #vbody
  new MutationObserver(changed).observe(part('#vbody'), { childList: true });

  /* ---------- toasts ----------
     Each of them, a key and its values. In "parts" one that is said while the document opens waits until the document is drawn: the native side would begin to make its views for it in the
     middle of the opening. Not after the user has used a native window: the views are there, and it is the answer to a tap. And never one with an undo: what it would bring back is deleted
     a while after the tap, whenever the toast comes. Those that wait go before it, so the order stays. */
  let toasts = 0, held = null; const undos = new Map();
  function say(m, undo, ms, wide){
    if (undo) letGo();
    if (held) { held.push([m, undo, ms, wide]); return; }
    const no = ++toasts, text = typeof m === 'string' ? { key: m } : m, time = ms || 3000;
    if (undo) { undos.set(no, undo); setTimeout(() => undos.delete(no), time + 400); }          // what it would bring back is deleted soon after
    call('viewerSay', no, text.key, JSON.stringify(cutVars(text.vars)), undo ? 'undo' : '', time, !!wide);
  }
  function letGo(){ const list = held; held = null; if (list) for (const t of list) say(...t); }

  /* ---------- the room under the bars ----------
     The page's own bars stay where they are, unseen: so an empty strip has the height that the CSS gives it before anybody has measured, and the text stands where it always stood. The native
     side says the height of its own; it counts only when it differs by more than a pixel, or the text would move a little with each document. 0: there is nothing to say of that bar.
     Whoever makes a strip appear calls fit() in the same step. The observer is there for what nobody thought of: a height that is changed while it reports makes Chromium throw "ResizeObserver
     loop…" at the window, and the user's journal of errors gets it. For the same reason a strip whose bar was measured has its height written down also when it is right: then a long
     number of finds or a turned phone does not change it, and the native side says what its bar has become. */
  const strips = [['top', part('.v-top')], ['find', part('.findbar')], ['foot', part('.vfoot')]];
  let room = {};
  function fit(){
    const photo = viewer.classList.contains('photo'), todo = [];          // over a photo the bar takes no room
    for (const [id, el] of strips) {
      const h = el.getBoundingClientRect().height; if (!h || photo && id === 'top' || !(room[id] > 0)) continue;
      if (Math.abs(h - room[id]) > 1) todo.push([el, room[id]]); else if (!el.style.height) el.style.height = h + 'px';
    }
    if (todo.length) page.keepPlace(() => { for (const [el, h] of todo) el.style.height = h + 'px'; }, true);
    const me = page.doc(), end = me && me.read && part('#vbody > .zwrap'), more = end && room.read > 0 ? room.read + 'px' : '';          // the last line can be read above the reading buttons
    if (end && end.style.marginBottom !== more) end.style.marginBottom = more;
  }
  if (all) {
    const css = document.createElement('style');
    css.textContent = '#viewer>.v-top,#viewer>.findbar,#viewer>.vfoot{visibility:hidden}#viewer>.rdbar{display:none}';
    document.head.appendChild(css);
    const ro = new ResizeObserver(fit); for (const [, el] of strips) ro.observe(el);
    // letters of another size: the strips have the height that the CSS gives them now, but for a bar that was measured. When that has changed too, the native side says so
    document.addEventListener('bitik:text', () => page.keepPlace(() => { for (const [, el] of strips) el.style.height = ''; fit(); }, true));
  } else part('#moreBtn').removeAttribute('aria-expanded');          // the menu is not this page's

  /* ---------- what the page is told ---------- */
  let seq = 0;
  const DO = {
    __proto__: null,
    full: (me, on) => page.setFull(!!on),
    page: (me, n) => { if (me.goPage && n >= 1 && n <= me.pageCount) me.goPage(Math.floor(n)); },
    row: (me, id) => { if (id === 'unfav') page.unfav(me); else if (id === 'rot' || id === 'save' || id === 'edit' || id === 'find' && !all) page.row(id); },
    night: (me, on) => page.night(!!on),
    name: (me, v) => page.name(me, v.as === 'add', String(v.text)),
    foot: (me, id) => { if (me.foot && me.foot.tap) me.foot.tap(id); },
    tab: (me, i) => { if (me.foot && me.foot.tab) me.foot.tab(i); },
    read: (me, v) => { if (!me.read) return; if (v.mode === 'read' || v.mode === 'page') me.read.mode(v.mode); else if (v.step) me.read.step(v.step < 0 ? -1 : 1); },
    zoom: (me, by) => page.zoom(by > 0 ? 1.25 : by < 0 ? 1 / 1.25 : 0),
    answer: (me, v) => {
      const a = asked; if (!a || a.me !== me || a.no !== v.no || v.value !== 'keep' && !Object.prototype.hasOwnProperty.call(a.answers, v.value)) return;
      asked = null; changed(); const f = a.answers[v.value]; if (f) f();
    },
    leave: () => page.leave(),
    facts: () => page.about().slice(0, MAX.about).map(([k, v]) => [cut(k, MAX.aboutName), cut(v, MAX.aboutValue)]),
    ...(all && {
      find: (me, v) => { seq = v.seq; page.find(String(v.text)); fit(); },
      step: (me, by) => page.step(by < 0 ? -1 : 1),
      findEnd: () => page.findEnd()
    })
  };
  /* false: d is not the document that is here. "room" and "undo" are about none. */
  window.bitikViewer = (d, what, value) => {
    try {
      if (what === 'room') { if (all && value) { room = value; if (!(room.foot > 0)) part('.vfoot').style.height = ''; fit(); } return all; }
      if (what === 'undo') { letGo(); const f = undos.get(value); undos.delete(value); if (f) f(); return !!f; }
      const me = page.doc(); if (!me || me.no !== d || !DO[what]) return false;
      if (what === 'row' || what === 'name') letGo();          // from a native window
      const out = DO[what](me, value); return what === 'facts' ? out : true;
    } catch (e) { page.log('viewer.' + String(what).slice(0, 10), e); return false; }
  };

  const key = k => { const me = page.doc(); if (me) call('viewerKey', me.no, k); };
  /* Escape that nobody here has a use for is Back, and that has one owner, who knows of the native windows */
  addEventListener('keydown', e => {
    if (e.key !== 'Escape' || e.defaultPrevented || !page.doc() || document.querySelector('.dlg-back') || e.target.id === 'cellIn') return;
    e.preventDefault(); if (!e.repeat) key('escape');          // held, it would close one thing after another
  });

  const tellPage = (me, no, moving) => { if (page.doc() === me) call('viewerPage', me.no, no, moving); };
  return {
    all, changed, say, key,
    /* the page has brought strips back by itself (full screen ends) */
    fit(){ if (all) fit(); },
    /* before anything else is said of it, and at once: the native side shows the page when it hears documentIsShown */
    opened(me){ me.no = ++count; asked = null; seq = 0; if (!all) held = held || [];
      if (all) { room = { ...room, foot: 0 }; part('.vfoot').style.height = ''; }          // under this one it is another bar; the native side says so too, but only when it has drawn that
      tell(me, true); if (all) fit(); },
    /* the document, or a card in its place, is on the page: it is on the screen with the next frame but one */
    drawn(me){
      changed(); if (all) fit(); if (!held) return;
      let done = false; const go = () => { if (!done && page.doc() === me) { done = true; letGo(); } };
      requestAnimationFrame(() => requestAnimationFrame(go)); setTimeout(go, HOLD_MS);
    },
    closed(){ asked = null; held = null; },
    ask(me, q, of, answers, then){ asked = { me, no: ++questions, q, of, answers, then }; changed(); },
    asked: () => asked,
    askEnds(){ if (asked) { asked = null; changed(); } },
    dropUndo(){ undos.clear(); },          // Home offers it now
    tap(me){ if (page.doc() === me) call('viewerTap', me.no); },
    found(state, at, n){ const me = page.doc(); if (all && me) call('viewerFound', me.no, seq, state, at, n); },
    page: tellPage,
    /* "7 / 12" is native: only the number is here. While pages move under a finger it is said again now and then, so that the sign stays as long as they do. */
    pages(me, total){
      let k = 1, said = 0, t = 0, again = false;
      const move = () => { said = k; again = false; clearTimeout(t); t = setTimeout(() => { t = 0; if (again) move(); }, PAGE_MS); tellPage(me, k, true); };
      return { total, get no(){ return k; }, text: () => `${k} / ${total}`, label(){}, set(p){ k = p; }, show(){ if (k !== said || !t) move(); else again = true; }, remove(){ clearTimeout(t); } };
    }
  };
};
})();
