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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikShadow
import uz.bitik.design.BitikTheme
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words
import kotlin.math.ceil
import kotlin.math.roundToInt

// What a preview needs to be compared with the web app by tests/parity (its README has the whole workflow).
//
// The preview of a target is a function named after it (btn-primary -> BtnPrimary) in this package, with @PreviewTest and
// the annotations below. A preview's name is the variant id of tests/parity/targets.js, which is how the pictures are
// found: no dots in it, the render tool cuts file names there. The screen comes from `device`, not from widthDp: the
// picture is then as large as the piece, while the piece is given the width it has on such a phone.

private const val W360 = "spec:width=360dp,height=800dp,dpi=420"
private const val W412 = "spec:width=412dp,height=892dp,dpi=420"
// 3.25 pixels per dp are 520 dpi, which the renderer does not know: it has Android's steps of density and takes the next one, 560
// (3.5). So the screen is asked for at that step, and [Stage] lays the piece out at 3.25 itself ([OnThePhone]).
private const val W394 = "spec:width=394dp,height=790dp,dpi=560"
// 3 pixels per dp, the density of most phones: 480 dpi is one of Android's own steps
private const val W360_3 = "spec:width=360dp,height=800dp,dpi=480"
// a small old phone and a tablet, for whole screens: 320 dpi, 2 pixels per dp
private const val W320 = "spec:width=320dp,height=640dp,dpi=320"
private const val W800 = "spec:width=800dp,height=600dp,dpi=320"
private const val PHONE_WIDTH = 394
private const val PHONE_HEIGHT = 790
private const val PHONE_DENSITY = 3.25f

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
 * The phone's font size at 130 % and at 200 %, where most pieces are arranged in another way. 130 % is compared in every run, 200 %
 * with `--large-text`, and both sizes on the two phones of [ParityPhone] with `--large-text --phone` (README, "Variants"). On every preview with a text in it but the ones for the focus ring;
 * tests/parity/targets.js says for each target without them why it has none (`oneSize`). The sizes are Compose's own table, which is
 * Android 15's and later (`FontScaleFixtureTest`), and the web side is given the same table: `BitikTheme` asks no phone in a preview.
 */
