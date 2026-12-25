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
 * This style, with letters a millionth larger where their ascent comes to exactly half a pixel. A browser rounds the ascent
 * of a font, a length, to the nearest pixel and a half upwards: 73.5 is 74. Android has it as a place above the baseline, below
 * nothing, and there a half goes the other way: -73.5 is -73. Every line of such a text was a pixel lower than the web's and its
 * letters stood a pixel higher (15 sp at 200 % on a screen of 3 px per dp, letters of 75 px: a row of the recent files had two such lines,
 * a card of four rows was 8 px short). The descent needs nothing: it is a length for both.
 *
 * The rule asks for the ascent of Golos, whatever the text. Letters that Golos does not have (Arabic, an emoji) come from a font of the
 * phone with an ascent of its own. They become a millionth larger too when Golos's ascent is a half, which it is at 25, 75 and 125 px
 * only. That is .0001 px and moves no line: an ascent is so many of the 1000 or 2048 units of its font, so at these sizes it is either a
 * half itself, and then goes up as in a browser, or at least .0004 px away from one. Where only the other font's ascent is a half, nothing is done and its line may be a pixel lower than
 * in a browser; which font that is differs between phones, and the web page had the same one.
 *
 * All the text of this package is drawn and measured with this.
 */
@Composable
internal fun TextStyle.browserAscent(): TextStyle {
    val density = LocalDensity.current
    return remember(this, density) { with(density) { if (ascentIsHalf(fontSize.toPx())) copy(fontSize = fontSize * HAIR_LARGER) else this@browserAscent } }
}

/** Whether letters of [px] pixels have an ascent of some pixels and a half: that itself, with what the arithmetic of Float adds to it. */
internal fun ascentIsHalf(px: Float): Boolean = (px * ASCENT).let { abs(it - floor(it) - .5f) < HALF }

/** Golos Text's ascent by its size (`hhea.ascent` 980 of 1000), the same in all its weights: HelpersTest reads it from the files. */
internal const val ASCENT = .98f
/** Nearer to a half than any size of letters that only comes close to one, on any phone (HelpersTest asks for all of them), and farther than an error of Float. */
private const val HALF = 3e-5f
/** At 75 px ten times the smallest step that a Float can make there. */
internal const val HAIR_LARGER = 1.000001f
