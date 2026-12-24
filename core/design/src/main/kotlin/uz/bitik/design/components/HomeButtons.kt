package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.bitikShadow
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The large floating button of the home page, "Fayl oçiş" (`.fab-open`): a folder and [text]. As wide as its text; where that is
 * too much, the text ends in "…" (the web's `flex:0 1 auto`: in a Row give it `Modifier.weight(1f, fill = false)`).
 * Its shadow is drawn outside of its bounds: what is around it must not clip.
 */
@Composable
fun OpenFileButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, interactionSource: MutableInteractionSource? = null) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.fab
    Layout(
        content = {
            BitikIcon(BitikIcons.HomeOpen, tint = colors.onFabOpen, size = BitikDimens.Icon.fab)
            BitikText(text, BitikTheme.type.fab, color = colors.onFabOpen, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        modifier = modifier
            .focusRing(shape)
            // pressed, all that follows shrinks: shadow and background too
            .clickable(source, BitikPress.fab, role = Role.Button, onClick = onClick)
            .bitikShadow(BitikTheme.shadows.fabOpen, shape)
            .background(colors.fabOpen, shape),
        measurePolicy = OpenFileLayout,
    )
}

/** Not a Row: that rounds padding, icon and gap one by one and the button comes out 2 px wider than on the web. */
private object OpenFileLayout : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val home = BitikDimens.Home
        val icon = measurables[0].measure(Constraints())
        val text = measurables[1].measure(Constraints(maxWidth = if (constraints.hasBoundedWidth) openFileTextRoom(constraints.maxWidth) else Constraints.Infinity))
        val width = constraints.constrainWidth(openFileWidth(text.width))
        // 52 dp, more only if the text itself were higher
        val height = constraints.constrainHeight(max(home.fabHeight.roundToPx(), text.height))
        return layout(width, height) {
            icon.placeRelative(home.fabOpenPaddingStart.roundToPx(), ((height - icon.height) / 2f).roundToInt())
            text.placeRelative(openFileTextStart().roundToInt(), ((height - text.height) / 2f).roundToInt())
        }
    }
}

internal fun Density.openFileTextStart(): Float = (BitikDimens.Home.fabOpenPaddingStart + BitikDimens.Icon.fab + BitikSpace.gap9).toPx()

internal fun Density.openFileWidth(text: Int): Int = (openFileTextStart() + text + BitikDimens.Home.fabOpenPaddingEnd.toPx()).roundToInt()

/** Rounded like the width: a button that is given exactly the width it asked for must still have room for its text. */
internal fun Density.openFileTextRoom(width: Int): Int =
    (width - openFileTextStart() - BitikDimens.Home.fabOpenPaddingEnd.toPx()).roundToInt().coerceAtLeast(0)

/** The small round floating button of the home page (`.fab-new`): a new document. It has only an icon, so [label] is what it is called. */
@Composable
fun NewDocumentButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, interactionSource: MutableInteractionSource? = null) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.fab
    Box(
        modifier
            .focusRing(shape)
            .clickable(source, BitikPress.fab, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .size(BitikDimens.Home.fabNewWidth, BitikDimens.Home.fabHeight)
            .bitikShadow(BitikTheme.shadows.fabNew, shape)
            .background(colors.chrome, shape)
            .border(BitikTheme.hairline, colors.line, shape),
        Alignment.Center,
    ) { BitikIcon(BitikIcons.HomeNew) }
}
