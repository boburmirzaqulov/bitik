package uz.bitik.design.components

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

// Lengths that a browser adds up before it rounds, and Compose one by one.
//
// The rule of every layout in this package that stands for a row, a bar or a sheet of the web: a place is the sum of the exact
// lengths before it (dp turned into pixels with their fractions), rounded ONCE; never a sum of rounded lengths. A padding of 6 dp is
// 15.75 px at 2.625 px per dp and 19.5 px at 3.25: `Modifier.padding`, `spacedBy` and `size` round each of them, and what is exact at
// one density is a pixel or two off at another. Half a pixel is rounded upwards, as a browser rounds it on the screen, whatever the sum
// is made of: two paddings of 15.75 px, two lines of text and a border of 2 px are 144.5, and are painted as 145.
//
// A browser counts in 64ths of a DEVICE pixel (it lays out in the phone's pixels, not in CSS pixels) and cuts what is finer off each
// length: that matters for a line of text, whose height is seldom a whole number of 64ths and is taken several times ([exactLine]).
// Lengths in dp are whole 64ths at the densities phones have. Where a thing hangs from the right or the lower edge of the screen, a
// half goes by the screen's own size, whose last pixel is a whole one ([fromWholeEnd]).
//
// Three things carry the fractions between layouts:
//  - [exactly]: how large a thing is before rounding (an icon of 20 dp is 52.5 px and is measured as 53);
//  - [ExactHeight]: how high a row came out before rounding, for the [PixelRows] it stands in, and from those where it really begins;
//  - [SubPixel]: by how much of a pixel a picture's exact place lies behind the whole pixel it was put on.

/** How high a row is at least (`min-height`). In [PixelRows] that is not rounded for each row by itself. Goes after the row's own decoration. [told]: see [ExactHeight]. */
@Composable
internal fun Modifier.rowMinHeight(height: Dp, told: ExactHeight? = null): Modifier {
    // For a row that stands alone: on a whole pixel, where a browser paints 136.5 px (52 dp) as 137.
    val alone = with(LocalDensity.current) { height.roundToPx().toDp() }
    return this then RowSays(height, told) then Modifier.defaultMinSize(minHeight = alone)          // default: gives way to what PixelRows asks for
}

/** For a thing in [PixelRows] that has no least height: [told] is its height before rounding, [below] the room after it in place of the rows' gap. */
internal fun Modifier.inPixelRows(told: ExactHeight? = null, below: Dp = Dp.Unspecified): Modifier = this then RowSays(Dp.Unspecified, told, below)

/** What a row tells the [PixelRows] around it. The one nearest to the row counts for each of the three, so two of these can be on one row. */
private data class RowSays(val least: Dp, val told: ExactHeight?, val below: Dp = Dp.Unspecified) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any {
        val inner = parentData as? RowSays ?: return this@RowSays
        return RowSays(if (inner.least != Dp.Unspecified) inner.least else least, inner.told ?: told, if (inner.below != Dp.Unspecified) inner.below else below)
    }
}

/** For the layouts that add rows but are no [PixelRows]: the [ExactHeight] of this one, if it says one, and how high it was before rounding, [placed] as it was measured. */
internal val IntrinsicMeasurable.told: ExactHeight? get() = (parentData as? RowSays)?.told
internal fun IntrinsicMeasurable.exact(placed: Placeable): Float = placed.height + (told?.spare ?: 0f)

/**
 * What a row and the [PixelRows] it stands in tell each other about the parts of a pixel, which their sizes and places cannot hold.
 * (A measured child can tell its parent nothing but its size, and a parent its child nothing but constraints in whole pixels; this
 * goes beside them, as parent data: [rowMinHeight], [inPixelRows].)
 *
 * The row's own layout says how high it is before it is rounded ([tell]), and the rows add with that: three rows of 304.87 px end at
 * 915, not at 3 × 305 and what the rounding of each one adds up to, which at other sizes is a pixel or two.
 *
 * The rows say where the row really begins ([begins]), before they measure it: a row whose sum is 599.5 px is put on pixel 600, and
 * what stands 56.875 px under its top is painted at 656, not at 657. A row that stands alone begins on its pixel.
 */
@Stable
internal class ExactHeight {
    /**
     * What the exact height has more than the whole pixels the thing was measured with. Read by the parent's layout. It has no limit: each line
     * of a text adds up to half a pixel, and three of 87.53 px that are 88 here have 1.41 less. (Cut down to one, that put the buttons under the
     * hint of a dialog a pixel lower.)
     */
    var spare: Float by mutableFloatStateOf(0f)
        private set
    /** Where the row begins, from the pixel it was put on: between -0.5 and 0.5. Read by the row's layout. */
    var begins: Float by mutableFloatStateOf(0f)
        private set