@Preview(name = "w360-light-t130-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 1.3f)
@Preview(name = "w360-dark-t130-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_YES, fontScale = 1.3f)
@Preview(name = "w360-light-t200-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 2f)
@Preview(name = "w360-dark-t200-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_YES, fontScale = 2f)
@Preview(name = "w394d325-light-t130-uz", device = W394, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 1.3f)
@Preview(name = "w394d325-light-t200-uz", device = W394, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 2f)
@Preview(name = "w360d3-light-t130-uz", device = W360_3, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 1.3f)
@Preview(name = "w360d3-light-t200-uz", device = W360_3, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 2f)
annotation class ParityLargeText

/** The phone's font size at 85 %: for the targets that say `small`, among them everything for which the page has rules under `data-text="smaller"`. Always compared. */
@Preview(name = "w360-light-t85-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = .85f)
annotation class ParitySmallText

/**
 * Other densities than the 2.625 px per dp of everything else here: the owner's phone, 394 dp wide at 3.25, where 6 dp are 19.5 px; and
 * 360 dp at 3, the density of most phones, where every whole dp is whole pixels. Compared with `--phone`, on every preview. Only for
 * previews that are a [Stage], and that say no length in pixels of one density.
 */
@Preview(name = "w394d325-light-t100-uz", device = W394, locale = "uz", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w360d3-light-t100-uz", device = W360_3, locale = "uz", uiMode = UI_MODE_NIGHT_NO)
annotation class ParityPhone

/** A whole screen (`screen: true` in targets.js): fewer looks than a piece has, and more widths. */
@Preview(name = "w360-light-t100-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w360-dark-t100-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "w360-light-t130-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 1.3f)
@Preview(name = "w360-light-t200-uz", device = W360, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 2f)
@Preview(name = "w394d325-light-t100-uz", device = W394, locale = "uz", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w394d325-light-t200-uz", device = W394, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 2f)
@Preview(name = "w320d2-light-t100-uz", device = W320, locale = "uz", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w320d2-light-t200-uz", device = W320, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 2f)
@Preview(name = "w800d2-light-t100-uz", device = W800, locale = "uz", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w800d2-light-t200-uz", device = W800, locale = "uz", uiMode = UI_MODE_NIGHT_NO, fontScale = 2f)
annotation class ParityScreen

/** A screen in the other languages whose letters the app's own font has. */
@Preview(name = "w360-light-t100-uzc", device = W360, locale = "b+uz+Cyrl", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w360-light-t100-ru", device = W360, locale = "ru", uiMode = UI_MODE_NIGHT_NO)
@Preview(name = "w360-light-t100-en", device = W360, locale = "en", uiMode = UI_MODE_NIGHT_NO)
annotation class ParityScreenLanguages

/** The app's language code for the preview's locale: uz, uzc (Uzbek in Cyrillic letters), kaa, ru, en. */
@Composable
fun parityLang(): String {
    val l = LocalConfiguration.current.locales[0]
    return if (l.language == "uz" && l.script == "Cyrl") "uzc" else l.language
}

/**
 * How wide the screen is, from its whole pixels: a screen of 394 dp at 3.25 px per dp has 1281 of them, which are 394.15 dp, and that is
 * what the browser lays its page out in. `screenWidthDp` is a whole number of dp, 0.5 px less: a cover came out a pixel lower than
 * the web's with it. A real screen asks its window in the same way (`LocalWindowInfo.containerSize`), never the configuration.
 */
@Composable
internal fun screenWidth(): Dp = with(stageDensity()) { ((LocalConfiguration.current.screenWidthDp * this).roundToInt() / this).dp }

/** Pixels per dp inside of a [Stage], also for what is counted outside of it ([OnThePhone]). */
@Composable
internal fun stageDensity(): Float = if (LocalConfiguration.current.screenWidthDp == PHONE_WIDTH) PHONE_DENSITY else LocalDensity.current.density

/**
 * Puts a piece where the web capture has it: on the colour [behind] it, no wider than the screen without its two
 * [gutter]s, with [room] around it for its shadow (`behind` and `bleedDp` in the spec sheet).
 */
@Composable
fun ParityStage(behind: Color, gutter: Dp = 0.dp, room: PaddingValues = PaddingValues(), content: @Composable () -> Unit) {
    // from the configuration, not from the constraints: the renderer lays a preview out twice, and the second time the
    // constraints are the size it found the first time
    val widest = screenWidth() - gutter * 2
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
    OnThePhone { BitikTheme(dark = isSystemInDarkTheme()) { ParityStage(BitikTheme.colors.behind(), gutter, room, content) } }

/**
 * In the preview of the owner's phone ([ParityPhone]): its density, and a window of its size in those pixels (the viewer's bar asks
 * for the window's width), and no more room than its screen is wide. Everything inside counts its lengths with these; the picture is as
 * large as the piece, so the renderer's own, coarser screen does not show.
 */
@Composable
internal fun OnThePhone(content: @Composable () -> Unit) {
    if (LocalConfiguration.current.screenWidthDp != PHONE_WIDTH) return content()
    val fontScale = LocalDensity.current.fontScale
    val window = LocalWindowInfo.current
    CompositionLocalProvider(
        LocalDensity provides remember(fontScale) { Density(PHONE_DENSITY, fontScale) },
        LocalWindowInfo provides remember(window) { object : WindowInfo by window { override val containerSize = IntSize((PHONE_WIDTH * PHONE_DENSITY).roundToInt(), (PHONE_HEIGHT * PHONE_DENSITY).roundToInt()) } },
    ) { Box(Modifier.widthIn(max = PHONE_WIDTH.dp)) { content() } }          // a piece that fills the screen: the phone's, not the renderer's wider one
}

/**
 * What the capture leaves around a piece for its [shadow]: as far as the shadow reaches, three sigmas of its blur and the way it is
 * moved, in whole dp (`reach` in tests/parity/lib/sheet.js), which the capture turns into pixels side by side. Said in dp, not as the
 * `bleedDp` of a spec sheet: those are the pixels of a 2.625 screen, and at another density they come to other pixels (25.14 dp
 * for 25 gave 82 px at 3.25, where the capture has 81).
 */
internal fun shadowRoom(shadow: BitikShadow): PaddingValues {
    val reach = shadow.blur.value * 1.5f
    val up = ceil(reach - shadow.y.value).dp
    val down = ceil(reach + shadow.y.value).dp
    return PaddingValues(ceil(reach).dp, up, ceil(reach).dp, down)
}

/** What the capture leaves round a piece for the keyboard's focus ring: 5 dp (13 pixels at 2.625, of which the ring needs 10), turned into pixels as the capture does. */
internal val RingRoom = PaddingValues(5.dp)
