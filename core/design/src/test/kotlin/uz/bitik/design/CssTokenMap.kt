package uz.bitik.design

/*
 * What every token in Kotlin is on the web side. This is data: CssDrift walks through it, and through the CSS, and
 * complains about whatever is in one of them and not in the other. When a change of the CSS makes the test fail:
 *   - a value differs: change the Kotlin token;
 *   - the CSS has something new: add a token and a line here (sizes: CssSizeMap.kt), or, if native screens do not need it,
 *     a line in NOT_NATIVE (a whole rule) or NOT_A_TOKEN (one value).
 * Tokens are named by their path from BitikTheme: "colors.files.word.tile", "dimens.Home.logo".
 */

/** Custom properties of `:root` in web/index.html that are colours. */
val CUSTOM_PROPERTY_COLORS: Map<String, String> = mapOf(
    "--desk" to "colors.desk",
    "--chrome" to "colors.chrome",
    "--chrome-2" to "colors.chrome2",
    "--line" to "colors.line",
    "--ink" to "colors.ink",
    "--muted" to "colors.muted",
    "--accent" to "colors.accent",
    "--accent-soft" to "colors.accentSoft",
    "--on-accent" to "colors.onAccent",
    "--danger" to "colors.danger",
    "--paper" to "colors.paper",
    "--paper-ink" to "colors.paperInk",
    "--on-tag" to "colors.onTag",
    "--field" to "colors.field",
    "--field-ink" to "colors.fieldInk",
    "--sheet" to "colors.sheet",
    "--sheet-line" to "colors.sheetLine",
    "--code-bg" to "colors.codeBackground",
    "--c-key" to "colors.codeKey",
    "--c-str" to "colors.codeString",
    "--c-num" to "colors.codeNumber",
    "--c-lit" to "colors.codeLiteral",
    "--c-punc" to "colors.codePunctuation",
    "--f-word" to "colors.files.word.accent",
    "--tb-word" to "colors.files.word.tile",
    "--tf-word" to "colors.files.word.tileInk",
    "--tbl-word" to "colors.files.word.coverTag",
    "--tfl-word" to "colors.files.word.coverTagInk",
    "--f-sheet" to "colors.files.sheet.accent",
    "--tb-sheet" to "colors.files.sheet.tile",
    "--tf-sheet" to "colors.files.sheet.tileInk",
    "--tbl-sheet" to "colors.files.sheet.coverTag",
    "--tfl-sheet" to "colors.files.sheet.coverTagInk",
    "--f-slide" to "colors.files.slide.accent",
    "--tb-slide" to "colors.files.slide.tile",
    "--tf-slide" to "colors.files.slide.tileInk",
    "--tbl-slide" to "colors.files.slide.coverTag",
    "--tfl-slide" to "colors.files.slide.coverTagInk",
    "--f-pdf" to "colors.files.pdf.accent",
    "--tb-pdf" to "colors.files.pdf.tile",
    "--tf-pdf" to "colors.files.pdf.tileInk",
    "--tbl-pdf" to "colors.files.pdf.coverTag",
    "--tfl-pdf" to "colors.files.pdf.coverTagInk",
    "--f-text" to "colors.files.text.accent",
    "--tb-text" to "colors.files.text.tile",
    "--tf-text" to "colors.files.text.tileInk",
    "--tbl-text" to "colors.files.text.coverTag",
    "--tfl-text" to "colors.files.text.coverTagInk",
    "--f-image" to "colors.files.image.accent",
    "--tb-image" to "colors.files.image.tile",
    "--tf-image" to "colors.files.image.tileInk",
    "--tbl-image" to "colors.files.image.coverTag",
    "--tfl-image" to "colors.files.image.coverTagInk",
    "--f-video" to "colors.files.video.accent",
    "--tb-video" to "colors.files.video.tile",
    "--tf-video" to "colors.files.video.tileInk",
    "--tbl-video" to "colors.files.video.coverTag",
    "--tfl-video" to "colors.files.video.coverTagInk",
    "--f-audio" to "colors.files.audio.accent",
    "--tb-audio" to "colors.files.audio.tile",
    "--tf-audio" to "colors.files.audio.tileInk",
    "--tbl-audio" to "colors.files.audio.coverTag",
    "--tfl-audio" to "colors.files.audio.coverTagInk",
    "--f-archive" to "colors.files.archive.accent",
    "--tb-archive" to "colors.files.archive.tile",
    "--tf-archive" to "colors.files.archive.tileInk",
    "--tbl-archive" to "colors.files.archive.coverTag",
    "--tfl-archive" to "colors.files.archive.coverTagInk",
    "--f-other" to "colors.files.other.accent",
    "--tb-other" to "colors.files.other.tile",
    "--tf-other" to "colors.files.other.tileInk",
    "--tbl-other" to "colors.files.other.coverTag",
    "--tfl-other" to "colors.files.other.coverTagInk",
)

