package uz.bitik.viewer

import android.content.Context
import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.MutableStateFlow
import uz.bitik.design.BitikTheme
import uz.bitik.i18n.Lang
import uz.bitik.rules.viewer.Command
import uz.bitik.rules.viewer.ShownCard
import uz.bitik.rules.viewer.Viewer
import uz.bitik.rules.viewer.ViewerState

/** Whoever places a view has left the room for the phone's bars, a cutout and the keyboard, for the WebView under it too. */
internal val NO_ROOM = WindowInsets(0, 0, 0, 0)

/**
 * The bars as views over the WebView, for an activity that is written without Compose (its module does not have the compiler: see StartTest there). Two of them, so that a screen reader
 * can find the document between them, and a third for the card that stands in the document's place ([makeCard]).
 *
 * @param lang what it begins with; [look] says the rest, and every change
 * @param all false: only the windows and the toasts are native, and there is no [top]
 */
class ViewerPanels(context: Context, private val viewer: Viewer<*>, all: Boolean, lang: Lang) {
    private data class Look(val lang: Lang, val dark: Boolean?, val textScale: Float?)

    private val shown = MutableStateFlow(viewer.state)
    private val look = MutableStateFlow(Look(lang, null, null))
    private val room = BarRoom(viewer)

    val top: View? = if (all) view(context) { state, lang -> ViewerTop(state, lang, viewer, room = room) } else null
    val bottom: View = view(context) { state, lang -> ViewerBottom(state, lang, viewer, bars = all, room = room) }

    private data class CardShown(val card: ShownCard? = null, val isFull: Boolean = false, val focusAsked: Int = 0)

    private val cardShown = MutableStateFlow(CardShown())

    /** The place of the cards, over the page and under the bars. Few documents have one, and only the first of them waits for it. With nothing to show it is empty, and what is under it is seen. */
    fun makeCard(context: Context): View = view(context) { _, lang -> val it by cardShown.collectAsState(); ViewerCard(it.card, it.isFull, lang, viewer, focusAsked = it.focusAsked, room = room) }

    fun showCard(card: ShownCard?, isFull: Boolean) { cardShown.value = cardShown.value.copy(card = card, isFull = isFull) }

    /** The keys are the document's, and in its place is the card. */
    fun focusCard() { cardShown.value = cardShown.value.run { copy(focusAsked = focusAsked + 1) } }

    private fun view(context: Context, bars: @Composable (ViewerState, Lang) -> Unit) = ComposeView(context).apply {
        setContent {
            val state by shown.collectAsState()
            val look by look.collectAsState()
            BitikTheme(look.dark ?: isSystemInDarkTheme(), look.textScale ?: LocalDensity.current.fontScale) { bars(state, look.lang) }
        }
    }

    /** What [Viewer.Screen.show] is told. */
    fun show(state: ViewerState) { shown.value = state }

    /** A finger was put down there, in pixels of the window, on whatever. */
    fun fingerAt(x: Float, y: Float) = room.fingerAt(x, y)

    /** [dark] null: as the phone is. [textScale]: `TextSetting.used`, which may have been chosen in Settings; null: the view's own. */
    fun look(lang: Lang, dark: Boolean?, textScale: Float?) {
        val isOther = lang != look.value.lang
        look.value = Look(lang, dark, textScale)
        if (isOther) viewer.language()
    }
}

/** How high the bars are, in dp, which are the page's CSS pixels. 0: not measured yet, the page keeps to its own height. A bar that is away for a moment is as high as it was. */
class BarRoom(private val viewer: Viewer<*>) {
    private var room = Command.Room(0.0, 0.0, 0.0, 0.0)
        set(value) { field = value; viewer.room(value) }
    var top: Float
        get() = room.top.toFloat()
        set(value) { room = room.copy(top = value.toDouble()) }
    var find: Float
        get() = room.find.toFloat()
        set(value) { room = room.copy(find = value.toDouble()) }
    /** Each document begins with 0: under a text it is another bar than under a workbook. */
    var foot: Float
        get() = room.foot.toFloat()
        set(value) { room = room.copy(foot = value.toDouble()) }
    /** What the reading buttons are higher than one line of them, which is all they have at the normal text size. */
    var read: Float
        get() = room.read.toFloat()
        set(value) { room = room.copy(read = value.toDouble()) }
    /** Where the bars above end, in pixels and before rounding: the card in the document's place stands under them, as in the page. In full screen it is 0. */
    internal var end by mutableFloatStateOf(0f)
    /** Where the reading buttons are, in pixels of the window; null: they are not there. The page does not need it. */
    internal var reading: Rect? = null

    /**
     * A finger beside the open sizes of the reading view closes them, before the page has heard of it. On them it does not, nor on "Aa": its tap closes them itself, and would open them again.
     */
    fun fingerAt(x: Float, y: Float) { if (viewer.state.hasSizes && reading?.contains(Offset(x, y)) != true) viewer.touched() }
}
