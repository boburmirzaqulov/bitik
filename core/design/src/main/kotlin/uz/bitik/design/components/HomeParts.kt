package uz.bitik.design.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import kotlin.math.roundToInt

// What the pieces of the home page share and no other screen needs yet.

/** The height of a line of [style] in pixels, with its fraction: what a browser adds up. */
internal fun Density.exactLine(style: TextStyle): Float = style.lineHeight.value * style.fontSize.toPx()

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
        },
        leftToRight,
        onTextLayout = { r ->
            val last = r.lineCount - 1
            cut = if (!r.didOverflowHeight) null else {
                val ends = (r.getLineStart(last) until r.getLineEnd(last, visibleEnd = true)).map { r.getBoundingBox(it).right }
                Cut(clampedEnd(ends, dots.size.width.toFloat(), r.size.width.toFloat()), r.getLineTop(last))
            }
        },
        overflow = TextOverflow.Clip, maxLines = lines, minLines = lines, color = { color },
    )
}

/** The last line starts at [top] and is cut at [x]. */
private class Cut(val x: Float, val top: Float)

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

/**
 * What a hold needs to feel as on the web (`holdable()`): the web has its own timer of 500 ms besides the phone's setting, and the
 * first of the two counts. Around an element with `onLongClick`; that must also say `hapticFeedbackEnabled = false`, because the web
 * gives another tick than Compose, and from the screen's side.
 */
@Composable
internal fun WebHold(content: @Composable () -> Unit) {
    val phone = LocalViewConfiguration.current
    CompositionLocalProvider(LocalViewConfiguration provides remember(phone) { WebHoldConfiguration(phone) }, content = content)
}

internal class WebHoldConfiguration(phone: ViewConfiguration) : ViewConfiguration by phone {
    override val longPressTimeoutMillis: Long = minOf(phone.longPressTimeoutMillis, 500L)
}
