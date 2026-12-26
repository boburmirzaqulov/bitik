package uz.bitik.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** The CSS's font stacks. The files are made from the web side's own ones: see `core/design/fonts/README.md`. */
object BitikFonts {
    /** `--ui`: Golos Text. The CSS also asks for 700; there is no such file on either side, and both draw it with 600. */
    val ui = FontFamily(
        Font(R.font.golos_text_regular, FontWeight.W400),
        Font(R.font.golos_text_medium, FontWeight.W500),
        Font(R.font.golos_text_semibold, FontWeight.W600),
    )

    /** `--mono`: none of the named fonts is on a phone, so both sides end at the system's monospace. */
    val mono: FontFamily = FontFamily.Monospace

    /** Tinos Bold with the four characters of the reading view's text-size buttons ("Aa", "A−", "A+") and nothing else. */
    val reader = FontFamily(Font(R.font.tinos_reader_bold, FontWeight.W700))
}

/**
 * The text styles that the interface uses, one per different combination in the CSS (the rules are in the comments;
 * `CssDriftTest` computes every rule and compares). Colour is not part of a style. A style that the CSS sets on content of
 * a document (Word, Excel, PowerPoint pages) is not here: that content stays in the web engine.
 *
 * Units: 1 CSS px = 1 sp, and an sp is as large as the phone's font size setting makes it ([BitikTheme]). The web screens get the same
 * sizes from the phone; `setTextZoom(100)` in `WebHost` only keeps the WebView from enlarging the documents, too. What is drawn on
 * a document's page does not go along: [onPage].
 *
 * Line height: where the CSS has none ("normal"), none is set here. Both sides then make the line as high as the font's
 * ascent and descent, each rounded to whole device pixels (16 px at density 2.625: 41 + 9 = 50). Where the CSS has one,
 * Compose rounds every line up to a whole pixel and the browser does not: a paragraph of n lines is up to n device
 * pixels higher than on the web. Known and accepted; tests/web/design.test.js holds it to that. All of this is measured
 * against desktop Chromium with a real scale factor and Android's renderer on the build machine: the WebView of a real
 * phone still has to confirm it.
 *
 * To draw a style in a colour use [BitikText]: `style.copy(color = ...)` in a composable makes a new style every time.
 */
@Immutable
object BitikType {
    // ---------- base ----------
    /** `body`, `.s-row`, `.s-sw`, `.findbar input`, language menu */
    val body = ui(15.0)
    /** `.rn` (file name in a list), the chosen language */
    val bodyStrong = ui(15.0, 600)
    /** `<b>` in the cards of the viewer: file name, password request */
    val bodyBold = ui(15.0, 700)
    /** `.dlg p` */
    val dialogText = ui(15.0, line = 1.45)
    /** `.h-field input`, `.vs-row`, `.act-sheet .acts button`, `.pw input`, `.cellbar input` */
    val large = ui(16.0)
    /** `.s-v`, `.toast`, `.loading`, `.crumbs`, `.vd-field` */
    val secondary = ui(14.0)
    /** `.vs-row .vs-val` */
    val secondaryNumeric = ui(14.0, tabular = true)
    /** `.seg button`, `.tabs button`, `.vd-err`, `.cellbar` */
    val small = ui(13.5)
    /** the selected one of those; `.cellbar .ok` */
    val smallStrong = ui(13.5, 600)
    /** `.s-ver` */
    val fine = ui(13.0)
    /** `.rm`, `.rr`, `.findbar .cnt`, `.vfoot .lbl`, `.arc-sum` */
    val fineNumeric = ui(13.0, tabular = true)

