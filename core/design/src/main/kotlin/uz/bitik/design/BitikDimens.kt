package uz.bitik.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp

/**
 * The gaps between things: every step that the CSS really uses in `gap`, and no other. The CSS has no spacing scale with
 * names, so the steps are named by their size.
 */
@Immutable
object BitikSpace {
    val gap1 = 1.dp
    val gap2 = 2.dp
    val gap4 = 4.dp
    val gap6 = 6.dp
    val gap8 = 8.dp
    val gap9 = 9.dp
    val gap10 = 10.dp
    val gap12 = 12.dp
    val gap14 = 14.dp
    val gap16 = 16.dp
    val gap18 = 18.dp
    val gap20 = 20.dp
}

/**
 * Sizes of the CSS (1 px = 1 dp), by the place they are used in; the rules are in the comments. Safe-area parts of the CSS
 * (`env(safe-area-inset-*)`) are window insets on the native side and not repeated here. The gaps are in [BitikSpace].
 */
@Immutable
object BitikDimens {
    /** `:focus-visible`: the keyboard focus ring, in `accent` */
    val focusRing = 2.dp
    /** `:focus-visible`, `.cov:focus-visible`: outside the element */
    val focusRingOffset = 2.dp
    /** `.rmain:focus-visible,.s-row:focus-visible,.s-sw:focus-visible`: inside a row of a card */
    val focusRingOffsetRow = (-2).dp
    /** `.vs-row:focus-visible`: inside a row of the menu */
    val focusRingOffsetMenuRow = (-3).dp
    /** `.gut`: the space between the content and the edge of the screen (or the cutout, if wider) */
    val gutter = 16.dp
    /** `@wide .h-main>*,.s-main>*`, `.note`: lists on a wide screen, from [wideScreen] on */
    val contentMaxWidth = 720.dp
    /** `.btn` */
    val buttonPaddingV = 12.dp
    /** `.btn` */
    val buttonPaddingH = 16.dp
    /** `.btn.primary` */
    val buttonPrimaryPadding = 16.dp
    /** `.btn.small` */
    val buttonSmallPaddingV = 8.dp
    /** `.btn.small` */
    val buttonSmallPaddingH = 12.dp
    /** `.icon-btn`, `@narrow #editBtn` */
    val iconButton = 42.dp
    /** `.hbtn`, `#viewer.photo #backBtn,#viewer.photo #moreBtn` */
    val roundButton = 44.dp
    /** `.sh-all`: the smallest touch target of the text buttons */
    val minTouch = 44.dp
    /** `.spin` */
    val spinner = 28.dp
    /** `.spin` */
    val spinnerStroke = 3.dp
    /** `.rrow`: every border and separator. A browser draws it as whole device pixels, rounded down: use `BitikTheme.hairline` */
    val hairline = 1.dp

    /** `@media (max-width:419.98px)`: narrower than this, the viewer's bar is packed tighter (`#editBtn`, `#vTag`). */
    val narrowScreen = 420.dp
    /** `@media (min-width:700px)` */
    val wideScreen = 700.dp
    /** `@media (max-height:430px)`: up to this height dialogs are packed tighter ([Dialog.lowPaddingV] ...) */
    val lowScreen = 430.dp

    // `BitikTheme.dimens.home.logo` is the same as `BitikDimens.Home.logo`
    val icon: Icon get() = Icon
    val home: Home get() = Home
    val settings: Settings get() = Settings
    val dialog: Dialog get() = Dialog
    val viewer: Viewer get() = Viewer

    /** Icon sizes. */
    @Immutable
    object Icon {
        /** `svg.i`, `.act-sheet .acts svg`, `@narrow #editBtn svg` */
        val standard = 22.dp
        /** `.h-qi`: the magnifier */
        val small = 18.dp
        /** `.fwarn svg` */
        val warning = 13.dp
        /** `.rr svg` */
        val rowState = 14.dp
        /** `.fab-open svg` */
        val fab = 20.dp
        /** `.s-ic svg` */
        val settings = 20.dp
        /** `.s-chev svg` */
        val chevron = 18.dp
        /** `.vd-clr svg` */
        val clear = 18.dp
        /** `.vs-row .vs-ic svg` */
        val menu = 21.dp
        /** `.tag.dir svg` */
        val folder = 20.dp
        /** `.pill svg` */
        val pill = 17.dp
        /** `.audio-card .disc svg` */
        val audio = 52.dp
    }

