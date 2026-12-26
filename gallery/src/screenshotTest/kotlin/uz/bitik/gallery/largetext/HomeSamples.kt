package uz.bitik.gallery.largetext

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uz.bitik.gallery.parity.FAVOURITES
import uz.bitik.gallery.parity.MANY
import uz.bitik.gallery.parity.RECENT
import uz.bitik.gallery.parity.home
import uz.bitik.home.AppToast
import uz.bitik.home.AppToasts
import uz.bitik.home.HomeScreen
import uz.bitik.home.HomeState

// The home page as a whole. It is higher here than any phone, so that every row of its lazy list is laid out and none is cut by the
// screen's edge or lies under the floating buttons: that is how the page is meant to be, not a flaw.

@Composable
private fun Page(state: HomeState, height: Dp = 2400.dp, toast: AppToast? = null) = Box(Modifier.height(height)) { AppToasts(toast, {}, insets = WindowInsets()) { HomeScreen(state, {}, insets = WindowInsets()) } }

private val LONG = RECENT + RECENT[0].copy(uri = "content://test.files/document/long", name = LONG_NAME)

internal val HOME_SAMPLES = listOf(
    Sample("HomeScreen", whole = true) { Page(home(recent = LONG, favourites = MANY)) },
    Sample("HomeScreen, all favourites", whole = true) { Page(home(favourites = MANY, missing = setOf(MANY[1].uri)).copy(shelfOpen = true)) },
    Sample("HomeScreen, favourites found", whole = true) { Page(home(recent = LONG, missing = setOf(FAVOURITES[0].uri), query = "a")) },
    Sample("HomeScreen, nothing found", whole = true) { Page(home(query = "zzz")) },
    Sample("HomeScreen, first run", whole = true) { Page(home(emptyList(), emptyList()), 1600.dp) },
    Sample("HomeScreen with a toast", whole = true) { say -> Page(home(), toast = AppToast(1, say("Tanlanganlardan olib taşlandi"), say("Qaytariş"))) },
)

/** What a file may be called by an app that sends it, and what an old list may hold: one address several times, a favourite without an id. */
private val ODD_NAMES = listOf(
    "", ".", " ", "\n\t", "ikki\nqator.pdf", ENDLESS_NAME, ENDLESS_NAME + ".pdf", UNSEEN.repeat(2_000) + ".apk", "تقرير سنوي.docx", "\u202Efdp.exe", "a.b.c.", ".env", "👨\u200D👩\u200D👧\u200D👦.jpg", "e\u0301".repeat(300), "\uD83D",
)

@Composable
internal fun oddNames(query: String = ""): HomeState = home(
    recent = ODD_NAMES.map { RECENT[0].copy(name = it) } + RECENT[0].copy(openedAt = null, size = null) + RECENT[0].copy(openedAt = Long.MAX_VALUE, size = Long.MAX_VALUE),
    favourites = ODD_NAMES.map { FAVOURITES[0].copy(id = null, name = it) } + FAVOURITES[0].copy(title = ENDLESS_NAME) + FAVOURITES[0].copy(title = "ikki\nqator"),
    query = query,
)

@Composable
internal fun OddPage(state: HomeState) = Page(state, 6000.dp)