/** The other custom properties of web/index.html: the reason why they are not a colour token. */
val OTHER_CUSTOM_PROPERTIES: Map<String, String> = mapOf(
    "--L" to "the theme switch", "--D" to "the theme switch",
    "--ui" to "BitikFonts.ui", "--mono" to "BitikFonts.mono",
)

/**
 * Custom properties may be declared in the plain `:root` and nowhere else, because only that rule is compared. These are
 * the exceptions: the two rules that switch the theme, and a width that belongs to one element (SIZES has its value).
 */
val DECLARED_ELSEWHERE: Map<String, Map<String, String>> = mapOf(
    "@dark :root:not([data-theme=\"light\"])" to mapOf("--L" to "", "--D" to "initial"),
    ":root[data-theme=\"dark\"]" to mapOf("--L" to "", "--D" to "initial"),
    ".shelf" to mapOf("--cw" to "SIZES"),
    ":root[data-text=\"larger\"] .shelf" to mapOf("--cw" to "SIZES"),          // larger text: a wider cover (GROWING)
)

/** Custom properties of the editor's :root that differ from web/index.html. The editor stays a web page. */
val EDITOR_CUSTOM_PROPERTIES: Set<String> = setOf("--paper-ink", "--paper-shadow", "--ui", "--doc-font")

class RuleValue(val token: String, val selector: String, val property: String)

/** Colours written in a rule instead of a custom property. Every one in the value must be the token, and [count] of them. */
class RuleColor(val token: String, val selector: String, val property: String, val count: Int = 1)

val RULE_COLORS = listOf(
    RuleColor("colors.tagInk", ".tag", "color"),
    RuleColor("colors.coverHeading", ".cov-gen", "background", count = 2),
    RuleColor("colors.firstRunText", ".h-first p", "color"),
    RuleColor("colors.fabOpen", ".fab-open", "background"),
    RuleColor("colors.onFabOpen", ".fab-open", "color"),
    RuleColor("colors.segmentInk", ".s-seg button", "color"),
    RuleColor("colors.toggleOff", ".s-tog", "background"),
    RuleColor("colors.toggleThumb", ".s-tog::after", "background"),
    RuleColor("colors.findMatch", "::highlight(bk-find)", "background-color"),
    RuleColor("colors.onFind", "::highlight(bk-find)", "color"),
    RuleColor("colors.findCurrent", "::highlight(bk-find-cur)", "background-color"),
    RuleColor("colors.onFind", "::highlight(bk-find-cur)", "color"),
    RuleColor("colors.pdfMatch", ".pdfhl i", "background"),
    RuleColor("colors.pdfCurrent", ".pdfhl i.cur", "background"),
    RuleColor("colors.paperFieldInk", ".cellbar input", "color"),
    RuleColor("colors.paperFieldInk", ".pw input", "color"),
    RuleColor("colors.dialogScrim", ".dlg-back", "background"),
    RuleColor("colors.menuScrim", ".vsheet-back.open", "background"),
    RuleColor("colors.pdfPage", ".pdfpage", "background"),
    RuleColor("colors.pdfPageNumber", ".pdfpage .pn", "color"),
    RuleColor("colors.pdfPageNight", "#viewer.night .pdfpage", "background"),
    RuleColor("colors.pdfPageNumberNight", "#viewer.night .pdfpage .pn", "color"),
    RuleColor("colors.zoomHud", ".zhud", "background"),
    RuleColor("colors.onZoomHud", ".zhud", "color"),
    RuleColor("colors.photoBackground", "#viewer.photo", "background"),
    RuleColor("colors.photoBackground", "#viewer.photo .imgstage", "background"),
    RuleColor("colors.photoBackground", ".media", "background"),
    RuleColor("colors.photoBackground", ".media video", "background"),
    RuleColor("colors.photoLoading", "#viewer.photo .loading", "color"),
    RuleColor("colors.photoButton", "#viewer.photo #backBtn,#viewer.photo #moreBtn", "background"),
    RuleColor("colors.onPhotoButton", "#viewer.photo #backBtn,#viewer.photo #moreBtn", "color"),
)

