package uz.bitik.design.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import uz.bitik.design.BitikSpace

/**
 * The lengths of a [ValueRow], the CSS's: the paddings of the row ([start], [end], [vertical] above and below), the gaps after the
 * icon, before and inside the value and before what stands at the end, and how high the row is at least with its paddings and the
 * line under it (`box-sizing:border-box`).
 */
@Immutable
internal class RowSpace(val start: Dp, val afterLead: Dp, val beforeValue: Dp, val inValue: Dp, val beforeTrail: Dp, val end: Dp, val vertical: Dp, val minHeight: Dp)

/**
 * What is in a row that says what something is and what it is set to: [lead] (the icon), [words], [value] and [trail] (an arrow or a
 * switch). All stand beside each other in the middle of the height; the words get the width that the others leave.
 *
 * With larger text the [words] may not fit into ONE line beside the value. Then [value] goes under them, where they begin, and may
 * go on to the row's padding at the end; the others stay in the middle of the words, which have the whole line then. (The web's
 * `flex-wrap` with the words' natural width as `flex-basis`, not at the normal size. It was "when the longest word does not fit": at
 * neighbouring widths that gave two forms of the same height, two lines of words with the value beside, or one line with the value under it.)
 *
 * [lead] and [trail] are one thing or none; [value] may be several things, each put in the middle by itself, or nothing: a gap before
 * something that is not there is not there either. The paddings and gaps of [space] and the [line] under the row (drawn by the caller,
 * `lineBelow`) are part of the layout, not modifiers around it: every place in the row is ONE sum of exact lengths, rounded once, as
 * a browser does it (WholePixels.kt). Things that are not text say how large they are before rounding ([exactly]). The row says how
 * high it came out before rounding ([told]) to the [PixelRows] it stands in.
 *
 * [trailAt]: for a [trail] that is a picture with parts of its own (a switch, which says its size with [exactly]). It is then made as
 * large as a browser paints it, each of its edges rounded from its exact place, and is told where it really begins ([SubPixel]).
 */
@Composable
internal fun ValueRow(
    lead: @Composable () -> Unit,
    words: @Composable () -> Unit,
    value: @Composable () -> Unit,
    trail: @Composable () -> Unit,
    space: RowSpace,
    line: Dp,
    told: ExactHeight,
    modifier: Modifier = Modifier,
    trailAt: SubPixel? = null,
) = Layout(listOf(lead, words, value, trail), modifier, remember(space, line, told, trailAt) { ValueRowLayout(space, line, told, trailAt) })

private class ValueRowLayout(private val space: RowSpace, private val line: Dp, private val told: ExactHeight, private val trailAt: SubPixel?) : MultiContentMeasurePolicy {
    /** A measured thing with its size before rounding. */
    private class Thing(val placed: Placeable, val width: Float, val height: Float)

    /** What stands at the end: measured at once, or, with [trailAt], when its place is known ([put]). */
    private inner class Trail(val scope: MeasureScope, val of: Measurable) {
        private val said = of.parentData as? ExactSize
        private var thing: Thing? = if (trailAt != null && said != null) null else with(scope) { thing(of) }
        val width: Float = with(scope) { said?.width?.toPx() } ?: thing!!.width
        val height: Float = with(scope) { said?.height?.toPx() } ?: thing!!.height
        private var x = 0
        private var y = 0

        /** Its exact place, which is rounded here. */
        fun put(left: Float, top: Float) {
            x = left.roundToInt(); y = top.roundToInt()
            if (thing != null) return
            trailAt!!.set(left, x, top, y)
            thing = Thing(of.measure(Constraints.fixed((left + width).roundToInt() - x, (top + height).roundToInt() - y)), width, height)
        }
        fun place(scope: Placeable.PlacementScope) = with(scope) { thing!!.placed.placeRelative(x, y) }
    }

    private fun Density.thing(m: Measurable, constraints: Constraints = Constraints()): Thing = m.measure(constraints).let { Thing(it, m.exactWidth(it, this), m.exactHeight(it, this)) }

