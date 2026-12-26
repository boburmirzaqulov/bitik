package uz.bitik.home

import kotlinx.coroutines.flow.Flow
import uz.bitik.home.settings.StoreCheck
import uz.bitik.rules.Favourite
import uz.bitik.rules.ReadingPosition
import uz.bitik.rules.RecentFile
import uz.bitik.rules.Thumbnail

/** What is stored, at one moment. The lists are made from their texts when they are first asked for: not on the screen's thread. */
interface HomeLibrary {
    /** The files have been looked at. Before that nothing is known, not even the language. */
    val isRead: Boolean
    /** The database could be read. Without it nobody can say that something was never chosen. */
    val isWhole: Boolean
    /** These are the user's lists for certain. Until then they may lack something, and an empty one is not "no files". */
    val isSource: Boolean
    val recent: List<RecentFile>
    val favourites: List<Favourite>
    val positions: Map<String, ReadingPosition>
    val pictures: Map<String, Thumbnail>
    val settings: HomeSettings
}

/** As stored; null: the user never touched it. */
data class HomeSettings(val language: String? = null, val theme: String? = null, val nightReading: Boolean = false, val keepAwake: Boolean = false, val filePictures: Boolean = true)

/** A favourite that was taken off the shelf, as the store needs it to put it back: the same record at the same place. */
interface TakenOff {
    val uri: String
    data object Already : TakenOff { override val uri get() = "" }
}

/** A choice in Settings on its way to the store. */
sealed interface Choice {
    data class Language(val code: String) : Choice
    data class Theme(val code: String) : Choice
    data class NightReading(val on: Boolean) : Choice
    data class KeepAwake(val on: Boolean) : Choice
    data class FilePictures(val on: Boolean) : Choice
}

/**
 * The lists and settings of the user, and what [HomeModel] changes in them. A change is in [library] when the call returns, and false says that it is not:
 * it was refused. Calls may wait for the disk: never on the screen's thread, and one after the other.
 */
interface HomeStore {
    /** As it is at this moment. */
    val library: HomeLibrary
    /** The same, and again whenever it has changed. */
    val changes: Flow<HomeLibrary>

    fun add(favourite: Favourite): Boolean
    fun rename(favourite: Favourite, title: String?): Boolean
    /** null: refused. [TakenOff.Already]: somebody was faster. */
    fun remove(favourite: Favourite): TakenOff?
    /** What a page took off: the JSON of the record and its place in the list. */
    fun removedByPage(record: String, index: Int): TakenOff?
    fun restore(removed: TakenOff): Boolean
    fun forget(uri: String): Boolean
    fun choose(choice: Choice): Boolean
    /** Writes what waits; the language that is chosen is on the disk now. */
    fun languageIsKept(): Boolean
    /** Out of the index; answers the ids of the files that nobody names any more. */
    fun dropPictures(keys: Collection<String>): List<String>
    fun forgetPictures()

    /** The folders of own copies (`ownCopyFolder` of :core:rules) that are to be deleted once nobody can undo it. */
    val goneCopies: List<String>
    fun setCopyGone(folder: String, gone: Boolean)

    /** Compares the store with its second file. Slow. */
    fun check(): StoreCheck
}
