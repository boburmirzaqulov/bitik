package uz.bitik.muharrir

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The one file that another app is asked about after a tap, which the user may leave with Back at any moment. On the screen's thread but for the question itself. */
internal class LookUp(private val asking: CoroutineScope) {
    private var now: CompletableDeferred<String>? = null

    /** What is on its way is no longer wanted. */
    fun leave() { val it = now; now = null; it?.complete("") }

    /** "": there is no such file. null: it was left, also when the answer had come and nobody here had heard of it yet. */
    suspend fun ask(what: () -> String): String? {
        val answer = CompletableDeferred<String>()
        now = answer
        asking.launch { answer.complete(try { what() } catch (_: Throwable) { "" }) }
        try {
            val said = answer.await()
            return if (now === answer) said else null
        } finally {
            if (now === answer) now = null
        }
    }
}
