package uz.bitik.design.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.browserAscent
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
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
 * [centred]: every line in the middle of the width it is given, which must be a fixed one (`text-align:center`). [room]: how wide its place
 * is before rounding, said by the layout before it measures the text: a line of 619.1 px goes into 619.5, not into 619.
 *
 * The marks of [withWebBreaks] are only used to find the breaks, and are not in what is drawn: the app's font has no letter for them,
 * so the line gets the height of another font (1 px more, where the style has no line height of its own), and the pair they stand
 * between loses its kerning ("-y": 1 px).
 */
@Composable
internal fun WrappingText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = BitikTheme.colors.ink, last: LastLine? = null, centred: Boolean = false, room: ExactRoom? = null) {
    val marked = remember(text) { withWebBreaks(text) }
    if (marked == text && last == null && !centred && room == null) return BitikText(text, style, modifier, color)          // nearly every text
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val drawn = style.browserAscent()
    val lines = remember(measurer, text, marked, drawn, last, centred, room) { WebLines(measurer, text, marked, drawn, last = last, room = room, centred = centred).also { last?.of(it) } }
    Spacer(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }.drawBehind { lines.draw(this, color) }.then(WebLinesElement(lines)))
}

/**
 * What the layout of a thing that goes on in the last line of a text (the button of a toast) and that text ([WrappingText]) tell each
 * other. The text, when it is measured: where that line ends. The layout, before the text is drawn: how much [lower] than right under
 * the line before it the last line stands, because of what is in it.
 */
@Stable
internal class LastLine {
    /** The right edge of its last letter, with its fraction; the top of its box and its baseline, from the top of the text; how high the text is. */
    data class At(val right: Float, val top: Int, val baseline: Int, val height: Int)

    var at: At by mutableStateOf(At(0f, 0, 0, 0))
        private set
    var lower: Int by mutableIntStateOf(0)
    private var lines: WebLines? = null

    fun of(lines: WebLines) { this.lines = lines }
    fun measured(text: TextLayoutResult) { at = place(text) }

    /** Where it would be in a room [width] pixels wide: for a layout that is only asked how high it would be. Changes nothing. */
    fun asked(width: Int, density: Density): At = lines?.let { place(it.at(width, 0, density).text) } ?: at

    private fun place(text: TextLayoutResult): At {
        val line = text.lineCount - 1
        return At(text.lineEnd(line), text.getLineTop(line).roundToInt(), text.getLineBaseline(line).roundToInt(), text.size.height)
    }
}

/**
 * [text] as `white-space:normal` and `nowrap` have it: line breaks, tabs and several spaces are one space, and there is none at its ends.
 * Another app may call a file what it likes, a name of two lines too: the web shows a space there, Compose began a new line.
 */
internal fun asOneLine(text: String): String {
    if (text.none { it == '\n' || it == '\t' || it == '\r' } && "  " !in text && !text.startsWith(' ') && !text.endsWith(' ')) return text          // nearly every text
    return buildString(text.length) { for (c in text) if (c !in " \n\t\r") append(c) else if (isNotEmpty() && last() != ' ') append(' ') }.removeSuffix(" ")
}

/** The right edge of the last letter of a line. */
private fun TextLayoutResult.lineEnd(line: Int): Float = letters(line).maxOfOrNull { getBoundingBox(it).right } ?: 0f

/** The letters of a line, without the spaces at its end. */
private fun TextLayoutResult.letters(line: Int): IntRange = getLineStart(line) until getLineEnd(line, visibleEnd = true)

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
internal class WebLines(private val measurer: TextMeasurer, private val text: String, private val marked: String, private val style: TextStyle, private val most: Int = Int.MAX_VALUE, private val last: LastLine? = null, private val room: ExactRoom? = null, private val centred: Boolean = false) {
    /** A text laid out, and where the "…" after its last line goes, if it has more lines than it may show. */
    class Laid(val text: TextLayoutResult, val dots: TextLayoutResult? = null, val dotsAt: Offset = Offset.Zero)

    /** What is drawn; written while measuring, before the drawing of the same frame. The gallery's layout check reads its text ([shown]). */
    private var laid: Laid? by mutableStateOf(null, neverEqualPolicy())
    val shown: TextLayoutResult? get() = laid?.text

