package uz.bitik.data

import android.content.Context
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import uz.bitik.rules.BeforeTheMove
import uz.bitik.rules.isTemporaryFile
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * All the store holds at one moment. [moved]: the store is the source. Until then the lists are the best that could be found
 * and may lack something: an empty one must not be shown as "no files yet". [read]: the files have been looked at; before that
 * nothing is known at all, not even the settings. [whole]: the database is among what was read. Without it a value that is missing may only
 * not be known.
 */
class Library internal constructor(internal val values: Map<String, Value>, val moved: Boolean, val read: Boolean = true, val whole: Boolean = false) {
    private fun rows(key: String) = values[key]?.text?.let { WebMapper.map(key, it).rows }

    val recentFiles by lazy { (rows(WebKeys.RECENT) as Rows.Recent?)?.rows.orEmpty().mapNotNull { it.toModel() }.filterNot { isTemporaryFile(it.uri) } }
    val favourites by lazy { (rows(WebKeys.FAVOURITES) as Rows.Favourites?)?.rows.orEmpty().mapNotNull { it.toModel() } }
    val readingPositions by lazy { (rows(WebKeys.POSITIONS) as Rows.Positions?)?.rows.orEmpty().associate { it.fileKey to it.toModel() } }
    val thumbnails by lazy { (rows(WebKeys.THUMBNAILS) as Rows.Thumbnails?)?.rows.orEmpty().mapNotNull { r -> r.toModel()?.let { r.fileKey to it } }.toMap() }
    fun setting(setting: WebSetting): String? = values[setting.key]?.text
}

/**
 * The user's lists and settings with this side as their source (docs/native-migration.md, "2-bosqich qarorlari").
 * The pages reach it through [PageStore]. One per process.
 *
 * The state is in memory, one for the process: every change is made there at once and written afterwards by one background
 * thread, first to the database, two seconds later to the second file. Each key has a revision and a digest of its own in both, because on a full
 * disk a long list may fail and a short one after it succeed. At the start each key comes from the copy whose digest is right
 * and whose revision is higher; what is doubtful only adds records; and if a key has no good copy, the page is asked again ([move]).
 */
