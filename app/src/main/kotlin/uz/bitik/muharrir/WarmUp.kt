package uz.bitik.muharrir

import android.content.ComponentCallbacks2

/**
 * When the page behind the native home page may get ready for its first document (bitikWarmUp in web/index.html): as soon as it is there, for a tap that comes
 * first finds nothing ready. But that takes the processor for a moment, so not until [CALM] ms after the home page was last touched, and never on a phone that
 * is short of memory. On the main thread only.
 */
internal class WarmUp(private val stage: Stage) {
    interface Stage {
        fun now(): Long
        /** Calls [due] after so many ms. */
        fun later(ms: Long)
        /** The home page is in front, somebody is there, and the page behind it is ready. */
        fun isCalm(): Boolean
        fun warmUp()
        /** What was made ready and not used yet goes again. */
        fun coolDown()
    }

    private var touched = Long.MIN_VALUE / 2
    private var waits = false
    private var isShort = false

    fun touched() { touched = stage.now() }

    /** From now on, as long as this screen lives, documents are opened without it. */
    fun memoryIsShort() { isShort = true; stage.coolDown() }

    /**
     * Android wants memory (onTrimMemory). Not every [level] means that there is little: UI_HIDDEN and BACKGROUND come to every app that is left, the second just
     * before Android 14 and later stops it for the time being. The page may be given up then; the next one gets ready again.
     */
    fun trimmed(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && level != ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) memoryIsShort()
    }

    /** The home page is in front again, or the page has become ready. */
    fun wanted() { if (!waits && !isShort) { waits = true; stage.later((touched + CALM - stage.now()).coerceAtLeast(0)) } }

    fun due() {
        waits = false
        if (isShort || !stage.isCalm()) return          // whoever makes it calm again says so: wanted()
        val left = touched + CALM - stage.now()
        if (left > 0) { waits = true; stage.later(left) } else stage.warmUp()
    }

    companion object { const val CALM = 1000L }
}
