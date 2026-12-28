package uz.bitik.design

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlin.math.floor

/** The colours of the nearest [BitikTheme]. No default on purpose: a screen without the theme must not pass unnoticed. */
val LocalBitikColors = staticCompositionLocalOf<BitikColors> { error("Wrap the content in BitikTheme { }") }

/**
 * Bitik's look for native screens: the values of the web app's CSS, without Material.
 *
 * [dark] is only applied here. Who decides it (the phone's mode or the user's choice in Settings) is the app's business.
 *
 * [fontScale] is the phone's font size and follows it by itself, unless a number is given: text is then as large as on THIS phone set
 * to that number. The app gives one, the phone's or the size chosen in Settings (`AppPages` of :feature:home); a preview or a test pins one. A theme inside another one goes on with the outer one's, pinned or not.
 * The sizes are the phone's own, which Compose's are not on every phone: the theme asks the phone ([phoneSizes]) and makes Compose
 * convert as it does ([PhoneText]). What grows with the text and what does not is in `core/design/README.md`.
 * Dialogs and popups: [BitikDialog] and [BitikPopup], which carry the theme into their window.
 *
 * It also replaces what Compose does by itself without Material: a pressed `clickable` turns 30 % black (here nothing:
 * see [BitikPress]), and selected text is blue. The cursor of a text field cannot be set from here:
 * see [BitikColors.caret].
 */
@Composable
fun BitikTheme(dark: Boolean, fontScale: Float = LocalDensity.current.fontScale, content: @Composable () -> Unit) {
    val density = LocalDensity.current.density
    val context = LocalContext.current
    // The renderer of the previews is no phone: it calls itself Android 13 and answers with the table of the Android it was built from
    // (16 today, seen once). It is not asked, so that its pictures do not change with it: they show Compose's own sizes, which are
    // those of Android 15 and later (FontScaleFixtureTest; PreviewsHaveTheNewestSizes in the gallery).
    val preview = LocalInspectionMode.current
    val colors = if (dark) BitikColors.Dark else BitikColors.Light
    val text = remember(density, fontScale, context, preview) {
        if (preview) PhoneText(density, fontScale, android = Int.MAX_VALUE) else PhoneText(density, fontScale) { phoneSizes(context, it) }
    }
    text.hold()          // every time, not once: see there
    CompositionLocalProvider(
        LocalBitikColors provides colors,
        LocalDensity provides text.density,
        LocalIndication provides BitikPress.none,
        LocalTextSelectionColors provides remember(colors) { TextSelectionColors(handleColor = colors.accent, backgroundColor = colors.selection) },
        content = content,
    )
}

/**
 * `BitikTheme.colors.ink`, `BitikTheme.type.body` ... Only the colours depend on the theme; the rest are constants and can
 * also be used outside composition by their own names ([BitikType], [BitikDimens] ...).
 */
object BitikTheme {
    val colors: BitikColors
        @Composable @ReadOnlyComposable get() = LocalBitikColors.current
    /** The CSS's `1px` border as a browser draws it on this screen: `Modifier.border(BitikTheme.hairline, colors.line, shape)`. */
    val hairline: Dp
        @Composable @ReadOnlyComposable get() = LocalDensity.current.cssBorder(BitikDimens.hairline)
    val type: BitikType get() = BitikType
    val space: BitikSpace get() = BitikSpace
    val dimens: BitikDimens get() = BitikDimens
    val shapes: BitikShapes get() = BitikShapes
    val shadows: BitikShadows get() = BitikShadows
    val motion: BitikMotion get() = BitikMotion
    val opacity: BitikOpacity get() = BitikOpacity
}

/**
 * The width of a CSS border (or outline) on this screen. A browser rounds it DOWN to whole device pixels, but never to
 * none; Compose rounds up. At density 2.625 `1px` is 2 pixels on the web and `1.dp` is 3 here.
 */
fun Density.cssBorder(width: Dp): Dp {
    val px = floor(width.toPx()).coerceAtLeast(1f)
    return ((px - .01f) / density).let(::Dp)        // a hair less: back in pixels it must not be rounded up to one more
}
