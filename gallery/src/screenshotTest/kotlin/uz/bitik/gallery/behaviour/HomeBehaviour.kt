package uz.bitik.gallery.behaviour

import android.view.View
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import java.util.TimeZone
import kotlin.math.abs
import uz.bitik.design.BitikTheme
import uz.bitik.design.LocalDialogsInPlace
import uz.bitik.design.components.ForPreviews
import uz.bitik.gallery.largetext.Unseen
import uz.bitik.home.AppToast
import uz.bitik.home.AppToasts
import uz.bitik.home.HomeEvent
import uz.bitik.home.HomeLists
import uz.bitik.home.HomePlace
import uz.bitik.home.HomeScreen
import uz.bitik.home.HomeState
import uz.bitik.home.HomeWindow
import uz.bitik.home.ToastEvent
import uz.bitik.home.homeLists
import uz.bitik.home.rememberHomePlace
import uz.bitik.home.settings.SettingsScreen
import uz.bitik.home.settings.SettingsState
import uz.bitik.i18n.Lang
import uz.bitik.rules.Favourite
import uz.bitik.rules.RecentFile
import uz.bitik.rules.extensionOf
import uz.bitik.rules.fileKey

/** As with a keyboard: by touch nothing here takes the focus. */
internal object Keys : InputModeManager { override val inputMode get() = InputMode.Keyboard; override fun requestInputMode(inputMode: InputMode) = true }

/**
 * What the home page does when its state changes and when it is tapped, which no picture shows. A broken expectation stops the drawing of the
 * pictures, here and on CI, with the list of what is wrong (as LargeTextCheck).
 */
@PreviewTest @Preview(device = "spec:width=360dp,height=800dp,dpi=420", heightDp = 8) @Composable fun HomeBehaves() {
    val view = LocalView.current
    Unseen({
        val wrong = HomeBehaviour(view).all()
        check(wrong.isEmpty()) { "${wrong.size} things are wrong:\n${wrong.joinToString("\n")}".also { System.err.println("HomeBehaves: $it") } }
    }) {}
}

@OptIn(ForPreviews::class)
private class HomeBehaviour(private val host: View) {
    private val wrong = ArrayList<String>()
    private var case = ""
    private fun expect(right: Boolean, what: () -> String) { if (!right) wrong += "$case: ${what()}" }

    fun all(): List<String> {
        for ((name, body) in listOf<Pair<String, Page.() -> Unit>>(
            "a new favourite is in sight" to { newFavourite() }, "a new favourite is in sight when the page comes back" to { newWhileAway() },
            "the list stands where it stood when the page comes back" to { openedWhileAway() }, "the focus passes over a file that goes" to { unfocusable() }, "a file that goes cannot be tapped" to { untouchable() }, "a cover that goes cannot be tapped" to { untouchableCover() },
            "the last file goes like the others" to { lastFile() }, "two go one after the other" to { two() }, "a search is no removal" to { search() },
            "a search does not come back by itself" to { restored() }, "a search that is closed lets go of the field" to { closed() }, "a window answers once" to { answers() }, "a toast stays when the screen changes" to { toast() }, "the page says when it no longer searches" to { away() },
            "places for pictures come and go in pairs" to { pictures() },
        )) {
            case = name
            Page().run { try { body() } catch (e: Exception) { wrong += "$name: ${e.javaClass.simpleName}: ${e.message}" } }
        }
        return wrong
    }

    /** The page with a state that a test changes, and what it says. */
    private inner class Page {
        var state by mutableStateOf(HomeState(Lang.UZ))
        var toast by mutableStateOf<AppToast?>(null)
        var there by mutableStateOf(true)
        var settings by mutableStateOf(false)
        val events = ArrayList<HomeEvent>()
        val toasts = ArrayList<ToastEvent>()
        /** Kept while the page is away, as the app keeps it; null: the page keeps it itself. */
        var place: HomePlace? = null
        lateinit var focus: FocusManager
        fun opened() = events.filterIsInstance<HomeEvent.Open>().map { it.file.name }

        fun live(first: HomeState, test: Living.() -> Unit) {
            state = first
            Living(host, WIDE, HIGH) {
                BitikTheme(dark = false) {
                    CompositionLocalProvider(LocalDialogsInPlace provides true, LocalInputModeManager provides Keys) {
                        val kept = rememberSaveableStateHolder()
                        focus = LocalFocusManager.current
                        AppToasts(toast, { toasts += it }, insets = WindowInsets(0)) {
                            if (settings) SettingsScreen(SettingsState(Lang.UZ, version = "1"), {}, insets = WindowInsets(0))
                            else if (there) kept.SaveableStateProvider("home") { HomeScreen(state, { events += it }, insets = WindowInsets(0), place = place ?: rememberHomePlace()) }
                        }
                    }
                }
            }.use(test)
        }
    }

