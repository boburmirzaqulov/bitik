package uz.bitik.home

import android.content.Context
import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.platform.ComposeView
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.ViewerTopBar

/** PROBE, not to be merged: the bar of the viewer alone, to see what Compose costs a file that another app sends. */
object ProbeBar {
    @JvmStatic
    fun make(context: Context): View = ComposeView(context).apply {
        setContent {
            BitikTheme(isSystemInDarkTheme()) {
                ViewerTopBar("PDF", BitikTheme.colors.accent, "qidiruv.pdf", "3 sahifa", "Orqaga", {}, "Yana", {}, insets = WindowInsets(0, 0, 0, 0))
            }
        }
    }
}
