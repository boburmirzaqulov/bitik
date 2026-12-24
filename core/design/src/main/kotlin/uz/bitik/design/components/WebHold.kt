package uz.bitik.design.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration

/**
 * What a hold needs to feel as on the web (`holdable()`): the web has its own timer of 500 ms besides the phone's setting, and the
 * first of the two counts. Around an element with `onLongClick`; that must also say `hapticFeedbackEnabled = false`, because the web
 * gives another tick than Compose, and from the screen's side.
 */
@Composable
internal fun WebHold(content: @Composable () -> Unit) {
    val phone = LocalViewConfiguration.current
    CompositionLocalProvider(LocalViewConfiguration provides remember(phone) { WebHoldConfiguration(phone) }, content = content)
}

internal class WebHoldConfiguration(phone: ViewConfiguration) : ViewConfiguration by phone {
    override val longPressTimeoutMillis: Long = minOf(phone.longPressTimeoutMillis, 500L)
}
