package uz.bitik.design.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.em
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import kotlin.math.ceil
import kotlin.math.roundToInt

// What a browser does with text and Compose does otherwise, for the pieces in which it can be seen.

// ---------- where lines break ----------

/**
 * [text] with the line breaks of a browser made possible: show the result, and give a screen reader the original.
 *
 * Chromium may break a line after some characters inside a word where Android does not, and the other way round. Both were asked
 * with words of Latin letters, Cyrillic letters and digits on either side of 38 characters (Chromium of tests/parity, the preview
 * renderer; the app's font):
 *  - after `-`, `‐` (U+2010) and `–` only Chromium breaks ("2026-" / "yil"). A zero-width space is put there. Not between `-` and a
 *    digit when no Latin letter or digit stands before it: that may be a minus.
 *  - after `/`, `|`, `!` and `}` Android breaks, Chromium only if the next character is not ASCII. A word joiner is put there.
 *  - after `—`, `?` and `…` both do, after `\ _ . , : ; ( ) + & @ # % = ~ * [ ]` and quotes neither.
 */
internal fun withWebBreaks(text: String): String {
    if (text.none { it in HYPHENS || it in JOINED }) return text
    return buildString(text.length + 8) {
        for (i in text.indices) {
            val c = text[i]
            append(c)
            val next = text.getOrNull(i + 1) ?: break
            if (!next.isLetterOrDigit()) continue
            if (c in JOINED) { if (next.code < 128) append(WORD_JOINER) }
            else if (c in HYPHENS && !(c == '-' && next.isDigit() && !(i > 0 && text[i - 1].isAsciiLetterOrDigit()))) append(ZERO_WIDTH_SPACE)
        }
    }
}

private const val HYPHENS = "-\u2010\u2013"
private const val JOINED = "/|!}"
private const val ZERO_WIDTH_SPACE = '\u200B'
private const val WORD_JOINER = '\u2060'
private fun Char.isAsciiLetterOrDigit() = code < 128 && isLetterOrDigit()

/**
 * Text that may take several lines, broken where a browser breaks it. Every such text of this package goes through here; one that is
 * cut with "…" is a [ClampedText] or, with a single line, a [CutText]. A screen reader gets [text] itself.
 *
 * The marks of [withWebBreaks] are only used to find the breaks, and are not in what is drawn: the app's font has no letter for them,
 * so the line gets the height of another font (1 px more, where the style has no line height of its own), and the pair they stand
 * between loses its kerning ("-y": 1 px).
 */
@Composable
internal fun WrappingText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = BitikTheme.colors.ink) {
    val marked = remember(text) { withWebBreaks(text) }
    if (marked == text) return BitikText(text, style, modifier, color)          // nearly every text
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val lines = remember(measurer, text, marked, style) { WebLines(measurer, text, marked, style) }
    Spacer(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }.drawBehind { lines.draw(this, color) }.then(WebLinesElement(lines)))
}

private data class WebLinesElement(val lines: WebLines) : ModifierNodeElement<WebLinesNode>() {
    override fun create() = WebLinesNode(lines)
    override fun update(node: WebLinesNode) { node.lines = lines }
}

private class WebLinesNode(var lines: WebLines) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val r = lines.at(constraints.maxWidth, constraints.minWidth, this).also { lines.show(it) }.text
        val placed = measurable.measure(Constraints.fixed(0, 0))
        return layout(constraints.constrainWidth(r.size.width), constraints.constrainHeight(maxOf(r.size.height, lines.leastHeight(this)))) { placed.place(0, 0) }
    }
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = lines.narrowest(this)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = lines.at(Constraints.Infinity, 0, this).text.size.width
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = maxOf(lines.at(width, 0, this).text.size.height, lines.leastHeight(this))
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = minIntrinsicHeight(measurable, width)
}

/**
 * [text] laid out with the breaks that Android finds in [marked]. With [most] lines at most, and as high as those in any case
 * (`-webkit-line-clamp`): what does not fit into them is not shown, and the last line ends in "…" ([ClampedText]).
 */