/**
 * Text styles: the rules that apply to such an element, from the outside in. `body` and the user agent's bold `<b>` are
 * written as "body" and "<b>". One line per element, so a style that several rules arrive at has several lines.
 */
class TextUse(val token: String, vararg val rules: String)

val TEXT = listOf(
    TextUse("type.body", "body"),
    // larger text: #viewer is 14 sp only to be asked how many letters of the edit button it is wide; each of its parts has the body's size back
    TextUse("type.body", "body", ":root[data-text=\"larger\"] #viewer",
        ":root[data-text=\"larger\"] .v-top,:root[data-text=\"larger\"] .findbar,:root[data-text=\"larger\"] .vbody,:root[data-text=\"larger\"] .rdbar,:root[data-text=\"larger\"] .vfoot,:root[data-text=\"larger\"] .pgwrap"),
    TextUse("type.body", "body", "button,input,select"),
    TextUse("type.body", "body", ".s-row,.s-sw"),
    TextUse("type.body", "body", ".findbar input"),
    TextUse("type.body", "body", ".bk-langmenu button"),
    TextUse("type.bodyStrong", "body", ".rn"),
    TextUse("type.bodyStrong", "body", ".bk-langmenu button", """.bk-langmenu button[aria-checked="true"]"""),
    TextUse("type.bodyBold", "body", "<b>"),
    TextUse("type.dialogText", "body", ".dlg p"),
    TextUse("type.large", "body", ".h-field input"),
    TextUse("type.large", "body", ".vs-row"),
    TextUse("type.large", "body", ".act-sheet .acts button"),
    TextUse("type.large", "body", ".pw input"),
    TextUse("type.large", "body", ".cellbar", ".cellbar input"),
    TextUse("type.secondary", "body", ".s-v"),
    TextUse("type.secondary", "body", ".toast"),
    TextUse("type.secondary", "body", ".loading"),
    TextUse("type.secondary", "body", ".crumbs"),
    TextUse("type.secondary", "body", ".vd-field"),
    TextUse("type.secondaryNumeric", "body", ".vs-row", ".vs-row .vs-val"),
    TextUse("type.small", "body", ".seg button"),
    TextUse("type.small", "body", ".tabs button"),
    TextUse("type.small", "body", ".vd-err"),
    TextUse("type.small", "body", ".cellbar"),
    TextUse("type.small", "body", ".editbar"),
    TextUse("type.smallStrong", "body", ".seg button", """.seg button[aria-pressed="true"]"""),
    TextUse("type.smallStrong", "body", ".tabs button", """.tabs button[aria-pressed="true"]"""),
    TextUse("type.smallStrong", "body", ".cellbar", ".cellbar .ok"),
    TextUse("type.fine", "body", ".s-ver"),
    TextUse("type.fineNumeric", "body", ".rm"),
    TextUse("type.fineNumeric", "body", ".rr"),
    TextUse("type.fineNumeric", "body", ".findbar .cnt"),
    TextUse("type.fineNumeric", "body", ".vfoot .lbl"),
    TextUse("type.fineNumeric", "body", ".arc-sum"),
    TextUse("type.button", "body", ".btn"),
    TextUse("type.buttonPrimary", "body", ".btn", ".btn.primary"),
    TextUse("type.buttonSmall", "body", ".btn", ".btn.small"),
    TextUse("type.buttonSmall", "body", ".pill"),
    TextUse("type.buttonSmall", "body", ".crumbs", ".crumbs button"),
    TextUse("type.fab", "body", ".fab-open"),
    TextUse("type.toastAction", "body", ".toast", ".toast .tact"),
    TextUse("type.actionTitle", "body", ".act-sheet h2"),
    TextUse("type.captionAction", "body", ".sh-all"),
    TextUse("type.segment", "body", ".s-seg button"),
    TextUse("type.segmentSelected", "body", ".s-seg button", """.s-seg button[aria-pressed="true"]"""),
    TextUse("type.homeTitle", "body", ".h-top h1"),
    TextUse("type.settingsTitle", "body", ".s-top h1"),
    TextUse("type.firstRunTitle", "body", ".h-first h2"),
    TextUse("type.firstRunText", "body", ".h-first p"),
    TextUse("type.firstRunHint", "body", ".h-first p", ".h-first p+p"),
    TextUse("type.dialogTitle", "body", ".vdlg h2"),
    TextUse("type.dialogTitle", "body", ".dlg.diag h2"),
    TextUse("type.caption", "body", ".h-cap"),
    TextUse("type.settingsCaption", "body", ".s-cap"),
    TextUse("type.switchHint", "body", ".s-row,.s-sw", ".s-t small"),
    TextUse("type.tag", "body", ".tag"),
    TextUse("type.tagNarrow", "body", ".tag", "@narrow #vTag"),
    TextUse("type.tagNarrow", "body", ".tag", "@narrow-text #vTag"),
    TextUse("type.tagLarge", "body", ".tag", ".info-card .tag"),
    TextUse("type.fileTile", "body", ".ft"),
    TextUse("type.firstRunTile", "body", ".h-tiles b"),
    // larger text: the first-run page is given the size of these letters, so that its container query counts in them; nothing else inherits it
    TextUse("type.firstRunTile", "body", ":root[data-text=\"larger\"] .h-first", ".h-tiles b"),
    TextUse("type.coverTag", "body", ".cov-gen b"),
    TextUse("type.coverChip", "body", ".cov-chip"),
    TextUse("type.coverName", "body", ".cov-n"),
    TextUse("type.coverName", "body", ".fwarn"),
    TextUse("type.viewerTitle", "body", ".v-top .tt b"),
    TextUse("type.viewerMeta", "body", ".v-top .tt span"),
    TextUse("type.note", "body", ".note"),
    TextUse("type.note", "body", ".dlg p", ".dlg.diag .diag-note"),
    TextUse("type.editBar", "body", ".editbar", ".editbar span"),
    TextUse("type.cellAddress", "body", ".cellbar", "<b>", ".cellbar b"),
    TextUse("type.archiveName", "body", ".arc-list .nm b"),
    TextUse("type.archiveMeta", "body", ".arc-list .nm span"),
    TextUse("type.infoText", "body", ".info-card p"),
    TextUse("type.facts", "body", ".vd-facts"),
    TextUse("type.factsValue", "body", ".vd-facts", ".vd-facts dd"),
    TextUse("type.fieldNumeric", "body", ".vd-field", ".vd-field input"),
    TextUse("type.field", "body", ".vd-field", ".vd-field input", ".vd-in input"),
    TextUse("type.fieldHint", "body", ".vd-hint"),
    TextUse("type.pageCounter", "body", ".pgpill"),
    TextUse("type.zoomHud", "body", ".zhud"),
    TextUse("type.pdfPageNumber", "body", ".pdfpage .pn"),
    TextUse("type.readerButton", "body", ".rdpill button"),
    TextUse("type.readerPercent", "body", ".rdpill .rdval"),
    TextUse("type.readerAa", "body", ".rdpill button", ".rdpill .rdaa"),
    TextUse("type.readerSmaller", "body", ".rdpill button", ".rdpill .rdsize button", ".rdpill .rdsize .sm"),
    TextUse("type.readerLarger", "body", ".rdpill button", ".rdpill .rdsize button", ".rdpill .rdsize .lg"),
    TextUse("type.code", "body", ".code"),
    TextUse("type.codeLiteral", "body", ".code", ".code .l"),
    TextUse("type.diagnostics", "body", ".diag-text"),
)

