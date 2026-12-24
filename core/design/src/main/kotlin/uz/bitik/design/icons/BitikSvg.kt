package uz.bitik.design.icons

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikTheme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * A drawing of the web app: a view box of [width] × [height] units and shapes on it, painted one after another as a browser
 * paints an `<svg>`. All of them are in [BitikIcons] and [BitikFlags].
 *
 * Why not Compose's ImageVector: it turns arcs into cubic curves that only come near, and has no circles and rounded
 * rectangles at all; and its painter draws the whole icon into a bitmap and colours that, while SVG blends every shape by
 * itself. Here the shapes, their order and their paints are the browser's.
 */
@Immutable
class BitikSvg internal constructor(internal val width: Float, internal val height: Float, internal vararg val shapes: SvgShape)

/** One shape: the outline that [draw] adds to an empty path, in units of the view box, with the paints of SVG. `null` is `none`. */
internal class SvgShape(
    val fill: Color? = null,
    val stroke: Color? = null,
    val width: Float = 0f,
    val cap: StrokeCap = StrokeCap.Butt,
    val join: StrokeJoin = StrokeJoin.Miter,
    val draw: Path.() -> Unit,
)

/** `currentColor`: takes the tint. */
internal val Ink = Color.Unspecified

internal fun Path.oval(cx: Float, cy: Float, rx: Float, ry: Float) = addOval(Rect(cx - rx, cy - ry, cx + rx, cy + ry))
internal fun Path.box(x: Float, y: Float, width: Float, height: Float, rx: Float, ry: Float) = addRoundRect(RoundRect(x, y, x + width, y + height, CornerRadius(rx, ry)))

/**
 * A piece of an ellipse, going on from where the path is; angles in degrees. Chromium draws an arc in equal pieces of at most
 * 120 degrees (Skia's SkPath::arcTo with radii). The curve is the same however it is cut, but its painted edge moves by up to a
 * quarter of a pixel with the cuts, so they are made at the same places here. A longer piece than a quarter turn would be cut
 * once more by `arcTo` itself, at 90 degrees; halves are not.
 */
internal fun Path.arc(cx: Float, cy: Float, rx: Float, ry: Float, start: Float, sweep: Float) {
    var pieces = ceil(abs(sweep) / 120).toInt()
    if (abs(sweep) / pieces > 90) pieces *= 2
    val oval = Rect(cx - rx, cy - ry, cx + rx, cy + ry)
    for (i in 0 until pieces) arcTo(oval, start + sweep * i / pieces, sweep / pieces, forceMoveTo = false)
}

/**
 * An icon, as the web draws it: [size] is the CSS's width and height ([BitikDimens.icon] has them all), [tint] the text colour
 * around it (`currentColor`); without one, or if it is `Color.Unspecified`, the main text colour. The width of the lines grows
 * with the size. The size is fixed, as with the CSS's `flex:none`: another size in [modifier] only changes the room around it.
 * Without a meaning of its own for a screen reader, like the web's `aria-hidden` icons: the button around it has the label.
 */
@Composable
fun BitikIcon(icon: BitikSvg, modifier: Modifier = Modifier, tint: Color = BitikTheme.colors.ink, size: Dp = BitikDimens.icon.standard) {
    // read only while drawing: a new tint does not build the paths again
    val ink by rememberUpdatedState(tint.takeOrElse { BitikTheme.colors.ink })
    Spacer(
        modifier.requiredSize(size).drawWithCache {
            // Not `this.size`: that is rounded to whole pixels, and a browser rounds only the place of an icon. 22 px are 57.75
            // device pixels, and that is the scale of the lines.
            val box = size.toPx()
            val scale = min(box / icon.width, box / icon.height)
            val shapes = icon.scaled(scale, (box - icon.width * scale) / 2, (box - icon.height * scale) / 2)
            // an <svg> cuts off what leaves its box, and the box is whole pixels
            onDrawBehind { clipRect { draw(shapes, ink) } }
        },
    )
}

/** A flag, as `flag()` in web/i18n-core.js draws it: it covers the whole [size] and what sticks out is cut off. */
@Composable
fun BitikFlag(flag: BitikSvg, modifier: Modifier = Modifier, size: DpSize = BitikFlags.row) = Spacer(
    modifier.requiredSize(size).clip(BitikTheme.shapes.flag).drawWithCache {
        val scale = max(size.width.toPx() / flag.width, size.height.toPx() / flag.height)
        val left = (size.width.toPx() - flag.width * scale) / 2
        val top = (size.height.toPx() - flag.height * scale) / 2
        val shapes = flag.scaled(scale, left, top)
        // the frame of every flag: a rounded clip and a faint line on its edge, in units of the view box
        val edge = Path().apply { addRoundRect(RoundRect(left, top, left + flag.width * scale, top + flag.height * scale, CornerRadius(2 * scale))) }
        val line = Stroke(.6f * scale)
        onDrawBehind {
            clipPath(edge) { draw(shapes, Color.Black) }
            drawPath(edge, FlagEdge, style = line)
        }
    },
)
private val FlagEdge = Color.Black.copy(alpha = .18f)

private class ScaledShape(val path: Path, val fill: Color?, val stroke: Color?, val line: Stroke)

/**
 * The shapes in pixels. The paths themselves are scaled, not the canvas: before Android 9 a hardware canvas draws a path at
 * its own size first and then stretches the picture, which would be a blurred icon.
 */
private fun BitikSvg.scaled(scale: Float, left: Float, top: Float): List<ScaledShape> {
    val matrix = Matrix().apply { translate(left, top); scale(scale, scale) }
    return shapes.map { s ->
        val path = Path().apply { s.draw(this); transform(matrix) }
        // 4 is SVG's miter limit
        ScaledShape(path, s.fill, s.stroke, Stroke(s.width * scale, miter = 4f, cap = s.cap, join = s.join))
    }
}

private fun DrawScope.draw(shapes: List<ScaledShape>, ink: Color) { for (i in shapes.indices) draw(shapes[i], ink) }

private fun DrawScope.draw(shape: ScaledShape, ink: Color) {
    fun color(c: Color) = if (c == Ink) ink else c
    shape.fill?.let { drawPath(shape.path, color(it)) }
    shape.stroke?.let { drawPath(shape.path, color(it), style = shape.line) }
}
