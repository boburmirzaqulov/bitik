package uz.bitik.home

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import java.util.TimeZone
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import uz.bitik.home.language.LanguageEvent
import uz.bitik.home.settings.Diagnostics
import uz.bitik.home.settings.JournalEntry
import uz.bitik.home.settings.SettingsEvent
import uz.bitik.home.settings.StoreCheck
import uz.bitik.home.settings.ThemeChoice
import uz.bitik.i18n.Lang
import uz.bitik.rules.Favourite
import uz.bitik.rules.ReadingPosition
import uz.bitik.rules.RecentFile
import uz.bitik.rules.TextChoice
import uz.bitik.rules.TextSetting
import uz.bitik.rules.Thumbnail
import uz.bitik.rules.fileKey

/** 2026-07-15, 15:00 in Tashkent */
internal const val NOON = 1_784_109_600_000L

internal fun recentFile(uri: String, name: String = "$uri.pdf", hoursAgo: Long = 1) =
    RecentFile(uri, name, name.substringAfterLast('.', ""), "", 1000, NOON - hoursAgo * 3_600_000L, fileKey(name, 1000))
internal fun star(uri: String, name: String = "$uri.pdf", title: String? = null, copied: Boolean = false) =
    Favourite("f-$uri", uri, uri, name, title, name.substringAfterLast('.', ""), "", 1000, NOON, copied, fileKey(name, 1000))
internal const val COPY = "content://uz.bitik.muharrir.fav/"

internal data class Books(
    override val isRead: Boolean = true, override val isWhole: Boolean = true, override val isSource: Boolean = true, override val recent: List<RecentFile> = emptyList(), override val favourites: List<Favourite> = emptyList(),
    override val positions: Map<String, ReadingPosition> = emptyMap(), override val pictures: Map<String, Thumbnail> = emptyMap(), override val settings: HomeSettings = HomeSettings(),
) : HomeLibrary

/** The store in memory. [refuses]: it takes nothing. */
internal class PretendedStore(books: Books) : HomeStore {
    override val changes = MutableStateFlow(books)
    override var library: Books
        get() = changes.value
        set(value) { changes.value = value }
    var refuses = false
    /** Where a call was made that may wait for the disk. */
    var onCall: () -> Unit = {}
    val picturesDropped = ArrayList<String>()
    val gone = ArrayList<String>()
    override val goneCopies: List<String> get() { onCall(); return gone.toList() }
    var answer: () -> StoreCheck = { StoreCheck.Failed }

    private fun edit(change: Books.() -> Books): Boolean { onCall(); if (refuses) return false; library = library.change(); return true }

    override fun add(favourite: Favourite) = edit { copy(favourites = listOf(favourite) + favourites.filter { it.uri != favourite.uri }) }
    override fun rename(favourite: Favourite, title: String?) = edit { copy(favourites = favourites.map { if (it.id == favourite.id) it.copy(title = title) else it }) }
    override fun remove(favourite: Favourite): TakenOff? {
        val at = library.favourites.indexOfFirst { it.id == favourite.id }
        if (at < 0) return TakenOff.Already
        val f = library.favourites[at]
        if (!edit { copy(favourites = favourites - f) }) return null
        return Ticket(f, at)
    }
    class Ticket(val favourite: Favourite, val at: Int) : TakenOff { override val uri get() = favourite.uri }
    override fun removedByPage(record: String, index: Int) = if (record.isEmpty()) null else Ticket(star(record), index)
    override fun restore(removed: TakenOff) = (removed as Ticket).run { edit { copy(favourites = if (favourites.any { it.uri == favourite.uri }) favourites else favourites.toMutableList().apply { add(minOf(at, size), favourite) }) } }
    override fun forget(uri: String) = edit { copy(recent = recent.filter { it.uri != uri }) }
    var choices = 0
    var isKept = true
    override fun languageIsKept(): Boolean { onCall(); return isKept }
    override fun choose(choice: Choice) = edit {
        choices++
        copy(settings = when (choice) {
            is Choice.Language -> settings.copy(language = choice.code)
            is Choice.Theme -> settings.copy(theme = choice.code)
            is Choice.NightReading -> settings.copy(nightReading = choice.on)
            is Choice.KeepAwake -> settings.copy(keepAwake = choice.on)
            is Choice.FilePictures -> settings.copy(filePictures = choice.on)
        })
    }
    override fun dropPictures(keys: Collection<String>): List<String> {
        val ids = library.pictures.filterKeys { it in keys }.values.map { it.id }
        if (ids.isNotEmpty()) edit { copy(pictures = pictures - keys.toSet()) }
        return ids
    }
    override fun forgetPictures() { edit { copy(pictures = emptyMap()) } }
    override fun setCopyGone(folder: String, gone: Boolean) { onCall(); this.gone -= folder; if (gone) this.gone += folder }
    override fun check(): StoreCheck { onCall(); return answer() }
}

