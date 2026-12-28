package uz.bitik.design.components

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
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
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.bitikShadow
import uz.bitik.design.browserAscent

/**
 * A short message over the screen, `.toast`, with one [action] at most ("Qaytariş"). It is as wide as its text but no wider
 * than half of the space it is given, which has to be the width of the screen; with larger text, no wider than that screen less 16 dp
 * on each side: see [toastWidth]. Longer text wraps, a word wider than the widest toast is broken, and the
 * action, which has to be short, stays in one line: it stands after the last word like a word of its own, or alone in a new line. A screen reader reads a new text aloud.
 *
 * Usually shown by a [ToastHost].
 *
 * @param wide for a long message (what is wrong with a file in an archive): the half of the screen is no limit then, at the normal text size too
 */
@Composable
fun BitikToast(text: String, modifier: Modifier = Modifier, action: String? = null, wide: Boolean = false, onAction: () -> Unit = {}) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.toast
    val told = remember { ExactHeight() }
    val at = remember { SubPixel() }
    val line = remember(text) { asOneLine(text) }          // a file's name can be in it, and that can have line breaks
    val oneLine = if (wide && action == null) exactWidth(line, BitikTheme.type.secondary.browserAscent()) else null
    Box(
        modifier.bitikShadow(BitikTheme.shadows.toast, shape).background(colors.ink, shape)
            .pointerInput(Unit) { }          // a tap on it does not go through to what is below
            .semantics { liveRegion = LiveRegionMode.Polite }.toastRoom(told, at, wide, oneLine),
    ) {
        if (action == null) {
            val measurer = rememberTextMeasurer(cacheSize = 1)
            val density = LocalDensity.current
            val style = BitikTheme.type.secondary.browserAscent()
            val word = remember(line, style, density) { measurer.longestWord(withWebBreaks(line), style, density) }
            WrappingText(line, BitikTheme.type.secondary, Modifier.narrowest { word }, colors.chrome)
        } else TextWithAction(line, action, onAction, told, at)
    }
}

/**
 * The text and the action after its last word, as a browser puts an `inline-block` into a line: with its margin and paddings it is one
 * thing in the line, stands on the line's baseline, and makes the line as much higher as it is itself ([ActionLine]). It goes to a line
 * of its own when it has no room behind the last word. (It was a stand-in for a letter in the text once, whose size Compose rounds
 * in its own way, after sp of two kinds: at some sizes a pixel or two of place and height, which only happened to be right at others.)
 */
@Composable
private fun TextWithAction(text: String, action: String, onAction: () -> Unit, told: ExactHeight, at: SubPixel) {
    val colors = BitikTheme.colors
    val measurer = rememberTextMeasurer(cacheSize = 2)
    val density = LocalDensity.current
    val style = BitikTheme.type.secondary.browserAscent()
    val actionStyle = ActionText.browserAscent()
    val typeface by typefaceOf(actionStyle)
    val laid = remember(action, actionStyle, density) { measurer.measure(action, actionStyle, density = density) }
    val width = remember(laid) { laid.getHorizontalPosition(action.length, true) }
    val underline = remember(laid, typeface) { WebUnderline.of(action, typeface as Typeface, with(density) { actionStyle.fontSize.toPx() }, width) }
    val word = remember(text, style, density) { measurer.longestWord(withWebBreaks(text), style, density) }
    val last = remember { LastLine() }
    val label = remember { LabelAt() }
    Layout(
        {
            WrappingText(text, BitikTheme.type.secondary, color = colors.chrome, last = last)
            Layout(
                {
                    BitikText(action, ActionText, Modifier.drawWithContent {
                        with(underline) { draw(label.part, laid.firstBaseline, colors.accentSoft) }
                        translate(left = label.part) { this@drawWithContent.drawContent() }
                    }, color = colors.accentSoft, maxLines = 1, softWrap = false)
                },
                Modifier.focusRing(RectangleShape).clickable(role = Role.Button, onClick = onAction),
            ) { (it), constraints ->
                val word = it.measure(Constraints())
                layout(constraints.constrainWidth(word.width), constraints.constrainHeight(word.height)) { word.place(label.x, label.y) }
            }
        },
        measurePolicy = remember(last, label, told, at, width, laid, word) { TextWithActionLayout(last, label, told, at, width, laid.size.height, laid.firstBaseline.roundToInt(), word) },
    )
}

/**
 * Where the word stands in the action's box, which is painted on whole pixels of its own. A word that follows another in a line begins
 * on a part of a pixel, and its letters are drawn from there: [part] is by how much that lies behind [x].
 */
@Stable
private class LabelAt {
    var x by mutableIntStateOf(0)
    var part by mutableFloatStateOf(0f)
    var y by mutableIntStateOf(0)
}

