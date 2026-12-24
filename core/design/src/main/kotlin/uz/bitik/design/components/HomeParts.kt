package uz.bitik.design.components

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikTheme
import uz.bitik.design.cssBorder
import kotlin.math.roundToInt

// What the pieces of the home page share and no other screen needs yet.

/**
 * The style with its line height at the NEAREST whole pixel. Compose rounds every line up, a browser keeps the fraction: two
 * lines of a cover's name are 78.75 px on the web, 80 with 40 px lines and 78 with 39 px ones. Never more than half a pixel
 * a line away, at any density and font scale. Only for styles whose line height is in em.
 */
@Composable
internal fun TextStyle.withNearestLine(): TextStyle {
    val density = LocalDensity.current
    return remember(this, density) { withNearestLine(density) }
}

internal fun TextStyle.withNearestLine(density: Density): TextStyle = with(density) {
    require(lineHeight.isEm) { "the line height of this style is not a multiple of its size" }
    // a hair less, so that the way through em and back is not rounded up to one pixel more
    copy(lineHeight = ((exactLine(this@withNearestLine).roundToInt() - .01f) / fontSize.toPx()).em)
}

/** The height of a line of [style] in pixels, with its fraction: what a browser adds up. */
internal fun Density.exactLine(style: TextStyle): Float = style.lineHeight.value * style.fontSize.toPx()

/**
 * How many pixels from the start of a line its "…" stands, `-webkit-line-clamp` of the web: right after the last letter, or where as
 * many letters are left as it needs room for. [ends] are the right edges of the letters, without spaces at the end.
 */
internal fun clampedEnd(ends: List<Float>, ellipsis: Float, width: Float): Float = ends.lastOrNull { it + ellipsis <= width } ?: 0f

/**
 * Text of [lines] lines at most (and as high as [lines] in any case), cut as `-webkit-line-clamp` cuts: the last line is broken
 * between words like every other, and the "…" follows its last word. Compose's own Ellipsis fills the line up with the beginning of
 * the next word instead: "nusxasi va b…" for the web's "nusxasi va…". A screen reader reads the whole text, as on the web.
 */
@Composable
internal fun ClampedText(text: String, style: TextStyle, color: Color, lines: Int, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val dots = remember(measurer, style) { measurer.measure("…", style) }
    // where the last line is cut, written when the text has been measured and read when it is drawn
    var cut by remember(text, style, lines) { mutableStateOf<Offset?>(null) }
    BasicText(
        text,
        modifier.drawWithContent {
            val at = cut ?: return@drawWithContent drawContent()
            clipRect(top = -size.height, bottom = at.y, left = -size.width, right = 2 * size.width) { this@drawWithContent.drawContent() }
            clipRect(top = at.y, left = -size.width, right = at.x) { this@drawWithContent.drawContent() }
            drawText(dots, color, Offset(at.x, at.y))
        },
        style,
        onTextLayout = { r ->
            val last = r.lineCount - 1
            cut = if (!r.didOverflowHeight) null else {
                val ends = (r.getLineStart(last) until r.getLineEnd(last, visibleEnd = true)).map { r.getBoundingBox(it).right }
                Offset(clampedEnd(ends, dots.size.width.toFloat(), r.size.width.toFloat()), r.getLineTop(last))
            }
        },
        overflow = TextOverflow.Clip, maxLines = lines, minLines = lines, color = { color },
    )
}

/**
 * Puts the letters of a tag, whose [style] is letter-spaced, into the middle as a browser does: that counts the space after the last
 * letter as a part of the word, so the letters stand half of it to the left. Compose leaves it out (measured: "PDF" in 13 sp is
 * 69.9 px at 2.625, 71.3 on the web). A word wider than its room starts at the edge, `place-items:center` of the web's grid.
 */
@Composable
internal fun tagLetters(style: TextStyle): Alignment.Horizontal {
    val spacing = with(LocalDensity.current) { style.letterSpacing.value * style.fontSize.toPx() }
    return remember(spacing) { Alignment.Horizontal { size, space, _ -> tagStart(size, space, spacing) } }
}

internal fun tagStart(size: Int, space: Int, spacing: Float): Int = ((space - size - spacing) / 2).roundToInt().coerceAtLeast(0)

/**
 * `:focus-visible`: a ring in `accent` around the element that the keyboard is on, [offset] away from its edge (inside it when
 * negative). A touch never gives the focus to a button, so it is not seen in normal use, as on the web. [radius] is the
 * element's own corner. Read while drawing: a moving focus composes nothing again.
 */
@Composable
internal fun Modifier.homeFocusRing(source: InteractionSource, radius: Dp, offset: Dp = BitikDimens.focusRingOffset): Modifier {
    val focused by source.collectIsFocusedAsState()
    val color = BitikTheme.colors.accent
    return drawWithContent {
        drawContent()
        if (!focused) return@drawWithContent
        val line = cssBorder(BitikDimens.focusRing).toPx().roundToInt().toFloat()
        val out = offset.toPx() + line / 2          // a stroke is painted to both sides of its path
        val corner = if (radius.value == 0f) 0f else radius.toPx() + out
        drawRoundRect(color, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(corner), Stroke(line))
    }
}
