package uz.bitik.design.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikMotion
import uz.bitik.design.BitikShadow
import uz.bitik.design.BitikShadows
import uz.bitik.design.BitikShapes
import uz.bitik.design.bitikShadow

/** The sizes of a switch: the web has two that are drawn alike. */
@Immutable
internal enum class SwitchKind(val width: Dp, val height: Dp, val inset: Dp, val thumb: Dp, val travel: Dp, val thumbShape: Shape, val shadow: BitikShadow) {
    /** `.s-tog` */
    Settings(
        BitikDimens.Settings.toggleWidth, BitikDimens.Settings.toggleHeight, BitikDimens.Settings.toggleInset, BitikDimens.Settings.toggleThumb,
        BitikDimens.Settings.toggleTravel, BitikShapes.toggleThumb, BitikShadows.toggleThumb,
    ),
    /** `.vs-sw` */
    Menu(
        BitikDimens.Dialog.menuSwitchWidth, BitikDimens.Dialog.menuSwitchHeight, BitikDimens.Dialog.menuSwitchInset, BitikDimens.Dialog.menuSwitchThumb,
        BitikDimens.Dialog.menuSwitchTravel, BitikShapes.menuSwitchThumb, BitikShadows.menuSwitchThumb,
    ),
}

/**
 * The picture of a switch: a track that goes from the colour [off] to [on], and on it a [thumb]. Silent and not clickable; the row
 * around it is the control. A change takes [BitikMotion.toggleMs] with [BitikMotion.ease], track and thumb together (the CSS's
 * `transition:… .15s`), and none at all with "remove animations". The thumb's colour has no transition on the web either.
 */
@Composable
internal fun SwitchPicture(kind: SwitchKind, checked: Boolean, off: Color, on: Color, thumb: Color, modifier: Modifier = Modifier) {
    // 0 is off, 1 is on; read only while drawing, so an animation composes nothing
    val place = animateFloatAsState(if (checked) 1f else 0f, SwitchMotion, label = "switch")
    Box(
        modifier.size(kind.width, kind.height).drawBehind { drawRoundRect(mixCss(off, on, place.value), cornerRadius = CornerRadius(size.height / 2)) },
        // the inset is also the middle, and the middle is right when a track of 73.5 pixels has become 74
        Alignment.CenterStart,
    ) {
        Spacer(
            Modifier.padding(start = kind.inset)
                .graphicsLayer { translationX = kind.travel.toPx() * place.value }          // a CSS transform: not rounded to whole pixels
                .size(kind.thumb).bitikShadow(kind.shadow, kind.thumbShape).background(thumb, kind.thumbShape),
        )
    }
}

private val SwitchMotion = tween<Float>(BitikMotion.toggleMs, easing = BitikMotion.ease)

/** Between two opaque colours, as a CSS transition goes: in sRGB. Compose's `lerp` goes through Oklab, another colour half way. */
internal fun mixCss(from: Color, to: Color, part: Float): Color = when (part) {
    0f -> from
    1f -> to          // the colour itself, not one a rounding step beside it
    else -> Color(from.red + (to.red - from.red) * part, from.green + (to.green - from.green) * part, from.blue + (to.blue - from.blue) * part)
}
