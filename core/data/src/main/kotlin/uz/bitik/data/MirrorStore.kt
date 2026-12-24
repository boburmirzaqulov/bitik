package uz.bitik.data

import java.util.concurrent.atomic.AtomicInteger

/** What the mirror holds, without saying what: counts and fingerprints only. */
data class MirrorState(
    val stores: Map<String, StoreState>,
    /** When a page last sent everything it has (ms since 1970); 0: never. */
    val lastSnapshot: Long,
    /** Failures since the process started. */
    val failures: Int,
) {
    /** [records]: rows of a typed key, 1 for any other. [digest]: digest() of the key's whole text, read back from the database. */
    data class StoreState(val records: Int, val digest: String)
}

/**
 * Keeps the database equal to what the web page says its localStorage holds. "Shadow mode": localStorage is the one
 * source of truth, nothing the user sees is read from here yet.
 *
 * Every value is compared with what the database really holds, not with what was sent before, so whatever went wrong
 * earlier (a lost call, a killed process, a full disk, rows derived by an older version of the app) is put right the
 * next time the key is written, and at the latest by the snapshot of the next page start.
 *
 * Blocking and not thread-safe: WebMirror calls it on its one thread. Never throws: a failure is counted and reported
 * by place and exception, and the next call starts afresh.
 */
internal class MirrorStore(
    private val database: () -> BitikDatabase,
    private val clock: () -> Long,
    private val onFailure: (place: String, error: Throwable) -> Unit,
) {
    private val failures = AtomicInteger()

    /**
     * Everything the page has: `values` is an object { key: text }, `later` an array of the keys whose (long) values
     * follow by set(). A key in neither no longer exists. Answers how many keys the database holds then, null if it failed.
     */
    fun snapshot(values: String, later: String): Int? = guarded("snapshot") {
        val now = requireNotNull(JsonText.fields(values)) { "values" }.filterKeys(WebKeys::isOurs)
        val follow = requireNotNull(JsonText.items(later)) { "later" }.mapNotNull(JsonText::string).toSet()
        for (key in dao.keys()) if (key !in now && key !in follow) remove(key)
        // each key by itself: one that cannot be written must not keep the others from being written
        for ((key, raw) in now) guarded("snapshot.key") { put(key, requireNotNull(JsonText.string(raw)) { "text" }) }
        dao.putInfo(InfoRow(LAST_SNAPSHOT, clock()))
        dao.keys().size
    }

    fun set(key: String, text: String) = guarded("set") { if (WebKeys.isOurs(key)) put(key, text) }

    fun remove(key: String) = guarded("remove") { if (WebKeys.isOurs(key)) ContentChange.between(key, dao.load(key), null)?.let(dao::write) }

    /** Reads the whole database: what it answers is what a restart would find. null if that failed. */
    fun state(): MirrorState? = guarded("state") {
        val stores = LinkedHashMap<String, MirrorState.StoreState>()
        for (key in dao.keys()) dao.load(key)?.let { stores[key] = MirrorState.StoreState(it.count, digest(it.original())) }
        MirrorState(stores, dao.info(LAST_SNAPSHOT) ?: 0, failures.get())
    }

    /** The text of a key as the page stored it, null if there is none. */
    fun text(key: String): String? = guarded("text") { dao.load(key)?.original() }

    private val dao get() = database().mirror()

    private fun put(key: String, text: String) {
        ContentChange.between(key, dao.load(key), WebMapper.map(key, text))?.let(dao::write)
    }

    /** Throwable on purpose: also a class that does not load on an old Android, or too little memory, must stay in here. */
    private inline fun <T> guarded(place: String, block: () -> T): T? = try {
        block()
    } catch (e: Throwable) {
        failures.incrementAndGet()
        try { onFailure(place, e) } catch (_: Throwable) { /* the report must not break the mirror either */ }
        null
    }

    private companion object { const val LAST_SNAPSHOT = "lastSnapshot" }
}
