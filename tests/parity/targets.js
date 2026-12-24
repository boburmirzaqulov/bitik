'use strict';
/* What is measured: data only. capture.js walks STATES, and in each one photographs and measures its TARGETS.
   Adding a piece of UI = adding a line here; the code does not change.

   A state is a screen of the real app and how to get there. Steps (run in order, by the names in capture.js STEPS):
     ['open', sample]         hand a file from tests/.samples to the viewer, as the phone does, and wait until it is drawn
     ['click', selector]      a tap
     ['hold', selector]       press and hold (opens a file's action sheet)
     ['fill', selector, text] type into a field
     ['focus', selector]      put the focus there (use with keepFocus)
     ['press', selector, key] press a key in a field
     ['wait', selector]       wait until it is visible
   seed        'lists' (recent files and favourites, below) or 'empty' (the first run)
   keepFocus   leave the focus where the steps put it. Otherwise it is dropped, so pieces are measured at rest.

   A target:
     state, sel   the element. The selector must match exactly one visible element, or the capture stops with an error.
     bleed        dp of surroundings kept on every side of the picture, for a piece whose shadow falls outside its box.
     hide         selectors made invisible (they keep their place) so that only the plain background is behind the piece.
     langs        the languages it is captured in besides uz: only where the length of the text matters. */

const LANGS = ['uzc', 'kaa', 'ru', 'en'];

/* 'fixed' clock: the lists show days and times, so "now" is always this moment (Tashkent time) */
const NOW = '2026-03-12T15:30:00+05:00';
const at = (days, h, m) => Date.parse(NOW) - days * 864e5 + ((h - 15) * 60 + (m - 30)) * 60e3;
const uri = n => 'content://test.files/document/' + n;
const LISTS = {
  'bitik.recent.v1': [
    { uri: uri(1), name: 'Hisobot.xlsx', mime: '', size: 40000, t: at(0, 14, 5) },
    { uri: uri(2), name: 'Shartnoma.docx', mime: '', size: 83000, t: at(0, 12, 48) },
    { uri: uri(3), name: 'Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa).pptx', mime: '', size: 2400000, t: at(0, 9, 30) },
    { uri: uri(4), name: 'Buyruq.pdf', mime: '', size: 160000, t: at(0, 8, 15) },
    { uri: uri(5), name: 'Eslatma.txt', mime: '', size: 900, t: at(1, 18, 20) }
  ],
  'bitik.fav.v1': [
    { id: 'f1', uri: uri(2), name: 'Shartnoma.docx', size: 83000, t: at(3, 10, 0) },
    { id: 'f2', uri: uri(9), name: 'Pasport nusxasi va boşqa hujjatlar.pdf', size: 5000, t: at(3, 10, 0) },
    { id: 'f3', uri: uri(8), name: 'Jadval.xlsx', size: 7000, t: at(3, 10, 0) }
  ]
};

const STATES = {
  'home': { seed: 'lists', steps: [['wait', '#recent .rrow']] },
  'home-search': { seed: 'lists', keepFocus: true, steps: [['click', '#hq'], ['fill', '#hq', 'şartnoma']] },
  'home-sheet': { seed: 'lists', steps: [['hold', '#recent .rrow[data-i="1"] .rmain'], ['wait', '.act-sheet']] },
  'home-toast': { seed: 'lists', steps: [['click', '#recent .rrow[data-i="3"] .rmain'], ['wait', '.toast']] },          // the stand-in does not know this file: "file not found"
  'home-toast-action': { seed: 'lists', steps: [['hold', '#favList>li:nth-child(3) .cov'], ['click', '.act-sheet [data-a="unfav"]'], ['wait', '.toast .tact']] },
  'settings': { seed: 'lists', steps: [['click', '#setBtn'], ['wait', '#awakeSw']] },
  'settings-on': { seed: 'lists', steps: [['click', '#setBtn'], ['click', '#awakeSw'], ['wait', '#awakeSw[aria-checked="true"]']] },
  'viewer-pdf': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['wait', '#pgPill']] },
  'viewer-txt': { seed: 'empty', steps: [['open', 'qidiruv.txt'], ['wait', '#editBtn']] },
  'viewer-menu': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['wait', '.vsheet-back.open .vs-row']] },
  'name-dialog': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn']] },
  'name-dialog-focus': { seed: 'empty', keepFocus: true, steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn'], ['focus', '#fnIn'], ['press', '#fnIn', 'End']] }          // End: the first focus selects the text
};