/** Corner radii. */
val RADII = listOf(
    RuleValue("shapes.button", ".btn", "border-radius"),
    RuleValue("shapes.buttonSmall", ".btn.small", "border-radius"),
    RuleValue("shapes.buttonSmall", ".pill", "border-radius"),
    RuleValue("shapes.iconButton", ".icon-btn", "border-radius"),
    RuleValue("shapes.iconButton", ".vd-clr", "border-radius"),
    RuleValue("shapes.roundButton", ".hbtn", "border-radius"),
    RuleValue("shapes.roundButton", "#viewer.photo #backBtn,#viewer.photo #moreBtn", "border-radius"),
    RuleValue("shapes.editIconButton", "@narrow #editBtn", "border-radius"),
    RuleValue("shapes.editIconButton", "@narrow-text #editBtn", "border-radius"),
    RuleValue("shapes.textButton", ".sh-all", "border-radius"),
    RuleValue("shapes.crumb", ".crumbs button", "border-radius"),
    RuleValue("shapes.fab", ".h-fab>button", "border-radius"),
    RuleValue("shapes.searchField", ".h-field", "border-radius"),
    RuleValue("shapes.searchField", ".h-field .icon-btn", "border-radius"),
    RuleValue("shapes.input", ".findbar input", "border-radius"),
    RuleValue("shapes.input", ".vd-field input", "border-radius"),
    RuleValue("shapes.input", ".pw input", "border-radius"),
    RuleValue("shapes.cellInput", ".cellbar input", "border-radius"),
    RuleValue("shapes.cellInput", ".cellbar .ok", "border-radius"),
    RuleValue("shapes.segmentTrack", ".s-seg", "border-radius"),
    RuleValue("shapes.segment", ".s-seg button", "border-radius"),
    RuleValue("shapes.segmented", ".seg", "border-radius"),
    RuleValue("shapes.sheetTab", ".tabs button", "border-radius"),
    RuleValue("shapes.toggle", ".s-tog", "border-radius"),
    RuleValue("shapes.toggleThumb", ".s-tog::after", "border-radius"),
    RuleValue("shapes.menuSwitch", ".vs-sw", "border-radius"),
    RuleValue("shapes.menuSwitchThumb", ".vs-sw::after", "border-radius"),
    RuleValue("shapes.tag", ".tag", "border-radius"),
    RuleValue("shapes.tagLarge", ".info-card .tag", "border-radius"),
    RuleValue("shapes.fileTile", ".ft", "border-radius"),
    RuleValue("shapes.cover", ".cov", "border-radius"),
    RuleValue("shapes.coverPage", ".cov-pg", "border-radius"),
    RuleValue("shapes.coverTag", ".cov-gen b", "border-radius"),
    RuleValue("shapes.coverChip", ".cov-chip", "border-radius"),
    RuleValue("shapes.firstRunTile", ".h-tiles i", "border-radius"),
    RuleValue("shapes.firstRunTag", ".h-tiles b", "border-radius"),
    RuleValue("shapes.list", ".rlist", "border-radius"),
    RuleValue("shapes.card", ".s-card", "border-radius"),
    RuleValue("shapes.card", ".audio-card", "border-radius"),
    RuleValue("shapes.card", ".info-card", "border-radius"),
    RuleValue("shapes.passwordCard", ".pw", "border-radius"),
    RuleValue("shapes.archiveRow", ".arc-list li", "border-radius"),
    RuleValue("shapes.dialog", ".dlg", "border-radius"),
    RuleValue("shapes.actionSheet", ".dlg.act-sheet", "border-radius"),
    RuleValue("shapes.actionRow", ".act-sheet .acts button", "border-radius"),
    RuleValue("shapes.menuSheet", ".vsheet", "border-radius"),
    RuleValue("shapes.menuHandle", ".vs-handle::before", "border-radius"),
    RuleValue("shapes.languageMenu", ".bk-langmenu", "border-radius"),
    RuleValue("shapes.languageMenuRow", ".bk-langmenu button", "border-radius"),
    RuleValue("shapes.flag", ".bk-flag", "border-radius"),
    RuleValue("shapes.note", ".note", "border-radius"),
    RuleValue("shapes.diagnostics", ".diag-text", "border-radius"),
    RuleValue("shapes.toast", ".toast", "border-radius"),
    RuleValue("shapes.pageCounter", ".pgpill", "border-radius"),
    RuleValue("shapes.zoomHud", ".zhud", "border-radius"),
    RuleValue("shapes.pdfMatch", ".pdfhl i", "border-radius"),
    RuleValue("shapes.round", ".rdpill", "border-radius"),
    RuleValue("shapes.round", ".rdpill button", "border-radius"),
    RuleValue("shapes.round", ".spin", "border-radius"),
    RuleValue("shapes.round", ".audio-card .disc", "border-radius"),
)

