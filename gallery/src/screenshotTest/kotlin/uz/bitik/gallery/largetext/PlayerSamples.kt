package uz.bitik.gallery.largetext

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uz.bitik.gallery.NoEngine
import uz.bitik.gallery.sound
import uz.bitik.gallery.video
import uz.bitik.rules.player.MediaKind
import uz.bitik.rules.player.Player
import uz.bitik.rules.player.PlayerError
import uz.bitik.rules.player.PlayerState
import uz.bitik.rules.player.PlayerStatus
import uz.bitik.viewer.Played
import uz.bitik.viewer.PlayerScreen

// The player as a whole, with the longest times and each of its errors; as high as a phone on its side is the lowest that its buttons are tried in.

@Composable
private fun Whole(say: Say, state: PlayerState, height: Dp) = Box(Modifier.height(height)) {
    val kind = if (state.hasPicture) MediaKind.VIDEO else MediaKind.SOUND
    PlayerScreen(state, Played(LONG_NAME, kind), say.lang, remember { Player(kind, NoEngine, NoEngine) }, {}, {}, insets = WindowInsets(0))
}

private val LONG = video(position = 35_999_000, length = 36_000_000)          // ten hours

internal val PLAYER_SAMPLES = listOf(
    Sample("Player", whole = true, wide = true) { Whole(it, LONG, 640.dp) },
    Sample("Player in a low window", whole = true, wide = true) { Whole(it, LONG, 320.dp) },
    Sample("Player in half of a low window", whole = true, wide = true) { Whole(it, LONG, 180.dp) },
    Sample("Player during a call", whole = true, wide = true) { Whole(it, LONG.copy(status = PlayerStatus.PAUSED, isBusy = true), 640.dp) },
    Sample("PlayerSound", whole = true, wide = true) { Whole(it, LONG.copy(hasPicture = false), 900.dp) },
) + PlayerError.entries.flatMap { listOf(
    Sample("PlayerError of a video, $it", whole = true, wide = true) { say -> Whole(say, video(PlayerStatus.FAILED, error = it), 700.dp) },
    Sample("PlayerError of a sound, $it", whole = true, wide = true) { say -> Whole(say, sound(PlayerStatus.FAILED, it), 900.dp) },
) }
