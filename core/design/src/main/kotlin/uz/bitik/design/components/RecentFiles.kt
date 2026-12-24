package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The card around the files of one day (`.rlist`), or around the favourites that a search found. [rowCount] is what a screen
 * reader says of the list; the rows themselves, [RecentRow]s with their `index`, are the [content].
 *
 * What is left to the screen: the gutter, and a `key` (the file's uri) around every row, so that a row keeps its state when one
 * above it goes. The web slides a removed row out and closes its gap; put that on the row's `modifier`, which holds its hairline
 * too. The card clips, so nothing sticks out meanwhile.
 */
@Composable
fun RecentCard(rowCount: Int, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.semantics { collectionInfo = CollectionInfo(rowCount, 1) }.fillMaxWidth()
        .background(BitikTheme.colors.chrome, BitikTheme.shapes.list).clip(BitikTheme.shapes.list),
    content = content,
)

/**
 * One file in a [RecentCard] (`.rrow` with its `.rmain`). The whole row is one button: a tap opens the file, a hold opens its
 * actions. There is no button for removing it on the row, on the web neither: that is one of those actions.
 *
 * @param name the file's name, or the one its owner gave the favourite; cut at its end with "…" when it is too long
 * @param meta "Word · 81 KB", "PDF · 3 / 12-betda qolgansiz", or only "Word" when the size is unknown; cut in the same way
 * @param tag the letters on the tile: [fileTag]
 * @param index the place in the card: the first row has no hairline above it
 * @param time "12:48"; null in the favourites that a search found, which show none
 * @param favouriteLabel what a screen reader says for the star ("Tanlangan"); null: not a favourite, no star
 * @param picture a photo's own picture for the tile, about as large as the tile: it is scaled down without smoothing in between
 * @param longClickLabel what a hold does, for a screen reader ("Boşqa amallar")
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
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val colors = BitikTheme.colors
    Layout(
        content = {
            FileTile(tag, family, picture = picture)
            BitikText(name, BitikTheme.type.bodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BitikText(meta, BitikTheme.type.fineNumeric, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (favouriteLabel != null) BitikIcon(BitikIcons.RowStar, Modifier.semantics { contentDescription = favouriteLabel }, colors.accent, BitikDimens.Icon.rowState)
            if (time != null) BitikText(time, BitikTheme.type.fineNumeric, color = colors.muted, maxLines = 1)
        },
        modifier = modifier
            .hairlineAbove(index)
            .homeFocusRing(source, radius = 0.dp, offset = BitikDimens.focusRingOffsetRow)
            .combinedClickable(source, RowPress, role = Role.Button, onLongClickLabel = longClickLabel, onLongClick = onLongClick, onClick = onClick)
            .semantics { collectionItemInfo = CollectionItemInfo(index, 1, 0, 1) },
        measurePolicy = if (favouriteLabel != null) (if (time != null) StarAndTime else StarOnly) else if (time != null) TimeOnly else NoSide,
    )
}

/** A row of a card is clipped by the card, so its pressed look has no corners of its own. */
private val RowPress = BitikPress.fill()

/** `.rrow{border-top}`, `.rrow:first-child{border-top:0}`: outside of the button, which is why a pressed row leaves it alone. */
@Composable
private fun Modifier.hairlineAbove(index: Int): Modifier {
    if (index == 0) return this
    val color = BitikTheme.colors.desk
    val line = BitikTheme.hairline
    return drawBehind { drawRect(color, size = Size(size.width, line.roundToPx().toFloat())) }.padding(top = line)
}

private val StarAndTime = RecentRowLayout(star = true, time = true)
private val StarOnly = RecentRowLayout(star = true, time = false)
private val TimeOnly = RecentRowLayout(star = false, time = true)
private val NoSide = RecentRowLayout(star = false, time = false)

/**
 * `.rmain`, `.rtx` and `.rr`. Not Rows and a Column: those round every padding, tile and gap by themselves, and at 2.625 the name
 * comes to stand 1.5 px to the right (12 + 36 + 12 dp: 159 px, 157.5 on the web), the meta line one down, and the row is a pixel
 * higher. A browser adds first and rounds once; so does this.
 */
private class RecentRowLayout(private val star: Boolean, private val time: Boolean) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val home = BitikDimens.Home
        val gap = BitikSpace.gap12.toPx()
        val free = Constraints()
        val tile = measurables[0].measure(free)
        val textX = (home.rowPaddingStart + home.fileTile + BitikSpace.gap12).toPx()
        val width = constraints.maxWidth
        var end = width - home.rowPaddingEnd.toPx()          // from right to left: where the next thing ends

        val clock = if (time) measurables.last().measure(free) else null
        // A text's box is its letters' width rounded up. The spare part of a pixel goes to the right, or the letters stand too far left.
        if (clock != null) end = ceil(end - clock.width)
        val clockX = end.roundToInt()

        val mark = if (star) measurables[3].measure(free) else null
        if (mark != null) end -= BitikDimens.Icon.rowState.toPx() + if (clock != null) BitikSpace.gap6.toPx() else 0f
        val markX = end.roundToInt()

        if (clock != null || mark != null) end -= gap
        val room = Constraints(maxWidth = (end - textX).toInt().coerceAtLeast(0))
        val name = measurables[1].measure(room)
        val meta = measurables[2].measure(room)
        val texts = name.height + BitikSpace.gap1.toPx() + meta.height

        // at least 56 dp; more when the text is larger
        val content = maxOf(home.fileTile.toPx(), texts, clock?.height?.toFloat() ?: 0f)
        val height = max(home.rowMinHeight.toPx(), content + 2 * home.rowPaddingV.toPx()).roundToInt()
        return layout(width, height) {
            fun Placeable.at(x: Int) = placeRelative(x, ((height - this.height) / 2f).roundToInt())
            tile.at(home.rowPaddingStart.roundToPx())
            val top = (height - texts) / 2
            name.placeRelative(textX.roundToInt(), top.roundToInt())
            meta.placeRelative(textX.roundToInt(), (top + texts - meta.height).roundToInt())
            mark?.at(markX)
            clock?.at(clockX)
        }
    }
}