@Stable
private class WebLines(private val measurer: TextMeasurer, private val text: String, private val marked: String, private val style: TextStyle, private val most: Int = Int.MAX_VALUE) {
    /** A text laid out, and where the "…" after its last line goes, if it has more lines than it may show. */
    class Laid(val text: TextLayoutResult, val dots: TextLayoutResult? = null, val dotsAt: Offset = Offset.Zero)

    /** What is drawn; written while measuring, before the drawing of the same frame. The gallery's layout check reads its text ([shown]). */
    private var laid: Laid? by mutableStateOf(null, neverEqualPolicy())
    val shown: TextLayoutResult? get() = laid?.text

    fun show(laid: Laid) { this.laid = laid }

    fun draw(scope: DrawScope, color: Color) {
        val it = laid ?: return
        scope.drawText(it.text, color)
        if (it.dots != null) scope.drawText(it.dots, color, it.dotsAt)
    }

    fun at(width: Int, least: Int, density: Density): Laid {
        val room = Constraints(maxWidth = width)
        val found = measurer.measure(marked, style, constraints = room, density = density)
        if (found.lineCount == 1) return Laid(measurer.measure(text, style, constraints = Constraints(minWidth = least.coerceAtMost(width), maxWidth = width), density = density))
        // As wide as its room, like every text that needs more than one line. Asked how wide it would like to be (no room
        // given: a toast asks), it has several lines only because the text itself has line breaks, and is as wide as the
        // longest of them; "exactly infinitely wide" is a width that cannot be asked for.
        val wide = if (width == Constraints.Infinity) Constraints() else Constraints.fixedWidth(width)
        val broken = withHardBreaks(text, marked, List(found.lineCount) { found.getLineStart(it) })
        if (found.lineCount <= most) return Laid(measurer.measure(broken, style, constraints = wide, density = density))
        // More lines than may be shown. The last one that is shown ends where every other line would, and the "…" follows it, or takes
        // the place of its last letters. Those are made transparent, not cut off with a clip: the letter after a cut can reach back
        // under the one before it (the hook of a "j").
        val whole = measurer.measure(broken, style, maxLines = most, constraints = wide, density = density)
        val last = most - 1
        val dots = measurer.measure("…", style, density = density)
        val ends = (whole.getLineStart(last) until whole.getLineEnd(last, visibleEnd = true)).map { whole.getBoundingBox(it).right }
        val x = clampedEnd(ends, dots.size.width.toFloat(), whole.size.width.toFloat())
        val hidden = AnnotatedString(broken, listOf(AnnotatedString.Range(SpanStyle(Color.Transparent), whole.getLineStart(last) + ends.count { it <= x }, broken.length)))
        return Laid(measurer.measure(hidden, style, maxLines = most, constraints = wide, density = density), dots, Offset(x, whole.getLineTop(last)))
    }

    fun narrowest(density: Density): Int = ceil(measurer.measure(marked, style, density = density).multiParagraph.minIntrinsicWidth).toInt()

    /** As high as [most] lines, when that is said: the covers of a row are equal. Not `minLines`: Compose keeps that height for the whole app without looking at the font scale, and takes its own sp for it. */
    fun leastHeight(density: Density): Int = if (most == Int.MAX_VALUE) 0 else measurer.measure("\n".repeat(most - 1), style, density = density).size.height
}

/** [text] with a line break where [marked], the same text with the marks of [withWebBreaks], begins a line ([starts]). */
internal fun withHardBreaks(text: String, marked: String, starts: List<Int>): String = buildString(text.length + starts.size) {
    var at = 0          // in text
    for (i in marked.indices) {
        if (i > 0 && i in starts) {
            while (isNotEmpty() && last() == ' ') setLength(length - 1)          // a space at a line's end is not seen
            if (isNotEmpty() && last() != '\n') append('\n')
        }
        if (at < text.length && marked[i] == text[at]) { append(marked[i]); at++ }
    }
}

