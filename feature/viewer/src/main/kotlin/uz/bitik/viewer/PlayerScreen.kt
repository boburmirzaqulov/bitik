package uz.bitik.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import uz.bitik.design.BitikDimens
import uz.bitik.design.BitikMotion
import uz.bitik.design.BitikSpace
import uz.bitik.design.BitikText
import uz.bitik.design.BitikTheme
import uz.bitik.design.components.PlayerButton
import uz.bitik.design.components.PlayerButtonSize
import uz.bitik.design.components.PlayerColors
import uz.bitik.design.components.PrimaryButton
import uz.bitik.design.components.SeekBar
import uz.bitik.design.components.SeekEnds
import uz.bitik.design.components.playerScrim
import uz.bitik.design.icons.BitikIcon
import uz.bitik.design.icons.BitikIcons
import uz.bitik.design.icons.NativeIcons
import uz.bitik.i18n.Lang
import uz.bitik.rules.player.HIDE_MS
import uz.bitik.rules.player.MediaKind
import uz.bitik.rules.player.Player
import uz.bitik.rules.player.PlayerError
import uz.bitik.rules.player.PlayerState
import uz.bitik.rules.player.PlayerStatus
import uz.bitik.rules.player.TICK_MS
import uz.bitik.rules.player.clock
import uz.bitik.rules.player.lengthText

/** What is played, as far as the screen says it. [name]: the file's, or the one that a favourite was given. */
@Immutable
data class Played(val name: String, val kind: MediaKind)

/**
 * The player: what lies over the picture of a video, or all there is of a sound. It is drawn from [state] alone and tells [player] what was tapped. The picture itself is not here: whoever
 * shows this has it underneath, on black, and this is transparent there.
 *
 * Over a picture the colours are the same in both themes; a sound has a card on the desk of its theme, the one that the web page has for it.
 *
 * @param insets what the buttons keep away from. The picture and what darkens it do not
 */
@Composable
fun PlayerScreen(state: PlayerState, file: Played, lang: Lang, player: Player, onBack: () -> Unit, onOpenWith: () -> Unit, modifier: Modifier = Modifier, insets: WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)) {
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(HIDE_MS, containsIcons = true, containsText = true, containsControls = true) ?: HIDE_MS
    LaunchedEffect(state.hides, state.calls, timeout) { if (state.hides) { delay(timeout); player.rest() } }
    // Out of sight nothing is composed: this goes on with the state of before, so the player is asked. And there are no frames there, so it does not even wake up
    LaunchedEffect(state.moves) { while (state.moves) { delay(TICK_MS); withFrameNanos {}; if (player.state.moves) player.tick() } }
    // a file is mostly there at once, and a word that flashes by says nothing
    var isSlow by remember { mutableStateOf(false) }
    LaunchedEffect(state.status == PlayerStatus.PREPARING) { isSlow = false; if (state.status == PlayerStatus.PREPARING) { delay(SLOW_MS); isSlow = true } }
    if (state.hasPicture) BitikTheme(dark = true) { OverPicture(state, file, lang, player, isSlow, onBack, onOpenWith, modifier, insets) }
    else SoundScreen(state, file, lang, player, isSlow, onBack, onOpenWith, modifier, insets)
}

/** As the page waits with its "Oçilmoqda…". */
private const val SLOW_MS = 400L

// ---------------------------------------------------------------- a video

