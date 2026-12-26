package uz.bitik.data

import java.io.File

/**
 * The store's folder on a phone, and one process after another over it. Nothing runs by itself: [run] does the waiting work, [ms] later at the latest.
 * [kill] forgets the process without closing anything; [copy] is the folder as a process killed at this moment leaves it.
 */
internal class Pocket(val dir: File, private val plain: (File) -> PlainFile, private val open: (File) -> BitikDatabase) {
    val main = File(dir, "bitik.db"); val second = File(dir, "bitik.db.copy"); val aside = File(dir, "aside"); val asideKept = File(dir, "aside.kept")
    var now = 1_766_500_000_000L
    var failed = ArrayList<String>()
    /** Called before every stage of writing, and before the database is opened ("open"); what it throws is what the disk says. */
    var onStep: (String) -> Unit = {}
    private val waiting = ArrayList<Pair<Long, () -> Unit>>()
    private var files: StoreFiles? = null
    lateinit var store: LibraryStore

    fun start(): Pocket {
        kill()
        failed = ArrayList()
        val f = StoreFiles(main, second, aside, { if (it == main) onStep("open"); open(it) }, plain, { now }, { onStep(it) })
        files = f
        store = LibraryStore(f, { ms, work -> synchronized(waiting) { waiting += (now + ms) to work } }, { now }) { place, e -> synchronized(failed) { failed += "$place ${e.message?.take(120)}" } }
        store.load()
        return this
    }

    /** SQLite on a phone recovers what a killed process leaves; here the handles have to go too, but the files were copied before if they matter. */
    fun kill() { files?.close(); files = null; waiting.clear() }

    fun run(ms: Long = 0) {
        val end = now + ms
        while (true) {
            val next = synchronized(waiting) { waiting.filter { it.first <= end }.minByOrNull { it.first }?.also { waiting -= it } } ?: break
            now = maxOf(now, next.first)
            next.second()
        }
        now = end
    }

    fun copy(to: File): Pocket { to.deleteRecursively(); dir.copyRecursively(to); return Pocket(to, plain, open).also { it.now = now } }

    fun text(key: String) = store.library.value.values[key]?.text
    fun texts(): Map<String, String?> = WebKeys.ALL.associateWith(::text)
    fun moved() = store.library.value.moved

    /** What somebody does who has just read the key. */
    fun set(key: String, text: String?) = store.change(key, text(key).orEmpty(), text)

    companion object {
        fun page(vararg values: Pair<String, String>) = values.associate { (key, text) -> key to Value(0, text) }
        fun fav(uri: String, t: Long, title: String? = null, name: String = "a.pdf") =
            """{"id":"f$uri","uri":"content://$uri","name":"$name","size":1,"t":$t""" + (if (title == null) "" else ""","title":"$title"""") + "}"
        fun list(vararg records: String) = records.joinToString(",", "[", "]")
    }
}
