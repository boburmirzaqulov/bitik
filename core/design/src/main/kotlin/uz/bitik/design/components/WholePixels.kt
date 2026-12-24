package uz.bitik.design.components

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import uz.bitik.design.BitikDimens
import uz.bitik.design.cssBorder
import kotlin.math.roundToInt

/** How high a row is at least (`min-height`). In [PixelRows] that is not rounded for each row by itself. Goes after the row's own decoration, before its paddings. */
internal fun Modifier.rowMinHeight(height: Dp): Modifier = this then RowMinHeight(height) then Modifier.defaultMinSize(minHeight = height)          // default: gives way to what PixelRows asks for

private data class RowMinHeight(val height: Dp) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@RowMinHeight
}

/**
 * Rows under each other, [gap] apart, with the browser's way of rounding. 52 dp are 136.5 pixels at density 2.625: a Column makes
 * 137 of every row and a sheet of four is 2 pixels too high, while a browser adds first and rounds each row's place, so the rows
 * are 137 and 136 in turn. Rows say their height with [rowMinHeight]; one that needs more gets it.
 */
@Composable
internal fun PixelRows(modifier: Modifier = Modifier, gap: Dp = 0.dp, rows: @Composable () -> Unit) = Layout(rows, modifier) { measurables, constraints ->
    val places = RowPlaces(gap.toPx())
    val tops = IntArray(measurables.size)
    val placed = measurables.mapIndexed { i, row ->
        val step = row.minHeight()?.toPx() ?: 0f
        tops[i] = places.top
        row.measure(constraints.copy(minHeight = places.least(step), maxHeight = Constraints.Infinity)).also { places.add(it.height, step) }
    }
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else placed.maxOfOrNull { it.width } ?: 0
    layout(width, constraints.constrainHeight(places.bottom)) { placed.forEachIndexed { i, row -> row.place(0, tops[i]) } }
}

private fun Measurable.minHeight(): Dp? = (parentData as? RowMinHeight)?.height

/** The running sum of [PixelRows], in pixels and not rounded. */
internal class RowPlaces(private val gap: Float) {
    private var exact = 0f
    private var end = 0f

    /** Where the next row begins. */
    val top: Int get() = exact.roundToInt()
    /** Where the last one ends. */
    val bottom: Int get() = end.roundToInt()

    /** How high the next row is, if it needs no more than [step]. */
    fun least(step: Float): Int = (exact + step).roundToInt() - top

    fun add(height: Int, step: Float) {
        end = if (height > least(step)) (top + height).toFloat() else exact + step
        exact = end + gap
    }
}

/**
 * [focusRing] at a whole number of pixels from the element's edge. A browser rounds the CSS's `outline-offset` down as it does the
 * ring's width: 2 dp are 5 pixels at density 2.625, not 5.25, and a ring a quarter of a pixel beside its place has two pale edges.
 */
@Composable
internal fun Modifier.webFocusRing(shape: Shape, offset: Dp = BitikDimens.focusRingOffset): Modifier {
    val density = LocalDensity.current
    return focusRing(shape, with(density) { if (offset < 0.dp) -cssBorder(-offset) else cssBorder(offset) })
}