@Composable
private fun OverPicture(state: PlayerState, file: Played, lang: Lang, player: Player, isSlow: Boolean, onBack: () -> Unit, onOpenWith: () -> Unit, modifier: Modifier, insets: WindowInsets) {
    val look = PlayerColors.OverPicture
    val preview = LocalInspectionMode.current
    val opacity = remember { Animatable(if (state.hasControls || !preview) 1f else 0f) }
    LaunchedEffect(state.hasControls) { opacity.animateTo(if (state.hasControls) 1f else 0f, tween(if (state.hasControls) BitikMotion.pageCounterInMs else BitikMotion.pageCounterOutMs, easing = BitikMotion.ease)) }
    BoxWithConstraints(modifier.fillMaxSize().then(if (state.error != null) Modifier.background(BitikTheme.colors.photoBackground) else Modifier)) {
        // Half of a screen that lies on its side: between the bars there is no room for the buttons, so they are in the upper one, which has enough at every size of the text
        val isLow = maxHeight < LOW_PICTURE
        // under the buttons: a tap beside them. What it does is only said while there is nothing else to be found here
        val show = lang.say("Tugmalarni körsatiş")
        Box(
            Modifier.fillMaxSize().pointerInput(player) { detectTapGestures { player.tapped() } }
                .then(if (state.hasControls) Modifier else Modifier.semantics { contentDescription = show; role = Role.Button; onClick { player.tapped(); true } }),
        )
        // gone as soon as they are to go, for a finger, a key and a screen reader; only the eye sees them a little longer
        if (state.hasControls || opacity.value > 0f) Bars(
            Modifier.graphicsLayer { alpha = opacity.value }.then(if (state.hasControls) Modifier else Modifier.clearAndSetSemantics {}),
            top = {
                Row(
                    Modifier.fillMaxWidth().playerScrim(look.scrim, isTop = true).windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(BitikDimens.Viewer.photoBarPaddingH, BitikDimens.Viewer.barPaddingV, BitikDimens.gutter, BitikDimens.Viewer.barPaddingV),
                    Arrangement.spacedBy(BitikSpace.gap8), Alignment.CenterVertically,
                ) {
                    PlayerButton(BitikIcons.Back, lang.say("Orqaga"), onBack, PlayerButtonSize.Bar, look, enabled = state.hasControls, isFaint = false)
                    BitikText(file.name, BitikTheme.type.viewerTitle, Modifier.weight(1f).semantics { heading() }, look.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (isLow && state.error == null) Buttons(state, lang, player, look, isSmall = true)
                }
            },
            middle = {
                val sides = Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal)).padding(horizontal = BitikDimens.gutter)
                when {
                    state.error != null -> ErrorCard(state.error!!, file, lang, onOpenWith, withName = false, sides.verticalScroll(rememberScrollState()))
                    state.status != PlayerStatus.PREPARING -> if (!isLow) Buttons(state, lang, player, look)          // in the middle of the picture, also beside a cutout: they are nowhere near it
                    isSlow -> Opening(lang, look, sides.background(look.button, BitikTheme.shapes.pageCounter).padding(horizontal = 16.dp, vertical = 10.dp))
                }
            },
            bottom = {
                if (state.error == null) Way(
                    state, lang, player, look, isSlow = false,
                    Modifier.fillMaxWidth().playerScrim(look.scrim, isTop = false).windowInsetsPadding(insets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = BitikDimens.gutter - SeekEnds).padding(bottom = BitikSpace.gap8),
                )
            },
        )
    }
}

/** The bars at the edges and the buttons in the middle of the picture, or as near to it as the bars let them in a low window. What is higher than the room between them scrolls by itself. */
@Composable
private fun Bars(modifier: Modifier, top: @Composable () -> Unit, middle: @Composable () -> Unit, bottom: @Composable () -> Unit) = Layout(
    { Box { top() }; Box { middle() }; Box { bottom() } }, modifier.fillMaxSize(),
) { (top, middle, bottom), constraints ->
    val wide = constraints.copy(minHeight = 0)
    val above = top.measure(wide)
    val below = bottom.measure(wide)
    val room = (constraints.maxHeight - above.height - below.height).coerceAtLeast(0)
    val between = middle.measure(Constraints(maxWidth = constraints.maxWidth, maxHeight = room))
    layout(constraints.maxWidth, constraints.maxHeight) {
        above.place(0, 0)
        val last = constraints.maxHeight - below.height - between.height
        between.place((constraints.maxWidth - between.width) / 2, ((constraints.maxHeight - between.height) / 2).coerceIn(above.height, maxOf(above.height, last)))
        below.place(0, constraints.maxHeight - below.height)          // last: Tab goes in the order in which they are placed
    }
}