/**
 * Where the "…" of a cut line stands, `-webkit-line-clamp` of the web: right of all letters, or where as many of them are left as it
 * needs room for. [ends] are the right edges of the letters. The page is written from left to right, so the "…" is on the right for
 * a Hebrew or Arabic name too and takes the place of the letters there, though they are its first ones (seen in Chromium).
 */
internal fun clampedEnd(ends: List<Float>, ellipsis: Float, width: Float): Float = ends.filter { it + ellipsis <= width }.maxOrNull() ?: 0f

/**
 * Text of [lines] lines at most (and as high as [lines] in any case), cut as `-webkit-line-clamp` cuts: the last line is broken
 * where every other line would be ([withWebBreaks]), and the "…" follows it. Compose's own Ellipsis fills the line up with the
 * beginning of the next word instead: "nusxasi va b…" for the web's "nusxasi va…". A screen reader reads the whole text, as on the web.
 *
 * The page's direction decides where a line starts and where the "…" stands, whatever the letters. As in [WrappingText], the marks
 * that allow a browser's breaks are not in what is drawn: between "-" and "y" they took the pair's kerning away, 0.7 px at the normal
 * size and 1.2 px at 200 %.
 */
@Composable
internal fun ClampedText(text: String, style: TextStyle, color: Color, lines: Int, modifier: Modifier = Modifier) {
    val marked = remember(text) { withWebBreaks(text) }
    val leftToRight = remember(style) { style.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left) }
    val measurer = rememberTextMeasurer(cacheSize = 6)
    val laid = remember(measurer, text, marked, leftToRight, lines) { WebLines(measurer, text, marked, leftToRight, lines) }
    Spacer(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }.drawBehind { laid.draw(this, color) }.then(WebLinesElement(laid)))
}


/**
 * One line that ends in "…" when it has no room: `white-space:nowrap;text-overflow:ellipsis` of the web. Every such text of this
 * package goes through here, not through Compose's own `TextOverflow.Ellipsis`.
 *
 * Compose (Android) puts the dots INTO the text and shapes the line again, so the "…" is kerned with the letter before it: after an
 * "F" or an "r" it stands up to 4.6 px further left than in a browser, and letters that a browser still shows may be gone. A browser
 * leaves the line as it was shaped, shows the letters that fit before the dots ([clampedEnd]) and puts the dots after the last of
 * them. So the whole line is laid out here, and where it does not fit it is drawn again with the letters behind the cut made
 * transparent (shaped as before: a colour does not break a run of letters), and with the dots drawn by themselves where the last
 * letter ends. Not cut off with a clip: the "j" after a cut reaches back under the letter before it, and its hook stayed in the
 * picture. As in [ClampedText], the page's direction decides where a line starts and where the dots stand, whatever the letters.
 *
 * A screen reader reads the whole text, as on the web. The gallery's layout check cannot ask a drawing where a text was cut: it
 * finds [CutLineNode] by its name and reads [CutLine].
 */
@Composable
internal fun CutText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = BitikTheme.colors.ink) {
    val leftToRight = remember(style) { style.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left) }
    val measurer = rememberTextMeasurer(cacheSize = 2)
    val dots = remember(measurer, leftToRight) { measurer.measure("…", leftToRight) }
    val line = remember(text, style) { CutLine() }
    BasicText(
        text,
        modifier.drawWithContent {
            val shown = line.shown ?: return@drawWithContent drawContent()
            drawText(shown, color)
            drawText(dots, color, Offset(line.x, line.top))
        }.then(CutLineElement(line)),
        leftToRight,
        onTextLayout = { r ->
            if (!r.didOverflowWidth) line.whole() else {
                val ends = (0 until r.getLineEnd(0, visibleEnd = true)).map { r.getBoundingBox(it).right }
                // the dots' own width, not their box's, which is rounded up
                val wide = dots.multiParagraph.maxIntrinsicWidth
                val x = clampedEnd(ends, wide, r.size.width.toFloat())
                val letters = ends.count { it <= x }
                val hidden = AnnotatedString(text, listOf(AnnotatedString.Range(SpanStyle(Color.Transparent), letters, text.length)))
                // by the baseline: a letter of another font (Arabic, an emoji) makes the line higher than the dots' own
                line.cut(measurer.measure(hidden, leftToRight, softWrap = false, maxLines = 1), x, r.firstBaseline - dots.firstBaseline, letters, x + wide)
            }
        },
        overflow = TextOverflow.Clip, softWrap = false, maxLines = 1, color = { color },
    )
}

