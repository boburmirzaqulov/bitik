package uz.bitik.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import uz.bitik.design.BitikColors
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikOpacity
import uz.bitik.design.BitikPress
import uz.bitik.design.BitikShapes
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikSvg

// The parts of the player. No web page has them; they are of one family with the photo viewer (ViewerPhotoBar): black ground, round dark buttons, white icons.

/**
 * What the player's things are drawn with. Over a picture they are the same in both themes and light on something dark of their own, for the picture may be white. Measured over white,
 * where they are at their worst: words on [scrim] 8.4 : 1, an icon on [button] 8.7 : 1, the played part of the slider against the rest of it 3.4 : 1, the ring of the keyboard on either 3.5 : 1
 * (`PlayerColorsTest`).
 */
@Immutable
data class PlayerColors(
    /** Words, and what has been played. */
    val ink: Color,
    /** Behind Back and the two buttons of ten seconds, and their icons. */
    val button: Color, val onButton: Color,
    /** Behind "play", which is what the screen is there for. */
    val main: Color, val onMain: Color,
    val played: Color,
    /** Read ahead by the engine, and all the rest of the slider. */
    val buffered: Color, val track: Color,
    /** Behind the bars; transparent on a surface that is calm by itself. */
    val scrim: Color,
) {
    companion object {
        private val White = Color(0xFFFFFFFF)
        /** The photo's button (B8), a little less transparent: the ring of the keyboard lies on it. */
        private val Dark = Color(0xCC1E1E1E)

        val OverPicture = PlayerColors(ink = White, button = Dark, onButton = White, main = Dark, onMain = White, played = White, buffered = Color(0x8CFFFFFF), track = Color(0x59FFFFFF), scrim = Color(0xB3000000))

        /** For a sound, in the colours of the theme. */
        fun of(colors: BitikColors) = PlayerColors(
            ink = colors.ink, button = colors.chrome2, onButton = colors.ink, main = colors.accent, onMain = colors.onAccent,
            played = colors.accent, buffered = colors.muted.copy(alpha = .55f), track = colors.line, scrim = Color.Transparent,
        )
    }
}

enum class PlayerButtonSize(internal val size: Dp, internal val icon: Dp) {
    /** Back: as over a photo. */
    Bar(BitikDimens.roundButton, BitikDimens.Icon.standard),
    /** Ten seconds. */
    Skip(56.dp, 32.dp),
    Play(72.dp, 36.dp),
}

