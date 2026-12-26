package uz.bitik.data

import android.os.Process
import android.os.SystemClock
import android.util.Log

/**
 * MEASUREMENT ONLY, never to be merged: when the steps of a start happened, and other ways of doing them to compare with ([variant], from the
 * intent, so that one package holds all of them and they can be measured in turns). tests/device/start-trace.js reads the lines: a fixed word
 * and the time on the phone's clock.
 */
object StartTrace {
    @JvmField @Volatile var variant = 0

    /** 1 and 7: no rehearsal. */
    val rehearses get() = variant != 1 && variant != 7
    /** 2: a change is taken without an answer. */
    val answers get() = variant != 2
    /** 3 and 7: nothing is written in the first seconds. In ms. */
    val writesAfter get() = if (variant == 3 || variant == 7) 8000L else 0L
    /** 4 and 5: the database is not read while the WebView starts. */
    @JvmStatic val readsEarly get() = variant != 4 && variant != 5
    /** 5: the page starts and stays without the store. */
    val hasStore get() = variant != 5

    @JvmStatic fun mark(step: String) { at(step, System.currentTimeMillis()) }
    @JvmStatic fun processStart() { at("process", System.currentTimeMillis() - (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime())) }
    private fun at(step: String, ms: Long) { try { Log.i("Bitik", "trace $step $ms") } catch (_: Throwable) { /* the JVM tests have no log */ } }

    inline fun <T> of(step: String, work: () -> T): T { mark("$step<"); try { return work() } finally { mark("$step>") } }
}
