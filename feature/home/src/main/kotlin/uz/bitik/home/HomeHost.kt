package uz.bitik.home

import uz.bitik.home.settings.Diagnostics
import uz.bitik.home.settings.ThemeChoice
import uz.bitik.i18n.Lang
import uz.bitik.rules.TextChoice
import uz.bitik.rules.TextSetting

/**
 * What only the phone can do, for [HomeModel]. The activity implements it (step 2.9). Everything is called on the screen's thread; what takes time
 * suspends. A function may throw: it counts as not done, and [failed] hears of it.
 *
 * What leads away from the page answers whether something came in front of it. Then the model takes no second tap for two seconds, or until
 * [HomeModel.inFront] says that the page is in front again: that has to be called for everything that goes, a window of the app itself too.
 */
interface HomeHost {
    /** The phone's file chooser; what is chosen is opened without the model. */
    fun pickFile(): Boolean
    fun newDocument(): Boolean
    /** Shows the document. Cancelled when it takes too long: nothing may come after that. [favouriteId]: it was opened from the shelf. */
    suspend fun open(uri: String, favouriteId: String?): Opened
    /** Asks first whether to leave the app, as for every link. */
    fun openPrivacyPolicy(): Boolean
    fun openLicences(): Boolean
    /** Can the home page that the app had before be had on this phone? */
    fun hasOldHome(): Boolean
    /** From now on that one, for as long as there is one: this screen goes. */
    fun oldHome(): Boolean

    /** What the phone says about the file at [uri]; null: it cannot be read any more. */
    suspend fun look(uri: String): FileFacts?
    /** Makes a lasting favourite of it: a reference if the app may keep it, otherwise a copy of its own. */
    suspend fun keep(uri: String): Kept
    /** Which of them can be opened now, in their order; null: that cannot be told. */
    suspend fun available(uris: List<String>): List<Boolean>?
    /** Deletes the app's own copy at this address, if the store agrees that nobody needs it (`LibraryStore.removeCopy`). */
    fun deleteCopy(uri: String)

    /** The app, the phone, the window and both journals as they are now, for Diagnostika. */
    suspend fun diagnostics(lang: Lang, theme: ThemeChoice): Diagnostics
    fun clearJournals()
    /** false: the clipboard did not take it. */
    fun copy(text: String): Boolean

    /** "Yozuv kattaligi": from now on the app's text is so large, on this screen and every other one. [HomeModel.textSize] then says so. */
    fun chooseText(choice: TextChoice)
    /** The phone's language now, as `Lang.phone` of :core:i18n has it. */
    fun phoneLanguage(): String?
    /** The page did not come in time: the next start need not wait for it. To be remembered. */
    fun pageIsLate()

    /** The language is chosen: nobody is to be asked any more ([HomeStart.asksLanguage]). To be remembered. */
    fun languageIsChosen()

    /** For the journal. [place]: a word of the app's own, [what]: the class of the error and the line of the app. */
    fun failed(place: String, what: String)
}

enum class Opened {
    /** It is in front, or will be in a moment. */ Yes,
    /** The file is gone or may not be read any more, and nothing has happened. */ Gone,
    /** Back came first, or there is no WebView, which the host has said: nothing opens, and the next tap counts at once. */ Left,
}

data class FileFacts(val name: String, val mime: String, val size: Long?)

sealed interface Kept {
    data class File(val uri: String, val facts: FileFacts, val copied: Boolean) : Kept
    data object TooBig : Kept
    data object Failed : Kept
}

/** The time, for everything the model says about it. */
interface HomeClock {
    /** ms since 1970. */
    fun now(): Long
    /** ms since some moment: never set, never back. */
    fun elapsed(): Long
    fun zone(): java.util.TimeZone
}

/** What the activity knows before the store has been read. */
class HomeStart(
    /** The app's version name. */
    val version: String,
    /** As they were the last time, so that nothing changes its language or colour under the user's eyes. */
    val lang: Lang, val theme: ThemeChoice,
    /** There has never been a page here whose storage could know of files: an empty store is really empty. */
    val isNew: Boolean,
    /** A new user has not chosen a language yet: that comes before everything else ([LanguageState][uz.bitik.home.language.LanguageState]). false for whoever had Bitik before, and when it is not known. */
    val asksLanguage: Boolean,
    /** A page was late once ([HomeHost.pageIsLate]). */
    val pageWasLate: Boolean,
    /** How large the text is, from the first frame on. */
    val text: TextSetting,
)
