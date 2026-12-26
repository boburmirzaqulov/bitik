package uz.bitik.home

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import uz.bitik.i18n.Lang

/**
 * All that the home page shows. The screen knows nothing else, and says what the user does as a [HomeEvent]; what follows from that is the
 * next state. Its own business is only what no other part of the app asks for: how far a list is scrolled, the cursor, what is pressed, how a
 * row goes away.
 */
@Immutable
data class HomeState(
    val lang: Lang,
    /** Null: not known yet. That is not the same as empty: nobody who has files may be told "Birinçi faylni oçing". Header and buttons are there. */
    val lists: HomeLists? = null,
    /** What is looked for, as it was typed ([HomeEvent.SearchTyped]). */
    val query: String = "",
    /**
     * One more each time somebody other than the field itself changes [query] (Back closes the search: [searchClosed]). Only then does the field take
     * the text from here: a state that is a letter behind the keyboard must not take that letter away.
     */
    val searchRound: Int = 0,
    /** "Hammasi": all covers in rows. Counts only while there are more of them than the strip shows. */
    val shelfOpen: Boolean = false,
    /** The small pictures there are, by [HomeFile.pictureKey]. Empty when they are turned off in Settings. */
    val pictures: Map<String, ImageBitmap> = emptyMap(),
    val window: HomeWindow? = null,
    val toast: HomeToast? = null,
) {
    /** closeSearch() of web/index.html: the text is gone, and the field lets go of the keyboard. */
    fun searchClosed(): HomeState = copy(query = "", searchRound = searchRound + 1)
}

/** What lies over the page; one at a time. */
@Immutable
sealed interface HomeWindow {
    /** What can be done with a file that was held: fileSheet() of web/index.html. */
    data class Actions(val file: HomeFile) : HomeWindow

    /** What a favourite is to be called: askFavName(). [title]: the name it has already, [adding]: it becomes a favourite only now. */
    data class Naming(val fileName: String, val title: String? = null, val adding: Boolean) : HomeWindow
}

/** A message at the bottom, already in the user's language. [id]: another one with the same words is another toast. */
@Immutable
data class HomeToast(val id: Long, val text: String, val action: String? = null, val ms: Long = 3000)

enum class FileAction { Favourite, Rename, Unfavourite, Forget }

/** What the user did. */
sealed interface HomeEvent {
    data object Settings : HomeEvent
    data object NewDocument : HomeEvent
    /** The phone's file chooser. */
    data object PickFile : HomeEvent
    data class Open(val file: HomeFile) : HomeEvent
    /** Held, or the menu key on it: [HomeWindow.Actions]. The tick is given already. */
    data class Hold(val file: HomeFile) : HomeEvent
    data class ShelfFolded(val open: Boolean) : HomeEvent
    data class SearchTyped(val text: String) : HomeEvent
    /** The field has the cursor or a text: Back closes the search then. */
    data class Searching(val on: Boolean) : HomeEvent
    /** Escape in the field. */
    data object SearchClosed : HomeEvent
    data class Action(val file: HomeFile, val what: FileAction) : HomeEvent
    /** [typed] as it stands in the field; `cleanTitle` of :core:rules makes a title of it. */
    data class Named(val typed: String) : HomeEvent
    data object WindowClosed : HomeEvent
    data class ToastAction(val id: Long) : HomeEvent
    data class ToastGone(val id: Long) : HomeEvent
    /** A file came into sight whose picture is not in the state. Said once each time it comes; there may be none. */
    data class PictureWanted(val key: String) : HomeEvent
}
