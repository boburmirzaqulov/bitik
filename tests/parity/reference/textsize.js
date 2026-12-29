/* Bitik text size: the app's own interface follows the phone's font size (Settings of the phone, not of Bitik), the
   documents do not. docs/large-text.md is the guide; in short:
     font-size:var(--sp15,15px)      "15 sp": 15 px at 100 %, what THIS phone makes of 15 sp at any other setting
     width:calc(36px * var(--x10,1)) a length that grows as a text of 10 sp does: 36 px at 100 %
     :root[data-text="larger"] ...   a rule for text larger than at 100 % only
     :root[data-text="smaller"] ...  a rule for text smaller than at 100 % only (a thing to tap that must not shrink with its letters)
   The phone does the sum (TextSizes.kt: Android's own conversion, a table since Android 14, a plain factor before), so
   there is no curve here to be wrong. This script asks it for every half size from 8 to 40 and puts the ones that are
   not what they are at 100 % on <html> as --sp8 ... --sp15-5 ... --sp40 (and --x8 ...); without one the value behind the comma counts, so
   at 100 %, and in a plain browser, nothing is set at all. tests/web/textsize.test.js fails for a size outside this range,
   for a name that does not fit its px, and for a font size written without it.
   WebView's own text zoom stays at 100: it would enlarge the documents too.
   Loaded without defer in the <head> of every page, so the sizes are right before the first paint. When the setting
   changes while a page is open, the Android side calls BitikText.refresh(): the page is not loaded again, the document
   stays open where it was. Then 'bitik:text' fires on document ({ scale }): for code that measured something; CSS follows by itself.
   A document is shown inside these pages and brings its own ids, and a window answers window.someId with that element.
   So nothing here is believed for merely being there: a hook must be a function. window.BitikText itself, which the
   Android side calls, cannot be such an element: this script sets it in the <head>, before the page has a body, and a
   property that a script has set comes before an element's name. */
(function(){
'use strict';
const SP = []; for (let n = 8; n <= 40; n += .5) SP.push(n);
const NAME = (kind, n) => '--' + kind + String(n).replace('.', '-');
const root = document.documentElement;
let now = { scale: 1, phone: 1, px: SP };

/* { scale: what the app uses, phone: what the phone is set to, px: one number for each of SP }, or null: nobody to ask.
   window.bitikTextSizes is there for the tests: a phone's setting without the rest of a phone (a bridge would switch on what only
   the app on a phone does). It is in what ships, and is no door for anybody else: under the pages' Content-Security-Policy only the
   app's own script files run, so nothing that is opened can define a function; an element of a document named like it is an
   element, not a function, and is not asked (tests/web/textsize.test.js opens such a document); and whatever answered here could do
   no more than the phone's settings can: give the text another size, between half and three times its own. */
function ask(){
  const b = window.BitikAndroid, arg = JSON.stringify(SP);
  const s = typeof window.bitikTextSizes === 'function' ? window.bitikTextSizes(arg)
    : b && b.textSizes ? b.textSizes(arg) : null;          // the bridge is the WebView's own property of the window: no element takes its place
  if (typeof s !== 'string') return null;
  const a = JSON.parse(s), num = v => typeof v === 'number' && v > 0 && v < 1000;
  /* a size is never less than half or more than three times its sp (the app goes along from 80 to 200 %): an answer
     outside is a broken one, and letters of 0.001 or 999 px would be worse than the text as it is */
  const size = (v, i) => num(v) && v >= SP[i] * .5 && v <= SP[i] * 3;
  if (!a || !num(a.scale) || !num(a.phone) || !Array.isArray(a.px) || a.px.length !== SP.length || !a.px.every(size)) throw new Error('not an answer');
  /* ... and the sizes are what the scale says: with larger text no size is under its sp and one at least is over it (since Android 14
     the large ones stay while the small ones grow), with smaller text the other way round, and at 100 % each is its sp. The rules
     go by the scale (data-text) and the letters by the sizes: an answer in which the two disagree would lay the page out for a
     text that it does not have. Android gives none such. */
  const way = Math.sign(a.scale - 1), ways = a.px.map((v, i) => Math.sign(v - SP[i]));
  if (way ? !ways.includes(way) || ways.includes(-way) : ways.some(Boolean)) throw new Error('not an answer');
  return a;
}
/* answers whether anything changed. A failure leaves the text as it was (at first: 100 %) and goes to the journal. */
function read(){
  let a = null;
  try { a = ask(); } catch (e) { const log = window.logErr; if (typeof log === 'function') log('textsize', e); return false; }
  if (!a || (a.scale === now.scale && a.phone === now.phone && a.px.every((v, i) => v === now.px[i]))) return false;
  now = a;
  SP.forEach((n, i) => {
    const same = a.px[i] === n;
    for (const [name, v] of [[NAME('sp', n), a.px[i] + 'px'], [NAME('x', n), a.px[i] / n]]) if (same) root.style.removeProperty(name); else root.style.setProperty(name, v);
  });
  if (a.scale > 1) root.dataset.text = 'larger'; else if (a.scale < 1) root.dataset.text = 'smaller'; else delete root.dataset.text;
  return true;
}
read();
window.BitikText = {
  get scale(){ return now.scale; },
  get phone(){ return now.phone; },
  /* every name that may be set on <html> here. A document that is shown inside the page has them taken away again at its root
     (index.html, showWordHtml): they are the interface's, and a var() in a file must not find them. */
  get names(){ return SP.flatMap(n => [NAME('sp', n), NAME('x', n)]); },
  /* answers whether anything changed (the Android side writes it into the log: MainActivity.syncText) */
  refresh(){ const changed = read(); if (changed) document.dispatchEvent(new CustomEvent('bitik:text', { detail: { scale: now.scale } })); return changed; }
};
})();
