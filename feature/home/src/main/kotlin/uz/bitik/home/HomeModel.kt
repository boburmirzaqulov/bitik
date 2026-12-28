package uz.bitik.home

import androidx.compose.runtime.Immutable
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import uz.bitik.home.language.LanguageEvent
import uz.bitik.home.language.LanguageState
import uz.bitik.home.settings.SettingsEvent
import uz.bitik.home.settings.SettingsState
import uz.bitik.home.settings.SettingsWindow
import uz.bitik.home.settings.StoreCheck
import uz.bitik.home.settings.ThemeChoice
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words
import uz.bitik.rules.Favourite
import uz.bitik.rules.PictureKeeper
import uz.bitik.rules.TextSetting
import uz.bitik.rules.allowedPictures
import uz.bitik.rules.cleanTitle
import uz.bitik.rules.extensionOf
import uz.bitik.rules.favouriteOf
import uz.bitik.rules.fileKey
import uz.bitik.rules.limitedName
import uz.bitik.rules.ownCopyAddress
import uz.bitik.rules.ownCopyFolder

/** Everything that is on the screen: one of the two pages, and the toast above both. [language]: before all that; while it is there, it stands in the place of the pages. */
@Immutable
data class AppState(val home: HomeState, val settings: SettingsState, val inSettings: Boolean = false, val toast: AppToast? = null, val language: LanguageState? = null)

/**
 * What the home page and Settings do: between the store ([HomeStore]), the phone ([HomeHost]) and the two screens, which draw [state] and answer with events.
 *
 * All its functions are to be called on the thread of `scope`, and [state] changes there alone. [work] does what waits for the disk, one thing after another;
 * [reading], which takes several at a time, makes the lists, reads the pictures and compares the store with its copy. Nothing of it is saved: an app that Android has stopped begins with the top of the home page.
 *
 * What is shown is always what is stored: a change goes to the store, and what the store holds then comes back. Nothing here writes a log; a failure goes
 * to [HomeHost.failed].
 */