    /** The same from left to right, for the covers of the shelf: the only things that begin on a part of a pixel there too. */
    var aside: Float by mutableFloatStateOf(0f)
        private set

    /** For the panel of a dialog, whose place follows from its height: the room in whose middle it will stand. Its parent says it before it measures the panel. */
    var room: Int? = null
    /** How many pixels a thing [exact] pixels high is painted: from its rounded upper edge to its rounded lower one, if it knows them. */
    fun painted(exact: Float): Int = room?.let { val top = (it - exact) / 2; (top + exact).roundToInt() - top.roundToInt() } ?: (begins + exact).roundToInt()

    fun tell(exact: Float, measured: Int) { spare = exact - measured }
    fun putAt(exact: Float, pixel: Int) { begins = (exact - pixel).coerceIn(-.5f, .5f) }
    fun putAside(exact: Float, pixel: Int) { aside = (exact - pixel).coerceIn(-.5f, .5f) }
}

/**
 * How large a thing is before rounding, for the layouts of this package that add before they round ([ValueRow], the viewer's bar):
 * an icon of 20 dp is 52.5 px wide at 2.625 px per dp, is measured as 53, and what stands after it begins 52.5 px further on.
 */
internal fun Modifier.exactly(width: Dp, height: Dp = width): Modifier = this then ExactSize(width, height)

internal data class ExactSize(val width: Dp, val height: Dp) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@ExactSize
}

/** The width of [placed] in pixels with its fraction, if [this] said it ([exactly]); else its measured width. */
internal fun Measurable.exactWidth(placed: Placeable, density: Density): Float = (parentData as? ExactSize)?.let { with(density) { it.width.toPx() } } ?: placed.width.toFloat()
internal fun Measurable.exactHeight(placed: Placeable, density: Density): Float = (parentData as? ExactSize)?.let { with(density) { it.height.toPx() } } ?: placed.height.toFloat()

/**
 * A layout that fills the width it is given, as a block does on the web. A parent can also give it none: one that scrolls sideways, or one
 * that asks how wide it would like to be or how narrow it can get (`IntrinsicSize`). There is no edge then to count back from, and
 * a width of "infinite" cannot be answered: a dropdown or a table around such a row ended the app. So it says of itself how [wide] its
 * things are beside each other, and has that width then: what it would like, everything in one line; at least, each as narrow as it gets.
 */
internal abstract class FillsWidth : MeasurePolicy {
    /** The width of all of it, when each of its [things] is as wide as [each] says. */
    abstract fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float

    /** The layout itself: [Constraints.maxWidth] is a number here. */
    abstract fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult

    final override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult =
        fill(measurables, constraints.bounded { wide(measurables) { it.maxIntrinsicWidth(Constraints.Infinity) } })

    final override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = ceil(wide(measurables) { it.minIntrinsicWidth(height) }).toInt()
    final override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int = ceil(wide(measurables) { it.maxIntrinsicWidth(height) }).toInt()
}

/**
 * These constraints, or, where they have no greatest width, the same with [natural] for it, as far as Constraints can hold it: they have
 * 31 bits for both sides together, 262,142 px at most, and a name of 10,000 letters in one line is longer. An exception there was an app that closes.
 */
internal inline fun Constraints.bounded(natural: () -> Float): Constraints =
    if (hasBoundedWidth) this else Constraints.fitPrioritizingWidth(minWidth, max(minWidth, ceil(natural()).toInt().coerceAtMost(Constraints.Infinity - 1)), minHeight, maxHeight)

/**
 * By how much of a pixel the exact place of a picture lies behind (positive) or before the whole pixel that its layout put it on:
 * [x] and [y], each between -0.5 and 0.5. A browser rounds every edge of a thing by itself, from its exact place: a switch that begins
 * at 50.5 px is painted from 51, and its knob, 6.5 px further down, from 57, six pixels under the switch's edge and not seven. The
 * layout that places the picture writes this, the picture reads it when it places its parts.
 */
@Stable
internal class SubPixel {
    var x: Float by mutableFloatStateOf(0f)
        private set
    var y: Float by mutableFloatStateOf(0f)
        private set

    /** The picture was put on the pixel ([placedX], [placedY]), and belongs at ([exactX], [exactY]). */
    fun set(exactX: Float, placedX: Int, exactY: Float, placedY: Int) { x = exactX - placedX; y = exactY - placedY }
}

