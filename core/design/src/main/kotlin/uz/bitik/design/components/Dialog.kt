package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.offset
import kotlin.math.min
import kotlin.math.roundToInt
import uz.bitik.design.BitikDialog
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.bitikShadow
import uz.bitik.design.cssBorder

/** `.dlg-back`: a window over the whole screen, [content] at its [place] in it, [margin] from the edges. A tap beside the content closes. */
@Composable
internal fun DialogStage(onDismissRequest: () -> Unit, place: Alignment, margin: Dp, content: @Composable () -> Unit) =
    BitikDialog(onDismissRequest) { DialogLayer(onDismissRequest, place, margin, content) }

/** What is in the window: the way out, the content over it, and toasts over both. */
@Composable
internal fun DialogLayer(onDismissRequest: () -> Unit, place: Alignment, margin: Dp, content: @Composable () -> Unit) {
    val dismiss by rememberUpdatedState(onDismissRequest)
    val panel = remember { ExactHeight() }
    Box(Modifier.fillMaxSize()) {
        // Filling the window, the content leaves no "outside" for Compose's own dismissal. Silent: a screen reader has Back
        Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { dismiss() } })
        // a tap on the content stops here
        Box((if (place == Alignment.Center) Modifier.fillMaxSize().padding(margin).inTheMiddle(panel) else Modifier.align(place).padding(margin)).pointerInput(Unit) { }) {
            CompositionLocalProvider(LocalPanelHeight provides panel, content = content)
        }
        ToastOver()
    }
}

/**
 * In the middle of the room by the height before rounding, as a browser does it: a panel of 741.3 px in 1200 begins at 229.3, on pixel 229.
 * By its 741 whole pixels it would begin at 229.5, which is one lower.
 */
private fun Modifier.inTheMiddle(panel: ExactHeight) = layout { measurable, constraints ->
    panel.room = constraints.maxHeight
    val placed = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val height = placed.height + panel.spare
    layout(constraints.maxWidth, constraints.maxHeight) { placed.place(((constraints.maxWidth - placed.width) / 2f).roundToInt(), ((constraints.maxHeight - height) / 2).roundToInt()) }
}

/** Where a [DialogPanel] tells the window around it how high it is before rounding. */
internal val LocalPanelHeight = compositionLocalOf<ExactHeight?> { null }

/** What a dialog leaves free around and inside itself; `@media (max-height:430px)` packs it tighter. */
internal class DialogRoom private constructor(val margin: Dp, val paddingH: Dp, val paddingV: Dp, val gap: Dp) {
    companion object {
        val Usual = with(BitikDimens.dialog) { DialogRoom(screenPadding, padding, padding, BitikSpace.gap12) }
        val Low = with(BitikDimens.dialog) { DialogRoom(lowScreenPadding, lowPaddingH, lowPaddingV, BitikSpace.gap8) }

        /** For a window of this [height], which on a phone lying on its side with the keyboard open is very little. */
        fun of(height: Dp) = if (height <= BitikDimens.lowScreen) Low else Usual
    }
}

/**
 * A small dialog of the viewer, `.vdlg` in the middle of the screen: [title] and [content] under it. A tap beside it and Back
 * call [onDismissRequest]. In a low window it is packed tighter, and it scrolls when it does not fit.
 */
@Composable
fun TitledDialog(title: String, onDismissRequest: () -> Unit, content: @Composable () -> Unit) = BitikDialog(onDismissRequest) {
    BoxWithConstraints {
        val room = DialogRoom.of(maxHeight)
        val screen = maxWidth
        DialogLayer(onDismissRequest, Alignment.Center, room.margin) { DialogPanel(title, Modifier, room, screen, content) }
    }
}

/**
 * The panel of [TitledDialog] without the window and the dimmed screen: `.dlg.vdlg`. [screen] is how wide the screen is in whose
 * middle it stands: that decides where its content begins, to the pixel ([contentEdges]).
 */
@Composable
fun DialogPanel(title: String, modifier: Modifier = Modifier, screen: Dp = Dp.Unspecified, content: @Composable () -> Unit) = DialogPanel(title, modifier, DialogRoom.Usual, screen, content)

@Composable
private fun DialogPanel(title: String, modifier: Modifier, room: DialogRoom, screen: Dp, content: @Composable () -> Unit) {
    // Not a Column with paddings and `spacedBy`: the paddings above and below and the gaps (18 and 12 dp: 47.25 and 31.5 px at 2.625)
    // are added to the parts before anything is rounded, as a browser does it. A part that knows its height before rounding says so.
    val exact = remember { ExactRoom() }
    PixelRows(
        modifier.panel(title, BitikDimens.dialog.maxWidth, screen, room, exact),
        gap = room.gap, top = room.paddingV, bottom = room.paddingV, told = LocalPanelHeight.current,
    ) {
        WrappingText(title, BitikTheme.type.dialogTitle, Modifier.semantics { heading() })
        CompositionLocalProvider(LocalExactWidth provides exact, content = content)
    }
}

