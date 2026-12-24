package uz.bitik.design.components

import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Two things about text that a browser does and Compose does otherwise, for the pieces in which it can be seen.

/**
 * A style whose `line-height` is a whole number of pixels, the nearest one. A browser puts lines 44.36 px apart and rounds
 * only the sum; Compose rounds every line up, and two lines of a hint make their row a pixel and a half too high.
 */
@Composable
internal fun TextStyle.wholePixelLines(): TextStyle {
    val density = LocalDensity.current
    return remember(this, density) { with(density) { copy(lineHeight = (wholeLinePx(fontSize.toPx(), lineHeight.value) - .01f).toSp()) } }          // a hair less, so that it is not rounded up to one more
}

internal fun Density.wholeLinePx(fontPx: Float, em: Float): Float = (fontPx * em).roundToInt().toFloat()

/**
 * The line under a text (`text-decoration: underline`) as Chromium draws it: a tenth of the font's size thick, a little below
 * the baseline, and with a gap wherever a letter reaches into it (`text-decoration-skip-ink: auto`). Android's own underline
 * is thinner and runs through the letters.
 */
internal class WebUnderline private constructor(private val top: Float, private val height: Float, private val pieces: List<Piece>) {
    class Piece(val start: Float, val end: Float)

    /** [baseline] of the text, whose first letter starts at [left]. */
    fun DrawScope.draw(left: Float, baseline: Float, color: Color) {
        for (i in pieces.indices) pieces[i].let { drawRect(color, Offset(left + it.start, baseline + top), Size(it.end - it.start, height)) }
    }

    companion object {
        /** For [text] in one line of [width] pixels, drawn with [typeface] at [fontPx]. */
        fun of(text: String, typeface: Typeface, fontPx: Float, width: Float): WebUnderline {
            val thick = fontPx / 10          // Blink's "auto" thickness; it paints whole pixels of it
            val top = ceil(thick / 2).coerceAtLeast(1f)
            val letters = Path().also {
                // "linear" as in TextMotion.Animated: otherwise every letter has a whole number of pixels and the gaps drift away from them
                Paint(Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { this.typeface = typeface; textSize = fontPx }.getTextPath(text, 0, text.length, 0f, 0f, it)
            }
            val band = Path().apply { addRect(-fontPx, top, width + fontPx, top + thick, Path.Direction.CW) }
            letters.op(band, Path.Op.INTERSECT)
            return WebUnderline(top, floor(thick).coerceAtLeast(1f), lineAround(contours(letters), width, thick))
        }

        /** From where to where every closed line of [path] reaches. */
        private fun contours(path: Path): List<Piece> {
            val out = ArrayList<Piece>()
            val line = PathMeasure(path, true)
            val at = FloatArray(2)
            do {
                var from = Float.POSITIVE_INFINITY; var to = Float.NEGATIVE_INFINITY
                val steps = ceil(line.length * 4).toInt()          // every quarter of a pixel
                for (i in 0..steps) if (steps > 0 && line.getPosTan(line.length * i / steps, at, null)) { from = min(from, at[0]); to = max(to, at[0]) }
                if (from < to) out += Piece(from, to)
            } while (line.nextContour())
            return out
        }

        /** What is left of a line of [width] when it keeps [distance] from all [letters] on both sides. */
        fun lineAround(letters: List<Piece>, width: Float, distance: Float): List<Piece> {
            val out = ArrayList<Piece>()
            var x = 0f
            for (l in letters.sortedBy { it.start }) {
                if (l.start - distance > x) out += Piece(x, min(l.start - distance, width))
                x = max(x, l.end + distance)
            }
            if (x < width) out += Piece(x, width)
            return out
        }
    }
}

/** The typeface behind a style of `BitikType`; the fonts are in the app, so it is there at once. */
@Composable
internal fun typefaceOf(style: TextStyle): State<Any> = LocalFontFamilyResolver.current.resolve(style.fontFamily, style.fontWeight!!)