    fun show(laid: Laid) { this.laid = laid; last?.measured(laid.text) }

    fun draw(scope: DrawScope, color: Color) {
        val it = laid ?: return
        val lower = last?.lower ?: 0
        if (centred) with(scope) {
            // Each line by itself: Android centres with whole pixels, and cuts the line's width down to an even number of them first, which
            // puts it up to a pixel too far right.
            for (line in 0 until it.text.lineCount) translate(left = (size.width - it.text.lineEnd(line)) / 2) {
                clipRect(left = -size.width, top = it.text.getLineTop(line), right = 2 * size.width, bottom = it.text.getLineBottom(line)) { drawText(it.text, color) }
            }
        } else if (lower == 0) scope.drawText(it.text, color) else with(scope) {
            // two parts, each cut out at the boxes of its lines, which are as high as the font says its letters are
            val from = it.text.getLineTop(it.text.lineCount - 1)
            clipRect(left = -size.width, right = 2 * size.width, bottom = from) { drawText(it.text, color) }
            translate(top = lower.toFloat()) { clipRect(left = -size.width, right = 2 * size.width, top = from, bottom = it.text.size.height.toFloat()) { drawText(it.text, color) } }
        }
        if (it.dots != null) scope.drawText(it.dots, color, it.dotsAt)
    }

    /**
     * How wide the text is laid out in a place of [whole] pixels, which are rounded: a pixel or two more, if it then has no line that is longer than
     * the place really is. By [HAIR] a line may be: the widths of its letters are not rounded alike here and in a browser.
     */
    private fun Density.withRoom(whole: Int): Int {
        if (room == null || most != Int.MAX_VALUE || whole == Constraints.Infinity) return whole
        val real = room.or(whole) + HAIR
        val more = ceil(real).toInt()
        if (more <= whole) return whole
        val found = measurer.measure(marked, style, constraints = Constraints(maxWidth = more), density = this)
        return if ((0 until found.lineCount).all { found.lineEnd(it) <= real }) more else whole
    }

    fun at(place: Int, least: Int, density: Density): Laid {
        val width = density.withRoom(place)
        val found = measurer.measure(marked, style, constraints = Constraints(maxWidth = width), density = density)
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
        val cut = CutAt(whole, last, dots.exactEnd(), this.room.or(whole.size.width))
        val x = cut.x
        val hidden = cut.hide(broken)
        return Laid(measurer.measure(hidden, style, maxLines = most, constraints = wide, density = density), dots, Offset(x, whole.getLineTop(last)))
    }

    fun narrowest(density: Density): Int = ceil(measurer.measure(marked, style, density = density).multiParagraph.minIntrinsicWidth).toInt()

    /** As high as [most] lines, when that is said: the covers of a row are equal. Not `minLines`: Compose keeps that height for the whole app without looking at the font scale, and takes its own sp for it. */
    fun leastHeight(density: Density): Int = if (most == Int.MAX_VALUE) 0 else measurer.measure("\n".repeat(most - 1), style, density = density).size.height
}

/** By how many pixels a long line comes out longer than in a browser, seen at 49 letters: .29. */
private const val HAIR = .35f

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
 * Which letters are hidden behind a cut at [x]: those that end to the right of it. In a name written from left to right they are its last
 * ones; in a Hebrew or Arabic one the first ones, and in a mixed one ("Hisobot תקציב.docx") some in the middle: so it is asked for each
 * letter by its place, [ends], not by counting. What is written on another letter (an accent of its own, the second half of an emoji) is
 * hidden with that one: it has no width, and in a line from right to left its place is the letter's other edge.
 */
internal fun hiddenLetters(text: String, ends: List<Float>, x: Float): BooleanArray {
    val hidden = BooleanArray(ends.size)
    for (i in ends.indices) hidden[i] = if (i > 0 && text.belongsToLast(i)) hidden[i - 1] else ends[i] > x + .01f
    return hidden
}

private fun String.belongsToLast(i: Int): Boolean =
    this[i].isLowSurrogate() || this[i] == JOINER || this[i - 1] == JOINER || this[i].category.let { it == CharCategory.NON_SPACING_MARK || it == CharCategory.ENCLOSING_MARK || it == CharCategory.COMBINING_SPACING_MARK }

