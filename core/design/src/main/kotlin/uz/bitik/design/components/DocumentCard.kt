package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons
import uz.bitik.design.icons.BitikSvg

/** A button of a [FileCard]: what it says, its icon if it has one, what it does. */
@Immutable
class CardAction(val text: String, val icon: BitikSvg? = null, val onClick: () -> Unit)

/**
 * The card that stands in a document's place when the file cannot be shown (`.info-card`): its type in the colour of its kind, its [name], why ([text], and the size in a line of
 * its own), and what can be done with it, the first in colour. It is as wide as it is told to be.
 */
@Composable
fun FileCard(tag: String, accent: Color, name: String, text: String, actions: List<CardAction>, modifier: Modifier = Modifier) = FileCard(tag, accent, name, text, actions, modifier, null)

@Composable
internal fun FileCard(tag: String, accent: Color, name: String, text: String, actions: List<CardAction>, modifier: Modifier, at: SubPixel?) {
    val dimens = BitikDimens.Viewer
    val style = BitikTheme.type.tagLarge
    val word = tagWord(tag, style)
    val origin = remember { SubPixel() }
    val middle = remember { SubPixel() }
    Card(BitikSpace.gap14, dimens.infoCardPaddingV, { tagWidth(word, dimens.tagLargeMinWidth.toPx(), dimens.tagPaddingH.toPx()) }, modifier, at, origin, middle) {
        TagLetters(tag, style, BitikTheme.colors.tagInk, dimens.tagLargeMinWidth, dimens.tagLargeHeight, Modifier.background(accent, BitikTheme.shapes.tagLarge), dimens.tagPaddingH, origin)
        WrappingText(name, BitikType.bodyBold, centred = true)
        WrappingText(text, BitikType.infoText.wholePixelLines(), Modifier.browserLines(BitikType.infoText), BitikTheme.colors.muted, centred = true)
        if (actions.isNotEmpty()) WideButtons(middle = middle) {
            actions.forEachIndexed { i, it -> if (i == 0) PrimaryButton(it.text, it.onClick, icon = it.icon) else SecondaryButton(it.text, it.onClick, icon = it.icon) }
        }
    }
}

/**
 * The card of a video or a sound that another screen plays (`.audio-card`): a large round button, the file's [name], what will happen ([text]) and the button with [play] on it. Both
 * buttons do the same, and a screen reader calls both of them [play], as on the web.
 */
@Composable
fun MediaCard(name: String, text: String, play: String, onPlay: () -> Unit, modifier: Modifier = Modifier) = MediaCard(name, text, play, onPlay, modifier, null)

@Composable
internal fun MediaCard(name: String, text: String, play: String, onPlay: () -> Unit, modifier: Modifier, at: SubPixel?) {
    val dimens = BitikDimens.Viewer
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.round
    val middle = remember { SubPixel() }
    Card(BitikSpace.gap18, dimens.audioCardPaddingV, { dimens.audioDisc.toPx() }, modifier, at, null, middle) {
        Box(
            Modifier.size(dimens.audioDisc).focusRing(shape).background(colors.accentSoft, shape).semantics { contentDescription = play }.clickable(null, BitikPress.none, role = Role.Button, onClick = onPlay),
            Alignment.Center,
        ) { BitikIcon(BitikIcons.Play, tint = colors.accent, size = BitikDimens.Icon.audio) }
        WrappingText(name, BitikType.bodyBold, centred = true)
        WrappingText(text, BitikType.secondary, color = colors.muted, centred = true)
        WideButtons(middle = middle) { PrimaryButton(play, onPlay) }
    }
}

/** What both have in common. The first thing in it is as wide as [first] says and stands in the middle, the others are as wide as the card inside. [at]: where the card really begins; [origin] hears it of the first thing, [middle] how far the middle of the others is from that of their pixels. */
@Composable
private fun Card(gap: Dp, paddingV: Dp, first: Density.() -> Float, modifier: Modifier, at: SubPixel?, origin: SubPixel?, middle: SubPixel, content: @Composable () -> Unit) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.card
    val line = BitikTheme.hairline
    Layout(content, modifier.backgroundInBorder(colors.chrome, line, shape).border(line, colors.line, shape), CardLayout(gap, paddingV, line, first, at, origin, middle))
}

