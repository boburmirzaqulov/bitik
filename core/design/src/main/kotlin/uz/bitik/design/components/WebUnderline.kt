package uz.bitik.design.components

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.TextStyle
import uz.bitik.design.BitikType
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The line under a text (`text-decoration: underline`) as Chromium draws it: a tenth of the font's size thick, a little below
 * the baseline, and with a gap wherever a letter reaches into it (`text-decoration-skip-ink: auto`). Android's own underline
 * is thinner and runs through the letters.
 */
internal class WebUnderline(private val top: Float, private val height: Float, private val width: Float, private val pieces: List<Piece>) {
    class Piece(val start: Float, val end: Float)

    /** [baseline] of the text, whose first letter starts at [left]: a part of a pixel, in something that lies on whole ones. */
    fun DrawScope.draw(left: Float, baseline: Float, color: Color) {
        for (i in pieces.indices) {
            val (from, to) = edges(i, left)
            drawRect(color, Offset(from, baseline + top), Size(to - from, height))
        }
    }

    /**
     * Where piece [i] begins and ends. The line's own two ends are where the word's are, on parts of a pixel, and are smoothed; the gaps
     * are cut out of it at whole pixels, the nearest ones (so in every capture of toast-action).
     */
    internal fun edges(i: Int, left: Float): Pair<Float, Float> {
        fun cut(x: Float) = (left + x).roundToInt().toFloat()
        return (if (i == 0 && pieces[i].start == 0f) left else cut(pieces[i].start)) to (if (i == pieces.lastIndex && pieces[i].end == width) left + width else cut(pieces[i].end))
    }

    companion object {
        /** Golos has 1000 units to an em. */
        private const val FONT_UNITS = 1000f

        /** For [text] in one line of [width] pixels, drawn with [typeface] at [fontPx]. */
        fun of(text: String, typeface: Typeface, fontPx: Float, width: Float): WebUnderline {
            val thick = fontPx / 10          // Blink's "auto" thickness; it paints whole pixels of it
            val top = ceil(thick / 2).coerceAtLeast(1f)
            val letters = Path().also {
                // "linear" as in TextMotion.Animated: otherwise every letter has a whole number of pixels and the gaps drift away from them.
                // And asked for in the font's own units, then made smaller: at the size itself every width is cut to a part of a pixel,
                // which adds up to .04 px at the end of a word, enough for a gap that ends at a half to be a pixel shorter.
                Paint(Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { this.typeface = typeface; textSize = FONT_UNITS }.getTextPath(text, 0, text.length, 0f, 0f, it)
                it.transform(Matrix().apply { setScale(fontPx / FONT_UNITS, fontPx / FONT_UNITS) })
            }
            // Which part of a letter counts begins half a pixel under the line's upper edge: measured with a "y", whose slanted stroke tells
            // it, in Chromium at 141 sizes from 30 to 100 px: at 123 of them its gap ends within .03 px of where this puts it, and "ş" at all.
            // One thing is left out: where the band begins between .070 and .075 em under the baseline (letters of 33.5 to 35, 47 to 49.5 and 60.5
            // to 64 px), Chromium takes the "y" to be .03 to .15 px wider than it is. That is one column of the line when the gap ends that near to
            // a half. At any size a gap may end nearer to a half than the places of the letters are known on both sides, some hundredths of a pixel.
            val band = Path().apply { addRect(-fontPx, top + .5f, width + fontPx, top + thick, Path.Direction.CW) }
            letters.op(band, Path.Op.INTERSECT)
            return WebUnderline(top, floor(thick).coerceAtLeast(1f), width, lineAround(contours(letters), width, thick))
        }

        /** From where to where every closed line of [path] reaches. */
        private fun contours(path: Path): List<Piece> {
            val out = ArrayList<Piece>()
            val line = PathMeasure(path, true)
            val box = RectF()
            do {
                // the whole contour as a path of its own: its box is exact, points along it miss its corners by up to an eighth of a pixel
                val contour = Path()
                if (!line.getSegment(0f, line.length, contour, true)) continue
                contour.computeBounds(box, true)
                if (box.left < box.right) out += Piece(box.left, box.right)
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
