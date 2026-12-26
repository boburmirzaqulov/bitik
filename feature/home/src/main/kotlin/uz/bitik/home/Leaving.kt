package uz.bitik.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember

/**
 * A file that has just left its list and is still on its way out: animateOut() of web/index.html. A row slides aside and fades, then
 * the rows below close the gap; a cover fades while its place closes. The state has the file no longer: this is the screen's own business.
 */
@Stable
internal class Going<T>(val item: T, after: Any?, val length: Int) {
    /** The key of what it stands behind; null: it is the first. */
    var after: Any? = after
        internal set
    val time = Animatable(0f)
    /** A row: how far it has slid, 0 to 1. */
    val slid: Float get() = SLIDE.transform((time.value / SLIDE_MS).coerceIn(0f, 1f))
    /** How much of a row's height is left. */
    val rowOpen: Float get() = 1 - CLOSE.transform(((time.value - CLOSE_DELAY_MS) / CLOSE_MS).coerceIn(0f, 1f))
    /** How much of a cover is left. */
    val coverOpen: Float get() = 1 - CLOSE.transform((time.value / CLOSE_MS).coerceIn(0f, 1f))

    companion object {
        private val SLIDE = CubicBezierEasing(.4f, 0f, 1f, 1f)
        private val CLOSE = CubicBezierEasing(.4f, 0f, .2f, 1f)
        private const val SLIDE_MS = 220
        private const val CLOSE_DELAY_MS = 130
        const val CLOSE_MS = 260
        const val ROW_MS = CLOSE_DELAY_MS + CLOSE_MS
    }
}

/** A list as it is shown: what is in it now, and what is going out of it, at its old place. */
@Stable
internal class Leaving<T>(private val key: (T) -> Any) {
    private var now: List<T> = emptyList()
    private var asked: Any? = null
    private var begun = false
    private val going = mutableStateMapOf<Any, Going<T>>()

    operator fun get(item: T): Going<T>? = going[key(item)]
    val all: Collection<Going<T>> get() = going.values

    /**
     * Takes the list as it is [next] and gives what is shown. Only one file that goes while nothing comes is seen going, and only when the same is [asked] for as before
     * (the search, the order): everything else is another list.
     */
    fun of(next: List<T>, asked: Any, length: Int): List<T> {
        if (begun && next !== now && next != now) {
            val here = next.mapTo(HashSet(), key)
            val old = now.mapTo(HashSet(), key)
            val gone = now.filter { key(it) !in here }
            if (asked == this.asked && gone.size == 1 && old.containsAll(here)) {
                val shown = merged(now, going.values)
                val at = shown.indexOfFirst { key(it) == key(gone[0]) }
                going[key(gone[0])] = Going(gone[0], shown.getOrNull(at - 1)?.let(key), length)
            } else if (gone.isNotEmpty() || asked != this.asked) going.clear()
            going.keys.filter { it in here }.forEach { going.remove(it) }          // back again: "Qaytariş"
        }
        now = next
        this.asked = asked
        begun = true
        return if (going.isEmpty()) next else merged(next, going.values)
    }

    /** What stands behind it, and is itself on its way out, stands behind the one before it now. */
    fun done(item: T) {
        val was = going.remove(key(item)) ?: return
        for (it in going.values) if (it.after == key(item)) it.after = was.after
    }

    /** What went stands behind the one it stood behind; without that one it is not shown any more. */
    private fun merged(list: List<T>, going: Collection<Going<T>>): List<T> {
        if (going.isEmpty()) return list
        val behind = going.groupBy { it.after }
        val out = ArrayList<T>(list.size + going.size)
        fun put(after: Any?) { for (it in behind[after].orEmpty()) { out += it.item; put(key(it.item)) } }
        put(null)
        for (it in list) { out += it; put(key(it)) }
        return out
    }
}

/** [onGone]: it has left, and stood before that among [shown]. */
@Composable
internal fun <T> rememberLeaving(next: List<T>, asked: Any, length: Int, key: (T) -> Any, onGone: (item: T, shown: List<T>) -> Unit): Pair<List<T>, Leaving<T>> {
    val leaving = remember { Leaving(key) }
    val shown = leaving.of(next, asked, length)
    for (it in leaving.all) key(key(it.item)) {
        LaunchedEffect(it) {
            // at once when the phone's animations are off
            it.time.animateTo(it.length.toFloat(), tween(it.length, easing = LinearEasing))
            onGone(it.item, shown)
            leaving.done(it.item)
        }
    }
    return shown to leaving
}