/** `.dlg`: how wide a panel is, what it looks like, that it scrolls, and its horizontal paddings. */
@Composable
internal fun Modifier.panel(title: String, most: Dp, screen: Dp, room: DialogRoom, exact: ExactRoom): Modifier {
    val shape = BitikTheme.shapes.dialog
    return semantics { paneTitle = title }.widthIn(max = most).fillMaxWidth()
        .bitikShadow(BitikTheme.shadows.dialog, shape).background(BitikTheme.colors.chrome, shape)
        .clip(shape).verticalScroll(rememberScrollState())          // clip: what scrolls must not show in the corners
        .then(if (screen == Dp.Unspecified) Modifier.padding(horizontal = room.paddingH) else Modifier.betweenEdges(screen, most, room, exact))
}

/**
 * How wide the content of the dialog around it is before its edges are rounded ([contentEdges]: 767 px for 766.5), for a [NameField] in it:
 * by those its name is cut. Null outside of a dialog.
 */
internal val LocalExactWidth = compositionLocalOf<ExactRoom?> { null }

/** Made for the previews of the gallery, which are another module; a screen of the app has no use for it, and the compiler says so. */
@RequiresOptIn("Only for the previews of the gallery", RequiresOptIn.Level.ERROR)
@Retention(AnnotationRetention.BINARY)
annotation class ForPreviews

/** The room between the paddings of a dialog in the middle of a [screen], for one of its parts that is shown without the dialog: as wide as the dialog leaves it, to the pixel and before rounding. */
@ForPreviews
@Composable
fun DialogContentRoom(screen: Dp, content: @Composable () -> Unit) {
    val exact = remember { ExactRoom() }
    Layout({ CompositionLocalProvider(LocalExactWidth provides exact, content = content) }) { measurables, _ ->
        val (from, to) = panelContent(screen.toPx(), BitikDimens.dialog.maxWidth, DialogRoom.Usual, exact)
        val placed = measurables.map { it.measure(Constraints.fixedWidth(to - from)) }
        layout(to - from, placed.sumOf { it.height }) { var y = 0; for (p in placed) { p.place(0, y); y += p.height } }
    }
}

/** [contentEdges] of a dialog in a [window] so many pixels wide, [most] wide itself at most; tells [exact] how far they are apart before rounding. */
private fun Density.panelContent(window: Float, most: Dp, room: DialogRoom, exact: ExactRoom): Pair<Int, Int> {
    val panel = min(most.toPx(), window - 2 * room.margin.toPx())
    exact.px = panel - 2 * room.paddingH.toPx()
    return contentEdges(window, panel, room.paddingH.toPx())
}

/** The horizontal paddings of the panel, with the place of the panel's edge in mind. */
private fun Modifier.betweenEdges(screen: Dp, most: Dp, room: DialogRoom, exact: ExactRoom) = layout { measurable, constraints ->
    val (from, to) = panelContent(screen.toPx(), most, room, exact)
    if (constraints.hasBoundedWidth) {
        val content = measurable.measure(constraints.offset(horizontal = -(constraints.maxWidth - (to - from))))
        layout(constraints.maxWidth, content.height) { content.place(from, 0) }
    } else {          // asked how wide it would like to be: as its content, with the paddings
        val content = measurable.measure(constraints.copy(minWidth = 0))
        layout(content.width + 2 * from, content.height) { content.place(from, 0) }
    }
}

/**
 * Where the content of a panel of width [panel] in the middle of [window] begins and ends, in pixels from the panel's left edge
 * (none of the numbers need be whole). A browser rounds places on the screen: 68.25 + 47.25 is 116 and 1013.25 - 47.25 is 966, 850
 * between them. The panel's own 945 less twice 47 would be 851.
 */
internal fun contentEdges(window: Float, panel: Float, padding: Float): Pair<Int, Int> {
    val left = (window - panel) / 2
    return (left + padding).roundToInt() - left.roundToInt() to (left + panel - padding).roundToInt() - left.roundToInt()
}

/**
 * The last line of a dialog, `.vd-acts`: a way out and the thing to do, on the right. Both are as high as the higher one. Words that
 * do not fit wrap in both ([shrunk]); with larger text the second button goes under the first instead, or on a small phone the two
 * longest words would already be wider than the dialog. Under each other, each has its own height, and none less than the filled
 * one's ([dialogButton]).
 */
@Composable
fun DialogButtons(cancel: String, onCancel: () -> Unit, confirm: String, onConfirm: () -> Unit, modifier: Modifier = Modifier) {
    val told = remember { ExactHeight() }
    Layout(
        {
            SecondaryButton(cancel, onCancel, Modifier.dialogButton())
            PrimaryButton(confirm, onConfirm, Modifier.dialogButton())
        },
        modifier.inPixelRows(told).fillMaxWidth(),
        remember(told) { DialogButtonsLayout(told) },
    )
}

