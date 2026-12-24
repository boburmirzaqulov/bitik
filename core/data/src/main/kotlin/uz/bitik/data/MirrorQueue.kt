package uz.bitik.data

import java.util.concurrent.Executor

/**
 * The order of the mirror's work: one thing after another on [worker], as it was asked for. With one rule on top: of the
 * values of one key that are still waiting, only the newest is written.
 *
 * Without it the queue has no end. A value can be a megabyte of text (the list of reading positions is sent again at
 * every pause while scrolling), and if the worker falls behind — a slow or full disk, a locked database — every waiting
 * call would keep its own copy until memory ran out. With it at most one value per key waits in each stretch between
 * two [inOrder] calls, and there are twelve keys.
 *
 * Nothing overtakes anything: a change keeps the place in the queue of the first waiting change to its key, and a later
 * value can only be newer. Work given to [inOrder] (a snapshot of everything, a question about the state) is a wall:
 * changes made after it wait behind it, in a list of their own, so that an older snapshot can never be written over a
 * newer value.
 */
internal class MirrorQueue(private val worker: Executor, private val write: (key: String, text: String?) -> Unit) {
    private class Waiting(val text: String?)

    private val lock = Any()
    /** The changes that wait since the last [inOrder], by key. Their turns in the queue hold on to the map they belong to. */
    private var waiting = HashMap<String, Waiting>()

    /** [text] is the key's new value, null that it was removed. */
    fun change(key: String, text: String?) {
        synchronized(lock) {
            val mine = waiting
            if (mine.put(key, Waiting(text)) != null) return          // its turn is in the queue already and will take this value
            // inside the lock, so that the order of the queue is the order of the calls
            try {
                post { synchronized(lock) { mine.remove(key) }?.let { write(key, it.text) } }
            } catch (e: Throwable) {
                // The worker did not take the turn (no memory for its thread, a queue that refuses): without this the key
                // would wait for a turn that never comes, and every later change to it would be swallowed.
                mine.remove(key)
                throw e
            }
        }
    }

    fun inOrder(work: () -> Unit) {
        synchronized(lock) {
            waiting = HashMap()
            post(work)
        }
    }

    /** Hands [work] to the worker; it never runs on the caller's thread (not named `run`: Kotlin's own `run { }` would do
     *  exactly that, under the lock). An exception that leaves a background thread ends the app: the store lets none out,
     *  and this is for the rest. */
    private fun post(work: () -> Unit) = worker.execute { try { work() } catch (_: Throwable) { /* reported where it happened */ } }
}
