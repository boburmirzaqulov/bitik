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
import androidx.compose.foundation.layout.absolutePadding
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.Placeable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.BitikType
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons
import uz.bitik.design.icons.BitikSvg
import kotlin.math.roundToInt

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
    val barPadding = dimens.viewer.barPaddingV
    Layout(
        content = {
            IconButton(BitikIcons.Back, backLabel, onBack, BarIconButton)
            TypeTag(tag, tagColor, fit, Modifier.padding(start = fit.gap))
            // the gap and the title's own padding in one: a browser adds first and rounds once, two paddings are rounded one by one
            Column(Modifier.padding(start = fit.gap + fit.titlePaddingStart, end = fit.gap)) {
                BitikText(title, type.viewerTitle, Modifier.semantics { heading() }, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                if (meta.isNotEmpty()) BitikText(meta, type.viewerMeta, color = colors.muted, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
            if (edit != null) EditButton(edit, fit, (if (fit.editWords) Modifier else BarIconButton).padding(end = fit.gap))
            MenuButton(menuLabel, onMenu, IconButtonKind.Plain, BarIconButton)
        },
        modifier = modifier
            .fillMaxWidth()
            .background(colors.chrome)
            .lineBelow(hairline, colors.line)
            .padding(bottom = hairline)          // not added to the one below: the browser rounds a border by itself, too
            .absolutePadding(left, barPadding, right, barPadding),
        measurePolicy = if (edit != null) (if (fit == ViewerBarFit.Narrow) NarrowBarWithEdit else WideBarWithEdit) else if (fit == ViewerBarFit.Narrow) NarrowBar else WideBar,
    )
}

private val NarrowBar = ViewerBarLayout(ViewerBarFit.Narrow, edit = false)
private val NarrowBarWithEdit = ViewerBarLayout(ViewerBarFit.Narrow, edit = true)
private val WideBar = ViewerBarLayout(ViewerBarFit.Wide, edit = false)
private val WideBarWithEdit = ViewerBarLayout(ViewerBarFit.Wide, edit = true)

/** How many letters of its own size (em) the name in the bar has room for at least, before the type gives it its place. The web's `fitBar`. */
internal const val TITLE_LEAST_EM = 8

/**
 * Whether the type's tag gives way. [titleBox] is what the bar leaves for the name with its paddings while the tag is there, in pixels:
 * asked like this, the answer does not depend on whether the tag is shown now, and cannot go back and forth.
 */
internal fun Density.viewerTagGone(titleBox: Int, fit: ViewerBarFit): Boolean =
    isTextLarger && titleBox - (fit.gap + fit.titlePaddingStart + fit.gap).toPx() < TITLE_LEAST_EM * BitikType.viewerTitle.fontSize.toPx()

/**
 * How high a thing in the bar is before any rounding. A button of 42 dp is 110.25 px and is measured as 110; in a bar that its name
 * and facts make 111 px high (larger text) a browser puts it 0.375 px down, which is none, and half of the measured difference is a whole one.
 */
private data class BarHeight(val height: Dp) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@BarHeight
}
/** Back, ⋮ and the edit button of the narrow bar: `.icon-btn`, `#editBtn` */
private val BarIconButton: Modifier = BarHeight(IconButtonKind.Plain.size)

/**
 * The bar's five things beside each other in the middle of its height, the name taking what the others leave: a `Row` whose second
 * thing, the type, can make room ([viewerTagGone]), which needs the measured widths of the others. Places are a Row's to the pixel
 * at the normal size: each thing with its own paddings in one box, one after the other; only that a button is put into the middle by
 * its height before rounding ([BarHeight]), which makes a difference once larger text has made the bar higher than its buttons.
 */
private class ViewerBarLayout(private val fit: ViewerBarFit, private val edit: Boolean) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val width = constraints.maxWidth
        var left = width
        fun beside(m: Measurable): Placeable = m.measure(Constraints(maxWidth = left.coerceAtLeast(0), maxHeight = constraints.maxHeight)).also { left -= it.width }
        val back = beside(measurables[0])
        val tag = beside(measurables[1])
        val button = if (edit) beside(measurables[3]) else null
        val menu = beside(measurables.last())
        val gone = viewerTagGone(left, fit)
        if (gone) left += tag.width
        val title = measurables[2].measure(Constraints(minWidth = left.coerceAtLeast(0), maxWidth = left.coerceAtLeast(0), maxHeight = constraints.maxHeight))
        // not placed: not drawn, and not there for a screen reader (`visibility:hidden` on the web)
        val shown = listOfNotNull(back, if (gone) null else tag, title, button, menu)
        val height = constraints.constrainHeight(shown.maxOf { it.height })
        return layout(width, height) {
            var x = 0
            for (p in shown) {
                val exact = (p.parentData as? BarHeight)?.height?.toPx() ?: p.height.toFloat()
                p.placeRelative(x, ((height - exact) / 2).roundToInt()); x += p.width
            }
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
private fun TypeTag(text: String, color: Color, fit: ViewerBarFit, modifier: Modifier) = Box(
    modifier.background(color, BitikTheme.shapes.tag).defaultMinSize(fit.tagMinWidth, fit.tagHeight).padding(horizontal = fit.tagPaddingH),
    Alignment.Center,
) { BitikText(text, fit.tagStyle, color = BitikTheme.colors.tagInk, maxLines = 1, softWrap = false) }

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
