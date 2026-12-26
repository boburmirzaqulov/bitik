package uz.bitik.home

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The files of the small pictures, by the ids of the index. Called off the screen's thread. */
interface PictureFiles {
    /** null: there is none, or it is no picture. */
    fun read(id: String): ImageBitmap?
    fun drop(ids: List<String>)
    fun clear()
}

/**
 * The small pictures in memory: those in sight, and as many of those that just went as [spare] bytes hold, so that a list that is scrolled back does not
 * blink. Nothing is read before it comes into sight. On the screen's thread, except for the reading.
 *
 * It asks nobody whether a picture may be shown: [index] has only those that may.
 */
internal class Pictures(
    private val files: PictureFiles, private val scope: CoroutineScope, private val reading: CoroutineDispatcher, private val spare: Long = SPARE,
    private val failed: (Throwable) -> Unit = {}, private val changed: (Map<String, ImageBitmap>) -> Unit,
) {
    private class Loaded(val id: String, val picture: ImageBitmap) { val bytes = 4L * picture.width * picture.height }
    private class Reading(val id: String, val job: Job)

    /** File key -> id. */
    private var ids: Map<String, String> = emptyMap()
    /** How often a place for it is in sight. */
    private val places = HashMap<String, Int>()
    /** Out of sight the longest first. */
    private val loaded = LinkedHashMap<String, Loaded>()
    private val underWay = HashMap<String, Reading>()
    /** Files that gave no picture: not asked again. */
    private val bad = HashSet<String>()

    fun index(now: Map<String, String>) {
        if (now == ids) return
        ids = now
        bad.retainAll(now.values.toSet())
        for ((key, r) in underWay.toList()) if (now[key] != r.id) { r.job.cancel(); underWay -= key }
        val old = loaded.filter { (key, l) -> now[key] != l.id }.keys
        // a picture that was made anew takes the place of the old one when it is there; one that may not be shown any more goes at once
        old.filter { it !in now || it !in places }.let { gone -> if (gone.isNotEmpty()) { loaded -= gone.toSet(); tell() } }
        places.keys.forEach(::load)
    }

    fun inSight(key: String) {
        places.merge(key, 1, Int::plus)
        loaded.remove(key)?.let { loaded[key] = it }
        load(key)
    }

    fun outOfSight(key: String) {
        val left = (places[key] ?: return) - 1
        if (left > 0) { places[key] = left; return }
        places -= key
        underWay.remove(key)?.job?.cancel()
        loaded.remove(key)?.let { loaded[key] = it }          // the last one to go
        trim()
    }

    private fun load(key: String) {
        val id = ids[key] ?: return
        if (id in bad || loaded[key]?.id == id || underWay[key]?.id == id) return
        lateinit var mine: Reading
        mine = Reading(id, scope.launch(start = CoroutineStart.LAZY) {
            val picture = try { withContext(reading) { files.read(id) } } catch (e: Throwable) { if (e is CancellationException) ensureActive(); failed(e); null }
            if (underWay[key] !== mine) return@launch
            underWay -= key
            if (picture == null) { bad += id; if (loaded.remove(key) != null) tell(); return@launch }
            loaded[key] = Loaded(id, picture)
            trim(quiet = true); tell()
        })
        underWay[key] = mine
        mine.job.start()
    }

    private fun trim(quiet: Boolean = false) {
        var over = loaded.filterKeys { it !in places }.values.sumOf { it.bytes } - spare
        var any = false
        val all = loaded.iterator()
        while (over > 0 && all.hasNext()) { val (key, l) = all.next(); if (key !in places) { over -= l.bytes; all.remove(); any = true } }
        if (any && !quiet) tell()
    }

    private fun tell() = changed(loaded.mapValues { it.value.picture })

    companion object {
        /** Twenty covers. */
        const val SPARE = 7_000_000L
    }
}
