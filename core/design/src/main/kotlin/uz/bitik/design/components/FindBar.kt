package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hintText
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.browserAscent
import uz.bitik.design.icons.BitikIcons

/**
 * The words of [FindBar], in the language of the interface: "Qidiriş…" in the empty field, and what a screen reader says about the field
 * ("Hujjatdan qidiriş"), the button that empties it, and the three buttons, which have only icons.
 */
@Immutable
data class FindWords(val placeholder: String, val field: String, val clear: String, val previous: String, val next: String, val close: String)

/**
 * What the bar says about the search.
 *
 * @param text the counter, "3 / 17"
 * @param nothing the field has a red border: there is no such text
 * @param steps the buttons to the previous and the next place can be pressed: there are two places at least
 */
@Immutable
data class FindCount(val text: String, val nothing: Boolean = false, val steps: Boolean = false) {
    companion object {
        /** The bar was opened and nothing has been searched yet. The web's buttons do not look switched off then, though there is nowhere to go. */
        val Untouched = FindCount("", steps = true)
        /** The field was emptied. */
        val Empty = FindCount("")
        /** Nothing found, also in a document without any text (a scanned one), about which the web shows a toast besides. */
        val Nothing = FindCount("0", nothing = true)

        /** Still searching; [found]: how many places so far, when the document says it (a PDF does). */
        fun busy(found: Int? = null) = FindCount(if (found == null) "…" else "… $found")

        /** Place [at], from 1, of [all]; [more]: there are more than were counted. */
        fun found(at: Int, all: Int, more: Boolean = false) = if (all < 1) Nothing else FindCount("$at / $all" + if (more) "+" else "", steps = all > 1)
    }
}

/**
 * The bar that searches in the open document (`.findbar`): the field, the counter, the previous and the next place, and the way out.
 * Under the viewer's own bar, as wide as it is allowed to be. It searches nothing: [state] is the text (the web waits 180 ms after a letter),
 * [count] what the search has found.
 *
 * With larger text only: where the field would have room for fewer than five of its letters, it takes a line of its own, with the counter
 * and the buttons under it on the right; a counter that has no room beside the buttons goes up as well.
 *
 * @param onStep to the next place (1) or the previous one (-1)
 * @param onEnter the keyboard's search key, or Enter: the web goes on to the next place when this text has been searched, and searches it at
 *   once when it has not; `back` with Shift. The field keeps the focus
 * @param onClose the button, and Escape in the field
 * @param field goes to the text field: a focus requester. The web gives it the focus and selects its text when the bar opens
 * @param insets of the phone's bars and cutout; only the sides count here (`.gut`)
 */
