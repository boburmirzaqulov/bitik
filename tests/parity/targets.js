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
     ['text', selector, text] put another text in the place of the element's only one: for what a layout does with a text the app
                              has none of (a hyphen where the line ends). Last, and the target's expect names the new text
   seed        'lists' (recent files and favourites, below) or 'empty' (the first run)
   lists       with seed 'lists': lists that take the place of those of the same key
   keepFocus   leave the focus where the steps put it. Otherwise it is dropped, so pieces are measured at rest.

   A target:
     state, sel   the element. The selector must match exactly one visible element.
     expect       what it must contain, so that a changed seed or page cannot quietly put another element in its place:
                  a list of texts (Uzbek ones are translated for the other languages), or { label } for one without text.
     hide         selectors made invisible (they keep their place) so that only the plain background is behind the piece.
     move         { sel, style }: moved away from the edge of the screen, so that the whole shadow is on the picture. How much
                  is kept around a piece follows from its shadow; the picture is cut at the screen's edge only with atEdge.
     langs        the languages it is captured in besides uz: only where the length of the text matters.
     systemFont   { language: why }: this text has letters the app's font lacks, so the browser took one of THIS machine. A
                  phone takes its own: such a picture is evidence of nothing and is reported as "not comparable".
     native       true: the Compose version exists. Then a preview is expected for every variant, and a missing one fails.
                  A preview without this line fails too, so neither side can be forgotten.
     oneSize      why this target has no large-text variants (--large-text): nothing in it follows the font size, or it is there
                  for the keyboard's focus ring and its text is another target's. Its preview has no @ParityLargeText then; every
                  other target with native: true is expected at 130 % and 200 %.
     phone        true: one of the pieces that are also compared on the owner's phone (--phone). */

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
/* more favourites than the strip shows at once; the second has a name that a browser breaks after its hyphen */
const many = name => ({ 'bitik.fav.v1': [
  LISTS['bitik.fav.v1'][0],
  { id: 'f2', uri: uri(10), name, size: 9000, t: at(3, 10, 0) },
  ...LISTS['bitik.fav.v1'].slice(1).map((f, i) => ({ ...f, id: 'f' + (3 + i) })),
  { id: 'f5', uri: uri(11), name: 'Rasm.png', size: 4000, t: at(3, 10, 0) }
] }), MANY = many('Ariza — 2026-yil uçun yakuniy nusxa.docx');

const HYPHEN = {          // the same in the previews (Sheets.kt)
  toast: 'Hisobotlarning 2026-yil uçun nusxasi topilmadi. Uni qaytadan oçing.', row: 'Tanlangan hujjatdan yagona 2026-yil uçun yakuniy nusxa oliş',
  label: 'Tanlangan hisobotingizni 2026-yil böyiça körsatiş', hint: 'Bu hujjatlarning röyxatida ham 2026-yil uçun saqlangan nusxalar',
  cancel: 'Bekor qiliş, 2026-yil qolsin', save: 'Saqlaş, 2026-yil uçun'
};

