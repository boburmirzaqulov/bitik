package uz.bitik.design.components

import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace

// The two ways the favourites stand on the home page: a strip that scrolls sideways, and rows of all of them. Both are the content of
// one HomeRow without a gutter: the strip scrolls to the edges of the screen, and a focus ring reaches into the gutter.

/**
 * Favourites beside each other, the next one always peeking in (`.shelf`). It comes to rest with a cover at the gutter, like the web's
 * `scroll-snap-type:x mandatory`.
 *
 * @param width [shelfCoverWidth]
 * @param tallest which of the [count] covers is as high as the strip has to be: the first one whose file is gone, which has a line more
 *   than the others; -1 when all are alike. The strip is lazy, and would grow when that one came into sight
 * @param open of a cover that goes away, how much of its width and its colour is left: 1, then less until 0. Null: it stays
 * @param cover gets its modifier from here
 */
@Composable
fun CoverStrip(
    count: Int, key: (Int) -> Any, width: Dp, tallest: Int, modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(),
    open: (Int) -> (() -> Float)? = { null }, cover: @Composable (index: Int, modifier: Modifier) -> Unit,
) {
    val told = remember { ExactHeight() }
    val gutter = with(LocalDensity.current) { BitikDimens.gutter.roundToPx().toDp() }
    val begins = remember { SubPixel() }
    Layout(
        content = {
            LazyRow(
                Modifier.semantics { collectionInfo = CollectionInfo(1, count) }, state, PaddingValues(horizontal = gutter),
                flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
            ) { items(count, key) { i -> InStrip(i, i == count - 1, width, begins, open(i)) { cover(i, it) } } }
            // Measured and never placed: it is not drawn, not found by a finger or a screen reader, and only says how high it is.
            if (count > 0) cover(if (tallest in 0 until count) tallest else 0, Modifier.focusProperties { canFocus = false }.clearAndSetSemantics { })
        },
        modifier = modifier.inPixelRows(told),
    ) { things, constraints ->
        val model = things.getOrNull(1)
        val padding = BitikDimens.Home.shelfPaddingV.toPx()
        val high = model?.let { it.exact(it.measure(Constraints())) } ?: 0f
        val top = (told.begins + padding).roundToInt()
        begins.set(0f, 0, told.begins + padding, top)
        val covers = things[0].measure(Constraints(minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth, minHeight = high.roundToInt(), maxHeight = Constraints.Infinity))
        val exact = high + 2 * padding
        told.tell(exact, exact.roundToInt())
        layout(constraints.maxWidth, exact.roundToInt()) { covers.place(0, top) }
    }
}

/**
 * A cover with the gap after it. 14 dp are 36.75 px at 2.625 px per dp and a cover 226.5: rounded one by one the fourth would begin 2 px
 * further right than on the web. So each is as wide as from its own exact beginning to that of the next.
 */
@Composable
private fun InStrip(index: Int, last: Boolean, width: Dp, begins: SubPixel, open: (() -> Float)?, cover: @Composable (Modifier) -> Unit) = Layout({ cover(Modifier) }, if (open == null) Modifier else Modifier.clipToBounds()) { (it), _ ->
    val gutter = BitikDimens.gutter.toPx()
    val step = (width + BitikSpace.gap14).toPx()
    val from = (gutter + index * step).roundToInt()
    val to = (gutter + index * step + if (last) width.toPx() else step).roundToInt()
    it.told?.putAt(begins.y, 0)
    it.told?.putAside(gutter + index * step, from)
    val placed = it.measure(coverPixels(gutter + index * step, width.toPx()))
    layout(((to - from) * (open?.invoke() ?: 1f)).roundToInt(), placed.height) { placed.place(0, 0) }
}

/** A cover that begins at [left], painted as a browser does it: from its rounded left edge to its rounded right edge. */
private fun coverPixels(left: Float, width: Float) = Constraints.fixedWidth((left + width).roundToInt() - left.roundToInt())

/**
 * One row of "Hammasi" (`.shelf.all`): as many covers as [allCoversColumns] says, of [allCoversWidth], fewer in the last row. The rows are
 * 12 dp apart: 6 dp of padding are over the first and under the last ([HomeRow]'s `above` and `below`, with [CoverRowsPadding] and [CoverRowsGap]).
 */
@Composable
fun CoverRow(width: Dp, modifier: Modifier = Modifier, covers: @Composable () -> Unit) {
    val told = remember { ExactHeight() }
    Layout(covers, modifier.inPixelRows(told)) { things, constraints ->
        var high = 0f
        fun left(i: Int) = BitikDimens.gutter.toPx() + i * (width + BitikSpace.gap14).toPx()
        val placed = things.mapIndexed { i, it ->
            it.told?.putAt(told.begins, 0)
            it.told?.putAside(left(i), left(i).roundToInt())
            val one = it.measure(coverPixels(left(i), width.toPx()))
            high = max(high, it.exact(one))
            one
        }
        told.tell(high, high.roundToInt())
        layout(constraints.maxWidth, high.roundToInt()) {
            placed.forEachIndexed { i, one -> one.place(left(i).roundToInt(), 0) }
        }
    }
}

/** `.shelf{padding:6px 16px}`: over the first row of covers and under the last one. */
val CoverRowsPadding: Dp = BitikDimens.Home.shelfPaddingV
/** `.shelf.all{row-gap:12px}` */
val CoverRowsGap: Dp = 12.dp
