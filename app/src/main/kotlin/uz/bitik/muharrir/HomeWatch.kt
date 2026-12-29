package uz.bitik.muharrir

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File

/**
 * Whether a crash was the home page's as it came up. Nothing is done about it, for there is no other home page to show: the next start tries again, with the same lists.
 * But whoever cannot get into the app can only tell us, so the journal is to say what it was (Journal, "the native home page failed as it came up"): the crash itself may
 * have happened anywhere. The rest of the app does not need the home page: a file from another app opens on a screen of its own (OpenActivity).
 */
internal class HomeWatch(private val elapsed: () -> Long) {
    /** Until when a crash is taken for the home page's. */
    @Volatile private var until = 0L
    fun comesUp() { until = elapsed() + COMES_UP_MS }
    /** Something was opened from it, or it is left: it works, and what crashes from now on is something else. */
    fun works() { until = 0 }

    /** The process is about to die, on whatever thread. Not the home page's when it was the WebView that could not be made: Android has none while it updates it. */
    fun crashed(e: Throwable): Boolean {
        if (elapsed() >= until || generateSequence(e) { it.cause }.take(8).any { c -> c.stackTrace.any { it.className.startsWith("android.webkit.") } }) return false
        until = 0
        return true
    }

    companion object {
        /** Long enough for a slow phone to show the lists of somebody who has many. */
        const val COMES_UP_MS = 10_000L

        /** One for the process: the crash handler has no screen to ask. */
        @JvmField val here = HomeWatch(SystemClock::elapsedRealtime)

        /** From the crash handler (Journal). */
        @JvmStatic
        fun processCrashed(e: Throwable): Boolean = here.crashed(e).also { if (it) Log.i("Bitik", "home: failed as it came up") }

        /**
         * 3.14 had a second home page, the old web one, and these files said who has it: chosen in Diagnostika, after a crash of this one, and whether the page had run
         * at all. Nobody reads them any more; they are only not left lying about. To go when nobody updates from 3.14 any more.
         */
        fun forgetTheOldOne(folder: File) { for (name in listOf("home.old", "home.failed", "page.runs")) File(folder, name).delete() }

        @JvmStatic
        fun forgetTheOldOne(context: Context) = forgetTheOldOne(context.noBackupFilesDir)
    }
}
