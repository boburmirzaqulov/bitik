package uz.bitik.home

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import kotlinx.coroutines.delay
import uz.bitik.design.BitikDimens
import uz.bitik.design.components.CardPart
import uz.bitik.design.components.CoverRow
import uz.bitik.design.components.CoverRowsGap
import uz.bitik.design.components.CoverRowsPadding
import uz.bitik.design.components.CoverStrip
import uz.bitik.design.components.FavouriteCover
import uz.bitik.design.components.FileFamily
import uz.bitik.design.components.HomeRow
import uz.bitik.design.components.HomeRows
import uz.bitik.design.components.NothingFound
import uz.bitik.design.components.RecentRow
import uz.bitik.design.components.SectionTitle
import uz.bitik.design.components.SectionTitlePlace
import uz.bitik.design.components.ShelfCaption
import uz.bitik.design.components.allCoversColumns
import uz.bitik.design.components.allCoversWidth
import uz.bitik.design.components.homeListPaddingBottom
import uz.bitik.design.components.shelfCoverWidth
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words

/** The favourites and the recent files, `#hMain`: a lazy list, because "Hammasi" and a search among the favourites have no limit. */
@Composable
internal fun HomeFiles(state: HomeState, shown: Shown, insets: WindowInsets, place: HomePlace, modifier: Modifier, say: (HomeEvent) -> Unit) {
    val lists = state.lists ?: NO_LISTS
    val list = place.list
    val rows = place.rows
    val density = LocalDensity.current
    // As wide as the window less what the phone takes on its sides, in whole pixels: 100vw of the web page. The keyboard comes in many steps, in none of which that changes.
    val direction = LocalLayoutDirection.current
    val sides by remember(insets, density, direction) { derivedStateOf { insets.getLeft(density, direction) + insets.getRight(density, direction) } }
    val window = LocalWindowInfo.current.containerSize.width - sides
    val screen = with(density) { window.toDp() }
    val coversRoom = min(screen, BitikDimens.contentMaxWidth) - BitikDimens.gutter * 2

    val (favourites, leavingShelf, recent, leavingRecent, next) = shown
    val entries = remember(favourites, recent, lists.searching, state.shelfOpen, density, coversRoom) {
        homeEntries(favourites, days(recent), lists.searching, state.shelfOpen, with(density) { allCoversColumns(coversRoom) })
    }
    rows.show(remember(entries) { entries.map(HomeEntry::key) })
    KeepPlace(list, place.inList, entries, lists.query)
    KeepPlace(place.strip, place.inStrip, favourites, lists.query)

    fun going(row: HomeEntry.Row): Going<*>? = if (row.day == null) leavingShelf[row.file] else leavingRecent[Dated(row.day, row.file)]
    /** A day leaves as a whole with its last file. */
    fun goingDay(title: String): Going<*>? = recent.filter { it.day == title }.singleOrNull()?.let { leavingRecent[it] }

    LazyColumn(modifier.fillMaxSize(), list, PaddingValues(bottom = density.homeListPaddingBottom())) {
        itemsIndexed(entries, { _, it -> it.key }, { _, it -> it::class }) { i, entry ->
            when (entry) {
                is HomeEntry.ShelfTitle -> HomeRow(rows, i) {
                    val action = if (!entry.foldable) null else if (entry.open) Words.t("Kamroq körsatiş", state.lang) else Words.t("Hammasi · {n}", state.lang, mapOf("n" to entry.count))
                    ShelfCaption(Words.t("Tanlanganlar", state.lang), action = action, expanded = entry.open) {
                        // folding a long grid: stay at the shelf
                        if (entry.open) list.requestScrollToItem(0)
                        say(HomeEvent.ShelfFolded(!entry.open))
                    }
                }
                is HomeEntry.Strip -> HomeRow(rows, i, gutter = 0.dp) {
                    val width = with(density) { shelfCoverWidth(screen) }
                    CoverStrip(entry.files.size, { entry.files[it].key }, width, entry.files.indexOfFirst(HomeFile::missing), state = place.strip, open = { n -> leavingShelf[entry.files[n]]?.let { { it.coverOpen } } }) { n, there ->
                        val file = entry.files[n]
                        val out = leavingShelf[file]
                        Cover(file, state, width, there.goingOut(out, scales = false).focusNext(next, file.key), out != null, say)
                    }
                }
                is HomeEntry.Covers -> HomeRow(rows, i, gutter = 0.dp, above = if (entry.row == 0) CoverRowsPadding else 0.dp, below = if (entry.last) CoverRowsPadding else CoverRowsGap) {
                    val width = with(density) { allCoversWidth(coversRoom) }
                    CoverRow(width) {
                        for (file in entry.files) androidx.compose.runtime.key(file.key) {
                            val out = leavingShelf[file]
                            Cover(file, state, width, Modifier.goingOut(out, scales = true).focusNext(next, file.key), out != null, say)
                        }
                    }
                }
                is HomeEntry.DayTitle -> {
                    val out = goingDay(entry.title)
                    HomeRow(rows, i, Modifier.slidingOut(out), open = out?.let { { it.rowOpen } }) { SectionTitle(entry.title, place = if (entry.first) SectionTitlePlace.First else SectionTitlePlace.Next) }
                }
                is HomeEntry.Row -> {
                    val part = CardPart(entry.index == 0, entry.index == entry.count - 1)
                    val out = going(entry)
                    val whole = out != null && entry.count == 1          // with its card
                    HomeRow(
                        rows, i, if (whole) Modifier.slidingOut(out) else Modifier, part = part,
                        above = if (entry.day == null && entry.index == 0) BitikDimens.Home.favouriteRowsMarginTop else 0.dp, open = out?.let { { it.rowOpen } },
                    ) { FileRow(entry, state, part.clip.then(if (whole) Modifier else Modifier.slidingOut(out)).focusNext(next, entry.key), out != null, say) }
                }
                HomeEntry.Nothing -> HomeRow(rows, i) { NothingFound(Words.t("Heç narsa topilmadi", state.lang)) }
            }
        }
    }
}

