package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikTheme
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons

// The home page's own parts besides its files: the pane, its header, and rows in a list that is lazy. The covers are in Shelf.kt, the
// first run in FirstRun.kt.

/**
 * What the rows of the home page's list know of each other. The list is lazy, and a lazy list puts every item on a whole pixel, one after
 * the other; a browser adds all of them with their fractions, so a hundred rows of 157.5 px would end 50 px too low. So each [HomeRow]
 * says here how high it was before rounding, begins where the sum of those before it is, and is as high as from there to its own end,
 * both rounded: at most one pixel more or less than its neighbour, as in a browser.
 *
 * The heights are known by the rows' keys. A row above that has never been measured (the list was opened in its middle) is not known: the
 * first one after it begins on its whole pixel.
 */
@Stable
class HomeRows {
    /** Where the first row begins, from the whole pixel where the list does: the part of a pixel that the header left, and the list's upper padding. */
    internal var begins: Float by mutableFloatStateOf(0f)
    private var keys: List<Any> = emptyList()
    private val heights = HashMap<Any, Float>()

    /** The rows that are shown now, in their order; before the list is laid out. */
    fun show(keys: List<Any>) {
        if (this.keys == keys) return
        this.keys = keys
        heights.keys.retainAll(keys.toHashSet())
    }

    internal fun top(index: Int): Float {
        var sum = begins
        for (i in 0 until index) sum = heights[keys.getOrNull(i) ?: return 0f]?.let { sum + it } ?: 0f
        return sum
    }

    internal fun tell(index: Int, exact: Float) { keys.getOrNull(index)?.let { heights[it] = exact } }
}

/** The part of a card that a row is: the first one has the card's upper corners, the last one the lower. */
@Immutable
data class CardPart(val first: Boolean, val last: Boolean) {
    /** `.rlist{border-radius:14px}` */
    internal val shape: Shape get() = when {
        first && last -> BitikTheme.shapes.list
        first -> CardTop
        last -> CardBottom
        else -> RectangleShape
    }
    /** For the row itself, whose pressed look must not leave the card. */
    val clip: Modifier get() = if (first || last) Modifier.clip(shape) else Modifier
}

/** The corner of `BitikShapes.list`, which does not tell its number. */
private val CardCorner = 14.dp
private val CardTop = RoundedCornerShape(topStart = CardCorner, topEnd = CardCorner)
private val CardBottom = RoundedCornerShape(bottomStart = CardCorner, bottomEnd = CardCorner)

/**
 * One item of the home page's lazy list, put where a browser has it ([HomeRows]): a caption, one file, the strip of covers. No wider than
 * 720 dp, in the middle of a wide screen (`@media (min-width:700px) .h-main>*`), less the [gutter] on both sides.
 *
 * A day's files are one card on the web. Here each is an item of its own, so that forty of them are not laid out for the eight that are
 * seen, and brings its [part] of the card with it; give the row [CardPart.clip].
 *
 * @param index its place among the rows given to [HomeRows.show]
 * @param above room over it that belongs to it (`margin-top`), [below] under it
 * @param open how much of its height is left while it goes away: 1, then less until 0. Read while measuring
 */
@Composable
fun HomeRow(rows: HomeRows, index: Int, modifier: Modifier = Modifier, gutter: Dp = BitikDimens.gutter, part: CardPart? = null, above: Dp = 0.dp, below: Dp = 0.dp, open: (() -> Float)? = null, content: @Composable () -> Unit) {
    Layout(
        content = {
            content()
            if (part != null) Spacer(Modifier.background(BitikTheme.colors.chrome, part.shape))
        },
        modifier = if (open == null) modifier else modifier.clipToBounds(),
    ) { things, constraints ->
        val wide = min(constraints.maxWidth.toFloat(), BitikDimens.contentMaxWidth.toPx())
        val left = (constraints.maxWidth - wide) / 2
        val x = (left + gutter.toPx()).roundToInt()
        val width = ((left + wide - gutter.toPx()).roundToInt() - x).coerceAtLeast(0)
        val begins = rows.top(index)
        val from = if (index == 0) 0 else begins.roundToInt()          // the first item begins where the list does, and has the room above it
        val top = begins + above.toPx()
        things[0].told?.putAt(top, top.roundToInt())
        val thing = things[0].measure(Constraints(minWidth = width, maxWidth = width))
        val exact = things[0].exact(thing)
        val all = above.toPx() + (exact + below.toPx())
        val shown = all * (open?.invoke() ?: 1f)
        rows.tell(index, shown)
        val end = (begins + shown).roundToInt()
        val card = things.getOrNull(1)?.measure(Constraints.fixed(width, ((top + exact).roundToInt() - top.roundToInt()).coerceAtLeast(0)))
        layout(constraints.maxWidth, (end - from).coerceAtLeast(0)) {
            card?.place(x, top.roundToInt() - from)
            thing.place(x, top.roundToInt() - from)
        }
    }
}