@Composable
fun FindBar(
    state: TextFieldState,
    words: FindWords,
    count: FindCount,
    onStep: (Int) -> Unit,
    onEnter: (back: Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    field: Modifier = Modifier,
    insets: WindowInsets = safeArea(),
    interactionSource: MutableInteractionSource? = null,
) {
    val colors = BitikTheme.colors
    val (left, right) = gutters(insets)
    val hairline = BitikTheme.hairline
    val letters = exactWidth(count.text, BitikType.fineNumeric)
    val fieldAt = remember { SubPixel() }
    val told = remember { ExactHeight() }
    Layout(
        content = {
            FindField(state, words, count.nothing, onEnter, onClose, fieldAt, field, interactionSource)
            // always there, so that a screen reader hears it change (`aria-live="polite"`)
            BitikText(count.text, BitikType.fineNumeric, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, colors.muted, maxLines = 1, softWrap = false)
            IconButton(BitikIcons.FindPrev, words.previous, { onStep(-1) }, BarIconButton, enabled = count.steps)
            IconButton(BitikIcons.FindNext, words.next, { onStep(1) }, BarIconButton, enabled = count.steps)
            IconButton(BitikIcons.FindClose, words.close, onClose, BarIconButton)
        },
        modifier = modifier.inPixelRows(told).fillMaxWidth().background(colors.chrome).lineBelow(hairline, colors.line),
        measurePolicy = remember(left, right, hairline, letters, fieldAt, told) { FindBarLayout(left, right, hairline, letters, fieldAt, told) },
    )
}

/** `.gut`: how far the content of a bar stands from the left and the right edge of the screen, or of the cutout, if that is wider. */
@Composable
internal fun gutters(insets: WindowInsets): Pair<Dp, Dp> {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    return with(density) { maxOf(BitikDimens.gutter, insets.getLeft(this, direction).toDp()) to maxOf(BitikDimens.gutter, insets.getRight(this, direction).toDp()) }
}

/** `flex-basis:calc(5em + 26px)`: how many letters of its own size (em) the field has room for at least beside the counter and the buttons. */
private const val FIND_LEAST_EM = 5

private fun Density.findLeast(): Float = FIND_LEAST_EM * BitikType.body.fontSize.toPx() + ((BitikDimens.Viewer.findFieldPaddingH + 1.dp) * 2).toPx()

/**
 * Which of the bar's five things stand in which line, from the lowest line to the highest; each line from right to left: closing (0), the
 * next place, the previous one, the counter, the field (4). `row-reverse wrap-reverse`: the last one, the field, is the first to leave the
 * line. [count] is how wide the counter is, [room] what is between the gutters, all in pixels. At the normal text size nothing leaves it.
 */
internal fun Density.findLines(count: Float, room: Float): List<IntRange> {
    if (!isTextLarger) return listOf(0..4)
    val button = IconButtonKind.Plain.size.toPx()
    return wrapped(listOf(button, button, button, count, findLeast()), BitikSpace.gap4.toPx(), room)
}

/** Every place is one sum of exact lengths, counted back from the right edge and down from where the bar really begins ([ViewerBars]), rounded once (WholePixels.kt). */
private class FindBarLayout(private val left: Dp, private val right: Dp, private val line: Dp, private val letters: Float, private val fieldAt: SubPixel, private val told: ExactHeight) : FillsWidth() {
    /** `.cnt`: 58 dp, times what its 13 sp have grown by, or have shrunk by. */
    private fun Density.countWidth() = maxOf((BitikDimens.Viewer.findCountMinWidth * textGrowth(BitikType.fineNumeric)).toPx(), letters)

    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float =
        (left + right + BitikSpace.gap4 * 4 + IconButtonKind.Plain.size * 3).toPx() + countWidth() + findLeast()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val width = constraints.maxWidth
        val gap = BitikSpace.gap4.toPx()
        val button = IconButtonKind.Plain.size.toPx()
        val count = countWidth()
        val lines = findLines(count, width - left.toPx() - right.toPx())
        val counter = measurables[1].measure(Constraints())
        val fieldHeight = maxOf(BitikDimens.Viewer.findFieldHeight.toPx(), measurables[0].minIntrinsicHeight(width).toFloat())
        val wide = floatArrayOf(button, button, button, count, 0f)
        val high = floatArrayOf(button, button, button, counter.height.toFloat(), fieldHeight)
        val x = FloatArray(5)
        val y = FloatArray(5)
        val padding = BitikDimens.Viewer.barPaddingV.toPx()
        var top = told.begins + padding
        for (l in lines.asReversed()) {
            val height = l.maxOf { high[it] }
            var end = width - right.toPx()
            for (i in l) {
                if (i == 4) wide[4] = (end - left.toPx()).coerceAtLeast(0f)          // `flex:1`: all that is left of its line
                x[i] = end - wide[i]
                y[i] = top + (height - high[i]) / 2
                end = x[i] - gap
            }
            top += height + gap
        }
        val fieldX = x[4].roundToInt()
        val fieldY = y[4].roundToInt()
        fieldAt.set(x[4], fieldX, y[4], fieldY)
        val field = measurables[0].measure(Constraints.fixed(((x[4] + wide[4]).roundToInt() - fieldX).coerceAtLeast(0), (y[4] + fieldHeight).roundToInt() - fieldY))
        val buttons = List(3) { measurables[4 - it].measure(Constraints()) }
        val exact = top - gap + padding + line.roundToPx() - told.begins
        val height = constraints.constrainHeight(told.painted(exact))
        told.tell(exact, height)
        return layout(width, height) {
            // in the order of the page, for the keyboard and the screen reader: the field, the counter, previous, next, close
            field.placeRelative(fieldX, fieldY)
            counter.placeRelative((x[3] + (count - letters) / 2).roundToInt(), y[3].roundToInt())
            for (i in 2 downTo 0) buttons[i].placeRelative(x[i].roundToInt(), y[i].roundToInt())
        }
    }
}

