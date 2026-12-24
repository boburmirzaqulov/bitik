package uz.bitik.design.components

import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import uz.bitik.design.BitikDimens
import uz.bitik.design.LocalBitikColors
import kotlin.math.floor
import kotlin.math.truncate

/**
 * The keyboard's focus ring, `:focus-visible{outline:2px solid var(--accent)}`. Compose gives a `clickable` the focus only
 * while the phone is used with keys, which is what `:focus-visible` means for a button. [offset] is the CSS's
 * `outline-offset`: from the edge of the element to the inner side of the ring, negative inside a row; it is cut down to whole
 * pixels here, like the ring's width, as a browser does. Goes before
 * `clickable` in the chain. The focus has to be on the element itself, not on something in it.
 */
internal fun Modifier.focusRing(shape: Shape, offset: Dp = BitikDimens.focusRingOffset): Modifier =
    this then FocusRingElement(shape, offset, field = false, source = null)

/**
 * `:focus-within{box-shadow:inset 0 0 0 2px var(--accent)}` of a text field: also after a tap, and also while a button in
 * the field has the focus. Unlike an outline, a shadow's edge is not cut down to whole pixels, and it lies under what is in
 * the field: a pressed button covers it. [source] is the field's own:
 * what it says about the focus counts too, so that a preview, which cannot be focused, can show the ring.
 */
internal fun Modifier.fieldFocusRing(shape: Shape, source: InteractionSource): Modifier =
    this then FocusRingElement(shape, -BitikDimens.Home.searchFocusRing, field = true, source)

private data class FocusRingElement(val shape: Shape, val offset: Dp, val field: Boolean, val source: InteractionSource?) : ModifierNodeElement<FocusRingNode>() {
    override fun create() = FocusRingNode(this)
    override fun update(node: FocusRingNode) = node.update(this)
    override fun InspectorInfo.inspectableProperties() { name = "focusRing" }
}

private class FocusRingNode(private var look: FocusRingElement) :
    Modifier.Node(), FocusEventModifierNode, DrawModifierNode, CompositionLocalConsumerModifierNode {
    private var focused = false
    private var said = false
    private var listening: Job? = null

    // the ring of the last frame, for the next one of the same size
    private var ring: Outline? = null
    private var stroke = Stroke()
    private var ringSize = Size.Unspecified
    private var ringDensity = 0f

    fun update(next: FocusRingElement) {
        val sourceChanged = next.source !== look.source
        look = next; ring = null
        if (sourceChanged) { said = false; listen() }
        invalidateDraw()
    }

    override fun onAttach() = listen()
    override fun onDetach() { focused = false; said = false }

    private fun listen() {
        listening?.cancel()
        val source = look.source ?: return
        // undispatched, as in BitikPress: listening from this moment on, not from the next frame
        listening = coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            source.interactions.collect { i ->
                val now = when (i) { is FocusInteraction.Focus -> true; is FocusInteraction.Unfocus -> false; else -> said }
                if (now != said) { said = now; invalidateDraw() }
            }
        }
    }

    override fun onFocusEvent(focusState: FocusState) {
        val now = if (look.field) focusState.hasFocus else focusState.isFocused          // :focus-within, :focus-visible
        if (focused != now) { focused = now; invalidateDraw() }
    }

    override fun ContentDrawScope.draw() {
        if (look.field) { ring(); drawContent() } else { drawContent(); ring() }
    }

    private fun DrawScope.ring() {
        if (!focused && !said) return
        if (ring == null || ringSize != size || ringDensity != density) {
            ringSize = size; ringDensity = density
            val width = if (look.field) BitikDimens.focusRing.toPx() else outlineWidth()
            stroke = Stroke(width)
            ring = Outline.Rounded(look.shape.createOutline(size, layoutDirection, this).roundRect().ringed(if (look.field) look.offset.toPx() else outlineOffset(look.offset), width))
        }
        drawOutline(ring!!, currentValueOf(LocalBitikColors).accent, style = stroke)
    }
}

/**
 * A browser cuts the width and the offset of an outline down to whole pixels, the offset towards nothing: at density 2.625 a width of
 * 2 dp is 5, and offsets of 2, -2 and -3 dp are 5, -5 and -7 (seen in Chromium at seven densities). With a fraction the ring would
 * have two pale edges.
 */
internal fun Density.outlineWidth(): Float = floor(BitikDimens.focusRing.toPx() + HAIR).coerceAtLeast(1f)
internal fun Density.outlineOffset(offset: Dp): Float = truncate(offset.toPx() + if (offset.value < 0) -HAIR else HAIR)
private const val HAIR = .001f          // 2 dp may come out as 5.9999 pixels

/** The middle of a line of [width] pixels round this box, whose inner side is [offset] pixels outside it. */
internal fun RoundRect.ringed(offset: Float, width: Float): RoundRect = grown(offset + width / 2)

private fun Outline.roundRect(): RoundRect = when (this) {
    is Outline.Rounded -> roundRect
    else -> RoundRect(bounds)
}

/** Every side moved out by [by] (in, if negative), with corners round the same centres. A square corner stays square. */
private fun RoundRect.grown(by: Float): RoundRect {
    fun CornerRadius.grown() = if (x == 0f || y == 0f) this else CornerRadius((x + by).coerceAtLeast(0f), (y + by).coerceAtLeast(0f))
    return RoundRect(left - by, top - by, right + by, bottom + by, topLeftCornerRadius.grown(), topRightCornerRadius.grown(), bottomRightCornerRadius.grown(), bottomLeftCornerRadius.grown())
}
