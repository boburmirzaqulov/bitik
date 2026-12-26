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
 * Nobody can choose it where the page has not been seen to run ([PAGE]): with a WebView too old for it the old home page is a blank screen, and the way back is on that.
 * But where the native one fails the first time it is drawn, no page has run yet, so after a failure the old one is shown all the same, for one start. If the page
 * runs then, the old one stays; if it does not, the next start tries the native one again.
 *
 * Not in the preferences: a folder of those that is not empty means that Bitik has run here (Install), and a backup must not bring it to another phone.
 */
internal class HomeLook(private val folder: File, /** The version code; 0: not known. */ private val version: Int, private val elapsed: () -> Long) {
    /**
     * For the launcher's screen, which now shows what this says. After a failure that may be the old one's only start on trust, and then it is used up: whoever
     * shows nothing asks [isNative], or somebody who opens a file from another app would lose that start without having seen it.
     */
    fun startsNative(): Boolean = !File(folder, OLD).exists() && !failed(shows = true)

    /** The same without a trace: what the launcher's screen has, or will have when it comes next. */
    val isNative: Boolean get() = !File(folder, OLD).exists() && !failed(shows = false)

    /** Does this start have the old one because the native one failed? One answer as long as the process lives, once it has been shown. */
    private var answer: Boolean? = null
    @Synchronized private fun failed(shows: Boolean): Boolean = answer ?: hasFailed(shows).also { if (shows) answer = it }

    private fun hasFailed(shows: Boolean): Boolean {
        val file = File(folder, FAILED)
        return try {
            when (if (file.exists()) file.readText() else "") {
                "$version" -> { if (shows && !hasOld) file.writeText("$version$TRIED"); true }
                "$version$TRIED" -> hasOld.also { if (shows && !it) file.delete() }
                else -> false
            }
        } catch (_: IOException) { hasOld }          // on trust once only: what cannot be noted would come at every start
    }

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
        else { File(folder, OLD).delete(); File(folder, FAILED).delete(); synchronized(this) { answer = null }; isNative }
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
        if (elapsed() >= until || generateSequence(e) { it.cause }.take(8).any { c -> c.stackTrace.any { it.className.startsWith("android.webkit.") } }) return false
        until = 0
        return try { File(folder, FAILED).writeText("$version"); true } catch (_: IOException) { false }
    }

    companion object {
        private const val OLD = "home.old"
        private const val FAILED = "home.failed"
        /** Behind the version in [FAILED]: the old one has been shown on trust. */
        private const val TRIED = " tried"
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