private const val JOINER = '\u200D'

/** The line [line] of [text], cut before dots of [dots] pixels in a place [room] pixels wide: where the dots begin, and what is hidden. */
private class CutAt(text: TextLayoutResult, line: Int, dots: Float, room: Float) {
    private val from = text.getLineStart(line)
    /** Asked for all letters at once: as [TextLayoutResult.getBoundingBox] says it of each, in half the time. */
    private val ends = text.letters(line).run {
        val boxes = FloatArray(4 * count())          // left, top, right, bottom
        if (!isEmpty()) text.multiParagraph.fillBoundingBoxes(TextRange(first, last + 1), boxes, 0)
        List(count()) { boxes[4 * it + 2] }
    }
    /** All of it fits, though not into the whole pixels that the text was given. */
    val fits = (ends.maxOrNull() ?: 0f) <= room
    val x = clampedEnd(ends, dots, room)
    private val hidden = hiddenLetters(text.layoutInput.text.text.substring(from, from + ends.size), ends, x)
    val shown: Int get() = hidden.count { !it }

    /** [text] with the letters behind the cut, and all that stands after this line, made transparent. */
    fun hide(text: String): AnnotatedString {
        val away = ArrayList<AnnotatedString.Range<SpanStyle>>()
        var i = 0
        while (i < hidden.size) {
            if (!hidden[i]) { i++; continue }
            val start = i
            while (i < hidden.size && hidden[i]) i++
            away += AnnotatedString.Range(SpanStyle(Color.Transparent), from + start, from + i)
        }
        if (from + hidden.size < text.length) away += AnnotatedString.Range(SpanStyle(Color.Transparent), from + hidden.size, text.length)
        return AnnotatedString(text, away)
    }
}

/** How wide a text of one line is, not rounded up to whole pixels as every width is that Compose tells. */
private fun TextLayoutResult.exactEnd(): Float = getHorizontalPosition(layoutInput.text.length, true)

/**
 * How wide the place of a text really is that may be cut ([CutText], [ClampedText]), told by the layout that gives it that place: 852 px
 * that begin at 48.5, or 468.2. Constraints are whole pixels, and in 468 of them the dots after "nusxasi va" (467.95 with a hair) had
 * no room where a browser has it. Unsaid, or no longer what was said, it is the whole pixels.
 */
@Stable
internal class ExactRoom {
    var px: Float by mutableFloatStateOf(Float.NaN)
}
internal fun ExactRoom?.or(whole: Int): Float = this?.px?.takeIf { abs(it - whole) < 1 } ?: whole.toFloat()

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
internal fun ClampedText(text: String, style: TextStyle, color: Color, lines: Int, modifier: Modifier = Modifier, room: ExactRoom? = null) {
    val shown = asMuchAsIsSeen(asOneLine(text), style, lines)
    val marked = remember(shown) { withWebBreaks(shown) }
    val drawn = style.browserAscent()
    val leftToRight = remember(drawn) { drawn.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left) }
    val measurer = rememberTextMeasurer(cacheSize = 6)
    val laid = remember(measurer, shown, marked, leftToRight, lines, room) { WebLines(measurer, shown, marked, leftToRight, lines, room = room) }
    Spacer(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }.drawBehind { laid.draw(this, color) }.then(WebLinesElement(laid)))
}


/**
 * One line that ends in "…" when it has no room: `white-space:nowrap;text-overflow:ellipsis` of the web. Every such text of this
 * package goes through here, not through Compose's own `TextOverflow.Ellipsis`.
 *
 * Compose (Android) puts the dots INTO the text and shapes the line again, so the "…" is kerned with the letter before it: after an
 * "F" or an "r" it stands up to 4.6 px further left than in a browser, and letters that a browser still shows may be gone. A browser
 * leaves the line as it was shaped, shows the letters that fit before the dots ([clampedEnd]; [room]: how wide that place is before it
 * is rounded) and puts the dots after the last of them. So the whole line is laid out here, and where it does not fit it is drawn again with the letters behind the cut made
 * transparent (shaped as before: a colour does not break a run of letters), and with the dots drawn by themselves where the last
 * letter ends. Not cut off with a clip: the "j" after a cut reaches back under the letter before it, and its hook stayed in the
 * picture. As in [ClampedText], the page's direction decides where a line starts and where the dots stand, whatever the letters.
 *
 * Of a text without an end only the beginning is laid out, and it ends in "…" too: [asMuchAsIsSeen].
 *
 * [typed]: what stands in a field keeps all its spaces.
 *
 * A screen reader reads the whole text, as on the web. The gallery's layout check cannot ask a drawing where a text was cut: it
 * finds [CutLineNode] by its name and reads [CutLine].
 */
