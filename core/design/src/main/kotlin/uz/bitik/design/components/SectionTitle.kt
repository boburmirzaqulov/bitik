package uz.bitik.design.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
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
fun SectionTitle(text: String, modifier: Modifier = Modifier, place: SectionTitlePlace = SectionTitlePlace.Next) = WrappingText(
    text,
    BitikTheme.type.caption.wholePixelLines(),
    modifier.semantics { heading() }.fillMaxWidth()
        .padding(start = BitikDimens.Home.captionPaddingH, top = place.top, end = BitikDimens.Home.captionPaddingH, bottom = place.bottom),
    color = BitikTheme.colors.muted,
)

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
fun ShelfCaption(title: String, modifier: Modifier = Modifier, action: String? = null, expanded: Boolean = false, onAction: () -> Unit = {}) = Layout(
    content = {
        SectionTitle(title, place = SectionTitlePlace.Shelf)
        if (action != null) Box(
            Modifier.focusRing(BitikTheme.shapes.textButton)
                .clickable(null, ActionPress, role = Role.Button, onClick = onAction)
                .semantics { if (expanded) collapse { onAction(); true } else expand { onAction(); true } }
                .defaultMinSize(minHeight = BitikDimens.minTouch).padding(horizontal = BitikDimens.Home.captionActionPaddingH),
            Alignment.Center,
        ) { WrappingText(action, BitikTheme.type.captionAction, color = BitikTheme.colors.accent) }
    },
    modifier = modifier,
    measurePolicy = ShelfCaptionLayout,
)

/** `.sh-all:active` */
private val ActionPress = BitikPress.fill(BitikShapes.textButton)

/** `.sh-cap`; the button has negative margins (`-4px -12px -4px 0`), which a Row does not know. */
private object ShelfCaptionLayout : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        require(constraints.hasBoundedWidth) { "ShelfCaption fills the width it is given: it cannot stand in a parent that scrolls sideways" }
        val home = BitikDimens.Home
        val width = constraints.maxWidth
        val outside = home.captionActionOverhangEnd.toPx()
        val button = measurables.getOrNull(1)?.measure(Constraints(maxWidth = (width + outside).toInt()))
        val taken = if (button == null) 0f else button.width - outside
        if (button != null && isTextLarger && measurables[0].minIntrinsicWidth(Constraints.Infinity) > width - taken) {
            val over = measurables[0].measure(Constraints(maxWidth = width))
            val overhang = home.captionActionOverhangV.toPx()
            return layout(width, (over.height + button.height - 2 * overhang).roundToInt()) {
                over.placeRelative(0, 0)
                button.placeRelative((width - taken).roundToInt(), (over.height - overhang).roundToInt())
            }
        }
        val title = measurables[0].measure(Constraints(maxWidth = (width - taken).toInt().coerceAtLeast(0)))
        val height = maxOf(home.shelfCaptionMinHeight.toPx(), title.height.toFloat(), if (button == null) 0f else button.height - 2 * home.captionActionOverhangV.toPx())
        return layout(width, height.roundToInt()) {
            title.placeRelative(0, ((height - title.height) / 2).roundToInt())
            button?.placeRelative((width - taken).roundToInt(), ((height - button.height) / 2).roundToInt())
        }
    }
}
