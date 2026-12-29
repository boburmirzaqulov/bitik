package uz.bitik.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import kotlinx.coroutines.flow.MutableStateFlow
import uz.bitik.design.BitikTheme
import uz.bitik.i18n.Lang
import uz.bitik.rules.player.Player
import uz.bitik.rules.player.PlayerState
import uz.bitik.rules.player.PlayerStatus

/**
 * The player's screen as one view, for an activity that is written without Compose: it lies over the view with the picture, which is black where there is none, and is as large as the window.
 * It has no way of its own for Back: the activity has.
 */
class PlayerPanel(context: Context, private val player: Player, private val file: Played, lang: Lang, dark: Boolean?, textScale: Float, onBack: () -> Unit, onOpenWith: () -> Unit) {
    private data class Look(val lang: Lang, val dark: Boolean?, val textScale: Float)

    private val shown = MutableStateFlow(player.state)
    private val look = MutableStateFlow(Look(lang, dark, textScale))

    val view: View = PlayerKeys(context, player).apply {
        addView(ComposeView(context).apply {
            setContent {
                val state by shown.collectAsState()
                val look by look.collectAsState()
                BitikTheme(look.dark ?: isSystemInDarkTheme(), look.textScale) { PlayerScreen(state, file, look.lang, player, onBack, onOpenWith) }
            }
        })
    }

    /** What [Player.Phone.show] is told. */
    fun show(state: PlayerState) { shown.value = state }

    /** When one of them changes. [dark] null: as the phone is; it is only seen around a sound. [textScale]: `TextSetting.used`, always: the phone's own would pass by what was chosen in Settings. */
    fun look(lang: Lang, dark: Boolean?, textScale: Float) { look.value = Look(lang, dark, textScale) }
}

/**
 * The keys of the player, wherever the focus is, and also while nothing has it: Compose gives a key to nobody then, and an arrow the focus. The arrows to the sides are ten seconds here, for
 * nothing on this screen is typed into; up, down and Tab go from button to button. Space is for the button that has the focus first, and plays or pauses when there is none.
 */
@SuppressLint("ViewConstructor")          // never in a layout file
class PlayerKeys(context: Context, private val player: Player) : FrameLayout(context) {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = first(event) || super.dispatchKeyEvent(event) || last(event)

    private fun first(event: KeyEvent): Boolean {
        val isDown = event.action == KeyEvent.ACTION_DOWN
        if (player.state.status == PlayerStatus.FAILED || !event.hasNoModifiers() && event.keyCode != KeyEvent.KEYCODE_TAB) return false
        // held, an arrow goes on; everything else counts once
        val act: () -> Unit = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> player::back
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> player::ahead
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> once(event, player::toggle)
            KeyEvent.KEYCODE_MEDIA_PLAY -> once(event, player::play)
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> once(event, player::pause)
            KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                // the first one brings the buttons back, and the next one finds them; while they are there they stay for whoever goes through them
                val wereThere = player.state.hasControls
                if (isDown) player.used()
                return !wereThere
            }
            else -> return false
        }
        if (isDown) act()
        return true
    }

    private fun last(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_SPACE || !event.hasNoModifiers() || player.state.status == PlayerStatus.FAILED) return false
        if (event.action == KeyEvent.ACTION_DOWN) once(event, player::toggle)()
        return true
    }

    private fun once(event: KeyEvent, act: () -> Unit): () -> Unit = if (event.repeatCount == 0) act else ({})
}
