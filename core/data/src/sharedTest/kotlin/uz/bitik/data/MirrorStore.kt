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
 * How 3.11 and 3.12 wrote the database, as released: the tests make with it what an update finds on a phone. The app itself writes through
 * LibraryStore. Do not improve it.
 *
 * Keeps the database equal to what the web page says its localStorage holds. "Shadow mode": localStorage is the one
 * source of truth, nothing the user sees is read from here yet.
 *
 * Every value is compared with what the database really holds, not with what was sent before, so whatever went wrong
 * earlier (a lost call, a killed process, a full disk, rows derived by an older version of the app) is put right the
 * next time the key is written, and at the latest by the snapshot of the next page start.
 *
 * Equal also when the page's list is damaged or gone. But then the text that was here is the best one left: it stays beside
 * the new one ([kept]) until something heals the list with it. The page is never told of it, and no snapshot removes it.
 *
 * Blocking and not thread-safe. Never throws: a failure is counted and reported
 * by place and exception, and the next call starts afresh.
 */
internal class MirrorStore(
    private val database: () -> BitikDatabase,
    private val clock: () -> Long,
    private val onFailure: (place: String, error: Throwable) -> Unit,
) {
    private val failures = AtomicInteger()

    /** What a snapshot found: how many keys the database holds now, and how many of them had to be changed for that. */
    data class Reconciled(val keys: Int, val written: Int)

    /** Everything the page has, as a JSON object { key: text }. A key that is not in it no longer exists. null if it failed. */
    fun snapshot(values: String): Reconciled? = guarded("snapshot") {
        val now = requireNotNull(JsonText.fields(values)) { "values" }
        var written = 0
        for (key in keys()) if (key !in now || key !in WebKeys.ALL) guarded("snapshot.key") { if (put(key, null)) written++ }
        // each key by itself: one that cannot be written must not keep the others from being written
        for ((key, raw) in now) guarded("snapshot.key") { if (put(key, requireNotNull(JsonText.string(raw)) { "text" })) written++ }
        dao.putInfo(InfoRow(StoreFiles.LAST_SNAPSHOT, clock()))
        Reconciled(keys().size, written)
    }

    fun set(key: String, text: String) { guarded("set") { put(key, text) } }

    fun remove(key: String) { guarded("remove") { put(key, null) } }

    /** Reads the whole database: what it answers is what a restart would find. null if that failed. */
    fun state(): MirrorState? = guarded("state") {
        val stores = LinkedHashMap<String, MirrorState.StoreState>()
        for (key in keys()) dao.load(key)?.let { stores[key] = MirrorState.StoreState(it.count, digest(it.original())) }
        MirrorState(stores, dao.info(StoreFiles.LAST_SNAPSHOT) ?: 0, failures.get())
    }

    /** The text of a key as the page stored it, null if there is none. */
    fun text(key: String): String? = guarded("text") { dao.load(key)?.original() }

    /** The last whole text of a list ([WebKeys.KEPT]) that was damaged or lost since; "" if there is none, null if that cannot be told. */
    fun kept(key: String): String? = guarded("kept") { dao.load(key + StoreFiles.BESIDE)?.original() ?: "" }

    private val dao get() = database().mirror()
    private fun keys() = dao.keys().filterNot { it.endsWith(StoreFiles.BESIDE) }

    /** [old] is about to give way to a text that is no whole list. Of two such texts the longer one stays: the shorter is a list begun anew. */
    private fun keep(key: String, old: WebContent) {
        val text = old.original()
        if (!WebMapper.isWhole(key, text)) return
        val had = dao.load(key + StoreFiles.BESIDE)
        if (had != null && had.original().length >= text.length) return
        val stored = StoredText.of(text)
        require(stored.stored.length <= WebKeys.MAX_TEXT) { "too long" }
        dao.write(ContentChange(key + StoreFiles.BESIDE, ValueRow(key + StoreFiles.BESIDE, stored.stored, stored.quoted)))
    }

    /** Makes the database hold this text (null: nothing) for the key; answers whether it had to be changed. */
    private fun put(key: String, text: String?): Boolean {
        // the page sends neither: a failure here means that the two lists of keys, or the two limits, have come apart
        require(text == null || key in WebKeys.ALL) { "key" }
        val new = text?.takeIf { it.length <= WebKeys.MAX_TEXT }?.let { WebMapper.map(key, it) }?.takeIf { (it.text?.stored?.length ?: 0) <= WebKeys.MAX_TEXT }
        val old = dao.load(key)
        if (old != null && key in WebKeys.KEPT && (text == null || new == null || !WebMapper.isWhole(key, text, orEmpty = true))) keep(key, old)
        val change = ContentChange.between(key, old, new)
        if (change != null) dao.write(change)
        require(text == null || new != null) { "too long" }          // an old text would be a wrong one: the key is gone, and it is a failure
        return change != null
    }

    /** Throwable on purpose: also a class that does not load on an old Android, or too little memory, must stay in here. */
    private inline fun <T> guarded(place: String, block: () -> T): T? = try {
        block()
    } catch (e: Throwable) {
        failures.incrementAndGet()
        try { onFailure(place, e) } catch (_: Throwable) { /* the report must not break the mirror either */ }
        null
    }
}
