package uz.bitik.design.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikShapes
import uz.bitik.design.BitikTheme
import kotlin.math.roundToInt

/** Where a [SectionTitle] stands: the web gives the same caption different room. */
enum class SectionTitlePlace(internal val top: Dp, internal val bottom: Dp) {
    /** `.h-cap`: nothing above it but the search field. */
    First(BitikDimens.Home.captionPaddingTop, BitikDimens.Home.captionPaddingBottom),
    /** `.rgrp+.rgrp .h-cap,#favSec:not([hidden])+#recent .h-cap`: under the favourites or another day. */
    Next(BitikDimens.Home.captionPaddingTopNext, BitikDimens.Home.captionPaddingBottom),
    /** `.sh-cap .h-cap`: over the favourites, in the row of [ShelfCaption]. */
    Shelf(BitikDimens.Home.shelfCaptionPaddingV, BitikDimens.Home.shelfCaptionPaddingV),
}

/**
 * The caption over a group of the home page (`.h-cap`): "Bugun", "Keça", "Tanlanganlar". It takes the whole width it is given
 * (the gutter is the caller's) and is a heading for a screen reader, like the web's `<h2>`. A long one wraps.
 */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, place: SectionTitlePlace = SectionTitlePlace.Next) {
    val told = remember { ExactHeight() }
    SectionTitle(text, modifier.inPixelRows(told), place, told)
}

/** [told]: how high it is before rounding, and from its parent where it really begins. */
@Composable
private fun SectionTitle(text: String, modifier: Modifier, place: SectionTitlePlace, told: ExactHeight) {
    val style = BitikTheme.type.caption
    val above = with(LocalDensity.current) { place.top.toPx() }
    WrappingText(
        text, style.wholePixelLines(),
        modifier.semantics { heading() }.fillMaxWidth()
            .then(CaptionRoom(place, style, told))
            .summedLines(style) { told.begins + above - above.roundToInt() },
        color = BitikTheme.colors.muted,
    )
}

/**
 * The paddings of a caption, added to its lines before anything is rounded: 4 dp above and below a line of 44.36 px are 65.36, not
 * 11 + 44 + 11. [told] is how high that is. (A node, not `Modifier.layout`: [ShelfCaption] asks for the longest word, and a question must
 * not tell a height.)
 */
private data class CaptionRoom(val place: SectionTitlePlace, val style: TextStyle, val told: ExactHeight) : ModifierNodeElement<CaptionRoomNode>() {
    override fun create() = CaptionRoomNode(place, style, told)
    override fun update(node: CaptionRoomNode) { node.place = place; node.style = style; node.told = told }
}

private class CaptionRoomNode(var place: SectionTitlePlace, var style: TextStyle, var told: ExactHeight) : Modifier.Node(), LayoutModifierNode {
    private fun Density.sides() = 2 * BitikDimens.Home.captionPaddingH.roundToPx()

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placed = measurable.measure(constraints.offset(horizontal = -sides()))
        val above = place.top.toPx()
        val exact = above + exactLines(placed.height, style) + place.bottom.toPx()
        val height = exact.roundToInt()
        told.tell(exact, height)
        return layout(constraints.constrainWidth(placed.width + sides()), height) { placed.placeRelative(sides() / 2, above.roundToInt()) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = measurable.minIntrinsicWidth(height) + sides()
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = measurable.maxIntrinsicWidth(height) + sides()
}

/**
 * The row over the favourites (`.sh-cap`): [title] and, when there are more of them than the strip shows at once, the button that
 * unfolds them all. The gutter is the caller's, on both sides at least 12 dp: the button's word ends where the content ends, and the
 * rest of its touch target sticks out into the gutter, above and below too. With larger text the button goes under the title when the
 * title's longest word has no room beside it.
 *
 * @param action "Hammasi · 7", or "Kamroq körsatiş" when [expanded]; null: nothing to unfold, no button
 * @param expanded whether all are shown; a screen reader says it
 */
@Composable
fun ShelfCaption(title: String, modifier: Modifier = Modifier, action: String? = null, expanded: Boolean = false, onAction: () -> Unit = {}) {
    val titleTold = remember { ExactHeight() }
    val actionTold = remember { ExactHeight() }
    val told = remember { ExactHeight() }
    Layout(
        content = {
            SectionTitle(title, Modifier, SectionTitlePlace.Shelf, titleTold)
            if (action != null) Layout(
                { WrappingText(action, BitikTheme.type.captionAction, color = BitikTheme.colors.accent) },
                Modifier.focusRing(BitikTheme.shapes.textButton)
                    .clickable(null, ActionPress, role = Role.Button, onClick = onAction)
                    .semantics { if (expanded) collapse { onAction(); true } else expand { onAction(); true } },
                remember(actionTold) { ActionLayout(actionTold) },
            )
        },
        modifier = modifier.inPixelRows(told),
        measurePolicy = remember(titleTold, actionTold, told) { ShelfCaptionLayout(titleTold, actionTold, told) },
    )
}

/** `.sh-all`: 44 dp high at least, its text in the middle of the height before rounding; 12 dp on both sides. */
private class ActionLayout(private val told: ExactHeight) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val side = BitikDimens.Home.captionActionPaddingH.roundToPx()
        val text = measurables[0].measure(constraints.offset(horizontal = -2 * side))
        val exact = maxOf(BitikDimens.minTouch.toPx(), text.height.toFloat())
        val height = exact.roundToInt()
        told.tell(exact, height)
        return layout(text.width + 2 * side, height) { text.placeRelative(side, (told.begins + (exact - text.height) / 2).roundToInt()) }
    }
}

