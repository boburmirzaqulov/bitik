package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.roundToInt
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons
import uz.bitik.design.icons.BitikSvg

/**
 * The edit button of the viewer's bar (`#editBtn`).
 *
 * @param label "edit", or "save" while [editing]: shown from 420 dp of width on, and what a screen reader says at any width
 * @param editing cells of a table are being changed (`.on`): the button is filled and saves
 */
@Immutable
data class ViewerEdit(val label: String, val editing: Boolean = false, val onClick: () -> Unit)

/**
 * The bar over an open document (`.v-top`): Back, the file's type, its name over a line of facts, the edit button where
 * the file can be edited, and ⋮. Name and facts are one line each and end in "…" where they do not fit. In full screen the
 * screen leaves the bar out; over a photo there is [ViewerPhotoBar] instead.
 *
 * As wide as it is allowed to be. In a window narrower than 420 dp it is packed tighter, and the edit button is only an icon:
 * by the window's width and not by the bar's, like the CSS's media query. With larger text that is so up to a wider window, as much
 * wider as the button's words are: at 420 dp and 200 % they would leave nothing of the name, and push ⋮ off the screen.
 *
 * With larger text only: where the name would have room for fewer than eight of its own letters ([TITLE_LEAST_EM]), the type is not
 * shown and the name has its place; the line of facts under the name says the type anyway. (At 200 % on a 320 dp phone the bar read "Taq…".)
 *
 * @param tag the type in capitals, "DOCX"; [tagColor] is its `BitikTheme.colors.files.….accent`
 * @param insets of the phone's bars and cutout; only the sides count here (`.gut`), the top is the screen's
 */
@Composable
fun ViewerTopBar(
    tag: String,
    tagColor: Color,
    title: String,
    meta: String,
    backLabel: String,
    onBack: () -> Unit,
    menuLabel: String,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    edit: ViewerEdit? = null,
    insets: WindowInsets = safeArea(),
) {
    val density = LocalDensity.current
    val fit = with(density) { ViewerBarFit.of(LocalWindowInfo.current.containerSize.width.toDp(), textGrowth(BitikType.buttonSmall)) }
    val colors = BitikTheme.colors
    val type = BitikTheme.type
    val dimens = BitikTheme.dimens
    val direction = LocalLayoutDirection.current
    // `.gut` less the 8 dp by which Back and ⋮ stick out of it
    fun side(inset: Int) = maxOf(dimens.gutter, with(density) { inset.toDp() }) - dimens.viewer.barButtonOverhang
    val left = side(insets.getLeft(density, direction))
    val right = side(insets.getRight(density, direction))
    val hairline = BitikTheme.hairline
    val tagAt = remember { SubPixel() }
    val room = remember { ExactRoom() }
    val told = remember { ExactHeight() }
    // before rounding, as a browser adds it: a tag that is said rounded up puts the name behind it up to a pixel to the right
    val tagWidth = tagWord(tag, fit.tagStyle).let { with(density) { tagWidth(it, fit.tagMinWidth.toPx(), fit.tagPaddingH.toPx()) } }
    Layout(
        content = {
            IconButton(BitikIcons.Back, backLabel, onBack, BarIconButton)
            TypeTag(tag, tagColor, fit, tagAt)
            Column {
                CutText(title, type.viewerTitle, Modifier.semantics { heading() }, room = room)
                if (meta.isNotEmpty()) CutText(meta, type.viewerMeta, color = colors.muted, room = room)
            }
            if (edit != null) EditButton(edit, fit, if (fit.editWords) Modifier else BarIconButton)
            MenuButton(menuLabel, onMenu, IconButtonKind.Plain, BarIconButton)
        },
        modifier = modifier
            .inPixelRows(told)
            .fillMaxWidth()
            .background(colors.chrome)
            .lineBelow(hairline, colors.line),
        measurePolicy = remember(fit, edit != null, left, right, hairline, tagAt, tagWidth, room, told) { ViewerBarLayout(fit, edit != null, left, right, dimens.viewer.barPaddingV, hairline, tagAt, tagWidth, room, told) },
    )
}

