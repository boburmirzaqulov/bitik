package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.PopupProperties
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPopup
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikShapes
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikTheme
import uz.bitik.design.bitikShadow
import uz.bitik.design.cssBorder
import uz.bitik.design.icons.BitikFlag
import uz.bitik.design.icons.BitikFlags
import uz.bitik.design.icons.BitikSvg

/**
 * A language as the menu shows it: its name in itself, and a flag. [tag] (BCP 47): in which language a screen reader is to say the name.
 * Settings let choose the size of the text in the same menu: none of these has a flag, and the names begin where the flags would.
 */
@Immutable
data class LanguageChoice(val name: String, val flag: BitikSvg?, val tag: String? = null)

/** Where the row stands that opens a menu ([SettingsRow]), and where the page is that both lie on. Read when the menu is placed. */
@Stable
class MenuAnchor {
    // written whenever they are placed, the same or not: the menu goes along when the screen is turned
    private var row by mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy())
    private var page by mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy())
    private var told: ExactHeight? = null

    /** For what fills the page between the phone's bars: the menu keeps to it. */
    val onPage: Modifier = Modifier.onPlaced { page = it }
    internal fun on(told: ExactHeight): Modifier { this.told = told; return Modifier.onPlaced { row = it } }

    /** The page as the menu's window has it: [menu] is what fills that. Both windows of the app begin at the same corner. All of it, if the page is not there. */
    internal fun page(menu: LayoutCoordinates?, all: Constraints): IntRect {
        val page = page?.takeIf { it.isAttached }
        if (page == null || menu == null) return IntRect(0, 0, all.maxWidth, all.maxHeight)
        return IntRect((page.positionInWindow() - menu.positionInWindow()).round(), page.size)
    }

    /** The row's lower right corner on the page, before rounding; the page's upper right one, if the row is not there. */
    internal fun corner(width: Int): Offset {
        val row = row?.takeIf { it.isAttached } ?: return Offset(width.toFloat(), 0f)
        val page = page?.takeIf { it.isAttached } ?: return Offset(width.toFloat(), 0f)
        val spare = told?.let { it.begins + it.spare } ?: 0f
        return page.localPositionOf(row, Offset(row.size.width.toFloat(), row.size.height + spare))
    }
}

/**
 * The choice of a language (`.bk-langmenu`), under the row that opened it ([anchor]) and at its right edge, but wholly on the screen, 8 dp from
 * its edges. The [chosen] one has a colour of its own. Too high for the screen it scrolls, and a name too long for it wraps.
 *
 * A window of its own: Back and a tap beside it call [onDismissRequest] and do nothing else. (On the web such a tap also reaches what lies
 * under it.) That window reaches from edge to edge of the app's own one, under the phone's bars too, whatever stands around the page; so the menu asks the page
 * where it is ([MenuAnchor.onPage]).
 */
@Composable
fun LanguageMenu(label: String, choices: List<LanguageChoice>, chosen: Int, onChoose: (Int) -> Unit, onDismissRequest: () -> Unit, anchor: MenuAnchor) {
    val dismiss by rememberUpdatedState(onDismissRequest)
    BitikPopup(WholeWindow, onDismissRequest, OverThePage) {
        val first = remember { FocusRequester() }
        val longest = longest(choices, chosen)
        // how far from its pixel the menu's left edge really is: its right edge and its rows are rounded from there
        val begins = remember { mutableFloatStateOf(0f) }
        LaunchedEffect(Unit) { first.requestFocus() }          // for somebody with a keyboard, as in the viewer's menu
        Layout(
            { LanguagePanel(label, choices, chosen, onChoose, Modifier.pointerInput(Unit) { }, first, begins) },
            Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { dismiss() } },
        ) { (it), constraints ->
            // Measured when it is placed: only then is it known where the row ends, and with it on which pixels the menu's edges and its rows fall.
            layout(constraints.maxWidth, constraints.maxHeight) {
                val edge = BitikSpace.gap8.toPx()
                val page = anchor.page(coordinates, constraints)
                val most = page.width - 2 * edge
                val corner = anchor.corner(page.width)
                // The page counts with `offsetWidth` and `offsetHeight`, which are whole CSS pixels.
                val wide = inWholeDp(menuWidth(longest, choices.haveFlags).coerceAtMost(most))
                val left = max(edge, min(corner.x - wide, page.width - wide - edge))
                begins.floatValue = left - left.roundToInt()
                val panel = it.measure(Constraints(maxWidth = ceil(most).toInt().coerceAtLeast(0), maxHeight = (page.height - 2 * edge).toInt().coerceAtLeast(0)))
                val top = min(corner.y + BitikSpace.gap6.toPx(), page.height - inWholeDp(it.exact(panel)) - edge)
                panel.place(page.left + left.roundToInt(), page.top + top.roundToInt())
            }
        }
    }
}

