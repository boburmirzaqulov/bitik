package uz.bitik.design

import android.os.Build
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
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
 * [fontScale] is the phone's font size and follows it by itself. Give a number only to pin it, in a preview or a test: text is then
 * as large as on a phone set to that number. A theme inside another one goes on with the outer one's, pinned or not.
 * The sizes are the phone's own, which Compose's are not on every version of Android: see [phoneDensity]. What grows with the text
 * and what does not is in `core/design/README.md`.
 * Dialogs and popups: [BitikDialog] and [BitikPopup], which carry the theme into their window.
 *
 * It also replaces what Compose does by itself without Material: a pressed `clickable` turns 30 % black (here nothing:
 * see [BitikPress]), and selected text is blue. The cursor of a text field cannot be set from here:
 * see [BitikColors.caret].
 */
@Composable
fun BitikTheme(dark: Boolean, fontScale: Float = LocalDensity.current.fontScale, content: @Composable () -> Unit) {
    val density = LocalDensity.current.density
    // The renderer of the previews is no phone, and calls itself Android 13: its pictures show what the newest one does.
    val android = if (LocalInspectionMode.current) Int.MAX_VALUE else Build.VERSION.SDK_INT
    val colors = if (dark) BitikColors.Dark else BitikColors.Light
    CompositionLocalProvider(
        LocalBitikColors provides colors,
        LocalDensity provides remember(density, fontScale) { phoneDensity(density, fontScale, android) },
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