@Composable
internal fun CutText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = BitikTheme.colors.ink, room: ExactRoom? = null, typed: Boolean = false) {
    val shown = asMuchAsIsSeen(if (typed) text else asOneLine(text), style, lines = 1)
    CutLineOf(shown, style, if (shown == text) modifier else modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }, color, room)
}

/** Twice as long as the longest name of a file (255), and wider than a phone in the narrowest letters. */
private const val LINE_MOST = 512
/** Where even a text of letters that have no width is given up. */
private const val LINE_END = 2 * LINE_MOST

/**
 * [text], or so much of a very long one as can be seen in [lines] lines. An app that passes a file may call it what it likes, and asking
 * Android where each letter ends takes as long as their number squared: a name of ten thousand letters held the renderer of the
 * previews for many seconds. So [LINE_MOST] letters are laid out, or [LINE_END] where those are not wider than the window has room for
 * (many of them have no width, or the screen is a very wide one). A place wider than the window scrolls sideways, and the text ends in it.
 *
 * One thing is not as in a browser: where such a text has both directions of writing, a browser can show letters that are not
 * laid out here (the end of a long Hebrew part is on its left, where the line begins), and others of the text stand in their place.
 */
@Composable
private fun asMuchAsIsSeen(text: String, style: TextStyle, lines: Int): String {
    if (text.length <= LINE_MOST) return text
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val window = LocalWindowInfo.current.containerSize.width * lines
    return remember(text, style, lines, measurer, window) {
        shortened(text, LINE_MOST, LINE_END) { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width > window }
    }
}

/**
 * The beginning of [text]: [most] letters, twice as many until they are [enough], [end] at most; all of it when it is not longer than
 * that. What is shorter than the text ends in "…", as a part of it: also where all that is left has room, nobody may take it for the
 * whole ("Hisobot.pdf", many letters without a width, ".apk"). It ends between two letters as a reader has them, not inside an
 * emoji or before an accent; but a "letter" that goes on for half of the text is cut anywhere.
 */
internal fun shortened(text: String, most: Int, end: Int, enough: (String) -> Boolean): String {
    var length = most
    while (length < text.length) {
        // with the whole letter after the cut, both halves of an emoji: whether it belongs to the one before
        val letters = BreakIterator.getCharacterInstance(Locale.ROOT).run { setText(text.substring(0, minOf(text.length, length + 2))); preceding(length + 1) }
        val at = if (letters > length / 2) letters else if (text[length].isLowSurrogate()) length - 1 else length
        val shown = text.substring(0, at)
        if (length >= end || enough(shown)) return "$shown…"
        length = minOf(2 * length, end)
    }
    return text
}

