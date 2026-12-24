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
 * Sizes of the CSS (1 px = 1 dp), by the place they are used in; the rule is in the comment. Safe-area parts of the CSS
 * (`env(safe-area-inset-*)`) are window insets on the native side and not repeated here.
 */
@Immutable
object BitikDimens {
    /** `.gut`: the space between the content and the edge of the screen (or the cutout, if wider) */
    val gutter = 16.dp
    /** `.btn`: every border and separator */
    val hairline = 1.dp
    /** `:focus-visible`: the keyboard focus ring, in `accent` */
    val focusRing = 2.dp
    /** `:focus-visible`: outside the element */
    val focusRingOffset = 2.dp
    /** `.rmain:focus-visible,.s-row:focus-visible,.s-sw:focus-visible`: inside a row of a card */
    val focusRingOffsetRow = (-2).dp
    /** `.vs-row:focus-visible`: inside a row of the menu */
    val focusRingOffsetMenuRow = (-3).dp
    /** `.sh-all`: the smallest touch target of the text buttons */
    val minTouch = 44.dp
    /** `.icon-btn` */
    val iconButton = 42.dp
    /** `.hbtn` */
    val roundButton = 44.dp
    /** `.btn` */
    val buttonPaddingH = 16.dp
    /** `.btn` */
    val buttonPaddingV = 12.dp
    /** `.btn.primary` */
    val buttonPrimaryPadding = 16.dp
    /** `.btn.small` */
    val buttonSmallPaddingH = 12.dp
    /** `.btn.small` */
    val buttonSmallPaddingV = 8.dp
    /** `.spin` */
    val spinner = 28.dp
    /** `.spin` */
    val spinnerStroke = 3.dp
    /** `.h-main>*,.s-main>*`: lists on a wide screen, from [wideScreen] on */
    val contentMaxWidth = 720.dp

    /** `@media (max-width:419.98px)`: narrower than this, the viewer's bar is packed tighter (`#editBtn`, `#vTag`). */
    val narrowScreen = 420.dp
    /** `@media (min-width:700px)` */
    val wideScreen = 700.dp

    // `BitikTheme.dimens.home.logo` is the same as `BitikDimens.Home.logo`
    val icon: Icon get() = Icon
    val home: Home get() = Home
    val settings: Settings get() = Settings
    val dialog: Dialog get() = Dialog
    val viewer: Viewer get() = Viewer

    /** Icon sizes. */
    @Immutable
    object Icon {
        /** `svg.i` */
        val standard = 22.dp
        /** `.vs-row .vs-ic svg` */
        val menu = 21.dp
        /** `.s-ic svg` */
        val settings = 20.dp
        /** `.fab-open svg` */
        val fab = 20.dp
        /** `.tag.dir svg` */
        val folder = 20.dp
        /** `.h-qi`: the magnifier */
        val small = 18.dp
        /** `.s-chev svg` */
        val chevron = 18.dp
        /** `.vd-clr svg` */
        val clear = 18.dp
        /** `.pill svg` */
        val pill = 17.dp
        /** `.rr svg` */
        val rowState = 14.dp
        /** `.fwarn svg` */
        val warning = 13.dp
        /** `.audio-card .disc svg` */
        val audio = 52.dp
    }