    private fun Page.newFavourite() = live(files(recent = 1..1, favourites = 2..8)) {
        val first = place("Tan 2")!!.left
        state = files(1..1, 1..8); run(64)
        expect(place("Tan 1")?.left == first) { "it stands at ${place("Tan 1")?.left}, not at $first" }
        // taken off and put back
        state = files(1..1, 2..8); run(600)
        expect(place("Tan 2")?.left == first) { "when the first has gone, the next stands at ${place("Tan 2")?.left}, not at $first" }
        state = files(1..1, 1..8); run(64)
        expect(place("Tan 1")?.left == first) { "brought back it stands at ${place("Tan 1")?.left}, not at $first" }
    }

    /** That Android does not give the focus back to it, as it does with a keyboard attached, is seen on a device alone (tests/device/native.test.js). */
    private fun Page.closed() = live(files(1..4)) {
        tap(field().center); run(48); type("zzz"); run(48)
        expect(isTyping() && state.query == "" && events.last() == HomeEvent.SearchTyped("zzz")) { "the field never had the focus: ${events.takeLast(3)}" }
        state = state.copy(query = "", searchRound = state.searchRound + 1); run(64)
        expect(!isTyping() && typed().isEmpty()) { "the field still has the focus, with ${typed()}" }
    }

    private fun Page.newWhileAway() { place = HomePlace(); live(files(recent = 1..1, favourites = 2..8)) {
        val first = place("Tan 2")!!.left
        there = false; run(32); state = files(1..1, 1..8); run(32); there = true; run(64)
        expect(place("Tan 1")?.left == first) { "it stands at ${place("Tan 1")?.left}, not at $first" }
    } }

    private fun Page.openedWhileAway() { val kept = HomePlace(); place = kept; live(files(1..60)) {
        kept.list.requestScrollToItem(10, 20); run(48)
        there = false; run(32); state = files(listOf(10) + (1..9) + (11..60)); run(32); there = true; run(64)
        expect(kept.list.firstVisibleItemIndex == 10 && kept.list.firstVisibleItemScrollOffset == 20) { "it stands at ${kept.list.firstVisibleItemIndex} + ${kept.list.firstVisibleItemScrollOffset}" }
    } }

    private fun Page.unfocusable() = live(files(1..4)) {
        fun focused() = focusedText()
        repeat(12) { if (focused()?.contains("Fayl 1.pdf") != true) { focus.moveFocus(FocusDirection.Next); run(32) } }
        expect(focused()?.contains("Fayl 1.pdf") == true) { "the keys do not come to a file here at all: ${focused()}" }
        state = files(listOf(1, 3, 4)); run(48)
        focus.moveFocus(FocusDirection.Next); frame()
        expect(focused()?.contains("Fayl 3.pdf") == true) { "it is at ${focused()}" }
    }

    private fun Page.untouchable() = live(files(1..5)) {
        val second = place("Fayl 2.pdf")!!.center
        tap(second)
        expect(opened() == listOf("Fayl 2.pdf")) { "a tap does not open a file here at all: $events" }
        events.clear()
        tap(second) { state = files(listOf(1, 3, 4, 5)); frame() }          // the finger was there first
        for (i in 1..12) { tap(second); frame(); expect(opened().none { it == "Fayl 2.pdf" }) { "${i * 16} ms after it was removed it opens" }; events.clear() }
        run(400)
        tap(second)
        expect(opened() == listOf("Fayl 3.pdf")) { "the next file, in its place now, does not open: $events" }
    }

    private fun Page.untouchableCover() = live(files(1..1, 1..6)) {
        val second = place("Tan 2")!!.let { Offset(it.left + 20, it.top + 100) }
        tap(second)
        expect(opened() == listOf("Tan 2.pdf")) { "a tap does not open a cover here at all: $events" }
        events.clear()
        state = files(1..1, listOf(1, 3, 4, 5, 6)); run(48)
        tap(second)
        expect(opened().none { it == "Tan 2.pdf" }) { "it opens" }
        expect(find("Tan 2").isEmpty()) { "a screen reader still finds it" }
    }

    private fun Page.lastFile() = live(files(1..1)) {
        state = files(emptyList()); run(100)
        expect(WELCOME !in texts()) { "the welcome is there after 100 ms" }
        expect("Bugun" in texts()) { "the page has gone at once: ${texts()}" }
        run(400)
        expect(WELCOME in texts()) { "there is no welcome in the end: ${texts()}" }
        expect(texts().none { it == "Bugun" }) { "the day is still there" }
    }

