package uz.bitik.design

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * What an element looks like while it is pressed: the CSS's `:active` rules. Nothing happens on hover and focus (the focus
 * ring is a separate thing), and changes are immediate, without a transition, as in the CSS.
 *
 * [BitikTheme] sets [none] as the default, because about half of the web app's buttons show nothing when pressed (`.pill`,
 * the segments, the tabs, breadcrumbs, the page counter, the buttons in fields that are not `.icon-btn`), and a wrong
 * effect is worse than a missing one. The others say it: `Modifier.clickable(null, BitikPress.fill(shape)) { }`.
 */
@Immutable
object BitikPress {
    /** No `:active` rule. */
    val none: IndicationNodeFactory = Press(shape = null, scale = 1f, dropWhenReduced = false)

    /**
     * `background: var(--chrome-2)`: `.icon-btn`, `.sh-all`, `.rmain`, `.s-row`, `.s-sw`, `.act-sheet .acts button`,
     * `.arc-list li`, `.rdpill button`, `.vs-row`. It covers the element's own background, which must come before
     * `clickable` in the chain, and lies under its content. [shape] is the element's (rows of a card are clipped by the card).
     */
    fun fill(shape: Shape = RectangleShape): IndicationNodeFactory = Press(shape, scale = 1f, dropWhenReduced = false)

    /** `.btn:active`. The scales take along what comes after `clickable` in the chain: put it before background and border. */
    val button: IndicationNodeFactory = Press(shape = null, BitikMotion.pressedButtonScale, dropWhenReduced = false)

    /** `.h-fab>button:active` */
    val fab: IndicationNodeFactory = Press(shape = null, BitikMotion.pressedFabScale, dropWhenReduced = true)

    /**
     * `.cov:active .cov-pg`: the whole cover is pressed but only its page shrinks, not the name. So `clickable` gets
     * [none] and an interaction source, and the page `Modifier.indication(source, BitikPress.cover)`.
     */
    val cover: IndicationNodeFactory = Press(shape = null, BitikMotion.pressedCoverScale, dropWhenReduced = true)
}

private data class Press(val shape: Shape?, val scale: Float, val dropWhenReduced: Boolean) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(this, interactionSource)
}

private class PressNode(private val look: Press, private val source: InteractionSource) :
    Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private var pressed = false

    override fun onAttach() {
        if (look == BitikPress.none) return
        // undispatched: listening from this moment on, not from the next frame, so no press is missed in between
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            // several fingers: pressed until the last one is gone
            val presses = mutableSetOf<PressInteraction.Press>()
            source.interactions.collect { i ->
                when (i) {
                    is PressInteraction.Press -> presses += i
                    is PressInteraction.Release -> presses -= i.press
                    is PressInteraction.Cancel -> presses -= i.press
                }
                if (pressed != presses.isNotEmpty()) { pressed = presses.isNotEmpty(); invalidateDraw() }
            }
        }
    }

    override fun onDetach() { pressed = false }

    override fun ContentDrawScope.draw() {
        if (!pressed) return drawContent()
        look.shape?.let { drawOutline(it.createOutline(size, layoutDirection, this), currentValueOf(LocalBitikColors).chrome2) }
        val reduced = coroutineScope.coroutineContext[MotionDurationScale]?.scaleFactor == 0f
        if (look.scale == 1f || look.dropWhenReduced && reduced) drawContent()
        else scale(look.scale) { this@draw.drawContent() }
    }
}