/** A round button with only an icon. The ring of the keyboard is inside it, on its own colour: beside it there may be a picture of any. [label]: what it does, for a screen reader. [isFaint]: it looks as if it could not be pressed; one that only fades away with the others does not. */
@Composable
fun PlayerButton(icon: BitikSvg, label: String, onClick: () -> Unit, size: PlayerButtonSize, look: PlayerColors, modifier: Modifier = Modifier, enabled: Boolean = true, isFaint: Boolean = !enabled) {
    val main = size == PlayerButtonSize.Play
    Box(
        modifier
            .size(size.size)
            .then(if (isFaint) Modifier.alpha(BitikOpacity.disabled) else Modifier)
            .background(if (main) look.main else look.button, BitikShapes.round)
            .focusRing(BitikShapes.round, if (main && look.main != look.button) BitikDimens.focusRingOffset else RingInside)
            .semantics { contentDescription = label }
            .clickable(interactionSource = null, indication = BitikPress.none, enabled = enabled, role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) { BitikIcon(icon, tint = if (main) look.onMain else look.onButton, size = size.icon) }
}

private val RingInside = (-5).dp

/**
 * Where a file is, and the way to another place in it, all as parts of its length (0..1). A tap goes there, a finger that moves sideways takes it along; one that moves up or down is
 * for what this lies in.
 *
 * @param at where the knob is
 * @param buffered how far has been read ahead; null: nobody knows, and nothing is drawn
 * @param label what it is, [said] where it is, both for a screen reader: "Ijro joyi", "1:05, jami 3:20". It says [said] again whenever that changes, and [saidAt] with it: not every second, please
 * @param onDrag while it is held; [onDrop] when it is let go, also after a tap and after the screen reader's own step
 */
@Composable
fun SeekBar(
    at: Float, buffered: Float?, label: String, said: String, saidAt: Float, onDrag: (Float) -> Unit, onDrop: () -> Unit, look: PlayerColors, modifier: Modifier = Modifier, enabled: Boolean = true, isFaint: Boolean = !enabled, isHeld: Boolean = false,
) {
    val real by rememberUpdatedState(at)
    val drag by rememberUpdatedState(onDrag)
    val drop by rememberUpdatedState(onDrop)
    Spacer(
        modifier
            .fillMaxWidth().height(SeekHeight)
            .then(if (enabled) Modifier.systemGestureExclusion() else Modifier)          // at 0:00 the knob is where Android's Back begins
            .then(if (isFaint) Modifier.alpha(BitikOpacity.disabled) else Modifier)
            .focusRing(BitikShapes.iconButton, -BitikDimens.focusRingOffset)
            .semantics(mergeDescendants = true) {
                contentDescription = label; stateDescription = said
                progressBarRangeInfo = ProgressBarRangeInfo(saidAt.coerceIn(0f, 1f), 0f..1f)
                if (enabled) setProgress { to ->
                    // A screen reader's step comes as a place: Compose adds a twentieth to what was said last. That may be long ago, so the step is made from where it is now
                    val from = saidAt.coerceIn(0f, 1f)
                    onDrag((if (abs(abs(to - from) - STEP) < .0001f) real + to - from else to).coerceIn(0f, 1f)); onDrop(); true
                } else disabled()
            }
            .focusable(enabled)
            .then(if (enabled) Modifier.pointerInput(Unit) { seeks({ drag(it) }, { drop() }) } else Modifier)
            .drawBehind {
                val knob = (if (isHeld) KnobHeld else Knob).toPx() / 2
                val from = SeekEnds.toPx(); val wide = (size.width - 2 * from).coerceAtLeast(0f)
                val thick = Track.toPx(); val round = CornerRadius(thick / 2)
                fun line(to: Float, color: Color) = drawRoundRect(color, Offset(from, (size.height - thick) / 2), Size(wide * to.coerceIn(0f, 1f), thick), round)
                line(1f, look.track)
                if (buffered != null) line(buffered, look.buffered)
                line(at, look.played)
                drawCircle(look.played, knob, Offset(from + wide * at.coerceIn(0f, 1f), size.height / 2))
            },
    )
}

private suspend fun PointerInputScope.seeks(drag: (Float) -> Unit, drop: () -> Unit) = awaitEachGesture {
    fun part(x: Float): Float { val from = SeekEnds.toPx(); val wide = size.width - 2 * from; return if (wide > 0) ((x - from) / wide).coerceIn(0f, 1f) else 0f }
    val down = awaitFirstDown()
    val moved = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
    if (moved != null) {
        drag(part(moved.position.x))
        try { horizontalDrag(moved.id) { it.consume(); drag(part(it.position.x)) } } finally { drop() }          // also when the finger is taken away: nothing may stay held
    } else {
        // no way sideways: a tap if the finger is up where it came down, and nobody else has taken it
        val up = currentEvent.changes.firstOrNull { it.id == down.id }
        if (up != null && !up.pressed && !up.isConsumed && (up.position - down.position).getDistance() < viewConfiguration.touchSlop) { up.consume(); drag(part(up.position.x)); drop() }
    }
}

/** `AccessibilitySliderStepsCount` of Compose: of a slider without steps of its own. */
private const val STEP = 1f / 20

private val SeekHeight = 48.dp
private val Track = 4.dp
private val Knob = 16.dp
private val KnobHeld = 22.dp
/** So far from its ends the slider begins: half of the held knob. */
val SeekEnds = KnobHeld / 2

/** [PlayerColors.scrim] behind a bar at the top or the bottom of a picture. All of the bar lies on the full colour, and only beyond it that fades: words are never on the fading part. */
fun Modifier.playerScrim(color: Color, isTop: Boolean): Modifier = if (color.alpha == 0f) this else drawBehind {
    val fade = ScrimFade.toPx()
    drawRect(color)
    val top = if (isTop) size.height else -fade
    val ends = if (isTop) listOf(color, Color.Transparent) else listOf(Color.Transparent, color)
    drawRect(Brush.verticalGradient(ends, startY = top, endY = top + fade), Offset(0f, top), Size(size.width, fade))
}
private val ScrimFade = 24.dp
