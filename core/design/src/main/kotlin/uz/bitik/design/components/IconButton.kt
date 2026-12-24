package uz.bitik.design.components

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikOpacity
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikShapes
import uz.bitik.design.BitikTheme
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikSvg

/** The buttons without words that the web app has: size, corners, icon size and what a press does belong together. */
enum class IconButtonKind(
    /** Width and height, which are also the touch target. */
    val size: Dp,
    val shape: RoundedCornerShape,
    val iconSize: Dp,
    internal val press: IndicationNodeFactory,
) {
    /** `.icon-btn`: Back and ⋮ of the viewer, the find bar. */
    Plain(BitikDimens.iconButton, BitikShapes.iconButton, BitikDimens.Icon.standard, BitikPress.fill(BitikShapes.iconButton)),
    /** `.icon-btn.hbtn`: Settings on the home page, Back in Settings. */
    Round(BitikDimens.roundButton, BitikShapes.roundButton, BitikDimens.Icon.standard, BitikPress.fill(BitikShapes.roundButton)),
    /** `.h-field .icon-btn`: clears the search field of the home page. */
    InSearch(BitikDimens.Home.searchClear, BitikShapes.searchField, BitikDimens.Icon.standard, BitikPress.fill(BitikShapes.searchField)),
    /** `.vd-clr`: clears a field of a dialog. It is not an `.icon-btn` on the web and shows nothing while pressed. */
    InField(BitikDimens.Dialog.fieldClear, BitikShapes.iconButton, BitikDimens.Icon.clear, BitikPress.none),
    /** `#editBtn` on a narrow phone: a `.pill` that lost its words, so nothing while pressed. For [ViewerTopBar] only. */
    BarEdit(BitikDimens.iconButton, BitikShapes.editIconButton, BitikDimens.Icon.standard, BitikPress.none),
    /** `#viewer.photo #backBtn, #moreBtn`: over a photo. Its own dark circle hides what `.icon-btn:active` would show. For [ViewerPhotoBar] only. */
    OnPhoto(BitikDimens.roundButton, BitikShapes.roundButton, BitikDimens.Icon.standard, BitikPress.none),
    ;

    /** The icon's colour in the web's rules. */
    internal fun tint(colors: BitikColors): Color = when (this) {
        InField -> colors.muted
        OnPhoto -> colors.onPhotoButton
        else -> colors.ink
    }

    internal fun fill(colors: BitikColors): Color = if (this == OnPhoto) colors.photoButton else Color.Transparent
}

/**
 * A button with only an icon.
 *
 * @param label what it does, in the user's language: the only thing a screen reader can say about it (`aria-label`)
 * @param kind which of the web's buttons it is
 * @param tint the icon's colour; by default the web's for this [kind]
 * @param fill the background; by default the web's for this [kind], which is none but over a photo
 * @param enabled when false it looks as in `.findbar .icon-btn:disabled`, cannot be pressed, and a screen reader says so
 */
@Composable
fun IconButton(
    icon: BitikSvg,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: IconButtonKind = IconButtonKind.Plain,
    tint: Color = kind.tint(BitikTheme.colors),
    fill: Color = kind.fill(BitikTheme.colors),
    enabled: Boolean = true,
) = Box(
    modifier
        .size(kind.size)
        // a layer only while disabled: nothing of the button reaches out of it then, not even the focus ring
        .then(if (enabled) Modifier else Modifier.alpha(BitikOpacity.disabled))
        .focusRing(kind.shape)
        .background(fill, kind.shape)
        .semantics { contentDescription = label }
        .clickable(interactionSource = null, indication = kind.press, enabled = enabled, role = Role.Button, onClick = onClick),
    Alignment.Center,
) { BitikIcon(icon, tint = tint, size = kind.iconSize) }