    /** The home page. */
    @Immutable
    object Home {
        /** `.h-top` */
        val topPaddingTop = 16.dp
        /** `.h-top` */
        val topPaddingBottom = 2.dp
        /** `.h-top` */
        val topPaddingEnd = 8.dp
        /** `.h-logo` */
        val logo = 40.dp
        /** `.h-search` */
        val searchPaddingTop = 8.dp
        /** `.h-search` */
        val searchPaddingBottom = 6.dp
        /** `.h-field` */
        val searchHeight = 44.dp
        /** `.h-field` */
        val searchPaddingStart = 12.dp
        /** `.h-field:focus-within`: inside the field */
        val searchFocusRing = 2.dp
        /** `.h-field .icon-btn` */
        val searchClear = 44.dp
        /** `.h-main` */
        val listPaddingTop = 2.dp
        /** `.h-main`: lets the last row scroll clear of the floating buttons */
        val listPaddingBottom = 96.dp
        /** `.h-cap` */
        val captionPaddingTop = 12.dp
        /** `.h-cap` */
        val captionPaddingH = 4.dp
        /** `.h-cap` */
        val captionPaddingBottom = 6.dp
        /** `.rgrp+.rgrp .h-cap,#favSec:not([hidden])+#recent .h-cap`: a caption after another group */
        val captionPaddingTopNext = 14.dp
        /** `.sh-cap` */
        val shelfCaptionMinHeight = 32.dp
        /** `.sh-cap .h-cap` */
        val shelfCaptionPaddingV = 4.dp
        /** `.sh-all`: the 44 dp touch target sticks out of the 32 dp caption row, above and below */
        val captionActionOverhangV = 4.dp
        /** `.sh-all`: its padding sticks out of the gutter, so that the word ends at the edge of the content */
        val captionActionOverhangEnd = 12.dp
        /** `.sh-all` */
        val captionActionPaddingH = 12.dp
        /** `.shelf`, `.shelf.all` */
        val coverMinWidth = 84.dp
        /** `.shelf` */
        val coverWidthInset = 58.dp
        /** `.shelf`: between the two: (screen width - [coverWidthInset]) / [coverPerScreen] */
        val coverMaxWidth = 100.dp
        /** `.shelf` */
        val shelfPaddingV = 6.dp
        /** `#favList.rlist`: favourites as rows, while searching */
        val favouriteRowsMarginTop = 2.dp
        /** `.cov-gen` */
        val coverPaddingTop = 10.dp
        /** `.cov-gen`, `.cov-gen.grid` */
        val coverPaddingH = 9.dp
        /** `.cov-gen` */
        val coverPaddingBottom = 16.dp
        /** `.cov-gen` */
        val coverHeadingHeight = 2.dp
        /** `.cov-gen` */
        val coverTextGap = 5.dp
        /** `.cov-gen`: from one line of text to the next; the line itself is the rest after [coverTextGap] */
        val coverTextStep = 7.dp
        /** `.cov-gen` */
        val coverTextTop = 17.dp
        /** `.cov-gen`, `.cov-gen.grid`: the lines are this much narrower than the cover, both sides together */
        val coverPatternInset = 18.dp
        /** `.cov-gen` */
        val coverTextHeight = 28.dp
        /** `.cov-gen.grid` */
        val coverGridTop = 9.dp
        /** `.cov-gen.grid` */
        val coverGridLine = 1.dp
        /** `.cov-gen.grid` */
        val coverGridGap = 11.dp
        /** `.cov-gen.grid`: from one row to the next; the line itself is the rest after [coverGridGap] */
        val coverGridStep = 12.dp
        /** `.cov-gen.grid` */
        val coverGridRowsTop = 10.dp
        /** `.cov-gen.grid` */
        val coverGridRowsHeight = 48.dp
        /** `.cov-gen.grid` */
        val coverGridHeight = 49.dp
        /** `.cov-gen b` */
        val coverTagMinWidth = 44.dp
        /** `.cov-gen b` */
        val coverTagPaddingV = 7.dp
        /** `.cov-gen b` */
        val coverTagPaddingH = 8.dp
        /** `.cov-chip` */
        val coverChipInset = 5.dp
        /** `.cov-chip` */
        val coverChipPaddingV = 2.dp
        /** `.cov-chip` */
        val coverChipPaddingH = 5.dp
        /** `.rmain` */
        val rowMinHeight = 56.dp
        /** `.rmain` */
        val rowPaddingV = 10.dp
        /** `.rmain` */
        val rowPaddingEnd = 14.dp
        /** `.rmain` */
        val rowPaddingStart = 12.dp
        /** `.ft` */
        val fileTile = 36.dp
        /** `.h-none` */
        val emptyPaddingV = 48.dp
        /** `.h-first` */
        val firstRunPaddingV = 24.dp
        /** `.h-first p` */
        val firstRunTextMaxWidth = 340.dp
        /** `.h-tiles` */
        val firstRunTilesWidth = 220.dp
        /** `.h-tiles` */
        val firstRunTilesHeight = 130.dp
        /** `.h-tiles i` */
        val firstRunTileWidth = 76.dp
        /** `.h-tiles i` */
        val firstRunTileHeight = 96.dp
        /** `.h-tiles i` */
        val firstRunTilePadding = 8.dp
        /** `.h-tiles i:nth-child(1)` */
        val firstRunTile1Left = 14.dp
        /** `.h-tiles i:nth-child(1)`, `.h-tiles i:nth-child(3)`: the left and the right tile */
        val firstRunTileOuterTop = 18.dp
        /** `.h-tiles i:nth-child(2)` */
        val firstRunTile2Left = 72.dp
        /** `.h-tiles i:nth-child(2)` */
        val firstRunTileMiddleTop = 4.dp
        /** `.h-tiles i:nth-child(3)` */
        val firstRunTile3Left = 130.dp
        /** `.h-tiles b` */
        val firstRunTagPaddingV = 3.dp
        /** `.h-tiles b` */
        val firstRunTagPaddingH = 6.dp
        /** `.h-fab` */
        val fabBottom = 20.dp
        /** `.h-fab>button` */
        val fabHeight = 52.dp
        /** `.fab-new` */
        val fabNewWidth = 52.dp
        /** `.fab-open` */
        val fabOpenPaddingEnd = 22.dp
        /** `.fab-open` */
        val fabOpenPaddingStart = 20.dp
        /** `.shelf --cw`: how many covers a strip shows, the last one peeking in */
        const val coverPerScreen = 3.5f
        /** `.cov-pg`: width to height */
        const val coverAspectRatio = 86f / 112f
        /** `.cov-gen`: the first, darker line is this part of the cover's width */
        const val coverHeadingWidth = .55f
        /** `.cov-gen.grid`: columns of a spreadsheet's cover */
        const val coverGridColumns = 3f
        /** `.h-tiles i`: how the outer tiles lean, in degrees */
        const val firstRunTileTilt = 10f
    }