private fun Density.inWholeDp(pixels: Float): Float = (pixels / density).roundToInt() * density

/** Focusable: it has the keys while it is open, and Back closes it. */
private val OverThePage = PopupProperties(focusable = true, clippingEnabled = false, excludeFromSystemGesture = false)

/** The menu without its window, as wide as its longest name and 220 dp at least. */
@Composable
internal fun LanguagePanel(label: String, choices: List<LanguageChoice>, chosen: Int, onChoose: (Int) -> Unit, modifier: Modifier = Modifier, first: FocusRequester = remember { FocusRequester() }, begins: FloatState = remember { mutableFloatStateOf(0f) }) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.languageMenu
    val told = remember { ExactHeight() }
    val line = BitikTheme.hairline
    val longest = longest(choices, chosen)
    // The menu of text sizes stays when one is chosen, and its rows grow under the finger: on a low screen the chosen one would be left below the edge.
    val fontScale = LocalDensity.current.fontScale
    val ofChosen = remember { BringIntoViewRequester() }
    val had = remember { floatArrayOf(fontScale) }
    LaunchedEffect(fontScale) { if (fontScale != had[0]) { had[0] = fontScale; withFrameNanos { }; ofChosen.bringIntoView() } }          // after a frame: then the rows are as high as they will be
    Box(
        modifier.inPixelRows(told).semantics { paneTitle = label }.selectableGroup().bitikShadow(BitikTheme.shadows.languageMenu, shape).background(colors.chrome, shape).border(line, colors.line, shape)
            .borderRoom(),
    ) {
        PixelRows(Modifier.menuWidth(longest, choices.haveFlags, begins).verticalScroll(rememberScrollState()), top = BitikDimens.dialog.languageMenuPadding, bottom = BitikDimens.dialog.languageMenuPadding, told = told) {
            choices.forEachIndexed { i, it -> LanguageRow(it, i == chosen, { onChoose(i) }, if (i == max(0, chosen)) Modifier.focusRequester(first).bringIntoViewRequester(ofChosen) else Modifier) }
        }
    }
}

/** The same rows as a part of a page: a card as wide as there is room, without a shadow, which does not scroll by itself. */
@Composable
fun LanguageCard(choices: List<LanguageChoice>, chosen: Int, onChoose: (Int) -> Unit, modifier: Modifier = Modifier, ofChosen: Modifier = Modifier) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.languageMenu
    val padding = BitikDimens.dialog.languageMenuPadding
    val told = remember { ExactHeight() }
    Box(modifier.inPixelRows(told).fillMaxWidth().selectableGroup().background(colors.chrome, shape).border(BitikTheme.hairline, colors.line, shape).borderRoom()) {
        PixelRows(Modifier.fillMaxWidth().padding(horizontal = padding), top = padding, bottom = padding, told = told) {
            choices.forEachIndexed { i, it -> LanguageRow(it, i == chosen, { onChoose(i) }, if (i == chosen) ofChosen else Modifier) }
        }
    }
}

/** The border of the menu, whole pixels on every side: what is counted inside of it is counted from there. */
private fun Modifier.borderRoom() = layout { content, constraints ->
    val line = cssBorder(BitikDimens.hairline).roundToPx()
    val placed = content.measure(constraints.copy(minWidth = 0, minHeight = 0).offset(-2 * line, -2 * line))          // no end of the height stays none
    layout(placed.width + 2 * line, placed.height + 2 * line) { placed.place(line, line) }
}

/** How wide the longest name is in one line. */
@Composable
private fun longest(choices: List<LanguageChoice>, chosen: Int): Float = choices.indices.maxOf { exactWidth(choices[it].name, if (it == chosen) BitikTheme.type.bodyStrong else BitikTheme.type.body) }

private val List<LanguageChoice>.haveFlags get() = any { it.flag != null }

