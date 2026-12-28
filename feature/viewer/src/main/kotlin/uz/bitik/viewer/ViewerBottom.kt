package uz.bitik.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import uz.bitik.design.BitikDimens
import uz.bitik.design.components.LocalToasts
import uz.bitik.design.components.PagePill
import uz.bitik.design.components.ToastHost
import uz.bitik.design.components.ToastState
import uz.bitik.i18n.Lang
import uz.bitik.rules.viewer.Viewer
import uz.bitik.rules.viewer.ViewerState

/**
 * What lies over the document at its lower edge, the page counter and the toasts, and the windows that open over all of it ([ViewerWindows]), which show the toasts above themselves.
 * It fills the place that it is given, which is the document's; a finger that comes down where nothing is drawn goes through to the document.
 *
 * @param bars false: only the windows and the toasts are native here, the counter is the page's (a file that another app sent)
 * @param insets what of its place the phone's bars, a cutout or the keyboard take; in the app nothing
 */
@Composable
fun ViewerBottom(state: ViewerState, lang: Lang, viewer: Viewer<*>, modifier: Modifier = Modifier, bars: Boolean = true, insets: WindowInsets = NO_ROOM) {
    val toasts = remember { ToastState() }
    // Not in an effect: that comes a frame later, and the pictures of the previews have only one.
    val toast = state.toast
    val since = remember(toast?.no) { TimeSource.Monotonic.markNow() }
    // in another language it is said again, for what is left of its time
    remember(toast?.no, lang) {
        if (toast == null) toasts.hide()
        else toasts.show(toast.said.text(lang), if (toast.hasUndo) lang.say("Qaytariş") else null, (toast.ms - since.elapsedNow().inWholeMilliseconds).coerceAtLeast(0), wide = toast.isWide, onGone = { viewer.toastIsOver(toast.no) }) { viewer.undo(toast.no) }
        toast?.no          // lint: something has to be remembered
    }
    CompositionLocalProvider(LocalToasts provides toasts) {
        Box(modifier.fillMaxSize()) {
            if (bars) Box(Modifier.fillMaxSize().windowInsetsPadding(insets).documentKeys(viewer)) { key(state.d) { Pages(state, lang, viewer) } }
            ViewerWindows(state, lang, viewer)
            Box(Modifier.fillMaxSize().windowInsetsPadding(insets)) { ToastHost(toasts) }
        }
    }
}

/** `PILL_MS` of the web */
private const val PAGES_SEEN_MS = 2500L

/** "7 / 12": there for a while each time the reader comes to another place, and after a tap, which opens "Sahifaga ötiş". */
@Composable
private fun BoxScope.Pages(state: ViewerState, lang: Lang, viewer: Viewer<*>) {
    val pages = state.facts?.pages ?: 0
    if (pages == 0) return
    var taps by remember { mutableIntStateOf(0) }
    val times = state.page.moves + taps
    var isSeen by remember { mutableStateOf(times > 0) }
    LaunchedEffect(times) { if (times > 0) { isSeen = true; delay(PAGES_SEEN_MS); isSeen = false } }
    PagePill(
        pagesOf(state), lang.say("{p}-sahifa, jami {n}. Sahifaga ötiş", "p" to state.page.no, "n" to pages), { taps++; viewer.openPage() },
        Modifier.align(Alignment.BottomCenter).padding(bottom = BitikDimens.viewer.pageCounterBottom), visible = isSeen,
    )
}