private class DialogButtonsLayout(private val told: ExactHeight) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = things.sumOf(each) + BitikSpace.gap8.roundToPx().toFloat()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val buttons = measurables
        val gap = BitikSpace.gap8.roundToPx()
        val room = constraints.maxWidth - gap
        val line = cssBorder(BitikDimens.hairline).roundToPx()
        val inside = intArrayOf(2 * (BitikDimens.buttonPaddingH.roundToPx() + line), 2 * (BitikDimens.buttonPrimaryPadding.roundToPx() + line))
        val natural = IntArray(2) { buttons[it].maxIntrinsicWidth(Constraints.Infinity) }
        if (isTextLarger && natural.sum() > room) {
            // Each as high as it is by itself, which is at least as high as the filled one (dialogButton): the web's lines of a wrapping
            // row are not equally high either, and a button whose words need two lines is higher than the other. Their two heights and
            // the gap are added before they are rounded: twice 183.5 px and 21 are 388, not 184 + 21 + 184.
            val width = constraints.maxWidth
            val least = dialogButtonLeast()
            fun exact(height: Int) = if (height > least.roundToInt()) height.toFloat() else least
            val first = buttons[0].measure(Constraints(maxWidth = width))
            val between = BitikSpace.gap8.toPx()
            val top = maxOf((exact(first.height) + between).roundToInt(), first.height)
            val all = (exact(first.height) + between + exact(buttons[1].minIntrinsicHeight(width))).roundToInt()
            val second = buttons[1].measure(Constraints(maxWidth = width, minHeight = (all - top).coerceAtLeast(0)))
            told.tell(exact(first.height) + between + exact(second.height), top + second.height)
            return layout(width, top + second.height) {
                first.place(width - first.width, 0)
                second.place(width - second.width, top)
            }
        }
        val widths = if (natural.sum() <= room) natural else shrunk(natural, IntArray(2) { buttons[it].minIntrinsicWidth(Constraints.Infinity) }, inside, room)
        val height = maxOf(buttons[0].minIntrinsicHeight(widths[0]), buttons[1].minIntrinsicHeight(widths[1]))
        val placed = List(2) { buttons[it].measure(Constraints.fixed(widths[it], height)) }
        told.tell(if (height > dialogButtonLeast().roundToInt()) height.toFloat() else dialogButtonLeast(), height)
        return layout(constraints.maxWidth, height) {
            // in this order: the keyboard goes from one to the next as they are placed
            placed[0].place(constraints.maxWidth - widths[1] - gap - widths[0], 0)
            placed[1].place(constraints.maxWidth - widths[1], 0)
        }
    }
}

/**
 * `flex-shrink:1` for two things that are [natural] pixels wide and have only [room]: each gives up in proportion to its content (its
 * width without the paddings, [inside]), but none gets narrower than [least], its longest word; the other then gives the rest.
 */
internal fun shrunk(natural: IntArray, least: IntArray, inside: IntArray, room: Int): IntArray {
    val over = natural.sum() - room
    val content = IntArray(2) { natural[it] - inside[it] }
    val first = natural[0] - (over * (content[0].toFloat() / content.sum())).roundToInt()
    val second = room - first
    return when {
        first < least[0] -> intArrayOf(least[0], maxOf(room - least[0], least[1]))
        second < least[1] -> intArrayOf(maxOf(room - least[1], least[0]), least[1])
        else -> intArrayOf(first, second)
    }
}

/** The words of [NameDialog], in the language of the interface. [title] is "Tanlanganlarga qöşiş" or "Nomini özgartiriş". */
@Immutable
data class NameDialogWords(val title: String, val label: String, val hint: String, val clear: String, val cancel: String, val save: String)

/**
 * Asks what to call a favourite, `askFavName()`. [state] is the name, [fileName] what the file itself is called: the placeholder.
 * [onSave] gets the text as it is (the app cleans it; empty means the file's own name), from the button and from the
 * keyboard's "done". [onCancel] is every other way out: the button, Back, a tap beside the dialog. Neither closes it.
 *
 * [adding]: the field does not take the focus, so one tap saves and no keyboard jumps up. Otherwise (renaming) it has the
 * focus and all of the name is selected.
 */
@Composable
fun NameDialog(words: NameDialogWords, state: TextFieldState, fileName: String, adding: Boolean, onCancel: () -> Unit, onSave: (String) -> Unit) {
    TitledDialog(words.title, onCancel) {
        val focus = remember { FocusRequester() }
        if (!adding) LaunchedEffect(Unit) { focus.requestFocus() }
        NameDialogContent(words, state, fileName, onCancel, onSave, Modifier.focusRequester(focus))
    }
}

/** `.vd-hint` says `line-height:1.4`, but in a dialog the rule `.dlg p` (1.45) is the stronger one: the capture has lines of 18.85 px. */
private val HintText = BitikType.fieldHint.copy(lineHeight = 1.45.em)

/** What stands in [NameDialog] under the title; for a [DialogPanel]. [field] goes to the text field. */
@Composable
fun NameDialogContent(words: NameDialogWords, state: TextFieldState, fileName: String, onCancel: () -> Unit, onSave: (String) -> Unit, field: Modifier = Modifier) {
    val save = { onSave(state.text.toString()) }
    NameField(state, words.label, words.clear, field, placeholder = fileName, onDone = save)
    WrappingText(words.hint, HintText.wholePixelLines(), Modifier.browserLines(HintText), color = BitikTheme.colors.muted)
    DialogButtons(words.cancel, onCancel, words.save, save)
}
