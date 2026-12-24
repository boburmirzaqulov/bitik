package uz.bitik.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

// Use these and never Compose's own Dialog and Popup: those are windows of their own that start again from the system's
// font size, while the colours do come through. Without the theme inside, text would silently grow with the system setting.

/**
 * A dialog in the theme it is opened from. Its window is as wide as the screen, because the CSS decides the width of a
 * dialog ([BitikDimens.Dialog]), and the screen behind is dimmed as much as [BitikColors.dialogScrim] does.
 */
@Composable
fun BitikDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false, scrimAlpha = BitikTheme.colors.dialogScrim.alpha),
    content: @Composable () -> Unit,
) = Dialog(onDismissRequest, properties, inheritedTheme(content))

/** A popup in the theme it is opened from. */
@Composable
fun BitikPopup(
    positionProvider: PopupPositionProvider,
    onDismissRequest: (() -> Unit)? = null,
    properties: PopupProperties = PopupProperties(),
    content: @Composable () -> Unit,
) = Popup(positionProvider, onDismissRequest, properties, inheritedTheme(content))

@Composable
private fun inheritedTheme(content: @Composable () -> Unit): @Composable () -> Unit {
    val dark = BitikTheme.colors.isDark
    val fontScale = LocalDensity.current.fontScale
    return { BitikTheme(dark, fontScale, content) }
}