val SHADOWS = listOf(
    RuleValue("shadows.firstRunTile", ".h-tiles i", "box-shadow"),
    RuleValue("shadows.fabNew", ".fab-new", "box-shadow"),
    RuleValue("shadows.fabOpen", ".fab-open", "box-shadow"),
    RuleValue("shadows.segment", """.s-seg button[aria-pressed="true"]""", "box-shadow"),
    RuleValue("shadows.toggleThumb", ".s-tog::after", "box-shadow"),
    RuleValue("shadows.menuSwitchThumb", ".vs-sw::after", "box-shadow"),
    RuleValue("shadows.dialog", ".dlg", "box-shadow"),
    RuleValue("shadows.menuSheet", ".vsheet", "box-shadow"),
    RuleValue("shadows.toast", ".toast", "box-shadow"),
    RuleValue("shadows.pageCounter", ".pgpill", "box-shadow"),
    RuleValue("shadows.readerPill", ".rdpill", "box-shadow"),
    RuleValue("shadows.pdfPage", ".pdfpage", "box-shadow"),
    RuleValue("shadows.languageMenu", ".bk-langmenu", "box-shadow"),
)

/** A transition or animation: its time and its curve (the first one of a list counts; `visibility` only follows it). */
class Transition(val duration: String, val easing: String, val selector: String, val property: String = "transition")

