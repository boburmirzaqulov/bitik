package uz.bitik.muharrir

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import android.widget.FrameLayout.LayoutParams.MATCH_PARENT
import uz.bitik.i18n.Lang
import uz.bitik.rules.player.Kept
import uz.bitik.rules.player.MediaKind
import uz.bitik.rules.player.Player
import uz.bitik.rules.player.PlayerState
import uz.bitik.rules.player.PlayerStatus
import uz.bitik.rules.player.SoundChange
import uz.bitik.viewer.Played
import uz.bitik.viewer.PlayerPanel

/**
 * Joins what :feature:viewer shows of a player and what the rules of [Player] decide with this phone: the engine and its picture, the sound that other apps want too, the headphones, a screen reader.
 * With [PhoneHome] and [PhoneViewer] the only class here that names Compose; it is loaded when a video is played and not before (StartTest).
 */
internal class PhonePlayer(private val screen: PlayerActivity, uri: Uri, name: String, mime: String?, begin: Kept) : Player.Phone {
    private val picture = PictureRoom(screen)
    private val engine = PhoneEngine(screen, uri, mime, picture)
    private val player = Player(MediaKind.VIDEO, engine, this, begin)
    private val panel = PlayerPanel(screen, player, Played(name, MediaKind.VIDEO), lang(), dark(), TextSizes.of(screen).used, onBack = screen::finish, onOpenWith = screen::openWith)

    val view: View = FrameLayout(screen).apply {
        setBackgroundColor(Color.BLACK)
        addView(picture, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(panel.view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }
    val kept get() = player.kept

    fun front(isInFront: Boolean) = player.front(isInFront)
    fun look() = panel.look(lang(), dark(), TextSizes.of(screen).used)

    private fun lang() = Lang.ofCode(I18n.lang(screen)) ?: Lang.UZ
    /** As [MainActivity.night]; null: as the phone is. */
    private fun dark(): Boolean? = when (TextSizes.prefs(screen).getString("theme", "system")) { "dark" -> true; "light" -> false; else -> null }

    override fun show(state: PlayerState) {
        panel.show(state)
        val awake = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (state.status == PlayerStatus.PLAYING) screen.window.addFlags(awake) else screen.window.clearFlags(awake)
    }

    // ---------------------------------------------------------------- the sound

    private val audio = screen.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    /** A new one for every request: what Android still has to say about the last one is not about this one. */
    private var listener: AudioManager.OnAudioFocusChangeListener? = null
    private var request: AudioFocusRequest? = null

    override fun takeSound(): Boolean {
        val mine = object : AudioManager.OnAudioFocusChangeListener {
            override fun onAudioFocusChange(change: Int) {
                if (listener !== this) return
                player.sound(when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> SoundChange.LOST
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> SoundChange.AWAY
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> SoundChange.QUIET
                    AudioManager.AUDIOFOCUS_GAIN -> SoundChange.BACK
                    else -> return
                })
            }
        }
        listener = mine
        val answer = if (Build.VERSION.SDK_INT >= 26) audio.requestAudioFocus(AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(PhoneEngine.FILM).setOnAudioFocusChangeListener(mine).build().also { request = it })
            else @Suppress("DEPRECATION") audio.requestAudioFocus(mine, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        if (answer != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { listener = null; request = null }
        return listener != null
    }

    override fun leaveSound() {
        val mine = listener ?: return
        listener = null
        if (Build.VERSION.SDK_INT >= 26) request?.let(audio::abandonAudioFocusRequest) else @Suppress("DEPRECATION") audio.abandonAudioFocus(mine)
        request = null
    }

    /** The headphones are pulled out, or the ones without a wire are gone: Android says so before the loudspeaker takes over. */
    private val unplugged = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) = player.unplugged() }

    // ---------------------------------------------------------------- a screen reader

    private val readers = screen.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    private val reader = AccessibilityManager.TouchExplorationStateChangeListener { player.reader(it) }

    init {
        engine.player = player
        val gone = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        // the platform's own: the one of AndroidX brings a permission along
        if (Build.VERSION.SDK_INT >= 33) screen.registerReceiver(unplugged, gone, Context.RECEIVER_NOT_EXPORTED) else screen.registerReceiver(unplugged, gone)
        readers.addTouchExplorationStateChangeListener(reader)
        player.reader(readers.isTouchExplorationEnabled)
    }

    fun close() {
        player.front(false)
        engine.close()
        readers.removeTouchExplorationStateChangeListener(reader)
        screen.unregisterReceiver(unplugged)
    }
}
