package uz.bitik.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.FindBar
import uz.bitik.design.components.IconButton
import uz.bitik.design.components.ViewerBars
import uz.bitik.design.components.ViewerEdit
import uz.bitik.design.components.ViewerPhotoBar
import uz.bitik.design.components.ViewerTopBar
import uz.bitik.design.components.of
import uz.bitik.design.icons.BitikIcons
import uz.bitik.i18n.Lang
import uz.bitik.rules.Family
import uz.bitik.rules.viewer.Edit
import uz.bitik.rules.viewer.Look
import uz.bitik.rules.viewer.Viewer
import uz.bitik.rules.viewer.ViewerState

/**
 * What lies over the document at its upper edge: the bar (`.v-top`, over a photo its two buttons) and under it the find bar. It is drawn from [state] alone and tells [viewer] what was
 * tapped and typed. As high as what is in it: nothing in full screen.
 *
 * Without a document (`d` 0) nobody sees it, Home lies over it; the bar is there all the same, with no words. So it has been measured and drawn once before the first document needs it.
 *
 * @param insets only the sides count: how far a cutout reaches into the place that this is given. In the app it is given the place of the WebView, which no cutout reaches
 * @param room hears how high the bars are, for the empty strips that the page keeps under them
 */
@Composable
fun ViewerTop(state: ViewerState, lang: Lang, viewer: Viewer<*>, modifier: Modifier = Modifier, insets: WindowInsets = NO_ROOM, room: BarRoom? = null) {
    val density = LocalDensity.current
    val facts = state.facts
    val leave = viewer::leave
    ViewerBars(modifier.fillMaxWidth().documentKeys(viewer), onEnd = { room?.end = it }) {
        if (facts?.isFull == true) return@ViewerBars
        when {
            facts == null && state.d != 0L -> OnlyBack(lang.say("Orqaga"), leave, insets)
            facts?.look == Look.PHOTO -> ViewerPhotoBar(state.title, facts.line(lang), lang.say("Orqaga"), leave, lang.say("Boşqa amallar"), viewer::openMenu)
            else -> ViewerTopBar(
                facts?.tag ?: BLANK, BitikTheme.colors.files.of((facts?.family ?: Family.OTHER).look).accent, facts?.let { state.title } ?: BLANK, facts?.line(lang) ?: BLANK,
                lang.say("Orqaga"), leave, lang.say("Boşqa amallar"), viewer::openMenu,
                Modifier.onSizeChanged { room?.top = it.height / density.density },
                edit = when (facts?.edit) {
                    null, Edit.NONE -> null
                    Edit.OPEN, Edit.CELLS -> ViewerEdit(lang.say("Tahrirlaş"), onClick = viewer::edit)
                    Edit.SAVE -> ViewerEdit(lang.say("Saqlaş"), editing = true, onClick = viewer::edit)
                },
                insets = insets,
            )
        }
        // by the document: one that follows at once, with the find bar opened again before this is drawn, has a field of its own
        if (state.find != null) key(state.d) { Find(state, lang, viewer, insets, Modifier.onSizeChanged { room?.find = it.height / density.density }) }
    }
}

/** Not "": a text without letters has no line, and the bar would be lower than it is with them. */
private const val BLANK = " "

/** A document of which nothing can be said: the way out of it, in the place and on the colour of the bar. It has no counterpart on the web, where the bar never fails alone. */
@Composable
private fun OnlyBack(label: String, onBack: () -> Unit, insets: WindowInsets) {
    val colors = BitikTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.chrome).windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))) {
        IconButton(BitikIcons.Back, label, onBack, Modifier.padding(BitikDimens.gutter - BitikDimens.viewer.barButtonOverhang, BitikDimens.Viewer.barPaddingV))
        Box(Modifier.fillMaxWidth().height(BitikTheme.hairline).background(colors.line))
    }
}

/** The web waits as long after a letter before it searches. */
private const val TYPED_MS = 180L

@Composable
private fun Find(state: ViewerState, lang: Lang, viewer: Viewer<*>, insets: WindowInsets, modifier: Modifier) {
    val find = state.find ?: return
    val first = remember { find.seq }
    // what was looked for last is there again, all of it selected: a letter takes its place
    val field = remember { TextFieldState(viewer.word, TextRange(0, viewer.word.length)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(find.calls) {
        focus.requestFocus()
        if (find.calls > 1) field.edit { selectAll() }          // asked for with the bar open
    }
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collectLatest {
            viewer.type(it)
            delay(TYPED_MS)
            if (viewer.state.find?.asked != viewer.word) viewer.search()          // Enter has not been faster
        }
    }
    FindBar(
        field, findWords(lang), countOf(find, first), viewer::step,
        onEnter = { viewer.type(field.text.toString()); viewer.enter(it) },          // the last letter may not have been heard of yet
        onClose = viewer::closeFind, modifier = modifier, field = Modifier.focusRequester(focus).onFocusChanged { viewer.typing(it.isFocused) }, insets = insets,
    )
}

/**
 * The keys that are the document's, while the focus is in a bar over it: Ctrl+F, Escape, and + − 0 for the zoom, which goes on while the key is held; the others count once.
 * While it is in the document the page hears them and says so. A field takes its letters first, and Escape: so one that is held is stopped before it, or it would close one thing after
 * another.
 */
internal fun Modifier.documentKeys(viewer: Viewer<*>) = onPreviewKeyEvent { it.type == KeyEventType.KeyDown && it.key == Key.Escape && it.nativeKeyEvent.repeatCount > 0 }.onKeyEvent {
    if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
    val d = viewer.state.d
    when {
        (it.isCtrlPressed || it.isMetaPressed) && it.key == Key.F -> if (it.nativeKeyEvent.repeatCount == 0) viewer.key(d, "find")
        it.isCtrlPressed || it.isMetaPressed || it.isAltPressed -> return@onKeyEvent false
        it.key == Key.Escape -> viewer.key(d, "escape")
        else -> viewer.zoom(when (it.utf16CodePoint.toChar()) { '+', '=' -> 1; '-' -> -1; '0' -> 0; else -> return@onKeyEvent false })
    }
    true
}
