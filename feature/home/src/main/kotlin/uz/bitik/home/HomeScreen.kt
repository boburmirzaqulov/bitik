package uz.bitik.home

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.ActionSheet
import uz.bitik.design.components.FirstRun
import uz.bitik.design.components.FloatingButtons
import uz.bitik.design.components.HomeHeader
import uz.bitik.design.components.HomePane
import uz.bitik.design.components.HomeSearch
import uz.bitik.design.components.NameDialog
import uz.bitik.design.components.NameDialogWords
import uz.bitik.design.components.NewDocumentButton
import uz.bitik.design.components.OpenFileButton
import uz.bitik.design.components.SearchField
import uz.bitik.design.components.SheetRow
import uz.bitik.design.icons.BitikIcons
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words
import uz.bitik.rules.baseName
import uz.bitik.rules.shownName

/**
 * The home page with all that can lie over it: `#homePane` of web/index.html, the actions of a held file, the dialog for a name. It is
 * drawn from [state] alone and answers with [onEvent]. Inside a `BitikTheme` and [AppToasts]; it fills the window.
 *
 * [insets]: what the phone's bars, a cutout and the keyboard take from the page. The page stands between them, as the web page does
 * (the activity puts the WebView there), and only its colour lies under them.
 *
 * [place] is to be kept by whoever takes the page away and shows it again as it was.
 *
 * Back is not its business: whoever owns the window asks [HomeEvent.Searching] and answers with [HomeState.searchClosed]. What is typed in the
 * field is in the state and nowhere else: an app that Android has stopped comes back without a search, if its state does.
 */
@Composable
fun HomeScreen(
    state: HomeState, onEvent: (HomeEvent) -> Unit, modifier: Modifier = Modifier, insets: WindowInsets = WindowInsets.safeDrawing,
    place: HomePlace = rememberHomePlace(),
) {
    val say by rememberUpdatedState(onEvent)
    val tell = remember { { it: HomeEvent -> say(it) } }
    val lang = state.lang
    val known = state.lists
    val shown = rememberShown(known)
    /** Not before the last file has gone, for which there was a page. */
    val welcome = known != null && known.firstRun && !shown.someGo
    /**
     * Takes the focus from the field. Not `clearFocus()`: with a keyboard attached Android gives the focus of a window back to where it was at once, and the search
     * would never end, Back after Back.
     */
    val nothing = remember { FocusRequester() }
    val field = remember { TextFieldState(state.query) }
    val fieldSource = remember { MutableInteractionSource() }
    val focused by fieldSource.collectIsFocusedAsState()
    SearchText(state, welcome, field, nothing) { say(it) }

    // The floating buttons step aside for the keyboard, and after a tap elsewhere come back a moment later, so that none appears under the
    // finger: syncSearching() of web/index.html.
    val searchable = known != null && !welcome
    val searching = searchable && (focused || field.text.isNotEmpty())
    val lastTap = remember { LastTap() }
    var aside by remember { mutableStateOf(false) }
    LaunchedEffect(searching) {
        if (!searching && aside && lastTap.isRecent()) delay(TAP_LANDS_MS)
        aside = searching
        if (searching || lastTap.searched) say(HomeEvent.Searching(searching))
        lastTap.searched = searching
    }
    DisposableEffect(Unit) { onDispose { if (lastTap.searched) say(HomeEvent.Searching(false)) } }

    Box(modifier.fillMaxSize().focusRequester(nothing).focusTarget().background(BitikTheme.colors.desk).windowInsetsPadding(insets)) {
        HomePane(
            place.rows,
            Modifier.onGloballyPositioned { lastTap.page = it }.tapped { if (focused && !lastTap.isInField(it)) nothing.requestFocus(); lastTap.now() },
            header = { HomeHeader("Bitik", Words.t("Sozlamalar", lang), { say(HomeEvent.Settings) }, Modifier.semantics { isTraversalGroup = true }) },
            search = {
                if (searchable) HomeSearch(Modifier.semantics { isTraversalGroup = true }.onPreviewKeyEvent {
                    val escape = it.key == Key.Escape && searching
                    if (escape && it.type == KeyEventType.KeyDown) { field.clearText(); nothing.requestFocus(); say(HomeEvent.SearchClosed) }
                    escape
                }) {
                    SearchField(field, Words.t("Fayl nomi böyiça qidiriş", lang), Words.t("Tozalaş", lang), Modifier.onGloballyPositioned { lastTap.field = it }, onSearch = { nothing.requestFocus() }, interactionSource = fieldSource)
                }
            },
            list = {
                if (welcome) FirstRun(
                    place.rows,
                    Words.t("Birinçi faylni oçing", lang), Words.t("Word, Excel, PowerPoint, PDF, matn, rasm, video va arxivlar bitta ilovada oçiladi.", lang),
                    Words.t("Telegram yoki fayl menejerida faylni bosib, «Bitik bilan oçiş»ni tanlasangiz ham böladi.", lang), Modifier.semantics { isTraversalGroup = true },
                ) else HomeFiles(state, shown, insets, place, Modifier.semantics { isTraversalGroup = true }, tell)
            },
            // They lie over the list, where a screen reader would find them in the middle of its rows; on the web they come after it.
            floating = {
                if (!searching && !aside) FloatingButtons(
                    Modifier.semantics { isTraversalGroup = true; traversalIndex = 1f },
                    create = { NewDocumentButton(Words.t("Yangi hujjat yoziş", lang), { say(HomeEvent.NewDocument) }) },
                    open = { OpenFileButton(Words.t("Fayl oçiş", lang), { say(HomeEvent.PickFile) }) },
                )
            },
        )
    }
    val answered = remember(state.window) { booleanArrayOf(false) }
    val answer: (HomeEvent) -> Unit = { if (!answered[0]) { answered[0] = true; say(it) } }
    when (val window = state.window) {
        is HomeWindow.Actions -> FileActions(window.file, lang, answer)
        is HomeWindow.Naming -> key(window) { Naming(window, lang, answer) }
        null -> {}
    }
}

