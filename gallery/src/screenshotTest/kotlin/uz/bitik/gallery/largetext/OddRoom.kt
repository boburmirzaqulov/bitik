package uz.bitik.gallery.largetext

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.i18n.Lang

/** No side of anything can be larger in Compose; a component that answers "as wide as there is" to a parent without an edge says two billion. */
private const val SANE = 1 shl 15

/**
 * What a parent may ask of a component, besides putting it on a screen: to be measured without any width (a table that scrolls sideways),
 * or with none left (a split screen, a keyboard), and how large it would like to be (`IntrinsicSize`, every dropdown). Each line returns
 * what is wrong with the answer, null for nothing. A component is not looked at here, only asked: that it looks right in the widths
 * a phone has is what [Check] and tests/parity are for.
 */
private val QUESTIONS: List<Pair<String, Density.(Measurable) -> String?>> = listOf(
    "no width" to { m -> m.measure(Constraints(maxWidth = 0, maxHeight = 800.dp.roundToPx())).let { if (it.height > SANE) "it is ${it.height} px high" else null } },
    "no width and no height" to { m -> m.measure(Constraints.fixed(0, 0)); null },
    "40 dp" to { m -> m.measure(Constraints(maxWidth = 40.dp.roundToPx(), maxHeight = 800.dp.roundToPx())); null },
    // first what such a parent asks, then the measuring
    "its size by a parent that scrolls sideways" to { m ->
        val wide = m.minIntrinsicWidth(Constraints.Infinity)..m.maxIntrinsicWidth(Constraints.Infinity)
        val high = listOf(m.minIntrinsicHeight(328.dp.roundToPx()), m.maxIntrinsicHeight(328.dp.roundToPx()), m.minIntrinsicHeight(0), m.minIntrinsicHeight(Constraints.Infinity))
        val placed = m.measure(Constraints(maxHeight = 800.dp.roundToPx()))
        if (wide.first < 1 || wide.isEmpty() || wide.last > SANE || high.any { it !in 1..SANE } || placed.width !in 1..SANE) "it would be $wide px wide and $high px high, and is ${placed.width} px wide" else null
    },
)

/** Every component with every one of [QUESTIONS], at the normal and at the largest text size: an exception here is an app that closes. */
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun NothingBreaksInOddRoom() {
    val say = Say(Lang.UZ)
    val wrong = ArrayList<String>()
    var asked = 0
    Unseen({
        check(asked >= SAMPLES.size * QUESTIONS.size * 2) { "only $asked answers were asked for".also { System.err.println("NothingBreaksInOddRoom: $it") } }
        check(wrong.isEmpty()) { "${wrong.size} answers are wrong:\n${wrong.distinct().joinToString("\n")}".also { System.err.println("NothingBreaksInOddRoom: $it") } }
    }) {
        for (sample in SAMPLES) for (size in listOf(TextSize(100), TextSize(200))) for ((what, ask) in QUESTIONS) key(sample.name, size.percent, what) {
            Sized(size) { OnScreen(360) {
                Box(Modifier.layout { piece, _ ->
                    asked++
                    val answer = try { ask(piece) } catch (e: Exception) { "${e.javaClass.simpleName}: ${e.message?.take(140)}" }
                    if (answer != null) wrong += "${sample.name} at ${size.percent} %, asked for $what: $answer"
                    layout(0, 0) { }
                }) { sample.content(say) }
            } }
        }
    }
}
