/* Bitik link & markup guard.
   Documents are untrusted: a .docx/.pptx/Word-HTML file can carry javascript: links, inline event
   handlers or SVG tricks. This file is loaded first on every page and
   1) cleans every element that is added to the page (whatever library rendered it),
   2) checks every link tap: in-app links work, http(s)/mailto/tel go to the native side
      (which asks the user before leaving the app), everything else is blocked.
   The page's Content-Security-Policy is the outer wall; this is the inner one. */
(function(){
'use strict';
// browsers drop ASCII control characters and spaces inside URLs ("java\tscript:"), so do the same before checking
// invisible characters a browser ignores inside a URL (given as code points to keep this file plain ASCII)
const IGNORED = [[0x00, 0x20], [0x7f, 0x9f], [0xad, 0xad], [0x200b, 0x200f], [0x2028, 0x2029], [0xfeff, 0xfeff]];
const CTRL = new RegExp('[' + IGNORED.map(([a, b]) => String.fromCharCode(a) + '-' + String.fromCharCode(b)).join('') + ']', 'g');
const squash = v => String(v == null ? '' : v).replace(CTRL, '');
const EXT = /^(https?|mailto|tel):$/;

/* 'hash' | 'self' | 'ext' | 'bad' */
function classify(raw){
  const v = squash(raw);
  if (!v) return 'hash';
  if (v[0] === '#') return 'hash';
  let u; try { u = new URL(v, location.href); } catch { return 'bad'; }
  if (u.origin === location.origin && /^https?:$/.test(u.protocol)) return 'self';
  return EXT.test(u.protocol) ? 'ext' : 'bad';
}
const URLISH = /^(href|xlink:href|src|srcset|action|formaction|data|poster|background|lowsrc|dynsrc|ping|codebase|cite|longdesc|usemap|manifest|xml:base|to|from|values|by)$/;
const BADVAL = /^(javascript|vbscript|livescript|mocha):|^data:(text\/html|application\/(x-)?(javascript|ecmascript|xhtml)|image\/svg)/i;
// only sandbox="" iframes (no scripts, no navigation) may stay; the app uses one to show .html files
const DROP = 'iframe:not([sandbox=""]),frame,frameset,object,embed,applet,base,meta,portal';
// <script> is only stripped from markup that is still detached (imports, paste). In the live page the app's own
// scripts sit in <body>; foreign ones cannot run there anyway: innerHTML never executes scripts and the CSP
// allows nothing but the app's files and its hashed inline script.
const DROP_DETACHED = DROP + ',script';

function cleanEl(el){
  if (el.nodeType !== 1) return;
  for (const a of [...el.attributes]) {
    const n = a.name.toLowerCase();
    if (n.startsWith('on')) { el.removeAttribute(a.name); continue; }
    if (n === 'srcdoc' && !(el.localName === 'iframe' && el.getAttribute('sandbox') === '')) { el.removeAttribute(a.name); continue; }
    if (URLISH.test(n) || n.endsWith(':href')) {
      const v = squash(a.value);
      if (BADVAL.test(v)) { el.removeAttribute(a.name); continue; }
      if ((n === 'href' || n.endsWith(':href')) && /^(a|area)$/i.test(el.localName) && classify(a.value) === 'bad') el.removeAttribute(a.name);
    }
  }
  const ln = el.localName;
  if (ln === 'iframe' && el.getAttribute('sandbox') !== '') { el.remove(); return; }
  // SVG <animate>/<set> can rewrite href into javascript: after cleaning
  if ((ln === 'animate' || ln === 'set') && /href/i.test(el.getAttribute('attributeName') || '')) { el.remove(); return; }
  if (ln === 'a' || ln === 'area') { el.removeAttribute('target'); if (el.hasAttribute('href')) el.setAttribute('rel', 'noopener noreferrer'); }
}
function clean(root){
  if (!root || root.nodeType !== 1 && root.nodeType !== 11) return root;
  const drop = root.isConnected ? DROP : DROP_DETACHED;
  if (root.nodeType === 1 && root.matches(drop)) { root.remove(); return root; }
  root.querySelectorAll(drop).forEach(e => e.remove());
  if (root.nodeType === 1) cleanEl(root);
  root.querySelectorAll('*').forEach(cleanEl);
  return root;
}
/* string in, safe HTML string out (used by the editor for imports and paste) */
function cleanHtml(html){ const t = document.createElement('template'); t.innerHTML = html; clean(t.content); return t.innerHTML; }

/* 1) every element the page gains is cleaned */
new MutationObserver(ms => {
  for (const m of ms) {
    // <head> belongs to the app (its own scripts, styles, CSP); documents are rendered into <body>
    const inHead = n => !!(n.parentNode && (n.parentNode === document.head || n.parentNode.closest && n.parentNode.closest('head')));
    if (m.type === 'childList') m.addedNodes.forEach(n => { if (n.nodeType === 1 && !inHead(n)) clean(n); });
    else if (m.type === 'attributes' && m.target.nodeType === 1 && !m.target.closest('head')) cleanEl(m.target);
  }
}).observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['href', 'xlink:href', 'src', 'action', 'formaction', 'data', 'srcdoc', 'target', 'sandbox'] });

/* 2) every link tap is checked before any library sees it */
function openExternal(url){
  // the native WebViewClient intercepts this, shows the address and asks before opening another app
  try { location.assign(url); } catch {}
}
addEventListener('click', e => {
  const a = e.target && e.target.closest ? e.target.closest('a,area') : null;
  if (!a) return;
  const raw = a.getAttribute('href') != null ? a.getAttribute('href') : (a.getAttribute('xlink:href') != null ? a.getAttribute('xlink:href') : null);
  if (raw == null) return;
  if (a.hasAttribute('download') && /^blob:/i.test(squash(raw))) return;   // in-app "save" links
  const k = classify(raw);
  if (k === 'hash' || k === 'self') return;
  e.preventDefault(); e.stopImmediatePropagation();
  if (a.isContentEditable) return;                                          // in the editor a tap only places the caret
  if (k === 'ext') openExternal(new URL(squash(raw), location.href).href);
}, true);

window.BitikSafe = { classify, clean, cleanHtml, openExternal };
})();