class LibraryStore internal constructor(
    private val files: StoreFiles,
    private val later: (ms: Long, work: () -> Unit) -> Unit,
    private val clock: () -> Long,
    private val onFailure: (place: String, error: Throwable) -> Unit,
) {
    /** Held for all work with the files; never taken by somebody who holds [lock]. */
    private val disk = Any()
    /** Held while the state changes. */
    private val lock = Any()
    private val state = MutableStateFlow(Library(emptyMap(), moved = false, read = false))
    val library: StateFlow<Library> get() = state

    /** Hears which keys of the source have changed, with their new revisions. Called under [lock]: it may only pass that on. */
    @Volatile var onChange: (Map<String, Long>) -> Unit = {}

    @Volatile private var loaded = false
    /** Read and moved: from here on every question has an answer. */
    internal val isReady get() = loaded && state.value.moved
    /** Has the database been read? Until then the state comes from the second file alone, which was [start]. */
    @Volatile private var reachable = false
    private var start: Map<String, Value> = emptyMap()
    private var second: Pair<Map<String, Found>, Boolean>? = null
    /** Keys that the database does not have yet; whether the second file lacks something. */
    private val dirty = HashSet<String>()
    private var behind = false
    private var before = BeforeTheMove()
    private var kept: Map<String, String> = emptyMap()
    @Volatile private var trouble = false
    private var secondWaits = false
    private var retryWaits = false
    /** What went wrong since the process began, for Diagnostika. */
    @Volatile private var failures = 0
    /** false: the file set aside has something that nobody could read, and that could not even be noted. Only under [disk]. */
    private var mayDrop = true

    /**
     * A page, or a native screen, had read [old] (null: not known, "": nothing was there) and wants [new] (null: removed). Answers
     * what the key holds now, which has changes of others in it too; null if [new] was refused, because it cannot be read or is absurdly long.
     */
    fun change(key: String, old: String?, new: String?): Value? = change(key, old, new, chosen = false)

    /** [chosen]: on a native screen. The page does not know of it before it has spoken, and must not undo it then. */
    internal fun change(key: String, old: String?, new: String?, chosen: Boolean): Value? {
        if (key !in WebKeys.ALL || new != null && (new.length > WebKeys.longest(key) || !Records.isReadable(key, new))) { report("refused", IllegalArgumentException()); return null }
        load()
        StartTrace.mark("change-readable")
        val next = synchronized(lock) {
            val was = state.value.values[key] ?: Value(0, null)
            val text = Records.changed(key, was.text, old, new, clock())
            if (text == was.text && !(chosen && !state.value.moved && key in SETTINGS)) return was          // chosen again is chosen: the page may have another one
            if (!state.value.moved) note(key, was.text, text, chosen)
            Value(was.revision + 1, text).also { put(mapOf(key to it), state.value.moved) }
        }
        StartTrace.mark("change-made")
        later(StartTrace.writesAfter, ::write)
        return next
    }

    /** Loads what a change needs, and changes nothing. In a cold process that is most of the time of the first one, for which the page stands still: a file that was just tapped is put on the recent list before it is drawn. */
    internal fun rehearse() = StartTrace.of("rehearse") { Records.isReadable(WebKeys.RECENT, REHEARSAL); Records.changed(WebKeys.RECENT, "[]", "", REHEARSAL, clock()) }

    /**
     * A page says at its start what it has: [page] by key, with the revisions it knows (0: none), null if its storage could not be read; [bad]: the texts
     * of damaged lists it has put beside. The first time that makes this store the source, in one transaction. Answers what holds from now on;
     * null: not yet, the page goes on with its own storage.
     */
    fun move(page: Map<String, Value>?, bad: Map<String, String> = emptyMap()): Map<String, Value>? {
        load()
        answer(page)?.let { return it }          // every later page: it must not wait for the disk
        synchronized(disk) {
            if (!reachable) read()
            synchronized(lock) {
                answer(page)?.let { return it }
                if (page == null || !reachable) return null
                val has = state.value.values
                val now = clock()
                var texts = Records.merged(page.texts(), has.texts(), now, before)
                for (more in listOf(bad, kept)) texts = Records.withMissing(texts, more, now)
                val next = WebKeys.ALL.associateWith { key -> Value(maxOf(has[key]?.revision ?: 0, page[key]?.revision ?: 0) + 1, texts[key]) }
                val strange = WebKeys.KEPT.mapNotNull { key -> listOfNotNull(page[key]?.text?.takeIf { !Records.isReadable(key, it) }, bad[key]).maxByOrNull { it.length }?.let { key to it } }.toMap()
                fun written() = attempt("move") { files.write(next, true, BeforeTheMove(), whole = true, strange) }
                if (!written() && !(damaged && attempt("aside") { files.setAside() } && written())) return null
                put(next, true); dirty.clear(); kept = emptyMap(); before = BeforeTheMove()
            }
        }
        later(0, ::write)
        return state.value.values
    }

    /** What a page is told once the store is the source; null: it is not yet. */
    private fun answer(page: Map<String, Value>?): Map<String, Value>? = synchronized(lock) {
        if (!state.value.moved) return null
        if (page != null) takeNewer(page, state.value.values)
        state.value.values
    }

    /** Both files lost what the page still knows, or the last seconds of it: its text is merged, never written over. */
    private fun takeNewer(page: Map<String, Value>, has: Map<String, Value>) {
        val newer = page.filter { (key, p) -> key in has && p.revision > 0 && p.revision >= has.getValue(key).revision && p.text != has.getValue(key).text }
        if (newer.isEmpty()) return
        trouble = true
        put(newer.mapValues { (key, p) -> Value(p.revision + 1, merged(key, p.text, has.getValue(key).text)) }, true)
        later(0, ::write)
    }

    /** The app goes to the background: everything to the disk now. */
    fun flush() = later(0) { write(); writeSecond() }

    /** Writes what waits; the key is on the disk now. */
    internal fun isKept(key: String): Boolean { load(); return synchronized(disk) { write(); synchronized(lock) { reachable && key !in dirty } } }

    /** May private copies that no list names be tidied away? Not in a session that healed, moved or could not write something: a list may still lack one. */
    fun mayPrune(): Boolean { load(); return synchronized(lock) { state.value.moved && !trouble } }

    /** [delete]s the private copy of a removed favourite, unless one refers to it (removed on an old page, and "undo" pressed elsewhere),
     *  the lists are not certain yet or the removal is on no disk: it could come back without its file. Pruning tidies up what is left here. */
    fun removeCopy(uri: String, delete: () -> Unit): Boolean {
        load()
        return synchronized(lock) {
            val folder = "/" + uri.substringBeforeLast('/').substringAfterLast('/') + "/"
            // asked of the text itself: a record that is not shown for some reason still has its file
            val free = state.value.moved && reachable && WebKeys.FAVOURITES !in dirty && folder !in state.value.values[WebKeys.FAVOURITES]?.text.orEmpty()
            if (free) delete()
            free
        }
    }

    /** Where every private copy that is still needed is named as /folder/: the favourites and what is about to be deleted anyway. null: nothing may be tidied away now ([mayPrune]). */
    fun namedCopies(): String? {
        if (!mayPrune()) return null
        val v = state.value.values
        return v[WebKeys.FAVOURITES]?.text.orEmpty() + JsonText.items(v[WebKeys.GONE]?.text.orEmpty()).orEmpty().joinToString("") { "/" + JsonText.string(it) + "/" }
    }

    // ---------------------------------------------------------------- Diagnostika

    /** Records by kind; [other]: settings and the pictures' index. */
    data class Counts(val favourites: Int, val recent: Int, val places: Int, val other: Int)
    /** [here]: what the screens show; [copy]: the second file, or the database if only that one lacks something; [differ]: keys that are not the same in all three. */
    class Check(val here: Counts, val copy: Counts, val differ: Int, val failures: Int)

    /** Writes what waits, reads both files again and compares them. Slow; null: this store is not the source yet, or a file cannot be read. */
    fun check(): Check? {
        load()
        synchronized(disk) {
            write(); writeSecond()
            val now = state.value
            if (!now.moved) return null
            val main = attemptTo("check") { files.read() }?.keys ?: return null
            val copy = attemptTo("check") { files.readSecond() }?.first.orEmpty()
            fun off(found: Map<String, Found>) = now.values.filter { (key, v) -> found[key]?.value != v }.keys
            val shown = if (off(copy).isEmpty() && off(main).isNotEmpty()) main else copy
            return Check(counts { now.values[it]?.text }, counts { shown[it]?.text }, (off(main) + off(copy)).size, failures)
        }
    }

    private fun counts(text: (String) -> String?): Counts {
        fun records(key: String) = text(key)?.let { WebMapper.map(key, it).count } ?: 0
        return Counts(records(WebKeys.FAVOURITES), records(WebKeys.RECENT), records(WebKeys.POSITIONS), (WebKeys.ALL - WebKeys.KEPT).count { text(it) != null })
    }

    // ---------------------------------------------------------------- reading

    internal fun load() { if (!loaded) synchronized(disk) { if (!loaded) { second = StartTrace.of("second-read") { attemptTo("second") { files.readSecond() } }; StartTrace.of("read") { read() }; loaded = true; later(0, ::dropKept) } } }
    private fun dropKept() { synchronized(disk) { if (reachable) attempt("kept") { files.dropKept() } } }

    /** The database and what the second file held at the start become the state; what was changed in between is applied to that as a difference. */
    private fun read() {
        var main = attemptTo("open") { files.read() }
        if (main == null && (damaged || files.isForeign())) main = attemptTo("aside") { files.setAside(); files.read() }
        if (main == null) try { files.close() } catch (_: Throwable) { /* opened anew the next time */ }
        if (main == null && loaded) return
        var aside: StoreFiles.Main? = null
        if (main != null && main.keys.values.any { it.value == null }) {
            val known = attempt("aside") { aside = files.readAside() } && WebKeys.ALL.all { key ->
                aside?.keys?.get(key)?.isRead != false || main.keys.getValue(key).value != null || second?.first?.get(key)?.value != null
            }
            mayDrop = known || attempt("aside") { files.keepAside() }
        }
        synchronized(lock) {
            val now = clock()
            val found = best(main, aside, now)
            val own = state.value.values.filter { (key, v) -> v != start[key] }.mapValues { (key, v) ->
                val f = found.values[key] ?: Value(0, null)
                Value(maxOf(f.revision, v.revision) + 1, Records.changed(key, f.text, start[key]?.let { it.text.orEmpty() }, v.text, now))
            }
            if (main == null) start = found.values
            else {
                reachable = true
                kept = main.kept
                before += main.before
            }
            val all = found.values + own
            state.value = Library(all, found.moved, whole = reachable)
            if (found.moved) onChange(all.mapValues { it.value.revision })
            // what 3.12 left is not touched before the page has spoken, but what was put together from a damaged file is written down
            if (main != null) dirty += if (found.moved || aside != null) all.keys.filter { main.keys.getValue(it).value != all[it] } else own.keys
            behind = all.any { (key, v) -> second?.first?.get(key)?.value != v }
            if (main != null) second = null          // read once, and as big as everything else
        }
        later(0, ::write)          // even if nothing is to be written: a file set aside may be left that nobody needs any more
    }

    private fun best(main: StoreFiles.Main?, aside: StoreFiles.Main?, now: Long): Library {
        val inSecond = second?.first.orEmpty()
        val good = if (main?.source == false) emptyMap() else WebKeys.ALL.mapNotNull { key ->          // first of all: an older version writes no digests
            val a = main?.keys?.get(key)
            val old = aside?.keys?.get(key)
            val b = inSecond[key]?.value
            if (main != null && (a?.value == null || b == null && a.value.revision > 0)) trouble = true
            val v = a?.value ?: old?.value?.takeIf { aside.source == true }          // what is whole in the file set aside counts in full
            val best = when {
                v == null -> b
                b == null || v == b -> v
                v.revision == b.revision || second?.second == false -> { trouble = true; Value(maxOf(v.revision, b.revision) + 1, merged(key, v.text, b.text)) }
                else -> if (v.revision > b.revision) v else b
            }
            val doubtful = if (a?.value != null) emptyList() else listOfNotNull(a, old.takeIf { v == null })
            best?.let { key to it.withRecordsOf(key, doubtful, now) }
        }.toMap()
        if (good.size == WebKeys.ALL.size) return Library(good, true)
        trouble = true          // and with it the move that follows: no private copy is pruned before the next start
        val doubtful = Records.withMissing(Records.merged(inSecond.readable(), main?.keys.orEmpty().readable(), now, main?.before ?: before), aside?.keys.orEmpty().readable(), now)
        return Library(WebKeys.ALL.associateWith { key -> good[key] ?: Value(listOf(inSecond, main?.keys, aside?.keys).maxOf { it?.get(key)?.value?.revision ?: 0 }, doubtful[key]) }, false)
    }

    /** A text with the digest of this very value is only a damaged copy of it: it would lend records that never were. Not decided by its revision, which may be what is damaged. */
    private fun Value.withRecordsOf(key: String, doubtful: List<Found>, now: Long): Value {
        val more = doubtful.filter { it.sum != StoreFiles.sum(key, this) }.mapNotNull { it.text }.fold(asText(key)) { texts, text -> Records.withMissing(texts, mapOf(key to text), now) }[key]
        return if (more == text) this else Value(revision + 1, more)
    }

    private fun merged(key: String, a: String?, b: String?) = Records.merged(Value(0, a).asText(key), Value(0, b).asText(key), clock())[key]

    // ---------------------------------------------------------------- writing

    private fun write() = StartTrace.of("write") { synchronized(disk) {
        if (!reachable) read()
        if (reachable) {
            writeDirty()
            if (damaged && attempt("aside") { files.setAside() }) { synchronized(lock) { dirty += WebKeys.ALL }; writeDirty() }
            dropAside()
        }
        if (!reachable || synchronized(lock) { dirty.isNotEmpty() }) retry()
        if (behind && !secondWaits) { secondWaits = true; later(SECOND_AFTER) { secondWaits = false; writeSecond() } }
    } }

    /** Each key by itself: a list that does not fit on the disk keeps nothing else from being written. */
    private fun writeDirty() {
        damaged = false
        for (key in synchronized(lock) { dirty.toList() }) {
            val (now, notes, last) = synchronized(lock) { Triple(state.value, before, dirty.size == 1) }
            val value = now.values.getValue(key)
            if (attempt("write") { files.write(mapOf(key to value), now.moved, notes, whole = now.moved && last) }) synchronized(lock) { if (state.value.values[key] == value) dirty -= key }
            if (damaged) return
        }
    }

    /** The file that was set aside goes only when both files have everything: what was just committed may still be lost with the power. */
    private fun dropAside() { if (mayDrop && reachable && synchronized(lock) { dirty.isEmpty() && !behind }) attempt("aside") { files.dropAside(state.value.values) } }

    /** Not before the move: until then the file, if there is one, is the last thing that was certain. */
    private fun writeSecond() {
        synchronized(disk) {
            val now = state.value
            if (!behind || !now.moved) return
            if (StartTrace.of("second-write") { attempt("second") { files.writeSecond(now.values, reachable) } }) { synchronized(lock) { behind = state.value !== now }; dropAside() } else retry()
        }
    }

    private fun retry() { if (!retryWaits) { retryWaits = true; later(RETRY_AFTER) { retryWaits = false; write() } } }

    // ---------------------------------------------------------------- small things

    private fun put(new: Map<String, Value>, moved: Boolean) {
        state.value = Library(state.value.values + new, moved, whole = reachable)
        dirty += new.keys
        behind = true
        if (moved) onChange(new.mapValues { it.value.revision })
    }

    /** Work done before the page has spoken: its copy does not know of it and must not undo it. */
    private fun note(key: String, was: String?, now: String?, chosen: Boolean) {
        if (key == WebKeys.RECENT) before += BeforeTheMove(removedRecent = Records.removed(was, now))
        if (key == WebKeys.FAVOURITES) before += BeforeTheMove(removedFavourites = Records.removed(was, now), renamedFavourites = Records.renamed(was, now))
        // a page that changes a setting now says the same at its next start, and may have changed it once more by then
        if (key in SETTINGS) before = BeforeTheMove(before.removedRecent, before.removedFavourites, before.renamedFavourites, if (chosen) before.settings + key else before.settings - key)
    }

    private fun Map<String, Value>.texts(): Map<String, String> = mapNotNull { (key, v) -> v.text?.let { key to it } }.toMap()
    private fun Map<String, Found>.readable(): Map<String, String> = mapNotNull { (key, f) -> f.text?.let { key to it } }.toMap()
    private fun Value.asText(key: String): Map<String, String> = if (text == null) emptyMap() else mapOf(key to text)

    /** Whether the last failure says that the database is broken. Only under [disk]. */
    private var damaged = false

    private fun <T> attemptTo(place: String, work: () -> T): T? = try { damaged = false; work() } catch (e: Throwable) { damaged = isDamage(e); trouble = true; report(place, e); null }
    private fun attempt(place: String, work: () -> Unit): Boolean = attemptTo(place) { work(); true } ?: false
    private fun report(place: String, e: Throwable) { failures++; try { onFailure(place, e) } catch (_: Throwable) { /* the report must not break the store */ } }

    companion object {
        /** What localStorage itself can hold, in UTF-16 units. */
        const val MAX_LENGTH = 5_000_000
        private val SETTINGS = WebSetting.entries.mapTo(HashSet()) { it.key }
        private const val REHEARSAL = """[{"uri":"a","name":"a.pdf","t":1}]"""
        private const val SECOND_AFTER = 2_000L
        private const val RETRY_AFTER = 30_000L

        /** One per process. `onFailure` hears where something failed and with which exception. Its message may quote the user's data: never record it. */
        fun open(context: Context, name: String = BitikDatabase.FILE, onFailure: (place: String, error: Throwable) -> Unit): LibraryStore {
            val app = context.applicationContext
            val worker = Executors.newSingleThreadScheduledExecutor { work ->
                Thread(work, "bitik-store").apply { isDaemon = true }
            }
            val files = StoreFiles(app.getDatabasePath(name), File(app.filesDir, "$name.copy"), File(app.noBackupFilesDir, "$name.aside"), { BitikDatabase.open(app, it.path) }, ::PhonePlainFile)
            return LibraryStore(files, { ms, work -> worker.schedule(work, ms, TimeUnit.MILLISECONDS) }, System::currentTimeMillis, onFailure)
                .also { store -> worker.execute { store.load(); Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) } }          // the first page waits for the reading; the writing after it waits for the page
        }
    }
}
