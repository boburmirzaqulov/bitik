package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons

/**
 * The card around the files of one day (`.rlist`), or around the favourites that a search found. [rowCount] is what a screen
 * reader says of the list; the rows themselves, [RecentRow]s with their `index`, are the [content].
 *
 * What is left to the screen: the gutter, and a `key` (the file's uri) around every row, so that a row keeps its state when one
 * above it goes. The web slides a removed row out and closes its gap; put that on the row's `modifier`, which holds its hairline
 * too. The card clips, so nothing sticks out meanwhile.
 */
@Composable
fun RecentCard(rowCount: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) = PixelRows(
    // Not a Column: with larger text a row is 298.75 px high, and four of them rounded one by one end a pixel lower than the web's,
    // with the letters on the last tiles two pixels off. The rows say their exact height, and the card adds before it rounds.
    modifier.semantics { collectionInfo = CollectionInfo(rowCount, 1) }.fillMaxWidth()
        .background(BitikTheme.colors.chrome, BitikTheme.shapes.list).clip(BitikTheme.shapes.list),
    rows = content,
)

/**
 * One file in a [RecentCard] (`.rrow` with its `.rmain`). The whole row is one button: a tap opens the file, a hold opens its
 * actions. There is no button for removing it on the row, on the web neither: that is one of those actions. It fills the width it is
 * given. When large text would leave the name less than half ([TEXTS_LEAST]) of a row
 * with a star and a time, star and time go to a line of their own under the other two: in every row of that width alike, whatever it holds
 * ([recentRowIsCrowded]).
 *
 * @param name the file's name, or the one its owner gave the favourite; cut at its end with "…" when it is too long
 * @param meta "Word · 81 KB", "PDF · 3 / 12-betda qolgansiz", or only "Word" when the size is unknown; cut in the same way
 * @param tag the letters on the tile: [fileTag]
 * @param index the place in the card: the first row has no hairline above it
 * @param time "12:48"; null in the favourites that a search found, which show none
 * @param favouriteLabel what a screen reader says for the star ("Tanlangan"); null: not a favourite, no star
 * @param picture a photo's own picture for the tile, about as large as the tile: it is scaled down without smoothing in between
 * @param longClickLabel what a hold does, for a screen reader ("Boşqa amallar")
 * @param onLongClick after half a second, or sooner if the phone is set so. It gives no tick by itself: the web's is
 *   `HapticFeedbackConstants.CONTEXT_CLICK`, which the screen gives here
 * @param wholeMeta with larger text the [meta] wraps instead of ending in "…": for a favourite whose file is gone (`.rmain.missing .rm`),
 *   where "Oçib bölmaydi" at its end is what matters
 */
@Composable
fun RecentRow(
    name: String,
    meta: String,
    tag: String,
    family: FileFamily,
    index: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    time: String? = null,
    favouriteLabel: String? = null,
    picture: ImageBitmap? = null,
    longClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    wholeMeta: Boolean = false,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val colors = BitikTheme.colors
    val told = remember { ExactHeight() }
    val tileAt = remember { SubPixel() }
    val room = remember { ExactRoom() }
    // `.rrow{border-top}`, `.rrow:first-child{border-top:0}`: above the button, which is why a pressed row leaves it alone
    val line = if (index == 0) 0.dp else BitikTheme.hairline
    val desk = colors.desk
    WebHold {
        Layout(
            content = {
                FileTile(tag, family, Modifier, picture, tileAt)
                CutText(name, BitikTheme.type.bodyStrong, room = room)
                if (wholeMeta && LocalDensity.current.isTextLarger) WrappingText(meta, BitikTheme.type.fineNumeric, color = colors.muted)
                else CutText(meta, BitikTheme.type.fineNumeric, color = colors.muted, room = room)
                if (favouriteLabel != null) BitikIcon(BitikIcons.RowStar, Modifier.semantics { contentDescription = favouriteLabel }, colors.accent, BitikDimens.Icon.rowState)
                if (time != null) BitikText(time, BitikTheme.type.fineNumeric, color = colors.muted, maxLines = 1)
            },
            modifier = modifier
                .inPixelRows(told)
                .drawBehind { drawRect(desk, size = Size(size.width, line.roundToPx().toFloat())) }
                .then(RowButton(line))
                .focusRing(RectangleShape, BitikDimens.focusRingOffsetRow)
                .combinedClickable(source, RowPress, role = Role.Button, onLongClickLabel = longClickLabel, onLongClick = onLongClick, hapticFeedbackEnabled = false, onClick = onClick)
                .semantics { collectionItemInfo = CollectionItemInfo(index, 1, 0, 1) },
            measurePolicy = remember(favouriteLabel != null, time != null, told, tileAt, line) { RecentRowLayout(star = favouriteLabel != null, time = time != null, told, tileAt, line, room) },
        )
    }
}

/** A row of a card is clipped by the card, so its pressed look has no corners of its own. */
private val RowPress = BitikPress.fill()

