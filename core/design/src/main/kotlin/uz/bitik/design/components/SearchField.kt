package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hintText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons

/**
 * The search field of the home page (`.h-field`): a quiet filled field, a ring round it while it has the focus, and a
 * button that empties it while there is something in it (spaces count, as on the web). A tap on the magnifier or between
 * the parts also puts the cursor into the field.
 *
 * @param state the text. The web searches at every change of it and trims it itself
 * @param placeholder shown while the field is empty; larger text that does not fit ends in "…"
 * @param clearLabel what a screen reader says about the button that empties the field
 * @param label what a screen reader says about the field (`aria-label`); on the web the same words as the placeholder
 * @param onSearch the keyboard's search key. The field has let go of the focus by then, as on the web: the keyboard goes and the results stay
 * @param interactionSource tells the screen about the focus: the floating buttons step aside for it
 */
@Composable
fun SearchField(
    state: TextFieldState,
    placeholder: String,
    clearLabel: String,
    modifier: Modifier = Modifier,
    label: String = placeholder,
    onSearch: () -> Unit = {},
    interactionSource: MutableInteractionSource? = null,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val colors = BitikTheme.colors
    val dimens = BitikTheme.dimens
    val shape = BitikTheme.shapes.searchField
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val empty by remember(state) { derivedStateOf { state.text.isEmpty() } }          // not recomposed at every letter
    Row(
        modifier.background(colors.field, shape).fieldFocusRing(shape, source),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            state,
            Modifier.weight(1f).focusRequester(focus).semantics { hintText = label },
            // autocapitalize="off" spellcheck="false" enterkeyhint="search"
            keyboardOptions = SearchKeyboard,
            onKeyboardAction = { focusManager.clearFocus(); onSearch() },
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = remember(colors) { BitikTheme.type.large.copy(color = colors.ink) },
            interactionSource = source,
            cursorBrush = remember(colors) { SolidColor(colors.caret) },
            decorator = { input ->
                // the whole row is inside the text field, so a tap anywhere on it is a tap on the field (the web's <label>)
                Row(
                    Modifier.heightIn(min = dimens.home.searchHeight).padding(start = dimens.home.searchPaddingStart, end = if (empty) 0.dp else BitikTheme.space.gap8),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BitikIcon(BitikIcons.HomeSearch, tint = colors.fieldInk, size = dimens.icon.small)
                    Box(Modifier.weight(1f).padding(start = BitikTheme.space.gap8), Alignment.CenterStart) {
                        // silent: the field's hint already says it
                        if (empty) BitikText(placeholder, BitikTheme.type.large, Modifier.clearAndSetSemantics {}, colors.fieldInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        input()
                    }
                }
            },
        )
        if (!empty) IconButton(BitikIcons.HomeClear, clearLabel, onClick = { state.clearText(); focus.requestFocus() }, kind = IconButtonKind.InSearch)
    }
}

private val SearchKeyboard = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search)
