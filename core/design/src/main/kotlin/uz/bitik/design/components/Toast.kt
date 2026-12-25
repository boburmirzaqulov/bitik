package uz.bitik.design.components

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.bitikShadow
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/**
 * A short message over the screen, `.toast`, with one [action] at most ("Qaytariş"). It is as wide as its text but no wider
 * than half of the space it is given, which has to be the width of the screen; with larger text, no wider than that screen less 16 dp
 * on each side: see [toastWidth]. Longer text wraps, a word wider than the widest toast is broken, and the
 * action, which has to be short, stays in one line: it stands after the last word like a word of its own, or alone in a new line. A screen reader reads a new text aloud.
 *
 * Usually shown by a [ToastHost].
 */
@Composable
fun BitikToast(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.toast
    val sizes = BitikDimens.viewer
    Box(
        modifier.bitikShadow(BitikTheme.shadows.toast, shape).background(colors.ink, shape)
            .pointerInput(Unit) { }          // a tap on it does not go through to what is below
            .semantics { liveRegion = LiveRegionMode.Polite }.toastRoom(),
    ) {
        if (action == null) {
            val measurer = rememberTextMeasurer(cacheSize = 1)
            val density = LocalDensity.current
            val word = remember(text, density) { measurer.longestWord(withWebBreaks(text), BitikType.secondary, density) }
            WrappingText(text, BitikTheme.type.secondary, Modifier.narrowest { word }, colors.chrome)
        } else TextWithAction(text, action, onAction)
    }
}

private const val ACTION = "action"

/** The action is an `inline-block` in the text, with its margin and padding: a line with it is higher than the others. */
@Composable
private fun TextWithAction(text: String, action: String, onAction: () -> Unit) {
    val colors = BitikTheme.colors
    val sizes = BitikDimens.viewer
    val click by rememberUpdatedState(onAction)
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val density = LocalDensity.current
    val typeface by typefaceOf(ActionText)
    val button = remember(action, density, colors, typeface) {
        val laid = measurer.measure(action, ActionText, density = density)
        val word = laid.size
        val underline = WebUnderline.of(action, typeface as Typeface, with(density) { ActionText.fontSize.toPx() }, laid.multiParagraph.maxIntrinsicWidth)
        val room = with(density) {
            Placeholder((sizes.toastActionMarginStart + sizes.toastActionPaddingH * 2 + word.width.toDp()).toSp(), (sizes.toastActionPaddingV * 2 + word.height.toDp()).toSp(), PlaceholderVerticalAlign.TextCenter)
        }
        mapOf(ACTION to InlineTextContent(room) {
            // The paddings at the end and below are what is left of the room. The one above is rounded down: in the browser
            // 26.25 + 44 + 10.5 px come to 80.75, and 11 px here would put the word a pixel lower.
            val above = with(density) { floor(sizes.toastActionPaddingV.toPx()).toDp() }
            Box(Modifier.padding(start = sizes.toastActionMarginStart).fillMaxSize().focusRing(RectangleShape).clickable(role = Role.Button) { click() }.padding(start = sizes.toastActionPaddingH, top = above)) {
                BitikText(action, ActionText, Modifier.drawBehind { with(underline) { draw(0f, laid.firstBaseline, colors.accentSoft) } }, color = colors.accentSoft, maxLines = 1, softWrap = false)
            }
        })
    }
    // A browser may break the line before a button. Android takes the stand-in for a letter and would keep it with the last word,
    // so a zero-width space allows the break.
    // [WrappingText] cannot hold a button. The marks stay in the text here, and one with a hyphen may be a pixel higher than on the web.
    val shown = remember(text) { withWebBreaks(text) }
    val line = remember(shown) { buildAnnotatedString { append(shown); append('\u200B'); appendInlineContent(ACTION) } }
    val word = remember(shown, density) { measurer.longestWord(shown, BitikType.secondary, density) }
    // a screen reader gets the text without these signs; the action is a button of its own
    BasicText(
        line, Modifier.semantics { this.text = AnnotatedString(text) }.narrowest {
            // Compose counts the last word and the action as one word here, although it does break the line between them
            maxOf(word, button.getValue(ACTION).placeholder.width.roundToPx())
        },
        BitikType.secondary, inlineContent = button, color = { colors.chrome },
    )
}

/** `.toast .tact` without Compose's underline: [WebUnderline] draws it */
private val ActionText = BitikType.toastAction.copy(textDecoration = null)

/** Says [width] when asked how narrow it can get. */
private fun Modifier.narrowest(width: Density.() -> Int): Modifier = this then NarrowestElement(width)
private class NarrowestElement(private val width: Density.() -> Int) : ModifierNodeElement<NarrowestNode>() {
    override fun create() = NarrowestNode(width)
    override fun update(node: NarrowestNode) { node.width = width }
    override fun equals(other: Any?) = other is NarrowestElement && other.width === width
    override fun hashCode() = width.hashCode()
}
private class NarrowestNode(var width: Density.() -> Int) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val p = measurable.measure(constraints)
        return layout(p.width, p.height) { p.place(0, 0) }
    }
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = width()
}

/**
 * Gives the toast the width of [toastWidth] and its text what that leaves beside the paddings; and the paddings above and below the
 * text, added before they are rounded: twice 10 dp are 65 px at 3.25 px per dp, and two paddings of 33 px made the toast a pixel higher.
 * A toast hangs from the bottom of the screen ([ToastHost]), which is a whole pixel, so the edge that a browser rounds is the upper
 * one: half a pixel is lost there, not won ([fromWholeEnd]; 52.5 px at 2.625 are 52).
 */