    // ---------- buttons ----------
    /** `.btn` */
    val button = ui(15.0, 500)
    /** `.btn.primary` */
    val buttonPrimary = ui(16.5, 600)
    /** `.btn.small`, `.pill`, `.crumbs button` */
    val buttonSmall = ui(14.0, 500)
    /** `.fab-open` */
    val fab = ui(16.0, 600)
    /** `.toast .tact`: the action in a toast, underlined */
    val toastAction = ui(14.0, 600).copy(textDecoration = TextDecoration.Underline)
    /** `.sh-all` ("Hammasi · N") */
    val captionAction = ui(13.0, 600, tabular = true)
    /** `.s-seg button` */
    val segment = ui(15.0, 500, line = 1.2)
    /** `.s-seg button[aria-pressed="true"]` */
    val segmentSelected = ui(15.0, 600, line = 1.2)

    // ---------- titles ----------
    /** `.h-top h1` ("Bitik"): half a pixel at 30, and as much larger as the letters are */
    val homeTitle = ui(30.0, 700, line = 1.2, spacing = (-.5 / 30).em)
    /** `.s-top h1` */
    val settingsTitle = ui(22.0, 700)
    /** `.h-first h2` */
    val firstRunTitle = ui(24.0, 700, line = 1.2)
    /** `.h-first p` */
    val firstRunText = ui(16.0, line = 1.45)
    /** `.h-first p+p` */
    val firstRunHint = ui(14.0, line = 1.45)
    /** `.act-sheet h2`: the file's name over its actions */
    val actionTitle = ui(14.0, 600)
    /** `.vdlg h2`, `.dlg.diag h2` */
    val dialogTitle = ui(17.0, 600)
    /** `.h-cap`: captions on the home page */
    val caption = ui(13.0, 600, line = 1.3)
    /** `.s-cap`: captions in Settings */
    val settingsCaption = ui(13.0, 600)
    /** `.s-t small`: what a switch does */
    val switchHint = ui(13.0, line = 1.3)

    // ---------- file tags and covers ----------
    /** `.tag` */
    val tag = ui(11.0, 700, line = 1.0, spacing = .04.em)
    /** `#vTag` on a narrow phone */
    val tagNarrow = ui(10.0, 700, line = 1.0, spacing = .02.em)
    /** `.info-card .tag` */
    val tagLarge = ui(14.0, 700, line = 1.0, spacing = .04.em)
    /** `.ft` */
    val fileTile = ui(10.0, 700, line = 1.0, spacing = .03.em)
    /** `.h-tiles b` */
    val firstRunTile = ui(10.0, 700, line = 1.2, spacing = .04.em)
    /** `.cov-gen b` */
    val coverTag = ui(13.0, 700, line = 1.0, spacing = .04.em)
    /** `.cov-chip` */
    val coverChip = ui(9.0, 700, line = 1.2, spacing = .02.em)
    /** `.cov-n`, `.fwarn` */
    val coverName = ui(12.0, 500, line = 1.25)

