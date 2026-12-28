package uz.bitik.design.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.cssBorder

/** One line of [FactsDialog]: "Hajmi", "2,4 KB". Never where the file lies: no path and no address of another app. */
@Immutable
data class Fact(val name: String, val value: String)

/**
 * What is known about the open file, `showFileInfo()`: [facts] in the order they are given, and one button, which has the focus for the keys.
 * [onClose]: the button, Back, a tap beside the dialog. None of them closes it.
 */
@Composable
fun FactsDialog(title: String, facts: List<Fact>, close: String, onClose: () -> Unit) {
    TitledDialog(title, onClose) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        FactsDialogContent(facts, close, onClose, Modifier.focusRequester(focus))
    }
}

/** What stands in [FactsDialog] under the title; for a [DialogPanel]. [button] goes to the button. */
@Composable
fun FactsDialogContent(facts: List<Fact>, close: String, onClose: () -> Unit, button: Modifier = Modifier) {
    val told = remember { ExactHeight() }
    val names = facts.maxOfOrNull { exactWidth(it.name, BitikType.facts) } ?: 0f
    val dialog = LocalExactWidth.current
    val room = remember { ExactRoom() }
    Layout(
        {
            for (fact in facts) {
                WrappingText(fact.name, BitikType.facts, color = BitikTheme.colors.muted)
                WrappingText(fact.value, BitikType.factsValue, room = room)
            }
        },
        Modifier.inPixelRows(told),
        remember(names, told, dialog, room) { FactsLayout(names, told, dialog, room) },
    )
    LoneButton(close, onClose, button)
}

/** `@container (max-width:16.99em)`, for larger text only: a value stands under its name when the dialog has room for fewer letters than that. */
private const val FACTS_BESIDE_EM = 16.99f

/** Whether a value stands under its name, in a dialog that has [room] pixels between its paddings. */
internal fun Density.factsUnder(room: Float): Boolean = isTextLarger && room <= FACTS_BESIDE_EM * BitikType.facts.fontSize.toPx()

/** `dl.vd-facts{display:grid;grid-template-columns:auto minmax(0,1fr);gap:9px 16px}`: the names as wide as the widest, [names] pixels; the values have the rest. */
private class FactsLayout(private val names: Float, private val told: ExactHeight, private val dialog: ExactRoom?, private val value: ExactRoom) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float =
        (things.filterIndexed { i, _ -> i % 2 == 0 }.maxOfOrNull(each) ?: 0) + BitikSpace.gap16.toPx() + (things.filterIndexed { i, _ -> i % 2 == 1 }.maxOfOrNull(each) ?: 0)

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val room = dialog.or(constraints.maxWidth)
        val under = factsUnder(room)
        val aside = if (under) 0f else min(names, room) + BitikSpace.gap16.toPx()
        value.px = (room - aside).coerceAtLeast(1f)
        val forName = Constraints(maxWidth = if (under) constraints.maxWidth else ceil(names).toInt().coerceIn(1, max(1, constraints.maxWidth)))
        val forValue = Constraints(maxWidth = floor(value.px + .01f).toInt().coerceAtLeast(1))
        val between = BitikSpace.gap9.toPx()
        val placed = arrayOfNulls<Placeable>(measurables.size)
        val tops = IntArray(measurables.size)
        var top = told.begins
        for (i in measurables.indices step 2) {
            val name = measurables[i].measure(forName)
            val text = measurables[i + 1].measure(forValue)
            placed[i] = name
            placed[i + 1] = text
            tops[i] = top.roundToInt()
            if (under) top += name.height + FACTS_UNDER.toPx()
            tops[i + 1] = top.roundToInt()
            top += (if (under) text.height else max(name.height, text.height)) + between
        }
        val exact = if (measurables.isEmpty()) 0f else top - between - told.begins
        val height = exact.roundToInt()
        told.tell(exact, height)
        return layout(constraints.maxWidth, height) { placed.forEachIndexed { i, it -> it!!.placeRelative(if (i % 2 == 0) 0 else aside.roundToInt(), tops[i]) } }
    }
}

/** The grid's 9 px less the `margin-top:-7px` of a value under its name. */
private val FACTS_UNDER = 2.dp

/** `.vd-acts` with one button that is not the filled one: 88 by 44 dp at least, as high as its own words with larger text, at the right edge. */
@Composable
internal fun LoneButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val told = remember { ExactHeight() }
    Layout({ SecondaryButton(text, onClick, modifier) }, Modifier.inPixelRows(told), remember(told) { LoneButtonLayout(told) })
}

private class LoneButtonLayout(private val told: ExactHeight) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = things.sumOf(each).toFloat()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val button = measurables.single()
        val inside = keptHigh(BitikDimens.buttonPaddingV, BitikType.button) + cssBorder(BitikDimens.hairline)
        val wide = max(button.maxIntrinsicWidth(Constraints.Infinity), dialogButtonMinWidth()).coerceAtMost(constraints.maxWidth)
        val lines = button.minIntrinsicHeight(wide) - 2 * inside.roundToPx()
        val exact = max(BitikDimens.Dialog.buttonMinHeight.toPx(), lines + 2 * inside.toPx())
        val height = exact.roundToInt()
        told.tell(exact, height)
        val placed = button.measure(Constraints.fixed(wide, height))
        return layout(constraints.maxWidth, height) { placed.placeRelative(constraints.maxWidth - wide, 0) }
    }
}
