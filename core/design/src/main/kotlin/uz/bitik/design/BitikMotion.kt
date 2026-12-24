package uz.bitik.design

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.Immutable

/**
 * Durations (milliseconds) and curves of the CSS transitions, and the scales of pressed elements ([BitikPress]).
 *
 * "Reduced" is what happens with "remove animations" in the phone's settings (`prefers-reduced-motion`). Compose then ends
 * its animations at once by itself, which is the same to the eye as the CSS's "none" and "10 ms". Two things it does not do:
 * the spinner has to go on turning (slowly), and press scales are not animations.
 */
@Immutable
object BitikMotion {
    /** CSS `ease`, which is also the curve of a transition that names none. */
    val ease: Easing = CubicBezierEasing(.25f, .1f, .25f, 1f)
    /** `.vsheet`: the menu slides in fast and settles slowly. */
    val sheetEasing: Easing = CubicBezierEasing(.2f, 0f, 0f, 1f)
    /** `.spin` */
    val spinnerEasing: Easing = LinearEasing

    /** `.s-tog`, `.vs-sw`, `.rdpill button`: a switch or a segment changes; with [ease]. Reduced: none. */
    const val toggleMs = 150
    /** `.vsheet`; with [sheetEasing]. Reduced: none. */
    const val sheetMs = 220
    /** `.vsheet-back`; with [ease]. Reduced: none. */
    const val scrimMs = 200
    /** `.pgpill.show`; with [ease]. Reduced: [reducedFadeMs]. */
    const val pageCounterInMs = 150
    /** `.pgpill`; with [ease]. Reduced: [reducedFadeMs]. */
    const val pageCounterOutMs = 350
    /** `.zhud.show`; with [ease]. Reduced: [reducedFadeMs]. */
    const val zoomHudInMs = 80
    /** `.zhud`; with [ease]. Reduced: [reducedFadeMs]. */
    const val zoomHudOutMs = 300
    /** `@media (prefers-reduced-motion:reduce) .pgpill, .zhud` */
    const val reducedFadeMs = 10
    /** `.spin`: one turn; with [spinnerEasing]. Reduced: [spinnerReducedMs]. */
    const val spinnerMs = 800
    /** `@media (prefers-reduced-motion:reduce) .spin` */
    const val spinnerReducedMs = 3000

    /** `.btn:active`. Reduced: the same. */
    const val pressedButtonScale = .99f
    /** `.cov:active .cov-pg`. Reduced: none. */
    const val pressedCoverScale = .97f
    /** `.h-fab>button:active`. Reduced: none. */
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