    // ---------- viewer ----------
    /** `.v-top .tt b` */
    val viewerTitle = ui(15.5, 600)
    /** `.v-top .tt span` */
    val viewerMeta = ui(12.0, tabular = true)
    /** `.note`, `.dlg.diag .diag-note` */
    val note = ui(13.5, line = 1.45)
    /** `.editbar span` */
    val editBar = ui(13.5, line = 1.35)
    /** `.cellbar b`: the address of a cell */
    val cellAddress = ui(13.5, 700, tabular = true)
    /** `.arc-list .nm b` */
    val archiveName = ui(15.0, 500, line = 1.3)
    /** `.arc-list .nm span` */
    val archiveMeta = ui(12.5, tabular = true)
    /** `.info-card p` */
    val infoText = ui(14.5, line = 1.5)
    /** `.vd-facts` */
    val facts = ui(14.5)
    /** `.vd-facts dd` */
    val factsValue = ui(14.5, tabular = true)
    /** `.vd-in input` */
    val field = ui(18.0)
    /** `.vd-field input` */
    val fieldNumeric = ui(18.0, tabular = true)
    /** `.vd-hint` */
    val fieldHint = ui(13.0, line = 1.4)
    /** `.pgpill` */
    val pageCounter = ui(15.0, 600, tabular = true)
    /** `.zhud` */
    val zoomHud = ui(17.0, 600, tabular = true)
    /**
     * `.pdfpage .pn`: the number in the corner of a PDF page. It is drawn ON the page and belongs to the document, like a slide's number,
     * the letters over a table's columns and the mark of a page break: none of them follows the phone's font size (plain `px` on the web,
     * `FIXED` in tests/web/textsize.test.js); they grow with the page's own zoom. So this style is never given to a text as it is:
     * `BitikType.pdfPageNumber.onPage()`. The counter over the pages, [pageCounter], is interface and does follow.
     */
    val pdfPageNumber = ui(10.0, 500)
    /** `.rdpill button` */
    val readerButton = ui(14.5, 600, line = 1.0)
    /** `.rdpill .rdval` */
    val readerPercent = ui(14.0, 600, tabular = true)
    /** `.rdpill .rdaa` */
    val readerAa = style(BitikFonts.reader, 17.0, 700, 1.0)
    /** `.rdpill .rdsize .sm` */
    val readerSmaller = style(BitikFonts.reader, 14.0, 700, 1.0)
    /** `.rdpill .rdsize .lg` */
    val readerLarger = style(BitikFonts.reader, 20.0, 700, 1.0)

    // ---------- monospace ----------
    /** `.code` */
    val code = style(BitikFonts.mono, 13.5, 400, 1.55)
    /** `.code .l`: true, false, null */
    val codeLiteral = style(BitikFonts.mono, 13.5, 600, 1.55)
    /** `.diag-text` */
    val diagnostics = style(BitikFonts.mono, 12.0, 400, 1.5)
}

/**
 * This style for a label that lies ON a document's page ([BitikType.pdfPageNumber]): as large as at the normal font size, whatever the
 * phone is set to, as the web has it. The document has its own zoom; a text of the interface never gets this.
 */
@Composable
fun TextStyle.onPage(): TextStyle {
    val density = LocalDensity.current
    return remember(this, density) { density.atNormalSize(this) }
}

/** A font size has no unit that stands still, so it is said in the sp that come to so many dp on this phone. At the normal size nothing is changed. */
internal fun Density.atNormalSize(style: TextStyle): TextStyle = if (fontScale == 1f) style else style.copy(fontSize = style.fontSize.value.dp.toSp())

/** Ascent and descent of Golos Text: 980 + 220 of 1000. */
private const val FONT_HEIGHT = 1.2

/** CSS gives half of the extra line height to each side of every line, the first and the last included. */
private val LINE = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/**
 * The same for a line lower than the font (`line-height: 1` of the tags): half is taken away on each side. In Compose that
 * is "Tight" with both ends trimmed; its default pads the text back to the font's height, and the tag grows by 3 dp.
 */
private val SHRUNK_LINE = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both, LineHeightStyle.Mode.Tight)

private fun ui(size: Double, weight: Int = 400, line: Double? = null, spacing: TextUnit = 0.sp, tabular: Boolean = false) =
    style(BitikFonts.ui, size, weight, line, spacing, tabular)

private fun style(family: FontFamily, size: Double, weight: Int, line: Double?, spacing: TextUnit = 0.sp, tabular: Boolean = false) = TextStyle(
    fontFamily = family,
    fontWeight = FontWeight(weight),
    fontSize = size.sp,
    lineHeight = line?.em ?: TextUnit.Unspecified,
    letterSpacing = spacing,
    // font-variant-numeric: tabular-nums
    fontFeatureSettings = if (tabular) "tnum" else null,
    lineHeightStyle = if (line == null) null else if (line < FONT_HEIGHT) SHRUNK_LINE else LINE,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    // Chromium places glyphs at fractions of a pixel on phone screens. Compose's default ("Static") hints the font and
    // rounds every letter's width to whole pixels: a line comes out several pixels longer or shorter than on the web.
    textMotion = TextMotion.Animated,
)