// ---------------------------------------------------------------- a sound

@Composable
private fun SoundScreen(state: PlayerState, file: Played, lang: Lang, player: Player, isSlow: Boolean, onBack: () -> Unit, onOpenWith: () -> Unit, modifier: Modifier, insets: WindowInsets) {
    val colors = BitikTheme.colors
    val look = remember(colors) { PlayerColors.of(colors) }
    Column(modifier.fillMaxSize().background(colors.desk).windowInsetsPadding(insets)) {
        Box(Modifier.padding(BitikDimens.Viewer.photoBarPaddingH, BitikDimens.Viewer.barPaddingV)) { PlayerButton(BitikIcons.Back, lang.say("Orqaga"), onBack, PlayerButtonSize.Bar, look) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val isLow = maxHeight < LOW
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(BitikDimens.gutter, 0.dp, BitikDimens.gutter, BitikDimens.gutter), Arrangement.Center, Alignment.CenterHorizontally) {
                if (state.error != null) ErrorCard(state.error!!, file, lang, onOpenWith, withName = true)
                else Card(if (isLow) BitikSpace.gap8 else CardGap) {
                    // a low window has no room for what only decorates
                    if (!isLow) Box(Modifier.size(BitikDimens.Viewer.audioDisc).background(colors.accentSoft, BitikTheme.shapes.round), Alignment.Center) { BitikIcon(BitikIcons.Music, tint = colors.accent, size = BitikDimens.Icon.audio) }
                    Name(file.name)
                    Way(state, lang, player, look, isSlow, Modifier.fillMaxWidth())
                    Buttons(state, lang, player, look)
                }
            }
        }
    }
}

/** `.audio-card`: what the page shows a sound in. */
@Composable
private fun Card(gap: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = BitikTheme.colors
    Column(
        modifier.widthIn(max = BitikDimens.Viewer.cardMaxWidth).fillMaxWidth().background(colors.chrome, BitikTheme.shapes.card).border(BitikTheme.hairline, colors.line, BitikTheme.shapes.card).padding(BitikDimens.Viewer.cardPaddingH, if (gap == CardGap) BitikDimens.Viewer.audioCardPaddingV else BitikDimens.gutter),
        Arrangement.spacedBy(gap), Alignment.CenterHorizontally,
    ) { content() }
}
/** `.audio-card` gap */
private val CardGap = 18.dp
/** Below this the bars leave less than the button needs, at the largest text. */
private val LOW_PICTURE = 260.dp
/** Below this the card with its picture does not fit at the normal size of the text: a phone held sideways, half of a screen. */
private val LOW = 440.dp

/** As wide as the card: a line that is centred in a box of its own width is put up to a pixel out of it. */
private val Centred = Modifier.fillMaxWidth()

@Composable
private fun Name(name: String) = BitikText(name, BitikTheme.type.bodyBold.copy(textAlign = TextAlign.Center), Centred.semantics { heading() })

// ---------------------------------------------------------------- both

