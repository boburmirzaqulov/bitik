package uz.bitik.muharrir

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * Which home page the launcher's screen has: the native one (PhoneHome.kt), or for one more version the page's own, the old one. Both show and change what is in
 * the one store, so nothing else depends on it, and going from one to the other loses nothing.
 *
 * The old one is there for whoever chose it in Diagnostika ([OLD], until the new one is chosen there), and for this version if the native one failed as it came
 * up ([FAILED]): nobody is to be locked out by a page whose Settings cannot be reached. The next version tries again.
 *
 * But only on a phone where the page has been seen to run ([PAGE]). Where it does not, with a WebView too old for it, the old home page is a blank screen, and the way
 * back is on that.
 *
 * Not in the preferences: a folder of those that is not empty means that Bitik has run here (Install), and a backup must not bring it to another phone.
 */
internal class HomeLook(private val folder: File, /** The version code; 0: not known. */ private val version: Int, private val elapsed: () -> Long) {
    val isNative: Boolean get() = !File(folder, OLD).exists() && !failedHere()

    private fun failedHere() = try { File(folder, FAILED).readText() == "$version" } catch (_: IOException) { false }

    /** Can the old one be had here? */
    val hasOld: Boolean get() = File(folder, PAGE).exists()
    @Volatile private var ran = false
    /** The page has begun its work, on whatever screen. */
    fun pageRuns() {
        if (ran) return
        ran = true
        try { File(folder, PAGE).createNewFile() } catch (_: IOException) { ran = false }
    }

    /** false: it could not be noted, or there is no old one here; everything stays as it is. */
    fun choose(old: Boolean): Boolean = try {
        if (old) hasOld && File(folder, OLD).apply { createNewFile() }.exists()
        else { File(folder, OLD).delete(); File(folder, FAILED).delete(); isNative }
    } catch (_: IOException) { false }

    /** Until when a crash is taken for the native home page's. */
    @Volatile private var until = 0L
    fun comesUp() { until = elapsed() + COMES_UP_MS }
    /** Something was opened from it, or it is left: it works, and what crashes from now on is something else. */
    fun works() { until = 0 }

    /**
     * The process is about to die, on whatever thread. true: the next start has the old home page. Not when it was the WebView that could not be made
     * (Android has none while it updates it): the old home page needs that even more.
     */
    fun crashed(e: Throwable): Boolean {
        if (elapsed() >= until || !hasOld || generateSequence(e) { it.cause }.take(8).any { c -> c.stackTrace.any { it.className.startsWith("android.webkit.") } }) return false
        until = 0
        return try { File(folder, FAILED).writeText("$version"); true } catch (_: IOException) { false }
    }

    companion object {
        private const val OLD = "home.old"
        private const val FAILED = "home.failed"
        private const val PAGE = "page.runs"
        /** Long enough for a slow phone to show the lists of somebody who has many. */
        const val COMES_UP_MS = 10_000L

        @Volatile private var here: HomeLook? = null

        @JvmStatic @Synchronized          // a page asks on its own thread
        fun of(context: Context): HomeLook = here ?: context.applicationContext.let { app -> HomeLook(app.noBackupFilesDir, StoreHost.versionCode(app), SystemClock::elapsedRealtime).also { here = it } }

        /** From the crash handler (Journal). */
        @JvmStatic
        fun processCrashed(e: Throwable): Boolean = (here?.crashed(e) == true).also { if (it) Log.i("Bitik", "home: failed as it came up, the old one is next") }
    }
}