/**
 * The home page (`#homePane`): the [header] and the [search] stay, the [list] has all the room under them, and the [floating] buttons
 * ([FloatingButtons]) lie over it. The heights of the first two are added before they are rounded, and what is left of a pixel goes on in
 * the list ([rows]).
 */
@Composable
fun HomePane(rows: HomeRows, modifier: Modifier = Modifier, header: @Composable () -> Unit, search: @Composable () -> Unit, list: @Composable () -> Unit, floating: @Composable () -> Unit) {
    Layout(listOf(header, search, list, floating), modifier.background(BitikTheme.colors.desk)) { (head, field, files, over), constraints ->
        val width = constraints.maxWidth
        var y = 0f
        val placed = (head + field).map {
            val top = y.roundToInt()
            it.told?.putAt(y, top)
            val row = it.measure(Constraints(maxWidth = width))
            y += it.exact(row)
            row to top
        }
        val top = y.roundToInt()
        rows.begins = y - top + BitikDimens.Home.listPaddingTop.toPx()
        val rest = files.map { it.measure(Constraints.fixed(width, (constraints.maxHeight - top).coerceAtLeast(0))) }
        val buttons = over.map { it.measure(Constraints.fixed(width, constraints.maxHeight)) }
        layout(width, constraints.maxHeight) {
            for ((row, at) in placed) row.place(0, at)
            for (it in rest) it.place(0, top)
            for (it in buttons) it.place(0, 0)
        }
    }
}

/** The home page's header (`.h-top`): the app's mark, its [title], and the button that opens Settings, 8 dp from the edge. */
@Composable
fun HomeHeader(title: String, settingsLabel: String, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val told = remember { ExactHeight() }
    val style = BitikTheme.type.homeTitle
    val textAt = remember { SubPixel() }
    Layout(
        content = {
            BitikIcon(BitikIcons.Logo, size = BitikDimens.Home.logo)
            WrappingText(title, style.wholePixelLines(), Modifier.semantics { heading() }.summedLines(style) { textAt.y })
            IconButton(BitikIcons.HomeSettings, settingsLabel, onSettings, kind = IconButtonKind.Round)
        },
        modifier = modifier.inPixelRows(told),
        measurePolicy = remember(told, textAt) { HeaderLayout(told, textAt) },
    )
}

private class HeaderLayout(private val told: ExactHeight, private val textAt: SubPixel) : FillsWidth() {
    private fun Density.textLeft() = (BitikDimens.gutter + BitikDimens.Home.logo + BitikSpace.gap12).toPx()
    private fun Density.afterText() = (BitikSpace.gap12 + BitikDimens.roundButton + BitikDimens.Home.topPaddingEnd).toPx()

    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = textLeft() + each(things[1]) + afterText()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val home = BitikDimens.Home
        val width = constraints.maxWidth
        val logo = measurables[0].measure(Constraints())
        val text = measurables[1].measure(Constraints(maxWidth = (width - textLeft() - afterText()).toInt().coerceAtLeast(0)))
        val button = measurables[2].measure(Constraints())
        val textHeight = exactLines(text.height, BitikTheme.type.homeTitle)
        val high = maxOf(home.logo.toPx(), BitikDimens.roundButton.toPx(), textHeight)
        val top = home.topPaddingTop.toPx()
        val exact = top + high + home.topPaddingBottom.toPx()
        told.tell(exact, exact.roundToInt())
        fun middle(size: Float) = told.begins + top + (high - size) / 2
        val textTop = middle(textHeight)
        textAt.set(0f, 0, textTop, textTop.roundToInt())
        return layout(width, exact.roundToInt()) {
            logo.place(BitikDimens.gutter.roundToPx(), middle(home.logo.toPx()).roundToInt())
            text.place(textLeft().roundToInt(), textTop.roundToInt())
            button.place((width - (home.topPaddingEnd + BitikDimens.roundButton).toPx()).roundToInt(), middle(BitikDimens.roundButton.toPx()).roundToInt())
        }
    }
}