/** `.findbar input`: no background, a border that says whether it has the focus and whether nothing was found. */
@Composable
private fun FindField(state: TextFieldState, words: FindWords, nothing: Boolean, onEnter: (Boolean) -> Unit, onClose: () -> Unit, at: SubPixel, modifier: Modifier, interactionSource: MutableInteractionSource?) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val colors = BitikTheme.colors
    val focused = remember(source) { mutableStateOf(false) }
    val empty by remember(state) { derivedStateOf { state.text.isEmpty() } }          // not recomposed at every letter
    val scroll = rememberScrollState()
    // without the focus a text that is too long is seen from its beginning, as a browser scrolls back to it
    LaunchedEffect(scroll, focused) { snapshotFlow { focused.value }.collect { if (!it) scroll.scrollTo(0) } }
    val line = BitikTheme.hairline
    val shape = BitikTheme.shapes.input
    BasicTextField(
        state,
        modifier.then(WatchFocus(source, focused)).semantics { hintText = words.field }.onPreviewKeyEvent {
            if (it.type != KeyEventType.KeyDown) false
            else when (it.key) {
                Key.Enter, Key.NumPadEnter -> { onEnter(it.isShiftPressed); true }
                Key.Escape -> { onClose(); true }
                else -> false
            }
        },
        textStyle = remember(colors) { BitikType.body.copy(color = colors.ink) }.browserAscent(),
        keyboardOptions = FindKeyboard,
        onKeyboardAction = { onEnter(false) },
        lineLimits = TextFieldLineLimits.SingleLine,
        interactionSource = source,
        scrollState = scroll,
        cursorBrush = remember(colors) { SolidColor(colors.caret) },
        decorator = { inner ->
            Layout(
                {
                    Box(propagateMinConstraints = true) {
                        // silent: the field's hint says what it is for. Only with larger text it ends in "…"; else what has no room is cut off
                        if (empty) {
                            if (LocalDensity.current.isTextLarger) CutText(words.placeholder, BitikType.body, Modifier.clearAndSetSemantics {}, Placeholder)
                            else BitikText(words.placeholder, BitikType.body, Modifier.clearAndSetSemantics {}, Placeholder, maxLines = 1, softWrap = false)
                        }
                        inner()
                    }
                    if (!empty) Cancel(words.clear, focused) { state.clearText() }
                },
                Modifier.drawWithCache {
                    // Modifier.border, but its colour is read while drawing
                    val w = line.roundToPx().toFloat()
                    val radius = CornerRadius(shape.topStart.toPx(size, this) - w / 2)
                    val stroke = Stroke(w)
                    onDrawBehind { drawRoundRect(if (nothing) colors.danger else if (focused.value) colors.accent else colors.line, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), radius, stroke) }
                },
                remember(line, at) { FindFieldLayout(line, at) },
            )
        },
    )
}

/** `type="search" autocapitalize="off" spellcheck="false" enterkeyhint="search"` */
private val FindKeyboard = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search)

