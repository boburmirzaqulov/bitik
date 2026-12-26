package uz.bitik.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import uz.bitik.design.components.LocalToasts
import uz.bitik.design.components.ToastHost
import uz.bitik.design.components.ToastState

/** A message at the bottom, already in the user's language. [id]: another one with the same words is another toast. */
@Immutable
data class AppToast(val id: Long, val text: String, val action: String? = null, val ms: Long = 3000)

sealed interface ToastEvent {
    data class Action(val id: Long) : ToastEvent
    data class Gone(val id: Long) : ToastEvent
}

/**
 * The one place for toasts, over whichever [screen] is shown: [HomeScreen] or [SettingsScreen][uz.bitik.home.settings.SettingsScreen]. A toast has its time once and stays in sight when
 * the screen under it changes, as on the web, where "Qaytariş" can still be tapped in Settings: so no screen has a host of its own, and the
 * toast is in neither's state. The windows that a screen opens show it above themselves.
 *
 * [insets]: as in [HomeScreen].
 */
@Composable
fun AppToasts(toast: AppToast?, onEvent: (ToastEvent) -> Unit, modifier: Modifier = Modifier, insets: WindowInsets = WindowInsets.safeDrawing, screen: @Composable () -> Unit) {
    val say by rememberUpdatedState(onEvent)
    val toasts = remember { ToastState() }
    // Not in an effect: that comes a frame later, and the pictures of the previews have only one.
    remember(toast?.id) {
        if (toast == null) toasts.hide() else toasts.show(toast.text, toast.action, toast.ms, onGone = { say(ToastEvent.Gone(toast.id)) }) { say(ToastEvent.Action(toast.id)) }
        toast?.id          // lint: something has to be remembered
    }
    CompositionLocalProvider(LocalToasts provides toasts) {
        Box(modifier.fillMaxSize()) {
            screen()
            Box(Modifier.fillMaxSize().windowInsetsPadding(insets)) { ToastHost(toasts) }
        }
    }
}
