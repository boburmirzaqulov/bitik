package uz.bitik.home

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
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
import uz.bitik.design.components.HomeRows
import uz.bitik.design.components.HomeSearch
import uz.bitik.design.components.LocalToasts
import uz.bitik.design.components.NameDialog
import uz.bitik.design.components.NameDialogWords
import uz.bitik.design.components.NewDocumentButton
import uz.bitik.design.components.OpenFileButton
import uz.bitik.design.components.SearchField
import uz.bitik.design.components.SheetRow
import uz.bitik.design.components.ToastHost
import uz.bitik.design.components.ToastState
import uz.bitik.design.icons.BitikIcons
import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words
import uz.bitik.rules.baseName

/**
 * The home page with all that can lie over it: `#homePane` of web/index.html, the actions of a held file, the dialog for a name, the
 * toast. It is drawn from [state] alone and answers with [onEvent]. Inside a `BitikTheme`; it fills the window.
 *
 * [insets]: what the phone's bars, a cutout and the keyboard take from the page. The page stands between them, as the web page does
 * (the activity puts the WebView there), and only its colour lies under them.
 *
 * [list] and [rows] are to be kept together by whoever takes the page away and shows it again at the same place: without the heights of the
 * rows above that place, those in sight may stand a pixel higher or lower than before.
 *
 * Back is not its business: whoever owns the window asks [HomeEvent.Searching] and answers with [HomeState.searchClosed].
 */
@Composable
fun HomeScreen(
    state: HomeState, onEvent: (HomeEvent) -> Unit, modifier: Modifier = Modifier, insets: WindowInsets = WindowInsets.safeDrawing,
    list: LazyListState = rememberLazyListState(), rows: HomeRows = remember { HomeRows() },
) {
    val say by rememberUpdatedState(onEvent)
    val lang = state.lang
    val toasts = remember { ToastState() }
    // Not in an effect: that comes a frame later, and the pictures of the previews have only one.
    remember(state.toast?.id) {
        state.toast.let { t -> if (t == null) toasts.hide() else toasts.show(t.text, t.action, t.ms, onGone = { say(HomeEvent.ToastGone(t.id)) }) { say(HomeEvent.ToastAction(t.id)) } }
    }
    val view = LocalView.current
    val focus = LocalFocusManager.current
    val field = rememberTextFieldState(state.query)
    val fieldSource = remember { MutableInteractionSource() }
    val focused by fieldSource.collectIsFocusedAsState()
    SearchText(state, field) { say(it) }

    // The floating buttons step aside for the keyboard, and after a tap elsewhere come back a moment later, so that none appears under the
    // finger: syncSearching() of web/index.html.
    val known = state.lists
    val searchable = known != null && !known.firstRun
    val searching = searchable && (focused || field.text.isNotEmpty())
    val lastTap = remember { LastTap() }
    var aside by remember { mutableStateOf(false) }
    LaunchedEffect(searching) {
        if (!searching && aside && lastTap.isRecent()) delay(TAP_LANDS_MS)
        aside = searching
        if (searching || lastTap.searched) say(HomeEvent.Searching(searching))
        lastTap.searched = searching
    }

    CompositionLocalProvider(LocalToasts provides toasts) {
        Box(modifier.fillMaxSize().background(BitikTheme.colors.desk).windowInsetsPadding(insets)) {
            HomePane(
                rows,
                Modifier.onGloballyPositioned { lastTap.page = it }.tapped { if (focused && !lastTap.isInField(it)) focus.clearFocus(); lastTap.now() },
                header = { HomeHeader("Bitik", Words.t("Sozlamalar", lang), { say(HomeEvent.Settings) }, Modifier.semantics { isTraversalGroup = true }) },
                search = {
                    if (searchable) HomeSearch(Modifier.semantics { isTraversalGroup = true }.onPreviewKeyEvent {
                        val escape = it.key == Key.Escape && searching
                        if (escape && it.type == KeyEventType.KeyDown) { field.clearText(); focus.clearFocus(); say(HomeEvent.SearchClosed) }
                        escape
                    }) {
                        SearchField(field, Words.t("Fayl nomi böyiça qidiriş", lang), Words.t("Tozalaş", lang), Modifier.onGloballyPositioned { lastTap.field = it }, interactionSource = fieldSource)
                    }
                },
                list = {
                    if (known != null && known.firstRun) FirstRun(
                        rows,
                        Words.t("Birinçi faylni oçing", lang), Words.t("Word, Excel, PowerPoint, PDF, matn, rasm, video va arxivlar bitta ilovada oçiladi.", lang),
                        Words.t("Telegram yoki fayl menejerida faylni bosib, «Bitik bilan oçiş»ni tanlasangiz ham böladi.", lang), Modifier.semantics { isTraversalGroup = true },
                    ) else HomeFiles(
                        state, insets, list, rows, Modifier.semantics { isTraversalGroup = true },
                        onHold = { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); say(HomeEvent.Hold(it)) }, say = { say(it) },
                    )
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
            ToastHost(toasts)
        }
        when (val window = state.window) {
            is HomeWindow.Actions -> FileActions(window.file, lang) { say(it) }
            is HomeWindow.Naming -> key(window) { Naming(window, lang) { say(it) } }
            null -> {}
        }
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

/** The text of the field goes to the state at every change, and comes from there only in a new round ([HomeState.searchRound]) and on the first run. */
@Composable
private fun SearchText(state: HomeState, field: TextFieldState, say: (HomeEvent) -> Unit) {
    val focus = LocalFocusManager.current
    var round by rememberSaveable { mutableIntStateOf(state.searchRound) }
    val sent = remember { arrayOf(state.query) }
    LaunchedEffect(state.searchRound) {
        if (round == state.searchRound) return@LaunchedEffect
        round = state.searchRound
        sent[0] = state.query
        field.setTextAndPlaceCursorAtEnd(state.query)
        focus.clearFocus()
    }
    val firstRun = state.lists?.firstRun == true
    LaunchedEffect(firstRun) { if (firstRun) field.clearText() }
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
    NameDialog(words, rememberTextFieldState(window.title?.ifEmpty { null } ?: baseName(window.fileName)), baseName(window.fileName), window.adding, { say(HomeEvent.WindowClosed) }) { say(HomeEvent.Named(it)) }
}
