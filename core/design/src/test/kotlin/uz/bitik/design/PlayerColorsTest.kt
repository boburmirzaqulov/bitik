package uz.bitik.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.design.components.PlayerColors

/** The words and buttons of the player are read over any picture: white, black, and every grey between. */
class PlayerColorsTest {
    private fun linear(c: Float): Double = if (c <= .04045f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun Color.light(): Double = 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)
    private fun contrast(a: Color, b: Color): Double { val x = a.light(); val y = b.light(); return (max(x, y) + .05) / (min(x, y) + .05) }
    private val look = PlayerColors.OverPicture
    private val greys = (0..255).map { Color(it, it, it) }
    private fun atLeast(least: Double, what: String, of: (Color) -> Double) = greys.minBy(of).let { assertTrue(of(it) >= least, "$what over $it: ${of(it)}") }

    @Test fun `over any picture`() {
        atLeast(4.5, "words") { contrast(look.ink, look.scrim.compositeOver(it)) }
        atLeast(4.5, "icons") { contrast(look.onButton, look.button.compositeOver(it)) }
        atLeast(3.0, "the played part and the knob") { val ground = look.scrim.compositeOver(it); contrast(look.played, look.track.compositeOver(ground)) }
        val ring = BitikColors.Dark.accent
        atLeast(3.0, "the ring on a button") { contrast(ring, look.button.compositeOver(it)) }
        atLeast(3.0, "the ring of the slider") { contrast(ring, look.scrim.compositeOver(it)) }
    }

    @Test fun `on a surface of its own`() = listOf(BitikColors.Light, BitikColors.Dark).forEach { colors ->
        val of = PlayerColors.of(colors)
        for ((what, a, b) in listOf(Triple("words", of.ink, colors.chrome), Triple("icons", of.onButton, of.button), Triple("play", of.onMain, of.main))) assertTrue(contrast(a, b) >= 4.5, "$what, dark ${colors.isDark}: ${contrast(a, b)}")
        for ((what, a, b) in listOf(Triple("the slider", of.played, colors.chrome), Triple("its rest", of.played, of.track))) assertTrue(contrast(a, b) >= 3, "$what, dark ${colors.isDark}: ${contrast(a, b)}")
    }
}
