package uz.bitik.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** The colours of the nearest [BitikTheme]. No default on purpose: a screen without the theme must not pass unnoticed. */
val LocalBitikColors = staticCompositionLocalOf<BitikColors> { error("Wrap the content in BitikTheme { }") }

/**
 * Bitik's look for native screens: the values of the web app's CSS, without Material.
 *
 * [dark] is only applied here. Who decides it (the phone's mode or the user's choice in Settings) is the app's business.
 *
 * [fontScale] is 1 because the web screens ignore the system font size today (see [BitikType]). To let native text follow
 * it, pass `LocalDensity.current.fontScale`: one place to change, and a visible change of the interface.
 * A `Dialog` or `Popup` is a window of its own and starts again from the system's scale: put a BitikTheme inside it too.
 */
@Composable
fun BitikTheme(dark: Boolean, fontScale: Float = 1f, content: @Composable () -> Unit) {
    val density = LocalDensity.current.density
    CompositionLocalProvider(
        LocalBitikColors provides if (dark) BitikColors.Dark else BitikColors.Light,
        LocalDensity provides remember(density, fontScale) { Density(density, fontScale) },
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
    val type: BitikType get() = BitikType
    val space: BitikSpace get() = BitikSpace
    val dimens: BitikDimens get() = BitikDimens
    val shapes: BitikShapes get() = BitikShapes
    val shadows: BitikShadows get() = BitikShadows
    val motion: BitikMotion get() = BitikMotion
    val opacity: BitikOpacity get() = BitikOpacity
}