/**
 * The button of a row, `.rmain`, under the row's hairline: what follows this (the focus ring, the press) has the row's box without
 * the [line] above it. The line's whole pixels are told to the card with the row's exact height ([RecentRowLayout]).
 */
private data class RowButton(val line: Dp) : ModifierNodeElement<RowButtonNode>() {
    override fun create() = RowButtonNode(line)
    override fun update(node: RowButtonNode) { node.line = line }
}

private class RowButtonNode(var line: Dp) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val above = line.roundToPx()
        val placed = measurable.measure(constraints.copy(minHeight = (constraints.minHeight - above).coerceAtLeast(0)))
        return layout(placed.width, placed.height + above) { placed.place(0, above) }
    }
}

/**
 * `.rmain`, `.rtx` and `.rr`. Not Rows and a Column: those round every padding, tile and gap by themselves, and at 2.625 the name
 * comes to stand 1.5 px to the right (12 + 36 + 12 dp: 159 px, 157.5 on the web), the meta line one down, and the row is a pixel
 * higher. A browser adds first and rounds once; so does this.
 */
private class RecentRowLayout(private val star: Boolean, private val time: Boolean, private val told: ExactHeight, private val tileAt: SubPixel, private val line: Dp, private val room: ExactRoom) : FillsWidth() {
    /** Everything beside each other: a row that is given no width has room for its whole name. */
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float {
        val home = BitikDimens.Home
        val side = if (!star && !time) 0f else BitikSpace.gap12.toPx() + (if (star) BitikDimens.Icon.rowState.toPx() else 0f) + (if (star && time) BitikSpace.gap6.toPx() else 0f) + if (time) each(things.last()) else 0
        return (home.rowPaddingStart + fileTileSize() + BitikSpace.gap12).toPx() + maxOf(each(things[1]), each(things[2])) + side + home.rowPaddingEnd.toPx()
    }

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val free = Constraints()
        val mark = if (star) measurables[3].measure(free) else null
        val clock = if (time) measurables.last().measure(free) else null
        val width = constraints.maxWidth
        val x = recentRowColumns(width, star, clock?.width)
        if ((mark != null || clock != null) && recentRowIsCrowded(width)) return threeLines(measurables, width, mark, clock, x)
        val texts = texts(x.textRoom)
        val name = measurables[1].measure(texts)
        val meta = measurables[2].measure(texts)
        val y = recentRowLines(name.height, meta.height.toFloat(), clock?.height ?: 0, told.begins)
        // the card adds the rows with their fractions, and the line above this one
        told.tell(y.exact + line.roundToPx(), y.height + line.roundToPx())
        val tile = tile(measurables[0], x, y)
        return layout(width, y.height) {
            fun Placeable.at(x: Int) = placeRelative(x, (told.begins + (y.exact - this.height) / 2f).roundToInt())
            tile.placeRelative(x.tile, y.tile)
            name.placeRelative(x.text, y.name)
            meta.placeRelative(x.text, y.meta)
            mark?.at(x.star)
            clock?.at(x.clock)
        }
    }

    /** The place of the two texts, [exact] pixels wide. */
    private fun texts(exact: Float): Constraints { room.px = exact; return Constraints(maxWidth = exact.toInt().coerceAtLeast(0)) }

    /** The tile as a browser paints it: each edge rounded from its exact place. 94.5 px that begin at 31.5 are 94 px, from 32 to 126. */
    private fun MeasureScope.tile(of: Measurable, x: RowColumns, y: RowLines): Placeable {
        val size = fileTileSize().toPx()
        val left = BitikDimens.Home.rowPaddingStart.toPx()
        tileAt.set(left, x.tile, y.tileExact, y.tile)
        return of.measure(Constraints.fixed((left + size).roundToInt() - x.tile, (y.tileExact + size).roundToInt() - y.tile))
    }

    private fun MeasureScope.threeLines(measurables: List<Measurable>, width: Int, mark: Placeable?, clock: Placeable?, x: RowColumns): MeasureResult {
        val texts = texts(width - x.textExact - BitikDimens.Home.rowPaddingEnd.toPx())
        val name = measurables[1].measure(texts)
        val meta = measurables[2].measure(texts)
        val last = maxOf(mark?.height ?: 0, clock?.height ?: 0)
        val gap = BitikSpace.gap1.toPx()
        // the last two lines as one block under the name, with the fraction of the gap between them
        val y = recentRowLines(name.height, meta.height + gap + last, 0, told.begins)
        told.tell(y.exact + line.roundToPx(), y.height + line.roundToPx())
        val lastTop = y.meta + meta.height + gap
        val tile = tile(measurables[0], x, y)
        return layout(width, y.height) {
            tile.placeRelative(x.tile, y.tile)
            name.placeRelative(x.text, y.name)
            meta.placeRelative(x.text, y.meta)
            mark?.placeRelative(x.text, (lastTop + (last - mark.height) / 2f).roundToInt())
            clock?.placeRelative(timeUnder(x.textExact, star), lastTop.roundToInt())
        }
    }
}

