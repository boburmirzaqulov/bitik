package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPopup
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.bitikShadow
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikSvg

/**
 * One row of the viewer's menu; what [MenuRow] shows.
 *
 * @param id tells the rows apart when the list changes while it is open
 * @param checked null for a plain row; for a row with a switch, whether it is on
 * @param stay the menu stays open after a tap (`stay` in the web's `menuRows`: turning the page, the switches)
 */
@Immutable
data class MenuItem(
    val id: String,
    val icon: BitikSvg,
    val text: String,
    val value: String? = null,
    val checked: Boolean? = null,
    val stay: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * A row of the viewer's menu (`.vs-row`): icon, words, and at the end a value or a switch. Words that do not fit go on in
 * the next line and the row grows; with larger text a value beside which they do not fit into one line goes under them ([ValueRow]). The filled star of "remove from favourites" is another icon, `BitikIcons.StarFilled`.
 *
 * @param value quiet text at the end, "1 / 3"; it is never cut, and only with larger text can it get a second line. Empty is the same as none
 * @param checked not null makes the row a switch (`role="switch"`), and a tap on it asks for the other state
 * @param divider the line under it: every row but the last has one
 */
@Composable
fun MenuRow(
    icon: BitikSvg,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    checked: Boolean? = null,
    divider: Boolean = true,
) {
    val colors = BitikTheme.colors
    val dimens = BitikTheme.dimens.dialog
    val line = if (divider) BitikTheme.hairline else 0.dp
    val larger = LocalDensity.current.isTextLarger
    val told = remember { ExactHeight() }
    val at = remember { SubPixel() }
    ValueRow(
        lead = { BitikIcon(icon, Modifier.exactly(BitikTheme.dimens.icon.menu), colors.accent, BitikTheme.dimens.icon.menu) },
        words = { WrappingText(text, BitikTheme.type.large) },
        value = { if (!value.isNullOrEmpty()) BitikText(value, BitikTheme.type.secondaryNumeric, color = colors.muted, maxLines = if (larger) Int.MAX_VALUE else 1, softWrap = larger) },
        // smaller than the switch of Settings, and the colours are others
        trail = {
            if (checked != null) SwitchPicture(
                SwitchKind.Menu, checked, off = colors.line, on = colors.accent, thumb = if (checked) colors.onAccent else colors.chrome,
                Modifier.exactly(dimens.menuSwitchWidth, dimens.menuSwitchHeight), at,
            )
        },
        space = MenuRowSpace,
        // the border is part of the row's height, and the words are centred in what is left of it
        line = line,
        told = told,
        trailAt = at,
        modifier = modifier
            .fillMaxWidth()
            .focusRing(RectangleShape, BitikDimens.focusRingOffsetMenuRow)
            .then(
                if (checked == null) Modifier.clickable(null, RowPress, role = Role.Button, onClick = onClick)
                else Modifier.toggleable(checked, null, RowPress, role = Role.Switch, onValueChange = { onClick() }),
            )
            .lineBelow(line, colors.line)
            .rowMinHeight(dimens.menuRowMinHeight, told),
    )
}

/** `.vs-row`: `padding:4px 18px`, `gap:14px`, `min-height:52px` */
private val MenuRowSpace = with(BitikDimens.Dialog) {
    RowSpace(start = menuRowPaddingH, afterLead = BitikSpace.gap14, beforeValue = BitikSpace.gap14, inValue = 0.dp, beforeTrail = BitikSpace.gap14, end = menuRowPaddingH, vertical = menuRowPaddingV, minHeight = menuRowMinHeight)
}

private val RowPress = BitikPress.fill()

/**
 * The viewer's menu (`.vsheet` on its `.vsheet-back`): a sheet that slides in from the bottom over the dimmed document. It
 * goes away by a tap beside it, by Back, by pulling the handle down, and by a tap on a row that does not [MenuItem.stay];
 * the row's action runs after that. A window of its own: call it anywhere in the screen, it takes no room there.
 *
 * To close it at once, together with its document, leave it out of the composition.
 *
 * Not seen on a device yet. To look at there: the slide, the pull and Back; on Android 7 to 10, where the app does not draw
 * under the phone's bars, whether the scrim also darkens the status bar (on the web it does not); in landscape, the side
 * with a cutout, for which a popup's window sets no mode of its own.
 *
 * @param open the caller's: it has to become false in [onDismissRequest]. The sheet is there until it has slid out
 * @param onDismissRequest the user wants it closed; not called again while it slides out
 * @param label the name of the menu for a screen reader
 * @param insets of the phone's bars and cutout, where no row may be
 */
@Composable
fun MenuSheet(open: Boolean, label: String, items: List<MenuItem>, onDismissRequest: () -> Unit, insets: WindowInsets = safeArea()) {
    // it slides in; a preview takes only the first frame and is given the end of it
    val inPreview = LocalInspectionMode.current
    val motion = remember { MenuMotion(openAtOnce = open && inPreview) }
    val isOpen by rememberUpdatedState(open)          // while it slides out nothing in it answers
    val dismissed by rememberUpdatedState(onDismissRequest)
    val askToClose = remember { { if (isOpen) dismissed() } }
    LaunchedEffect(open) { motion.slide(open) }
    if (!open && !motion.there) return
    // a closing window lets go of the keys: Back is then the screen's again, as on the web
    BitikPopup(WholeWindow, askToClose, if (open) OverEverything else SlidingOut) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.requestFocus() }          // for somebody with a keyboard: no row takes it while the phone is touched

        val scope = rememberCoroutineScope()
        val farEnough = with(LocalDensity.current) { MenuMotion.FAR_ENOUGH.toPx() }
        val handle = Modifier.draggable(
            rememberDraggableState(motion::pull),
            Orientation.Vertical,
            enabled = open,          // turned off under the hand, it says "stopped" as well: see letGo
            startDragImmediately = true,
            onDragStarted = { motion.grab() },
            onDragStopped = { scope.launch { motion.letGo(isOpen, farEnough, askToClose) } },
        )
        val scrim = BitikTheme.colors.menuScrim
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(scrim, alpha = motion.dim) }
                .pointerInput(Unit) { detectTapGestures { askToClose() } },
            Alignment.BottomCenter,
        ) {
            MenuPanel(
                items,
                onPick = { if (isOpen) { if (!it.stay) askToClose(); it.onClick() } },
                Modifier
                    .padding(top = BitikTheme.dimens.dialog.menuTopGap)
                    .graphicsLayer { translationY = motion.shift(size.height) }
                    .semantics { paneTitle = label; if (open) dismiss { askToClose(); true } }
                    .focusRequester(first),
                insets,
                handle,
            )
            ToastOver(Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Bottom)))          // the window reaches under the phone's bars
        }
    }
}