internal class PretendedPhone : HomeHost {
    /** What came in front of the page. */
    val went = ArrayList<String>()
    val gone = HashSet<String>()
    val deleted = ArrayList<String>()
    val failures = ArrayList<String>()
    val said = ArrayList<String>()
    val copied = ArrayList<String>()
    var comes = true
    var late = 0
    var chosen = 0
    var asked = 0
    var journals = 1
    var language: String? = "uz-UZ"
    var clipboard = true
    /** Back came before the file did. */
    var left = false
    var old = true
    var kept: (String) -> Kept = { Kept.File(it, FileFacts("$it.pdf", "application/pdf", 1000), false) }
    /** What a call that takes time waits for. */
    var wait: CompletableDeferred<Unit>? = null
    /** What the phone's side ends with instead of an answer. */
    var stops: Throwable? = null

    private fun go(what: String): Boolean { if (comes) went += what; return comes }
    override fun pickFile() = go("pick")
    override fun newDocument() = go("new")
    override suspend fun open(uri: String, favouriteId: String?): Opened { wait?.await(); stops?.let { throw it }; return if (left) Opened.Left else if (uri !in gone && go("open $uri $favouriteId")) Opened.Yes else Opened.Gone }
    override fun openPrivacyPolicy() = go("privacy")
    override fun openLicences() = go("licences")
    override fun hasOldHome() = old
    override fun oldHome() = go("old")
    override suspend fun look(uri: String): FileFacts? { wait?.await(); return if (uri in gone) null else FileFacts("$uri.pdf", "application/pdf", 1000) }
    override suspend fun keep(uri: String): Kept { wait?.await(); stops?.let { throw it }; return kept(uri) }
    override suspend fun available(uris: List<String>): List<Boolean>? { asked++; stops?.let { throw it }; return uris.map { it !in gone } }
    override fun deleteCopy(uri: String) { deleted += uri }
    override suspend fun diagnostics(lang: Lang, theme: ThemeChoice) = Diagnostics(Diagnostics.AppAndPhone("3.13.0", 1, "16", 36, "x", "y", null, null, "uz"), Diagnostics.Look(lang, 411, 891, 2.6f, false, theme, 1f, 1f), NOON, TimeZone.getTimeZone("UTC"), List(journals) { JournalEntry(NOON, where = "x", error = "y") })
    override fun clearJournals() { journals = 0 }
    override fun copy(text: String): Boolean { if (clipboard) copied += text; return clipboard }
    /** As the phone's side does it: every screen hears of the choice, this one too. */
    lateinit var textIs: (TextChoice) -> Unit
    override fun chooseText(choice: TextChoice) { stops?.let { throw it }; textIs(choice) }
    override fun phoneLanguage() = language
    override fun pageIsLate() { late++ }
    override fun languageIsChosen() { chosen++ }
    override fun failed(place: String, what: String) { failures += place; said += what }
}

internal class PretendedPicture(override val width: Int = 258, override val height: Int = 336) : ImageBitmap {
    override val colorSpace: ColorSpace get() = ColorSpaces.Srgb
    override val hasAlpha get() = false
    override val config get() = ImageBitmapConfig.Argb8888
    override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = error("nobody draws here")
    override fun prepareToDraw() {}
}

internal class PretendedPictures : PictureFiles {
    val read = ArrayList<String>()
    val dropped = ArrayList<String>()
    var clears = 0
    var onCall: () -> Unit = {}
    var give: (String) -> ImageBitmap? = { PretendedPicture() }
    override fun read(id: String): ImageBitmap? { onCall(); read += id; return give(id) }
    override fun drop(ids: List<String>) { onCall(); dropped += ids }
    override fun clear() { onCall(); clears++ }
}

