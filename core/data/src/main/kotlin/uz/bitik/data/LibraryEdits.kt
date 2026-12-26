package uz.bitik.data

import uz.bitik.rules.Favourite
import uz.bitik.rules.ownCopyAddress
import uz.bitik.rules.ownCopyFolder

/**
 * What a native screen changes in the [LibraryStore]. The records are the page's own JSON (web/index.html reads them too), so what this version
 * does not know in a record stays in it. Each change is a difference from the text that was just read, as a page's is: what somebody else did meanwhile stays.
 *
 * Every answer is about the store afterwards, not about the call: false where the record is not as it was wanted, usually because the store
 * refused the text. The state shows then what is stored. May wait for the disk at the first call.
 */
class LibraryEdits(private val store: LibraryStore) {
    /** A favourite that was taken off, with the place it had: enough to put it back as it was. */
    class Removed internal constructor(internal val record: String, internal val index: Int, val uri: String)

    /** Before all others. One with the same address goes: it is the same file. */
    fun addFavourite(f: Favourite): Boolean {
        val fields = listOf(
            "id" to f.id?.let(JsonText::quote), "uri" to JsonText.quote(f.uri), "src" to JsonText.quote(f.src.orEmpty()), "name" to JsonText.quote(f.name), "mime" to JsonText.quote(f.mime),
            "size" to f.size?.toString(), "t" to f.addedAt.toString(), "copied" to f.copied.toString(), "title" to f.title?.let(JsonText::quote),
        )
        val record = fields.filter { it.second != null }.joinToString(",", "{", "}") { "\"${it.first}\":${it.second}" }
        return edit(WebKeys.FAVOURITES) { list -> listOf(record) + list.filter { uriOf(it) != f.uri } }?.any { idOf(it) == f.id && uriOf(it) == f.uri } == true
    }

    /** [title] null: it goes by the file's name again. */
    fun renameFavourite(f: Favourite, title: String?): Boolean {
        val quoted = title?.let(JsonText::quote)
        val now = edit(WebKeys.FAVOURITES) { list -> list.map { if (it.isOf(f)) withField(it, "title", quoted) else it } } ?: return false
        return now.filter { it.isOf(f) }.all { JsonText.string(JsonText.fields(it)?.get("title")) == title }          // none: somebody has taken it off, and there is nothing to say
    }

    /** null: refused. [NONE]: it is not there any more. */
    fun removeFavourite(f: Favourite): Removed? {
        val list = records(WebKeys.FAVOURITES)
        val at = list.indexOfFirst { it.isOf(f) }
        if (at < 0) return NONE
        val record = list[at]
        return Removed(record, at, uriOf(record).orEmpty()).takeIf { edit(WebKeys.FAVOURITES) { l -> l.filter { it != record } }?.none { it == record } == true }          // of two with one id, which only damaged data have, the other one stays
    }

    /** Taken off by a page, which says what it took ([record], its JSON) and from where. null: that is no favourite. */
    fun removedByPage(record: String, index: Int): Removed? = uriOf(record)?.takeIf { it.isNotEmpty() }?.let { Removed(record, index.coerceAtLeast(0), it) }

    /** Where it was, unless the file is a favourite again already. */
    fun restoreFavourite(r: Removed): Boolean = edit(WebKeys.FAVOURITES) { list ->
        if (list.any { uriOf(it) == r.uri }) list else list.toMutableList().apply { add(minOf(r.index, size), r.record) }
    }?.any { uriOf(it) == r.uri } == true

    fun forgetRecent(uri: String): Boolean = edit(WebKeys.RECENT) { list -> list.filter { uriOf(it) != uri } }?.none { uriOf(it) == uri } == true

    /** [value] null: as if it had never been touched. */
    fun set(setting: WebSetting, value: String?): Boolean = change(setting.key, value) == value

    /** Writes what waits; false: this one could not be written. */
    fun isKept(setting: WebSetting): Boolean = store.isKept(setting.key)

    /** Out of the index; answers the ids of their files, which nobody names any more. */
    fun dropPictures(keys: Collection<String>): List<String> {
        val gone = keys.toHashSet()
        val had = store.library.value.thumbnails.filterKeys { it in gone }
        if (had.isEmpty()) return emptyList()
        val rest = JsonText.members(text(WebKeys.THUMBNAILS)).orEmpty().filter { it.name !in gone }
        change(WebKeys.THUMBNAILS, if (rest.isEmpty()) null else rest.joinToString(",", "{", "}") { JsonText.quote(it.name) + ":" + it.raw })
        val left = store.library.value.thumbnails.values.mapTo(HashSet()) { it.id }
        return had.values.map { it.id }.filter { it !in left }
    }

    fun forgetPictures() { change(WebKeys.THUMBNAILS, null) }

    /** The folders of own copies whose favourite was taken off and that are still there: an undo may bring them back, the next start deletes them. */
    val goneCopies: List<String> get() = JsonText.items(text(WebKeys.GONE)).orEmpty().mapNotNull(JsonText::string).filter { ownCopyFolder(ownCopyAddress(it)) == it }          // what is none must not become a path

    fun setCopyGone(folder: String, gone: Boolean) {
        val ids = goneCopies - folder + if (gone) listOf(folder) else emptyList()
        change(WebKeys.GONE, if (ids.isEmpty()) null else ids.joinToString(",", "[", "]", transform = JsonText::quote))
    }

    // ----------------------------------------------------------------

    private fun text(key: String): String { store.load(); return store.library.value.values[key]?.text.orEmpty() }
    private fun records(key: String): List<String> = JsonText.readable(text(key), '[').map { it.raw }

    /** What the key holds afterwards; what it held if the change was refused. */
    private fun change(key: String, new: String?): String? { val old = text(key); return (store.change(key, old, new, chosen = true) ?: return old.ifEmpty { null }).text }

    private fun edit(key: String, by: (List<String>) -> List<String>): List<String>? {
        val old = text(key)
        val was = records(key)
        val now = by(was)
        if (now == was) return was
        return JsonText.readable((store.change(key, old, now.joinToString(",", "[", "]")) ?: return null).text.orEmpty(), '[').map { it.raw }
    }

    private fun field(record: String, name: String) = JsonText.string(JsonText.fields(record)?.get(name))
    private fun uriOf(record: String) = field(record, "uri")
    private fun idOf(record: String) = field(record, "id")
    /** Known by its id; one that has none by its address. */
    private fun String.isOf(f: Favourite) = if (f.id != null) idOf(this) == f.id else uriOf(this) == f.uri

    private fun withField(record: String, name: String, value: String?): String =
        (JsonText.fields(record).orEmpty() - name + if (value == null) emptyMap() else mapOf(name to value)).entries.joinToString(",", "{", "}") { JsonText.quote(it.key) + ":" + it.value }

    companion object {
        val NONE = Removed("", 0, "")
    }
}