private class CardLayout(
    private val gap: Dp, private val paddingV: Dp, private val line: Dp, private val first: Density.() -> Float, private val at: SubPixel?, private val origin: SubPixel?, private val middle: SubPixel,
) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val border = line.roundToPx()
        val beginsX = at?.x ?: 0f
        val beginsY = at?.y ?: 0f
        val left = beginsX + border + BitikDimens.Viewer.cardPaddingH.toPx()
        val right = beginsX + constraints.maxWidth - border - BitikDimens.Viewer.cardPaddingH.toPx()
        val inside = (right.roundToInt() - left.roundToInt()).coerceAtLeast(0)
        val wide = first().coerceAtMost(max(0f, right - left))
        val firstLeft = (left + right - wide) / 2
        middle.set((left + right - left.roundToInt() - right.roundToInt()) / 2, 0, 0f, 0)
        var y = beginsY + border + paddingV.toPx()
        val tops = IntArray(measurables.size)
        val placed = measurables.mapIndexed { i, it ->
            tops[i] = y.roundToInt()
            it.told?.putAt(y, tops[i])          // before it is measured: the buttons add from there
            if (i == 0) origin?.set(firstLeft, firstLeft.roundToInt(), y, tops[i])
            it.measure(Constraints.fixedWidth(if (i == 0) (firstLeft + wide).roundToInt() - firstLeft.roundToInt() else inside)).also { thing -> y += it.exact(thing) + gap.toPx() }
        }
        val exact = y - gap.toPx() + paddingV.toPx() + border
        return layout(constraints.maxWidth, exact.roundToInt()) { placed.forEachIndexed { i, it -> it.place(if (i == 0) firstLeft.roundToInt() else left.roundToInt(), tops[i]) } }
    }
}

/**
 * Where such a card stands: on the desk, [margin] under the bar and in the middle, with the page's edge at both sides, no wider than 520 dp. The bar over it ends at [from] pixels, which may be a part of one. All of it scrolls when it is higher than its place.
 * [onTap]: a single tap beside the card; not one of two, not a finger that rests, and not one that scrolls. The [card] is given its size and where it really begins.
 */
@Composable
private fun OnDesk(from: Float, margin: Dp, onTap: () -> Unit, modifier: Modifier, card: @Composable (SubPixel) -> Unit) {
    val at = remember { SubPixel() }
    val tapped by rememberUpdatedState(onTap)
    val above = from.roundToInt()
    Box(modifier.fillMaxSize().padding(top = with(LocalDensity.current) { above.toDp() }).background(BitikTheme.colors.desk).pointerInput(Unit) { detectTapGestures({}, {}) { tapped() } }.verticalScroll(rememberScrollState())) {
        Layout({ card(at) }, Modifier.fillMaxWidth()) { (it), constraints ->
            val room = constraints.maxWidth - 2 * BitikDimens.gutter.toPx()
            val wide = min(room, BitikDimens.Viewer.cardMaxWidth.toPx()).coerceAtLeast(0f)
            val left = (constraints.maxWidth - wide) / 2
            val top = from - above + margin.toPx()
            at.set(left, left.roundToInt(), top, top.roundToInt())
            val placed = it.measure(Constraints.fixedWidth((left + wide).roundToInt() - left.roundToInt()))
            layout(constraints.maxWidth, (top + placed.height + margin.toPx()).roundToInt()) { placed.place(left.roundToInt(), top.roundToInt()) }
        }
    }
}

/** A [FileCard] in the place of a document, under a bar that ends at [from] pixels. A tap on the card is not one beside it. */
@Composable
fun FileCardOnDesk(tag: String, accent: Color, name: String, text: String, actions: List<CardAction>, onTapBeside: () -> Unit, modifier: Modifier = Modifier, from: Float = 0f) =
    OnDesk(from, BitikDimens.Viewer.infoCardMarginV, onTapBeside, modifier) { FileCard(tag, accent, name, text, actions, Modifier.pointerInput(Unit) { detectTapGestures { } }, it) }

/** A [MediaCard] in the place of a document, as [FileCardOnDesk]. The web takes a tap on the card, where no button is, for one beside it. */
@Composable
fun MediaCardOnDesk(name: String, text: String, play: String, onPlay: () -> Unit, onTapBeside: () -> Unit, modifier: Modifier = Modifier, from: Float = 0f) =
    OnDesk(from, BitikDimens.Viewer.audioCardMarginV, onTapBeside, modifier) { MediaCard(name, text, play, onPlay, Modifier, it) }
