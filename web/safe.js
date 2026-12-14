/* Bitik link & markup guard.
   Documents are untrusted: a .docx/.pptx/Word-HTML file can carry javascript: links, inline event
   handlers, SVG tricks or links back into the app itself. This file is loaded first on every page and
   1) cleans every element that is added to the page (whatever library rendered it),
   2) checks every link tap: the app's own links work; links inside a document may only scroll (#...)
      or go to http(s)/mailto/tel through the native side, which asks the user before leaving the app.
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

window.BitikSafe = { classify, clean, cleanHtml, openExternal };
})();
