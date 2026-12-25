package uz.bitik.gallery.largetext

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.components.ActionSheetPanel
import uz.bitik.design.components.BitikToast
import uz.bitik.design.components.FavouriteCover
import uz.bitik.design.components.FileFamily
import uz.bitik.design.components.NameField
import uz.bitik.design.components.RecentRow
import uz.bitik.design.components.SheetRow
import uz.bitik.design.icons.BitikIcons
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

/**
 * What a parent asks may not change what is on the screen: the answer is about a width that the component does not have. Asked of the toast,
 * whose action stands where the layout has written that its last line ends. (The other layouts write down parts of a pixel while they
 * answer, by which a line or an icon is drawn; they write them again when they are measured.) Only asked, not measured before:
 * Compose measures a thing again that is asked after it was measured, and one that asks its own children so (`IntrinsicSize`, a toast) then never ends.
 */
private fun Density.written(m: Measurable): String? {
    var writes = 0
    Snapshot.observe(writeObserver = { writes++ }) { for (width in listOf(120, 200, 328)) { m.minIntrinsicHeight(width.dp.roundToPx()); m.maxIntrinsicHeight(width.dp.roundToPx()) } }
    return if (writes > 0) "it wrote state $writes times" else null
}

/** A name that in one line at 200 % is wider than Constraints can say (262,142 px), for a parent that has no edge, and that must not take a minute to cut in a place that has one. */
private val ENDLESS_NAME = "ШЩ".repeat(5000)
private val ENDLESS: List<Sample> = listOf(
    Sample("RecentRow, 10,000 letters") { RecentRow(ENDLESS_NAME, ENDLESS_NAME, "PDF", FileFamily.Pdf, 0, {}, time = "12:48", favouriteLabel = "Tanlangan") },
    Sample("FavouriteCover, 10,000 letters") { FavouriteCover(ENDLESS_NAME, "PDF", FileFamily.Pdf, 100.dp, {}) },
    Sample("NameField, 10,000 letters") { NameField(remember { TextFieldState(ENDLESS_NAME) }, "Nomi", "Tozalaş") },
    Sample("ActionSheetPanel, 10,000 letters") { ActionSheetPanel(ENDLESS_NAME) { SheetRow(BitikIcons.X, ENDLESS_NAME, {}) } },
)

/** What is wrong with the answer of [piece] to [ask]. */
private fun Density.answer(piece: Measurable, ask: Density.(Measurable) -> String?): String? = try { ask(piece) } catch (e: Exception) { "${e.javaClass.simpleName}: ${e.message?.take(140)}" }

/** Every component with every one of [QUESTIONS], at the normal and at the largest text size: an exception here is an app that closes. */
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun NothingBreaksInOddRoom() {
    val say = Say(Lang.UZ)
    val wrong = ArrayList<String>()
    var asked = 0
    Unseen({
        check(asked >= SAMPLES.size * QUESTIONS.size * 2 + ENDLESS.size + 2) { "only $asked answers were asked for".also { System.err.println("NothingBreaksInOddRoom: $it") } }
        check(wrong.isEmpty()) { "${wrong.size} answers are wrong:\n${wrong.distinct().joinToString("\n")}".also { System.err.println("NothingBreaksInOddRoom: $it") } }
    }) {
        for (sample in SAMPLES) if (sample.name.startsWith("BitikToast")) key(sample.name, "written") { Sized(TextSize(200)) { OnScreen(360) {
            Box(Modifier.layout { piece, _ -> asked++; written(piece)?.let { wrong += "${sample.name}: $it" }; layout(0, 0) { } }) { sample.content(say) }
        } } }
        for (sample in SAMPLES) for (size in listOf(TextSize(100), TextSize(200))) for ((what, ask) in QUESTIONS) key(sample.name, size.percent, what) {
            Sized(size) { OnScreen(360) {
                Box(Modifier.layout { piece, _ ->
                    asked++
                    val answer = answer(piece, ask)
                    if (answer != null) wrong += "${sample.name} at ${size.percent} %, asked for $what: $answer"
                    layout(0, 0) { }
                }) { sample.content(say) }
            } }
        }
        for (sample in ENDLESS) key(sample.name) { Sized(TextSize(200)) { OnScreen(360) {
            Box(Modifier.layout { piece, _ -> asked++; answer(piece) { it.maxIntrinsicWidth(Constraints.Infinity); it.measure(Constraints(maxHeight = 800.dp.roundToPx())); null }?.let { wrong += "${sample.name}: $it" }; layout(0, 0) { } }) { sample.content(say) }
        } } }
    }
}
