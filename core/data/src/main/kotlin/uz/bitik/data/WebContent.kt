package uz.bitik.data

import uz.bitik.rules.extensionOf
import uz.bitik.rules.foldForSearch

/** The localStorage keys that are kept here: these and no others, the same list as KEYS in web/store.js (the tests compare them). */
internal object WebKeys {
    const val RECENT = "bitik.recent.v1"
    const val FAVOURITES = "bitik.fav.v1"
    const val POSITIONS = "bitik.pos.v1"
    const val THUMBNAILS = "bitik.thumbs.v1"
    /** The folders of private copies whose favourite was taken off and that are not deleted yet: a list of ids (GKEY in web/index.html). */
    const val GONE = "bitik.fav.gone"

    val ALL: Set<String> = setOf(RECENT, FAVOURITES, POSITIONS, THUMBNAILS, GONE) + WebSetting.entries.map { it.key }

    /** What only the user can make again: these are never given up for a text that cannot be read. The pictures can be drawn again. */
    val KEPT: Set<String> = setOf(RECENT, FAVOURITES, POSITIONS)

    /**
     * The longest text that goes into one row, in UTF-16 units: 1 MB. At 3 bytes a unit in UTF-8 it still fits into the 2 MB in which
     * Android reads a row. A list may be longer, up to LibraryStore.MAX_LENGTH: its records have rows of their own.
     */
    const val MAX_TEXT = 512 * 1024

    /** What is taken from a page, in UTF-16 units. A list: what localStorage itself can hold. A setting is a word or a number. */
    fun longest(key: String) = if (key in KEPT || key == THUMBNAILS || key == GONE) LibraryStore.MAX_LENGTH else MAX_SETTING
    const val MAX_SETTING = 1000
}

/** The rows of one typed key. */
internal sealed interface Rows {
    data class Recent(val rows: List<RecentRow>) : Rows
    data class Favourites(val rows: List<FavouriteRow>) : Rows
    data class Positions(val rows: List<PositionRow>) : Rows
    data class Thumbnails(val rows: List<ThumbnailRow>) : Rows

    val count: Int
        get() = when (this) { is Recent -> rows.size; is Favourites -> rows.size; is Positions -> rows.size; is Thumbnails -> rows.size }

    /** The text the page would have written for these rows. */
    fun text(): String = when (this) {
        is Recent -> list(rows) { it.json }
        is Favourites -> list(rows) { it.json }
        is Positions -> obj(rows, { it.fileKey }, { it.json })
        is Thumbnails -> obj(rows, { it.fileKey }, { it.json })
    }

    companion object {
        fun <R> list(rows: List<R>, json: (R) -> String) = rows.joinToString(",", "[", "]") { json(it) }
        fun <R> obj(rows: List<R>, key: (R) -> String, json: (R) -> String) =
            rows.joinToString(",", "{", "}") { JsonText.quote(key(it)) + ":" + json(it) }
    }
}

/**
 * Characters that SQLite would not give back. It keeps UTF-8, which has no halves of characters (JavaScript has: a title
 * cut at 80 can end with one); a zero ends a text for some of its functions; it reads U+FFFE and U+FFFF, which are no
 * characters, back as the replacement sign; and it takes a byte order mark away from the start of a text that it is
 * given in UTF-16, which is how Android gives it.
 */
private fun isLost(s: String, i: Int) = when (s[i]) {
    '\u0000', '\uFFFE', '\uFFFF' -> true
    '\uFEFF' -> i == 0
    else -> JsonText.isHalf(s, i)
}

/** A text in the form in which the database keeps it. */
internal data class StoredText(val quoted: Boolean, val stored: String) {
    fun text(): String = if (quoted) checkNotNull(JsonText.string(stored)) { "stored text" } else stored

    companion object {
        fun of(text: String): StoredText {
            val quoted = text.indices.any { isLost(text, it) }
            // JSON.stringify, and so quote(), escapes the zero and the halves, but not the other two
            return StoredText(quoted, if (quoted) JsonText.quote(text).replace("\uFFFE", "\\ufffe").replace("\uFFFF", "\\uffff") else text)
        }
    }
}

/** Everything the database holds for one localStorage key. [text] is null when the rows give the text back by themselves. */
internal data class WebContent(val key: String, val rows: Rows?, val text: StoredText?) {
    /** The value of the key, character for character. */
    fun original(): String = text?.text() ?: checkNotNull(rows) { "no content" }.text()

    /** Records of a typed key, 1 for any other. Counted in the text where that is kept: not every record in it has a row then. */
    val count: Int get() = when {
        rows == null -> 1
        text == null -> rows.count
        else -> text.text().let { t -> if (rows is Rows.Recent || rows is Rows.Favourites) JsonText.items(t)?.size else JsonText.fields(t)?.size } ?: 0
    }
}

/**
 * From the text of a localStorage key to what the database keeps, without Android and without Room.
 * Whatever the text is, WebContent.original() gives it back: the rows are compared with the text right here, and where
 * they fall short (broken JSON, spaces between the records, a name twice in an object, a record of absurd size) the text
 * itself is kept beside them.
 */
internal object WebMapper {
    /** Far above anything the page writes (its lists are cut at 40, 150 and 80; favourites are added one by one by hand). */
    const val MAX_ROWS = 5000
    const val MAX_JSON = 100_000
    const val MAX_FIELD = 8192

    fun map(key: String, text: String): WebContent {
        val rows: Rows = when (key) {
            WebKeys.RECENT -> Rows.Recent(list(text, ::recent))
            WebKeys.FAVOURITES -> Rows.Favourites(list(text, ::favourite))
            WebKeys.POSITIONS -> Rows.Positions(byKey(text, ::position))
            WebKeys.THUMBNAILS -> Rows.Thumbnails(byKey(text, ::thumbnail))
            else -> return WebContent(key, null, StoredText.of(text))
        }
        return WebContent(key, rows, if (rows.text() == text) null else StoredText.of(text))
    }

