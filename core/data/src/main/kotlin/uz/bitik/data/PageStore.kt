package uz.bitik.data

import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * What the pages (web/store.js) and the [LibraryStore] say to each other. A page asks and waits for the answer, its script stands
 * still meanwhile, so an answer has a time limit: the work goes on after it in the order in which it was asked for ([line], one thread),
 * the page goes on with its own localStorage, and hears of the store again through [LibraryStore.onChange], for certain once that work is done.
 *
 * [wasSlow] is remembered from one start to the next: the long wait at the start of a page happens once, not every day on a phone
 * whose disk is ill. Nothing here throws.
 */
class PageStore(private val store: LibraryStore, private val line: ExecutorService, private val files: Executor, private val wasSlow: () -> Boolean, private val setSlow: (Boolean) -> Unit) {
    /** [values]: a JSON object of [revision, text] by key; null: the store is not the source (yet). [language]: what the user chose (null: nothing), [phone]: what the page takes for the phone's language. */
    class Opened(val values: String?, val language: String?, val phone: String?)

    /** The work that kept somebody waiting too long: until it is done nobody waits behind it. What was asked for after it does not count, that is only a queue. */
    @Volatile private var late: Future<*>? = null
    @Volatile private var rehearsed = false

    /**
     * The start of a page. [said]: {"lang": navigator.language, "values": {key: [revision, text]}, "bad": {key: text}}; `values` is null if the page could not
     * read its storage, a revision is 0 if it does not know which one its text is.
     */
    fun open(said: String): Opened {
        val f = JsonText.fields(said).orEmpty()
        val page = f["values"]?.let(JsonText::fields)?.mapNotNull { (key, raw) -> value(raw)?.takeIf { key in WebKeys.ALL }?.let { key to it } }?.toMap()
        val bad = JsonText.fields(f["bad"].orEmpty()).orEmpty().mapNotNull { (key, raw) -> JsonText.string(raw)?.let { key to it } }.toMap()
        val slow = wasSlow()
        // a text that would be refused as a change is not taken here either: nothing is, and the page goes on with what it has, as if it could not be read
        val fits = (page.orEmpty().entries.map { it.key to it.value.text.orEmpty() } + bad.toList()).all { (key, text) -> text.length <= WebKeys.longest(key) }
        val answer = within(if (slow) AGAIN else FIRST) { store.move(page.takeIf { fits }, bad) }
        if (answer != null && !rehearsed && StartTrace.rehearses) { rehearsed = true; line.execute(store::rehearse) }          // while the page goes on loading
        if (late == null && slow) setSlow(false) else if (late != null && !slow) setSlow(true)
        return Opened(answer?.let(::json), (answer ?: page)?.get(WebSetting.LANGUAGE.key)?.text, JsonText.string(f["lang"]))
    }

    /** A page had read [old] ("": nothing) and wants [new] (null: removed). Answers [REFUSED]; or "": taken, but nothing more is known yet; or [revision], or [revision, text] if the text is another one now. */
    fun set(key: String, old: String, new: String?): String = if (!StartTrace.answers) { line.execute { store.change(key, old, new) }; "" } else within(CHANGE) {
        val v = store.change(key, old, new)
        if (v == null) REFUSED else if (!store.library.value.moved) "" else if (v.text == new) "[${v.revision}]" else json(v)
    } ?: ""

    /** [revision, text]; "" if the store is not the source. From memory, behind nobody: a page that got no answer would show the old text until the next change. */
    fun get(key: String): String = store.library.value.takeIf { it.moved }?.values?.get(key)?.let(::json) ?: ""

    /** Work on the files, after all that was asked for before. It has a thread of its own: a page that starts meanwhile must not wait for it, or it would go on with an old list. */
    fun later(work: (LibraryStore) -> Unit) { line.execute { files.execute { work(store) } } }

    private fun <T> within(ms: Long, work: () -> T): T? {
        val early = !store.isReady
        val stuck = late?.takeUnless { it.isDone }
        val answer = line.submit(Callable(work))
        return try { answer.get(if (stuck == null) ms else 0, TimeUnit.MILLISECONDS).also { late = null } } catch (_: TimeoutException) { late = stuck ?: answer; if (early && stuck == null) line.execute(::tellAll); null } catch (_: ExecutionException) { null }
    }

    /** A page that asked again too early, while that work was still being done, was sent away once more: it asks when it is told, and is told here.
     *  Not once the store is ready, or a phone on which every answer is late would ask for ever. */
    private fun tellAll() { store.library.value.let { if (it.moved) store.onChange(it.values.mapValues { v -> v.value.revision }) } }

    private fun json(values: Map<String, Value>) = values.entries.joinToString(",", "{", "}") { JsonText.quote(it.key) + ":" + json(it.value) }
    private fun json(v: Value) = "[${v.revision},${v.text?.let(JsonText::quote) ?: "null"}]"
    private fun value(raw: String): Value? = JsonText.items(raw)?.takeIf { it.size == 2 }?.let { (revision, text) -> JsonText.string(text)?.let { Value(JsonText.long(revision) ?: 0, it) } }

    companion object {
        const val REFUSED = "no"
        /** At the start of a page, in ms. It has nothing on the screen yet, and its own localStorage to show instead: as much as a slow phone may need to make the database, no more. */
        const val FIRST = 3000L
        const val AGAIN = 300L
        private const val CHANGE = 1000L
    }
}