/** With its borders: as wide as the [longest] name in one line needs it, 220 dp at least. */
private fun Density.menuWidth(longest: Float, flags: Boolean): Float =
    max(BitikDimens.Dialog.languageMenuMinWidth.toPx(), beforeName(flags) + longest + (BitikDimens.Dialog.languageRowPaddingH + BitikDimens.Dialog.languageMenuPadding * 2).toPx() + 2 * cssBorder(BitikDimens.hairline).roundToPx())

/** Between the borders, and no wider than there is room. [begins]: of the menu's left edge, from its pixel. */
private fun Modifier.menuWidth(longest: Float, flags: Boolean, begins: FloatState) = layout { rows, constraints ->
    val padding = BitikDimens.Dialog.languageMenuPadding.toPx()
    val from = begins.floatValue
    val wide = from + (menuWidth(longest, flags) - 2 * cssBorder(BitikDimens.hairline).roundToPx()).coerceAtMost(constraints.maxWidth.toFloat())
    val x = (from + padding).roundToInt()
    val placed = rows.measure(Constraints(maxHeight = constraints.maxHeight).let { val w = ((wide - padding).roundToInt() - x).coerceAtLeast(0); it.copy(minWidth = w, maxWidth = w) })
    layout(wide.roundToInt(), placed.height) { placed.place(x, 0) }
}

/** `.bk-langmenu button`: the flag, if there is one, and the name; no arrow, no tick. */
@Composable
private fun LanguageRow(choice: LanguageChoice, chosen: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = BitikTheme.colors
    val shape = BitikTheme.shapes.languageMenuRow
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val told = remember { ExactHeight() }
    Layout(
        {
            if (choice.flag != null) BitikFlag(choice.flag, size = BitikFlags.menu)
            WrappingText(choice.name, if (chosen) BitikTheme.type.bodyStrong else BitikTheme.type.body, if (choice.tag == null) Modifier else Modifier.spokenIn(choice.name, choice.tag), if (chosen) colors.accent else colors.ink)
        },
        modifier.inPixelRows(told).focusRing(shape)
            .background(if (chosen) colors.accentSoft else if (focused) colors.chrome2 else Color.Transparent, shape)
            .selectable(chosen, source, if (chosen) BitikPress.none else RowPress, role = Role.RadioButton, onClick = onClick),
        remember(told, choice.flag != null) { LanguageRowLayout(told, choice.flag != null) },
    )
}

/** Without it "Русский" is read by the voice of the phone's language, letter by letter at worst. */
private fun Modifier.spokenIn(name: String, tag: String) = clearAndSetSemantics { text = AnnotatedString(name, SpanStyle(localeList = LocaleList(tag))) }

private val RowPress = BitikPress.fill(BitikShapes.languageMenuRow)

/** Where a name begins in its row. */
private fun Density.beforeName(flag: Boolean) = (if (flag) BitikDimens.Dialog.languageRowPaddingH + BitikFlags.menu.width + BitikSpace.gap12 else BitikDimens.Dialog.languageRowPaddingH).toPx()

private class LanguageRowLayout(private val told: ExactHeight, private val flagged: Boolean) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float = beforeName(flagged) + each(things.last()) + BitikDimens.Dialog.languageRowPaddingH.toPx()

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val sizes = BitikDimens.Dialog
        val flag = if (flagged) measurables[0].measure(Constraints()) else null
        // the longest name has just the room it needs, and the menu, its row and it are rounded one after the other: not less for it
        val text = measurables.last().measure(Constraints(maxWidth = ceil(constraints.maxWidth - beforeName(flagged) - sizes.languageRowPaddingH.toPx() + 1).toInt().coerceAtLeast(0)))
        val high = max(BitikFlags.menu.height.toPx(), text.height.toFloat())
        val top = told.begins + sizes.languageRowPaddingV.toPx()
        val exact = high + 2 * sizes.languageRowPaddingV.toPx()
        val height = (told.begins + exact).roundToInt()
        told.tell(exact, height)
        return layout(constraints.maxWidth, height) {
            flag?.placeRelative(sizes.languageRowPaddingH.toPx().roundToInt(), (top + (high - BitikFlags.menu.height.toPx()) / 2).roundToInt())
            text.placeRelative(beforeName(flagged).roundToInt(), (top + (high - text.height) / 2).roundToInt())
        }
    }
}
