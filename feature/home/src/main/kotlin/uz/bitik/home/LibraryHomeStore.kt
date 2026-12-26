package uz.bitik.home

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import uz.bitik.data.Library
import uz.bitik.data.LibraryEdits
import uz.bitik.data.LibraryStore
import uz.bitik.data.WebSetting
import uz.bitik.home.settings.StoreCheck
import uz.bitik.rules.Favourite

/** [HomeStore] over the app's one store. */
class LibraryHomeStore(private val store: LibraryStore) : HomeStore {
    private val edits = LibraryEdits(store)
    override val library: HomeLibrary get() = Known(store.library.value)
    override val changes: Flow<HomeLibrary> = store.library.map(::Known)

    private class Record(val of: LibraryEdits.Removed) : TakenOff { override val uri get() = of.uri }

    private class Known(private val l: Library) : HomeLibrary {
        override val isRead get() = l.read
        override val isWhole get() = l.whole
        override val isSource get() = l.moved
        override val recent get() = l.recentFiles
        override val favourites get() = l.favourites
        override val positions get() = l.readingPositions
        override val pictures get() = l.thumbnails
        override val settings get() = settingsFrom(l::setting)
    }

    override fun add(favourite: Favourite) = edits.addFavourite(favourite)
    override fun rename(favourite: Favourite, title: String?) = edits.renameFavourite(favourite, title)
    override fun remove(favourite: Favourite): TakenOff? = edits.removeFavourite(favourite)?.let { if (it === LibraryEdits.NONE) TakenOff.Already else Record(it) }
    override fun removedByPage(record: String, index: Int): TakenOff? = edits.removedByPage(record, index)?.let(::Record)
    override fun restore(removed: TakenOff) = removed !is Record || edits.restoreFavourite(removed.of)
    override fun forget(uri: String) = edits.forgetRecent(uri)
    override fun choose(choice: Choice) = choice.stored().let { (setting, value) -> edits.set(setting, value) }
    override fun languageIsKept() = edits.isKept(WebSetting.LANGUAGE)
    override fun dropPictures(keys: Collection<String>) = edits.dropPictures(keys)
    override fun forgetPictures() = edits.forgetPictures()
    override val goneCopies get() = edits.goneCopies
    override fun setCopyGone(folder: String, gone: Boolean) = edits.setCopyGone(folder, gone)

    override fun check(): StoreCheck = store.check()?.let { c ->
        StoreCheck.Counts(
            StoreCheck.Count(c.here.favourites, c.copy.favourites), StoreCheck.Count(c.here.recent, c.copy.recent), StoreCheck.Count(c.here.places, c.copy.places),
            StoreCheck.Count(c.here.other, c.copy.other), c.differ, c.failures,
        )
    } ?: StoreCheck.Failed
}

/** The page's words for its settings (web/index.html reads them too). What was never touched has none. */
internal fun settingsFrom(stored: (WebSetting) -> String?) = HomeSettings(
    stored(WebSetting.LANGUAGE), stored(WebSetting.THEME), stored(WebSetting.NIGHT_READING) == "1", stored(WebSetting.KEEP_AWAKE) == "1", stored(WebSetting.FILE_PICTURES) != "0",
)

internal fun Choice.stored(): Pair<WebSetting, String> = when (this) {
    is Choice.Language -> WebSetting.LANGUAGE to code
    is Choice.Theme -> WebSetting.THEME to code
    is Choice.NightReading -> WebSetting.NIGHT_READING to flag(on)
    is Choice.KeepAwake -> WebSetting.KEEP_AWAKE to flag(on)
    is Choice.FilePictures -> WebSetting.FILE_PICTURES to flag(on)
}

private fun flag(on: Boolean) = if (on) "1" else "0"
