package uz.bitik.gallery.parity

import android.content.res.Configuration.UI_MODE_NIGHT_NO
import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikTheme
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

// What a preview needs to be compared with the web app by tests/parity (its README has the whole workflow).
//
// The preview of a target is a function named after it (btn-primary -> BtnPrimary) in this package, with @PreviewTest and
// the annotations below. A preview's name is the variant id of tests/parity/targets.js, which is how the pictures are
// found: no dots in it, the render tool cuts file names there. The screen comes from `device`, not from widthDp: the
// picture is then as large as the piece, while the piece is given the width it has on such a phone.

private const val W360 = "spec:width=360dp,height=800dp,dpi=420"
private const val W412 = "spec:width=412dp,height=892dp,dpi=420"

/** Uzbek, a 360 dp phone, light and dark. */
@Preview(name = "w360-light-t100-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w360-dark-t100-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_YES)
annotation class Parity360

/** The same on a 412 dp phone. Every target is expected at both widths. */
@Preview(name = "w412-light-t100-uz", device = W412, locale = "uz", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w412-dark-t100-uz", device = W412, locale = "uz", uiMode = UI_MODE_NIGHT_YES)
annotation class Parity412

/** The other languages: for the targets that list them (`langs`). In the preview [parityLang] says which one it is. */
@Preview(name = "w360-light-t100-uzc", device = W360, locale = "b+uz+Cyrl", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w360-light-t100-kaa", device = W360, locale = "kaa", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w360-light-t100-ru", device = W360, locale = "ru", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w360-light-t100-en", device = W360, locale = "en", uiMode = UI_MODE_NIGHT_NO)
annotation class ParityLanguages

/**
 * The phone's font size at 130 %: compared with `--large-text` (README, "Large text"). On every preview with a text in it but the ones
 * for the focus ring. For 200 %, where most pieces are arranged in another way, the same two lines with `t200` and `2f` go here; not
 * before compare.js takes such pictures: without `--large-text` it lets only `-t130-` pass and calls the others a mistake.
 */
@Preview(name = "w360-light-t130-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 1.3f)
@Preview(name = "w360-dark-t130-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_YES, fontScale = 1.3f)
annotation class ParityLargeText

/** The app's language code for the preview's locale: uz, uzc (Uzbek in Cyrillic letters), kaa, ru, en. */
@Composable
fun parityLang(): String {
    val l = LocalConfiguration.current.locales[0]
    return if (l.language == "uz" && l.script == "Cyrl") "uzc" else l.language
}

/**
 * Puts a piece where the web capture has it: on the colour [behind] it, no wider than the screen without its two
 * [gutter]s, with [room] around it for its shadow (`behind` and `bleedDp` in the spec sheet).
 */
@Composable
fun ParityStage(behind: Color, gutter: Dp = 0.dp, room: PaddingValues = PaddingValues(), content: @Composable () -> Unit) {
    // from the configuration, not from the constraints: the renderer lays a preview out twice, and the second time the
    // constraints are the size it found the first time
    val widest = LocalConfiguration.current.screenWidthDp.dp - gutter * 2
    Box(Modifier.background(behind).padding(room)) { Box(Modifier.widthIn(max = widest)) { content() } }
}

/**
 * The renderer takes one frame and nothing can be focused in it: a piece that is given this source hears that it has
 * the focus. One for all previews (a private object of the same name in two files of a package does not compile).
 */
internal object Focused : MutableInteractionSource {
    override val interactions: Flow<Interaction> = flowOf(FocusInteraction.Focus())
    override suspend fun emit(interaction: Interaction) {}
    override fun tryEmit(interaction: Interaction) = true
}

/**
 * A phone that is used with keys: only then can a button have the focus, and only then is the ring of `:focus-visible`
 * drawn. Provide it as LocalInputModeManager around a piece that asks for the focus. One for all previews.
 */
internal object Keys : InputModeManager {
    override val inputMode get() = InputMode.Keyboard
    override fun requestInputMode(inputMode: InputMode) = inputMode == InputMode.Keyboard
}

/** Really gives the focus to what [content] puts the modifier on: it asks as soon as it has a place, which is before the one frame is drawn. */
@Composable
internal fun WithKeys(content: @Composable (focused: Modifier) -> Unit) {
    val here = remember { FocusRequester() }
    CompositionLocalProvider(LocalInputModeManager provides Keys) { content(Modifier.focusRequester(here).onGloballyPositioned { here.requestFocus() }) }
}

/** The app's own words for [source] in the preview's language. */
@Composable
internal fun words(source: String, vararg vars: Pair<String, Any>) = Words.t(source, checkNotNull(Lang.ofCode(parityLang())) { "no language " + parityLang() }, vars.toMap())

/** [ParityStage] in the app's theme, on the colour of it that lies [behind] the piece. */
@Composable
internal fun Stage(behind: BitikColors.() -> Color, gutter: Dp = 0.dp, room: PaddingValues = PaddingValues(), content: @Composable () -> Unit) =
    BitikTheme(dark = isSystemInDarkTheme()) { ParityStage(BitikTheme.colors.behind(), gutter, room, content) }

/** What the capture leaves round a piece for the keyboard's focus ring: 13 pixels, of which the ring needs 10. */
internal val RingRoom = PaddingValues(4.95.dp)
