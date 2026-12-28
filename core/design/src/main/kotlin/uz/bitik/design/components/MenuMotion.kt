package uz.bitik.design.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import uz.bitik.design.BitikMotion

/**
 * Where the menu's sheet is, apart from how it is drawn. Two things move it, and each has one owner: [slide], which follows
 * the caller's `open` and nothing else, and the hand on the handle ([grab], [pull], [letGo]). The hand can therefore never
 * stop or turn round a sheet that is closing: it would stay on the screen as a window in which nothing answers.
 *
 * @param openAtOnce it is open already and does not slide in: for a preview, which has only the first frame
 */
@Stable
internal class MenuMotion(openAtOnce: Boolean = false) {
    /** 1 is out of sight. Written by [slide] only. */
    private val away = Animatable(if (openAtOnce) 0f else 1f)
    private val dimmed = Animatable(if (openAtOnce) 1f else 0f)

    /** The way of the hand in pixels, also above the place where it went down: there the sheet stays, but the way counts. */
    private var way = 0f
    private var pulled by mutableFloatStateOf(0f)
    private var goingBack: Job? = null

    /** False once the sheet has slid out: then its window has to go. */
    val there: Boolean by derivedStateOf { away.value < 1f }

    /** How dark the scrim is, of its full darkness. */
    val dim: Float get() = dimmed.value

    /** How many pixels a sheet of this [height] is below its open place. From a pulled place it goes on from there. */
    fun shift(height: Float): Float {
        val from = pulled.coerceAtMost(height)
        return from + (height - from) * away.value
    }

    /** Slides in or out from wherever it is. Closing ends after [CLOSED_AFTER_MS] whatever happens to the frames, as on the web. */
    suspend fun slide(open: Boolean) {
        if (!open) {
            withTimeoutOrNull(CLOSED_AFTER_MS) { move(open = false) }
            away.snapTo(1f)
            dimmed.snapTo(0f)
            way = 0f; pulled = 0f
        } else coroutineScope {
            launch { goBack() }          // opened again while a pulled sheet was closing
            move(open = true)
        }
    }

    private suspend fun move(open: Boolean) = coroutineScope {
        launch { dimmed.animateTo(if (open) 1f else 0f, tween(BitikMotion.scrimMs, easing = BitikMotion.ease)) }
        away.animateTo(if (open) 0f else 1f, Slide)
    }

    fun grab() {
        goingBack?.cancel()
        way = 0f; pulled = 0f
    }

    fun pull(px: Float) {
        way += px
        pulled = way.coerceAtLeast(0f)
    }

    /** The hand is gone, or was taken away because the menu is closing (not [open]): then the closing goes on undisturbed. */
    suspend fun letGo(open: Boolean, farEnough: Float, askToClose: () -> Unit) {
        if (!open) return
        if (way > farEnough) askToClose() else goBack()
    }

    private suspend fun goBack() {
        if (pulled == 0f) return
        coroutineScope {
            goingBack?.cancel()
            goingBack = launch { animate(pulled, 0f, animationSpec = Slide) { px, _ -> pulled = px } }
        }
    }

    companion object {
        /** `if (dy > 60) closeMenu()`: a shorter pull lets the sheet go back up. */
        val FAR_ENOUGH: Dp = 60.dp

        /** `setTimeout(() => m.remove(), 400)` in the web's `closeMenu`. */
        const val CLOSED_AFTER_MS = 400L

        private val Slide: TweenSpec<Float> = tween(BitikMotion.sheetMs, easing = BitikMotion.sheetEasing)
    }
}