/** 250 ms after a tap that let go of the field. */
private const val TAP_LANDS_MS = 250L
private const val RECENT_TAP_MS = 500

/** What of the last tap and of the page's places decides about the floating buttons and the field; nothing here is drawn. */
private class LastTap {
    private var at: TimeSource.Monotonic.ValueTimeMark? = null
    var searched = false
    var page: LayoutCoordinates? = null
    var field: LayoutCoordinates? = null
    fun now() { at = TimeSource.Monotonic.markNow() }
    fun isRecent() = at?.let { it.elapsedNow().inWholeMilliseconds < RECENT_TAP_MS } == true
    fun isInField(tap: androidx.compose.ui.geometry.Offset): Boolean {
        val page = page?.takeIf { it.isAttached } ?: return false
        val field = field?.takeIf { it.isAttached } ?: return false
        return page.localBoundingBoxOf(field).contains(tap)
    }
}

/** The text of the field goes to the state at every change, and comes from there only in a new round ([HomeState.searchRound]) and with the welcome, which has no field. */
@Composable
private fun SearchText(state: HomeState, welcome: Boolean, field: TextFieldState, nothing: FocusRequester, say: (HomeEvent) -> Unit) {
    var round by remember { mutableIntStateOf(state.searchRound) }
    val sent = remember { arrayOf(state.query) }
    LaunchedEffect(state.searchRound) {
        if (round == state.searchRound) return@LaunchedEffect
        round = state.searchRound
        sent[0] = state.query
        field.setTextAndPlaceCursorAtEnd(state.query)
        nothing.requestFocus()
    }
    LaunchedEffect(welcome) { if (welcome) field.clearText() }
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect { if (it != sent[0]) { sent[0] = it; say(HomeEvent.SearchTyped(it)) } } }
}

/** fileSheet() of web/index.html. The last row only closes it. */
@Composable
private fun FileActions(file: HomeFile, lang: Lang, say: (HomeEvent) -> Unit) {
    fun act(what: FileAction): () -> Unit = { say(HomeEvent.Action(file, what)) }
    ActionSheet(file.name, { say(HomeEvent.WindowClosed) }) {
        if (file.starred) {
            SheetRow(BitikIcons.Tag, Words.t("Nomini özgartiriş", lang), act(FileAction.Rename))
            SheetRow(BitikIcons.StarFilled, Words.t("Tanlanganlardan olib taşlaş", lang), act(FileAction.Unfavourite))
        } else SheetRow(BitikIcons.Star, Words.t("Tanlanganlarga qöşiş", lang), act(FileAction.Favourite))
        if (!file.shelf) SheetRow(BitikIcons.Trash, Words.t("Röyxatdan öçiriş", lang), act(FileAction.Forget), danger = true)
        SheetRow(BitikIcons.X, Words.t("Bekor qiliş", lang), { say(HomeEvent.WindowClosed) })
    }
}

/** askFavName() of web/index.html. */
@Composable
private fun Naming(window: HomeWindow.Naming, lang: Lang, say: (HomeEvent) -> Unit) {
    val words = NameDialogWords(
        Words.t(if (window.adding) "Tanlanganlarga qöşiş" else "Nomini özgartiriş", lang), Words.t("Nomi", lang), Words.t("Bu nom faqat Bitikda körinadi, faylning özi özgarmaydi.", lang),
        Words.t("Tozalaş", lang), Words.t("Bekor qiliş", lang), Words.t("Saqlaş", lang),
    )
    val own = shownName(baseName(window.fileName))
    NameDialog(words, rememberTextFieldState(window.title?.ifEmpty { null } ?: own), own, window.adding, { say(HomeEvent.WindowClosed) }) { say(HomeEvent.Named(it)) }
}
