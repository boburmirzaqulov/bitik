package uz.bitik.design

import androidx.compose.ui.graphics.ColorMatrix
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Night reading (`#viewer.night` in the CSS): a page goes through `invert(.86) hue-rotate(180deg)`, so white paper turns
 * dark and black text light while colours keep their hue. It belongs to the document, not to the theme: the user switches
 * it on separately. Use the matrix with `ColorFilter.colorMatrix`.
 */
object BitikNightReading {
    const val pageInvert = .86f
    const val pictureInvert = 1f
    const val hueRotateDegrees = 180f

    /** For a page. (One matrix for all: a ColorMatrix can be written to, do not.) */
    val page: ColorMatrix = filter(pageInvert)
    /** For a picture inside an already filtered page: `invert(1) hue-rotate(180deg)` turns it back. */
    val picture: ColorMatrix = filter(pictureInvert)

    // The matrices of the CSS filter functions (Filter Effects, "feColorMatrix"), in Android's 0..255 scale.
    private fun filter(invert: Float): ColorMatrix {
        val c = cos(hueRotateDegrees * PI / 180).toFloat()
        val s = sin(hueRotateDegrees * PI / 180).toFloat()
        val k = 1 - 2 * invert                      // invert(a): c' = a + c (1 - 2a)
        val add = invert * 255
        fun row(r: Float, g: Float, b: Float) = floatArrayOf(r * k, g * k, b * k, 0f, (r + g + b) * add)
        return ColorMatrix(
            row(.213f + c * .787f - s * .213f, .715f - c * .715f - s * .715f, .072f - c * .072f + s * .928f) +
                row(.213f - c * .213f + s * .143f, .715f + c * .285f + s * .140f, .072f - c * .072f - s * .283f) +
                row(.213f - c * .213f - s * .787f, .715f - c * .715f + s * .715f, .072f + c * .928f + s * .072f) +
                floatArrayOf(0f, 0f, 0f, 1f, 0f),
        )
    }
}