    /** The Settings page. */
    @Immutable
    object Settings {
        /** `.s-top` */
        val topPaddingTop = 10.dp
        /** `.s-top` */
        val topPaddingBottom = 6.dp
        /** `.s-top` */
        val topPaddingStart = 4.dp
        /** `.s-main` */
        val listPaddingTop = 8.dp
        /** `.s-main` */
        val listPaddingBottom = 24.dp
        /** `.s-cap` */
        val captionPaddingTop = 18.dp
        /** `.s-cap` */
        val captionPaddingH = 4.dp
        /** `.s-cap` */
        val captionPaddingBottom = 8.dp
        /** `.s-row` */
        val rowMinHeight = 52.dp
        /** `.s-row` */
        val rowPaddingV = 6.dp
        /** `.s-row` */
        val rowPaddingEnd = 12.dp
        /** `.s-row` */
        val rowPaddingStart = 14.dp
        /** `.s-seg` */
        val segmentsMarginBottom = 10.dp
        /** `.s-seg` */
        val segmentsPadding = 4.dp
        /** `.s-seg button` */
        val segmentMinHeight = 44.dp
        /** `.s-seg button` */
        val segmentPaddingV = 4.dp
        /** `.s-seg button` */
        val segmentPaddingH = 6.dp
        /** `.s-sw` */
        val switchRowMinHeight = 64.dp
        /** `.s-sw` */
        val switchRowPaddingV = 8.dp
        /** `.s-sw` */
        val switchRowPaddingH = 14.dp
        /** `.s-tog` */
        val toggleWidth = 52.dp
        /** `.s-tog` */
        val toggleHeight = 32.dp
        /** `.s-tog::after` */
        val toggleInset = 2.dp
        /** `.s-tog::after` */
        val toggleThumb = 28.dp
        /** `.s-sw[aria-checked="true"] .s-tog::after`: how far the thumb moves */
        val toggleTravel = 20.dp
        /** `.s-ver` */
        val versionPadding = 16.dp
    }