private fun Modifier.toastRoom() = layout { measurable, constraints ->
    val sizes = BitikDimens.viewer
    val paddings = sizes.toastPaddingH.toPx() * 2
    val natural = measurable.maxIntrinsicWidth(Constraints.Infinity)
    val width = if (!constraints.hasBoundedWidth) natural + paddings
    else toastWidth(measurable.minIntrinsicWidth(Constraints.Infinity), natural, constraints.maxWidth, paddings, sizes.toastWidthInset.toPx(), isTextLarger)
    val above = sizes.toastPaddingV.toPx()
    val below = fromWholeEnd(above)
    // The browser breaks the lines at this very width, half a pixel or not. Rounded up with the toast, it would sometimes let
    // one more word into a line. (The hundredth: what was added above may come back a hair smaller.)
    val room = floor(width - paddings + .01f).toInt().coerceAtLeast(0)
    val high = if (constraints.hasBoundedHeight) (constraints.maxHeight - ceil(2 * above).toInt()).coerceAtLeast(0) else Constraints.Infinity
    val text = measurable.measure(Constraints(minWidth = room, maxWidth = room, maxHeight = high))
    val height = fromWholeEnd(text.height + 2 * above)
    layout(width.roundToInt(), height) { text.place((paddings / 2).roundToInt(), height - below - text.height) }
}

/**
 * The width of a toast in pixels, as CSS makes it. It has the width of its text in one line ([natural]) with its [paddings], and
 * never more than the [screen] less the [inset] (`max-width:calc(100vw - 32px)`); a word wider than that is broken.
 *
 * At the normal text size, and below, it is also no wider than half the screen, unless its longest word ([word]) is: `left:50%` leaves
 * only the right half of the screen to grow into (it is moved back to the middle afterwards). That is an accident of how it is put
 * in the middle and is kept at the normal size; with [larger] text it made a toast of two sentences eight lines high, and there the
 * web places it from both edges instead (docs/large-text.md).
 */
internal fun toastWidth(word: Int, natural: Int, screen: Int, paddings: Float, inset: Float, larger: Boolean): Float =
    if (larger) minOf(natural + paddings, screen - inset)
    else minOf(natural + paddings, maxOf(word + paddings, screen / 2f), screen - inset)

/** What a [ToastHost] shows: `toast()` of the web app. There is one at a time, a new one takes the place of the last. */
@Stable
class ToastState {
    internal class Shown(val text: String, val action: String?, val ms: Long, val onAction: () -> Unit) {
        private val since = TimeSource.Monotonic.markNow()
        /** Of its time, in milliseconds: another host that takes it over does not start again. */
        fun left(): Long = (ms - since.elapsedNow().inWholeMilliseconds).coerceAtLeast(0)
    }

    /** Where it can be shown; the last one is in the window above the others. */
    private val hosts = mutableStateListOf<Any>()
    internal fun enter(host: Any) { hosts += host }
    internal fun leave(host: Any) { hosts -= host }
    /** Before any host has come in (the first frame) everybody may. */
    internal fun isOnTop(host: Any) = hosts.isEmpty() || hosts.last() === host

    internal var shown by mutableStateOf<Shown?>(null)
        private set

    /** Shows [text] for [ms] milliseconds. [action] is a button after it: it closes the toast and calls [onAction]. */
    fun show(text: String, action: String? = null, ms: Long = 3000, onAction: () -> Unit = {}) { shown = Shown(text, action, ms, onAction) }

    fun hide() { shown = null }

    internal fun act(toast: Shown) { hide(); toast.onAction() }
}

/**
 * The toasts of the screen, for the windows that are opened from it. See [ToastHost] for what a screen has to provide.
 */
val LocalToasts = staticCompositionLocalOf<ToastState?> { null }

/** In a window above the screen: the host that shows the toasts while the window is there. */
@Composable
internal fun ToastOver(modifier: Modifier = Modifier) { LocalToasts.current?.let { ToastHost(it, modifier) } }

/**
 * The place of toasts over a screen that it fills: in the middle, 24 dp above the bottom, without a transition.
 *
 * **For the author of a screen.** Make one [ToastState] and put `CompositionLocalProvider(LocalToasts provides toasts) { }` around
 * everything the screen shows, its dialogs, its sheets and its menu included. In there, last in the box that fills the screen, put
 * one `ToastHost(toasts, Modifier.navigationBarsPadding())`: the space for the navigation bar (`env(safe-area-inset-bottom)`) is
 * yours. Then only call `toasts.show(…)`, wherever you are. Do not put a host into a dialog or a menu: [TitledDialog], [NameDialog],
 * [ActionSheet] and [MenuSheet] are windows of their own above everything the screen draws, so each has its own host when
 * [LocalToasts] is given; without it a toast is hidden under them, while on the web it is above (`z-index` 40 over 35 and 32). The
 * host that came last shows the toast; when its window goes, the one below goes on with it for the rest of its time.
 */
@Composable
fun ToastHost(state: ToastState, modifier: Modifier = Modifier) {
    val me = remember { Any() }
    DisposableEffect(state) { state.enter(me); onDispose { state.leave(me) } }
    val toast = state.shown ?: return
    if (!state.isOnTop(me)) return
    // by identity: the same text shown again starts its time again
    LaunchedEffect(toast) { delay(toast.left()); state.hide() }
    Box(modifier.fillMaxSize().padding(bottom = BitikDimens.viewer.toastBottom), Alignment.BottomCenter) {
        BitikToast(toast.text, action = toast.action, onAction = { state.act(toast) })
    }
}