/**
 * The bars over a document under each other: the viewer's own ([ViewerTopBar]) and the [FindBar] below it. Not a Column: with larger text the first one is 144.5 px high,
 * so the second begins at half a pixel, and a browser rounds each thing in it from there (the field at 160.25 is painted from 160). From the whole pixel that a Column puts
 * the second bar on, the field came to 161.
 *
 * @param onEnd where they end, in pixels and before rounding: whatever stands under them counts from there
 */
@Composable
fun ViewerBars(modifier: Modifier = Modifier, onEnd: ((Float) -> Unit)? = null, bars: @Composable () -> Unit) {
    val told = remember { ExactHeight() }
    PixelRows(if (onEnd == null) modifier else modifier.onGloballyPositioned { onEnd(it.size.height + told.spare) }, told = told, rows = bars)
}

/** How many letters of its own size (em) the name in the bar has room for at least, before the type gives it its place. The web's `fitBar`. */
internal const val TITLE_LEAST_EM = 8

/**
 * Whether the type's tag gives way. [titleBox] is what the bar leaves for the name with its paddings while the tag is there, in pixels:
 * asked like this, the answer does not depend on whether the tag is shown now, and cannot go back and forth.
 */
internal fun Density.viewerTagGone(titleBox: Int, fit: ViewerBarFit): Boolean =
    isTextLarger && titleBox - (fit.gap + fit.titlePaddingStart + fit.gap).toPx() < TITLE_LEAST_EM * BitikType.viewerTitle.fontSize.toPx()

/** Back, ⋮, the edit button of the narrow bar and those of the find bar: `.icon-btn`, `#editBtn`. 42 dp are 110.25 px and are measured as 110: the bar counts with the fraction. */
internal val BarIconButton: Modifier = Modifier.exactly(IconButtonKind.Plain.size)

/**
 * The bar's five things beside each other in the middle of its height, the name taking what the others leave: a row whose second
 * thing, the type, can make room ([viewerTagGone]), which needs the widths of the others.
 *
 * Every place is one sum of exact lengths, rounded once, as in a browser (WholePixels.kt): Back and the type from the left edge, ⋮ and
 * the edit button back from the right one, the paddings above and below and the line under the bar in the same sum as the things
 * between them. As modifiers around a Row they were rounded one by one, and at 3.25 px per dp the bar was a pixel higher than the web's
 * (6 dp are 19.5 px, twice) with the type two pixels low.
 */
private class ViewerBarLayout(private val fit: ViewerBarFit, private val edit: Boolean, private val left: Dp, private val right: Dp, private val padding: Dp, private val line: Dp, private val tagAt: SubPixel, private val tagWidth: Float, private val room: ExactRoom, private val told: ExactHeight) : FillsWidth() {
    override fun Density.wide(things: List<IntrinsicMeasurable>, each: (IntrinsicMeasurable) -> Int): Float {
        fun button(m: IntrinsicMeasurable) = (m.parentData as? ExactSize)?.width?.toPx() ?: each(m).toFloat()
        return left.toPx() + button(things[0]) + fit.gap.toPx() + tagWidth + (fit.gap + fit.titlePaddingStart).toPx() + each(things[2]) +
            (if (edit) fit.gap.toPx() + button(things[3]) else 0f) + fit.gap.toPx() + button(things.last()) + right.toPx()
    }

