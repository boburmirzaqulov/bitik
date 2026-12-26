package uz.bitik.gallery.parity

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import uz.bitik.design.components.HomeRows
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt
import uz.bitik.design.BitikTheme
import uz.bitik.design.LocalDialogsInPlace
import uz.bitik.design.components.ForPreviews
import uz.bitik.home.HomeScreen
import uz.bitik.home.HomeState
import uz.bitik.home.HomeToast
import uz.bitik.home.HomeWindow
import uz.bitik.home.homeLists
import uz.bitik.i18n.Lang
import uz.bitik.rules.Favourite
import uz.bitik.rules.RecentFile
import uz.bitik.rules.extensionOf
import uz.bitik.rules.fileKey

// The home page as a whole, with the files that tests/parity/targets.js puts into the web app's lists (LISTS, MANY), at its moment (NOW).

private val TASHKENT: TimeZone = TimeZone.getTimeZone("Asia/Tashkent")
private fun at(days: Int, hour: Int, minute: Int): Long = Calendar.getInstance(TASHKENT).run { clear(); set(2026, Calendar.MARCH, 12 - days, hour, minute); timeInMillis }
private val NOW = at(0, 15, 30)
private fun uri(n: Int) = "content://test.files/document/$n"
private fun recent(n: Int, name: String, size: Long, time: Long) = RecentFile(uri(n), name, extensionOf(name), "", size, time, fileKey(name, size))
private fun favourite(id: String, n: Int, name: String, size: Long) = Favourite(id, uri(n), null, name, null, extensionOf(name), "", size, at(3, 10, 0), copied = false, fileKey(name, size))

internal val RECENT = listOf(
    recent(1, "Hisobot.xlsx", 40000, at(0, 14, 5)),
    recent(2, "Shartnoma.docx", 83000, at(0, 12, 48)),
    recent(3, "Taqdimot — 2026-yil birinçi çorak yakunlari (yakuniy nusxa).pptx", 2400000, at(0, 9, 30)),
    recent(4, "Buyruq.pdf", 160000, at(0, 8, 15)),
    recent(5, "Eslatma.txt", 900, at(1, 18, 20)),
)
internal val FAVOURITES = listOf(
    favourite("f1", 2, "Shartnoma.docx", 83000), favourite("f2", 9, "Pasport nusxasi va boşqa hujjatlar.pdf", 5000), favourite("f3", 8, "Jadval.xlsx", 7000),
)

/** More than the strip shows at once. */
internal val MANY = listOf(FAVOURITES[0], favourite("f2", 10, "Ariza — 2026-yil uçun yakuniy nusxa.docx", 9000), FAVOURITES[1].copy(id = "f3"), FAVOURITES[2].copy(id = "f4"), favourite("f5", 11, "Rasm.png", 4000))

/** Longer than any screen here, over two days. */
internal val LONG_LIST = List(15) { recent(20 + it, "Buyruq $it.pdf", 160000L + 7000 * it, at(if (it < 9) 0 else 1, 14 - it % 9, 5)) }

/** The home page with these files, in the preview's language. */
@Composable
internal fun home(recent: List<RecentFile> = RECENT, favourites: List<Favourite> = FAVOURITES, missing: Set<String> = emptySet(), query: String = ""): HomeState {
    val lang = checkNotNull(Lang.ofCode(parityLang()))
    return HomeState(lang, homeLists(recent, favourites, emptyMap(), missing, query, NOW, TASHKENT, lang), query)
}

/** As large as the preview's phone, in whole pixels. */
@OptIn(ForPreviews::class)
@Composable
internal fun Screen(content: @Composable () -> Unit) = OnThePhone {
    BitikTheme(dark = isSystemInDarkTheme()) {
        CompositionLocalProvider(LocalDialogsInPlace provides true) { Box(Modifier.requiredSize(screenWidth(), screenHeight())) { content() } }
    }
}

@Composable
internal fun screenHeight(): Dp = stageDensity().let { ((LocalConfiguration.current.screenHeightDp * it).roundToInt() / it).dp }

@Composable
private fun HomePage(state: HomeState, list: LazyListState = rememberLazyListState()) = Screen { HomeScreen(state, {}, insets = WindowInsets(0), list = list) }

@PreviewTest @ParityScreen @ParityScreenLanguages
@Composable
fun ScreenHome() = HomePage(home())

@PreviewTest @ParityScreen
@Composable
fun ScreenShelf() = HomePage(home(favourites = MANY).copy(shelfOpen = true))

/** After a tap on the second favourite. */
@PreviewTest @ParityScreen
@Composable
fun ScreenMissing() = HomePage(home(missing = setOf(FAVOURITES[1].uri)).copy(toast = HomeToast(1, words("Fayl endi mavjud emas yoki unga ruxsat yöq. U tanlanganlarda qoladi — kerak bölmasa, uni bosib turib olib taşlang."))))

@PreviewTest @ParityScreen
@Composable
fun ScreenSearch() = HomePage(home(query = "shartnoma"))

@PreviewTest @ParityScreen
@Composable
fun ScreenNone() = HomePage(home(query = "zzz"))

@PreviewTest @ParityScreen @ParityScreenLanguages
@Composable
fun ScreenFirst() = HomePage(home(emptyList(), emptyList()))

/**
 * Scrolled to its end: more pixels than there are. A phone comes there through the rows above, whose heights decide on which pixel the next ones
 * begin. The preview has one frame: so the page is measured first, unseen, on a screen that is high enough for all of it.
 */
@PreviewTest @ParityScreen
@Composable
fun ScreenEnd() = Screen {
    val state = home(recent = LONG_LIST)
    val rows = remember { HomeRows() }
    Box(Modifier.layout { page, room -> page.measure(Constraints.fixed(room.maxWidth, 30_000)); layout(0, 0) { } }) { HomeScreen(state, {}, insets = WindowInsets(), rows = rows) }
    HomeScreen(state, {}, insets = WindowInsets(), list = rememberLazyListState(initialFirstVisibleItemIndex = 18, initialFirstVisibleItemScrollOffset = 9999), rows = rows)
}

@PreviewTest @ParityScreen
@Composable
fun ScreenSheet() = HomePage(home().let { it.copy(window = HomeWindow.Actions(it.lists!!.days[0].files[1])) })

@PreviewTest @ParityScreen
@Composable
fun ScreenName() = HomePage(home().copy(window = HomeWindow.Naming("Shartnoma.docx", adding = false)))
