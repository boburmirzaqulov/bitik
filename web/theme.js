/* Bitik theme: the user's choice in Settings (localStorage bitik.theme = system | light | dark; absent = system),
   shown as <html data-theme="light|dark"> (no attribute: follow the phone). Loaded without defer in the <head> of
   every page, so the colours are right before the first paint. The CSS picks its palette from the attribute and
   prefers-color-scheme (see the --L/--D switch in each page's :root). "Is it dark now?" is always:
     dataset.theme === 'dark' || (dataset.theme !== 'light' && matchMedia('(prefers-color-scheme: dark)').matches)
   A change fires 'bitik:theme' on document ({ theme, dark }); a change of the phone's own mode does not (listen to
   the media query for that). */
(function(){
'use strict';
const KEY = 'bitik.theme', MODES = ['system', 'light', 'dark'];
const root = document.documentElement, mq = window.matchMedia ? matchMedia('(prefers-color-scheme: dark)') : { matches: false };
const read = () => { try { const v = localStorage.getItem(KEY); return MODES.includes(v) ? v : 'system'; } catch { return 'system'; } };
let mode = read();
function apply(){ if (mode === 'system') root.removeAttribute('data-theme'); else root.setAttribute('data-theme', mode); }
const isDark = () => root.dataset.theme === 'dark' || (root.dataset.theme !== 'light' && !!mq.matches);
/* the Android side picks the bar and window colours from this before a page has loaded (cold start) */
function tellNative(){ try { window.BitikAndroid && window.BitikAndroid.setTheme && window.BitikAndroid.setTheme(mode); } catch (e) { if (window.logErr) logErr('bridge.setTheme', e); } }
const fire = () => document.dispatchEvent(new CustomEvent('bitik:theme', { detail: { theme: mode, dark: isDark() } }));
function set(m){
  if (!MODES.includes(m)) return;
  try { localStorage.setItem(KEY, m); } catch (e) { if (window.logErr) logErr('theme.save', e); }
  if (m === mode) return;
  mode = m; apply(); tellNative(); fire();
}
apply();
tellNative();
/* another Bitik screen (a file opened from another app runs its own page) changed it */
addEventListener('storage', e => { if (e.key !== KEY && e.key !== null) return; const m = read(); if (m !== mode) { mode = m; apply(); fire(); } });
window.BitikTheme = { get mode(){ return mode; }, set, isDark };
})();