class HomeModel(
    private val store: HomeStore, private val host: HomeHost, pictureFiles: PictureFiles, private val start: HomeStart,
    scope: CoroutineScope, private val work: CoroutineDispatcher, private val reading: CoroutineDispatcher, private val clock: HomeClock,
) {
    /** One thing that fails does not end the others. It ends with the scope that was given. */
    private val scope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private val shown = MutableStateFlow(AppState(HomeState(start.lang), SettingsState(start.lang, start.theme, start.text, version = start.version), language = if (start.asksLanguage) LanguageState(start.lang, ready = false) else null))
    val state: StateFlow<AppState> get() = shown

    /** What the lists are made of besides the store. [round] is another one when the day may have changed. */
    private data class Asked(val query: String = "", val missing: Set<String> = emptySet(), val round: Int = 0, val waiting: Boolean = true)
    private val asked = MutableStateFlow(Asked(waiting = !start.isNew && !start.pageWasLate))

    private val pictures = Pictures(pictureFiles, this.scope, reading.limitedParallelism(PICTURES_AT_ONCE), failed = { report("picture", it) }) { show { copy(home = home.copy(pictures = if (home.pictures == null) null else it)) } }
    private val files = pictureFiles

    // ---------------------------------------------------------------- what is shown

    private inline fun show(change: AppState.() -> AppState) { shown.value = shown.value.change() }
    private val words get() = shown.value.home.lang
    private fun t(text: String) = Words.t(text, words)

    /** The first start after an update from before 3.13: the lists may lack what the page still knows. Once, and not for long. */
    private suspend fun waitForPage() {
        if (!asked.value.waiting) return
        delay(PAGE_COMES_MS)
        if (store.library.isSource) return
        asked.value = asked.value.copy(waiting = false)
        if (store.library.isRead) attempt("late") { host.pageIsLate() }
    }

    private suspend fun makeLists(library: HomeLibrary, asked: Asked) {
        if (!library.isRead) return
        val stored = library.settings
        // An update from before 3.13: what was chosen is still in the page's storage alone, and the last start is all that is known of it here. "None" would be taken for a choice.
        val before = !library.isSource && !start.isNew
        val lang = if (before && stored.language == null) start.lang else Lang.pick(stored.language, attempt("language") { host.phoneLanguage() })
        val look = ThemeChoice.entries.firstOrNull { it.code == stored.theme } ?: if (before) start.theme else ThemeChoice.System
        // Before the lists and whatever becomes of them: nobody is to stand before a window whose button does nothing. The page under it speaks the new language from its
        // first picture on: lists with captions in another one come a moment later.
        val window = languageWindow(library, lang)
        if (window != shown.value.language) show { copy(language = window, home = home.copy(lang = lang, lists = home.lists?.takeIf { home.lang == lang || it.firstRun }), settings = settings.with(stored, lang, look)) }
        val known = library.isSource || !asked.waiting
        val lists = if (!known) null else (attempt("lists") {
            withContext(reading) { homeLists(library.recent, library.favourites, library.positions, asked.missing, asked.query, clock.now(), clock.zone(), lang) }
        } ?: return).takeUnless { it.firstRun && !library.isSource && !start.isNew }          // not known is not "no files": no welcome
        // the words change with the lists, all at once
        show { copy(home = home.copy(lang = lang).let { if (lists == null) it.copy(lists = null) else it.with(lists) }, settings = settings.with(stored, lang, look)) }
    }

    private fun SettingsState.with(stored: HomeSettings, lang: Lang, theme: ThemeChoice) = copy(
        lang = lang, theme = theme,
        nightReading = stored.nightReading, keepAwake = stored.keepAwake, filePictures = stored.filePictures,
    )

    // ---------------------------------------------------------------- the first question

    private var asksLanguage = start.asksLanguage
    private var picked: Lang? = null
    private var answering = false

    /** There until a language is stored, whoever stores it: the editor of a document that was opened first has a menu too. */
    private fun languageWindow(library: HomeLibrary, lang: Lang): LanguageState? {
        if (!asksLanguage) return null
        if (Lang.ofCode(library.settings.language) == null) return if (library.isWhole) LanguageState(picked ?: lang) else shown.value.language
        asksLanguage = false
        // only when the language is on the disk: killed in between, the next start would neither know it nor ask. If it is not, that start asks or finds it.
        scope.launch { if (change { store.languageIsKept() }) attempt("language") { host.languageIsChosen() } }
        return null
    }

    /** Not this time: the store cannot be read, or did not take the answer, and nobody is to stand before a door that does not open. The next start asks again. */
    private fun notAsked() { asksLanguage = false; show { copy(language = null) } }

    fun on(event: LanguageEvent) {
        val now = shown.value.language?.takeIf { it.ready && !answering } ?: return
        when (event) {
            is LanguageEvent.Picked -> { picked = event.lang; show { copy(language = now.copy(lang = event.lang)) } }
            LanguageEvent.Continue -> { answering = true; scope.launch { if (!change { store.choose(Choice.Language(now.lang.code)) }) notAsked() } }
        }
    }

    // ---------------------------------------------------------------- for the activity

    /** The page is in front again: the app came back, or what lay over it has gone. */
    fun inFront() {
        if (!going) { leaving?.cancel(); away = false }
        asked.value = asked.value.copy(round = asked.value.round + 1)
    }

    /** The phone's language, clock or time zone is another one. */
    fun phoneChanged() { asked.value = asked.value.copy(round = asked.value.round + 1) }

    /** Back closes what is uppermost. false: nothing is, and the app goes to the background; so it does from [LanguageState], where leaving chooses nothing. */
    fun back(): Boolean {
        val s = shown.value
        when {
            s.inSettings && s.settings.window != null -> show { copy(settings = settings.copy(window = null)) }
            s.inSettings -> show { copy(inSettings = false) }
            s.home.window != null -> closeWindow()
            searching || s.home.query.isNotEmpty() -> closeSearch()
            else -> return false
        }
        return true
    }

    /**
     * A favourite was taken off in a document, and the user has come back while it could still be undone ([left] ms). [record], [index]: the JSON and the place
     * it had. The page goes on counting for its own copy; the store does not let it delete one that is a favourite again.
     */
    fun removedInDocument(record: String, index: Int, left: Long) {
        if (left <= 0) return
        scope.launch {
            val removed = attempt("undo") { withContext(work) { store.removedByPage(record, index) } } ?: return@launch
            val id = toast(t("Tanlanganlardan olib taşlandi"), t("Qaytariş"), left) { restore(removed) }
            // Not by the toast's own time: that begins when it is drawn, which on a window nobody sees may be much later, when the page has long deleted the copy.
            delay(left); clear(id)
        }
    }

    // ---------------------------------------------------------------- away from the page

    /** Something was tapped that leads away; until the page is in front again no other tap counts. But not for ever: a tap that comes much later proves that it is. */
    private var away = false
    /** What was tapped has not said yet whether something came in front. */
    private var going = false
    private var leaving: Job? = null

    private fun leave(place: String, go: suspend () -> Boolean) {
        if (away) return
        away = true; going = true
        leaving = scope.launch {
            var went = false
            try { went = attempt(place) { go() } == true } finally { going = false; if (!went) away = false }
            if (!went) return@launch
            delay(AWAY_MS)          // ended by inFront() alone, which gives the page back itself
            away = false
        }
    }

    // ---------------------------------------------------------------- the home page

    private var searching = false
    /** What the dialog for a name is about. */
    private sealed interface Named
    private class Renamed(val favourite: Favourite) : Named
    private class Added(val uri: String, val facts: FileFacts) : Named
    private var named: Named? = null
    /** A file is on its way to the shelf: no second one meanwhile. */
    private var adding = false

    fun on(event: HomeEvent) {
        when (event) {
            is HomeEvent.PictureInSight -> pictures.inSight(event.key)
            is HomeEvent.PictureOutOfSight -> pictures.outOfSight(event.key)
            is HomeEvent.Searching -> searching = event.on
            else -> if (!shown.value.inSettings && shown.value.language == null) onPage(event)          // a finger that was still down when the page went
        }
    }

    private fun onPage(event: HomeEvent) {
        when (event) {
            HomeEvent.Settings -> if (!away) { closeSearch(); closeWindow(); show { copy(inSettings = true) } }
            HomeEvent.NewDocument -> leave("new") { host.newDocument() }
            HomeEvent.PickFile -> leave("pick") { host.pickFile() }
            is HomeEvent.Open -> leave("open") { open(event.file) }
            is HomeEvent.Hold -> if (!away && shown.value.home.window == null) window(HomeWindow.Actions(event.file))
            is HomeEvent.ShelfFolded -> show { copy(home = home.copy(shelfOpen = event.open)) }
            is HomeEvent.SearchTyped -> search { copy(query = event.text) }
            HomeEvent.SearchClosed -> closeSearch()
            is HomeEvent.Action -> {
                if (shown.value.home.window !is HomeWindow.Actions) return
                closeWindow()
                scope.launch { act(event.file, event.what) }
            }
            is HomeEvent.Named -> {
                val about = named ?: return
                closeWindow()
                scope.launch { if (about is Added) add(about, event.typed) else if (about is Renamed) rename(about.favourite, event.typed) }
            }
            HomeEvent.WindowClosed -> closeWindow()
            is HomeEvent.PictureInSight, is HomeEvent.PictureOutOfSight, is HomeEvent.Searching -> {}
        }
    }

    private fun window(window: HomeWindow?) = show { copy(home = home.copy(window = window)) }
    private fun closeWindow() { named = null; window(null) }
    private fun search(change: HomeState.() -> HomeState) { show { copy(home = home.change()) }; asked.value = asked.value.copy(query = shown.value.home.query) }
    private fun closeSearch() { searching = false; search { searchClosed() } }

    /** openRecent() and the tap on a favourite in web/index.html: a file that is gone leaves the recent list, a favourite stays with a warning. */
    private suspend fun open(file: HomeFile): Boolean {
        // null: no answer in all that time, or an error
        val opened = attempt("open") { withTimeoutOrNull(OPEN_MS) { host.open(file.uri, file.id) } }
        if (opened == Opened.Yes) { missing { this - file.uri }; return true }
        if (opened == Opened.Left) return false
        if (opened == null) { toast(t("Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing.")); return false }
        if (file.shelf) {
            missing { this + file.uri }
            toast(t("Fayl endi mavjud emas yoki unga ruxsat yöq. U tanlanganlarda qoladi — kerak bölmasa, uni bosib turib olib taşlang."), ms = 5000)
        } else {
            toast(t("Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing."))
            change { store.forget(file.uri) }
        }
        return false
    }

    private suspend fun act(file: HomeFile, what: FileAction) {
        when (what) {
            FileAction.Forget -> change { store.forget(file.uri) }
            FileAction.Favourite -> ask(file)
            FileAction.Rename, FileAction.Unfavourite -> {
                val favourite = attempt("find") { withContext(work) { favouriteFor(file) } } ?: return
                if (what == FileAction.Unfavourite) remove(favourite)
                else if (isFree()) { named = Renamed(favourite); window(HomeWindow.Naming(favourite.name, favourite.title, adding = false)) }
            }
        }
    }

    private fun favouriteFor(file: HomeFile): Favourite? = store.library.favourites.let { all -> if (file.id != null) all.firstOrNull { it.id == file.id } else favouriteOf(file.uri, all) }
    /** The page is still there and nothing lies over it: what was asked for may be shown now. */
    private fun isFree() = !away && !shown.value.inSettings && shown.value.home.window == null

    /** starRecent(): a favourite needs a file that can be read, so the phone is asked first, and then the user for a name. */
    private suspend fun ask(file: HomeFile) {
        if (adding) { toast(t("Saqlanmoqda…")); return }
        if (attempt("find") { withContext(work) { favouriteFor(file) } } != null) return          // the window was opened before it became one
        val facts = attempt("look") { host.look(file.uri) }
        if (facts == null) toast(t("Fayl topilmadi yoki unga ruxsat tugagan. Uni qaytadan oçing."))
        else if (isFree()) { named = Added(file.uri, facts); window(HomeWindow.Naming(facts.name, adding = true)) }
    }

    /** addFav() */
    private suspend fun add(about: Added, typed: String) {
        if (adding) return
        adding = true
        try {
            toast(t("Saqlanmoqda…"), ms = 60_000)
            val kept = attempt("keep") { host.keep(about.uri) } ?: Kept.Failed
            if (kept !is Kept.File) { toast(t(if (kept == Kept.TooBig) "Fayl juda katta: uni tanlanganlarga saqlab bölmaydi." else "Tanlanganlarga qöşib bölmadi.")); return }
            val now = clock.now()
            val name = limitedName(kept.facts.name.ifEmpty { about.facts.name }.substringAfterLast('/'))
            val size = kept.facts.size ?: about.facts.size
            val favourite = Favourite(
                "f" + now.toString(36) + Random.nextInt(ID_END).toString(36).padStart(4, '0'), kept.uri, about.uri, name, cleanTitle(typed, name), extensionOf(name),
                kept.facts.mime.ifEmpty { about.facts.mime }, size, now, kept.copied, fileKey(name, size),
            )
            if (change { store.add(favourite) }) toast(t(if (kept.copied) "Tanlanganlarga qöşildi — nusxasi ilova içida saqlandi" else "Tanlanganlarga qöşildi"))
            else {
                if (kept.copied && kept.uri != about.uri) attempt("copy") { host.deleteCopy(kept.uri) }          // the copy that was just made is on no list
                toast(t("Tanlanganlarga qöşib bölmadi."))
            }
        } finally { adding = false }
    }

    private suspend fun rename(favourite: Favourite, typed: String) {
        if (!change { store.rename(favourite, cleanTitle(typed, favourite.name)) }) toast(t("Tanlanganlar röyxatini saqlab bölmadi."))
    }

    /** removeFav(): the app's own copy goes when nobody can undo it any more, or with the next start. */
    private suspend fun remove(favourite: Favourite) {
        val removed = attempt("remove") { withContext(work) { store.remove(favourite) } }
        if (removed === TakenOff.Already) return
        if (removed == null) { toast(t("Tanlanganlar röyxatini saqlab bölmadi.")); return }
        val folder = if (favourite.copied) ownCopyFolder(favourite.uri) else null
        if (folder != null) { change { store.setCopyGone(folder, true); true }; offered += folder }
        var undone = false
        val id = toast(t("Tanlanganlardan olib taşlandi"), t("Qaytariş"), UNDO_MS) { undone = true; if (folder != null) offered -= folder; restore(removed) }
        if (folder != null) scope.launch {
            delay(UNDO_OVER_MS)
            if (!undone) { clear(id); offered -= folder; deleteCopies(listOf(folder)) }          // all on one thread: from here on nobody can tap "Qaytariş" any more
        }
    }

    /** Copies whose favourite can be brought back at this moment. */
    private val offered = HashSet<String>()

    private suspend fun restore(removed: TakenOff) {
        val folder = ownCopyFolder(removed.uri)
        if (folder != null) change { store.setCopyGone(folder, false); true }
        if (!change { store.restore(removed) }) toast(t("Tanlanganlar röyxatini saqlab bölmadi."))
    }

    /** Before the page has spoken a favourite may be missing in the list that is one: then this waits for another start. */
    private suspend fun deleteCopies(folders: List<String>) {
        val free = attempt("gone") { withContext(work) { if (!store.library.isSource) emptyList() else folders.filter { it in store.goneCopies }.onEach { store.setCopyGone(it, false) } } }
        for (folder in free.orEmpty()) attempt("copy") { host.deleteCopy(ownCopyAddress(folder)) }
    }

    /** What the last run did not come to. Not at once: another screen of the app may just be offering its undo. */
    private suspend fun finishRemovals() {
        store.changes.map { it.isSource }.distinctUntilChanged().collectLatest { sure ->
            if (!sure) return@collectLatest
            val before = attempt("gone") { withContext(work) { store.goneCopies } }.orEmpty()
            delay(LEFT_OVER_MS)
            if (before.isNotEmpty()) deleteCopies(before - offered)
        }
    }

    private fun missing(change: Set<String>.() -> Set<String>) { asked.value = asked.value.copy(missing = asked.value.missing.change()) }

    /** Which favourites can still be opened: at the start, when the page comes back, and when there are others. */
    private suspend fun checkFavourites() {
        combine(store.changes, asked.map { it.round }.distinctUntilChanged()) { library, round -> library to round }.conflate()
            .map { (library, round) -> (if (library.isRead) attempt("lists") { withContext(reading) { library.favourites.map { it.uri } } }.orEmpty() else emptyList()) to round }.distinctUntilChanged()
            .collectLatest { (uris, _) ->
                val there = if (uris.isEmpty()) emptyList() else attempt("available") { host.available(uris) } ?: return@collectLatest
                if (there.size == uris.size) missing { uris.filterIndexedTo(HashSet()) { i, _ -> !there[i] } }
            }
    }

    // ---------------------------------------------------------------- the small pictures

    private suspend fun indexPictures(library: HomeLibrary) {
        if (!library.isRead) return
        val on = library.settings.filePictures
        val ids = if (!on) emptyMap() else attempt("index") {
            withContext(reading) {
                val allowed = allowedPictures(library.favourites, library.recent)
                library.pictures.filterKeys { it in allowed }.mapValues { it.value.id }
            }
        } ?: return
        val were = shown.value.home.pictures != null
        if (on != were) show { copy(home = home.copy(pictures = if (on) emptyMap() else null)) }
        pictures.index(ids)
    }

    private val keeper = PictureKeeper()
    private var cleared = false

    /** A picture goes when its file leaves the lists: a page that would see to it may not be there. A favourite that was just taken off keeps its own as long as an undo is offered. */
    private suspend fun keepPictures() {
        while (true) {
            val next = attempt("pictures") {
                withContext(work) {
                    val library = store.library
                    if (!library.isSource) null          // a file may be missing in these lists that is in the page's
                    else if (!library.settings.filePictures) { if (!cleared || library.pictures.isNotEmpty()) { store.forgetPictures(); files.clear(); cleared = true }; null }
                    else {
                        cleared = false
                        store.dropPictures(keeper.toDrop(library.pictures.keys, library.favourites, library.recent, clock.elapsed())).let { if (it.isNotEmpty()) files.drop(it) }
                        keeper.nextCheck()
                    }
                }
            } ?: return
            delay((next - clock.elapsed()).coerceAtLeast(0) + 100)
        }
    }

    // ---------------------------------------------------------------- Settings

    fun on(event: SettingsEvent) {
        if (!shown.value.inSettings) return
        when (event) {
            SettingsEvent.Back -> if (!away) { closeSheet(); show { copy(inSettings = false) } }
            SettingsEvent.Languages -> if (!away && shown.value.settings.window == null) sheet(SettingsWindow.Languages)
            is SettingsEvent.LanguagePicked -> { closeSheet(); choose(Choice.Language(event.lang.code)) }
            SettingsEvent.TextSizes -> if (!away && shown.value.settings.window == null) sheet(SettingsWindow.TextSizes)
            is SettingsEvent.TextSizePicked -> scope.launch { attempt("text") { host.chooseText(event.choice) } }
            is SettingsEvent.ThemePicked -> choose(Choice.Theme(event.theme.code))
            is SettingsEvent.NightReading -> choose(Choice.NightReading(event.on))
            is SettingsEvent.KeepAwake -> choose(Choice.KeepAwake(event.on))
            is SettingsEvent.FilePictures -> choose(Choice.FilePictures(event.on))
            SettingsEvent.PrivacyPolicy -> leave("privacy") { host.openPrivacyPolicy() }
            SettingsEvent.Licences -> leave("licences") { host.openLicences() }
            SettingsEvent.OldHome -> { closeSheet(); leave("look") { host.oldHome() } }
            SettingsEvent.Diagnosis -> if (!away && shown.value.settings.window == null && diagnosing?.isActive != true) diagnosing = scope.launch { diagnose() }
            is SettingsEvent.CopyDiagnosis -> scope.launch { toast(t(if (attempt("clipboard") { host.copy(event.text) } == true) "Nusxa olindi" else "Nusxa olib bölmadi")) }
            SettingsEvent.ClearJournals -> scope.launch {
                if (attempt("clear") { host.clearJournals() } == null) return@launch
                about()?.let { now -> diagnosis { copy(about = now) } }
                toast(t("Jurnal tozalandi"))
            }
            SettingsEvent.WindowClosed -> closeSheet()
        }
    }

    private var diagnosing: Job? = null
    /** Cannot be stopped, and another one would only wait for it. */
    private var checking: Deferred<StoreCheck?>? = null

    /** The phone's font size has changed, or the choice, on whichever screen: the text of everything here goes by it. */
    fun textSize(now: TextSetting) = show { copy(settings = settings.copy(text = now)) }

    private fun sheet(window: SettingsWindow?) = show { copy(settings = settings.copy(window = window)) }
    private fun closeSheet() { diagnosing?.cancel(); sheet(null) }
    private fun choose(choice: Choice) { scope.launch { change { store.choose(choice) } } }          // refused: the switch goes back to what is stored, as on the web
    private suspend fun about() = attempt("diagnostics") { host.diagnostics(words, shown.value.settings.theme) }
    private fun diagnosis(change: SettingsWindow.Diagnosis.() -> SettingsWindow.Diagnosis) { (shown.value.settings.window as? SettingsWindow.Diagnosis)?.let { sheet(it.change()) } }

    private suspend fun diagnose() {
        val about = about() ?: return
        if (!shown.value.inSettings || shown.value.settings.window != null) return
        sheet(SettingsWindow.Diagnosis(about, oldHome = attempt("look") { host.hasOldHome() } == true))
        val check = checking?.takeIf { it.isActive } ?: scope.async { attempt("check") { withContext(reading) { store.check() } } }.also { checking = it }
        val answer = withTimeoutOrNull(CHECK_MS) { check.await() } ?: StoreCheck.Failed
        diagnosis { copy(store = answer) }
    }

    // ---------------------------------------------------------------- toasts

    private var toasts = 0L
    private var action: (suspend () -> Unit)? = null

    private fun toast(text: String, label: String? = null, ms: Long = 3000, act: (suspend () -> Unit)? = null): Long {
        action = act
        show { copy(toast = AppToast(++toasts, text, label, ms)) }
        return toasts
    }

    private fun clear(id: Long) { if (shown.value.toast?.id == id) { action = null; show { copy(toast = null) } } }

    fun on(event: ToastEvent) {
        when (event) {
            is ToastEvent.Gone -> clear(event.id)
            is ToastEvent.Action -> {
                val act = action
                if (shown.value.toast?.id != event.id || act == null) return
                clear(event.id)
                scope.launch(start = CoroutineStart.UNDISPATCHED) { act() }          // what it says first ("undone") holds from this moment
            }
        }
    }

    // ---------------------------------------------------------------- small things

    /** A change in the store. false: it did not take it. */
    private suspend fun change(what: () -> Boolean): Boolean = attempt("change") { withContext(work) { what() } } == true

    /** null: it failed, and the journal knows. A cancellation is one too, unless it is this work that is cancelled: the phone's side may give up something of its own (a page that is gone, a time limit). */
    private suspend inline fun <T> attempt(place: String, what: () -> T): T? = try { what() } catch (e: Throwable) {
        if (e is CancellationException) currentCoroutineContext().ensureActive()
        report(place, e)
        null
    }

    /** The class and the line alone: a message may quote an address or a name. */
    private fun report(place: String, e: Throwable) {
        val at = e.stackTrace.firstOrNull { it.className.startsWith("uz.bitik.") }
        try { host.failed("home.$place", e.javaClass.name + if (at == null) "" else " at ${at.fileName}:${at.lineNumber}") } catch (_: Throwable) { /* the report must not break the page */ }
    }

    // Last: on a scope that begins at once (Dispatchers.Main.immediate) these run now, and need all of the above.
    init {
        scope.launch { waitForPage() }
        if (asksLanguage) scope.launch { delay(STORE_COMES_MS); if (shown.value.language?.ready == false) notAsked() }
        scope.launch { combine(store.changes, asked, ::Pair).conflate().collectLatest { (library, asked) -> makeLists(library, asked) } }
        scope.launch { store.changes.collectLatest(::indexPictures) }
        scope.launch { store.changes.collectLatest { keepPictures() } }
        scope.launch { checkFavourites() }
        scope.launch { finishRemovals() }
    }

    companion object {
        /** docs/native-migration.md, "Manba qanday almashadi". */
        const val PAGE_COMES_MS = 10_000L
        /** So long a slow phone may take to bring the next window. */
        const val AWAY_MS = 2_000L
        /** A file in the cloud may never come. */
        const val OPEN_MS = 20_000L
        /** Longer than PageStore gives it for a page: after that the home page comes without a question. */
        const val STORE_COMES_MS = 4_000L
        const val UNDO_MS = 5_000L
        /** As on the web: a little longer than the toast is seen. */
        const val UNDO_OVER_MS = 5_500L
        const val LEFT_OVER_MS = 6_000L
        const val CHECK_MS = 8_000L
        private const val PICTURES_AT_ONCE = 2
        /** 36⁴ */
        private const val ID_END = 1_679_616
    }
}