/**
 * How much of a row larger text leaves its two texts at least, before star and time make room for them: half. (With 40 % a row with a
 * time and no star kept its two lines at 200 % on a 360 dp phone and showed "Taqdim…", beside starred rows that had gone to three.)
 */
private const val TEXTS_LEAST = .5f

/** The time every row is counted with, in letters' sizes (em) of its own text: five signs; the widest real one, "00:00", is 2.78. */
private const val TIME_EM = 3

/**
 * With larger text only: a row [width] pixels wide gives star and time a line of their own. Every row is judged alike, as if it had a
 * star (with its gap) and a time [TIME_EM] wide, whatever it really holds: they go under when the two texts would then have less than
 * [TEXTS_LEAST] of the row, which is when the row is narrower than 140 dp + twice the tile + six times the size of the time's letters.
 * So the rows of a card change together, at one screen width for each text size, and not one by one with their stars and the digits
 * of their times (a starred row went under alone across 40 dp of screen widths). The web's `flex-basis` of `.rr`; docs/large-text.md.
 * Beside the texts, star and time take their real width ([recentRowColumns]).
 */
internal fun Density.recentRowIsCrowded(width: Int): Boolean {
    if (!isTextLarger) return false
    val home = BitikDimens.Home
    val side = BitikDimens.Icon.rowState.toPx() + BitikSpace.gap6.toPx() + TIME_EM * BitikType.fineNumeric.fontSize.toPx()
    val texts = width - home.rowPaddingStart.toPx() - fileTileSize().toPx() - BitikSpace.gap12.toPx() - BitikSpace.gap12.toPx() - side - home.rowPaddingEnd.toPx()
    // exactly half is enough, as on the web: the hundredth is for the arithmetic, which at 150 % on a 400 dp phone comes to exactly half
    return texts < TEXTS_LEAST * width - .01f
}

/** Where the things in a row start and how much [textRoom] the name has, in pixels; that and [textExact] before rounding. [star] and [clock] mean nothing in a row without them. */
internal data class RowColumns(val tile: Int, val textExact: Float, val textRoom: Float, val star: Int, val clock: Int) {
    val text: Int get() = textExact.roundToInt()
}

internal fun Density.recentRowColumns(width: Int, star: Boolean, clock: Int?): RowColumns {
    val home = BitikDimens.Home
    val text = (home.rowPaddingStart + fileTileSize() + BitikSpace.gap12).toPx()
    var end = width - home.rowPaddingEnd.toPx()          // from right to left: where the next thing ends
    // A text's box is its letters' width rounded up. The spare part of a pixel goes to the right, or the letters stand too far left.
    if (clock != null) end = ceil(end - clock)
    val clockX = end.roundToInt()
    if (star) end -= BitikDimens.Icon.rowState.toPx() + if (clock != null) BitikSpace.gap6.toPx() else 0f
    val starX = end.roundToInt()
    if (star || clock != null) end -= BitikSpace.gap12.toPx()
    return RowColumns(home.rowPaddingStart.roundToPx(), text, (end - text).coerceAtLeast(0f), starX, clockX)
}

/**
 * Where the time begins that stands under the two texts, which begin at [text]: behind the star, if there is one, and its gap. Added before it
 * is rounded: with a star of 46 px for 45.5 and a gap of 20 for 19.5 it stood 1.5 px too far right on a phone of 3.25 px per dp.
 */
internal fun Density.timeUnder(text: Float, star: Boolean): Int = (text + if (star) (BitikDimens.Icon.rowState + BitikSpace.gap6).toPx() else 0f).roundToInt()

/** The height of a row, at least 56 dp and more when the text is larger ([exact] before rounding), and the tops of its two lines and its tile ([tileExact] before rounding). */
internal data class RowLines(val height: Int, val name: Int, val meta: Int, val exact: Float, val tileExact: Float) {
    val tile: Int get() = tileExact.roundToInt()
}

/** [name] and [meta] are the heights of the name and of what stands under it: the facts, and with larger text the line of star and time under them. [begins]: where the row begins, from its pixel. */
internal fun Density.recentRowLines(name: Int, meta: Float, clock: Int, begins: Float = 0f): RowLines {
    val home = BitikDimens.Home
    val texts = name + BitikSpace.gap1.toPx() + meta
    val tile = fileTileSize().toPx()
    val content = maxOf(tile, texts, clock.toFloat())
    val exact = max(home.rowMinHeight.toPx(), content + 2 * home.rowPaddingV.toPx())
    val height = exact.roundToInt()
    // In the middle of the row as it is before rounding, and from where it really begins (what the card says: ExactHeight.begins): at
    // 200 % it is 298.75 px high and its tile begins at 54.875, which in the third row of a card, put on pixel 600 for 599.5, is 54.
    val top = begins + (exact - texts) / 2
    return RowLines(height, top.roundToInt(), (top + texts - meta).roundToInt(), exact, tileExact = begins + (exact - tile) / 2)
}
