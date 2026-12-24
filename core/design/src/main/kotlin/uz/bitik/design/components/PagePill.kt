package uz.bitik.design.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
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
import kotlin.math.ceil

/**
 * The floating page counter of a PDF, "3 / 12" (`.pgpill`): a tap opens "Go to page". It shows nothing while pressed, like
 * on the web. Where it floats (20 dp above the bottom) and when it comes and goes is the screen's business.
 *
 * While it is away it cannot be touched, but the count stays there for a screen reader, as in the web's hidden `#pgNow`.
 *
 * @param count the text, "3 / 12"
 * @param label what a screen reader says about the button: page, pages in all, and what a tap does
 * @param visible false fades it out, true fades it in, also when it is new. A pill that has the keyboard's focus stays
 *   (`.pgpill:focus-visible`)
 */
@Composable
fun PagePill(count: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, visible: Boolean = true) {
    val colors = BitikTheme.colors
    val dimens = BitikTheme.dimens.viewer
    val shape = BitikTheme.shapes.pageCounter
    val shadow = BitikTheme.shadows.pageCounter
    var focused by remember { mutableStateOf(false) }          // only with a keyboard
    val shown = visible || focused
    // it fades in the first time, too; a preview takes only the first frame and is given the end of it
    val inPreview = LocalInspectionMode.current
    val opacity = remember { Animatable(if (shown && inPreview) BitikOpacity.pageCounter else 0f) }
    LaunchedEffect(shown) {
        opacity.animateTo(if (shown) BitikOpacity.pageCounter else 0f, tween(if (shown) BitikMotion.pageCounterInMs else BitikMotion.pageCounterOutMs, easing = BitikMotion.ease))
    }
    Box(modifier) {
        Box(
            Modifier
                .fadedWithShadow(shadow) { opacity.value }
                .focusRing(shape)
                .bitikShadow(shadow, shape)
                .background(colors.ink, shape)
                .onFocusChanged { focused = it.isFocused }
                .then(if (shown) Modifier.semantics { contentDescription = label }.clickable(null, BitikPress.none, role = Role.Button, onClick = onClick) else Modifier)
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
 * `Modifier.alpha`: its layer is as large as the element and cuts the shadow off, so this one is larger by the shadow's room,
 * and the element keeps its place and size. A layer of its own is kept while the pages scroll under it and is not painted again.
 */
private fun Modifier.fadedWithShadow(shadow: BitikShadow, opacity: () -> Float): Modifier = this
    .layout { content, constraints ->
        val room = shadow.room(this)
        val placed = content.measure(constraints.offset(2 * room, 2 * room))
        layout(placed.width - 2 * room, placed.height - 2 * room) { placed.place(-room, -room) }
    }
    .graphicsLayer { alpha = opacity(); compositingStrategy = CompositingStrategy.Offscreen }
    .layout { content, constraints ->
        val room = shadow.room(this)
        val placed = content.measure(constraints.offset(-2 * room, -2 * room))
        layout(placed.width + 2 * room, placed.height + 2 * room) { placed.place(room, room) }
    }

/** Three sigmas of the blur, and the way the shadow is moved; the focus ring needs less. */
private fun BitikShadow.room(density: Density): Int = with(density) { ceil(blur.toPx() * 1.5f + abs(y.toPx())).toInt() }
