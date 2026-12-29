package uz.bitik.muharrir

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * A file that another app hands over, on a thread of its own: it may take its time (a file in the cloud), or never answer. Whoever asked can go: after [cancel] nothing here leads to
 * them any more, however long the thread hangs, and what still comes is closed. So what [begin] is given must not lead to the screen either.
 *
 * @param post to the thread that asked; [then], [cancel] and what is posted run there and nowhere else
 */
internal class Opening<T : AutoCloseable>(private val post: (() -> Unit) -> Unit, private var then: ((T?) -> Unit)?) {
    fun begin(open: () -> T?) {
        thread(name = "bitik-opening", isDaemon = true) {
            val file = open()
            post { val asked = then; then = null; if (asked != null) asked(file) else try { file?.close() } catch (_: Exception) { /* it was of no use anyway */ } }
        }
    }
    fun cancel() { then = null }
}

/**
 * Where a player is let go of. MediaPlayer.release waits for the thread that reads the file: with a slow app behind it, on the thread that draws, Back and Home stood still until Android
 * said that Bitik does not answer. One that hangs keeps no other from going: each has a thread of its own.
 */
internal class LettingGo(private val mostMs: Long = 1000) {
    private var last: CountDownLatch? = null

    fun go(release: () -> Unit) {
        val done = CountDownLatch(1)
        last = done
        thread(name = "bitik-letting-go", isDaemon = true) { try { release() } finally { done.countDown() } }
    }

    /** For the thread that opens the next one: waits until the last is gone, for a phone may have one decoder only; but not for one that hangs. */
    fun before(): () -> Unit { val last = last; val most = mostMs; return { last?.await(most, TimeUnit.MILLISECONDS) } }
}
