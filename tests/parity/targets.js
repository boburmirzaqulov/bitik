'use strict';
/* What is measured: data only. capture.js walks STATES, and in each one photographs and measures its TARGETS.
   Adding a piece of UI = adding a line here; the code does not change.

   A state is a screen of the real app and how to get there. Steps (run in order, by the names in capture.js STEPS):
     ['open', sample, name]   hand a file from tests/.samples to the viewer, as the phone does, and wait until it is drawn. name: what the phone calls it, if not as the sample
     ['click', selector]      a tap
     ['hold', selector]       press and hold (opens a file's action sheet)
     ['fill', selector, text] type into a field
     ['focus', selector]      put the focus there (use with keepFocus)
     ['press', selector, key] press a key in a field
     ['wait', selector]       wait until it is visible
     ['top', selector]        scroll that part to its top: a tap on something low on a small screen has moved it
     ['say', selector, words] the same with words of the interface, in the language of the page
     ['text', selector, text] put another text in the place of the element's only one: for what a layout does with a text the app
                              has none of (a hyphen where the line ends), or for one that is another on each machine. Last, and the target's expect names the new text
     ['mark', selector, class] give it a class that the app gives it for a moment only (the dots while a long document changes)
   seed        'lists' (recent files and favourites, below) or 'empty' (the first run)
   lists       with seed 'lists': lists that take the place of those of the same key
   end         the selector of a scrolling part that is shown scrolled to its end
   mono        true: this state shows text of a fixed width; it is drawn with Android's font for that (fonts/DroidSansMono.ttf)
   reference   true: the state is one of the frozen page (tests/parity/reference/): the app's own page has no home page, Settings and Diagnostics any
               more. Set below for all of them, by their names; every other state is one of the real page.
   errors      which errors of the page belong to the state, because it is about a file that cannot be read. Any other stops the capture, as without this
   keepFocus   leave the focus where the steps put it. Otherwise it is dropped, so pieces are measured at rest.

   A target:
     state, sel   the element. The selector must match exactly one visible element.
     expect       what it must contain, so that a changed seed or page cannot quietly put another element in its place:
                  a list of texts (Uzbek ones are translated for the other languages), or { label } for one without text.
     hide         selectors made invisible (they keep their place) so that only the plain background is behind the piece.
     move         { sel, style }: moved away from the edge of the screen, so that the whole shadow is on the picture. How much
                  is kept around a piece follows from its shadow; the picture is cut at the screen's edge only with atEdge.
                  A list: several such things; one can also give another ground to what lies behind the piece.
     atEdge       true: the piece reaches so near to an edge of the screen that its shadow does not fit there, and cannot be moved
                  away from it (a dialog as wide as the screen; a toast with larger text, 16 dp from both sides).
     langs        the languages it is captured in besides uz: only where the length of the text matters.
     systemFont   { language: why }: this text has letters the app's font lacks, so the browser took one of THIS machine. A
                  phone takes its own: such a picture is evidence of nothing and is reported as "not comparable".
     native       true: the Compose version exists. Then a preview is expected for every variant, and a missing one fails.
                  A preview without this line fails too, so neither side can be forgotten.
     oneSize      why this target has no variants at another text size: nothing in it follows the font size, or it is there
                  for the keyboard's focus ring and its text is another target's. Its preview has no @ParityLargeText then; every
                  other target with native: true is expected at 130 % (always) and at 200 % (--large-text).
     whole        true: the piece is put on whole device pixels before it is photographed (by less than one), as a piece with a
                  focus ring always is. For a piece that is cut out of a larger whole and whose place on the page is one of
                  many (a cover in its strip, a row of a card or a menu, a button of a dialog): a browser rounds every edge from
                  where the piece really begins, so it paints such a piece a pixel wider or lower, and the things in it a pixel
                  off, by the part of a pixel it begins at. The preview stands alone and begins on a pixel; so must the web piece.
                  Not for what a component places itself, from the screen's edges: a toast, the floating buttons, a dialog.
                  A selector in place of true: what is moved is that element around the piece, where a neighbour would otherwise
                  come to lie over the piece's edge (the row of a list, whose next row has a line above it).
     screen       true: a whole screen, not a piece. It is taken as it stands on the screen, at variants of its own (ON_SCREEN). What its edge or a scrolling
                  part cuts, what lies under something else (over: the selectors of what may lie there) or stands askew, and what asPicture
                  selects (a box without an edge that could be measured), is not judged by itself but only by the comparison of the two pictures; the spec sheet names it (leftToThePicture).
     cut          true: a piece with things in it that are cut off, by the piece itself (a row that scrolls) or by the edge of the screen. They, and what
                  asPicture selects (what has a ring that is cut off), are judged as on a whole screen: by the comparison of the pictures and by whether
                  their colours are there. The spec sheet names them (cutOff). Whatever is in sight is measured as in any piece.
     noLayer      true: a ring in the piece gets no layer of its own (settleRings), because the piece lies on a part of a pixel by itself.
     wholeTop     true: only its upper edge is put on a whole pixel. For a dialog: from left to right it places itself in the middle of
                  the screen (55.5 px at 394 dp and 3.25: `contentEdges`), and must be compared there; but how far down it begins depends
                  on the height of the screen and its own, and the preview begins on a pixel. */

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

/* longer than any screen here, over two days */
const LONG_LIST = Array.from({ length: 15 }, (_, i) => ({ uri: uri(20 + i), name: `Buyruq ${i}.pdf`, mime: '', size: 160000 + 7000 * i, t: at(i < 9 ? 0 : 1, 14 - (i % 9), 5) }));

const HYPHEN = {          // the same in the previews (Sheets.kt)
  toast: 'Hisobotlarning 2026-yil uçun nusxasi topilmadi. Uni qaytadan oçing.', row: 'Tanlangan hujjatdan yagona 2026-yil uçun yakuniy nusxa oliş',
  label: 'Tanlangan hisobotingizni 2026-yil böyiça körsatiş', hint: 'Bu hujjatlarning röyxatida ham 2026-yil uçun saqlangan nusxalar',
  cancel: 'Bekor qiliş, 2026-yil qolsin', save: 'Saqlaş, 2026-yil uçun'
};

/* What the Diagnostika sheet says, in place of what it says about the machine that takes the pictures. The previews have the same phone and the
   same errors (Screens.kt), from which :feature:home writes this text; that it writes what the page would is diag.test.js's matter.
   No line ends at a hyphen before a digit ("1-10 MB") at any of the widths: Chromium breaks there and Android does not (README, Monospace). */