    override fun MeasureScope.fill(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val width = constraints.maxWidth
        val gap = fit.gap.toPx()
        val free = Constraints(maxHeight = constraints.maxHeight)
        val back = measurables[0].measure(free)
        val menu = measurables.last().measure(free)
        val button = if (edit) measurables[3].measure(free) else null
        val backWidth = measurables[0].exactWidth(back, this)
        val menuWidth = measurables.last().exactWidth(menu, this)
        val buttonWidth = if (button == null) 0f else measurables[3].exactWidth(button, this)
        // from the left: Back, then the type
        val tagLeft = left.toPx() + backWidth + gap
        val tagHeight = fit.tagHeight.toPx()
        // back from the right: ⋮, then the edit button, each with the gap before it
        val menuLeft = (width - right.toPx() - menuWidth).roundToInt()
        var fromEnd = right.toPx() + menuWidth + gap
        val buttonLeft = (width - fromEnd - buttonWidth).roundToInt()
        if (button != null) fromEnd += buttonWidth + gap
        val gone = viewerTagGone(floor(width - fromEnd + gap - tagLeft - tagWidth).toInt(), fit)
        val titleLeft = (if (gone) tagLeft else tagLeft + tagWidth + gap) + fit.titlePaddingStart.toPx()
        room.px = width - fromEnd - titleLeft
        val wide = floor(room.px + .01f).toInt().coerceAtLeast(0)
        val title = measurables[2].measure(Constraints(minWidth = wide, maxWidth = wide, maxHeight = constraints.maxHeight))

        val backHeight = measurables[0].exactHeight(back, this)
        val menuHeight = measurables.last().exactHeight(menu, this)
        val buttonHeight = if (button == null) 0f else measurables[3].exactHeight(button, this)
        val inner = maxOf(maxOf(backHeight, menuHeight, buttonHeight), title.height.toFloat(), if (gone) 0f else tagHeight)
        val above = padding.toPx()
        val exact = 2 * above + inner + line.roundToPx()
        val height = constraints.constrainHeight(exact.roundToInt())
        told.tell(exact, height)          // the first of the [ViewerBars]: it begins on a whole pixel, and what is under it may not
        fun middle(size: Float): Float = above + (inner - size) / 2
        // The type as a browser paints it, each edge rounded from its exact place. Not measured at all when it has made room: not drawn,
        // and not there for a screen reader (`visibility:hidden` on the web); a thing that is not placed is neither.
        val tagTop = middle(tagHeight)
        tagAt.set(tagLeft, tagLeft.roundToInt(), tagTop, tagTop.roundToInt())
        val type = if (gone) null else measurables[1].measure(Constraints.fixed((tagLeft + tagWidth).roundToInt() - tagLeft.roundToInt(), (tagTop + tagHeight).roundToInt() - tagTop.roundToInt()))
        return layout(width, height) {
            back.placeRelative(left.roundToPx(), middle(backHeight).roundToInt())
            type?.placeRelative(tagLeft.roundToInt(), tagTop.roundToInt())
            title.placeRelative(titleLeft.roundToInt(), middle(title.height.toFloat()).roundToInt())
            button?.placeRelative(buttonLeft, middle(buttonHeight).roundToInt())
            menu.placeRelative(menuLeft, middle(menuHeight).roundToInt())
        }
    }
}

/**
 * What is left of the bar over a photo (`#viewer.photo .v-top`): two round buttons that float on the picture. Between them
 * the picture can be touched. Name and facts are there for a screen reader only.
 *
 * The buttons are 8 dp from the sides whatever the phone has there, like on the web, so a cutout can lie over one in landscape.
 */
@Composable
fun ViewerPhotoBar(
    title: String,
    meta: String,
    backLabel: String,
    onBack: () -> Unit,
    menuLabel: String,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier.fillMaxWidth().padding(BitikDimens.Viewer.photoBarPaddingH, BitikDimens.Viewer.photoBarPaddingTop, BitikDimens.Viewer.photoBarPaddingH, 0.dp),
    Arrangement.SpaceBetween,
) {
    IconButton(BitikIcons.Back, backLabel, onBack, kind = IconButtonKind.OnPhoto)
    Spacer(Modifier.size(1.dp).semantics { heading(); text = AnnotatedString("$title, $meta") })
    MenuButton(menuLabel, onMenu, IconButtonKind.OnPhoto)
}

