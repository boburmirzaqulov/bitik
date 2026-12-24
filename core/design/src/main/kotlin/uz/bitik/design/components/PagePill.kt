package uz.bitik.design.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import uz.bitik.design.BitikMotion
import uz.bitik.design.BitikOpacity
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikShadow
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.bitikShadow
import kotlin.math.abs

/**
 * The floating page counter of a PDF, "3 / 12" (`.pgpill`): a tap opens "Go to page". It shows nothing while pressed, like
 * on the web. Where it floats (20 dp above the bottom) and when it comes and goes is the screen's business.
 *
 * While it is away it cannot be touched, but the count stays there for a screen reader, as in the web's hidden `#pgNow`.
 *
 * @param count the text, "3 / 12"
 * @param label what a screen reader says about the button: page, pages in all, and what a tap does
 * @param visible false fades it out, true fades it in
 */
@Composable
fun PagePill(count: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, visible: Boolean = true) {
    val colors = BitikTheme.colors
    val dimens = BitikTheme.dimens.viewer
    val shape = BitikTheme.shapes.pageCounter
    val shadow = BitikTheme.shadows.pageCounter
    val opacity = animateFloatAsState(
        if (visible) BitikOpacity.pageCounter else 0f,
        tween(if (visible) BitikMotion.pageCounterInMs else BitikMotion.pageCounterOutMs, easing = BitikMotion.ease),
        label = "page counter",
    )
    Box(modifier) {
        Box(
            Modifier
                .drawWithCache { fadedWithShadow(shadow) { opacity.value } }
                .focusRing(shape)
                .bitikShadow(shadow, shape)
                .background(colors.ink, shape)
                .then(if (visible) Modifier.semantics { contentDescription = label }.clickable(null, BitikPress.none, role = Role.Button, onClick = onClick) else Modifier)
                .defaultMinSize(dimens.pageCounterMinWidth, dimens.pageCounterHeight)
                .bothSides(dimens.pageCounterPaddingH),
            Alignment.Center,
        ) { BitikText(count, BitikTheme.type.pageCounter, Modifier.clearAndSetSemantics {}, colors.chrome, maxLines = 1, softWrap = false) }
        Spacer(Modifier.size(1.dp).semantics { text = AnnotatedString(count) })
    }
}

/** Padding at both sides, added before it is rounded as a browser does: twice 52.5 pixels are 105, and `padding` makes 106 of them. */
private fun Modifier.bothSides(padding: Dp) = layout { content, constraints ->
    val room = (padding * 2).roundToPx()
    val placed = content.measure(constraints.offset(horizontal = -room))
    layout(constraints.constrainWidth(placed.width + room), placed.height) { placed.place(room / 2, 0) }
}

/**
 * CSS `opacity` on an element with a shadow: the two are painted together and then made transparent as one picture. Not
 * `Modifier.alpha`: its layer is as large as the element and cuts the shadow off, so this one has the shadow's room round it.
 */
private fun CacheDrawScope.fadedWithShadow(shadow: BitikShadow, opacity: () -> Float): DrawResult {
    val room = shadow.blur.toPx() * 1.5f + abs(shadow.y.toPx())          // three sigmas of the blur, then it is moved
    val area = Rect(-room, -room, size.width + room, size.height + room)
    val paint = Paint()
    return onDrawWithContent {
        val now = opacity()
        if (now > 0f) drawIntoCanvas { canvas ->
            paint.alpha = now
            canvas.saveLayer(area, paint)
            drawContent()
            canvas.restore()
        }
    }
}