    /** Dialogs, the actions sheet, the menu sheet and the language menu. */
    @Immutable
    object Dialog {
        /** `.dlg-back` */
        val screenPadding = 16.dp
        /** `.dlg` */
        val padding = 18.dp
        /** `.dlg` */
        val maxWidth = 360.dp
        /** `.dlg.diag` */
        val diagnosticsMaxWidth = 560.dp
        /** `.dlg.diag`, `.vdlg`: a dialog is at most the screen height minus this */
        val heightInset = 32.dp
        /** `.diag-text` */
        val diagnosticsMinHeight = 96.dp
        /** `.diag-text` */
        val diagnosticsPaddingV = 10.dp
        /** `.diag-text` */
        val diagnosticsPaddingH = 12.dp
        /** `@low .dlg-back:has(.vdlg)`: on a screen not taller than [lowScreen] (a landscape phone with the keyboard): `screenPadding` becomes this */
        val lowScreenPadding = 8.dp
        /** `@low .vdlg`: the same for `padding`; the gap becomes `space.gap8` */
        val lowPaddingV = 12.dp
        /** `@low .vdlg`: the same for `padding` */
        val lowPaddingH = 16.dp
        /** `@low .vdlg`: the same for `heightInset` */
        val lowHeightInset = 16.dp
        /** `.vd-acts .btn` */
        val buttonMinHeight = 44.dp
        /** `.vd-acts .btn` */
        val buttonMinWidth = 88.dp
        /** `.vd-field input` */
        val fieldHeight = 48.dp
        /** `.vd-field input` */
        val fieldPaddingH = 14.dp
        /** `.vd-in input`: room for the clear button inside the field */
        val fieldPaddingEndWithClear = 46.dp
        /** `.vd-clr` */
        val fieldClearInset = 2.dp
        /** `.vd-clr` */
        val fieldClear = 44.dp
        /** `.dlg-back.sheet-back` */
        val actionSheetScreenPadding = 8.dp
        /** `.dlg.act-sheet` */
        val actionSheetMaxWidth = 480.dp
        /** `.dlg.act-sheet` */
        val actionSheetPaddingTop = 14.dp
        /** `.dlg.act-sheet`: sides and bottom */
        val actionSheetPadding = 8.dp
        /** `.act-sheet h2` */
        val actionTitleMarginH = 12.dp
        /** `.act-sheet h2` */
        val actionTitleMarginBottom = 6.dp
        /** `.act-sheet .acts button` */
        val actionRowMinHeight = 52.dp
        /** `.act-sheet .acts button` */
        val actionRowPaddingH = 12.dp
        /** `.vsheet` */
        val menuMaxWidth = 560.dp
        /** `.vsheet`: what stays free above the tallest menu */
        val menuTopGap = 24.dp
        /** `.vsheet`: above the navigation bar */
        val menuPaddingBottom = 10.dp
        /** `.vs-handle` */
        val menuHandleArea = 22.dp
        /** `.vs-handle::before` */
        val menuHandleWidth = 40.dp
        /** `.vs-handle::before` */
        val menuHandleHeight = 4.dp
        /** `.vs-row` */
        val menuRowMinHeight = 52.dp
        /** `.vs-row` */
        val menuRowPaddingV = 4.dp
        /** `.vs-row` */
        val menuRowPaddingH = 18.dp
        /** `.vs-sw` */
        val menuSwitchWidth = 46.dp
        /** `.vs-sw` */
        val menuSwitchHeight = 28.dp
        /** `.vs-sw::after` */
        val menuSwitchInset = 2.dp
        /** `.vs-sw::after` */
        val menuSwitchThumb = 24.dp
        /** `.vs-row[aria-checked="true"] .vs-sw::after` */
        val menuSwitchTravel = 18.dp
        /** `.bk-langmenu` */
        val languageMenuPadding = 6.dp
        /** `.bk-langmenu` */
        val languageMenuMinWidth = 220.dp
        /** `.bk-langmenu button` */
        val languageRowPaddingV = 11.dp
        /** `.bk-langmenu button` */
        val languageRowPaddingH = 12.dp
    }

