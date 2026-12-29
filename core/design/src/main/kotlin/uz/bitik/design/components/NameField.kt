package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Constraints
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.browserAscent
import uz.bitik.design.icons.BitikIcons

/** `TITLE_MAX`: how long a favourite's name may be */
const val NAME_MAX = 80

/**
 * The text field for a favourite's name, `.vd-in` with its button to clear it, and the caption above it (`.vd-field`).
 *
 * As on the web: the first time it gets the focus the whole name is selected, so typing replaces it; the button is there
 * only while there is text, empties the field and puts the cursor in it; without the focus a long name ends in "…", with it
 * the text scrolls. The border says that it has the focus; there is no ring.
 *
 * @param label what the field is for ("Nomi"). With [caption] false only a screen reader gets it
 * @param clearLabel says what the button does ("Tozalaş"): it has only an icon
 * @param placeholder stands in the empty field, focused or not
 * @param maxLength in UTF-16 units; of a longer text that is put in, only its beginning is taken
 * @param onDone the "done" key of the keyboard
 */
@Composable
fun NameField(
    state: TextFieldState,
    label: String,
    clearLabel: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    caption: Boolean = true,
    maxLength: Int = NAME_MAX,
    onDone: () -> Unit = {},
    interactionSource: MutableInteractionSource? = null,
) {
    val colors = BitikTheme.colors
    val typed = remember(maxLength) { CutToLength(maxLength) }
    DialogField(state, label, modifier, if (colors.isDark) DarkText else LightText, typed, NameKeyboard, placeholder, caption, onDone, interactionSource = interactionSource, clear = clearLabel)
}

/**
 * `.vd-field input` with its caption: the field of every dialog of the viewer ([NameField], [PageDialog]). Its whole text is selected when it
 * gets the focus for the first time.
 *
 * @param textStyle with the colour of the text in it: the field takes that only as a part of the style
 * @param clear what the button in the field that empties it is called; null: it has none
 * @param wrong what is in it cannot be taken: the border says so, with the focus too (`[aria-invalid="true"]`)
 */
@Composable
internal fun DialogField(
    state: TextFieldState,
    label: String,
    modifier: Modifier,
    textStyle: TextStyle,
    typed: InputTransformation,
    keyboard: KeyboardOptions,
    placeholder: String = "",
    caption: Boolean = true,
    onDone: () -> Unit = {},
    wrong: Boolean = false,
    interactionSource: MutableInteractionSource? = null,
    clear: String? = null,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val colors = BitikTheme.colors
    val focused = remember(source) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(state, focused) {
        snapshotFlow { focused.value }.first { it }          // a state, not the interaction: that may have come before this effect ran
        // Only now: a tap first gives the focus and then puts the cursor under the finger, both before the next frame. Selected any
        // earlier, the text would be deselected by the same tap.
        withFrameNanos { }
        state.edit { selectAll() }
    }
    val scroll = rememberScrollState()
    // Without the focus the beginning of the name is what is seen (see FieldBox), as a browser scrolls back to it. The hidden
    // text has to stand at the same place: otherwise a tap would put the cursor beside another letter than the one under the finger.
    LaunchedEffect(scroll, focused) { snapshotFlow { focused.value }.collect { if (!it) scroll.scrollTo(0) } }
    val told = remember { ExactHeight() }
    val fieldAt = remember { SubPixel() }
    BasicTextField(
        state, modifier.inPixelRows(told).then(WatchFocus(source, focused)).focusRequester(focus).fillMaxWidth(),
        inputTransformation = typed,
        textStyle = textStyle.browserAscent(),
        keyboardOptions = keyboard,
        onKeyboardAction = { onDone() },
        lineLimits = TextFieldLineLimits.SingleLine,
        interactionSource = source,
        scrollState = scroll,
        cursorBrush = remember(colors) { SolidColor(colors.caret) },
        // the caption is inside, like the text in a <label>: a tap on it goes to the field, a screen reader reads it with the field
        decorator = { inner ->
            // `.vd-field{gap:6px}`: the caption, 6 dp, the field. Added before they are rounded (6 dp are 19.5 px at 3.25), and said to the
            // dialog with the fraction: a Column made the field, and all that stands under it, half a pixel lower.
            Layout(
                {
                    if (caption) WrappingText(label, BitikTheme.type.secondary, color = colors.muted)
                    FieldBox(state, focused, placeholder, inner, fieldAt, textStyle, wrong, clear) { state.clearText(); focus.requestFocus() }
                },
                if (caption) Modifier else Modifier.semantics { contentDescription = label },
            ) { measurables, constraints ->
                val free = constraints.copy(minHeight = 0)
                val name = if (measurables.size == 2) measurables[0].measure(free) else null
                val under = if (name == null) 0f else name.height + BitikSpace.gap6.toPx()
                // Where the field really begins: from where the dialog says this begins (PixelRows), and the caption and gap above it. Said
                // before the field is measured, or its button is put where that was the last time, and jumps a frame later.
                val top = told.begins + under
                fieldAt.set(0f, 0, top, top.roundToInt())
                val field = measurables.last().measure(free)
                val height = (under + field.height).roundToInt()
                told.tell(under + field.height, height)
                layout(max(name?.width ?: 0, field.width), height) { name?.placeRelative(0, 0); field.placeRelative(0, top.roundToInt()) }
            }
        },
    )
}

