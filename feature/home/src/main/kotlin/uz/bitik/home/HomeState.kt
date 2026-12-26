package uz.bitik.home

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import uz.bitik.i18n.Lang
import uz.bitik.rules.SHELF_FOLD

/**
 * All that the home page shows. The screen knows nothing else, and says what the user does as a [HomeEvent]; what follows from that is the
 * next state. Its own business is only what no other part of the app asks for: how far a list is scrolled, the cursor, what is pressed, how a
 * row goes away.
 */
@Immutable
data class HomeState(
    val lang: Lang,
    /** Null: not known yet. That is not the same as empty: nobody who has files may be told "Birinçi faylni oçing". Header and buttons are there. New ones: [with]. */
    val lists: HomeLists? = null,
    /** What is looked for, as it was typed ([HomeEvent.SearchTyped]). */
    val query: String = "",
    /**
     * One more each time somebody other than the field itself changes [query] (Back closes the search: [searchClosed]). Only then does the field take
     * the text from here: a state that is a letter behind the keyboard must not take that letter away.
     */
    val searchRound: Int = 0,
    /** "Hammasi": all covers in rows. Counts only while there are more of them than the strip shows, and is forgotten when there are not ([with]). */
    val shelfOpen: Boolean = false,
    /** The small pictures there are, by [HomeFile.pictureKey]. Null: they are turned off in Settings, and nobody asks for any. */
    val pictures: Map<String, ImageBitmap>? = emptyMap(),
    val window: HomeWindow? = null,
) {
    /** The state with other files. A shelf that was open and has become short is folded from then on, also when a file comes back: renderFav() of web/index.html. */
    fun with(lists: HomeLists): HomeState = copy(lists = lists, shelfOpen = shelfOpen && (lists.searching || lists.favourites.size > SHELF_FOLD))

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

enum class FileAction { Favourite, Rename, Unfavourite, Forget }

/**
 * What the user did.
 *
 * Who stops a second tap: a window ([HomeWindow]) answers once, with an [Action], a name or that it is closed, and whoever hears it must take the
 * window away then, and be seen without it for a frame: an equal one in the same frame is the one that has answered, and says nothing any more. What leads away from the page ([Settings], [NewDocument], [PickFile], [Open]) comes as often as it is tapped, because the
 * page cannot know when the user is back: the view model takes the first and no other until the page is in front again.
 */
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
    /** The field has the cursor or a text: Back closes the search then. Off also when the page goes away. */
    data class Searching(val on: Boolean) : HomeEvent
    /** Escape in the field. */
    data object SearchClosed : HomeEvent
    data class Action(val file: HomeFile, val what: FileAction) : HomeEvent
    /** [typed] as it stands in the field; `cleanTitle` of :core:rules makes a title of it. */
    data class Named(val typed: String) : HomeEvent
    data object WindowClosed : HomeEvent
    /**
     * A place for a picture came into sight, or went. Always in pairs, but not one by one: two places may want the same picture (a favourite among the
     * recent files, and the strip measures one cover more), and it can go when as many are gone as came. There may be no such picture.
     */
    data class PictureInSight(val key: String) : HomeEvent
    data class PictureOutOfSight(val key: String) : HomeEvent
}