/** The room of the [SearchField] under the header (`.h-search`). */
@Composable
fun HomeSearch(modifier: Modifier = Modifier, field: @Composable () -> Unit) {
    val told = remember { ExactHeight() }
    Layout(field, modifier.inPixelRows(told)) { (it), constraints ->
        val home = BitikDimens.Home
        val left = BitikDimens.gutter.toPx()
        val placed = it.measure(Constraints.fixedWidth(((constraints.maxWidth - left).roundToInt() - left.roundToInt()).coerceAtLeast(0)))
        val least = home.searchHeight.toPx()
        val exact = home.searchPaddingTop.toPx() + (if (placed.height > least.roundToInt()) placed.height.toFloat() else least) + home.searchPaddingBottom.toPx()
        told.tell(exact, exact.roundToInt())
        layout(constraints.maxWidth, exact.roundToInt()) { placed.place(left.roundToInt(), (told.begins + home.searchPaddingTop.toPx()).roundToInt()) }
    }
}

/**
 * The place of the home page's floating buttons (`.h-fab`), over all of it: at the lower right, 20 dp from the bottom, [create] and then
 * [open], which is no wider than what is left of the screen beside the other. What lies between the buttons is not theirs: a tap there goes
 * to the list.
 */
@Composable
fun FloatingButtons(modifier: Modifier = Modifier, create: @Composable () -> Unit, open: @Composable () -> Unit) {
    Layout(listOf(create, open), modifier) { (first, second), constraints ->
        val home = BitikDimens.Home
        val right = constraints.maxWidth - BitikDimens.gutter.toPx()
        val taken = (home.fabNewWidth + BitikSpace.gap10).toPx()
        val room = (right - BitikDimens.gutter.toPx() - taken).toInt().coerceAtLeast(0)
        // no narrower than from its rounded left edge to its rounded right one; its own rounding can be a pixel short of that
        val narrowest = (second[0].parentData as? ExactSize)?.width?.toPx()?.let { right.roundToInt() - (right - it).roundToInt() } ?: 0
        val main = second[0].measure(Constraints(minWidth = narrowest.coerceAtMost(room), maxWidth = room))
        // the heights before rounding: 52 dp unless two lines need more
        val least = home.fabHeight.toPx()
        val mainHeight = if (main.height > least.roundToInt()) main.height.toFloat() else least
        val high = max(least, mainHeight)
        val bottom = constraints.maxHeight - home.fabBottom.toPx()
        // back from the right edge by its exact width, unless the label had to wrap or was cut: then it has all the room there is
        val left = right - second[0].exactWidth(main, this).let { if (abs(it - main.width) < 1) it else main.width.toFloat() }
        // from its rounded left edge to its rounded right one: 52 dp are 136 or 137 px
        val from = (left - taken).roundToInt()
        val round = first[0].measure(Constraints.fixedWidth((left - taken + home.fabNewWidth.toPx()).roundToInt() - from))
        layout(constraints.maxWidth, constraints.maxHeight) {
            round.place(from, (bottom - (high + least) / 2).roundToInt())
            main.place(left.roundToInt(), (bottom - (high + mainHeight) / 2).roundToInt())
        }
    }
}

/** "Heç narsa topilmadi" (`.h-none`): the answer of a search that found nothing. */
@Composable
fun NothingFound(text: String, modifier: Modifier = Modifier) {
    val told = remember { ExactHeight() }
    val style = BitikTheme.type.body
    Layout({ WrappingText(text, style, color = BitikTheme.colors.muted, centred = true) }, modifier.inPixelRows(told)) { (it), constraints ->
        val placed = it.measure(Constraints.fixedWidth(constraints.maxWidth))
        val above = BitikDimens.Home.emptyPaddingV.toPx()
        val exact = placed.height + 2 * above
        told.tell(exact, exact.roundToInt())
        layout(constraints.maxWidth, exact.roundToInt()) { placed.place(0, (told.begins + above).roundToInt()) }
    }
}
