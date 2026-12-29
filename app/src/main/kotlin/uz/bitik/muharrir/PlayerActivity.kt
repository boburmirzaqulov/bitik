package uz.bitik.muharrir

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import uz.bitik.rules.player.Kept

/**
 * The player's screen, for a video whose card is on the page ([Bridge.playMedia]). It reads the file straight from its address, so gigabytes and long ways in it need no memory.
 * It is only the window: what is played, and by what, is [PhonePlayer]'s.
 */
class PlayerActivity : ComponentActivity() {
    private var player: PhonePlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Journal.init(this)
        volumeControlStream = AudioManager.STREAM_MUSIC
        val uri = intent.data ?: return finish()
        val kept = savedInstanceState?.run { Kept(getLong(POSITION), getBoolean(IS_ON, true), getLong(LENGTH)) } ?: Kept()
        val player = PhonePlayer(this, uri, intent.getStringExtra("title").orEmpty(), intent.getStringExtra("mime"), kept)
        this.player = player
        setContentView(player.view)
        // the picture is as large as the screen; what the buttons keep away from, they ask for themselves
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT < 35) blackBars()
        withoutBars()
    }

    @Suppress("DEPRECATION") private fun blackBars() { window.statusBarColor = Color.BLACK; window.navigationBarColor = Color.BLACK }

    /** Android's bars come for a moment when somebody draws them in from the edge. */
    @Suppress("DEPRECATION")          // what took their place is of Android 11 and 15
    private fun withoutBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply { systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(WindowInsets.Type.systemBars()) }
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) withoutBars()          // another window may have brought them back
    }

    // not onStart: since Android 15 only the app at the very top is given the sound
    override fun onResume() { super.onResume(); player?.front(true) }
    override fun onPause() { player?.front(false); super.onPause() }
    override fun onDestroy() { player?.close(); super.onDestroy() }

    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); player?.look() }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val kept = player?.kept ?: return
        outState.putLong(POSITION, kept.position); outState.putBoolean(IS_ON, kept.isOn); outState.putLong(LENGTH, kept.length)
    }

    /** The file that this phone cannot play, for an app that may be able to. */
    internal fun openWith() {
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(intent.data, intent.getStringExtra("mime") ?: "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(view, I18n.t(this, "open_with"))
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, MainActivity::class.java), ComponentName(this, OpenActivity::class.java)))
        try { startActivity(chooser) } catch (_: ActivityNotFoundException) { /* no other player */ }
    }

    private companion object { const val POSITION = "pos"; const val IS_ON = "playing"; const val LENGTH = "length" }
}