/** Where a [CutText] was cut: written when it has been measured, read when it is drawn (and by the gallery's layout check, by these names). */
@Stable
internal class CutLine {
    /** The line with the letters behind the cut made invisible; null: the line has room, and is drawn as it is. */
    var shown: TextLayoutResult? by mutableStateOf(null, neverEqualPolicy())
        private set
    /** How many letters are shown before the dots; -1: nothing is cut. */
    var letters: Int = -1
        private set
    /** The dots begin here, */
    var x: Float = 0f
        private set
    /** end here, */
    var end: Float = 0f
        private set
    /** and their line box starts here. */
    var top: Float = 0f
        private set

    fun whole() { letters = -1; if (shown != null) shown = null }
    fun cut(shown: TextLayoutResult, x: Float, top: Float, letters: Int, end: Float) { this.x = x; this.top = top; this.end = end; this.letters = letters; this.shown = shown }
}

private data class CutLineElement(val line: CutLine) : ModifierNodeElement<CutLineNode>() {
    override fun create() = CutLineNode(line)
    override fun update(node: CutLineNode) { node.line = line }
}

/** Does nothing: it says that the text of this element is a [CutText], and where it was cut. */
internal class CutLineNode(var line: CutLine) : Modifier.Node()

// ---------- how narrow a text can get ----------

/**
 * The width of the widest piece of [text] that cannot be broken, in pixels: a browser's `min-content`. Android's own answer
 * (`minIntrinsicWidth`) counts the space after a word as a part of the word, which is a quarter of a letter's size too much; so
 * every word is asked alone. (Seen with larger text, where a toast's longest word is wider than half the screen and decides how wide the toast is.)
 */
internal fun TextMeasurer.longestWord(text: String, style: TextStyle, density: Density): Int =
    text.split(' ', '\n', '\t').maxOf { if (it.isEmpty()) 0 else ceil(measure(it, style, density = density).multiParagraph.minIntrinsicWidth).toInt() }

// ---------- how high lines are ----------

/**
 * A style whose `line-height` is a whole number of pixels, the nearest one. A browser puts lines 44.36 px apart and rounds
 * only the sum; Compose rounds every line up, and two lines of a hint make their row a pixel and a half too high.
 */
@Composable
internal fun TextStyle.wholePixelLines(): TextStyle {
    val density = LocalDensity.current
    // In em: pixels said in sp would not come back. With larger text Compose takes a line height in sp for a proportion of the font's
    // size, and sp of the two sizes are not enlarged alike (30 px under letters of 24 would be 36). A hair less than whole, so that it
    // is not rounded up to one more.
    return remember(this, density) { with(density) { fontSize.toPx().let { font -> copy(lineHeight = ((wholeLinePx(font, lineHeight.value) - .01f) / font).em) } } }
}

internal fun Density.wholeLinePx(fontPx: Float, em: Float): Float = (fontPx * em).roundToInt().toFloat()

/**
 * How high a text of [style] (its own, with the CSS's `line-height`) is in a browser, when with [wholePixelLines] it was measured
 * [height] pixels high here: as many lines, of the height they have before rounding. Four lines of 85.31 px are 341.25, not 340: a
 * layout that adds before it rounds counts with this.
 */
internal fun Density.exactLines(height: Int, style: TextStyle): Float =
    (height / wholeLinePx(style.fontSize.toPx(), style.lineHeight.value)).roundToInt() * exactLine(style)

