package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.icons.BitikIcon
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
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    onDone: () -> Unit = {},
) {
    val colors = BitikTheme.colors
    val focused = remember(interactionSource) { mutableStateOf(false) }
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
    BasicTextField(
        state, modifier.then(WatchFocus(interactionSource, focused)).focusRequester(focus).fillMaxWidth(),
        inputTransformation = remember(maxLength) { CutToLength(maxLength) },
        textStyle = if (colors.isDark) DarkText else LightText,
        keyboardOptions = NameKeyboard,
        onKeyboardAction = { onDone() },
        lineLimits = TextFieldLineLimits.SingleLine,
        interactionSource = interactionSource,
        scrollState = scroll,
        cursorBrush = remember(colors) { SolidColor(colors.caret) },
        // the caption is inside, like the text in a <label>: a tap on it goes to the field, a screen reader reads it with the field
        decorator = { inner ->
            Column(if (caption) Modifier else Modifier.semantics { contentDescription = label }, CaptionGap) {
                if (caption) BitikText(label, BitikTheme.type.secondary, color = colors.muted)
                FieldBox(state, focused, placeholder, inner) { ClearButton(clearLabel) { state.clearText(); focus.requestFocus() } }
            }
        },
    )
}

@Composable
private fun FieldBox(state: TextFieldState, focused: State<Boolean>, placeholder: String, inner: @Composable () -> Unit, clear: @Composable () -> Unit) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.input
    val sizes = BitikDimens.dialog
    val line = BitikTheme.hairline
    val empty = state.text.isEmpty()
    Box(
        Modifier.fillMaxWidth().heightIn(min = sizes.fieldHeight).background(colors.desk, shape).drawWithCache {
            // Modifier.border, but its colour is read while drawing
            val w = line.roundToPx().toFloat()
            val radius = CornerRadius(shape.topStart.toPx(size, this) - w / 2)
            val stroke = Stroke(w)
            onDrawBehind { drawRoundRect(if (focused.value) colors.accent else colors.line, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), radius, stroke) }
        },
        Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().padding(start = sizes.fieldPaddingH + line, end = sizes.fieldPaddingEndWithClear + line)) {
            if (empty) BitikText(placeholder, BitikTheme.type.field, color = Placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // A text field of Compose cannot end in "…" (`text-overflow`). While the focus is elsewhere, a plain text is drawn in
            // place of the field's own, which stays where it is for the tap and for the screen reader.
            Box(Modifier.drawWithContent { if (focused.value) drawContent() }) { inner() }
            if (!empty) BitikText(
                state.text.toString(), BitikTheme.type.field, Modifier.drawWithContent { if (!focused.value) drawContent() }.clearAndSetSemantics { },
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (!empty) Box(Modifier.align(Alignment.CenterEnd).padding(end = sizes.fieldClearInset)) { clear() }
    }
}

/** `.vd-clr`: no look of its own while pressed */
@Composable
private fun ClearButton(label: String, onClick: () -> Unit) =
    Box(Modifier.size(BitikDimens.dialog.fieldClear).webFocusRing(BitikTheme.shapes.iconButton).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }, Alignment.Center) {
        BitikIcon(BitikIcons.X, tint = BitikTheme.colors.muted, size = BitikDimens.icon.clear)
    }

/**
 * Puts into [focused] whether the field has the focus. Not `collectIsFocusedAsState`: that one makes an effect and a
 * recomposition out of it, while here only drawing depends on it, and the first frame is already right.
 */
private data class WatchFocus(val source: InteractionSource, val focused: MutableState<Boolean>) : ModifierNodeElement<WatchFocusNode>() {
    override fun create() = WatchFocusNode(source, focused)
    override fun update(node: WatchFocusNode) = node.watch(source, focused)
}

private class WatchFocusNode(private var source: InteractionSource, private var focused: MutableState<Boolean>) : Modifier.Node() {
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

private val CaptionGap = Arrangement.spacedBy(BitikSpace.gap6)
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