    private fun Page.two() = live(files(1..5)) {
        val step = place("Fayl 5.pdf")!!.top - place("Fayl 4.pdf")!!.top
        fun fourth() = place("Fayl 4.pdf")!!.top
        val before = fourth()
        state = files(listOf(1, 3, 4, 5)); run(304)
        state = files(listOf(1, 4, 5))
        var last = fourth()
        var most = 0f
        repeat(30) { frame(); most = maxOf(most, last - fourth()); last = fourth() }
        expect(abs(before - last - 2 * step) < 2) { "the rows below have come up by ${before - last}, not by two rows of $step" }
        // the steepest that a row closes is a fifth of it in a frame, and the first one is nearly closed when the second begins
        expect(most < step / 3) { "they jump by $most of $step" }
    }

    /** The letters are in the state at once, the files that were found some time later. */
    private fun Page.search() {
        val all = listOf(recent(1), recent(2, "zebra.pdf"), recent(3))
        fun lists(query: String) = homeLists(all, emptyList(), emptyMap(), emptySet(), query, NOW, TASHKENT, Lang.UZ)
        live(HomeState(Lang.UZ, lists("f"), query = "f")) {
            state = state.copy(query = "fa"); run(48); state = state.with(lists("fa")); run(600)
            val gap = place("Fayl 3.pdf")!!.top - place("Fayl 1.pdf")!!.top
            state = state.copy(query = ""); run(48); state = state.with(lists("")); frame(); frame()
            expect(place("zebra.pdf") != null) { "without a search the file is not there: ${texts()}" }
            state = state.copy(query = "fa"); run(48); state = state.with(lists("fa")); frame(); frame()
            expect(place("Fayl 3.pdf")!!.top - place("Fayl 1.pdf")!!.top == gap) { "what is not found any more goes away slowly" }
        }
    }

    private fun Page.restored() = live(files(1..3)) {
        type("abc"); frame()
        expect(HomeEvent.SearchTyped("abc") in events) { "nothing can be typed here: $events" }
        there = false; run(32); events.clear()
        there = true; run(48)
        expect(typed() == "") { "«${typed()}» stands in the field, and nobody looks for it" }
        expect(events.none { it is HomeEvent.SearchTyped }) { "$events" }
    }

    private fun Page.answers() {
        val start = files(1..3)
        live(start) {
            state = start.copy(window = HomeWindow.Actions(start.lists!!.days[0].files[0])); run(48)
            click(FORGET); click(FORGET)
            expect(events.filterIsInstance<HomeEvent.Action>().size == 1) { "$events" }
            state = start; run(48); events.clear()
            state = start.copy(window = HomeWindow.Actions(start.lists!!.days[0].files[0])); run(48)
            click(FORGET)
            expect(events.filterIsInstance<HomeEvent.Action>().size == 1) { "opened again it says nothing: $events" }
        }
    }

    private fun Page.toast() = live(files(1..3)) {
        toast = AppToast(1, "Tanlanganlardan olib taşlandi", "Qaytariş", 60_000); run(48)          // its time is the machine's
        expect("Tanlanganlardan olib taşlandi" in texts()) { "there is none: ${texts()}" }
        settings = true; run(48)
        expect("Sozlamalar" in texts() && "Tanlanganlardan olib taşlandi" in texts()) { "${texts()}" }
        click("Qaytariş")
        expect(toasts == listOf<ToastEvent>(ToastEvent.Action(1))) { "tapped it says $toasts" }
    }

    private fun Page.away() = live(files(1..3)) {
        type("abc"); run(48)
        expect(HomeEvent.Searching(true) in events) { "it does not say that it searches: $events" }
        there = false; run(32)
        expect(events.last { it is HomeEvent.Searching } == HomeEvent.Searching(false)) { "$events" }
    }

    private fun Page.pictures() = live(files(1..1, 1..3)) {
        fun open() = events.count { it is HomeEvent.PictureInSight } - events.count { it is HomeEvent.PictureOutOfSight }
        expect(open() > 0) { "nobody asks for a picture: $events" }
        state = state.copy(pictures = null); run(32)
        expect(open() == 0) { "turned off, ${open()} are still asked for" }
    }

    private fun recent(n: Int, name: String = "Fayl $n.pdf") = RecentFile("u$n", name, extensionOf(name), "", 1000L * n, NOW - n * 60_000L, fileKey(name, 1000L * n))
    private fun favourite(n: Int) = "Tan $n.pdf".let { Favourite("f$n", "v$n", null, it, null, "pdf", "", 1000L * n, NOW, copied = false, fileKey(it, 1000L * n)) }
    private fun files(recent: Iterable<Int>, favourites: Iterable<Int> = emptyList()) =
        HomeState(Lang.UZ, homeLists(recent.map { recent(it) }, favourites.map(::favourite), emptyMap(), emptySet(), "", NOW, TASHKENT, Lang.UZ))

    private companion object {
        const val WIDE = 945
        const val HIGH = 2100
        const val NOW = 1_773_300_000_000L
        val TASHKENT: TimeZone = TimeZone.getTimeZone("Asia/Tashkent")
        const val WELCOME = "Birinçi faylni oçing"
        const val FORGET = "Röyxatdan öçiriş"
    }
}
