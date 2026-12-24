package uz.bitik.design.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import uz.bitik.design.BitikSpace

/**
 * What is in a row that says what something is and what it is set to: [lead] (the icon), [words], [value] and [trail] (an arrow).
 * All stand beside each other in the middle of the height; the words get the width that the others leave.
 *
 * With larger text there may be no room for even the longest word of [words]. Then [value] goes under them, where they begin, and may
 * go on to the end of the row; the others stay in the middle of the words. (`flex-wrap`, but not at the normal size.)
 *
 * [value] may be several things, each put in the middle by itself, or nothing: then there is no [gap] either. [gap] is between words
 * and value; [lead] and [trail] bring their own. [end] stays free after a value in a line of its own.
 */
@Composable
internal fun ValueRow(
    lead: @Composable () -> Unit,
    words: @Composable () -> Unit,
    value: @Composable () -> Unit,
    trail: @Composable () -> Unit,
    gap: Dp,
    end: Dp,
    modifier: Modifier = Modifier,
) = Layout(listOf(lead, words, value, trail), modifier, remember(gap, end) { ValueRowLayout(gap, end) })

private class ValueRowLayout(private val gap: Dp, private val end: Dp) : MultiContentMeasurePolicy {
    override fun MeasureScope.measure(measurables: List<List<Measurable>>, constraints: Constraints): MeasureResult {
        val (leads, words, values, trails) = measurables
        val width = constraints.maxWidth
        val free = Constraints(maxWidth = width)
        val lead = leads.map { it.measure(free) }
        val trail = trails.map { it.measure(free) }
        val start = lead.sumOf { it.width }
        val beside = width - start - trail.sumOf { it.width }
        val between = if (values.isEmpty()) 0 else gap.roundToPx()
        val room = beside - between - values.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) }
        if (values.isNotEmpty() && isTextLarger && words.single().minIntrinsicWidth(Constraints.Infinity) > room)
            return under(lead, words.single().measure(Constraints(maxWidth = beside.coerceAtLeast(0))), values, trail, width, start, constraints)

        val value = values.map { it.measure(free) }
        val text = words.single().measure(Constraints.fixedWidth(room.coerceAtLeast(0)))
        val height = constraints.constrainHeight((lead + text + value + trail).maxOf { it.height })
        return layout(width, height) {
            var x = 0
            fun put(p: Placeable) { p.placeRelative(x, middle(p, height)); x += p.width }
            lead.forEach(::put); put(text); x += between; value.forEach(::put); trail.forEach(::put)
        }
    }

    private fun MeasureScope.under(lead: List<Placeable>, words: Placeable, values: List<Measurable>, trail: List<Placeable>, width: Int, start: Int, constraints: Constraints): MeasureResult {
        var left = width - start - end.roundToPx()
        val value = values.map { m -> m.measure(Constraints(maxWidth = left.coerceAtLeast(0))).also { left -= it.width } }
        val first = (lead + words + trail).maxOf { it.height }
        val second = value.maxOf { it.height }
        val apart = BitikSpace.gap2.roundToPx()
        val height = constraints.constrainHeight(first + apart + second)
        val top = (height - first - apart - second) / 2
        return layout(width, height) {
            var x = 0
            for (p in lead + words) { p.placeRelative(x, top + middle(p, first)); x += p.width }
            x = width
            for (p in trail.asReversed()) { x -= p.width; p.placeRelative(x, top + middle(p, first)) }
            x = start
            for (p in value) { p.placeRelative(x, top + first + apart + middle(p, second)); x += p.width }
        }
    }

    private fun middle(p: Placeable, height: Int) = Alignment.CenterVertically.align(p.height, height)
}