const VERSION = ['text', '.s-ver span:first-child', 'Bitik 3.14.0'];          // not this build's: each release would make the previews wrong
const PHONE_LINES = 'Bitik 3.14.0 (57)\nAndroid 15 (API 35) · Google Pixel 8\nWebView com.google.android.webview 143.0.7499.34\nLocale uz-UZ · UI uz · 412×892 @2.63\nŞrift ölçami: 100%\nTime 2026-03-12 15:30 UTC+05:00\n\n';
const ERROR = { t: Date.parse(NOW) - 5e6, l: Date.parse(NOW) - 5e6, n: 1, p: 'index', k: 'caught', w: 'pdf.open', e: 'TypeError', m: 'x is not a function', s: '', x: '', v: '3.14.0' };
const DIAGNOSIS = {
  clean: PHONE_LINES + 'Page errors: 0\n\nAndroid errors: 0',
  errors: PHONE_LINES + 'Page errors: 2\n#1 2026-03-12 14:06:40 ×12 (last 15:29:59) · index · pdf.open · caught · pdf .pdf <100 KB · v3.14.0\nTypeError: undefined is not a function (reading getPage)\n  at openDocument (index.html:2210:14)\n  at async pdfjs/pdf.min.js:1:104822\n#2 2026-03-11 09:12:30 · index · window · error · v3.14.0\nError\n\n'
    + 'Android errors: 1\n#1 2026-03-10 18:00:05 · MainActivity · renderer · crash · docx .docx 100 KB-1 MB · v3.13.0\nRenderProcessGone: didCrash=false\n  at uz.bitik.muharrir.MainActivity.open(MainActivity.java:469)'
};
const LONG = 'Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa).pptx', HINT = 'Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi.';
const FIND = [['open', 'qidiruv.txt'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="find"]']];
const GOTO = [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="page"]'], ['wait', '.vdlg #pgIn']];
const CELL = [['open', 'kop-varaq.xlsx'], ['click', '#editBtn'], ['click', '#vbody table.grid td[data-a="A1"]']];
const CHANGED = [...CELL, ['fill', '#cellIn', 'Yangi'], ['click', '#cellOk']];
const FACTS = [['open', 'qidiruv.pdf'], ['wait', '#pgPill.show'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="info"]'], ['wait', '.vdlg .vd-facts']];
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
  'home-found': { seed: 'lists', steps: [['fill', '#hq', 'shartnoma'], ['wait', '#favList.rlist']] },
  'home-found-none': { seed: 'lists', steps: [['fill', '#hq', 'zzz'], ['wait', '#hNone']] },
  'home-end': { seed: 'lists', lists: { 'bitik.recent.v1': LONG_LIST }, end: '#hMain', steps: [['wait', '#recent .rrow']] },
  'home-name': { seed: 'lists', steps: [['hold', '#recent .rrow[data-i="1"] .rmain'], ['click', '.act-sheet [data-a="ren"]'], ['wait', '.vdlg #fnIn']] },
  'first-run': { seed: 'empty', steps: [['wait', '#hFirst']] },
  'settings': { seed: 'lists', steps: [['click', '#setBtn'], ['wait', '#awakeSw'], VERSION] },
  'settings-end': { seed: 'lists', end: '#setMain', steps: [['click', '#setBtn'], ['wait', '#awakeSw'], VERSION] },
  'settings-language': { seed: 'lists', steps: [['click', '#setBtn'], ['click', '#langRow'], ['wait', '.bk-langmenu'], VERSION] },
  'diagnostics': { seed: 'lists', lists: { 'bitik.errlog.v1': [ERROR] }, mono: true, steps: [['click', '#setBtn'], ['click', '#diagBtn'], ['wait', '.diag [data-sync]:not([hidden])'], ['top', '#setMain'], ['text', '.diag-text', DIAGNOSIS.errors], VERSION] },
  'diagnostics-clean': { seed: 'lists', mono: true, steps: [['click', '#setBtn'], ['click', '#diagBtn'], ['wait', '.diag [data-sync]:not([hidden])'], ['top', '#setMain'], ['text', '.diag-text', DIAGNOSIS.clean], VERSION] },
  'settings-keys': { seed: 'lists', keepFocus: true, steps: [['click', '#setBtn'], ['press', '#setBack', 'Tab'], ['wait', '#langRow:focus-visible']] },
  'settings-keys-switch': { seed: 'lists', keepFocus: true, steps: [['click', '#setBtn'], ['press', '#nightSw', 'Tab'], ['wait', '#awakeSw:focus-visible']] },
  'settings-on': { seed: 'lists', steps: [['click', '#setBtn'], ['click', '#awakeSw'], ['wait', '#awakeSw[aria-checked="true"]']] },
  'viewer-pdf': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['wait', '#pgPill.show']] },
  // what stands in the document's place. The broken document is under other names what this app or this browser cannot read, always of the same size
  'card-broken': { seed: 'empty', errors: /^console: TypeError: Cannot read properties of null \(reading 'find'\)\s+at \S+\/docx-preview\.min\.js/, steps: [['open', 'buzuq.docx'], ['wait', '.info-card']] },
  'card-office': { seed: 'empty', steps: [['open', 'buzuq.docx', 'Qurilish loyihasi — 2026-yil birinçi bosqiçi (yakuniy nusxa).mpp'], ['wait', '.info-card']] },
  'card-unknown': { seed: 'empty', steps: [['open', 'video.mp4', 'belgi.bin'], ['wait', '.info-card']] },
  'card-sound': { seed: 'empty', steps: [['open', 'buzuq.docx', 'ovoz.mp3'], ['wait', '.info-card']] },
  'card-entry': { seed: 'empty', steps: [['open', 'jildli.zip'], ['click', '[data-dir="xatlar"]'], ['click', '[data-file]:has-text("belgi.bin")'], ['wait', '.info-card']] },
  'card-media': { seed: 'empty', steps: [['open', 'video.mp4'], ['wait', '.audio-card']] },
  'viewer-txt': { seed: 'empty', steps: [['open', 'qidiruv.txt'], ['wait', '#editBtn']] },
  'viewer-menu': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['wait', '.vsheet-back.open .vs-row']] },
  'name-dialog': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn']] },
  'name-dialog-focus': { seed: 'empty', keepFocus: true, steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn'], ['focus', '#fnIn'], ['press', '#fnIn', 'End']] },          // End: the first focus selects the text
  'name-dialog-keys': { seed: 'empty', keepFocus: true, steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['press', '.vdlg [data-a="no"]', 'Tab'], ['wait', '.vdlg [data-a="ok"]:focus-visible']] },
  'name-dialog-empty': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn'], ['click', '.vdlg .vd-clr']] },
  'name-dialog-long': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn'], ['fill', '#fnIn', 'Tanlangan hujjatning juda ham uzun nomi, maydonga siğmaydi']] },
  'viewer-find-none': { seed: 'empty', steps: [['open', 'qidiruv.txt'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="find"]'], ['fill', '#findIn', 'zzzz'], ['wait', '#findNext:disabled']] },
  // the find bar: Enter in the field searches at once, and once more goes to the next place
  'viewer-find': { seed: 'empty', steps: [...FIND, ['wait', '#findBar']] },
  'viewer-find-found': { seed: 'empty', keepFocus: true, steps: [...FIND, ['fill', '#findIn', 'matn'], ['press', '#findIn', 'Enter'], ['press', '#findIn', 'Enter'], ['press', '#findIn', 'Enter'], ['text', '#findCnt', '3 / 200']] },          // the last step changes nothing: it is there to fail if the count is another
  'viewer-find-busy': { seed: 'empty', steps: [...FIND, ['fill', '#findIn', 'Qator 7:'], ['press', '#findIn', 'Enter'], ['wait', '#findNext:disabled'], ['text', '#findCnt', '… 1280']] },          // what a long PDF says while it is searched; one place found, so the buttons are off as they are then
  'viewer-find-more': { seed: 'empty', steps: [...FIND, ['fill', '#findIn', 'a'], ['press', '#findIn', 'Enter'], ['text', '#findCnt', '99999 / 100000+']] },
  'viewer-find-long': { seed: 'empty', steps: [...FIND, ['fill', '#findIn', 'Faylda heç yöq va maydonga siğmaydigan juda uzun matn, yana bir neça söz'], ['press', '#findIn', 'Enter'], ['wait', '#findBar.none']] },
  'viewer-find-notext': { seed: 'empty', steps: [['open', 'skaner.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="find"]'], ['fill', '#findIn', 'zzzz'], ['wait', '.toast']] },
  // and once more: the bar opens with the last word in it, all of it selected, and looks for it at once (the native bar's preview begins there: it can type nothing)
  'viewer-find-again': { seed: 'empty', keepFocus: true, steps: [['open', 'skaner.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="find"]'], ['fill', '#findIn', 'zzzz'], ['wait', '.toast'], ['click', '#findClose'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="find"]'], ['wait', '#findBar.none']] },
  // "Go to page", "About the file"
  'goto-page': { seed: 'empty', steps: [...GOTO] },
  'goto-page-focus': { seed: 'empty', keepFocus: true, steps: [...GOTO, ['press', '#pgIn', 'End']] },          // End: the number is selected as it opens
  'goto-page-wrong': { seed: 'empty', steps: [...GOTO, ['fill', '#pgIn', '99'], ['click', '.vdlg [data-a="go"]'], ['wait', '#pgErr:not([hidden])']] },
  'file-info': { seed: 'empty', steps: [...FACTS] },
  'file-info-long': { seed: 'empty', steps: [...FACTS, ['text', '.vd-facts dd:nth-of-type(1)', LONG], ['text', '.vd-facts dd:nth-of-type(2)', 'Buyruq_2026-yil_yanvar_fevral_mart_nusxasi_yakuniy.pdf']] },          // a value that wraps between words, and one that has nowhere to
  // the bar under the document
  'foot-text': { seed: 'empty', steps: [['open', 'qidiruv.txt'], ['wait', '#copyBtn']] },
  'foot-json': { seed: 'empty', steps: [['open', 'data.json'], ['wait', '#vfoot [data-m]']] },
  'foot-json-raw': { seed: 'empty', steps: [['open', 'data.json'], ['click', '#vfoot [data-m="raw"]'], ['click', '#vfoot [data-w]'], ['wait', '#vfoot [data-w][aria-pressed="true"]']] },
  'foot-html': { seed: 'empty', steps: [['open', 'brick.html'], ['wait', '#vfoot [data-m]']] },
  'foot-html-code': { seed: 'empty', steps: [['open', 'brick.html'], ['click', '#vfoot [data-m="src"]'], ['wait', '#vfoot [data-m="src"][aria-pressed="true"]']] },
  'foot-html-keys': { seed: 'empty', keepFocus: true, steps: [['open', 'brick.html'], ['wait', '#vfoot [data-m]'], ['focus', '#vfoot [data-m="view"]']] },
  'foot-sheets': { seed: 'empty', steps: [['open', 'kop-varaq.xlsx'], ['wait', '#stabs [aria-pressed="true"]']] },
  'foot-sheets-many': { seed: 'empty', steps: [['open', 'varaqlar.xlsx'], ['wait', '#stabs [aria-pressed="true"]']] },
  'foot-sheets-keys': { seed: 'empty', keepFocus: true, steps: [['open', 'kop-varaq.xlsx'], ['wait', '#stabs [aria-pressed="true"]'], ['focus', '#stabs button:nth-child(2)']] },
  // a changed cell, and then away from the table: with Back, and with "Tugatiş"
  'question-leave': { seed: 'empty', steps: [...CHANGED, ['click', '#backBtn'], ['wait', '.dlg .acts']] },
  // half a formula in the cell, and Back
  'question-formula': { seed: 'empty', steps: [...CELL, ['fill', '#cellIn', '=SUM('], ['click', '#backBtn'], ['wait', '.dlg .acts']] },
  'question-finish': { seed: 'empty', steps: [...CHANGED, ['click', '#editDone'], ['wait', '.dlg .acts']] },
  // the reading buttons
  'reader-page': { seed: 'empty', steps: [['open', 'oqish.docx'], ['click', '.rdseg [data-m="page"]'], ['wait', '.rdseg [data-m="page"][aria-pressed="true"]']] },
  'reader-read': { seed: 'empty', steps: [['open', 'oqish.docx'], ['click', '.rdseg [data-m="read"]'], ['wait', '.rdseg [data-m="read"][aria-pressed="true"]']] },
  'reader-busy': { seed: 'empty', steps: [['open', 'oqish.docx'], ['click', '.rdseg [data-m="read"]'], ['wait', '.rdseg [data-m="read"][aria-pressed="true"]'], ['mark', '.rdpill', 'busy']] },
  'reader-size': { seed: 'empty', steps: [['open', 'oqish.docx'], ['click', '.rdaa'], ['wait', '#rdSize']] },
  'reader-size-least': { seed: 'empty', steps: [['open', 'oqish.docx'], ['click', '.rdaa'], ['click', '#rdSize .sm'], ['wait', '#rdSize [data-d="-1"]:disabled']] },
  'reader-size-most': { seed: 'empty', steps: [['open', 'lex.doc'], ['click', '.rdaa'], ['click', '#rdSize .lg'], ['click', '#rdSize .lg'], ['click', '#rdSize .lg'], ['wait', '#rdSize [data-d="1"]:disabled']] },
  'reader-aa': { seed: 'empty', steps: [['open', 'lex.doc'], ['wait', '.rdaa']] },
  'reader-keys': { seed: 'empty', keepFocus: true, steps: [['open', 'oqish.docx'], ['click', '.rdseg [data-m="page"]'], ['wait', '.rdseg [data-m="page"][aria-pressed="true"]'], ['press', '.rdseg [data-m="page"]', 'Shift+Tab'], ['wait', '.rdseg [data-m="read"]:focus-visible']] },
  'reader-lines': { seed: 'empty', steps: [['open', 'oqish.docx'], ['click', '.rdseg [data-m="page"]'], ['wait', '.rdseg [data-m="page"][aria-pressed="true"]'], ['text', '.rdseg [data-m="read"]', 'Çtenie'], ['text', '.rdseg [data-m="page"]', 'Sahifalarini']] },
  'reader-three': { seed: 'empty', steps: [['open', 'oqish.docx'], ['click', '.rdseg [data-m="page"]'], ['wait', '.rdseg [data-m="page"][aria-pressed="true"]'], ['text', '.rdseg [data-m="read"]', 'Öqiş uçun'], ['text', '.rdseg [data-m="page"]', 'Sahifalar bilan']] },
  'viewer-photo': { seed: 'empty', steps: [['open', 'foto-kichik.jpg'], ['wait', '#viewer.photo #backBtn']] },
  'viewer-cells': { seed: 'empty', steps: [['open', 'normal.xlsx'], ['click', '#editBtn'], ['wait', '#editBtn.on']] },
  'viewer-menu-switch': { seed: 'empty', steps: [['open', 'qidiruv.docx'], ['click', '#moreBtn'], ['wait', '.vs-row[data-row="land"]']] },
  // texts with a hyphen that need two lines: the app has none in these places, and only a browser breaks a line after "2026-"
  // a tar that ends in the middle of a block; and a shorter message of the same kind
  'archive-cut': { seed: 'empty', steps: [['open', 'arxiv-kesik.tar'], ['wait', '.toast.wide']] },
  'archive-cut-short': { seed: 'empty', steps: [['open', 'arxiv-kesik.tar'], ['wait', '.toast.wide'], ['say', '.toast', 'Bu faylning paroli boşqa. Uni kiriting.']] },
  'home-toast-hyphen': { seed: 'lists', steps: [['click', '#recent .rrow[data-i="3"] .rmain'], ['wait', '.toast'], ['text', '.toast', HYPHEN.toast]] },
  'home-sheet-hyphen': { seed: 'lists', steps: [['hold', '#recent .rrow[data-i="1"] .rmain'], ['wait', '.act-sheet'], ['text', '.act-sheet [data-a="ren"]', HYPHEN.row]] },
  'settings-hyphen': { seed: 'lists', steps: [['click', '#setBtn'], ['wait', '#awakeSw'], ['text', '#awakeL', HYPHEN.label], ['text', '#awakeD', HYPHEN.hint]] },
  'name-dialog-hyphen': { seed: 'empty', steps: [['open', 'qidiruv.pdf'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="fav"]'], ['wait', '.vdlg #fnIn'], ['text', '.vdlg [data-a="no"]', HYPHEN.cancel], ['text', '.vdlg [data-a="ok"]', HYPHEN.save]] },
  'viewer-menu-switched': { seed: 'empty', steps: [['open', 'qidiruv.docx'], ['click', '#moreBtn'], ['click', '.vs-row[data-row="land"]'], ['wait', '.vs-row[data-row="land"][aria-checked="true"]']] },
};

for (const [name, state] of Object.entries(STATES)) if (/^(home|first-run|settings|diagnostics)(-|$)/.test(name)) state.reference = true;

const KAA = { kaa: "ǵ is not in the app's font" };
const NO_TEXT = 'nothing in it follows the font size', RING = other => `the focus ring; its text is in ${other}`;
const FAB_ROOM = { sel: '#hFab', style: { right: '40px', bottom: '60px' } }, TOAST_ROOM = { sel: '.toast', style: { bottom: '80px' } };
/* A cover is 226.5 px wide at 360 dp (86.29 dp), and where it stands in the strip a browser paints it 226 or 227 px by the part of a pixel it begins at. The
   covers are compared on a whole pixel (`whole`), where it is 227 as in Compose; this one shows the other case, and only at the size where there is one. */
const NARROW = 'its move puts a cover of 226.5 px a hair before a whole pixel, where a browser paints 226; at other text sizes a cover has another width and no such half';
/* the page counter makes itself visible inside the hidden viewer; at 100 % it lies below the picture of a dialog, under a dialog made taller by larger text in the middle of its shadow */
const DIALOG_ALONE = ['#viewer', '#pgPill'];
/* What can lie over the home page: it covers what is under it, and that has no box of its own in the picture then. */
const SCREEN = { native: true, screen: true, over: ['#hFab>button', '.toast', '.dlg-back', '.bk-langmenu'] };
/* What lies over a document, without the document: that stays the page's. */
const OVER_DOCUMENT = { native: true, screen: true, over: ['#pgPill', '.rdpill', '.toast', '.dlg-back'], sel: 'body', hide: ['#vbody', '#zHud'] }, NO_COUNTER = ['#vbody', '#zHud', '#pgPill'];          // the counter goes by itself after 2.5 s: where a dialog lies over it, it is left out. #zHud, the zoom in per cent, stays the page's
/* The reading buttons float 14 dp above the lower edge: up, so that all of their shadow is there.
   On the colour of a page, not of the desk: there the shadow has the very colour of the border beside it, and nobody can say where the border ends. */
const READER = { hide: ['#vbody'], move: [{ sel: '.rdbar', style: { bottom: '80px' } }, { sel: '#viewer', style: { background: 'var(--chrome)' } }], atEdge: true };          // in two lines they are as wide as the screen, less 8 dp on each side

const TARGETS = {
  // whole screens
  'screen-home':      { ...SCREEN, state: 'home', sel: '#homePane', expect: ['Bitik', 'Tanlanganlar', 'Bugun', 'Eslatma.txt'], langs: ['uzc', 'ru', 'en'] },          // (kaa: its captions need a font of the phone)
  'screen-shelf':     { ...SCREEN, state: 'home-many-open', sel: '#homePane', expect: ['Kamroq körsatiş', 'Rasm', 'Bugun'] },          // all covers in rows
  'screen-missing':   { ...SCREEN, state: 'home-missing', sel: 'body', expect: ['Oçib bölmaydi', 'Fayl endi mavjud emas yoki unga ruxsat yöq. U tanlanganlarda qoladi — kerak bölmasa, uni bosib turib olib taşlang.'] },          // a strip that is higher for one cover; a long toast
  'screen-search':    { ...SCREEN, state: 'home-found', sel: '#homePane', expect: ['Tanlanganlar', 'Shartnoma.docx', 'Bugun'] },          // favourites as rows, no floating buttons
  'screen-none':      { ...SCREEN, state: 'home-found-none', sel: '#homePane', expect: ['Heç narsa topilmadi'] },
  'screen-first':     { ...SCREEN, asPicture: ['.h-tiles i'], state: 'first-run', sel: '#homePane', expect: ['Birinçi faylni oçing', 'DOCX'], langs: ['uzc', 'ru', 'en'] },          // the sheets: two lie over each other askew, and the shadow under each is as dark as its border
  'screen-end':       { ...SCREEN, state: 'home-end', sel: '#homePane', expect: ['Keça', 'Buyruq 14.pdf'] },          // the last row over the floating buttons
  'screen-sheet':     { ...SCREEN, state: 'home-sheet', sel: 'body', expect: ['Shartnoma.docx', 'Röyxatdan öçiriş'] },
  'screen-settings':  { ...SCREEN, state: 'settings', sel: '#settings', expect: ['Sozlamalar', 'Tizimga mos', 'Yoruğ', 'Tungi', 'Ekran öçmasin'], langs: ['uzc', 'ru', 'en'] },
  'screen-settings-end': { ...SCREEN, state: 'settings-end', sel: '#settings', expect: ['Ilova haqida', 'Diagnostika', 'internetga ulanmaydi'] },
  'screen-language':  { ...SCREEN, state: 'settings-language', sel: 'body', expect: ['Ilova tili', 'Özbekça', 'Русский', 'English'] },          // under its row, at the row's right edge
  'screen-diagnostics': { ...SCREEN, state: 'diagnostics', sel: 'body', expect: ['Diagnostika', 'Page errors: 2', 'Nusxalaş', 'Tozalaş', 'Yopiş'], langs: ['uzc', 'ru', 'en'] },          // the text is cut and scrolls in its box; the buttons in every language's lines
  'screen-diagnostics-clean': { ...SCREEN, state: 'diagnostics-clean', sel: 'body', expect: ['Hozirça heç qanday xato yozilmagan.', 'Page errors: 0'] },
  'screen-menu':      { ...SCREEN, asPicture: ['.vsheet', '.vs-handle'], state: 'viewer-menu', sel: '.vsheet-back', expect: ['Hujjatdan qidiriş', 'Sahifaga ötiş', '1 / 3', 'Fayl haqida'], hide: ['#viewer'], langs: ['uzc', 'ru', 'en'] },          // over nothing: the document under it is the page's. The sheet's lower corners are the screen's, and its handle is a ::before: neither can be measured as a box
  'screen-name':      { ...SCREEN, state: 'home-name', sel: 'body', expect: ['Nomini özgartiriş', 'Saqlaş'] },
  // what lies over an open document (the menu slides in, and a preview has only its first frame: gallery, ViewerScreenBehaviour)
  'screen-viewer':        { ...OVER_DOCUMENT, state: 'viewer-pdf', expect: ['PDF', 'qidiruv.pdf', '1 / 3'], langs: ['uzc', 'ru', 'en'] },
  'screen-viewer-find':   { ...OVER_DOCUMENT, state: 'viewer-find', expect: ['TXT', 'qidiruv.txt', 'Tahrirlaş', 'Qatorni öraş', 'Nusxa'], langs: ['uzc', 'ru', 'en'] },
  'screen-viewer-text':   { ...OVER_DOCUMENT, state: 'foot-json', expect: ['JSON', 'data.json', 'Çiroyli', 'Asl', 'Qatorni öraş', 'Nusxa'] },
  'screen-viewer-html':   { ...OVER_DOCUMENT, state: 'foot-html', expect: ['HTML', 'brick.html', 'Sahifa', 'Kod'] },
  'screen-viewer-sheets': { ...OVER_DOCUMENT, state: 'foot-sheets-many', expect: ['XLSX', 'varaqlar.xlsx', 'Yanvar', 'Fevral'] },
  'screen-viewer-reader': { ...OVER_DOCUMENT, state: 'reader-read', expect: ['DOCX', 'oqish.docx', 'Öqiş', 'Sahifa', 'Aa'], langs: ['uzc', 'ru', 'en'] },
  'screen-viewer-notext': { ...OVER_DOCUMENT, state: 'viewer-find-again', hide: NO_COUNTER, expect: ['skaner.pdf', '0', 'Bu PDF skanerlangan: unda qidiriladigan matn yöq.'] },
  'screen-viewer-photo':  { ...OVER_DOCUMENT, state: 'viewer-photo', expect: ['foto-kichik.jpg'] },          // the name is there for a screen reader only
  'screen-viewer-card':   { ...OVER_DOCUMENT, hide: ['#zHud'], state: 'card-sound', expect: ['MP3', 'ovoz.mp3', 'Telefon pleyerida oçiş', 'Boşqa ilovada oçiş', 'Ulaşiş'], langs: ['uzc', 'ru', 'en'] },          // where it stands, and what a low or a wide screen makes of it
  'screen-viewer-media':  { ...OVER_DOCUMENT, hide: ['#zHud'], state: 'card-media', expect: ['MP4', 'video.mp4', 'Ijro etiş'] },
  'screen-viewer-page':   { ...OVER_DOCUMENT, state: 'goto-page', hide: NO_COUNTER, expect: ['qidiruv.pdf', 'Sahifaga ötiş', 'Ötiş'] },
  'screen-viewer-name':   { ...OVER_DOCUMENT, state: 'name-dialog', hide: NO_COUNTER, expect: ['qidiruv.pdf', 'Tanlanganlarga qöşiş', 'Saqlaş'] },
  'screen-viewer-about':  { ...OVER_DOCUMENT, state: 'file-info', hide: NO_COUNTER, expect: ['Fayl haqida', 'Hajmi', 'Yopiş'], langs: ['uzc', 'ru', 'en'] },
  // home
  'icon-btn':         { native: true, oneSize: NO_TEXT, state: 'home', sel: '#setBtn', expect: { label: 'Sozlamalar' } },
  'search-field':     { native: true, whole: true, state: 'home', sel: '#hSearch .h-field', expect: { label: 'Fayl nomi böyiça qidiriş' }, langs: LANGS },
  'section-title':    { native: true, whole: true, state: 'home', sel: '#recent .rgrp:nth-child(1) .h-cap', expect: ['Bugun'], hide: ['#recent .rlist'], langs: LANGS },          // (whole) moves the caption by a part of a pixel, and the card under it, which stays, came into its last row
  'fav-cover':        { native: true, whole: true, state: 'home', sel: '#favList>li:nth-child(2) .cov', expect: ['PDF', 'Pasport nusxasi va boşqa hujjatlar'] },          // two-line caption, a page of text
  'fav-cover-table':  { native: true, whole: true, state: 'home', sel: '#favList>li:nth-child(3) .cov', expect: ['XLSX', 'Jadval'] },          // one-line caption, a grid
  'recent-row':       { native: true, whole: '#recent', state: 'home', sel: '#recent .rrow[data-i="1"]', expect: ['DOCX', 'Shartnoma.docx', '81 KB', '12:48'], hide: ['#hFab'], langs: LANGS },          // a middle row: hairline above, the favourite's star
  'recent-row-long':  { native: true, whole: '#recent', state: 'home', sel: '#recent .rrow[data-i="2"]', expect: ['PPTX', LONG, '09:30'], hide: ['#hFab'] },          // a name that ends in …
  'recent-card':      { native: true, whole: true, state: 'home', sel: '#recent .rgrp:nth-child(1) .rlist', expect: ['Hisobot.xlsx', 'Shartnoma.docx', LONG, 'Buyruq.pdf'], hide: ['#hFab'] },
  'fab-open':         { native: true, state: 'home', sel: '#openBtn', expect: ['Fayl oçiş'], hide: ['#hMain', '#newBtn'], move: FAB_ROOM, langs: LANGS },
  'fab-new':          { native: true, oneSize: NO_TEXT, state: 'home', sel: '#newBtn', expect: { label: 'Yangi hujjat yoziş' }, hide: ['#hMain', '#openBtn'], move: FAB_ROOM },
  'search-field-on':  { native: true, whole: true, state: 'home-search', sel: '#hSearch .h-field', expect: { label: 'Fayl nomi böyiça qidiriş' } },
  'sheet-row':        { native: true, whole: true, state: 'home-sheet', sel: '.act-sheet [data-a="ren"]', expect: ['Nomini özgartiriş'], langs: LANGS },
  'sheet-row-danger': { native: true, whole: true, state: 'home-sheet', sel: '.act-sheet [data-a="del"]', expect: ['Röyxatdan öçiriş'] },
  'toast':            { native: true, state: 'home-toast', sel: '.toast', expect: ['Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing.'], hide: ['#hMain', '#hFab'], move: TOAST_ROOM, atEdge: true, langs: LANGS, systemFont: KAA },
  'toast-action':     { native: true, state: 'home-toast-action', sel: '.toast', expect: ['Tanlanganlardan olib taşlandi', 'Qaytariş'], hide: ['#hMain', '#hFab'], move: TOAST_ROOM, atEdge: true, langs: LANGS, systemFont: KAA },
  // settings
  'settings-card':    { native: true, whole: true, state: 'settings', sel: '#setMain>.s-card:nth-child(1)', expect: ['Ilova tili', 'Özbekça'] },          // a card with one row: icon, label, value, chevron
  'switch-row-off':   { native: true, whole: true, state: 'settings', sel: '#awakeSw[aria-checked="false"]', expect: ['Ekran öçmasin', 'Hujjat oçiq turganda'], langs: LANGS, systemFont: KAA },          // a middle row, so no corner of the card is in it
  'switch-row-on':    { native: true, whole: true, state: 'settings-on', sel: '#awakeSw[aria-checked="true"]', expect: ['Ekran öçmasin', 'Hujjat oçiq turganda'] },
  // viewer
  // what stands in the document's place
  'card-broken':      { native: true, small: true, whole: true, state: 'card-broken', sel: '.info-card', expect: ['DOCX', 'buzuq.docx', 'Bu faylni oçişda xato böldi. Fayl buzilgan yoki format qöllab-quvvatlanmaydi.', 'Boşqa ilovada oçiş', 'Ulaşiş'], langs: LANGS, systemFont: KAA },
  'card-office':      { native: true, whole: true, state: 'card-office', sel: '.info-card', expect: ['MPP', 'Boşqa ilovada oçiş', 'Ulaşiş'], langs: LANGS },
  'card-unknown':     { native: true, whole: true, state: 'card-unknown', sel: '.info-card', expect: ['BIN', 'belgi.bin', 'Bu turdagi faylni içida körsatib bölmaydi.', 'Boşqa ilovada oçiş', 'Ulaşiş'] },
  'card-sound':       { native: true, small: true, whole: true, state: 'card-sound', sel: '.info-card', expect: ['MP3', 'ovoz.mp3', 'Telefon pleyerida oçiş', 'Boşqa ilovada oçiş', 'Ulaşiş'], langs: LANGS },
  'card-entry':       { native: true, small: true, whole: true, state: 'card-entry', sel: '.info-card', expect: ['BIN', 'belgi.bin', 'Qurilmaga saqlaş'], langs: LANGS, systemFont: KAA },
  'card-media':       { native: true, small: true, whole: true, state: 'card-media', sel: '.audio-card', expect: ['video.mp4', 'Ijro etiş'], langs: LANGS },
  'viewer-top':       { native: true, state: 'viewer-pdf', sel: '#viewer .v-top', expect: ['PDF', 'qidiruv.pdf'] },
  'page-pill':        { native: true, state: 'viewer-pdf', sel: '#pgPill', expect: ['1 / 3'], hide: ['#vbody'], move: { sel: '.pgwrap', style: { bottom: '80px' } } },          // its opacity is .94: the plain desk colour behind it
  'viewer-top-edit':  { native: true, state: 'viewer-txt', sel: '#viewer .v-top', expect: ['TXT', 'qidiruv.txt', 'Tahrirlaş'] },
  'menu-row':         { native: true, whole: true, state: 'viewer-menu', sel: '.vs-row[data-row="fav"]', expect: ['Tanlanganlarga qöşiş'], langs: LANGS, systemFont: KAA },
  'menu-row-value':   { native: true, whole: true, state: 'viewer-menu', sel: '.vs-row[data-row="page"]', expect: ['Sahifaga ötiş', '1 / 3'] },
  // the naming dialog, whole and in pieces
  'btn-primary':      { native: true, whole: true, state: 'name-dialog', sel: '.vdlg [data-a="ok"]', expect: ['Saqlaş'], langs: LANGS },
  'btn-secondary':    { native: true, whole: true, state: 'name-dialog', sel: '.vdlg [data-a="no"]', expect: ['Bekor qiliş'], langs: LANGS },
  'name-field':       { native: true, whole: true, state: 'name-dialog', sel: '.vdlg .vd-in', expect: { label: 'Tozalaş' } },
  'name-field-focus': { native: true, whole: true, state: 'name-dialog-focus', sel: '.vdlg .vd-in', expect: { label: 'Tozalaş' } },
  'name-hint':        { state: 'name-dialog', sel: '.vdlg .vd-hint', expect: [HINT], langs: LANGS },
  'name-dialog':      { native: true, wholeTop: true, state: 'name-dialog', sel: '.vdlg', expect: ['Tanlanganlarga qöşiş', 'Nomi', HINT, 'Bekor qiliş', 'Saqlaş'], hide: DIALOG_ALONE, atEdge: true, langs: LANGS, systemFont: KAA },          // over the plain scrim, not the document
  // more states of the pieces above
  'settings-card-switches': { native: true, whole: true, state: 'settings', sel: '#setMain>.s-card:nth-of-type(3)', expect: ['Tungi öqiş', 'Ekran öçmasin', 'Fayl körinişlari'] },          // hairlines between the rows, the last one without
  'name-field-empty': { native: true, whole: true, state: 'name-dialog-empty', sel: '.vdlg .vd-in', expect: { label: 'Tozalaş' } },          // the placeholder; the button to clear is there but hidden
  'name-field-long':  { native: true, whole: true, state: 'name-dialog-long', sel: '.vdlg .vd-in', expect: { label: 'Tozalaş' } },          // a name that ends in …
  'action-sheet':     { native: true, state: 'home-sheet', sel: '.act-sheet', expect: ['Shartnoma.docx', 'Nomini özgartiriş', 'Bekor qiliş'], hide: ['#home'], atEdge: true, move: { sel: '.act-sheet', style: { marginBottom: '90px' } } },          // four rows of 136.5 px
  'settings-card-rows': { native: true, whole: true, state: 'settings', sel: '#setMain>.s-card:nth-of-type(4)', expect: ['Maxfiylik siyosati', 'Litsenziyalar', 'Diagnostika'] },          // three rows of 136.5 px
  // the keyboard's focus ring.
  'settings-choice':  { native: true, whole: true, state: 'settings', sel: '#setMain>.s-seg', expect: ['Tizimga mos', 'Yoruğ', 'Tungi'], langs: ['uzc', 'ru', 'en'] },          // beside each other, and with larger text under each other
  'settings-row-focus': { native: true, oneSize: RING('settings-card'), state: 'settings-keys', sel: '#setMain>.s-card:nth-child(1)', expect: ['Ilova tili'] },          // the card's round corners cut the ring's off
  'switch-row-focus': { native: true, oneSize: RING('switch-row-off'), state: 'settings-keys-switch', sel: '#awakeSw', expect: ['Ekran öçmasin'] },          // the ring covers the row's line
  'name-dialog-keys': { native: true, wholeTop: true, oneSize: RING('name-dialog'), state: 'name-dialog-keys', sel: '.vdlg', expect: ['Tanlanganlarga qöşiş', 'Bekor qiliş', 'Saqlaş'], hide: DIALOG_ALONE, atEdge: true },          // the ring around a button
  // more states of the viewer's pieces
  'icon-btn-disabled': { native: true, oneSize: NO_TEXT, state: 'viewer-find-none', sel: '#findNext', expect: { label: 'Keyingi' } },
  'icon-btn-photo':   { native: true, oneSize: NO_TEXT, state: 'viewer-photo', sel: '#backBtn', expect: { label: 'Orqaga' }, hide: ['#vbody'] },          // a half-transparent circle on the black behind a photo
  'viewer-top-save':  { native: true, state: 'viewer-cells', sel: '#viewer .v-top', expect: ['XLSX', 'normal.xlsx', 'Saqlaş'] },
  'menu-row-off':     { native: true, whole: true, state: 'viewer-menu-switch', sel: '.vs-row[data-row="land"][aria-checked="false"]', expect: ['Ekranni yotqiziş'] },
  'menu-row-on':      { native: true, whole: true, state: 'viewer-menu-switched', sel: '.vs-row[data-row="land"][aria-checked="true"]', expect: ['Ekranni yotqiziş'] },
  // the find bar
  'find-bar':         { native: true, small: true, state: 'viewer-find', sel: '#findBar', whole: '#viewer', expect: { label: 'Hujjatdan qidiriş' }, langs: LANGS },          // just opened: the buttons look as if there were something to go to
  'find-bar-found':   { native: true, small: true, state: 'viewer-find-found', sel: '#findBar', whole: '#viewer', expect: ['3 / 200'] },          // with the focus, and the browser's own button that empties the field
  'find-bar-busy':    { native: true, state: 'viewer-find-busy', sel: '#findBar', whole: '#viewer', expect: ['… 1280'] },
  'find-bar-more':    { native: true, state: 'viewer-find-more', sel: '#findBar', whole: '#viewer', expect: ['99999 / 100000+'] },          // the widest count there is
  'find-bar-none':    { native: true, state: 'viewer-find-long', sel: '#findBar', whole: '#viewer', expect: ['0'] },          // and a text wider than the field, seen from its beginning
  'find-bar-notext':  { native: true, state: 'viewer-find-notext', sel: '#findBar', whole: '#viewer', expect: ['0'], hide: ['.toast'] },          // a scanned document: as if nothing were found; the toast says why
  // the viewer's dialogs
  'page-dialog':      { native: true, small: true, wholeTop: true, state: 'goto-page', sel: '.vdlg', expect: ['Sahifaga ötiş', 'Bekor qiliş', 'Ötiş'], hide: DIALOG_ALONE, atEdge: true, langs: LANGS },
  'page-dialog-focus': { native: true, wholeTop: true, state: 'goto-page-focus', sel: '.vdlg', expect: ['Sahifaga ötiş', 'Ötiş'], hide: DIALOG_ALONE, atEdge: true },
  'page-dialog-wrong': { native: true, small: true, wholeTop: true, state: 'goto-page-wrong', sel: '.vdlg', expect: ['Sahifaga ötiş', 'Ötiş'], hide: DIALOG_ALONE, atEdge: true, langs: LANGS },
  'question-leave':   { native: true, small: true, wholeTop: true, state: 'question-leave', sel: '.dlg', expect: ['Jadvaldagi özgarişlar saqlanmagan.', 'Saqlaş', 'Saqlamasdan çiqiş', 'Bekor qiliş'], hide: ['#viewer'], atEdge: true, langs: LANGS, systemFont: KAA },
  'question-formula': { native: true, small: true, wholeTop: true, state: 'question-formula', sel: '.dlg', expect: ['Formula oxirigaça yozilmagan.', 'Tahrirlaş', 'Formulasiz davom etiş'], hide: ['#viewer'], atEdge: true, langs: LANGS, systemFont: KAA },
  'question-finish':  { native: true, wholeTop: true, state: 'question-finish', sel: '.dlg', expect: ['Özgarişlar saqlanmagan.', 'Saqlaş', 'Saqlamasdan tugatiş', 'Bekor qiliş'], hide: ['#viewer'], atEdge: true, langs: LANGS, systemFont: KAA },
  'facts-dialog':     { native: true, small: true, wholeTop: true, state: 'file-info', sel: '.vdlg', expect: ['Fayl haqida', 'qidiruv.pdf', 'Turi', 'Yopiş'], hide: DIALOG_ALONE, atEdge: true, langs: LANGS },
  'facts-dialog-long': { native: true, wholeTop: true, state: 'file-info-long', sel: '.vdlg', expect: ['Fayl haqida', 'Hajmi', 'Yopiş'], hide: DIALOG_ALONE, atEdge: true },
  // the bar under the document
  'reader':           { native: true, small: true, state: 'reader-page', sel: '.rdpill', expect: ['Öqiş', 'Sahifa', 'Aa'], ...READER, langs: LANGS },
  'reader-read':      { native: true, state: 'reader-read', sel: '.rdpill', expect: ['Öqiş', 'Sahifa', 'Aa'], ...READER },
  'reader-busy':      { native: true, state: 'reader-busy', sel: '.rdpill', expect: ['Öqiş', 'Sahifa', 'Aa'], ...READER },          // a long document is being laid out again
  'reader-size':      { native: true, small: true, state: 'reader-size', sel: '.rdpill', expect: ['A−', '100%', 'A+', 'Aa'], ...READER },
  'reader-size-least': { native: true, state: 'reader-size-least', sel: '.rdpill', expect: ['A−', '85%', 'A+', 'Aa'], ...READER },
  'reader-size-most': { native: true, state: 'reader-size-most', sel: '.rdpill', expect: ['A−', '150%', 'A+', 'Aa'], ...READER },          // a document without a view of its pages: no line before Aa
  'reader-aa':        { native: true, state: 'reader-aa', sel: '.rdpill', expect: ['Aa'], ...READER },
  'reader-lines':     { native: true, state: 'reader-lines', sel: '.rdpill', expect: ['Çtenie', 'Sahifalarini', 'Aa'], ...READER },          // longer words than the app has in Uzbek: at 200 % Aa goes under them
  'reader-three':     { native: true, state: 'reader-three', sel: '.rdpill', expect: ['Öqiş uçun', 'Sahifalar bilan', 'Aa'], ...READER },          // and longer than in any language: three lines
  'reader-focus':     { native: true, noLayer: true, oneSize: RING('reader'), state: 'reader-keys', sel: '.rdpill', expect: ['Öqiş', 'Sahifa', 'Aa'], ...READER },
  'foot-text':        { native: true, small: true, state: 'foot-text', sel: '#vfoot', expect: ['Qatorni öraş', 'Nusxa'], langs: LANGS },
  'foot-json':        { native: true, cut: true, small: true, state: 'foot-json', sel: '#vfoot', expect: ['Çiroyli', 'Asl', 'Qatorni öraş', 'Nusxa'], langs: LANGS },
  'foot-json-raw':    { native: true, state: 'foot-json-raw', sel: '#vfoot', expect: ['Çiroyli', 'Asl', 'Qatorni öraş', 'Nusxa'] },          // the other half of each switch
  'foot-html':        { native: true, small: true, state: 'foot-html', sel: '#vfoot', expect: ['Sahifa', 'Kod'], langs: LANGS },
  'foot-html-code':   { native: true, state: 'foot-html-code', sel: '#vfoot', expect: ['Sahifa', 'Kod'] },
  'foot-html-focus':  { native: true, cut: true, asPicture: ['button:focus'], oneSize: RING('foot-html'), state: 'foot-html-keys', sel: '#vfoot', expect: ['Sahifa', 'Kod'] },          // the frame hides the ring but for the side that lies on the neighbour
  'sheet-tabs':       { native: true, small: true, state: 'foot-sheets', sel: '#vfoot', expect: ['Yanvar', 'Fevral'] },
  'sheet-tabs-many':  { native: true, cut: true, state: 'foot-sheets-many', sel: '#vfoot', expect: ['Yanvar', 'Fevral'] },          // cut off at the edge of the row, where it scrolls
  'sheet-tabs-focus': { native: true, cut: true, asPicture: ['button'], oneSize: RING('sheet-tabs'), state: 'foot-sheets-keys', sel: '#vfoot', expect: ['Yanvar', 'Fevral'] },          // the row cuts the ring off, as it does everything
  // home again: a favourite whose file is gone
  'fav-cover-missing': { native: true, whole: true, state: 'home-missing', sel: '#favList>li:nth-child(2) .cov', expect: ['PDF', 'Pasport nusxasi va boşqa hujjatlar', 'Oçib bölmaydi'], hide: ['.toast'], langs: LANGS },
  'fav-cover-narrow': { native: true, oneSize: NARROW, state: 'home', sel: '#favList>li:nth-child(3) .cov', expect: ['XLSX', 'Jadval'], move: { sel: '#favList>li:nth-child(3)', style: { marginLeft: '.19px' } } },          // fav-cover-table a hair before a whole pixel: painted 226 and 262 px wide instead of 227 and 263. Where the cover stands without a move its grid is 1 px further left as well, which no width of ours gives
  'fav-cover-hyphen': { native: true, whole: true, state: 'home-many', sel: '#favList>li:nth-child(2) .cov', expect: ['DOCX', 'Ariza — 2026-yil uçun yakuniy nusxa'] },          // the first line ends at the hyphen
  'fav-cover-hyphen-missing': { native: true, whole: true, state: 'home-many-missing', sel: '#favList>li:nth-child(2) .cov', expect: ['DOCX', 'Bayonnoma-yanvar oyi', 'Oçib bölmaydi'], hide: ['.toast'] },
  'recent-row-focus': { native: true, oneSize: RING('recent-row'), state: 'home-focus', sel: '#recent .rrow[data-i="1"]', expect: ['DOCX', 'Shartnoma.docx'], hide: ['#hFab'] },          // the ring lies inside the row
  'shelf-caption':    { native: true, whole: true, state: 'home-many', sel: '#favSec .sh-cap', expect: ['Tanlanganlar', '· 5'], langs: LANGS, systemFont: KAA },
  'shelf-caption-open': { native: true, whole: true, state: 'home-many-open', sel: '#favSec .sh-cap', expect: ['Tanlanganlar', 'Kamroq körsatiş'], langs: LANGS, systemFont: KAA },
  // the keyboard's focus ring round each kind of thing that has one (inside: menu rows). The tool puts such a piece on whole pixels by itself
  'btn-primary-focus': { native: true, oneSize: RING('btn-primary'), state: 'name-dialog-keys', sel: '.vdlg [data-a="ok"]', expect: ['Saqlaş'] },
  'icon-btn-focus':   { native: true, oneSize: NO_TEXT, state: 'home-focus-settings', sel: '#setBtn', expect: { label: 'Sozlamalar' } },
  'fav-cover-focus':  { native: true, whole: true, oneSize: RING('fav-cover'), state: 'home-focus-cover', sel: '#favList>li:nth-child(2) .cov', expect: ['PDF', 'Pasport nusxasi va boşqa hujjatlar'] },
  'fab-open-focus':   { native: true, oneSize: RING('fab-open'), state: 'home-focus-open', sel: '#openBtn', expect: ['Fayl oçiş'], hide: ['#hMain', '#newBtn'], move: FAB_ROOM },
  'page-pill-focus':  { native: true, oneSize: RING('page-pill'), state: 'viewer-pdf-keys', sel: '#pgPill', expect: ['1 / 3'], hide: ['#vbody'], move: { sel: '.pgwrap', style: { bottom: '80px' } } },
  'menu-row-focus':   { native: true, oneSize: RING('menu-row-value'), state: 'viewer-menu-keys', sel: '.vs-row[data-row="page"]', expect: ['Sahifaga ötiş', '1 / 3'] },
  'sheet-row-focus':  { native: true, oneSize: RING('sheet-row'), state: 'home-sheet-keys', sel: '.act-sheet [data-a="ren"]', expect: ['Nomini özgartiriş'] },
  // a line that ends at a hyphen
  'toast-wide':       { native: true, small: true, state: 'archive-cut', sel: '.toast', expect: ['Arxiv töliq emas: ayrim fayllar yöq yoki oçilmasligi mumkin.'], hide: ['#viewer'], move: TOAST_ROOM, atEdge: true, langs: LANGS },
  'toast-wide-one-line': { native: true, small: true, state: 'archive-cut-short', sel: '.toast', expect: ['Bu faylning paroli boşqa. Uni kiriting.'], hide: ['#viewer'], move: TOAST_ROOM, atEdge: true, langs: LANGS },
  'toast-hyphen':     { native: true, state: 'home-toast-hyphen', sel: '.toast', expect: [HYPHEN.toast], hide: ['#hMain', '#hFab'], move: TOAST_ROOM, atEdge: true },
  'sheet-row-hyphen': { native: true, whole: true, state: 'home-sheet-hyphen', sel: '.act-sheet [data-a="ren"]', expect: [HYPHEN.row] },
  'switch-row-hyphen': { native: true, whole: true, state: 'settings-hyphen', sel: '#awakeSw', expect: [HYPHEN.label, HYPHEN.hint] },
  'name-dialog-hyphen': { native: true, wholeTop: true, state: 'name-dialog-hyphen', sel: '.vdlg', expect: [HYPHEN.cancel, HYPHEN.save], hide: DIALOG_ALONE, atEdge: true },          // both buttons
  'shelf-caption-few': { native: true, whole: true, state: 'home', sel: '#favSec .sh-cap', expect: ['Tanlanganlar'] },
};

/* Every target in uz at both widths and in both colour schemes; its other languages at 360 dp, light. */
const WIDTHS = [360, 412], SCHEMES = ['light', 'dark'];
const HEIGHT = { 360: 800, 412: 892, 394: 790, 320: 640, 800: 600 };
/* Device pixels per dp of the pictures: 420 dpi, what the Compose previews are rendered at. */
const DPR = 2.625;
/* A variant's name is also the name of its @Preview. No dots in it: the render tool cuts the picture's file name at the last one.
   t100, t130, t200: the phone's font size in percent. d325, d3: another density than 2.625 (3.25, 3). */
const variantId = v => `w${v.width}${v.dpr && v.dpr !== DPR ? 'd' + String(v.dpr).replace('.', '') : ''}-${v.scheme}-t${v.text}-${v.lang}`;
/* A phone whose font size is set to 130 % and to 200 %, for every target without oneSize. 130 %, the common large setting, is always
   compared; 200 % is OFF by default, on with --large-text. The web page gets the setting as from a phone (web/textsize.js,
   tests/lib/textsize.js). Since Android 14 the sizes come from a table that differs between versions, so both sides must stand for the
   same Android: ANDROID, 15 and later. The web side takes that table of tests/fixtures/font-scale.json; the previews have Compose's
   own, which is the same one (FontScaleFixtureTest holds Compose to the fixture, PreviewsHaveTheNewestSizes in the gallery holds the
   previews to it). */
const ANDROID = 15, ALWAYS = 130, LARGEST = 200;
const atText = text => SCHEMES.map(scheme => ({ width: 360, scheme, text, lang: 'uz' }));
/* OFF by default, on with --phone: other densities, for every target. The owner's phone, 394 × 790 dp at 3.25 px per dp (520 dpi), where
   6 dp are 19.5 px; and the commonest phone, 360 × 800 dp at 3 px per dp (480 dpi), where every whole dp is whole pixels. Everything else
   is compared at 2.625; another density rounds every length in another way. */
const PHONE = [{ width: 394, dpr: 3.25, scheme: 'light', text: 100, lang: 'uz' }, { width: 360, dpr: 3, scheme: 'light', text: 100, lang: 'uz' }];
/* With both options together: larger text on those two phones. Neither follows from the other two: at 2.625 a row of 200 % came out right
   and at 3 two pixels low, because the height of its lines was rounded another way. */
const PHONE_LARGE = PHONE.flatMap(v => [ALWAYS, LARGEST].map(text => ({ ...v, text })));
/* A whole screen is made of pieces that are compared at all of these by themselves. What it adds is how they stand together, which depends on the
   width: so it has fewer looks and more widths. A small old phone, 320 × 640 dp, and a tablet, 800 × 600 dp, both at 2 px per dp. */
const SMALL = { width: 320, dpr: 2, scheme: 'light', lang: 'uz' }, TABLET = { width: 800, dpr: 2, scheme: 'light', lang: 'uz' };
const ON_SCREEN = {
  always: [...SCHEMES.map(scheme => ({ width: 360, scheme, text: 100, lang: 'uz' })), { width: 360, scheme: 'light', text: ALWAYS, lang: 'uz' }],
  large: [{ width: 360, scheme: 'light', text: LARGEST, lang: 'uz' }],
  phone: [PHONE[0], { ...SMALL, text: 100 }, { ...TABLET, text: 100 }],
  both: [{ ...PHONE[0], text: LARGEST }, { ...SMALL, text: LARGEST }, { ...TABLET, text: LARGEST }]
};
/* Text below 100 %: the page has rules of its own for it (`:root[data-text="smaller"]`), which keep what is tapped as high as it was. Always
   compared, for the targets that say `small`: one of each kind of thing with such a rule, and those whose own lengths go down with the text. */
const SMALL_TEXT = { width: 360, scheme: 'light', text: 85, lang: 'uz' };
function variantsOf(target, { largeText = false, phone = false } = {}) {
  if (target.screen) return [...ON_SCREEN.always, ...(target.langs || []).map(lang => ({ width: 360, scheme: 'light', text: 100, lang })), ...(largeText ? ON_SCREEN.large : []), ...(phone ? ON_SCREEN.phone : []), ...(phone && largeText ? ON_SCREEN.both : [])];
  const out = [];
  for (const width of WIDTHS) for (const scheme of SCHEMES) out.push({ width, scheme, text: 100, lang: 'uz' });
  for (const lang of target.langs || []) out.push({ width: 360, scheme: 'light', text: 100, lang });
  if (target.small) out.push(SMALL_TEXT);
  if (!target.oneSize) out.push(...atText(ALWAYS), ...(largeText ? atText(LARGEST) : []));
  if (phone) out.push(...PHONE);
  if (phone && largeText && !target.oneSize) out.push(...PHONE_LARGE);
  return out;
}
/* What a variant's name says it is: null for the usual ones, else the option that turns it on, or the two that do it together. */
const optionOf = id => { const dense = /^w\d+d\d+-/.test(id); return (dense ? isLargeText(id) : new RegExp(`-t${LARGEST}-`).test(id)) ? '--large-text' + (dense ? ' --phone' : '') : dense ? '--phone' : null; };
/* A variant at another text size than 100 %: its two sides must stand for the same Android. */
const isLargeText = id => /-t(?!100-)\d+-/.test(id);
/* The preview of a target is named after it: btn-primary -> fun BtnPrimary(), anywhere in the package uz.bitik.gallery.parity */
const previewName = id => id.replace(/(^|-)([a-z])/g, (_, __, c) => c.toUpperCase());

/* The pieces rebuilt by hand in parity/demo/Demo.kt, to try the tool itself (run.js --demo) */
const DEMO = ['btn-primary', 'btn-secondary', 'section-title', 'name-hint', 'recent-row', 'switch-row-off', 'switch-row-on', 'toast', 'fab-open', 'fab-new', 'icon-btn', 'search-field', 'page-pill', 'sheet-row'];

module.exports = { DEMO, NOW, LISTS, STATES, TARGETS, HEIGHT, DPR, ANDROID, variantId, variantsOf, optionOf, isLargeText, previewName };