const TARGETS = {
  // home
  'icon-btn':         { state: 'home', sel: '#setBtn' },
  'search-field':     { state: 'home', sel: '#hSearch .h-field', langs: LANGS },
  'section-title':    { state: 'home', sel: '#recent .rgrp:nth-child(1) .h-cap', langs: LANGS },
  'fav-cover':        { state: 'home', sel: '#favList>li:nth-child(2) .cov' },                       // two-line caption, a page of text
  'fav-cover-table':  { state: 'home', sel: '#favList>li:nth-child(3) .cov' },                       // one-line caption, a grid
  'recent-row':       { state: 'home', sel: '#recent .rrow[data-i="1"]', hide: ['#hFab'], langs: LANGS },          // a middle row: hairline above, the favourite's star
  'recent-row-long':  { state: 'home', sel: '#recent .rrow[data-i="2"]', hide: ['#hFab'] },          // a name that ends in …
  'recent-card':      { state: 'home', sel: '#recent .rgrp:nth-child(1) .rlist', hide: ['#hFab'] },
  'fab-open':         { state: 'home', sel: '#openBtn', bleed: 16, hide: ['#hMain', '#newBtn'], langs: LANGS },
  'fab-new':          { state: 'home', sel: '#newBtn', bleed: 12, hide: ['#hMain', '#openBtn'] },
  'search-field-on':  { state: 'home-search', sel: '#hSearch .h-field' },
  'sheet-row':        { state: 'home-sheet', sel: '.act-sheet [data-a="ren"]', langs: LANGS },
  'sheet-row-danger': { state: 'home-sheet', sel: '.act-sheet [data-a="del"]' },
  'toast':            { state: 'home-toast', sel: '.toast', bleed: 16, hide: ['#hMain', '#hFab'], langs: LANGS },
  'toast-action':     { state: 'home-toast-action', sel: '.toast', bleed: 16, hide: ['#hMain', '#hFab'], langs: LANGS },
  // settings
  'settings-card':    { state: 'settings', sel: '#setMain>.s-card:nth-child(1)' },                   // a card with one row: icon, label, value, chevron
  'switch-row-off':   { state: 'settings', sel: '#awakeSw', langs: LANGS },                          // a middle row, so no corner of the card is in it
  'switch-row-on':    { state: 'settings-on', sel: '#awakeSw' },
  // viewer
  'viewer-top':       { state: 'viewer-pdf', sel: '#viewer .v-top' },
  'page-pill':        { state: 'viewer-pdf', sel: '#pgPill', bleed: 16, hide: ['#vbody'] },          // its opacity is .94: the plain desk colour behind it
  'viewer-top-edit':  { state: 'viewer-txt', sel: '#viewer .v-top' },
  'menu-row':         { state: 'viewer-menu', sel: '.vs-row[data-row="fav"]', langs: LANGS },
  'menu-row-value':   { state: 'viewer-menu', sel: '.vs-row[data-row="page"]' },
  // the naming dialog, whole and in pieces
  'btn-primary':      { state: 'name-dialog', sel: '.vdlg [data-a="ok"]', langs: LANGS },
  'btn-secondary':    { state: 'name-dialog', sel: '.vdlg [data-a="no"]', langs: LANGS },
  'name-field':       { state: 'name-dialog', sel: '.vdlg .vd-in' },
  'name-field-focus': { state: 'name-dialog-focus', sel: '.vdlg .vd-in' },
  'name-hint':        { state: 'name-dialog', sel: '.vdlg .vd-hint', langs: LANGS },
  'name-dialog':      { state: 'name-dialog', sel: '.vdlg', hide: ['#viewer'], langs: LANGS }          // the scrim over the plain desk colour in its corners, not over the document
};

/* Every target in uz at each width × scheme × text size; its other languages at 360 dp, light, 100 %. */
const WIDTHS = [360, 412], SCHEMES = ['light', 'dark'], TEXT = [100, 130];
const HEIGHT = { 360: 800, 412: 892 };
/* A variant's name is also the name of its @Preview. No dots in it: the render tool cuts the picture's file name at the last one. */
const variantId = v => `w${v.width}-${v.scheme}-t${v.text}-${v.lang}`;
function variantsOf(target) {
  const out = [];
  for (const width of WIDTHS) for (const scheme of SCHEMES) for (const text of TEXT) out.push({ width, scheme, text, lang: 'uz' });
  for (const lang of target.langs || []) out.push({ width: 360, scheme: 'light', text: 100, lang });
  return out;
}

module.exports = { NOW, LISTS, STATES, TARGETS, HEIGHT, variantId, variantsOf };
