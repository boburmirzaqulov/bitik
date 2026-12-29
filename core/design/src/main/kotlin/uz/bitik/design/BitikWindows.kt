package uz.bitik.design

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import uz.bitik.design.components.ForPreviews

// Use these and never Compose's own Dialog and Popup: those are windows of their own that start again from Compose's density of the
// phone, while the colours do come through. Without the theme inside, text in them would have another size than on the screen below:
// in a preview with a pinned font scale, and on Android up to 14, where Compose's sp are not the phone's (`phoneDensity`).

/**
 * A dialog in the theme it is opened from. Its window is as wide as the screen, because the CSS decides the width of a
 * dialog ([BitikDimens.Dialog]), and the screen behind is dimmed as much as [BitikColors.dialogScrim] does.
 */
@OptIn(ForPreviews::class)
@Composable
fun BitikDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false, scrimAlpha = BitikTheme.colors.dialogScrim.alpha),
    content: @Composable () -> Unit,
) {
    if (LocalDialogsInPlace.current) return InPlace(content)
    val under = LocalView.current
    val isFullScreen = remember { under.hidesBars() }
    Dialog(onDismissRequest, properties, inheritedTheme {
        if (isFullScreen) { val window = (LocalView.current.parent as? DialogWindowProvider)?.window; remember(window) { window?.hideBars(); window } }
        content()
    })
}

// Android shows the bars that the window with the focus wants, and a dialog is a window of its own: over a document in full screen it would bring them back, and the document would move.

@Suppress("DEPRECATION")
private fun View.hidesBars() =
    if (Build.VERSION.SDK_INT >= 30) rootWindowInsets?.isVisible(WindowInsets.Type.statusBars()) == false else rootView.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0

@Suppress("DEPRECATION")
private fun Window.hideBars() {
    if (Build.VERSION.SDK_INT >= 30) insetsController?.run { systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(WindowInsets.Type.systemBars()) }
    else decorView.systemUiVisibility = decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
}

/**
 * Only for the gallery's pictures of a whole screen with a dialog over it. The renderer draws the dialog's window with a shadow that Compose
 * makes invisible on a phone (up to 11 steps darker than the scrim), and as large as the renderer's own screen. So there a dialog lies over what
 * was drawn before it in the same box, dimmed by the same colour.
 */
@ForPreviews
val LocalDialogsInPlace = staticCompositionLocalOf { false }

@Composable
private fun InPlace(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(BitikTheme.colors.dialogScrim)) { content() }

/** A popup in the theme it is opened from. In [LocalDialogsInPlace] it fills the screen, whatever its [positionProvider] says: all of the app's do that, and place what is in them. */
@OptIn(ForPreviews::class)
@Composable
fun BitikPopup(
    positionProvider: PopupPositionProvider,
    onDismissRequest: (() -> Unit)? = null,
    properties: PopupProperties = PopupProperties(),
    content: @Composable () -> Unit,
) = if (LocalDialogsInPlace.current) Box(Modifier.fillMaxSize()) { content() } else Popup(positionProvider, onDismissRequest, properties, inheritedTheme(content))

@Composable
private fun inheritedTheme(content: @Composable () -> Unit): @Composable () -> Unit {
    val dark = BitikTheme.colors.isDark
    val fontScale = LocalDensity.current.fontScale
    return { BitikTheme(dark, fontScale, content) }
}