const STATES = {
  'home': { seed: 'lists', steps: [['wait', '#recent .rrow']] },
  'home-search': { seed: 'lists', keepFocus: true, steps: [['click', '#hq'], ['fill', '#hq', 'şartnoma']] },
  'home-sheet': { seed: 'lists', steps: [['hold', '#recent .rrow[data-i="1"] .rmain'], ['wait', '.act-sheet']] },
  'home-toast': { seed: 'lists', steps: [['click', '#recent .rrow[data-i="3"] .rmain'], ['wait', '.toast']] },          // the stand-in does not know this file: "file not found"
  'home-toast-action': { seed: 'lists', steps: [['hold', '#favList>li:nth-child(3) .cov'], ['click', '.act-sheet [data-a="unfav"]'], ['wait', '.toast .tact']] },
  'home-missing': { seed: 'lists', steps: [['click', '#favList>li:nth-child(2) .cov'], ['wait', '.cov.missing']] },          // the same with a favourite: it stays, with a warning
  'home-focus': { seed: 'lists', keepFocus: true, steps: [['focus', '#recent .rrow[data-i="1"] .rmain']] },          // :focus-visible: the page has not been touched
  'home-focus-cover': { seed: 'lists', keepFocus: true, steps: [['focus', '#favList>li:nth-child(2) .cov']] },
  'home-focus-settings': { seed: 'lists', keepFocus: true, steps: [['focus', '#setBtn']] },
  'home-focus-open': { seed: 'lists', keepFocus: true, steps: [['focus', '#openBtn']] },
  'home-sheet-keys': { seed: 'lists', keepFocus: true, steps: [['hold', '#recent .rrow[data-i="1"] .rmain'], ['focus', '.act-sheet [data-a="ren"]'], ['wait', '.act-sheet [data-a="ren"]:focus-visible']] },
  'viewer-pdf-keys': { seed: 'empty', keepFocus: true, steps: [['open', 'qidiruv.pdf'], ['wait', '#pgPill.show'], ['focus', '#pgPill']] },
  'viewer-menu-keys': { seed: 'empty', keepFocus: true, steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['press', '.vs-row[data-row="find"]', 'ArrowDown'], ['wait', '.vs-row[data-row="page"]:focus-visible']] },
  'home-many': { seed: 'lists', lists: MANY, steps: [['wait', '#favMore']] },
  'home-many-open': { seed: 'lists', lists: MANY, steps: [['click', '#favMore'], ['wait', '#favMore[aria-expanded="true"]']] },
  'home-many-missing': { seed: 'lists', lists: many('Bayonnoma-yanvar oyi.docx'), steps: [['click', '#favList>li:nth-child(2) .cov'], ['wait', '.cov.missing']] },
  'settings': { seed: 'lists', steps: [['click', '#setBtn'], ['wait', '#awakeSw']] },
  'settings-keys': { seed: 'lists', keepFocus: true, steps: [['click', '#setBtn'], ['press', '#setBack', 'Tab'], ['wait', '#langRow:focus-visible']] },
  'settings-keys-switch': { seed: 'lists', keepFocus: true, steps: [['click', '#setBtn'], ['press', '#nightSw', 'Tab'], ['wait', '#awakeSw:focus-visible']] },
  'settings-on': { seed: 'lists', steps: [['click', '#setBtn'], ['click', '#awakeSw'], ['wait', '#awakeSw[aria-checked="true"]']] },
  'viewer-pdf': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['wait', '#pgPill.show']] },
  'viewer-txt': { seed: 'empty', steps: [['open', 'qidiruv.txt'], ['wait', '#editBtn']] },
  'viewer-menu': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['wait', '.vsheet-back.open .vs-row']] },
  'name-dialog': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn']] },
  'name-dialog-focus': { seed: 'empty', keepFocus: true, steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn'], ['focus', '#fnIn'], ['press', '#fnIn', 'End']] },          // End: the first focus selects the text
  'name-dialog-keys': { seed: 'empty', keepFocus: true, steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['press', '.vdlg [data-a="no"]', 'Tab'], ['wait', '.vdlg [data-a="ok"]:focus-visible']] },
  'name-dialog-empty': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn'], ['click', '.vdlg .vd-clr']] },
  'name-dialog-long': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn'], ['fill', '#fnIn', 'Tanlangan hujjatning juda ham uzun nomi, maydonga siğmaydi']] },
  'viewer-find-none': { seed: 'empty', steps: [['open', 'qidiruv.txt'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="find"]'], ['fill', '#findIn', 'zzzz'], ['wait', '#findNext:disabled']] },
  'viewer-photo': { seed: 'empty', steps: [['open', 'foto-kichik.jpg'], ['wait', '#viewer.photo #backBtn']] },
  'viewer-cells': { seed: 'empty', steps: [['open', 'normal.xlsx'], ['click', '#editBtn'], ['wait', '#editBtn.on']] },
  'viewer-menu-switch': { seed: 'empty', steps: [['open', 'qidiruv.docx'], ['click', '#moreBtn'], ['wait', '.vs-row[data-row="land"]']] },
  // texts with a hyphen that need two lines: the app has none in these places, and only a browser breaks a line after "2026-"
  'home-toast-hyphen': { seed: 'lists', steps: [['click', '#recent .rrow[data-i="3"] .rmain'], ['wait', '.toast'], ['text', '.toast', HYPHEN.toast]] },
  'home-sheet-hyphen': { seed: 'lists', steps: [['hold', '#recent .rrow[data-i="1"] .rmain'], ['wait', '.act-sheet'], ['text', '.act-sheet [data-a="ren"]', HYPHEN.row]] },
  'settings-hyphen': { seed: 'lists', steps: [['click', '#setBtn'], ['wait', '#awakeSw'], ['text', '#awakeL', HYPHEN.label], ['text', '#awakeD', HYPHEN.hint]] },
  'name-dialog-hyphen': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn'], ['text', '.vdlg [data-a="no"]', HYPHEN.cancel], ['text', '.vdlg [data-a="ok"]', HYPHEN.save]] },
  'viewer-menu-switched': { seed: 'empty', steps: [['open', 'qidiruv.docx'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="land"]'], ['wait', '.vs-row[data-row="land"][aria-checked="true"]']] },
};

const KAA = { kaa: "ǵ is not in the app's font" };
const NO_TEXT = 'nothing in it follows the font size', RING = other => `the focus ring; its text is in ${other}`;
const FAB_ROOM = { sel: '#hFab', style: { right: '40px', bottom: '60px' } }, TOAST_ROOM = { sel: '.toast', style: { bottom: '80px' } };
/* with the button beside the caption the strip starts half a device pixel lower, and the browser rounds everything in it the other way: put on a whole one, as in the other states */
const SHELF_WHOLE = { sel: '#favList', style: { marginTop: '.2px' } };
/* the page counter makes itself visible inside the hidden viewer; at 100 % it lies below the picture of a dialog, under a dialog made taller by larger text in the middle of its shadow */
const DIALOG_ALONE = ['#viewer', '#pgPill'];
const LONG = 'Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa).pptx', HINT = 'Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi.';
const TARGETS = {
  // home
  'icon-btn':         { native: true, phone: true, oneSize: NO_TEXT, state: 'home', sel: '#setBtn', expect: { label: 'Sozlamalar' } },
  'search-field':     { native: true, phone: true, state: 'home', sel: '#hSearch .h-field', expect: { label: 'Fayl nomi böyiça qidiriş' }, langs: LANGS },
  'section-title':    { native: true, phone: true, state: 'home', sel: '#recent .rgrp:nth-child(1) .h-cap', expect: ['Bugun'], langs: LANGS },
  'fav-cover':        { native: true, phone: true, state: 'home', sel: '#favList>li:nth-child(2) .cov', expect: ['PDF', 'Pasport nusxasi va boşqa hujjatlar'] },          // two-line caption, a page of text
  'fav-cover-table':  { native: true, state: 'home', sel: '#favList>li:nth-child(3) .cov', expect: ['XLSX', 'Jadval'], move: { sel: '#favList>li:nth-child(3)', style: { marginLeft: '.29px' } } },          // one-line caption, a grid. A cover is 226.5 px wide; the browser paints it 226 or 227 by the part of a pixel it starts at: here the same part as the second one
  'recent-row':       { native: true, phone: true, state: 'home', sel: '#recent .rrow[data-i="1"]', expect: ['DOCX', 'Shartnoma.docx', '81 KB', '12:48'], hide: ['#hFab'], langs: LANGS },          // a middle row: hairline above, the favourite's star
  'recent-row-long':  { native: true, state: 'home', sel: '#recent .rrow[data-i="2"]', expect: ['PPTX', LONG, '09:30'], hide: ['#hFab'] },          // a name that ends in …
  'recent-card':      { native: true, phone: true, state: 'home', sel: '#recent .rgrp:nth-child(1) .rlist', expect: ['Hisobot.xlsx', 'Shartnoma.docx', LONG, 'Buyruq.pdf'], hide: ['#hFab'] },
  'fab-open':         { native: true, phone: true, state: 'home', sel: '#openBtn', expect: ['Fayl oçiş'], hide: ['#hMain', '#newBtn'], move: FAB_ROOM, langs: LANGS },
  'fab-new':          { native: true, oneSize: NO_TEXT, state: 'home', sel: '#newBtn', expect: { label: 'Yangi hujjat yoziş' }, hide: ['#hMain', '#openBtn'], move: FAB_ROOM },
  'search-field-on':  { native: true, state: 'home-search', sel: '#hSearch .h-field', expect: { label: 'Fayl nomi böyiça qidiriş' } },
  'sheet-row':        { native: true, state: 'home-sheet', sel: '.act-sheet [data-a="ren"]', expect: ['Nomini özgartiriş'], langs: LANGS },
  'sheet-row-danger': { native: true, state: 'home-sheet', sel: '.act-sheet [data-a="del"]', expect: ['Röyxatdan öçiriş'] },
  'toast':            { native: true, phone: true, state: 'home-toast', sel: '.toast', expect: ['Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing.'], hide: ['#hMain', '#hFab'], move: TOAST_ROOM, langs: LANGS, systemFont: KAA },
  'toast-action':     { native: true, state: 'home-toast-action', sel: '.toast', expect: ['Tanlanganlardan olib taşlandi', 'Qaytariş'], hide: ['#hMain', '#hFab'], move: TOAST_ROOM, langs: LANGS, systemFont: KAA },
  // settings
  'settings-card':    { native: true, phone: true, state: 'settings', sel: '#setMain>.s-card:nth-child(1)', expect: ['Ilova tili', 'Özbekça'] },          // a card with one row: icon, label, value, chevron
  'switch-row-off':   { native: true, phone: true, state: 'settings', sel: '#awakeSw[aria-checked="false"]', expect: ['Ekran öçmasin', 'Hujjat oçiq turganda'], langs: LANGS, systemFont: KAA },          // a middle row, so no corner of the card is in it
  'switch-row-on':    { native: true, state: 'settings-on', sel: '#awakeSw[aria-checked="true"]', expect: ['Ekran öçmasin', 'Hujjat oçiq turganda'] },
  // viewer
  'viewer-top':       { native: true, state: 'viewer-pdf', sel: '#viewer .v-top', expect: ['PDF', 'qidiruv.pdf'] },
  'page-pill':        { native: true, phone: true, state: 'viewer-pdf', sel: '#pgPill', expect: ['1 / 3'], hide: ['#vbody'], move: { sel: '.pgwrap', style: { bottom: '80px' } } },          // its opacity is .94: the plain desk colour behind it
  'viewer-top-edit':  { native: true, phone: true, state: 'viewer-txt', sel: '#viewer .v-top', expect: ['TXT', 'qidiruv.txt', 'Tahrirlaş'] },
  'menu-row':         { native: true, state: 'viewer-menu', sel: '.vs-row[data-row="fav"]', expect: ['Tanlanganlarga qöşiş'], langs: LANGS, systemFont: KAA },
  'menu-row-value':   { native: true, phone: true, state: 'viewer-menu', sel: '.vs-row[data-row="page"]', expect: ['Sahifaga ötiş', '1 / 3'] },
  // the naming dialog, whole and in pieces
  'btn-primary':      { native: true, phone: true, state: 'name-dialog', sel: '.vdlg [data-a="ok"]', expect: ['Saqlaş'], langs: LANGS },
  'btn-secondary':    { native: true, state: 'name-dialog', sel: '.vdlg [data-a="no"]', expect: ['Bekor qiliş'], langs: LANGS },
  'name-field':       { native: true, state: 'name-dialog', sel: '.vdlg .vd-in', expect: { label: 'Tozalaş' } },
  'name-field-focus': { native: true, state: 'name-dialog-focus', sel: '.vdlg .vd-in', expect: { label: 'Tozalaş' } },
  'name-hint':        { state: 'name-dialog', sel: '.vdlg .vd-hint', expect: [HINT], langs: LANGS },
  'name-dialog':      { native: true, phone: true, state: 'name-dialog', sel: '.vdlg', expect: ['Tanlanganlarga qöşiş', 'Nomi', HINT, 'Bekor qiliş', 'Saqlaş'], hide: DIALOG_ALONE, atEdge: true, langs: LANGS, systemFont: KAA },          // over the plain scrim, not the document
  // more states of the pieces above
  'settings-card-switches': { native: true, state: 'settings', sel: '#setMain>.s-card:nth-of-type(3)', expect: ['Tungi öqiş', 'Ekran öçmasin', 'Fayl körinişlari'] },          // hairlines between the rows, the last one without
  'name-field-empty': { native: true, state: 'name-dialog-empty', sel: '.vdlg .vd-in', expect: { label: 'Tozalaş' } },          // the placeholder; the button to clear is there but hidden
  'name-field-long':  { native: true, state: 'name-dialog-long', sel: '.vdlg .vd-in', expect: { label: 'Tozalaş' } },          // a name that ends in …
  'action-sheet':     { native: true, phone: true, state: 'home-sheet', sel: '.act-sheet', expect: ['Shartnoma.docx', 'Nomini özgartiriş', 'Bekor qiliş'], hide: ['#home'], atEdge: true, move: { sel: '.act-sheet', style: { marginBottom: '90px' } } },          // four rows of 136.5 px
  'settings-card-rows': { native: true, state: 'settings', sel: '#setMain>.s-card:nth-of-type(4)', expect: ['Maxfiylik siyosati', 'Litsenziyalar', 'Diagnostika'] },          // three rows of 136.5 px
  // the keyboard's focus ring.
  'settings-row-focus': { native: true, oneSize: RING('settings-card'), state: 'settings-keys', sel: '#setMain>.s-card:nth-child(1)', expect: ['Ilova tili'] },          // the card's round corners cut the ring's off
  'switch-row-focus': { native: true, oneSize: RING('switch-row-off'), state: 'settings-keys-switch', sel: '#awakeSw', expect: ['Ekran öçmasin'] },          // the ring covers the row's line
  'name-dialog-keys': { native: true, oneSize: RING('name-dialog'), state: 'name-dialog-keys', sel: '.vdlg', expect: ['Tanlanganlarga qöşiş', 'Bekor qiliş', 'Saqlaş'], hide: DIALOG_ALONE, atEdge: true },          // the ring around a button
  // more states of the viewer's pieces
  'icon-btn-disabled': { native: true, oneSize: NO_TEXT, state: 'viewer-find-none', sel: '#findNext', expect: { label: 'Keyingi' } },
  'icon-btn-photo':   { native: true, oneSize: NO_TEXT, state: 'viewer-photo', sel: '#backBtn', expect: { label: 'Orqaga' }, hide: ['#vbody'] },          // a half-transparent circle on the black behind a photo
  'viewer-top-save':  { native: true, state: 'viewer-cells', sel: '#viewer .v-top', expect: ['XLSX', 'normal.xlsx', 'Saqlaş'] },
  'menu-row-off':     { native: true, state: 'viewer-menu-switch', sel: '.vs-row[data-row="land"][aria-checked="false"]', expect: ['Ekranni yotqiziş'] },
  'menu-row-on':      { native: true, state: 'viewer-menu-switched', sel: '.vs-row[data-row="land"][aria-checked="true"]', expect: ['Ekranni yotqiziş'] },
  // home again: a favourite whose file is gone
  'fav-cover-missing': { native: true, state: 'home-missing', sel: '#favList>li:nth-child(2) .cov', expect: ['PDF', 'Pasport nusxasi va boşqa hujjatlar', 'Oçib bölmaydi'], hide: ['.toast'], langs: LANGS },
  'fav-cover-narrow': { native: true, state: 'home', sel: '#favList>li:nth-child(3) .cov', expect: ['XLSX', 'Jadval'], move: { sel: '#favList>li:nth-child(3)', style: { marginLeft: '.19px' } } },          // fav-cover-table a hair before a whole pixel: painted 226 and 262 px wide instead of 227 and 263. Where the cover stands without a move its grid is 1 px further left as well, which no width of ours gives
  'fav-cover-hyphen': { native: true, state: 'home-many', sel: '#favList>li:nth-child(2) .cov', expect: ['DOCX', 'Ariza — 2026-yil uçun yakuniy nusxa'], move: SHELF_WHOLE },          // the first line ends at the hyphen
  'fav-cover-hyphen-missing': { native: true, state: 'home-many-missing', sel: '#favList>li:nth-child(2) .cov', expect: ['DOCX', 'Bayonnoma-yanvar oyi', 'Oçib bölmaydi'], hide: ['.toast'], move: SHELF_WHOLE },
  'recent-row-focus': { native: true, oneSize: RING('recent-row'), state: 'home-focus', sel: '#recent .rrow[data-i="1"]', expect: ['DOCX', 'Shartnoma.docx'], hide: ['#hFab'] },          // the ring lies inside the row
  'shelf-caption':    { native: true, state: 'home-many', sel: '#favSec .sh-cap', expect: ['Tanlanganlar', '· 5'], langs: LANGS, systemFont: KAA },
  'shelf-caption-open': { native: true, state: 'home-many-open', sel: '#favSec .sh-cap', expect: ['Tanlanganlar', 'Kamroq körsatiş'], langs: LANGS, systemFont: KAA },
  // the keyboard's focus ring round each kind of thing that has one (inside: menu rows). The tool puts such a piece on whole pixels by itself
  'btn-primary-focus': { native: true, oneSize: RING('btn-primary'), state: 'name-dialog-keys', sel: '.vdlg [data-a="ok"]', expect: ['Saqlaş'] },
  'icon-btn-focus':   { native: true, oneSize: NO_TEXT, state: 'home-focus-settings', sel: '#setBtn', expect: { label: 'Sozlamalar' } },
  'fav-cover-focus':  { native: true, oneSize: RING('fav-cover'), state: 'home-focus-cover', sel: '#favList>li:nth-child(2) .cov', expect: ['PDF', 'Pasport nusxasi va boşqa hujjatlar'] },
  'fab-open-focus':   { native: true, oneSize: RING('fab-open'), state: 'home-focus-open', sel: '#openBtn', expect: ['Fayl oçiş'], hide: ['#hMain', '#newBtn'], move: FAB_ROOM },
  'page-pill-focus':  { native: true, oneSize: RING('page-pill'), state: 'viewer-pdf-keys', sel: '#pgPill', expect: ['1 / 3'], hide: ['#vbody'], move: { sel: '.pgwrap', style: { bottom: '80px' } } },
  'menu-row-focus':   { native: true, oneSize: RING('menu-row-value'), state: 'viewer-menu-keys', sel: '.vs-row[data-row="page"]', expect: ['Sahifaga ötiş', '1 / 3'] },
  'sheet-row-focus':  { native: true, oneSize: RING('sheet-row'), state: 'home-sheet-keys', sel: '.act-sheet [data-a="ren"]', expect: ['Nomini özgartiriş'] },
  // a line that ends at a hyphen
  'toast-hyphen':     { native: true, state: 'home-toast-hyphen', sel: '.toast', expect: [HYPHEN.toast], hide: ['#hMain', '#hFab'], move: TOAST_ROOM },
  'sheet-row-hyphen': { native: true, state: 'home-sheet-hyphen', sel: '.act-sheet [data-a="ren"]', expect: [HYPHEN.row] },
  'switch-row-hyphen': { native: true, state: 'settings-hyphen', sel: '#awakeSw', expect: [HYPHEN.label, HYPHEN.hint] },
  'name-dialog-hyphen': { native: true, state: 'name-dialog-hyphen', sel: '.vdlg', expect: [HYPHEN.cancel, HYPHEN.save], hide: DIALOG_ALONE, atEdge: true },          // both buttons
  'shelf-caption-few': { native: true, state: 'home', sel: '#favSec .sh-cap', expect: ['Tanlanganlar'] },
};

/* Every target in uz at both widths and in both colour schemes; its other languages at 360 dp, light. */
const WIDTHS = [360, 412], SCHEMES = ['light', 'dark'];
const HEIGHT = { 360: 800, 412: 892, 394: 790 };
/* Device pixels per dp of the pictures: 420 dpi, what the Compose previews are rendered at. */
const DPR = 2.625;
/* A variant's name is also the name of its @Preview. No dots in it: the render tool cuts the picture's file name at the last one.
   t100, t130, t200: the phone's font size in percent. d325: another density than 2.625 (3.25). */
const variantId = v => `w${v.width}${v.dpr && v.dpr !== DPR ? 'd' + String(v.dpr).replace('.', '') : ''}-${v.scheme}-t${v.text}-${v.lang}`;
/* OFF by default, on with --large-text: a phone whose font size is set to 130 % and to 200 %, for every target without oneSize. The
   web page gets the setting as from a phone (web/textsize.js, tests/lib/textsize.js). Since Android 14 the sizes come from a table
   that differs between versions, so both sides must stand for the same Android: ANDROID, 15 and later. The web side takes that table
   of tests/fixtures/font-scale.json; the previews have Compose's own, which is the same one (FontScaleFixtureTest holds Compose to the
   fixture, PreviewsHaveTheNewestSizes in the gallery holds the previews to it). */
const ANDROID = 15, TEXTS = [130, 200];
const LARGE_TEXT = TEXTS.flatMap(text => SCHEMES.map(scheme => ({ width: 360, scheme, text, lang: 'uz' })));
/* OFF by default, on with --phone: the owner's phone, 394 × 790 dp at 3.25 px per dp (520 dpi), for the targets with phone: true.
   Everything else is tuned and compared at 2.625; another density rounds every length in another way. */
const PHONE = [{ width: 394, dpr: 3.25, scheme: 'light', text: 100, lang: 'uz' }];
function variantsOf(target, { largeText = false, phone = false } = {}) {
  const out = [];
  for (const width of WIDTHS) for (const scheme of SCHEMES) out.push({ width, scheme, text: 100, lang: 'uz' });
  for (const lang of target.langs || []) out.push({ width: 360, scheme: 'light', text: 100, lang });
  if (largeText && !target.oneSize) out.push(...LARGE_TEXT);
  if (phone && target.phone) out.push(...PHONE);
  return out;
}
/* What a variant's name says it is: null for the usual ones, else the option that turns it on. */
const optionOf = id => /-t(?!100-)\d+-/.test(id) ? '--large-text' : /^w\d+d\d+-/.test(id) ? '--phone' : null;
/* The preview of a target is named after it: btn-primary -> fun BtnPrimary(), anywhere in the package uz.bitik.gallery.parity */
const previewName = id => id.replace(/(^|-)([a-z])/g, (_, __, c) => c.toUpperCase());

/* The pieces rebuilt by hand in parity/demo/Demo.kt, to try the tool itself (run.js --demo) */
const DEMO = ['btn-primary', 'btn-secondary', 'section-title', 'name-hint', 'recent-row', 'switch-row-off', 'switch-row-on', 'toast', 'fab-open', 'fab-new', 'icon-btn', 'search-field', 'page-pill', 'sheet-row'];

module.exports = { DEMO, NOW, LISTS, STATES, TARGETS, HEIGHT, DPR, ANDROID, variantId, variantsOf, optionOf, previewName };
