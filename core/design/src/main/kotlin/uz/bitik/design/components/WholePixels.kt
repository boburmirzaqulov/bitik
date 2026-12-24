package uz.bitik.design.components

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

// Lengths that a browser adds up before it rounds, and Compose one by one.

/** How high a row is at least (`min-height`). In [PixelRows] that is not rounded for each row by itself. Goes after the row's own decoration, before its paddings. */
@Composable
internal fun Modifier.rowMinHeight(height: Dp): Modifier {
    // For a row that stands alone: whole pixels, down. 52 dp are 136.5 of them, and in a row of 137 a switch comes out a pixel too low.
    val alone = with(LocalDensity.current) { floor(height.toPx()).toDp() }
    return this then RowMinHeight(height) then Modifier.defaultMinSize(minHeight = alone)          // default: gives way to what PixelRows asks for
}

private data class RowMinHeight(val height: Dp) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@RowMinHeight
}

/**
 * Rows under each other, [gap] apart, with the browser's way of rounding. 52 dp are 136.5 pixels at density 2.625: a Column gives
 * every row the same whole number and a sheet of a few rows is some pixels off, while a browser adds first and rounds each edge, so
 * the rows are 136 and 137 in turn. Rows say their height with [rowMinHeight]; one that needs more gets it.
 *
 * Which comes first depends on where the adding starts. That is the top of the first row, unless the rows hang from the bottom of
 * the screen: then [aboveBottom] says how far above it the last one ends, and the edges are counted from there.
 */
@Composable
internal fun PixelRows(modifier: Modifier = Modifier, gap: Dp = 0.dp, aboveBottom: Dp? = null, rows: @Composable () -> Unit) = Layout(rows, modifier) { measurables, constraints ->
    val upwards = aboveBottom != null
    val places = RowPlaces(gap.toPx(), aboveBottom?.toPx() ?: 0f, upwards)
    val begin = places.edge
    val tops = IntArray(measurables.size)
    val placed = arrayOfNulls<Placeable>(measurables.size)
    for (n in measurables.indices) {
        val i = if (upwards) measurables.lastIndex - n else n
        val step = measurables[i].minHeight()?.toPx() ?: 0f
        val edge = places.edge
        placed[i] = measurables[i].measure(constraints.copy(minHeight = places.least(step), maxHeight = Constraints.Infinity)).also { places.add(it.height, step) }
        tops[i] = if (upwards) places.end else edge
    }
    val top = if (upwards) places.end else begin
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else placed.maxOfOrNull { it!!.width } ?: 0
    layout(width, constraints.constrainHeight(abs(places.end - begin))) { placed.forEachIndexed { i, row -> row!!.place(0, tops[i] - top) } }
}

private fun Measurable.minHeight(): Dp? = (parentData as? RowMinHeight)?.height

/**
 * The running sum of [PixelRows]. Its places are pixels as a browser counts them, downwards: from the first row's top, or, going
 * [upwards], from the bottom of the screen, with [start] pixels free above that. So all of them are negative then, and half a pixel
 * goes down in both cases, not away from where the adding began: 1039.5 above the bottom is drawn at 1039.
 */
internal class RowPlaces(private val gap: Float, start: Float = 0f, upwards: Boolean = false) {
    private val way = if (upwards) -1 else 1
    private var exact = way * start
    private var exactEnd = exact

    /** Where the next row begins: its top, or going upwards its lower edge. */
    val edge: Int get() = exact.roundToInt()
    /** Where the last one ends. */
    val end: Int get() = exactEnd.roundToInt()

    /** How high the next row is, if it needs no more than [step]. */
    fun least(step: Float): Int = abs((exact + way * step).roundToInt() - edge)

    fun add(height: Int, step: Float) {
        exactEnd = if (height > least(step)) (edge + way * height).toFloat() else exact + way * step
        exact = exactEnd + way * gap
    }
}

/** `border-bottom`: inside the element, over its background, pressed or not. Room for it is the caller's (`padding`). */
internal fun Modifier.lineBelow(width: Dp, color: Color): Modifier = if (width == 0.dp) this else drawBehind {
    val h = width.roundToPx().toFloat()
    drawRect(color, Offset(0f, size.height - h), Size(size.width, h))
}