    /** Is this text of a typed key a list with something in it, all of it readable? The same question as stored() in web/index.html. */
    fun isWhole(key: String, text: String, orEmpty: Boolean = false): Boolean {
        val good = if (key == WebKeys.POSITIONS || key == WebKeys.THUMBNAILS) JsonText.members(text)?.map { it.raw.startsWith("{") }
            else JsonText.items(text)?.map { !JsonText.string(fieldsOf(it)["uri"]).isNullOrEmpty() }
        return good != null && good.all { it } && (orEmpty || good.isNotEmpty())
    }

    private fun <R> list(text: String, row: (Int, String) -> R): List<R> =
        JsonText.items(text).orEmpty().take(MAX_ROWS).mapIndexed { i, raw -> row(i, raw) }

    private fun <R> byKey(text: String, row: (String, Int, String) -> R): List<R> {
        // as in JSON.parse: a repeated name keeps its first place and its last value
        val byName = LinkedHashMap<String, String>()
        for (m in JsonText.members(text).orEmpty()) byName[m.name] = m.raw
        // a name that SQLite would change gets no row: it could turn into the name of another file
        return byName.entries.asSequence().filter { it.key.length <= MAX_FIELD && storable(it.key) == it.key }.take(MAX_ROWS)
            .mapIndexed { i, (name, raw) -> row(name, i, raw) }.toList()
    }

    private fun recent(ord: Int, raw: String): RecentRow {
        val f = fieldsOf(raw)
        val name = label(f["name"])
        return RecentRow(
            ord = ord, uri = exact(f["uri"]), name = name, nameFold = foldForSearch(name.orEmpty()), ext = extensionOf(name),
            mime = exact(f["mime"]), size = JsonText.long(f["size"]), openedAt = JsonText.long(f["t"]),
            fileKey = fileKey(f["name"], f["size"]), json = stored(raw),
        )
    }

    private fun favourite(ord: Int, raw: String): FavouriteRow {
        val f = fieldsOf(raw)
        val name = label(f["name"])
        val title = label(f["title"])?.takeIf { it.isNotEmpty() }          // the page treats an empty title as none
        return FavouriteRow(
            ord = ord, favId = exact(f["id"]), uri = exact(f["uri"]), src = exact(f["src"])?.takeIf { it.isNotEmpty() },
            name = name, nameFold = foldForSearch(name.orEmpty()), title = title, titleFold = foldForSearch(title.orEmpty()),
            ext = extensionOf(name), mime = exact(f["mime"]), size = JsonText.long(f["size"]), addedAt = JsonText.long(f["t"]),
            copied = JsonText.boolean(f["copied"]) ?: false, fileKey = fileKey(f["name"], f["size"]), json = stored(raw),
        )
    }

    private fun position(key: String, ord: Int, raw: String): PositionRow {
        val f = fieldsOf(raw)
        return PositionRow(
            fileKey = key, ord = ord, savedAt = JsonText.long(f["t"]), y = JsonText.number(f["y"]), x = JsonText.number(f["x"]),
            zoom = JsonText.number(f["z"]), page = JsonText.int(f["p"]), pageOffset = JsonText.number(f["f"]),
            pageCount = JsonText.int(f["n"]), sheet = JsonText.int(f["s"]), rotation = JsonText.int(f["r"]), json = stored(raw),
        )
    }

    private val THUMB_ID = Regex("[0-9a-f]{24}")

    private fun thumbnail(key: String, ord: Int, raw: String): ThumbnailRow {
        val f = fieldsOf(raw)
        return ThumbnailRow(
            fileKey = key, ord = ord, thumbId = exact(f["id"])?.takeIf { THUMB_ID.matches(it) }, kind = exact(f["k"]),
            madeAt = JsonText.long(f["t"]), width = JsonText.int(f["w"]), height = JsonText.int(f["h"]), json = stored(raw),
        )
    }

    /** The fields of a record; none if it is not an object (null, a number: the row then has only its `json`). */
    private fun fieldsOf(raw: String): Map<String, String> = JsonText.fields(raw).orEmpty()

    /** The record itself; empty if it is too long for a row, or would not survive in SQLite: the whole text is then kept (map()). */
    private fun stored(raw: String) = if (raw.length <= MAX_JSON && storable(raw) == raw) raw else ""

    /** An address or an id: right or nothing, never a part of one. */
    private fun exact(raw: String?): String? = JsonText.string(raw)?.takeIf { it.length <= MAX_FIELD && storable(it) == it }

    /** A name to show and to search. */
    private fun label(raw: String?): String? = JsonText.string(raw)?.let { storable(it.take(MAX_FIELD)) }

    /** The text with a replacement sign for everything SQLite would lose. */
    private fun storable(s: String): String {
        if (s.indices.none { isLost(s, it) }) return s
        return buildString(s.length) { for (i in s.indices) append(if (isLost(s, i)) '\uFFFD' else s[i]) }
    }

    /**
     * name + '|' + (size || 0): posKey(), thumbKey() and recentMeta() of web/index.html. The app writes whole numbers;
     * for them, and for everything JavaScript takes for false, this is exactly what the page makes. For any other size
     * (a text, a fraction, more than 2^53) and for a name that is not kept as it is, the key is unknown.
     */
    private fun fileKey(name: String?, size: String?): String? {
        val n = exact(name) ?: return null
        val s = if (size == null || size == "null" || size == "false" || size == "\"\"") 0 else JsonText.long(size) ?: return null
        return uz.bitik.rules.fileKey(n, s)
    }
}