/** Ten seconds back, play or pause, ten seconds on. */
@Composable
private fun Buttons(state: PlayerState, lang: Lang, player: Player, look: PlayerColors, isSmall: Boolean = false) {
    val isReady = state.status != PlayerStatus.PREPARING
    val skip = if (isSmall) PlayerButtonSize.Bar else PlayerButtonSize.Skip
    val isOn = state.status == PlayerStatus.PLAYING
    Row(horizontalArrangement = Arrangement.spacedBy(if (isSmall) BitikSpace.gap8 else ButtonGap), verticalAlignment = Alignment.CenterVertically) {
        PlayerButton(NativeIcons.TenBack, lang.say("10 soniya orqaga"), player::back, skip, look, enabled = state.hasControls && state.canSeek, isFaint = !state.canSeek)
        PlayerButton(if (isOn) NativeIcons.Pause else BitikIcons.Play, if (isOn) lang.say("Pauza") else lang.say("Ijro etiş"), player::toggle, if (isSmall) PlayerButtonSize.Bar else PlayerButtonSize.Play, look, enabled = state.hasControls && isReady, isFaint = !isReady)
        PlayerButton(NativeIcons.TenAhead, lang.say("10 soniya oldinga"), player::ahead, skip, look, enabled = state.hasControls && state.canSeek, isFaint = !state.canSeek)
    }
}
private val ButtonGap = 24.dp

/** The slider and under it the two times: in a row beside it they would leave nothing of it at large text ("1:02:03" twice). */
@Composable
private fun Way(state: PlayerState, lang: Lang, player: Player, look: PlayerColors, isSlow: Boolean, modifier: Modifier) = Column(modifier) {
    fun part(ms: Long) = if (state.length > 0) ms.toFloat() / state.length else 0f
    fun said(ms: Long) = if (state.length > 0) lang.say("{t}, jami {n}", "t" to clock(ms), "n" to clock(state.length)) else clock(ms)
    // A screen reader that is on the slider says where it is whenever that changes. So it hears of it after every step and touch, and otherwise twice a minute; the times under it are always true
    val heard = remember(state.calls, state.length, state.status, state.isDragged, state.position / HEARD_MS) { state.position }
    if (state.isBusy) BitikText(
        lang.say("Hozir ijro etib bölmaydi: ovoz band. Qönğiroq tugagaç, qayta bosing."), BitikTheme.type.dialogText.copy(textAlign = TextAlign.Center),
        Modifier.fillMaxWidth().padding(horizontal = SeekEnds, vertical = BitikSpace.gap8).semantics { liveRegion = LiveRegionMode.Polite }, look.ink,
    )
    SeekBar(
        part(state.position), state.buffered?.let(::part), lang.say("Ijro joyi"), said(heard), part(heard), { player.drag((it.toDouble() * state.length).roundToLong()) }, player::drop, look,
        enabled = state.canSeek && state.hasControls, isFaint = !state.canSeek, isHeld = state.isDragged,
    )
    if (isSlow) Opening(lang, look, Modifier.padding(horizontal = SeekEnds))
    else Row(Modifier.fillMaxWidth().padding(horizontal = SeekEnds).clearAndSetSemantics { text = AnnotatedString(said(state.position)) }, Arrangement.SpaceBetween) {
        BitikText(clock(state.position), BitikTheme.type.fineNumeric, color = look.ink, maxLines = 1, softWrap = false)
        BitikText(lengthText(state.length), BitikTheme.type.fineNumeric, color = look.ink, maxLines = 1, softWrap = false)
    }
}
private const val HEARD_MS = 30_000L

@Composable
private fun Opening(lang: Lang, look: PlayerColors, modifier: Modifier) = BitikText(lang.say("Oçilmoqda…"), BitikTheme.type.fineNumeric, modifier.semantics { liveRegion = LiveRegionMode.Polite }, look.ink)

/** Why nothing is played, and what is left to do. [withName]: over a picture the bar has it. It does not scroll by itself: what it lies in does. */
@Composable
private fun ErrorCard(error: PlayerError, file: Played, lang: Lang, onOpenWith: () -> Unit, withName: Boolean, modifier: Modifier = Modifier) = Card(CardGap, modifier) {
    if (withName) Name(file.name)
    BitikText(error.text(file.kind, lang), BitikTheme.type.dialogText.copy(textAlign = TextAlign.Center), Centred.semantics { liveRegion = LiveRegionMode.Polite })
    PrimaryButton(lang.say("Boşqa ilovada oçiş"), onOpenWith, icon = BitikIcons.Ext)
}