private class TextWithActionLayout(private val last: LastLine, private val label: LabelAt, private val told: ExactHeight, private val at: SubPixel, private val action: Float, private val letters: Int, private val baseline: Int, private val word: Int) : MeasurePolicy {
    private fun Density.actionWidth(): Float = BitikDimens.viewer.toastActionMarginStart.toPx() + 2 * BitikDimens.viewer.toastActionPaddingH.toPx() + action

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = max(word, ceil(actionWidth()).toInt())
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = measurables[0].maxIntrinsicWidth(height) + ceil(actionWidth()).toInt()

    // Asked how high it would be, it neither counts with the last line it was drawn with nor writes down one for others to draw with.
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int = last.asked(width, this).let { line(it, beside(it, width)) }.height.roundToInt()
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int = minIntrinsicHeight(measurables, width)

    /** Whether the action has room behind the last word, */
    private fun Density.beside(end: LastLine.At, wide: Int): Boolean = wide == Constraints.Infinity || end.right + actionWidth() <= wide
    /** and the heights that come of it. */
    private fun Density.line(end: LastLine.At, beside: Boolean) = ActionLine(
        above = if (beside) end.top else end.height,
        lastUp = if (beside) end.baseline - end.top else 0, lastDown = if (beside) end.height - end.baseline else 0,
        letters, baseline, BitikDimens.viewer.toastActionPaddingV.toPx(),
    )

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val sizes = BitikDimens.viewer
        val text = measurables[0].measure(Constraints(maxWidth = constraints.maxWidth))
        val wide = if (constraints.hasBoundedWidth) constraints.maxWidth else text.width + ceil(actionWidth()).toInt()
        val end = last.at
        val beside = beside(end, wide)
        val line = line(end, beside)
        // The toast hangs from the bottom of the screen ([toastRoom]): places are counted from there, and a half goes down on the screen.
        val under = sizes.toastPaddingV.toPx()
        val from = line.height + under - fromWholeEnd(under)          // from the content's lower edge, a whole pixel, up to where its first line begins
        val height = line.height.roundToInt()
        told.tell(line.height, height)
        fun y(exact: Float) = height - fromWholeEnd(from - exact)
        val top = y(0f)
        last.lower = if (beside) y(line.lastTop) - top - end.top else 0
        val left = at.x + (if (beside) end.right else 0f) + sizes.toastActionMarginStart.toPx()
        val x = left.roundToInt()
        val boxTop = y(line.boxTop)
        val word = left + sizes.toastActionPaddingH.toPx()
        label.x = word.roundToInt() - x
        label.part = word - word.roundToInt()
        label.y = y(line.boxTop + sizes.toastActionPaddingV.toPx()) - boxTop
        val button = measurables[1].measure(Constraints.fixed((left + 2 * sizes.toastActionPaddingH.toPx() + action).roundToInt() - x, y(line.boxTop + line.boxHeight) - boxTop))
        return layout(wide, height) {
            text.place(0, top)
            button.place(x, boxTop)
        }
    }
}

/**
 * The heights of a text whose last line has the action in it, in pixels before rounding, from the top of the text. [above]: the lines
 * before that one. [lastUp], [lastDown]: how far the letters of the last line reach from its baseline, nothing when the action is alone in
 * it. The action's word is [letters] high with its [baseline], and has its [padding] above and below. Both stand on one baseline, and the
 * line is as high as what reaches farthest from it to both sides.
 */
internal class ActionLine(above: Int, lastUp: Int, lastDown: Int, letters: Int, baseline: Int, padding: Float) {
    private val up = max(lastUp.toFloat(), padding + baseline)
    val height: Float = above + up + max(lastDown.toFloat(), letters - baseline + padding)
    /** Where the last words begin, */
    val lastTop: Float = above + up - lastUp
    /** and the action with its padding. */
    val boxTop: Float = above + up - baseline - padding
    val boxHeight: Float = letters + 2 * padding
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
 * one: half a pixel is lost there, not won ([fromWholeEnd]; 52.5 px at 2.625 are 52). [told]: what the text's height has more than its
 * whole pixels, when there is an action in it. [at]: where the text begins on the screen, by the part of a pixel. [oneLine]: the width of a [wide]
 * toast's text before rounding. Such a toast often is as wide as its text; Compose rounds that up, and it was a pixel wider than on the web.
 */
private fun Modifier.toastRoom(told: ExactHeight, at: SubPixel, wide: Boolean, oneLine: Float?): Modifier = this then ToastRoomElement(told, at, wide, oneLine)
private data class ToastRoomElement(val told: ExactHeight, val at: SubPixel, val wide: Boolean, val oneLine: Float?) : ModifierNodeElement<ToastRoomNode>() {
    override fun create() = ToastRoomNode(told, at, wide, oneLine)
    override fun update(node: ToastRoomNode) { node.told = told; node.at = at; node.wide = wide; node.oneLine = oneLine }
}
private class ToastRoomNode(var told: ExactHeight, var at: SubPixel, var wide: Boolean, var oneLine: Float?) : Modifier.Node(), LayoutModifierNode {
    private fun Density.paddings() = BitikDimens.viewer.toastPaddingH.toPx() * 2
    private fun Density.above() = BitikDimens.viewer.toastPaddingV.toPx()

