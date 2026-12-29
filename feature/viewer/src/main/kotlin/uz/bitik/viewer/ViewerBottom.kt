package uz.bitik.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import uz.bitik.design.BitikDimens
import uz.bitik.design.components.LocalToasts
import uz.bitik.design.components.HtmlFoot
import uz.bitik.design.components.PagePill
import uz.bitik.design.components.ReaderPill
import uz.bitik.design.components.ReaderView
import uz.bitik.design.components.SheetTabs
import uz.bitik.design.components.TextFoot
import uz.bitik.design.components.ToastHost
import uz.bitik.design.components.ToastState
import uz.bitik.design.components.readerPillMore
import uz.bitik.i18n.Lang
import uz.bitik.rules.viewer.Foot
import uz.bitik.rules.viewer.FootButton
import uz.bitik.rules.viewer.READ_SIZES
import uz.bitik.rules.viewer.ReadMode
import uz.bitik.rules.viewer.Viewer
import uz.bitik.rules.viewer.ViewerState

/**
 * What lies over the document at its lower edge, and the windows that open over all of it ([ViewerWindows]), which show the toasts above themselves. From below: the bar of a text, a web page
 * or a workbook ([ViewerFoot]), above it the page counter or the reading buttons, and over all of them the toasts, which as on the web keep their distance from the edge of the screen and not
 * from the bar. It fills the place that it is given, which is the document's; a finger that comes down where nothing is drawn goes through to the document.
 *
 * @param bars false: only the windows and the toasts are native here, the rest is the page's (a file that another app sent)
 * @param insets what of its place the phone's bars, a cutout or the keyboard take; in the app nothing
 * @param room hears how high the bars are, for the room that the page leaves under them, and where the reading buttons are
 */
@Composable
fun ViewerBottom(state: ViewerState, lang: Lang, viewer: Viewer<*>, modifier: Modifier = Modifier, bars: Boolean = true, insets: WindowInsets = NO_ROOM, room: BarRoom? = null) {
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
            // by the document: nothing of the one before is left, neither how far its tabs were drawn along nor how long its counter is still to be seen
            if (bars) Column(Modifier.fillMaxSize().windowInsetsPadding(insets).documentKeys(viewer)) {
                key(state.d) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { Pages(state, lang, viewer); Reader(state, lang, viewer, room) }
                    ViewerFoot(state, lang, viewer, room)
                }
            }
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

/** "Öqiş / Sahifa" and "Aa" (`readPill` of web/index.html). Over a document that has them, and [ViewerState.reading] says when they are to be seen. */
@Composable
private fun BoxScope.Reader(state: ViewerState, lang: Lang, viewer: Viewer<*>, room: BarRoom?) {
    val reading = state.reading ?: return
    val density = LocalDensity.current
    DisposableEffect(room) { onDispose { room?.reading = null } }
    ReaderPill(
        readerWords(lang), if (!reading.hasModes) null else if (reading.mode == ReadMode.READ) ReaderView.Read else ReaderView.Page,
        percent = if (reading.preview > 0) reading.preview else reading.size, sizeOpen = state.hasSizes,
        onView = { viewer.mode(if (it == ReaderView.Read) ReadMode.READ else ReadMode.PAGE) }, onStep = viewer::size, onSizeOpen = { if (it != viewer.state.hasSizes) viewer.sizes() },
        Modifier.align(Alignment.BottomCenter).padding(bottom = BitikDimens.viewer.readerPillBottom)
            .onSizeChanged { room?.read = with(density) { readerPillMore(it.height) }.value }.onGloballyPositioned { room?.reading = it.boundsInWindow() },
        canShrink = reading.size > READ_SIZES.first(), canGrow = reading.size < READ_SIZES.last(), busy = reading.isBusy,
    )
}

/** The bar at the bottom (`.vfoot`): the buttons of a text or a web page, the sheets of a workbook. */
@Composable
private fun ViewerFoot(state: ViewerState, lang: Lang, viewer: Viewer<*>, room: BarRoom?) {
    val density = LocalDensity.current
    // not in the bar: that goes in full screen, and comes back with the tabs where they were
    val tabs = rememberScrollState()
    // before this document's bar is measured, which comes later in the same frame
    DisposableEffect(room) { room?.foot = 0f; onDispose { } }
    val modifier = Modifier.onSizeChanged { room?.foot = it.height / density.density }
    when (val foot = state.foot) {
        null -> {}
        is Foot.Sheets -> SheetTabs(foot.names, foot.at, viewer::sheet, modifier, NO_ROOM, tabs)
        is Foot.Buttons -> {
            val on = foot.buttons.toMap()
            val page = on[FootButton.VIEW]
            if (page != null) HtmlFoot(lang.say("Sahifa"), lang.say("Kod"), page, { viewer.tap(if (it) FootButton.VIEW else FootButton.SOURCE) }, modifier, NO_ROOM)
            else TextFoot(
                footWords(lang), on[FootButton.PRETTY], on[FootButton.WRAP] == true,
                { viewer.tap(if (it) FootButton.PRETTY else FootButton.RAW) }, { viewer.tap(FootButton.WRAP) }, { viewer.tap(FootButton.COPY) }, modifier, NO_ROOM,
            )
        }
    }
}
