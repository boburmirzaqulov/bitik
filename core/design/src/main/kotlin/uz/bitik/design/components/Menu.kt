package uz.bitik.design.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.launch
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikMotion
import uz.bitik.design.BitikPopup
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.bitikShadow
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikSvg
import kotlin.math.floor
import kotlin.math.roundToInt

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
    val label: String,
    val value: String? = null,
    val checked: Boolean? = null,
    val stay: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * A row of the viewer's menu (`.vs-row`): icon, words, and at the end a value or a switch. Words that do not fit go on in
 * the next line and the row grows. The filled star of "remove from favourites" is another icon, `BitikIcons.StarFilled`.
 *
 * @param value quiet text at the end, "1 / 3"; it is never cut
 * @param checked not null makes the row a switch (`role="switch"`), and a tap on it asks for the other state
 * @param divider the line under it: every row but the last has one
 */
@Composable
fun MenuRow(
    icon: BitikSvg,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    checked: Boolean? = null,
    divider: Boolean = true,
) {
    val colors = BitikTheme.colors
    val dimens = BitikTheme.dimens.dialog
    val hairline = BitikTheme.hairline
    // whole pixels, down: 52 dp are 136.5 of them, and in a row of 137 the switch at its end comes out a pixel too low
    val least = with(LocalDensity.current) { floor(dimens.menuRowMinHeight.toPx()).toDp() }
    Row(
        modifier
            .fillMaxWidth()
            .focusRing(RectangleShape, BitikDimens.focusRingOffsetMenuRow)
            .then(
                if (checked == null) Modifier.clickable(null, RowPress, role = Role.Button, onClick = onClick)
                else Modifier.toggleable(checked, null, RowPress, role = Role.Switch, onValueChange = { onClick() }),
            )
            .defaultMinSize(minHeight = least)          // gives way to the pixel that MenuRows asks for
            // the border is part of the row's height, and the words are centred in what is left of it
            .then(
                if (!divider) Modifier
                else Modifier
                    .drawBehind { val h = hairline.roundToPx().toFloat(); drawRect(colors.line, Offset(0f, size.height - h), Size(size.width, h)) }
                    .padding(bottom = hairline),
            )
            .padding(dimens.menuRowPaddingH, dimens.menuRowPaddingV),
        Arrangement.spacedBy(BitikTheme.space.gap14),
        Alignment.CenterVertically,
    ) {
        BitikIcon(icon, tint = colors.accent, size = BitikTheme.dimens.icon.menu)
        BitikText(label, BitikTheme.type.large, Modifier.weight(1f))
        if (value != null) BitikText(value, BitikTheme.type.secondaryNumeric, color = colors.muted, maxLines = 1, softWrap = false)
        if (checked != null) MenuSwitch(checked)
    }
}

private val RowPress = BitikPress.fill()

/** `.vs-sw`: only the picture of a switch, the row is what is pressed. Not the switch of Settings: smaller, other colours. */
@Composable
private fun MenuSwitch(on: Boolean) {
    val colors = BitikTheme.colors
    val dimens = BitikTheme.dimens.dialog
    val moved = animateFloatAsState(if (on) 1f else 0f, tween(BitikMotion.toggleMs, easing = BitikMotion.ease), label = "menu switch")
    Box(
        Modifier.size(dimens.menuSwitchWidth, dimens.menuSwitchHeight).drawBehind {
            drawRoundRect(lerp(colors.line, colors.accent, moved.value), cornerRadius = CornerRadius(size.height / 2))
        },
        // 2 dp from the top is also the middle, and the middle is right when the track's 73.5 pixels have become 74
        Alignment.CenterStart,
    ) {
        Spacer(
            Modifier
                .padding(start = dimens.menuSwitchInset)
                .graphicsLayer { translationX = dimens.menuSwitchTravel.toPx() * moved.value }          // CSS transform: not rounded to whole pixels
                .size(dimens.menuSwitchThumb)
                .bitikShadow(BitikTheme.shadows.menuSwitchThumb, BitikTheme.shapes.menuSwitchThumb)
                // the CSS slides the thumb but changes its colour at once
                .background(if (on) colors.onAccent else colors.chrome, BitikTheme.shapes.menuSwitchThumb),
        )
    }
}

/**
 * The viewer's menu (`.vsheet` on its `.vsheet-back`): a sheet that slides in from the bottom over the dimmed document. It
 * goes away by a tap beside it, by Back, by pulling the handle down, and by a tap on a row that does not [MenuItem.stay];
 * the row's action runs after that. A window of its own: call it anywhere in the screen, it takes no room there.
 *
 * To close it at once, together with its document, leave it out of the composition.
 *
 * @param open the caller's: it has to become false in [onDismiss]. The sheet is there until it has slid out
 * @param label the name of the menu for a screen reader
 * @param insets of the phone's bars and cutout, where no row may be
 */