val TRANSITIONS = listOf(
    Transition("motion.toggleMs", "motion.ease", ".s-tog"),
    Transition("motion.toggleMs", "motion.ease", ".s-tog::after"),
    Transition("motion.toggleMs", "motion.ease", ".vs-sw"),
    Transition("motion.toggleMs", "motion.ease", ".vs-sw::after"),
    Transition("motion.toggleMs", "motion.ease", "@motion .rdpill button"),
    Transition("motion.sheetMs", "motion.sheetEasing", ".vsheet"),
    Transition("motion.scrimMs", "motion.ease", ".vsheet-back"),
    Transition("motion.pageCounterInMs", "motion.ease", ".pgpill.show,.pgpill:focus-visible"),
    Transition("motion.pageCounterOutMs", "motion.ease", ".pgpill"),
    Transition("motion.zoomHudInMs", "motion.ease", ".zhud.show"),
    Transition("motion.zoomHudOutMs", "motion.ease", ".zhud"),
    Transition("motion.spinnerMs", "motion.spinnerEasing", ".spin", "animation"),
)

/** `:active` rules: what a pressed element looks like. "fill" is `BitikPress.fill`, the others are named in BitikPress. */
val PRESSED = mapOf(
    ".icon-btn" to "fill", ".sh-all" to "fill", ".rmain" to "fill", ".s-row" to "fill", ".s-sw" to "fill",
    ".act-sheet .acts button" to "fill", ".arc-list li" to "fill", ".rdpill button" to "fill", ".vs-row" to "fill",
    ".btn" to "motion.pressedButtonScale", ".cov" to "motion.pressedCoverScale", ".h-fab>button" to "motion.pressedFabScale",
)