/**
 * The sheet of the menu without its window (`.vsheet`): what [MenuSheet] slides in, and what a preview can show. The rows
 * scroll when they are higher than the room there is; the handle stays.
 *
 * @param onPick a row was tapped
 * @param handle goes on the strip with the handle, for pulling
 */
@Composable
fun MenuPanel(items: List<MenuItem>, onPick: (MenuItem) -> Unit, modifier: Modifier = Modifier, insets: WindowInsets = safeArea(), handle: Modifier = Modifier) {
    val colors = BitikTheme.colors
    val dimens = BitikTheme.dimens.dialog
    val shape = BitikTheme.shapes.menuSheet
    // for the ring of the arrow and Tab keys, which goes round (`trapTab` and the ArrowDown rule of the web's `openMenu`)
    val first = remember { FocusRequester() }
    val last = remember { FocusRequester() }
    val told = remember { ExactHeight() }
    Layout(
        {
            Box(handle, Alignment.Center) { Spacer(Modifier.size(dimens.menuHandleWidth, dimens.menuHandleHeight).background(colors.line, BitikTheme.shapes.menuHandle)) }
            PixelRows(Modifier.focusGroup().verticalScroll(rememberScrollState()), aboveBottom = dimens.menuPaddingBottom, told = told) {
                items.forEachIndexed { i, item ->
                    key(item.id) {
                        var ends: Modifier = Modifier
                        if (i == 0) ends = ends.focusRequester(first).focusProperties { up = last; previous = last }
                        if (i == items.lastIndex) ends = ends.focusRequester(last).focusProperties { down = first; next = first }
                        MenuRow(item.icon, item.text, { onPick(item) }, ends, item.value, item.checked, divider = i != items.lastIndex)
                    }
                }
            }
        },
        modifier
            .widthIn(max = dimens.menuMaxWidth)
            .fillMaxWidth()
            .bitikShadow(BitikTheme.shadows.menuSheet, shape)
            .background(colors.chrome, shape)
            .pointerInput(Unit) { detectTapGestures { } }          // a tap on the sheet between the rows is not one beside it
            .windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(bottom = dimens.menuPaddingBottom),
        remember(told) { MenuPanelLayout(told) },
    )
}

/** The strip with the handle, and the rows under it, which get what it leaves when the room is not enough for all of them. */
private class MenuPanelLayout(private val told: ExactHeight) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = each(things[1]).toFloat()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val width = constraints.maxWidth
        val most = if (constraints.hasBoundedHeight) (constraints.maxHeight - BitikDimens.Dialog.menuHandleArea.toPx().roundToInt()).coerceAtLeast(0) else Constraints.Infinity
        val rows = measurables[1].measure(Constraints(minWidth = width, maxWidth = width, maxHeight = most))
        // rows that scroll have the whole pixels they were given
        val handle = measurables[0].measure(Constraints.fixed(width, handleHeight(rows.height + if (rows.height == most) 0f else told.spare)))
        return layout(width, constraints.constrainHeight(handle.height + rows.height)) {
            handle.place(0, 0)
            rows.place(0, handle.height)
        }
    }
}

/**
 * `.vs-handle`, 22 dp: rounded as one more step over the [rows], which are so many pixels high before rounding (see [PixelRows]), or the
 * sheet is a pixel too high over an odd number of rows of 136.5 px. Not counted as so many rows of the least height: with larger text
 * some are higher.
 */
internal fun Density.handleHeight(rows: Float): Int =
    RowPlaces(gap = 0f, start = BitikDimens.Dialog.menuPaddingBottom.toPx() + rows, upwards = true).least(BitikDimens.Dialog.menuHandleArea.toPx())

internal object WholeWindow : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero
}

// not cut to the room between the phone's bars, because the web's scrim lies under those too; and no gesture exclusion, which
// is on by default for small popups at the edge and would take the Back gesture away here
private val OverEverything = PopupProperties(focusable = true, clippingEnabled = false, excludeFromSystemGesture = false)
private val SlidingOut = PopupProperties(focusable = false, clippingEnabled = false, excludeFromSystemGesture = false)