/** The text between the paddings and the border, less the room of the browser's cancel button, which is there with and without a text. */
private class FindFieldLayout(private val line: Dp, private val at: SubPixel) : FillsWidth() {
    private fun Density.before() = line.roundToPx() + BitikDimens.Viewer.findFieldPaddingH.toPx()
    private fun Density.sides() = 2 * before() + (CANCEL_BEFORE + CANCEL_AFTER).toPx() + cancelSize()

    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = each(things[0]) + sides()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val width = constraints.maxWidth
        val text = measurables[0].measure(Constraints.fixedWidth(floor(width - sides() + .01f).toInt().coerceAtLeast(0)))
        val height = maxOf(constraints.minHeight, text.height + 2 * line.roundToPx())
        // the cross and what a finger may hit round it: to the field's edges, and as far on the side of the text
        val crossEnd = before() + CANCEL_AFTER.toPx()
        val cancel = measurables.getOrNull(1)?.measure(Constraints.fixed((cancelSize() + 2 * crossEnd).roundToInt().coerceAtMost(width), height))
        return layout(width, height) {
            // by its exact place from left to right, 75.5 px and not 76: a text that is cut off is cut at the same place of its letters then
            val left = at.x + before()
            text.placeRelativeWithLayer(left.roundToInt(), (at.y + (height - text.height) / 2f).roundToInt()) { translationX = left - left.roundToInt() }
            cancel?.placeRelative(width - cancel.width, 0)
        }
    }

    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = measurables[0].minIntrinsicHeight(Constraints.Infinity) + 2 * line.roundToPx()
    override fun androidx.compose.ui.layout.IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = minIntrinsicHeight(measurables, width)
}

/**
 * The small cross that Chromium itself puts into an `<input type="search">` while it has the focus and a text: a tap empties the field. The
 * page has no rule for it, so it is the browser's own picture, blue in the light theme and white in the dark one, and 21 pixels large at
 * most, which are 8 dp and less. It is drawn like that. What a finger may hit round it is larger here, and a screen reader is told what it
 * is, which the browser does not do. The keyboard passes it by, as in the browser.
 */
@Composable
private fun Cancel(label: String, focused: State<Boolean>, onClick: () -> Unit) {
    val dark = BitikTheme.colors.isDark
    // without the focus it is not there: a tap on its place goes to the field. Drawn by the state itself, so that the first frame has it
    val press = if (focused.value) Modifier.focusProperties { canFocus = false }.semantics { contentDescription = label }.clickable(null, BitikPress.none, role = Role.Button, onClick = onClick) else Modifier
    Spacer(press.drawBehind { if (focused.value) cancelCross(dark) })
}

private val CANCEL_BEFORE = 1.dp
private val CANCEL_AFTER = 3.dp

/** Chromium's own rule, in device pixels: 9 at a font of 13, 21 at most. */
internal fun Density.cancelSize(): Int = min(21f, 9 * BitikType.body.fontSize.toPx() / 13).roundToInt()

/** Two bars across each other in the middle of what a finger may hit; measured in Chromium's picture of 21 pixels. */
private fun DrawScope.cancelCross(dark: Boolean) {
    val large = cancelSize().toFloat()
    val left = ((size.width - large) / 2).roundToInt().toFloat()
    val top = ((size.height - large) / 2).roundToInt().toFloat()
    val brush = if (dark) SolidColor(Color.White) else Brush.verticalGradient(*CANCEL_BLUE, startY = top, endY = top + large)
    val from = large * CANCEL_END
    val to = large - from
    drawLine(brush, Offset(left + from, top + from), Offset(left + to, top + to), large * CANCEL_BAR)
    drawLine(brush, Offset(left + to, top + from), Offset(left + from, top + to), large * CANCEL_BAR)
}

/** Where the middle of a bar ends, and how thick it is, as parts of the picture's size. */
private const val CANCEL_END = 1.85f / 21
private const val CANCEL_BAR = 5f / 21
private val CANCEL_BLUE = arrayOf(0f to Color(0xFF417CBF), .2f to Color(0xFF3F70B6), .4f to Color(0xFF3D67AC), .55f to Color(0xFF395FA0), .7f to Color(0xFF31538E), .85f to Color(0xFF29497E), 1f to Color(0xFF224172))