    /** How wide the row is without a parent that says it ([FillsWidth]). [narrow]: as narrow as it gets, with larger text with the value under the words. */
    private fun Density.wide(things: List<List<IntrinsicMeasurable>>, narrow: Boolean, each: (IntrinsicMeasurable) -> Int): Int {
        val (leads, words, values, trails) = things
        fun one(m: IntrinsicMeasurable): Float = (m.parentData as? ExactSize)?.width?.toPx() ?: each(m).toFloat()
        val value = if (values.isEmpty()) 0f else values.sumOf { one(it).toDouble() }.toFloat() + space.inValue.toPx() * (values.size - 1)
        val middle = if (narrow && isTextLarger) max(one(words.single()), value) else one(words.single()) + if (values.isEmpty()) 0f else space.beforeValue.toPx() + value
        fun side(thing: IntrinsicMeasurable?, gap: Dp) = if (thing == null) 0f else one(thing) + gap.toPx()
        return ceil(space.start.toPx() + side(leads.singleOrNull(), space.afterLead) + middle + side(trails.singleOrNull(), space.beforeTrail) + space.end.toPx()).toInt()
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<List<IntrinsicMeasurable>>, height: Int) = wide(measurables, narrow = true) { it.minIntrinsicWidth(height) }
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<List<IntrinsicMeasurable>>, height: Int) = wide(measurables, narrow = false) { it.maxIntrinsicWidth(height) }

    override fun MeasureScope.measure(measurables: List<List<Measurable>>, constraints: Constraints): MeasureResult =
        fill(measurables, constraints.bounded { wide(measurables, narrow = false) { it.maxIntrinsicWidth(Constraints.Infinity) }.toFloat() })

    private fun MeasureScope.fill(measurables: List<List<Measurable>>, constraints: Constraints): MeasureResult {
        val (leads, words, values, trails) = measurables
        val width = constraints.maxWidth
        val lead = leads.singleOrNull()?.let { thing(it) }
        val trail = trails.singleOrNull()?.let { Trail(this, it) }
        // from the left: where the words begin
        val wordsLeft = space.start.toPx() + if (lead == null) 0f else lead.width + space.afterLead.toPx()
        // from the right: how far from the edge the thing before begins
        var back = space.end.toPx()
        val trailX = if (trail == null) 0f else width - back - trail.width
        if (trail != null) back += trail.width + space.beforeTrail.toPx()
        val wordsEnd = width - back          // without a value, or over one
        if (values.isNotEmpty() && isTextLarger) {
            val beside = values.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } + space.inValue.toPx() * (values.size - 1) + space.beforeValue.toPx()
            if (words.single().maxIntrinsicWidth(Constraints.Infinity) > wordsEnd - beside - wordsLeft) return under(lead, words.single(), values, trail, trailX, width, wordsLeft, wordsEnd, constraints)
        }

        // the value, from its last thing to its first
        val value = values.map { thing(it) }
        val valueX = IntArray(value.size)
        for (i in value.indices.reversed()) {
            val v = value[i]
            // A text's box is its letters' width rounded up: the spare part of a pixel goes to the right, or the letters stand too far left.
            val isText = values[i].parentData !is ExactSize
            valueX[i] = if (isText) ceil(width - back - v.width).toInt() else (width - back - v.width).roundToInt()
            back = (if (isText) (width - valueX[i]).toFloat() else back + v.width) + (if (i > 0) space.inValue else space.beforeValue).toPx()
        }
        val text = words.single().measure(Constraints.fixedWidth(floor(width - back - wordsLeft).toInt().coerceAtLeast(0)))
        val y = RowHeight(constraints, max(max(lead?.height ?: 0f, trail?.height ?: 0f), max(text.height.toFloat(), value.maxOfOrNull { it.height } ?: 0f)))
        trail?.put(trailX, y.middleExact(trail.height))
        return layout(width, y.height) {
            lead?.placed?.placeRelative(space.start.roundToPx(), y.middle(lead.height))
            text.placeRelative(wordsLeft.roundToInt(), y.middle(text.height.toFloat()))
            value.forEachIndexed { i, v -> v.placed.placeRelative(valueX[i], y.middle(v.height)) }
            trail?.place(this)
        }
    }

    private fun MeasureScope.under(lead: Thing?, words: Measurable, values: List<Measurable>, trail: Trail?, trailX: Float, width: Int, wordsLeft: Float, wordsEnd: Float, constraints: Constraints): MeasureResult {
        val text = words.measure(Constraints(maxWidth = floor(wordsEnd - wordsLeft).toInt().coerceAtLeast(0)))
        var x = wordsLeft
        val value = ArrayList<Pair<Thing, Int>>(values.size)
        for (m in values) {
            val v = thing(m, Constraints(maxWidth = floor(width - space.end.toPx() - x).toInt().coerceAtLeast(0)))
            value += v to x.roundToInt()
            x += v.width + space.inValue.toPx()
        }
        val first = max(max(lead?.height ?: 0f, trail?.height ?: 0f), text.height.toFloat())
        val second = value.maxOf { it.first.height }
        // as a browser does it: the two lines and the 2 dp between them (5.25 px) are added first, and each place is rounded once
        val apart = BitikSpace.gap2.toPx()
        val y = RowHeight(constraints, first + apart + second)
        val top = y.middleExact(first + apart + second)          // with the row's own part of a pixel in it: see RowMiddle
        fun inFirst(height: Float) = (top + (first - height) / 2).roundToInt()
        trail?.put(trailX, top + (first - trail.height) / 2)
        return layout(width, y.height) {
            lead?.placed?.placeRelative(space.start.roundToPx(), inFirst(lead.height))
            text.placeRelative(wordsLeft.roundToInt(), inFirst(text.height.toFloat()))
            trail?.place(this)
            for ((v, left) in value) v.placed.placeRelative(left, (top + first + apart + (second - v.height) / 2).roundToInt())
        }
    }

    /** How high the row is around [content] pixels of things, and where a thing stands in the middle of it: [RowMiddle]. */
    private inner class RowHeight(scope: Density, constraints: Constraints, content: Float) {
        private val middle = with(scope) { RowMiddle(space.minHeight.toPx(), space.vertical.toPx(), line.roundToPx(), content, constraints.minHeight, told.begins) }
        val height: Int get() = middle.height
        init { told.tell(middle.exact, middle.height) }

        fun middleExact(size: Float): Float = middle.of(size)
        fun middle(size: Float): Int = middle.of(size).roundToInt()
    }

    private fun MeasureScope.RowHeight(constraints: Constraints, content: Float) = RowHeight(this, constraints, content)
}
