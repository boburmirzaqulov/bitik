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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikMotion
import uz.bitik.design.BitikShadow
import uz.bitik.design.BitikShadows
import uz.bitik.design.BitikShapes
import uz.bitik.design.bitikShadow
import kotlin.math.roundToInt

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
 *
 * [origin]: given by a layout that adds before it rounds and knows where the switch really begins ([SubPixel]). The track is then as
 * large as that layout makes it, and the thumb stands where a browser paints it: each of its edges rounded from the exact place.
 * Without it the switch is put on a whole pixel as it is, and the thumb into the middle of its height.
 */
@Composable
internal fun SwitchPicture(kind: SwitchKind, checked: Boolean, off: Color, on: Color, thumb: Color, modifier: Modifier = Modifier, origin: SubPixel? = null) {
    // 0 is off, 1 is on; read only while drawing, so an animation composes nothing
    val place = animateFloatAsState(if (checked) 1f else 0f, SwitchMotion, label = "switch")
    val track = Modifier.drawBehind { drawRoundRect(mixCss(off, on, place.value), cornerRadius = CornerRadius(size.height / 2)) }
    val knob = Modifier
        .graphicsLayer { translationX = kind.travel.toPx() * place.value }          // a CSS transform: not rounded to whole pixels
    if (origin == null) Box(
        modifier.size(kind.width, kind.height).then(track),
        // the inset is also the middle, and the middle is right when a track of 73.5 pixels has become 74
        Alignment.CenterStart,
    ) { Spacer(Modifier.padding(start = kind.inset).then(knob).size(kind.thumb).bitikShadow(kind.shadow, kind.thumbShape).background(thumb, kind.thumbShape)) }
    else Layout({ Spacer(knob.bitikShadow(kind.shadow, kind.thumbShape).background(thumb, kind.thumbShape)) }, modifier.then(track)) { (it), constraints ->
        val edges = switchThumb(kind, origin.x, origin.y)
        val placed = it.measure(Constraints.fixed(edges.width, edges.height))
        layout(constraints.constrainWidth(kind.width.roundToPx()), constraints.constrainHeight(kind.height.roundToPx())) { placed.place(edges.left, edges.top) }
    }
}

/**
 * Where the thumb of a switch stands on its track, in pixels from the track's painted corner, when the switch's exact place lies
 * ([x], [y]) of a pixel behind that corner: `left:2px;top:2px` of the web's `::after`, each edge rounded by itself as a browser does.
 */
internal fun Density.switchThumb(kind: SwitchKind, x: Float, y: Float): IntRect {
    val inset = kind.inset.toPx()
    val size = kind.thumb.toPx()
    return IntRect((x + inset).roundToInt(), (y + inset).roundToInt(), (x + inset + size).roundToInt(), (y + inset + size).roundToInt())
}

private val SwitchMotion = tween<Float>(BitikMotion.toggleMs, easing = BitikMotion.ease)

/** Between two opaque colours, as a CSS transition goes: in sRGB. Compose's `lerp` goes through Oklab, another colour half way. */
internal fun mixCss(from: Color, to: Color, part: Float): Color = when (part) {
    0f -> from
    1f -> to          // the colour itself, not one a rounding step beside it
    else -> Color(from.red + (to.red - from.red) * part, from.green + (to.green - from.green) * part, from.blue + (to.blue - from.blue) * part)
}