/**
 * For a text that is drawn with [wholePixelLines] of [style] (the style itself, with the CSS's `line-height`): moves each line to where a
 * browser has it. Lines of a whole number of pixels drift from the web's by up to half a pixel a line, which is a pixel and a half
 * in the fourth line of a hint at 200 %; a browser puts line n at n times the exact height and rounds that. Here line n is drawn
 * that many pixels further down (or up) than its place in the paragraph. The first two lines never move: the second begins where a
 * rounded first one ends. The text's own height stays that of the whole-pixel lines; a parent that needs the browser's asks [exactLines].
 *
 * Each line is drawn by itself, cut out at its box: with a `line-height` of 1.3 and more, which the hints have, no letter reaches
 * out of that.
 */
@Composable
internal fun Modifier.summedLines(style: TextStyle): Modifier {
    val density = LocalDensity.current
    val exact = remember(style, density) { with(density) { exactLine(style) } }
    val whole = remember(style, density) { with(density) { wholeLinePx(style.fontSize.toPx(), style.lineHeight.value) } }
    if (exact == whole) return this
    return drawWithContent {
        val lines = (size.height / whole).roundToInt()
        if (lines < 3) return@drawWithContent drawContent()
        for (i in 0 until lines) translate(top = lineShift(i, exact, whole)) {
            clipRect(left = -size.width, top = i * whole, right = 2 * size.width, bottom = (i + 1) * whole) { this@drawWithContent.drawContent() }
        }
    }
}

/**
 * For a text with [wholePixelLines] of [style] that stands in [PixelRows]: it is added with the height it has in a browser
 * ([exactLines]), and its lines are drawn where a browser has them ([summedLines]).
 */
@Composable
internal fun Modifier.browserLines(style: TextStyle): Modifier {
    val told = remember { ExactHeight() }
    return inPixelRows(told).layout { content, constraints ->
        val placed = content.measure(constraints)
        told.tell(exactLines(placed.height, style), placed.height)
        layout(placed.width, placed.height) { placed.place(0, 0) }
    }.summedLines(style)
}

/** How many pixels line [line] (from 0) of a text with lines [whole] pixels apart is moved, to stand where lines [exact] apart are rounded to. */
internal fun lineShift(line: Int, exact: Float, whole: Float): Float = (line * exact).roundToInt() - line * whole

/** The height of a line of [style] in pixels, with its fraction: what a browser adds up. */
internal fun Density.exactLine(style: TextStyle): Float = style.lineHeight.value * style.fontSize.toPx()

/** How much larger than at the normal text size [style] is on this phone: Android 14 and later enlarge small text more than large text. */
internal fun Density.textGrowth(style: TextStyle): Float = style.fontSize.toPx() / (style.fontSize.value * density)

/** Text is larger than normal: only then may things be arranged in another way than on the web at 100 %. */
internal val Density.isTextLarger: Boolean get() = fontScale > 1f

// ---------- letters of a tag ----------

/**
 * Puts the letters of a tag, whose [style] is letter-spaced, into the middle as a browser does in a grid (`place-items:center`): that
 * counts the space after the last letter as a part of the word, so the letters stand half of it to the left. Newer Android versions
 * add no letter spacing at the ends of a line (measured in the preview renderer: "PDF" in 13 sp is 69.9 px at 2.625, 71.3 on the web).
 * An older one counts it like the browser, and there the letters come to stand half a space too far left: 0.7 px at 13 sp, 0.4 px at
 * 10 sp. A word wider than its room starts at the edge, as in the web's grid. (Where the web centres with `text-align:center`, on a
 * cover's tag, the space after the last letter is NOT counted: `coverTagPlaces`.)
 */
@Composable
internal fun tagLetters(style: TextStyle): Alignment.Horizontal {
    val spacing = with(LocalDensity.current) { style.letterSpacing.value * style.fontSize.toPx() }
    return remember(spacing) { Alignment.Horizontal { size, space, _ -> tagStart(size, space, spacing) } }
}

internal fun tagStart(size: Int, space: Int, spacing: Float): Int = ((space - size - spacing) / 2).roundToInt().coerceAtLeast(0)