    /** The viewer around the document. */
    @Immutable
    object Viewer {
        /** `.v-top`, `.findbar`, `.vfoot`: the top bar, the find bar and the footer */
        val barPaddingV = 6.dp
        /** `@narrow .v-top .tt`: below [narrowScreen] */
        val titlePaddingStartNarrow = 4.dp
        /** `.tag` */
        val tagMinWidth = 44.dp
        /** `.tag` */
        val tagHeight = 28.dp
        /** `.tag` */
        val tagPaddingH = 6.dp
        /** `@narrow #vTag`: below [narrowScreen] */
        val tagNarrowMinWidth = 36.dp
        /** `@narrow #vTag`: below [narrowScreen] */
        val tagNarrowHeight = 30.dp
        /** `@narrow #vTag`: below [narrowScreen] */
        val tagNarrowPaddingH = 4.dp
        /** `.info-card .tag` */
        val tagLargeMinWidth = 64.dp
        /** `.info-card .tag` */
        val tagLargeHeight = 40.dp
        /** `.pill` */
        val pillPaddingV = 7.dp
        /** `.pill` */
        val pillPaddingH = 11.dp
        /** `.findbar input` */
        val findFieldHeight = 40.dp
        /** `.findbar input` */
        val findFieldPaddingH = 12.dp
        /** `.findbar .cnt` */
        val findCountMinWidth = 58.dp
        /** `.seg button` */
        val segmentedPaddingV = 7.dp
        /** `.seg button` */
        val segmentedPaddingH = 11.dp
        /** `.tabs button` */
        val sheetTabPaddingV = 7.dp
        /** `.tabs button` */
        val sheetTabPaddingH = 12.dp
        /** `.editbar` */
        val editBarPaddingV = 7.dp
        /** `.cellbar` */
        val cellBarPaddingV = 7.dp
        /** `.cellbar input`, `.cellbar .ok` */
        val cellFieldHeight = 38.dp
        /** `.cellbar input` */
        val cellFieldPaddingH = 10.dp
        /** `.cellbar .ok` */
        val cellOkPaddingH = 14.dp
        /** `.note` */
        val noteMarginV = 10.dp
        /** `.note` */
        val notePaddingV = 10.dp
        /** `.note` */
        val notePaddingH = 12.dp
        /** `.toast` */
        val toastBottom = 24.dp
        /** `.toast` */
        val toastPaddingV = 10.dp
        /** `.toast` */
        val toastPaddingH = 16.dp
        /** `.toast`: a toast is at most the screen width minus this */
        val toastWidthInset = 32.dp
        /** `.toast .tact` */
        val toastActionMarginStart = 14.dp
        /** `.toast .tact` */
        val toastActionPaddingV = 4.dp
        /** `.toast .tact` */
        val toastActionPaddingH = 2.dp
        /** `.pgwrap` */
        val pageCounterBottom = 20.dp
        /** `.pgpill` */
        val pageCounterHeight = 44.dp
        /** `.pgpill` */
        val pageCounterMinWidth = 72.dp
        /** `.pgpill` */
        val pageCounterPaddingH = 20.dp
        /** `.zhud` */
        val zoomHudTop = 72.dp
        /** `.zhud` */
        val zoomHudPaddingV = 9.dp
        /** `.zhud` */
        val zoomHudPaddingH = 16.dp
        /** `.rdpill` */
        val readerPillBottom = 14.dp
        /** `.rdpill` */
        val readerPillPadding = 4.dp
        /** `.rdpill`: at most the screen width minus this */
        val readerPillWidthInset = 16.dp
        /** `.rdpill button`: also its smallest width */
        val readerButton = 46.dp
        /** `.rdpill button` */
        val readerButtonPaddingH = 16.dp
        /** `.rdpill .rdsep` */
        val readerSeparatorHeight = 24.dp
        /** `.rdpill .rdsep` */
        val readerSeparatorMarginH = 3.dp
        /** `.rdpill .rdaa` */
        val readerAaPaddingH = 13.dp
        /** `.rdpill .rdsize button` */
        val readerSizePaddingH = 12.dp
        /** `.rdpill .rdval` */
        val readerPercentMinWidth = 50.dp
        /** `.rdpill.busy .rdseg button[aria-pressed="true"]`: radius of the dots while the view changes */
        val readerBusyDot = 3.dp
        /** `.rdpill.busy .rdseg button[aria-pressed="true"]`: from dot to dot */
        val readerBusyStep = 12.dp
        /** `.pages` */
        val pagesPaddingTop = 12.dp
        /** `.pages` */
        val pagesPaddingH = 8.dp
        /** `.pages` */
        val pagesPaddingBottom = 28.dp
        /** `.pdfpage .pn` */
        val pdfNumberInsetEnd = 6.dp
        /** `.pdfpage .pn` */
        val pdfNumberInsetBottom = 4.dp
        /** `#viewer.photo .v-top` */
        val photoBarPaddingTop = 10.dp
        /** `#viewer.photo .v-top` */
        val photoBarPaddingH = 8.dp
        /** `.code pre` */
        val codePaddingTop = 12.dp
        /** `.code pre` */
        val codePaddingH = 14.dp
        /** `.code pre` */
        val codePaddingBottom = 40.dp
        /** `.code .gutter` */
        val codeGutterPaddingH = 10.dp
        /** `.crumbs` */
        val crumbsPaddingTop = 10.dp
        /** `.crumbs` */
        val crumbsPaddingBottom = 6.dp
        /** `.crumbs button` */
        val crumbPadding = 6.dp
        /** `.arc-list` */
        val archivePaddingBottom = 28.dp
        /** `.arc-list li` */
        val archiveRowPaddingV = 10.dp
        /** `.arc-list li` */
        val archiveRowPaddingH = 12.dp
        /** `.arc-sum` */
        val archiveSummaryPaddingBottom = 10.dp
        /** `.audio-card`, `.info-card` */
        val cardMaxWidth = 520.dp
        /** `.audio-card` */
        val audioCardMarginV = 40.dp
        /** `.audio-card` */
        val audioCardPaddingV = 28.dp
        /** `.audio-card`, `.info-card` */
        val cardPaddingH = 20.dp
        /** `.audio-card .disc` */
        val audioDisc = 120.dp
        /** `.info-card` */
        val infoCardMarginV = 32.dp
        /** `.info-card` */
        val infoCardPaddingV = 24.dp
        /** `.pw` */
        val passwordCardMaxWidth = 360.dp
        /** `.pw` */
        val passwordCardMarginV = 40.dp
        /** `.pw` */
        val passwordCardPadding = 20.dp
        /** `.pw input` */
        val passwordFieldHeight = 44.dp
        /** `.pw input` */
        val passwordFieldPaddingH = 12.dp
        /** `#backBtn`, `#moreBtn`: Back and More stick out of the gutter, so that the icons, not the touch targets, line up with the content */
        val barButtonOverhang = 8.dp
        /** `.note style`: set on the element; over text and code it is the margin on all four sides */
        val noteMarginH = 8.dp
    }
}
