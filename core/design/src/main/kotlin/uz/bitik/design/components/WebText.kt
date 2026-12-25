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
import androidx.compose.ui.graphics.drawscope.clipRect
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
 * cut with "…" is a [ClampedText] or, with a single line, a plain [BitikText]. A screen reader gets [text] itself.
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
    Spacer(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }.drawBehind { lines.shown?.let { drawText(it, color) } }.then(WebLinesElement(lines)))
}

private data class WebLinesElement(val lines: WebLines) : ModifierNodeElement<WebLinesNode>() {
    override fun create() = WebLinesNode(lines)
    override fun update(node: WebLinesNode) { node.lines = lines }
}

private class WebLinesNode(var lines: WebLines) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val r = lines.at(constraints.maxWidth, constraints.minWidth, this).also { lines.shown = it }
        val placed = measurable.measure(Constraints.fixed(0, 0))
        return layout(constraints.constrainWidth(r.size.width), constraints.constrainHeight(r.size.height)) { placed.place(0, 0) }
    }
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = lines.narrowest(this)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = lines.at(Constraints.Infinity, 0, this).size.width
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = lines.at(width, 0, this).size.height
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = lines.at(width, 0, this).size.height
}

/** [text] laid out with the breaks that Android finds in [marked]. */
@Stable
private class WebLines(private val measurer: TextMeasurer, private val text: String, private val marked: String, private val style: TextStyle) {
    /** What is drawn; written while measuring, before the drawing of the same frame. */
    var shown: TextLayoutResult? by mutableStateOf(null, neverEqualPolicy())

    fun at(width: Int, least: Int, density: Density): TextLayoutResult {
        val room = Constraints(maxWidth = width)
        val found = measurer.measure(marked, style, constraints = room, density = density)
        if (found.lineCount == 1) return measurer.measure(text, style, constraints = Constraints(minWidth = least.coerceAtMost(width), maxWidth = width), density = density)
        // As wide as its room, like every text that needs more than one line. Asked how wide it would like to be (no room
        // given: a toast asks), it has several lines only because the text itself has line breaks, and is as wide as the
        // longest of them; "exactly infinitely wide" is a width that cannot be asked for.
        val wide = if (width == Constraints.Infinity) Constraints() else Constraints.fixedWidth(width)
        return measurer.measure(withHardBreaks(text, marked, List(found.lineCount) { found.getLineStart(it) }), style, constraints = wide, density = density)
    }

    fun narrowest(density: Density): Int = ceil(measurer.measure(marked, style, density = density).multiParagraph.minIntrinsicWidth).toInt()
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
 */
@Composable
internal fun ClampedText(text: String, style: TextStyle, color: Color, lines: Int, modifier: Modifier = Modifier) {
    val shown = remember(text) { withWebBreaks(text) }
    // the page's direction, whatever the letters: every line starts at the left edge
    val leftToRight = remember(style) { style.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left) }
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val dots = remember(measurer, leftToRight) { measurer.measure("…", leftToRight) }
    // Not `minLines`: Compose keeps that height for the whole app without looking at the font scale, and takes its own sp for it.
    val least = remember(measurer, leftToRight, lines) { measurer.measure("\n".repeat(lines - 1), leftToRight).size.height }
    // where the last line is cut, written when the text has been measured and read when it is drawn
    var cut by remember(shown, style, lines) { mutableStateOf<Cut?>(null) }
    BasicText(
        shown,
        modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }.drawWithContent {
            val at = cut ?: return@drawWithContent drawContent()
            clipRect(top = -size.height, bottom = at.top, left = -size.width, right = 2 * size.width) { this@drawWithContent.drawContent() }
            // one line and no more: under it a further one may begin, of letters higher than ours (Arabic, seen with larger text)
            clipRect(top = at.top, bottom = at.top + dots.size.height, left = -size.width, right = at.x) { this@drawWithContent.drawContent() }
            drawText(dots, color, Offset(at.x, at.top))
        }.layout { content, constraints ->
            val placed = content.measure(constraints.copy(minHeight = constraints.constrainHeight(least)))
            layout(placed.width, placed.height) { placed.place(0, 0) }
        },
        leftToRight,
        onTextLayout = { r ->
            val last = r.lineCount - 1
            cut = if (!r.didOverflowHeight) null else {
                val ends = (r.getLineStart(last) until r.getLineEnd(last, visibleEnd = true)).map { r.getBoundingBox(it).right }
                Cut(clampedEnd(ends, dots.size.width.toFloat(), r.size.width.toFloat()), r.getLineTop(last))
            }
        },
        overflow = TextOverflow.Clip, maxLines = lines, color = { color },
    )
}

/** The last line starts at [top] and is cut at [x]. */
private class Cut(val x: Float, val top: Float)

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

/** The height of a line of [style] in pixels, with its fraction: what a browser adds up. */
internal fun Density.exactLine(style: TextStyle): Float = style.lineHeight.value * style.fontSize.toPx()

/** How much larger than at the normal text size [style] is on this phone: Android 14 and later enlarge small text more than large text. */
internal fun Density.textGrowth(style: TextStyle): Float = style.fontSize.toPx() / (style.fontSize.value * density)

/** Text is larger than normal: only then may things be arranged in another way than on the web at 100 %. */
internal val Density.isTextLarger: Boolean get() = fontScale > 1f

// ---------- letters of a tag ----------

/**
 * Puts the letters of a tag, whose [style] is letter-spaced, into the middle as a browser does: that counts the space after the last
 * letter as a part of the word, so the letters stand half of it to the left. Newer Android versions add no letter spacing at the
 * ends of a line (measured in the preview renderer: "PDF" in 13 sp is 69.9 px at 2.625, 71.3 on the web). An older one counts it like
 * the browser, and there the letters come to stand half a space too far left: 0.7 px at 13 sp, 0.4 px at 10 sp. A word wider than its room starts at the edge, `place-items:center` of the web's grid.
 */
@Composable
internal fun tagLetters(style: TextStyle): Alignment.Horizontal {
    val spacing = with(LocalDensity.current) { style.letterSpacing.value * style.fontSize.toPx() }
    return remember(spacing) { Alignment.Horizontal { size, space, _ -> tagStart(size, space, spacing) } }
}

internal fun tagStart(size: Int, space: Int, spacing: Float): Int = ((space - size - spacing) / 2).roundToInt().coerceAtLeast(0)