/**
 * The height of a row and the middle of it, as a browser has them. The row is [least] pixels high with its [padding] above and below
 * and the [border] under it (`min-height` with `box-sizing:border-box`), more when its [content] needs more; all before rounding.
 * [given] is what its parent asks of it at least: [PixelRows], which rounds the row's two ends, or [rowMinHeight] for one that stands alone.
 *
 * A row that needs no more than its least height has the height it is given; one that needs more has its own, rounded. Where a caller
 * made the row higher than both (`heightIn`), which is more than the rounding of its ends can, that is its height, before rounding too:
 * the rows after it would begin where it had ended without that, and its things stand in the middle of what is seen.
 *
 * Where a thing stands in it, [of], is counted in the row as it is before rounding, and from where the row really [begins]
 * ([ExactHeight.begins]: what [PixelRows] say, nothing for a row alone), not from the whole pixel it was put on. In a browser's menu
 * the rows of 136.5 px are 137 and 136 px in turn: a switch that stands 30.5 px under the top of such a row is painted 31 px under
 * the first (which begins on its pixel) and 30 px under the second (which begins half a pixel before its own).
 */
internal class RowMiddle(least: Float, private val padding: Float, private val border: Int, content: Float, given: Int, private val begins: Float = 0f) {
    private val own = max(least, content + 2 * padding + border)
    private val grown = own > least + .01f
    /** The height before rounding. */
    val exact: Float = if (given >= own + 1) given.toFloat() else own
    val height: Int = if (grown) max(own.roundToInt(), given) else if (given == 0) own.roundToInt() else given

    /** The top of a thing [size] pixels high in the middle of the row, from the row's whole pixel, before rounding. */
    fun of(size: Float): Float = begins + padding + (exact - 2 * padding - border - size) / 2
}

/**
 * Rows under each other, [gap] apart, with the browser's way of rounding. 52 dp are 136.5 pixels at density 2.625: a Column gives
 * every row the same whole number and a sheet of a few rows is some pixels off, while a browser adds first and rounds each edge, so
 * the rows are 136 and 137 in turn. Rows say their least height with [rowMinHeight]; one that needs more gets it, and is added with
 * its exact height if it says that too ([ExactHeight]), else with the whole pixels it was measured with.
 *
 * [top] and [bottom] are the paddings before the first row and after the last one, added like the rest (`Modifier.padding` would
 * round them by themselves). A row with [inPixelRows] may have another room after it than [gap].
 *
 * Which comes first depends on where the adding starts. That is the top of the first row, unless the rows hang from the bottom of
 * the screen: then [aboveBottom] says how far above it the last one ends, and the edges are counted from there.
 */
@Composable
internal fun PixelRows(modifier: Modifier = Modifier, gap: Dp = 0.dp, aboveBottom: Dp? = null, top: Dp = 0.dp, bottom: Dp = 0.dp, told: ExactHeight? = null, rows: @Composable () -> Unit) =
    Layout(rows, modifier, remember(gap, aboveBottom, top, bottom, told) { PixelRowsLayout(gap, aboveBottom, top, bottom, told) })

private class PixelRowsLayout(private val gap: Dp, private val aboveBottom: Dp?, private val top: Dp, private val bottom: Dp, private val told: ExactHeight?) : FillsWidth() {
    init { require(aboveBottom == null || (top == 0.dp && bottom == 0.dp)) { "rows that hang from the bottom of the screen have no paddings of their own" } }

    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = (things.maxOfOrNull(each) ?: 0).toFloat()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val upwards = aboveBottom != null
        // rows in rows (a card on a page) begin where those around them say, which may be a part of a pixel behind this layout's own
        val from = if (upwards) 0f else told?.begins ?: 0f
        val places = RowPlaces(gap.toPx(), if (aboveBottom != null) aboveBottom.toPx() else from + top.toPx(), upwards)
        val begin = if (upwards) places.edge else 0
        val tops = IntArray(measurables.size)
        val placed = arrayOfNulls<Placeable>(measurables.size)
        for (n in measurables.indices) {
            val i = if (upwards) measurables.lastIndex - n else n
            val says = measurables[i].parentData as? RowSays
            val step = says?.least?.takeIf { it != Dp.Unspecified }?.toPx() ?: 0f
            val edge = places.edge
            // where the row really begins: going upwards that is its height above the edge, which is known for one that needs no more than its step
            says?.told?.putAt(if (upwards) places.exact - step else places.exact, if (upwards) edge - places.least(step) else edge)
            val row = measurables[i].measure(constraints.copy(minHeight = places.least(step), maxHeight = Constraints.Infinity))
            placed[i] = row
            places.add(row.height, step, says?.told?.let { row.height + it.spare }, says?.below?.takeIf { it != Dp.Unspecified }?.toPx())
            tops[i] = if (upwards) places.end else edge
        }
        val topEdge = if (upwards) places.end else 0
        val exact = if (upwards) abs(places.exactEnd - begin) else places.exactEnd + bottom.toPx() - from
        val height = if (upwards) abs(places.end - begin) else told?.painted(exact) ?: exact.roundToInt()
        told?.tell(exact, height)
        return layout(constraints.maxWidth, constraints.constrainHeight(height)) { placed.forEachIndexed { i, row -> row!!.place(0, tops[i] - topEdge) } }
    }
}

