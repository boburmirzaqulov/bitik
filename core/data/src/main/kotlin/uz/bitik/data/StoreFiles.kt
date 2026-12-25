package uz.bitik.data

import android.database.sqlite.SQLiteDatabaseCorruptException
import uz.bitik.rules.BeforeTheMove
import java.io.File
import java.io.FileOutputStream

/** One key's text (null: there is none) and how many times it has been changed. */
data class Value(val revision: Long, val text: String?)

/** What a file says about a key. [value] only if its digest is right; [text] is what could be read, right or not. */
internal class Found(val value: Value?, val text: String?)

/**
 * The two files of [LibraryStore], and the one that was set aside: how they are read and written, no decisions. Every value
 * stands in both with its revision and a digest over key, revision and text, because SQLite notices few of the bits that flip
 * (measured: half of them gave a wrong text without an error). Blocking, not thread-safe; everything throws.
 *
 * [step] is told of every stage of writing just before it: there the tests stop the clock and look at the files as a killed process leaves them.
 */
internal class StoreFiles(
    private val main: File, private val second: File, private val aside: File,
    private val open: (File) -> BitikDatabase, private val step: (String) -> Unit = {},
) {
    /** [source]: null: the database does not say; true: it is the source; false: a page has to speak first ([ASK_THE_PAGE], or an older version has written since). */
    class Main(val keys: Map<String, Found>, val source: Boolean?, val before: BeforeTheMove, val kept: Map<String, String>)

    private var database: BitikDatabase? = null
    private var lastSnapshot = 0L
    private val dao get() = (database ?: open(main).also { database = it }).mirror()

    fun close() { val d = database; database = null; d?.close() }

    fun read(): Main {
        val facts = dao.facts().associate { it.name to it.value }
        lastSnapshot = facts[MirrorStore.LAST_SNAPSHOT] ?: 0
        val keys = WebKeys.ALL.associateWith { key ->
            val text = dao.load(key)?.original()
            Found(facts["rev:$key"]?.let { Value(it, text) }?.takeIf { facts["sum:$key"] == sum(key, it) }, text)
        }
        val kept = WebKeys.KEPT.mapNotNull { key -> dao.load(key + MirrorStore.BESIDE)?.let { key to it.original() } }.toMap()
        return Main(keys, facts[SOURCE]?.let { it == lastSnapshot }, before(dao.load(BEFORE)?.original()), kept)
    }

    /** All or nothing. [before] is there only until the page has spoken; after that nothing beside the lists is needed any more. */
    fun write(values: Map<String, Value>, isSource: Boolean, before: BeforeTheMove) {
        val changes = values.map { (key, v) -> ContentChange.between(key, dao.load(key), v.text?.let { content(key, it) }) } +
            if (isSource) (WebKeys.KEPT.map { it + MirrorStore.BESIDE } + BEFORE).map { ContentChange(it, null) } else listOf(ContentChange(BEFORE, ValueRow(BEFORE, text(before), false)))
        val facts = values.flatMap { (key, v) -> listOf(InfoRow("rev:$key", v.revision), InfoRow("sum:$key", sum(key, v))) }
        step("begin")
        dao.writeAll(changes.filterNotNull(), facts + InfoRow(SOURCE, if (isSource) lastSnapshot else ASK_THE_PAGE), step)
        step("committed")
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
     * goes last, so whoever is interrupted here finds it damaged again and goes on. One that is there already has not been
     * used up yet and is the fuller one: the new one was only being filled from it.
     */
    fun setAside() {
        try { close() } catch (_: Throwable) { /* it is broken */ }
        val used = File(aside, main.name).exists()
        aside.mkdirs()
        for (end in listOf("-wal", "-shm", "-journal", "")) {
            val f = File(main.path + end)
            step("aside$end")
            if (f.exists()) check(if (used) f.delete() else f.renameTo(File(aside, f.name))) { "aside" }
        }
        lastSnapshot = 0
    }

    /** The texts in the file that was set aside, as far as each can be read. */
    fun readAside(): Map<String, String> {
        val file = File(aside, main.name)
        if (!file.exists()) return emptyMap()
        val db = open(file)
        try {
            return WebKeys.ALL.mapNotNull { key -> try { db.mirror().load(key)?.let { key to it.original() } } catch (_: Exception) { null } }.toMap()
        } finally { db.close() }
    }

    /** The file that was set aside goes once the new one, read back, holds [values]. */
    fun dropAside(values: Map<String, Value>) {
        if (!aside.exists()) return
        val now = read().keys
        if (values.all { (key, v) -> now.getValue(key).value == v || (v.text != null && content(key, v.text) == null) }) aside.deleteRecursively()
    }

    private companion object {
        const val SOURCE = "source"
        const val ASK_THE_PAGE = -1L
        const val BEFORE = "#before"
        const val TOGETHER = "1 together"

        fun sum(key: String, v: Value): Long = digest("$key ${v.revision} " + if (v.text == null) "" else "=" + v.text).toULong(16).toLong()

        fun text(b: BeforeTheMove) = listOf(b.removedRecent, b.removedFavourites, b.renamedFavourites).joinToString(",", "[", "]") { set -> set.joinToString(",", "[", "]") { JsonText.quote(it as String) } }
        fun before(text: String?): BeforeTheMove {
            val sets = JsonText.items(text.orEmpty()).orEmpty().map { set -> JsonText.items(set).orEmpty().mapNotNullTo(HashSet<Any>(), JsonText::string) }
            return if (sets.size == 3) BeforeTheMove(sets[0], sets[1], sets[2]) else BeforeTheMove()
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