@Composable
fun MenuSheet(open: Boolean, label: String, items: List<MenuItem>, onDismiss: () -> Unit, insets: WindowInsets = safeArea()) {
    // how much of its own height the sheet is moved down: 1 is out of sight
    val down = remember { Animatable(1f) }
    val there by remember { derivedStateOf { down.value < 1f } }
    if (!open && !there) return
    BitikPopup(WholeWindow, onDismiss, OverEverything) {
        val isOpen by rememberUpdatedState(open)          // while it slides out nothing in it answers
        val askToClose by rememberUpdatedState(onDismiss)
        val dim = remember { Animatable(0f) }
        // two effects: a hand on the handle stops the sliding, and must not stop the dimming with it
        LaunchedEffect(open) { dim.animateTo(if (open) 1f else 0f, tween(BitikMotion.scrimMs, easing = BitikMotion.ease)) }
        LaunchedEffect(open) { down.animateTo(if (open) 0f else 1f, SheetSlide) }

        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.requestFocus() }          // for somebody with a keyboard: no row takes it while the phone is touched

        val scope = rememberCoroutineScope()
        val density = LocalDensity.current
        val pull = remember { Pull() }
        val handle = Modifier.draggable(
            rememberDraggableState { px -> pull.by(px); scope.launch { down.snapTo(pull.shown) } },
            Orientation.Vertical,
            enabled = open,
            startDragImmediately = true,
            onDragStarted = { pull.start() },
            onDragStopped = {
                val far = closesMenu(with(density) { pull.px.toDp() })
                scope.launch { down.animateTo(0f, SheetSlide) }          // back up; dismissing turns it round where it is
                if (far && isOpen) askToClose()
            },
        )
        val scrim = BitikTheme.colors.menuScrim
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(scrim, alpha = dim.value) }
                .pointerInput(Unit) { detectTapGestures { if (isOpen) askToClose() } },
            Alignment.BottomCenter,
        ) {
            MenuPanel(
                items,
                onPick = { if (isOpen) { if (!it.stay) askToClose(); it.onClick() } },
                Modifier
                    .padding(top = BitikTheme.dimens.dialog.menuTopGap)
                    .onSizeChanged { pull.sheet = it.height }
                    .graphicsLayer { translationY = down.value * size.height }
                    .semantics { paneTitle = label; dismiss { askToClose(); true } }
                    .focusRequester(first),
                insets,
                handle,
            )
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
    Column(
        modifier
            .widthIn(max = dimens.menuMaxWidth)
            .fillMaxWidth()
            .bitikShadow(BitikTheme.shadows.menuSheet, shape)
            .background(colors.chrome, shape)
            .pointerInput(Unit) { detectTapGestures { } }          // a tap on the sheet between the rows is not one beside it
            .windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(bottom = dimens.menuPaddingBottom),
    ) {
        Box(handle.fillMaxWidth().height(dimens.menuHandleArea), Alignment.Center) {
            Spacer(Modifier.size(dimens.menuHandleWidth, dimens.menuHandleHeight).background(colors.line, BitikTheme.shapes.menuHandle))
        }
        MenuRows(Modifier.weight(1f, fill = false).focusGroup().verticalScroll(rememberScrollState())) {
            val last = items.lastIndex
            items.forEachIndexed { i, item ->
                key(item.id) { MenuRow(item.icon, item.label, { onPick(item) }, value = item.value, checked = item.checked, divider = i != last) }
            }
        }
    }
}

/**
 * `.vs-rows`: one under the other, like a Column, but the browser's way of rounding. 52 dp are 136.5 pixels at density 2.625: a
 * Column makes 137 of every row, and a menu of seven rows is 3 pixels too high, while a browser adds first and rounds each
 * row's place, so the rows are 136 and 137 in turn. A row that needs more than its 52 dp gets it.
 */
@Composable
private fun MenuRows(modifier: Modifier, rows: @Composable () -> Unit) = Layout(rows, modifier) { measurables, constraints ->
    val handle = BitikDimens.Dialog.menuHandleArea
    val sum = RowSum(start = handle.toPx() - handle.roundToPx(), step = BitikDimens.Dialog.menuRowMinHeight.toPx())
    val tops = IntArray(measurables.size)
    val placed = measurables.mapIndexed { i, row ->
        tops[i] = sum.top
        row.measure(constraints.copy(minHeight = sum.least, maxHeight = Constraints.Infinity)).also { sum.add(it.height) }
    }
    layout(constraints.maxWidth, constraints.constrainHeight(sum.top)) { placed.forEachIndexed { i, row -> row.place(0, tops[i]) } }
}

/** Where the next row begins, in whole pixels, and how high it is at [least], when every row is [step] pixels, not a whole number. */
internal class RowSum(start: Float, private val step: Float) {
    private var exact = start
    val top: Int get() = exact.roundToInt().coerceAtLeast(0)
    val least: Int get() = (exact + step).roundToInt() - top

    fun add(height: Int) { exact = if (height > least) (top + height).toFloat() else exact + step }
}

/** The hand on the handle, in pixels from where it went down. Above that place the sheet stays where it is, but the way counts. */
internal class Pull {
    var px = 0f
        private set
    var sheet = 0

    fun start() { px = 0f }
    fun by(more: Float) { px += more }

    /** The part of the sheet's height that it is pulled down. */
    val shown: Float get() = if (sheet == 0) 0f else (px / sheet).coerceIn(0f, 1f)
}

/** `if (dy > 60) closeMenu()`: a shorter pull lets the sheet go back up. */
internal fun closesMenu(pulled: Dp): Boolean = pulled > 60.dp

private val SheetSlide = tween<Float>(BitikMotion.sheetMs, easing = BitikMotion.sheetEasing)

private object WholeWindow : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero
}

// not cut to the room between the phone's bars, because the web's scrim lies under those too; and no gesture exclusion, which
// is on by default for small popups at the edge and would take the Back gesture away here
private val OverEverything = PopupProperties(focusable = true, clippingEnabled = false, excludeFromSystemGesture = false)