/** `.sh-all:active` */
private val ActionPress = BitikPress.fill(BitikShapes.textButton)

/**
 * `.sh-cap`; the button has negative margins (`-4px -12px -4px 0`), which a Row does not know. The heights are added as the two tell them
 * before rounding ([ExactHeight]): a button of 115.5 px less twice 10.5 makes a row of 94.5, not 95, and both stand in the middle of that.
 * [told] is that sum for the rows around it, and from them where it really begins.
 * The button's word ends where the content ends: its padding and the margin are the same 12 dp.
 */
private class ShelfCaptionLayout(private val titleTold: ExactHeight, private val actionTold: ExactHeight, private val told: ExactHeight) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float =
        each(things[0]) + if (things.size == 1) 0f else (each(things[1]) - BitikDimens.Home.captionActionOverhangEnd.roundToPx()).toFloat()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val home = BitikDimens.Home
        val width = constraints.maxWidth
        val outside = home.captionActionOverhangEnd.roundToPx()
        val button = measurables.getOrNull(1)?.measure(Constraints(maxWidth = width + outside))
        val taken = if (button == null) 0 else button.width - outside
        val overhang = home.captionActionOverhangV.toPx()
        val buttonHeight = if (button == null) 0f else button.height + actionTold.spare
        if (button != null && isTextLarger && measurables[0].minIntrinsicWidth(Constraints.Infinity) > width - taken) {
            val over = measurables[0].measure(Constraints(maxWidth = width))
            val overHeight = over.height + titleTold.spare
            val top = told.begins + overHeight - overhang
            titleTold.putAt(told.begins, 0)
            actionTold.putAt(top, top.roundToInt())
            val both = overHeight + buttonHeight - 2 * overhang
            told.tell(both, both.roundToInt())
            return layout(width, both.roundToInt()) {
                over.placeRelative(0, 0)
                button.placeRelative(width - taken, top.roundToInt())
            }
        }
        val title = measurables[0].measure(Constraints(maxWidth = (width - taken).coerceAtLeast(0)))
        val titleHeight = title.height + titleTold.spare
        val height = maxOf(home.shelfCaptionMinHeight.toPx(), titleHeight, buttonHeight - 2 * overhang)
        val titleTop = told.begins + (height - titleHeight) / 2
        val buttonTop = told.begins + (height - buttonHeight) / 2
        told.tell(height, height.roundToInt())
        titleTold.putAt(titleTop, titleTop.roundToInt())
        actionTold.putAt(buttonTop, buttonTop.roundToInt())
        return layout(width, height.roundToInt()) {
            title.placeRelative(0, titleTop.roundToInt())
            button?.placeRelative(width - taken, buttonTop.roundToInt())
        }
    }
}