/** The media queries of the CSS and their short names in these maps. */
val MEDIA: Map<String, String> = mapOf(
    "@media (max-width:419.98px)" to "@narrow",                    // dimens.narrowScreen
    // the same limit while the text is larger: 30 letters of the edit button's 14 sp (docs/large-text.md); CssDrift.mediaQueries holds the two together
    "@container viewer (max-width:29.99em)" to "@narrow-text",
    "@container (max-width:16.99em)" to "@facts-narrow",            // file facts in a dialog narrower than 17 of its letters
    "@media (min-width:700px)" to "@wide",                         // dimens.wideScreen
    "@media (max-height:430px)" to "@low",                         // dimens.lowScreen
    "@container (max-width:21.99em)" to "@sheetsInARow",           // larger text, first run: no room for the fan of three sheets, 22 times their letters' size
    "@media (prefers-color-scheme: dark)" to "@dark",
    "@media (prefers-reduced-motion:reduce)" to "@reduced",        // see BitikMotion
    "@media (prefers-reduced-motion:no-preference)" to "@motion",
)

/**
 * `style="..."` in the HTML and in the templates of the scripts of web/index.html and web/\*.js, each with what it is on the
 * native side. Tokens as in [Size]; `{type.x}` is the size of a text style.
 * NOT seen by the test: styles that scripts set one by one (`e.style.width = ...`, `setProperty`), which are positions and
 * zoom computed while the app runs, and attributes of SVG drawings (icons, flags).
 */
val INLINE_STYLES: Map<String, String> = mapOf(
    "--fc:var(--f-word)" to "colors.files.word.accent", "--fc:var(--f-pdf)" to "colors.files.pdf.accent",
    "--fc:var(--f-sheet)" to "colors.files.sheet.accent",
    "--fc:\${famColor(d.fam)}" to "the accent of the file's type", "--fc:\${famColor(dd.fam)}" to "the accent of the file's type",
    "\${tint(d.fam)}" to "FileTypeColors.tile and tileInk", "\${tint(d.fam, 1)}" to "FileTypeColors.coverTag and coverTagInk",
    "margin-left:-{dimens.Viewer.barButtonOverhang}" to "the Back button", "margin-right:-{dimens.Viewer.barButtonOverhang}" to "the More button",
    "color:var(--danger);font-size:{type.small}" to "a wrong password: type.small",
    "margin:0;color:var(--muted);font-size:{type.secondary}" to "under the name of a sound: type.secondary",
    "border:0;cursor:pointer" to "the play button of a sound", "width:100%" to "fills its parent", "visibility:hidden" to "not drawn yet",
    "text-align:\${al === 'both' ? 'justify' : al}" to "a paragraph of a document: web engine",
    "margin:{dimens.Viewer.noteMarginV} {dimens.Viewer.noteMarginH}" to "a note above a document", "margin:{dimens.Viewer.noteMarginH}" to "a note above text",
    "color:#888;font-size:14px;font-weight:400" to "text of a slide or a page: web engine", "font-weight:400;color:#888;font-size:14px" to "text of a slide or a page: web engine",
    "font-size:15px;font-weight:400" to "text of a slide or a page: web engine",
)

/**
 * Rules that no native screen draws, and why. Content of Word, Excel, PowerPoint and HTML documents stays in the web
 * engine (docs/native-migration.md, decision 2). "x*" means every selector that starts with x;
 * of a list of selectors every one has to match.
 */
val NOT_NATIVE: Map<String, String> = mapOf(
    ".paper*" to "a text document's page: web engine",
    ".slide-card*" to "a slide: web engine",
    "table.grid*" to "a sheet: web engine",
    ".docxhost*" to "Word pages: web engine",
    ".zin" to "the box around every document that zooms with it: web engine",
    "#viewer.night .docxhost*" to "Word pages: web engine", "#viewer.night .paper*" to "a text document's page: web engine",
    "#viewer.night .night-page*" to "a slide or a sheet: web engine",
    "iframe.htmlview" to "an HTML file: web engine",
    ".bk-langbtn" to "the editor's language button: web engine",
)