    private fun Density.width(text: IntrinsicMeasurable, screen: Int): Float {
        val natural = oneLine ?: text.maxIntrinsicWidth(Constraints.Infinity).toFloat()
        return if (screen == Constraints.Infinity) natural + paddings()
        else toastWidth(text.minIntrinsicWidth(Constraints.Infinity), natural, screen, paddings(), BitikDimens.viewer.toastWidthInset.toPx(), isTextLarger || wide)
    }

    // The browser breaks the lines at this very width, half a pixel or not. Rounded up with the toast, it would sometimes let
    // one more word into a line. (The hundredth: what was added above may come back a hair smaller.)
    // One line that fits gets what Compose needs for it.
    private fun Density.room(width: Float): Int = oneLine?.takeIf { it + paddings() <= width + .01f }?.let { ceil(it).toInt() } ?: floor(width - paddings() + .01f).toInt().coerceAtLeast(0)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val width = width(measurable, constraints.maxWidth)
        val below = fromWholeEnd(above())
        // Its host puts it in the middle of the screen ([ToastHost]): where its text begins there, to the part of a pixel.
        val textX = (paddings() / 2).roundToInt()
        if (constraints.hasBoundedWidth) ((constraints.maxWidth - width) / 2).let { left -> at.set(left + paddings() / 2, left.roundToInt() + textX, 0f, 0) }
        val room = room(width)
        val high = if (constraints.hasBoundedHeight) (constraints.maxHeight - ceil(2 * above()).toInt()).coerceAtLeast(0) else Constraints.Infinity
        val text = measurable.measure(Constraints(minWidth = room, maxWidth = room, maxHeight = high))
        val height = fromWholeEnd(text.height + told.spare + 2 * above())
        // `left:50%;transform:translateX(-50%)`: a browser puts it on whole pixels from the middle of the screen on, and then moves it back
        val middle = constraints.maxWidth / 2f
        val across = if (wide && !isTextLarger && constraints.hasBoundedWidth) (middle + width).roundToInt() - middle.roundToInt() else width.roundToInt()
        return layout(across, height) { text.place(textX, height - below - text.height) }
    }

    // Only asked, it writes nothing down: the toast on the screen reads [at] and [told] when it is drawn.
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int = (measurable.minIntrinsicWidth(height) + paddings()).roundToInt()
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int = (measurable.maxIntrinsicWidth(height) + paddings()).roundToInt()
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int = fromWholeEnd(measurable.minIntrinsicHeight(room(width(measurable, width))) + 2 * above())
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int = minIntrinsicHeight(measurable, width)
}

/**
 * The width of a toast in pixels, as CSS makes it. It has the width of its text in one line ([natural]) with its [paddings], and
 * never more than the [screen] less the [inset] (`max-width:calc(100vw - 32px)`); a word wider than that is broken.
 *
 * At the normal text size, and below, it is also no wider than half the screen, unless its longest word ([word]) is: `left:50%` leaves
 * only the right half of the screen to grow into (it is moved back to the middle afterwards). That is an accident of how it is put
 * in the middle and is kept at the normal size. Not so if it may be as wide [asItLikes]: with larger text it made a toast of two sentences
 * eight lines high, and there the web places it from both edges instead (docs/large-text.md); and a long message says so itself (`.toast.wide`).
 */
internal fun toastWidth(word: Int, natural: Float, screen: Int, paddings: Float, inset: Float, asItLikes: Boolean): Float =
    (if (asItLikes) minOf(natural + paddings, screen - inset)
    else minOf(natural + paddings, maxOf(word + paddings, screen / 2f), screen - inset)).coerceAtLeast(0f)          // a space narrower than the inset leaves nothing

/** What a [ToastHost] shows: `toast()` of the web app. There is one at a time, a new one takes the place of the last. */
@Stable
class ToastState {
    internal class Shown(val text: String, val action: String?, val ms: Long, val wide: Boolean, val onGone: () -> Unit, val onAction: () -> Unit) {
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

    /** Shows [text] for [ms] milliseconds, then calls [onGone]. [action] is a button after it: it closes the toast and calls [onAction] instead. [wide]: as in [BitikToast]. */
    fun show(text: String, action: String? = null, ms: Long = 3000, wide: Boolean = false, onGone: () -> Unit = {}, onAction: () -> Unit = {}) { shown = Shown(text, action, ms, wide, onGone, onAction) }

    fun hide() { shown = null }

    internal fun act(toast: Shown) { hide(); toast.onAction() }
    internal fun over(toast: Shown) { hide(); toast.onGone() }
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
    LaunchedEffect(toast) { delay(toast.left()); state.over(toast) }
    Box(modifier.fillMaxSize().padding(bottom = BitikDimens.viewer.toastBottom), Alignment.BottomCenter) {
        BitikToast(toast.text, action = toast.action, wide = toast.wide, onAction = { state.act(toast) })
    }
}
