package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import uz.bitik.design.BitikDialog
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.bitikShadow

/** `.dlg-back`: a window over the whole screen, [content] at its place in it, [margin] from the edges. A tap beside the content closes. */
@Composable
internal fun DialogStage(onDismissRequest: () -> Unit, place: Alignment, margin: Dp, content: @Composable () -> Unit) = BitikDialog(onDismissRequest) {
    val dismiss by rememberUpdatedState(onDismissRequest)
    Box(Modifier.fillMaxSize()) {
        // Filling the window, the content leaves no "outside" for Compose's own dismissal. Silent: a screen reader has Back
        Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { dismiss() } })
        Box(Modifier.align(place).padding(margin).pointerInput(Unit) { }) { content() }          // a tap on the content stops here
    }
}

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
fun TitledDialog(title: String, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) = BitikDialog(onDismissRequest) {
    BoxWithConstraints {
        val room = DialogRoom.of(maxHeight)
        val dismiss by rememberUpdatedState(onDismissRequest)
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { dismiss() } })
        Box(Modifier.align(Alignment.Center).padding(room.margin).pointerInput(Unit) { }) { DialogPanel(title, Modifier, room, content) }
    }
}

/** The panel of [TitledDialog] without the window and the dimmed screen: `.dlg.vdlg`. */
@Composable
fun DialogPanel(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = DialogPanel(title, modifier, DialogRoom.Usual, content)

@Composable
private fun DialogPanel(title: String, modifier: Modifier, room: DialogRoom, content: @Composable ColumnScope.() -> Unit) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.dialog
    Column(
        modifier.semantics { paneTitle = title }.widthIn(max = BitikDimens.dialog.maxWidth).fillMaxWidth()
            .bitikShadow(BitikTheme.shadows.dialog, shape).background(colors.chrome, shape)
            .clip(shape).verticalScroll(rememberScrollState())          // clip: what scrolls must not show in the corners
            .padding(room.paddingH, room.paddingV),
        Arrangement.spacedBy(room.gap),
    ) {
        BitikText(title, BitikTheme.type.dialogTitle, Modifier.semantics { heading() })
        content()
    }
}

/** The last line of a dialog, `.vd-acts`: a way out and the thing to do, on the right. Both are as high as the higher one. */
@Composable
fun DialogButtons(cancel: String, onCancel: () -> Unit, confirm: String, onConfirm: () -> Unit, modifier: Modifier = Modifier) =
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), Buttons) {
        SecondaryButton(cancel, onCancel, Modifier.dialogButton().fillMaxHeight())
        PrimaryButton(confirm, onConfirm, Modifier.dialogButton().fillMaxHeight())
    }

private val Buttons = Arrangement.spacedBy(BitikSpace.gap8, Alignment.End)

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
    BitikText(words.hint, HintText.wholePixelLines(), color = BitikTheme.colors.muted)
    DialogButtons(words.cancel, onCancel, words.save, save)
}