/** The store as the model gets it: whoever asks for a list, which has to be made from its text first, is heard. */
private class Watched(private val store: PretendedStore) : HomeStore by store {
    private inner class Lists(private val of: Books) : HomeLibrary by of {
        override val recent get() = of.recent.also { store.onCall() }
        override val favourites get() = of.favourites.also { store.onCall() }
        override val positions get() = of.positions.also { store.onCall() }
        override val pictures get() = of.pictures.also { store.onCall() }
    }
    override val library: HomeLibrary get() = Lists(store.library)
    override val changes: Flow<HomeLibrary> = store.changes.map(::Lists)
}

/** The model with everything around it, and a clock that goes only when it is told to. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class Pretended(books: Books = Books(), isNew: Boolean = false, asksLanguage: Boolean = false, atOnce: Boolean = false, pageWasLate: Boolean = false, lang: Lang = Lang.UZ, theme: ThemeChoice = ThemeChoice.System, text: TextSetting = TextSetting(1f), prepare: Pretended.() -> Unit = {}) {
    val time = TestCoroutineScheduler()
    private val job = Job()
    /** Which of the three threads runs now. */
    var thread = "screen"
    /** What is to be read waits, as behind a disk that does not answer. */
    var stuck = false
        set(value) { field = value; if (!value) held.toList().also { held.clear() }.forEach { it() } }
    private val held = ArrayList<() -> Unit>()
    /** Where the store and the pictures' files were asked. */
    val threads = HashSet<String>()
    private inner class Named(val name: String, private val atOnce: Boolean) : CoroutineDispatcher() {
        private val real = StandardTestDispatcher(time, name)
        override fun isDispatchNeeded(context: CoroutineContext) = !atOnce
        override fun dispatch(context: CoroutineContext, block: Runnable) { if (name == "reading" && stuck) held.add { dispatch(context, block) } else real.dispatch(context, Runnable { thread = name; try { block.run() } finally { thread = "screen" } }) }
    }
    val store = PretendedStore(books); val phone = PretendedPhone(); val pictures = PretendedPictures()
    var day = NOON
    val clock = object : HomeClock { override fun now() = day + time.currentTime; override fun elapsed() = time.currentTime; override fun zone(): TimeZone = TimeZone.getTimeZone("Asia/Tashkent") }
    val model: HomeModel

    init {
        store.onCall = { threads += thread }; pictures.onCall = { threads += thread }
        prepare()
        model = HomeModel(Watched(store), phone, pictures, HomeStart("3.13.0", lang, theme, isNew, asksLanguage, pageWasLate, text), CoroutineScope((if (atOnce) UnconfinedTestDispatcher(time) else StandardTestDispatcher(time)) + job), Named("work", atOnce), Named("reading", atOnce), clock)
        phone.textIs = { model.textSize(TextSetting(now.settings.text!!.phone, it)) }
        time.runCurrent()
    }

    val now get() = model.state.value
    val home get() = now.home
    val toast get() = now.toast?.text
    fun shelf() = home.lists?.favourites?.map { it.uri }
    fun recent() = home.lists?.days?.flatMap { it.files }?.map { it.uri }
    fun file(uri: String) = home.lists!!.days.flatMap { it.files }.first { it.uri == uri }
    fun cover(uri: String) = home.lists!!.favourites.first { it.uri == uri }

    fun on(e: HomeEvent) { model.on(e); time.runCurrent() }
    fun on(e: SettingsEvent) { model.on(e); time.runCurrent() }
    fun on(e: LanguageEvent) { model.on(e); time.runCurrent() }
    fun tapToast() { model.on(ToastEvent.Action(now.toast!!.id)); time.runCurrent() }
    fun act(file: HomeFile, what: FileAction) { on(HomeEvent.Hold(file)); on(HomeEvent.Action(file, what)) }
    fun pass(ms: Long) { time.advanceTimeBy(ms); time.runCurrent() }
    fun run() = time.runCurrent()
    fun back() = model.back().also { run() }
    fun inFront() { model.inFront(); run() }
}