/**
 * The running sum of [PixelRows]. Its places are pixels as a browser counts them, downwards: from the first row's top, or, going
 * [upwards], from the bottom of the screen, with [start] pixels free above that. So all of them are negative then, and half a pixel
 * goes down in both cases, not away from where the adding began: 1039.5 above the bottom is drawn at 1039.
 */
internal class RowPlaces(private val gap: Float, start: Float = 0f, upwards: Boolean = false) {
    private val way = if (upwards) -1 else 1
    /** Where the next row begins, before rounding. */
    var exact = way * start
        private set
    /** Where the last row ends, before rounding. */
    var exactEnd = exact
        private set

    /** Where the next row begins: its top, or going upwards its lower edge. */
    val edge: Int get() = exact.roundToInt()
    /** Where the last one ends. */
    val end: Int get() = exactEnd.roundToInt()

    /** How high the next row is, if it needs no more than [step]. */
    fun least(step: Float): Int = abs((exact + way * step).roundToInt() - edge)

    /**
     * A row of [height] pixels was put at [edge]. It counts with [exactHeight] if it said how high it is before rounding; else with
     * its [step] if it needed no more, and with its whole pixels if it did. The next one begins where that sum is rounded to, which can
     * be the last pixel of this one: a browser lets two boxes share a pixel in the same way. [after]: the room behind it, the gap if null.
     */
    fun add(height: Int, step: Float, exactHeight: Float? = null, after: Float? = null) {
        exactEnd = exact + way * (exactHeight ?: if (height > least(step)) height.toFloat() else step)
        exact = exactEnd + way * (after ?: gap)
    }
}

/**
 * A [length] in pixels that is counted back from a whole pixel (the bottom of the screen, from which a toast or a sheet hangs): the
 * edge at its other end is the one that is rounded, and a browser rounds a half upwards on the screen, which makes this length the
 * smaller whole number. 52.5 px above a whole pixel are 52, where a length counted from its beginning would be 53.
 */
internal fun fromWholeEnd(length: Float): Int = ceil(length - .5f).toInt()

/**
 * The background of a round box with a border of [border] around it. `background(color, shape)` reaches as far out as the border does,
 * and on a curved edge both are smoothed over the same pixels: where half of a pixel is fill, the border over it covers half of that
 * again, and a quarter of the fill is left to see outside the border. That is a light fringe around a round button, which a browser
 * does not draw (`.fab-new` at 3.25 px per dp: 220 beside a border of 210 on a shadow of 206; the comparison saw a border of 2.6 px
 * for the web's 3.4). So the fill ends in the middle of the border, where nothing of its edge can be seen.
 */
internal fun Modifier.backgroundInBorder(color: Color, border: Dp, shape: Shape): Modifier = drawBehind {
    val inset = border.toPx() / 2
    val outline = shape.createOutline(Size(size.width - 2 * inset, size.height - 2 * inset), layoutDirection, this)
    translate(inset, inset) { drawOutline(outline, color) }
}

/** `border-bottom`: inside the element, over its background, pressed or not. Room for it is the caller's (`padding`). */
internal fun Modifier.lineBelow(width: Dp, color: Color): Modifier = if (width == 0.dp) this else drawBehind {
    val h = width.roundToPx().toFloat()
    drawRect(color, Offset(0f, size.height - h), Size(size.width, h))
}

/** `border-top`, the same at the upper edge. */
internal fun Modifier.lineAbove(width: Dp, color: Color): Modifier = if (width == 0.dp) this else drawBehind { drawRect(color, Offset.Zero, Size(size.width, width.roundToPx().toFloat())) }
