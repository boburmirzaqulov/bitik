package uz.bitik.data

import android.database.sqlite.SQLiteDatabaseCorruptException
import uz.bitik.rules.BeforeTheMove
import java.io.File
import java.io.FileOutputStream

/** One key's text (null: there is none) and how many times it has been changed. */
data class Value(val revision: Long, val text: String?)

/** What a file says about a key. [value] only if its digest is right; [text] is what could be read, right or not; [sum] the digest as it stands there.
 *  [isRead] false: the file could not be read here, so nobody knows what it has. */
internal class Found(val value: Value?, val text: String?, val sum: Long? = null, val isRead: Boolean = true)

/**
 * The two files of [LibraryStore], and the one that was set aside: how they are read and written, no decisions. Every value
 * stands in both with its revision and a digest over key, revision and text, because SQLite notices few of the bits that flip
 * (measured: half of them gave a wrong text without an error). Blocking, not thread-safe; everything throws.
 *
 * [step] is told of every stage of writing just before it: there the tests stop the clock and look at the files as a killed process leaves them.
 */
internal class StoreFiles(
    private val main: File, private val second: File, private val aside: File,
    private val open: (File) -> BitikDatabase, private val plain: (File) -> PlainFile, private val clock: () -> Long = System::currentTimeMillis, private val step: (String) -> Unit = {},
) {
    /** [source]: null: the database does not say; true: it is the source; false: a page has to speak first ([ASK_THE_PAGE], or an older version has written since). */
    class Main(val keys: Map<String, Found>, val source: Boolean?, val before: BeforeTheMove, val kept: Map<String, String>, val snapshot: Long)

    private var database: BitikDatabase? = null
    private var lastSnapshot = 0L
    /** Texts of a page that this version could not read, by key, and when they were put away ([write]). */
    private var unread: Map<String, Long> = emptyMap()
    private val dao get() = (database ?: open(main).also { database = it }).mirror()

    fun close() { val d = database; database = null; d?.close() }

    fun read(): Main {
        val facts = dao.facts().associate { it.name to it.value }
        val main = read(facts) { key -> dao.load(key)?.original() }
        lastSnapshot = main.snapshot
        unread = WebKeys.KEPT.mapNotNull { key -> facts["unread:$key"]?.takeIf { it > 0 }?.let { key to it } }.toMap()
        return main
    }

    private fun read(facts: Map<String, Long>, load: (key: String) -> String?): Main {
        val snapshot = facts[LAST_SNAPSHOT] ?: 0
        val source = facts[SOURCE]?.let { it == snapshot }
        val keys = WebKeys.ALL.associateWith { key ->
            val text = load(key); val sum = facts["sum:$key"]; val revision = facts["rev:$key"]
            // a file that once had every key, and knows nothing of this one: a later version of the app has added it
            if (source == true && facts[WHOLE] == 1L && text == null && sum == null && revision == null) Found(Value(0, null), null)
            else Found(revision?.let { Value(it, text) }?.takeIf { sum == sum(key, it) }, text, sum)
        }
        val kept = WebKeys.KEPT.mapNotNull { key -> load(key + BESIDE)?.let { key to it } }.toMap()
        return Main(keys, source, before(load(BEFORE)), kept, snapshot)
    }

    /**
     * All or nothing. [before] is there only until the page has spoken; after that nothing beside the lists is needed any more.
     * [whole]: with this the file has every key. [strange]: what a page had under a key and could not be read, not all of it at least:
     * put away as it is for a month, a later version may make something of it.
     */
    fun write(values: Map<String, Value>, isSource: Boolean, before: BeforeTheMove, whole: Boolean, strange: Map<String, String> = emptyMap()) {
        val changes = values.map { (key, v) -> ContentChange.between(key, dao.load(key), v.text?.let { content(key, it) }) } +
            (if (isSource) (WebKeys.KEPT.map { it + BESIDE } + BEFORE).map { ContentChange(it, null) } else listOf(ContentChange(BEFORE, ValueRow(BEFORE, text(before), false)))) +
            strange.map { (key, text) -> StoredText.of(text.take(WebKeys.MAX_TEXT)).let { ContentChange(key + UNREAD, ValueRow(key + UNREAD, it.stored, it.quoted)) } }
        val facts = values.flatMap { (key, v) -> listOf(InfoRow("rev:$key", v.revision), InfoRow("sum:$key", sum(key, v))) } +
            (if (whole) listOf(InfoRow(WHOLE, 1)) else emptyList()) + strange.keys.map { InfoRow("unread:$it", clock()) }
        step("begin")
        dao.writeAll(changes.filterNotNull(), facts + InfoRow(SOURCE, if (isSource) lastSnapshot else ASK_THE_PAGE), step)
        step("committed")
        unread = unread + strange.mapValues { clock() }
    }

    /** null if the text fits neither into rows nor beside them: then only the second file has it, and the digest here says that something is missing. */
    private fun content(key: String, text: String) = WebMapper.map(key, text).takeIf { (it.text?.stored?.length ?: 0) <= WebKeys.MAX_TEXT }

    // ---- the second file: a line for every key, so that damage stays in its line

    /** What is in it, by key, and whether it was written with the database at hand; null if there is none. */
    fun readSecond(): Pair<Map<String, Found>, Boolean>? {
        if (!second.exists()) return null
        val lines = second.readText().split('\n')
        return lines.drop(1).mapNotNull { line ->
            val f = line.split('\t', limit = 4)
            if (f.size < 4 || f[0] !in WebKeys.ALL) return@mapNotNull null
            val text = JsonText.string(f[3])
            f[0] to Found(f[1].toLongOrNull()?.let { Value(it, text) }?.takeIf { f[2] == sum(f[0], it).toString() }, text)
        }.toMap() to (lines[0] == TOGETHER)
    }

    fun writeSecond(values: Map<String, Value>, together: Boolean) {
        val lines = values.map { (key, v) -> "$key\t${v.revision}\t${sum(key, v)}\t${v.text?.let(JsonText::quote) ?: "-"}\n" }
        val new = File(second.path + ".new")
        step("new")
        FileOutputStream(new).use { out ->
            out.write(((if (together) TOGETHER else "1 alone") + "\n").toByteArray())
            for (line in lines) { step("line"); out.write(line.toByteArray()) }
            step("sync")
            out.fd.sync()          // without it the new name can reach the disk before the bytes
        }
        step("rename")
        check(new.renameTo(second)) { "rename" }
        step("renamed")
    }

    // ---- a damaged database

    /**
     * Puts the damaged file away, out of the backup because it holds file names. The log goes with it: it has the newest rows. The file itself
     * goes last, so whoever is interrupted here finds it damaged again and goes on. One that is there already is
     * usually the fuller one, because the new one was only being filled from it; if not, it makes room. Fuller is not newer: what
     * the file that has to go here knows for certain is remembered ([readAside]).
     */
    fun setAside() {
        try { close() } catch (_: Throwable) { /* it is broken */ }
        if (File(aside, main.name).exists() && hasAllOfAside()) retire()
        val used = File(aside, main.name).exists()
        if (used) newer = try { readPlain(main).keys.filterValues { it.value != null } } catch (_: Exception) { newer }
        aside.mkdirs()
        for (end in listOf("-wal", "-shm", "-journal", "")) {
            val f = File(main.path + end)
            step("aside$end")
            if (f.exists()) check(if (used) f.delete() else f.renameTo(File(aside, f.name))) { "aside" }
        }
        lastSnapshot = 0
    }

    private var newer: Map<String, Found> = emptyMap()

    /** The file that was set aside, as far as it can be read; null if there is none. */
    fun readAside(): Main? = File(aside, main.name).takeIf { it.exists() }?.let(::readPlain)?.run {
        Main(keys.mapValues { (key, f) -> newer[key]?.takeIf { it.value!!.revision > (f.value?.revision ?: -1) } ?: f }, source, before, kept, snapshot)
    }

    /** Without Room, and each key by itself: neither a table that is not Room's nor a broken page keeps the others from being read. */
    private fun readPlain(file: File): Main {
        fun <T> orNull(read: () -> T): T? = try { read() } catch (_: Exception) { null }
        val db = try { plain(file) } catch (e: Exception) { if (isDamage(e)) null else throw e }
        db.use {
            fun rows(sql: String) = checkNotNull(db).rows(sql)
            val unread = HashSet<String>()
            val facts = orNull { rows("SELECT name, value FROM mirror_info") }.orEmpty().mapNotNull { (name, value) -> value?.toLongOrNull()?.let { name.orEmpty() to it } }.toMap()
            val main = read(facts) { key ->
                try {
                    rows("SELECT text, quoted FROM web_value WHERE `key` = '$key'").firstOrNull()?.let { (text, quoted) ->
                        if (text != null) StoredText(quoted == "1", text).text()
                        else when (key) {
                            WebKeys.RECENT -> Rows.list(rows("SELECT json FROM recent_file ORDER BY rowid")) { it[0]!! }          // written whole, in their order
                            WebKeys.FAVOURITES -> Rows.list(rows("SELECT json FROM favourite ORDER BY rowid")) { it[0]!! }
                            WebKeys.POSITIONS -> Rows.obj(rows("SELECT fileKey, json FROM reading_position ORDER BY ord"), { it[0]!! }) { it[1]!! }
                            WebKeys.THUMBNAILS -> Rows.obj(rows("SELECT fileKey, json FROM thumbnail ORDER BY ord"), { it[0]!! }) { it[1]!! }
                            else -> error("no content")
                        }
                    }
                } catch (_: Exception) { unread += key; null }
            }
            return Main(main.keys.mapValues { (key, f) -> if (key in unread) Found(null, null, f.sum, isRead = false) else f }, main.source, main.before, main.kept, main.snapshot)
        }
    }

    /**
     * Room could not use the file, and SQLite did not call it damaged: are its tables not the ones Room needs? Asked of the file itself: the
     * exception would not tell, Room has the same one for a file that is quite whole ("cannot access database on the main thread"). false also if
     * the file cannot be looked at now, and for an older version, whose migration may pass the next time.
     */
    fun isForeign(): Boolean = try {
        plain(main).use { db ->
            fun columns(table: String) = db.rows("PRAGMA table_info(`$table`)").mapTo(HashSet()) { it[1] }
            val version = db.rows("PRAGMA user_version").single()[0]!!.toInt()
            val room = columns("room_master_table")
            when {
                version !in 0..BitikDatabase.VERSION -> true
                version in 1 until BitikDatabase.VERSION -> false
                version == 0 && BitikDatabase.TABLES.keys.all { columns(it).isEmpty() } -> false          // killed while it was being made
                BitikDatabase.TABLES.any { (table, needed) -> columns(table) != needed } -> true
                version == 0 || room.isEmpty() -> false          // Room looks at the tables and writes this itself
                else -> room != setOf("id", "identity_hash") || db.rows("SELECT identity_hash FROM room_master_table WHERE id = 42") != listOf(listOf(BitikDatabase.IDENTITY))
            }
        }
    } catch (_: Exception) { false }

    /** What the file set aside has is not all known: it is never deleted. A mark beside it, because later nobody will read it again. */
    fun keepAside() { File(aside, KEEP).createNewFile() }

    /** Nobody needs the file that was set aside any more. It is deleted, unless it may have something that nobody could read or is a newer app's. */
    private fun retire() {
        val file = File(aside, main.name)
        val newer = file.exists() && try { plain(file).use { it.rows("PRAGMA user_version").single()[0]!!.toInt() > BitikDatabase.VERSION } } catch (e: Exception) { !isDamage(e) }
        if (!newer && !File(aside, KEEP).exists()) { aside.deleteRecursively(); return }
        val kept = File(aside.path + ".kept")          // one, the last
        kept.deleteRecursively()
        aside.setLastModified(clock())          // its month begins now
        check(aside.renameTo(kept)) { "kept" }
    }

    /** What was kept because nobody could read it is full of file names: a month, as for the copies of lost favourites (FavCopies). */
    fun dropKept() {
        val kept = File(aside.path + ".kept")
        if (kept.lastModified() in 1 until clock() - MONTH) kept.deleteRecursively()
        val old = unread.filterValues { it < clock() - MONTH }.keys
        if (old.isNotEmpty()) dao.writeAll(old.map { ContentChange(it + UNREAD, null) }, old.map { InfoRow("unread:$it", 0) }) {}
        unread = unread - old
    }

    /** Has the present file, whole, all that can be read in the one set aside earlier? Then it is the fuller one, although it is broken now. */
    private fun hasAllOfAside(): Boolean = try {
        val now = readPlain(main).keys; val old = checkNotNull(readAside()).keys
        WebKeys.ALL.all { now.getValue(it).value != null || old.getValue(it).text == null }
    } catch (_: Exception) { false }

    /** The file that was set aside goes once the new one, read back, holds [values]. */
    fun dropAside(values: Map<String, Value>) {
        if (!aside.exists()) return
        val now = read().keys
        if (values.all { (key, v) -> now.getValue(key).value == v || (v.text != null && content(key, v.text) == null) }) retire()
    }

    companion object {
        private const val SOURCE = "source"
        private const val WHOLE = "whole"
        private const val KEEP = "keep"
        private const val MONTH = 30 * 24 * 3600 * 1000L
        private const val ASK_THE_PAGE = -1L
        private const val BEFORE = "#before"
        const val UNREAD = "#unread"
        /** Written by 3.11 and 3.12, whose database only followed the page: when a page last sent everything it had, */
        const val LAST_SNAPSHOT = "lastSnapshot"
        /** and, added to a list's key, the last whole text of a list that was damaged or lost since. */
        const val BESIDE = "#kept"
        private const val TOGETHER = "1 together"

        fun sum(key: String, v: Value): Long = digest("$key ${v.revision} " + if (v.text == null) "" else "=" + v.text).toULong(16).toLong()

        private fun text(b: BeforeTheMove) = listOf(b.removedRecent, b.removedFavourites, b.renamedFavourites, b.settings).joinToString(",", "[", "]") { set -> set.joinToString(",", "[", "]") { JsonText.quote(it as String) } }
        private fun before(text: String?): BeforeTheMove {
            val sets = JsonText.items(text.orEmpty()).orEmpty().map { set -> JsonText.items(set).orEmpty().mapNotNullTo(HashSet<Any>(), JsonText::string) }
            return if (sets.size >= 3) BeforeTheMove(sets[0], sets[1], sets[2], sets.getOrNull(3).orEmpty().mapTo(HashSet()) { it as String }) else BeforeTheMove()          // 3.13 wrote three
        }
    }
}

private val CODE = Regex("code:? (\\d+)")

/**
 * Does SQLite say that the file itself is broken (SQLITE_CORRUPT 11, SQLITE_NOTADB 26)? Android has one exception for both, the driver
 * of the tests only the number. A full disk, a failing read, a locked or unopenable file are not damage: those pass.
 */
internal fun isDamage(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(8).any { x ->
    x is SQLiteDatabaseCorruptException || CODE.find(x.message.orEmpty())?.let { it.groupValues[1].toInt() and 0xff in setOf(11, 26) } == true
}
