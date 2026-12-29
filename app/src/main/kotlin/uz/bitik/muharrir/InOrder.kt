package uz.bitik.muharrir

/**
 * What the page tells the native bars, on its way from the thread of the bridge to the main thread, in the order in which it was said. A page that talks much (a large workbook
 * tells everything about itself with each change) must not fill the main thread: facts that wait are replaced by newer ones. But only those that nothing was said after:
 * the facts of the next document must not overtake "the document is closed", which is about the one before, or they would be thrown away with it.
 * No Android in it, so every order can be tried (InOrderTest).
 */
internal class InOrder(private val post: (Runnable) -> Unit) {
    private inner class Last(var what: Runnable) : Runnable {
        override fun run() = synchronized(this@InOrder) { if (last === this) last = null; what }.run()
    }
    private var last: Last? = null

    /** From any thread. */
    fun say(what: Runnable) { synchronized(this) { last = null; post(what) } }

    /** From any thread. Takes the place of what [newest] was given just before, if that is still waiting. */
    fun newest(what: Runnable) = synchronized(this) {
        val waiting = last
        if (waiting != null) waiting.what = what else Last(what).let { last = it; post(it) }
    }
}
