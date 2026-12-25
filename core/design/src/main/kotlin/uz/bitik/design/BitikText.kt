package uz.bitik.design

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.abs
import kotlin.math.floor

/**
 * Text in one of the styles of [BitikType]. The colour goes in apart from the style: it is used when the text is drawn, so
 * no new [TextStyle] is made and the text is not measured again when only the colour changes. [overflow] is for the CSS's
 * `text-overflow: ellipsis`.
 */
@Composable
fun BitikText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = BitikTheme.colors.ink,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
) = BasicText(text, modifier, style.browserAscent(), overflow = overflow, softWrap = softWrap, maxLines = maxLines, color = { color })

/**
 * This style, with letters a hundred-thousandth larger where their ascent comes to exactly half a pixel. A browser rounds the ascent
 * of a font, a length, to the nearest pixel and a half upwards: 73.5 is 74. Android has it as a place above the baseline, below
 * nothing, and there a half goes the other way: -73.5 is -73. Every line of such a text was a pixel lower than the web's and its
 * letters stood a pixel higher (15 sp at 200 % on a screen of 3 px per dp, letters of 75 px: a row of the recent files had two such lines,
 * a card of four rows was 8 px short). The descent needs nothing: it is a length for both.
 *
 * All the text of this package is drawn and measured with this.
 */
@Composable
internal fun TextStyle.browserAscent(): TextStyle {
    val density = LocalDensity.current
    return remember(this, density) { with(density) { if (ascentIsHalf(fontSize.toPx())) copy(fontSize = fontSize * HAIR_LARGER) else this@browserAscent } }
}

/** Whether letters of [px] pixels have an ascent of some pixels and a half. */
internal fun ascentIsHalf(px: Float): Boolean = (px * ASCENT).let { abs(it - floor(it) - .5f) < .001f }

/** Golos Text's ascent by its size (`hhea.ascent` 980 of 1000), the same in all its weights: HelpersTest reads it from the files. */
internal const val ASCENT = .98f
private const val HAIR_LARGER = 1.00001f
