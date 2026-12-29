package uz.bitik.gallery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.BitikTheme
import uz.bitik.i18n.Lang
import uz.bitik.rules.player.Engine
import uz.bitik.rules.player.MediaKind
import uz.bitik.rules.player.Player
import uz.bitik.rules.player.PlayerError
import uz.bitik.rules.player.PlayerState
import uz.bitik.rules.player.PlayerStatus
import uz.bitik.viewer.Played
import uz.bitik.viewer.PlayerScreen

// The player as a whole. The web never had one, so tests/parity has nothing to compare it with: these pictures are what holds its look. What it does is in `behaviour/PlayerBehaviour.kt`,
// its layout at every size of the text and in every language in `largetext` (CheckPlayer).

private const val PHONE_WINDOW = "spec:width=360dp,height=740dp,dpi=420"
private const val ON_ITS_SIDE = "spec:width=800dp,height=360dp,dpi=320"
private const val SMALL = "spec:width=320dp,height=568dp,dpi=320"
private const val TABLET = "spec:width=800dp,height=1200dp,dpi=160"

/** Hears nothing and says nothing: a picture is made of a state alone. */
internal object NoEngine : Engine, Player.Phone {
    override fun play() {}
    override fun pause() {}
    override fun seek(to: Long, exact: Boolean) {}
    override fun quiet(on: Boolean) {}
    override val position = 0L
    override fun show(state: PlayerState) {}
    override fun takeSound() = true
    override fun leaveSound() {}
}

internal fun video(status: PlayerStatus = PlayerStatus.PLAYING, position: Long = 754_000, length: Long = 3_723_000, buffered: Long? = null, error: PlayerError? = null) =
    PlayerState(status, position, length, buffered, canSeek = length > 0 && status != PlayerStatus.PREPARING, error = error)
internal fun sound(status: PlayerStatus = PlayerStatus.PLAYING, error: PlayerError? = null) = video(status, 65_000, 200_000, error = error).copy(hasPicture = false)

private val VIDEO = Played("Toşkent — bahor sayri 2026 (töliq nusxa).mp4", MediaKind.VIDEO)
private val SOUND = Played("Majlis yozuvi 2026-12-28.m4a", MediaKind.SOUND)

@PreviewTest @Preview(device = PHONE_WINDOW) @Composable fun PlayerOverLight() = Over(LIGHT, video())
@PreviewTest @Preview(device = PHONE_WINDOW) @Composable fun PlayerOverDark() = Over(DARK, video(PlayerStatus.PAUSED, buffered = 2_000_000))
/** With a cutout on the left, as wide as they are. */
@PreviewTest @Preview(device = ON_ITS_SIDE) @Composable fun PlayerOnItsSide() = Over(LIGHT, video(), insets = WindowInsets(left = 36.dp))
@PreviewTest @Preview(device = TABLET) @Composable fun PlayerOnATablet() = Over(LIGHT, video().copy(isDragged = true))
/** Half of a screen on its side; and Play during a call. */
@PreviewTest @Preview(device = "spec:width=640dp,height=180dp,dpi=320") @Composable fun PlayerInALowWindow() = Over(LIGHT, video())
@PreviewTest @Preview(device = PHONE_WINDOW) @Composable fun PlayerDuringACall() = Over(LIGHT, video(PlayerStatus.PAUSED).copy(isBusy = true))
/** The least room for the largest text; and the smallest text. */
@PreviewTest @Preview(device = SMALL) @Composable fun PlayerLargestText() = Over(LIGHT, video(), text = 2f)
@PreviewTest @Preview(device = SMALL) @Composable fun PlayerSmallestText() = Over(DARK, video(length = 0), text = .8f)
@PreviewTest @Preview(device = PHONE_WINDOW) @Composable fun PlayerHidden() = Over(LIGHT, video().copy(hasControls = false))
@PreviewTest @Preview(device = PHONE_WINDOW) @Composable fun PlayerVideoError() = Over(LIGHT, video(PlayerStatus.FAILED, error = PlayerError.UNPLAYABLE))
@PreviewTest @Preview(device = SMALL) @Composable fun PlayerVideoErrorLargestText() = Over(LIGHT, video(PlayerStatus.FAILED, error = PlayerError.UNREADABLE), text = 2f)

@PreviewTest @Preview(device = PHONE_WINDOW) @Composable fun PlayerSoundLight() = Over(LIGHT, sound(), SOUND)
@PreviewTest @Preview(device = PHONE_WINDOW) @Composable fun PlayerSoundDark() = Over(LIGHT, sound(PlayerStatus.PAUSED), SOUND, dark = true)
@PreviewTest @Preview(device = ON_ITS_SIDE) @Composable fun PlayerSoundOnItsSide() = Over(LIGHT, sound(), SOUND)
@PreviewTest @Preview(device = SMALL) @Composable fun PlayerSoundLargestText() = Over(LIGHT, sound(), SOUND, text = 2f)
@PreviewTest @Preview(device = TABLET) @Composable fun PlayerSoundOnATablet() = Over(LIGHT, sound(), SOUND)
@PreviewTest @Preview(device = PHONE_WINDOW) @Composable fun PlayerSoundError() = Over(LIGHT, sound(PlayerStatus.FAILED, PlayerError.DAMAGED), SOUND)

/** Something bright with white in it, where white words are at their worst, and something dark. Drawn: nobody's video. */
private val LIGHT = listOf(Color(0xFFFFFFFF), Color(0xFFFFF3C4), Color(0xFFBFE3F5), Color(0xFFFFFFFF), Color(0xFFD9F0C8))
private val DARK = listOf(Color(0xFF10151C), Color(0xFF1D2A38), Color(0xFF05070A), Color(0xFF2B1E2F), Color(0xFF000000))

@Composable
private fun Over(picture: List<Color>, state: PlayerState, file: Played = VIDEO, text: Float = 1f, dark: Boolean = false, insets: WindowInsets = WindowInsets(0)) {
    val phone = LocalConfiguration.current
    Box(Modifier.requiredSize(phone.screenWidthDp.dp, phone.screenHeightDp.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val high = size.height / picture.size
            picture.forEachIndexed { i, c -> drawRect(c, Offset(0f, i * high), Size(size.width, high + 1)) }
        }
        BitikTheme(dark, text) { PlayerScreen(state, file, Lang.UZ, remember { Player(file.kind, NoEngine, NoEngine) }, {}, {}, insets = insets) }
    }
}
