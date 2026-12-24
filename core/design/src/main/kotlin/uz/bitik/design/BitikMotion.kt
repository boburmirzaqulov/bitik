package uz.bitik.design

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.Immutable

/**
 * Durations (milliseconds) and curves of the CSS transitions.
 *
 * With "remove animations" in the phone's settings the CSS (`prefers-reduced-motion`) drops the transitions and the press
 * scale, and only slows the spinner down. Compose ends its animations at once by itself then; the spinner must not stop:
 * that is what [spinnerReducedMs] is for.
 */
@Immutable
object BitikMotion {
    /** CSS `ease`, which is also the curve of a transition that names none. */
    val ease: Easing = CubicBezierEasing(.25f, .1f, .25f, 1f)
    /** `.vsheet`: the menu slides in fast and settles slowly. */
    val sheetEasing: Easing = CubicBezierEasing(.2f, 0f, 0f, 1f)
    /** `.spin` */
    val spinnerEasing: Easing = LinearEasing

    /** `.s-tog`, `.vs-sw`, `.rdpill button`: a switch or a segment changes; with [ease]. */
    const val toggleMs = 150
    /** `.vsheet`; with [sheetEasing]. */
    const val sheetMs = 220
    /** `.vsheet-back`; with [ease]. */
    const val scrimMs = 200
    /** `.pgpill.show`; with [ease]. */
    const val pageCounterInMs = 150
    /** `.pgpill`; with [ease]. */
    const val pageCounterOutMs = 350
    /** `.zhud.show`; with [ease]. */
    const val zoomHudInMs = 80
    /** `.zhud`; with [ease]. */
    const val zoomHudOutMs = 300
    /** `.spin`: one turn; with [spinnerEasing]. */
    const val spinnerMs = 800
    /** One turn of the spinner when animations are switched off. */
    const val spinnerReducedMs = 3000

    /** `.btn:active` */
    const val pressedButtonScale = .99f
    /** `.cov:active .cov-pg` */
    const val pressedCoverScale = .97f
    /** `.h-fab>button:active` */
    const val pressedFabScale = .97f
}

/** Opacities that the CSS sets on whole elements. */
@Immutable
object BitikOpacity {
    /** `.findbar .icon-btn:disabled`, `.rdpill button:disabled` */
    const val disabled = .35f
    /** `.cov.missing .cov-pg`: the file is gone */
    const val missingCover = .5f
    /** `.pgpill.show` */
    const val pageCounter = .94f
    /** `.pdfhl i`, with `BlendMode.Multiply` */
    const val pdfMatch = .42f
    /** `.pdfhl i.cur`, with `BlendMode.Multiply` */
    const val pdfCurrent = .6f
    /** `#viewer.night .pdfhl i`: laid over the page, not multiplied */
    const val pdfMatchNight = .4f
    /** `#viewer.night .pdfhl i.cur`: laid over the page, not multiplied */
    const val pdfCurrentNight = .55f
}