@Composable
private fun FieldBox(state: TextFieldState, focused: State<Boolean>, placeholder: String, inner: @Composable () -> Unit, at: SubPixel, style: TextStyle, wrong: Boolean, clear: String?, onClear: () -> Unit) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.input
    val sizes = BitikDimens.dialog
    val line = BitikTheme.hairline
    val empty = state.text.isEmpty()
    val room = remember { ExactRoom() }
    val field = LocalExactWidth.current
    Layout(
        content = {
            Box(propagateMinConstraints = true) {
                if (empty) CutText(placeholder, style, color = Placeholder, room = room, typed = true)
                // A text field of Compose cannot end in "…" (`text-overflow`). While the focus is elsewhere, a plain text is drawn in
                // place of the field's own, which stays where it is for the tap and for the screen reader.
                Box(Modifier.drawWithContent { if (focused.value) drawContent() }) { inner() }
                if (!empty) CutText(state.text.toString(), style, Modifier.drawWithContent { if (!focused.value) drawContent() }.clearAndSetSemantics { }, room = room, typed = true)
            }
            if (!empty && clear != null) IconButton(BitikIcons.X, clear, onClear, kind = IconButtonKind.InField)
        },
        modifier = Modifier.fillMaxWidth().background(colors.desk, shape).drawWithCache {
            // Modifier.border, but its colour is read while drawing
            val w = line.roundToPx().toFloat()
            val radius = CornerRadius(shape.topStart.toPx(size, this) - w / 2)
            val stroke = Stroke(w)
            onDrawBehind { drawRoundRect(if (wrong) colors.danger else if (focused.value) colors.accent else colors.line, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), radius, stroke) }
        },
    ) { measurables, given ->
        // The text between the paddings and the border: 48.5 px and 152.5 are 201 of the field, and as two paddings, rounded each by
        // itself, they were 200, and one more letter had room before the "…" than on the web.
        // (The border in whole pixels, as it is: its dp are a hair less, and that hair let one more letter in at 200 % on a 360 dp phone.)
        val before = sizes.fieldPaddingH.toPx() + line.roundToPx()
        val sides = before + (if (clear != null) sizes.fieldPaddingEndWithClear else sizes.fieldPaddingH).toPx() + line.roundToPx()
        val constraints = given.bounded { measurables[0].maxIntrinsicWidth(Constraints.Infinity) + sides }
        room.px = field.or(constraints.maxWidth) - sides
        val wide = floor(constraints.maxWidth - sides + .01f).toInt().coerceAtLeast(0)
        val texts = measurables[0].measure(Constraints(minWidth = wide, maxWidth = wide, maxHeight = constraints.maxHeight))
        val button = measurables.getOrNull(1)?.measure(Constraints())
        // 48 dp, more only if the text itself is higher (larger text)
        val height = maxOf(sizes.fieldHeight.roundToPx(), texts.height)
        // `.vd-clr{right:2px;top:2px}`: from the field's edges, added before they are rounded. 2 dp are 6.5 px at 3.25 px per dp, and as a
        // padding of 7 px they put the button a pixel to the left. From where the field really begins ([at]): in a dialog that is often
        // half a pixel before the pixel it was put on.
        val inset = sizes.fieldClearInset.toPx()
        val buttonTop = (at.y + inset).roundToInt()
        val textTop = (at.y + (height - texts.height) / 2f).roundToInt()
        layout(constraints.maxWidth, height) {
            texts.placeRelative(before.roundToInt(), textTop)
            button?.placeRelative((constraints.maxWidth - inset - IconButtonKind.InField.size.toPx()).roundToInt(), buttonTop)
        }
    }
}

/**
 * Puts into [focused] whether the field has the focus. Not `collectIsFocusedAsState`: that one makes an effect and a
 * recomposition out of it, while here only drawing depends on it, and the first frame is already right.
 */
internal data class WatchFocus(val source: InteractionSource, val focused: MutableState<Boolean>) : ModifierNodeElement<WatchFocusNode>() {
    override fun create() = WatchFocusNode(source, focused)
    override fun update(node: WatchFocusNode) = node.watch(source, focused)
}

internal class WatchFocusNode(private var source: InteractionSource, private var focused: MutableState<Boolean>) : Modifier.Node() {
    private var job: Job? = null

    fun watch(source: InteractionSource, focused: MutableState<Boolean>) { this.source = source; this.focused = focused; start() }

    override fun onAttach() = start()

    private fun start() {
        job?.cancel()
        val focused = focused
        // undispatched: listening from this moment on, not from the next frame
        job = coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            source.interactions.collect { if (it is FocusInteraction) focused.value = it is FocusInteraction.Focus }
        }
    }
}

/** `enterkeyhint="done" autocapitalize="sentences" autocomplete="off"` */
private val NameKeyboard = KeyboardOptions(KeyboardCapitalization.Sentences, autoCorrectEnabled = false, imeAction = ImeAction.Done)
// the field takes its colour only as a part of the style; made once per theme
private val LightText = BitikType.field.copy(color = BitikColors.Light.ink)
private val DarkText = BitikType.field.copy(color = BitikColors.Dark.ink)

/** The CSS gives this field's placeholder no colour, so it has the browser's own, in both themes. ComponentsTest watches the CSS. */
internal val Placeholder = Color(0xFF757575)

/** `maxlength`: takes from what was just put in as much as there is room for, and never touches what was there before. */
internal class CutToLength(private val max: Int) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        var i = changes.changeCount - 1
        while (length > max && i >= 0) {
            val put = changes.getRange(i--)
            val keep = keptOf(asCharSequence().subSequence(put.min, put.max), length - max)
            replace(put.min + keep, put.max, "")
        }
    }
}

/** How much of the text [put] in is left when at least [tooMany] signs of it have to go. A pair of surrogates is not split. */
internal fun keptOf(put: CharSequence, tooMany: Int): Int {
    val keep = (put.length - tooMany).coerceAtLeast(0)
    return if (keep in 1 until put.length && put[keep - 1].isHighSurrogate() && put[keep].isLowSurrogate()) keep - 1 else keep
}