private val NO_LISTS = HomeLists("", emptyList(), emptyList(), searching = false, firstRun = false)

/** Where the page stands: how far it and the strip of covers are scrolled, what stood there, and how high its rows came out. They belong together. */
@Stable
class HomePlace(val list: LazyListState = LazyListState(), val strip: LazyListState = LazyListState(), val rows: HomeRows = HomeRows()) {
    internal val inList = Stood()
    internal val inStrip = Stood()
}

/** What a list had when it was shown last. Here and not in the composition: the files may change while the page is away. */
internal class Stood { var entries: List<Any>? = null; var query = "" }

@Composable
fun rememberHomePlace(): HomePlace {
    val list = rememberLazyListState()
    val strip = rememberLazyListState()
    return remember(list, strip) { HomePlace(list, strip) }
}

/** The files of the page as they are shown: those of the state and those that are on their way out. */
internal data class Shown(val favourites: List<HomeFile>, val leavingShelf: Leaving<HomeFile>, val recent: List<Dated>, val leavingRecent: Leaving<Dated>, val next: NextFocus) {
    val someGo: Boolean get() = leavingShelf.all.isNotEmpty() || leavingRecent.all.isNotEmpty()
}

/** Asked above the page: the welcome must wait until the last file is gone. */
@Composable
internal fun rememberShown(known: HomeLists?): Shown {
    val lists = known ?: NO_LISTS
    val next = remember { NextFocus() }
    val gone: (HomeFile, List<HomeFile>) -> Unit = { file, shown -> next.after(file, shown) }
    val (favourites, leavingShelf) = rememberLeaving(lists.favourites, lists.query, if (lists.searching) Going.ROW_MS else Going.CLOSE_MS, HomeFile::key, gone)
    val dated = remember(lists.days) { lists.days.flatMap { day -> day.files.map { Dated(day.title, it) } } }
    val (recent, leavingRecent) = rememberLeaving(dated, lists.query, Going.ROW_MS, { it.file.key }) { it, shown -> gone(it.file, shown.map(Dated::file)) }
    if (next.key != null) LaunchedEffect(next.key) { repeat(3) { withFrameNanos { } }; next.key = null }          // out of sight: it may not take the focus whenever it comes
    return Shown(favourites, leavingShelf, recent, leavingRecent, next)
}

internal data class Dated(val day: String, val file: HomeFile)

/** Files one after the other under the same caption, as they stand: one that goes out stays in its day. */
private fun days(files: List<Dated>): List<HomeDay> = buildList {
    var from = 0
    for (i in 1..files.size) if (i == files.size || files[i].day != files[from].day) {
        if (from < files.size) add(HomeDay(files[from].day, files.subList(from, i).map(Dated::file)))
        from = i
    }
}

/** What can be done with a file, by a finger, a mouse or a key; nothing once it [leaves], also for a finger that lay on it before. */
@Composable
private fun rememberTouch(file: HomeFile, leaves: Boolean, say: (HomeEvent) -> Unit): Touch {
    val view = LocalView.current
    val here by rememberUpdatedState(!leaves)
    return remember(file, view, say) {
        val hold = { if (here) say(HomeEvent.Hold(file)) }
        Touch({ if (here) say(HomeEvent.Open(file)) }, menu = hold) { if (here) view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); hold() }
    }
}

private class Touch(val open: () -> Unit, val menu: () -> Unit, val hold: () -> Unit)

@Composable
private fun Cover(file: HomeFile, state: HomeState, width: Dp, modifier: Modifier, leaves: Boolean, say: (HomeEvent) -> Unit) {
    val touch = rememberTouch(file, leaves, say)
    FavouriteCover(
        file.label, file.tag, file.family, width, touch.open, modifier.outOfReach(leaves).menuKey(touch.menu), picture(file, state, say),
        missingLabel = if (file.missing) Words.t("Oçib bölmaydi", state.lang) else null, longClickLabel = Words.t("Boşqa amallar", state.lang), onLongClick = touch.hold,
    )
}