@Composable
private fun CutLineOf(text: String, style: TextStyle, modifier: Modifier, color: Color, room: ExactRoom?) {
    val drawn = style.browserAscent()
    val leftToRight = remember(drawn) { drawn.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left) }
    val measurer = rememberTextMeasurer(cacheSize = 2)
    val dots = remember(measurer, leftToRight) { measurer.measure("…", leftToRight) }
    val line = remember(text, drawn) { CutLine() }
    BasicText(
        text,
        modifier.drawWithContent {
            val shown = line.shown ?: return@drawWithContent drawContent()
            drawText(shown, color)
            if (line.letters >= 0) drawText(dots, color, Offset(line.x, line.top))
        }.then(CutLineElement(line)),
        leftToRight,
        onTextLayout = { r ->
            if (!r.didOverflowWidth) line.whole() else {
                val wide = dots.exactEnd()
                val cut = CutAt(r, 0, wide, room.or(r.size.width))
                fun laid(text: AnnotatedString) = measurer.measure(text, leftToRight, softWrap = false, maxLines = 1)
                // drawn by itself although nothing is cut: BasicText would clip the part of a pixel that it does not know of
                if (cut.fits) line.all(laid(AnnotatedString(text)))
                // by the baseline: a letter of another font (Arabic, an emoji) makes the line higher than the dots' own
                else line.cut(laid(cut.hide(text)), cut.x, r.firstBaseline - dots.firstBaseline, cut.shown, cut.x + wide)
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
    fun all(shown: TextLayoutResult) { letters = -1; this.shown = shown }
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
 * How far above the letters' own box (their font's ascent and descent, [content] pixels) a line [line] pixels high begins: half of what it
 * has more than they, a whole number and never rounded up; less than nothing for a line that is lower than its letters (`line-height:1`:
 * a tag). A browser does it like this with the exact height of the line, and Compose (`LineHeightStyle.Alignment.Center`) with the
 * whole number that it makes of it: for lines of 50.7 px round letters of 47 the browser has 1 px above them, and Compose, with 51, has 2.
 */
internal fun halfLeading(line: Float, content: Int): Int = floor((line - content) / 2).toInt()

/** How high the letters of [style] are by their font alone, in pixels: a line of it without a `line-height`. */
@Composable
internal fun letterHeight(style: TextStyle): Int {
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val density = LocalDensity.current
    val drawn = style.browserAscent()
    return remember(measurer, drawn, density) { measurer.measure("x", drawn.copy(lineHeight = TextUnit.Unspecified), density = density).size.height }
}

/**
 * For a text that is drawn with [wholePixelLines] of [style] (the style itself, with the CSS's `line-height`): moves each line to where a
 * browser has it ([lineShift]). Lines of a whole number of pixels drift from the web's by up to half a pixel a line, which is a pixel and
 * a half in the fourth line of a hint at 200 %; a browser puts line n at n times the exact height, with a [halfLeading] of that height
 * over its letters, and rounds the sum. The text's own height stays that of the whole-pixel lines; a parent that needs the browser's
 * asks [exactLines].
 *
 * [begins]: where the text really begins, from the pixel it was put on; read while drawing. Every line of a sum that ends in .4 may be
 * rounded otherwise than one that ends in .0.
 *
 * Lines that are not moved alike are drawn apart, each run of them cut out at its boxes: with a `line-height` of 1.25 and more, which all texts
 * of more than one line here have, no letter reaches out of that.
 */
@Composable
internal fun Modifier.summedLines(style: TextStyle, begins: () -> Float = { 0f }): Modifier {
    val density = LocalDensity.current
    val exact = remember(style, density) { with(density) { exactLine(style) } }
    val whole = remember(style, density) { with(density) { wholeLinePx(style.fontSize.toPx(), style.lineHeight.value) } }
    val letters = letterHeight(style)
    return drawWithContent {
        val from = begins()
        val lines = (size.height / whole).roundToInt()
        val shifts = FloatArray(lines) { lineShift(it, exact, whole, letters, from) }
        if (shifts.all { it == 0f }) drawContent()
        else if (shifts.all { it == shifts[0] }) translate(top = shifts[0]) { this@drawWithContent.drawContent() }
        else {
            var i = 0
            while (i < lines) {          // those next to each other that are moved alike at once: a journal has hundreds of lines
                val first = i
                while (i < lines && shifts[i] == shifts[first]) i++
                translate(top = shifts[first]) { clipRect(left = -size.width, top = first * whole, right = 2 * size.width, bottom = i * whole) { this@drawWithContent.drawContent() } }
            }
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
    }.summedLines(style) { told.begins }
}

/**
 * How many pixels line [line] (from 0) of a text with lines [whole] pixels apart is moved, to stand where a browser rounds it to with lines
 * [exact] apart round [letters] pixels of letters, in a text that begins [begins] of a pixel behind the pixel it was put on. Lines lower than their
 * letters reach out of the text above it in a browser; Compose makes the first one so much higher.
 */
internal fun lineShift(line: Int, exact: Float, whole: Float, letters: Int, begins: Float = 0f): Float =
    (begins + line * exact + halfLeading(exact, letters)).roundToInt() - (line * whole + halfLeading(whole, letters).coerceAtLeast(0))

/** The height of a line of [style] in pixels, with its fraction: what a browser adds up, cut down to the 64ths of a pixel it counts in. */
internal fun Density.exactLine(style: TextStyle): Float = floor(style.lineHeight.value * style.fontSize.toPx() * 64 + .01f) / 64

/** How much larger than at the normal text size [style] is on this phone: Android 14 and later enlarge small text more than large text. */
internal fun Density.textGrowth(style: TextStyle): Float = style.fontSize.toPx() / (style.fontSize.value * density)

/** Text is larger than normal: only then may things be arranged in another way than on the web at 100 %. */
internal val Density.isTextLarger: Boolean get() = fontScale > 1f

// ---------- letters of a tag ----------

/**
 * The letters of a file's type (`line-height:1`, letter-spaced) in the middle of their box, `place-items:center` of the web: [height]
 * high, as wide as the letters with [paddingH] on both sides and [minWidth] at least. The box's colour and shape are the [modifier]'s;
 * what is given to it as a fixed size counts for the box, not for where the letters stand. [origin]: where the box really begins
 * ([SubPixel]), for a layout that adds before it rounds.
 *
 * One sum of exact lengths, rounded once, because three things that are rounded elsewhere put the letters a pixel off here: the width of
 * a word, which Compose tells rounded up; the space after the last letter, which a browser counts as a part of the word, so that the
 * letters stand half of it to the left (newer Android versions add no letter spacing at the ends of a line, measured in the preview
 * renderer: "PDF" in 13 sp is 69.9 px at 2.625, 71.3 on the web; an older one counts it like the browser, and there the letters come to
 * stand half a space too far left: 0.7 px at 13 sp, 0.4 px at 10 sp); and the line, which is lower than its letters ([halfLeading]).
 * A word wider than its room starts at the edge, as in the web's grid.
 */
@Composable
internal fun TagLetters(text: String, style: TextStyle, color: Color, minWidth: Dp, height: Dp, modifier: Modifier = Modifier, paddingH: Dp = 0.dp, origin: SubPixel? = null) {
    val letters = tagStyle(style)
    val word = tagWord(text, style)
    Layout({ BitikText(text, letters, Modifier.wrapContentWidth(Alignment.Start, unbounded = true), color, maxLines = 1, softWrap = false) }, modifier) { (it), constraints ->
        val wide = tagWidth(word, minWidth.toPx(), paddingH.toPx())
        val width = constraints.constrainWidth(wide.roundToInt())
        val placed = it.measure(Constraints(maxWidth = width))
        layout(width, constraints.constrainHeight(height.roundToPx())) {
            placed.place(tagStart(wide, word, origin?.x ?: 0f), tagTop(height.toPx(), exactLine(style), placed.height, origin?.y ?: 0f))
        }
    }
}

/** A tag's style without its `line-height:1`: a line as high as the letters themselves, put where it belongs by [halfLeading]. */
@Composable
internal fun tagStyle(style: TextStyle): TextStyle = remember(style) { style.copy(lineHeight = TextUnit.Unspecified) }

/** How wide the word is in a browser, not rounded: with the space after its last letter. */
@Composable
internal fun tagWord(text: String, style: TextStyle): Float = exactWidth(text, style) + with(LocalDensity.current) { style.letterSpacing.value * style.fontSize.toPx() }

/** How wide [text] is in one line, not rounded: the place after the last letter. Every width that Compose tells is rounded up already. */
@Composable
internal fun exactWidth(text: String, style: TextStyle): Float {
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val density = LocalDensity.current
    return remember(measurer, text, style, density) { measurer.measure(text, style, density = density).getHorizontalPosition(text.length, true) }
}

internal fun tagWidth(word: Float, least: Float, padding: Float): Float = max(least, word + 2 * padding)

/** Where the letters of a [word] begin in a box [wide] pixels wide that itself begins [begins] of a pixel behind its pixel. */
internal fun tagStart(wide: Float, word: Float, begins: Float = 0f): Int = (begins + (wide - word) / 2).roundToInt().coerceAtLeast(0)

/** The top of the letters' own box, [letters] pixels high, in a box of [high] pixels with a line of [line] in its middle. */
internal fun tagTop(high: Float, line: Float, letters: Int, begins: Float = 0f): Int = (begins + (high - line) / 2 + halfLeading(line, letters)).roundToInt()