/** `aria-expanded="false"`: a screen reader hears that there is more behind it. The open menu covers the button. */
@Composable
private fun MenuButton(label: String, onClick: () -> Unit, kind: IconButtonKind, modifier: Modifier = Modifier) =
    IconButton(BitikIcons.BarMore, label, onClick, modifier.semantics { expand { onClick(); true } }, kind)

/** How the bar is packed: `@media (max-width:419.98px)`, by the width of the window. */
internal enum class ViewerBarFit(
    /** `.v-top` gap */
    val gap: Dp,
    /** `.v-top .tt` */
    val titlePaddingStart: Dp,
    /** `#vTag` */
    val tagMinWidth: Dp,
    val tagHeight: Dp,
    val tagPaddingH: Dp,
    val tagStyle: TextStyle,
    /** `#editBtn svg` */
    val editIcon: Dp,
    /** `#editLbl` can be seen */
    val editWords: Boolean,
) {
    Narrow(BitikSpace.gap4, BitikDimens.Viewer.titlePaddingStartNarrow, BitikDimens.Viewer.tagNarrowMinWidth, BitikDimens.Viewer.tagNarrowHeight, BitikDimens.Viewer.tagNarrowPaddingH, BitikType.tagNarrow, IconButtonKind.BarEdit.iconSize, editWords = false),
    Wide(BitikSpace.gap6, 0.dp, BitikDimens.Viewer.tagMinWidth, BitikDimens.Viewer.tagHeight, BitikDimens.Viewer.tagPaddingH, BitikType.tag, BitikDimens.Icon.pill, editWords = true),
    ;

    companion object {
        /** [growth]: how much larger than at the normal size the words of the edit button are. */
        fun of(width: Dp, growth: Float = 1f) = if (width < BitikDimens.narrowScreen * growth.coerceAtLeast(1f)) Narrow else Wide
    }
}

/** `.tag`: the file's type, white on its colour in both themes. */
@Composable
private fun TypeTag(text: String, color: Color, fit: ViewerBarFit, origin: SubPixel) =
    TagLetters(text, fit.tagStyle, BitikTheme.colors.tagInk, fit.tagMinWidth, fit.tagHeight, Modifier.background(color, BitikTheme.shapes.tag), fit.tagPaddingH, origin)

/** `#editBtn`: an icon in the narrow bar, a `.pill` with words in the wide one. Neither shows anything while pressed. */
@Composable
private fun EditButton(edit: ViewerEdit, fit: ViewerBarFit, modifier: Modifier) {
    val colors = BitikTheme.colors
    val icon: BitikSvg = if (edit.editing) BitikIcons.BarSave else BitikIcons.BarEdit
    val ink = if (edit.editing) colors.onAccent else colors.ink
    if (!fit.editWords) return IconButton(icon, edit.label, edit.onClick, modifier, IconButtonKind.BarEdit, ink, if (edit.editing) colors.accent else Color.Transparent)
    val shape = BitikTheme.shapes.buttonSmall
    val border = BitikTheme.hairline
    Row(
        modifier
            .focusRing(shape)
            .background(if (edit.editing) colors.accent else colors.chrome2, shape)
            .border(border, if (edit.editing) colors.accent else colors.line, shape)
            .clickable(null, BitikPress.none, role = Role.Button, onClick = edit.onClick)
            .padding(BitikDimens.Viewer.pillPaddingH + border, BitikDimens.Viewer.pillPaddingV + border),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // the gap (6 dp, `.pill`) in the icon's box: one length to round instead of two, as a browser adds first
        Box(Modifier.width(fit.editIcon + BitikSpace.gap6)) { BitikIcon(icon, tint = ink, size = fit.editIcon) }
        BitikText(edit.label, BitikTheme.type.buttonSmall, color = ink, maxLines = 1, softWrap = false)
    }
}

/** `env(safe-area-inset-*)`: the phone's bars and the cutout. */
@Composable
internal fun safeArea(): WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
