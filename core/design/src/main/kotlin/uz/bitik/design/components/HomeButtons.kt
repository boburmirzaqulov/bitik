package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.bitikShadow
import uz.bitik.design.browserAscent
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The large floating button of the home page, "Fayl oçiş" (`.fab-open`): a folder and [text]. As wide as its text; where that is
 * too much, the text ends in "…" (the web's `flex:0 1 auto`: in a Row give it `Modifier.weight(1f, fill = false)`).
 *
 * With larger text a label that has no room in one line takes a second one instead: the button is then as wide as it is allowed to
 * be, its words start at the left, it has 8 dp above and below them (never less than its 52 dp), the folder stays in the middle of
 * its height and its corners keep their 26 dp. One line whenever that fits. "…" is left for a single word wider than the button,
 * which none of the app's labels is on a 320 dp phone at 200 %; a label of three words that would need a third line ends in "…" too
 * (the web would show the third line: no language has such a label).
 *
 * Its shadow is drawn outside of its bounds: what is around it must not clip. For the room that the end of the list needs under
 * it: [homeListPaddingBottom].
 */
@Composable
fun OpenFileButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, interactionSource: MutableInteractionSource? = null) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.fab
    val larger = LocalDensity.current.isTextLarger
    // as wide as a browser counts it, for the row of buttons that hangs from the right edge: a text's own width is rounded up
    val words = exactWidth(text, BitikTheme.type.fab.browserAscent())
    val wide = with(LocalDensity.current) { (openFileTextStart() + words).toDp() } + BitikDimens.Home.fabOpenPaddingEnd
    Layout(
        content = {
            BitikIcon(BitikIcons.HomeOpen, tint = colors.onFabOpen, size = BitikDimens.Icon.fab)
            // Two lines are broken where Android breaks them. A browser breaks elsewhere after a hyphen or a slash (WrappingText),
            // which the labels do not have; and WrappingText cannot end a word that is too wide in "…".
            if (larger) BitikText(text, BitikTheme.type.fab, color = colors.onFabOpen, maxLines = 2, overflow = TextOverflow.Ellipsis)
            else CutText(text, BitikTheme.type.fab, color = colors.onFabOpen)
        },
        modifier = modifier
            .exactly(wide)
            .focusRing(shape)
            // pressed, all that follows shrinks: shadow and background too
            .clickable(interactionSource, BitikPress.fab, role = Role.Button, onClick = onClick)
            .bitikShadow(BitikTheme.shadows.fabOpen, shape)
            .background(colors.fabOpen, shape),
        measurePolicy = OpenFileLayout,
    )
}

/** `:root[data-text="larger"] .fab-open{padding-top:8px;padding-bottom:8px}`: above and below a label, which may have two lines then. */
private val LabelPaddingV = BitikSpace.gap8

/** Not a Row: that rounds padding, icon and gap one by one and the button comes out 2 px wider than on the web. */
private object OpenFileLayout : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val home = BitikDimens.Home
        val icon = measurables[0].measure(Constraints())
        val room = if (constraints.hasBoundedWidth) openFileTextRoom(constraints.maxWidth) else Constraints.Infinity
        // larger text: a label that does not fit into one line is given the whole button, as a flex item that shrinks is on the web
        val wraps = isTextLarger && measurables[1].maxIntrinsicWidth(Constraints.Infinity) > room
        val text = measurables[1].measure(Constraints(maxWidth = room))
        val width = if (wraps) constraints.maxWidth else constraints.constrainWidth(openFileWidth(text.width))
        val height = constraints.constrainHeight(openFileHeight(text.height))
        return layout(width, height) {
            // in the middle of the height before it was rounded: 52 dp are 136.5 px at 2.625, painted as 137, and a line of 50 px begins at
            // 43.25 of them. A button that its parent made higher or lower than that has only the height it was given.
            val high = if (openFileHeight(text.height) == height) openFileHeightExact(text.height) else height.toFloat()
            icon.placeRelative(home.fabOpenPaddingStart.roundToPx(), ((high - BitikDimens.Icon.fab.toPx()) / 2).roundToInt())
            text.placeRelative(openFileTextStart().roundToInt(), ((high - text.height) / 2).roundToInt())
        }
    }
}

internal fun Density.openFileTextStart(): Float = (BitikDimens.Home.fabOpenPaddingStart + BitikDimens.Icon.fab + BitikSpace.gap9).toPx()

internal fun Density.openFileWidth(text: Int): Int = (openFileTextStart() + text + BitikDimens.Home.fabOpenPaddingEnd.toPx()).roundToInt()

/** Rounded like the width: a button that is given exactly the width it asked for must still have room for its text. */
internal fun Density.openFileTextRoom(width: Int): Int =
    (width - openFileTextStart() - BitikDimens.Home.fabOpenPaddingEnd.toPx()).roundToInt().coerceAtLeast(0)

/**
 * How high the button is around a label of [text] pixels: 52 dp, more only if the text itself were higher. With larger text the
 * label has 8 dp above and below it, added before the rounding: one line of 16 sp at 200 % still leaves it 52 dp (54 dp on Android 7
 * to 13, whose letters are larger there), two lines make it 83 dp.
 */
internal fun Density.openFileHeight(text: Int): Int = openFileHeightExact(text).roundToInt()

private fun Density.openFileHeightExact(text: Int): Float = max(BitikDimens.Home.fabHeight.toPx(), text + if (isTextLarger) 2 * LabelPaddingV.toPx() else 0f)

/**
 * The room under the home page's list (`.h-main`), which lets its last row scroll clear of the floating buttons: 96 dp. With larger
 * text the main button may have two lines, so the room is as much more as that button is higher than its 52 dp: 16 dp for its
 * paddings and two and a half sizes of its 16 sp letters (two lines, which a font makes about 1.2 of its size, with a little to spare).
 */
fun Density.homeListPaddingBottom(): Dp {
    val home = BitikDimens.Home
    return if (isTextLarger) home.listPaddingBottom - home.fabHeight + LabelPaddingV * 2 + BitikType.fab.fontSize.toDp() * LIST_ROOM_EM else home.listPaddingBottom
}

/** `2.5 * var(--sp16,16px)` in the web's rule for the end of the list. */
private const val LIST_ROOM_EM = 2.5f

/** The small round floating button of the home page (`.fab-new`): a new document. It has only an icon, so [label] is what it is called. */
@Composable
fun NewDocumentButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, interactionSource: MutableInteractionSource? = null) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.fab
    Box(
        modifier
            .focusRing(shape)
            .clickable(interactionSource, BitikPress.fab, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .size(BitikDimens.Home.fabNewWidth, BitikDimens.Home.fabHeight)
            .bitikShadow(BitikTheme.shadows.fabNew, shape)
            .backgroundInBorder(colors.chrome, BitikTheme.hairline, shape)
            .border(BitikTheme.hairline, colors.line, shape),
        Alignment.Center,
    ) { BitikIcon(BitikIcons.HomeNew) }
}