@Composable
private fun FileRow(row: HomeEntry.Row, state: HomeState, modifier: Modifier, leaves: Boolean, say: (HomeEvent) -> Unit) = with(row.file) {
    val touch = rememberTouch(this, leaves, say)
    RecentRow(
        name, meta, tag, family, row.index, touch.open, modifier.outOfReach(leaves).menuKey(touch.menu), time,
        // not in a list of nothing but favourites
        favouriteLabel = if (starred && !shelf) Words.t("Tanlangan", state.lang) else null,
        // only a photo shows itself in a row: the first page of a document is too small to be known there
        picture = if (family == FileFamily.Image) picture(this, state, say) else null,
        longClickLabel = Words.t("Boşqa amallar", state.lang), onLongClick = touch.hold, wholeMeta = missing,
    )
}

@Composable
private fun picture(file: HomeFile, state: HomeState, say: (HomeEvent) -> Unit): ImageBitmap? {
    val pictures = state.pictures ?: return null
    DisposableEffect(file.pictureKey) {
        say(HomeEvent.PictureInSight(file.pictureKey))
        onDispose { say(HomeEvent.PictureOutOfSight(file.pictureKey)) }
    }
    return pictures[file.pictureKey]
}

/**
 * A lazy list holds on to its first item in sight and moves with it: the first favourite, put over "Bugun", would be above the edge of the
 * screen, and a favourite put before all others beyond the edge of the strip. Both stay at their place instead, as the web's do, and a search
 * begins at the top.
 */
@Composable
private fun KeepPlace(list: LazyListState, was: Stood, entries: List<Any>, query: String) {
    SideEffect {
        if (was.entries == null) { /* shown for the first time: where it begins, or where Android kept it */ }
        else if (was.query != query) list.requestScrollToItem(0)
        else if (was.entries != entries) list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        was.entries = entries
        was.query = query
    }
}

// ---------- a file that goes ----------

/** `translateX(-36px)` */
private val ASIDE = 36.dp

private fun Modifier.slidingOut(out: Going<*>?): Modifier = if (out == null) this else graphicsLayer { translationX = -ASIDE.toPx() * out.slid; alpha = 1 - out.slid }

/** A cover of the strip is cut while its place closes; one among all of them shrinks to nine tenths where it stands. */
private fun Modifier.goingOut(out: Going<*>?, scales: Boolean): Modifier = if (out == null) this else graphicsLayer {
    alpha = out.coverOpen
    if (scales) { scaleX = .9f + .1f * out.coverOpen; scaleY = scaleX }
}

/** What goes is not there any more for a finger, for the keys and for a screen reader: `pointer-events:none` of animateOut(). A list can still be dragged by it. */
private fun Modifier.outOfReach(leaves: Boolean): Modifier = if (!leaves) this else focusProperties { canFocus = false }.clearAndSetSemantics { }.pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { if (it.changedToDown()) it.consume() } }
}

/** With keys: when the file with the focus is gone, the next one has it, or the one before. dropRecent() of web/index.html. */
internal class NextFocus {
    var key by mutableStateOf<String?>(null)
    fun after(file: HomeFile, shown: List<HomeFile>) { val i = shown.indexOfFirst { it.key == file.key }; key = (shown.getOrNull(i + 1) ?: shown.getOrNull(i - 1))?.key }
}

@Composable
private fun Modifier.focusNext(next: NextFocus, key: String): Modifier {
    val requester = remember { FocusRequester() }
    val input = LocalInputModeManager.current
    if (next.key == key) LaunchedEffect(key) {
        // by touch nothing has the focus, and nothing should be marked
        if (input.inputMode == InputMode.Keyboard) requester.requestFocus()
        next.key = null
    }
    return focusRequester(requester)
}

// ---------- fingers, a mouse, keys ----------

/** The menu key, Shift+F10 and the right button of a mouse do what a hold does: `contextmenu` of the web. */
private fun Modifier.menuKey(open: () -> Unit): Modifier = onKeyEvent {
    val asks = it.key == Key.Menu || (it.key == Key.F10 && it.isShiftPressed)
    if (asks && it.type == KeyEventType.KeyUp) open()
    asks
}.pointerInput(open) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) { event.changes.forEach { it.consume() }; open() }
        }
    }
}

/** Every tap on the page, wherever it goes: a browser takes the focus from a field then, Compose does not. Not a drag: scrolling the results leaves the keyboard. */
internal fun Modifier.tapped(onTap: (Offset) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        while (true) {
            val finger = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if ((finger.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            if (!finger.pressed) { onTap(down.position); break }
        }
    }
}
