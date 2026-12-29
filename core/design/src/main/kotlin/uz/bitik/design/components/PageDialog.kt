package uz.bitik.design.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.then
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType

/**
 * The words of [PageDialog], in the language of the interface and with their numbers: [label] "Sahifa raqami (1–17)", [wrong] "1 dan 17 gaça
 * raqam yozing."
 */
@Immutable
data class PageDialogWords(val title: String, val label: String, val wrong: String, val cancel: String, val go: String)

/** `maxlength` of the web's field */
private const val PAGE_DIGITS = 6

/** The page that is written there, if it is one of [pages]: digits and nothing else, spaces around them aside. */
internal fun pageOf(text: CharSequence, pages: Int): Int? = text.trim().takeIf { it.length in 1..PAGE_DIGITS && it.all { c -> c in '0'..'9' } }?.toString()?.toInt()?.takeIf { it in 1..pages }

/**
 * Asks for a page of the open document, `askPage()`. [page] is the one that is seen now and stands in the field, which has the focus, all of it
 * selected: typing replaces it. [onGo] gets a page from 1 to [pages], from the button and from the keyboard. Anything else does not go
 * there: the dialog says what is allowed ([PageDialogWords.wrong]) until the text is changed, and selects what is written.
 * [onCancel] is every way out without a page: the button, Back, a tap beside the dialog. Neither closes it.
 */
@Composable
fun PageDialog(words: PageDialogWords, page: Int, pages: Int, onCancel: () -> Unit, onGo: (Int) -> Unit) {
    TitledDialog(words.title, onCancel) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        PageDialogContent(words, remember { TextFieldState(page.toString()) }, pages, onCancel, onGo, focus = focus)
    }
}

/** What stands in [PageDialog] under the title; for a [DialogPanel]. [wrong]: it begins with the message, as after a number that is none of the pages. */
@Composable
fun PageDialogContent(
    words: PageDialogWords, state: TextFieldState, pages: Int, onCancel: () -> Unit, onGo: (Int) -> Unit,
    wrong: Boolean = false, focus: FocusRequester = remember { FocusRequester() }, interactionSource: MutableInteractionSource? = null,
) {
    var refused by remember { mutableStateOf(wrong) }
    val go = {
        val page = pageOf(state.text, pages)
        if (page != null) onGo(page) else { refused = true; focus.requestFocus(); state.edit { selectAll() } }
    }
    // the message goes with the first change of the text, as the web's does with an `input`: not when only the cursor moves, which comes here too. By the letters: the
    // buffer is no String and equals nothing but itself
    val typed = remember { CutToLength(PAGE_DIGITS).then(InputTransformation { if (!asCharSequence().contentEquals(originalText)) refused = false }) }
    DialogField(
        state, words.label, Modifier.focusRequester(focus).then(if (refused) Modifier.semantics { error(words.wrong) } else Modifier),
        if (BitikTheme.colors.isDark) DarkNumber else LightNumber, typed, PageKeyboard, onDone = go, wrong = refused, interactionSource = interactionSource,
    )
    if (refused) WrappingText(words.wrong, ErrorText.wholePixelLines(), Modifier.browserLines(ErrorText), color = BitikTheme.colors.danger)
    DialogButtons(words.cancel, onCancel, words.go, go)
}

/** `inputmode="numeric" enterkeyhint="go" autocomplete="off"` */
private val PageKeyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Number, imeAction = ImeAction.Go)
/** `.vd-err`: letters of 13.5 px in the lines of `.dlg p`, 1.45 of that */
private val ErrorText = BitikType.dialogText.copy(fontSize = BitikType.small.fontSize)
private val LightNumber = BitikType.fieldNumeric.copy(color = BitikColors.Light.ink)
private val DarkNumber = BitikType.fieldNumeric.copy(color = BitikColors.Dark.ink)