    /** The home page. */
    @Immutable
    object Home {
        /** `.h-logo` */
        val logo = 40.dp
        /** `.h-top` */
        val topPaddingTop = 16.dp
        /** `.h-top` */
        val topPaddingBottom = 2.dp
        /** `.h-top` */
        val topPaddingEnd = 8.dp
        /** `.h-field` */
        val searchHeight = 44.dp
        /** `.h-field` */
        val searchPaddingStart = 12.dp
        /** `.h-search` */
        val searchPaddingTop = 8.dp
        /** `.h-search` */
        val searchPaddingBottom = 6.dp
        /** `.h-field:focus-within`: inside the field */
        val searchFocusRing = 2.dp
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
        /** `.shelf` */
        val shelfPaddingV = 6.dp
        /** `.shelf` */
        val coverMinWidth = 84.dp
        /** `.shelf`: between the two: (screen width - [coverWidthInset]) / [coverPerScreen] */
        val coverMaxWidth = 100.dp
        /** `.shelf` */
        val coverWidthInset = 58.dp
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
        /** `.h-fab>button` */
        val fabHeight = 52.dp
        /** `.h-fab` */
        val fabBottom = 20.dp
        /** `.fab-new` */
        val fabNewWidth = 52.dp
        /** `.fab-open` */
        val fabOpenPaddingEnd = 22.dp
        /** `.fab-open` */
        val fabOpenPaddingStart = 20.dp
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
        /** `.shelf --cw`: how many covers a strip shows, the last one peeking in */
        const val coverPerScreen = 3.5f
        /** `.cov-pg`: width to height */
        const val coverAspectRatio = 86f / 112f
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
        /** `.s-sw` */
        val switchRowMinHeight = 64.dp
        /** `.s-sw` */
        val switchRowPaddingV = 8.dp
        /** `.s-sw` */
        val switchRowPaddingH = 14.dp
        /** `.s-seg` */
        val segmentsPadding = 4.dp
        /** `.s-seg` */
        val segmentsMarginBottom = 10.dp
        /** `.s-seg button` */
        val segmentPaddingV = 4.dp
        /** `.s-seg button` */
        val segmentPaddingH = 6.dp
        /** `.s-tog` */
        val toggleWidth = 52.dp
        /** `.s-tog` */
        val toggleHeight = 32.dp
        /** `.s-tog::after` */
        val toggleThumb = 28.dp
        /** `.s-tog::after` */
        val toggleInset = 2.dp
        /** `.s-sw[aria-checked="true"] .s-tog::after`: how far the thumb moves */
        val toggleTravel = 20.dp
        /** `.s-ver` */
        val versionPadding = 16.dp
    }

    /** Dialogs, the actions sheet and the menu sheet. */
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
        /** `.vd-acts .btn` */
        val buttonMinWidth = 88.dp
        /** `.vd-field input` */
        val fieldHeight = 48.dp
        /** `.vd-field input` */
        val fieldPaddingH = 14.dp
        /** `.dlg-back.sheet-back` */
        val actionSheetScreenPadding = 8.dp
        /** `.dlg.act-sheet` */
        val actionSheetMaxWidth = 480.dp
        /** `.dlg.act-sheet` */
        val actionSheetPaddingTop = 14.dp
        /** `.dlg.act-sheet`: sides and bottom */
        val actionSheetPadding = 8.dp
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
        val menuSwitchThumb = 24.dp
        /** `.vs-sw::after` */
        val menuSwitchInset = 2.dp
        /** `.vs-row[aria-checked="true"] .vs-sw::after` */
        val menuSwitchTravel = 18.dp
    }

    /** The viewer around the document. */
    @Immutable
    object Viewer {
        /** `.v-top`: the top bar, the find bar and the footer */
        val barPaddingV = 6.dp
        /** `.tag` */
        val tagMinWidth = 44.dp
        /** `.tag` */
        val tagHeight = 28.dp
        /** `.tag` */
        val tagPaddingH = 6.dp
        /** `#vTag`: below [narrowScreen] */
        val tagNarrowMinWidth = 36.dp
        /** `#vTag`: below [narrowScreen] */
        val tagNarrowHeight = 30.dp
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
        /** `.pgpill` */
        val pageCounterHeight = 44.dp
        /** `.pgpill` */
        val pageCounterMinWidth = 72.dp
        /** `.pgpill` */
        val pageCounterPaddingH = 20.dp
        /** `.pgwrap` */
        val pageCounterBottom = 20.dp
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
        /** `.rdpill button`: also its smallest width */
        val readerButton = 46.dp
        /** `.rdpill button` */
        val readerButtonPaddingH = 16.dp
        /** `.rdpill .rdsep` */
        val readerSeparatorHeight = 24.dp
        /** `.pages` */
        val pagesPaddingTop = 12.dp
        /** `.pages` */
        val pagesPaddingH = 8.dp
        /** `.pages` */
        val pagesPaddingBottom = 28.dp
        /** `.code pre` */
        val codePaddingTop = 12.dp
        /** `.code pre` */
        val codePaddingH = 14.dp
        /** `.code pre` */
        val codePaddingBottom = 40.dp
        /** `.info-card` */
        val cardMaxWidth = 520.dp
        /** `.info-card` */
        val cardPaddingH = 20.dp
        /** `.audio-card .disc` */
        val audioDisc = 120.dp
        /** `.arc-list li` */
        val archiveRowPaddingV = 10.dp
        /** `.arc-list li` */
        val archiveRowPaddingH = 12.dp
        /** `.pw` */
        val passwordCardMaxWidth = 360.dp
        /** `.pw` */
        val passwordCardPadding = 20.dp
        /** `.pw input` */
        val passwordFieldHeight = 44.dp
    }
}
