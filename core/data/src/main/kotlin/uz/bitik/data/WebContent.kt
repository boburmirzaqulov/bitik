package uz.bitik.data

import java.util.Locale

/** The localStorage keys whose records have a table of their own. */
internal object WebKeys {
    const val RECENT = "bitik.recent.v1"
    const val FAVOURITES = "bitik.fav.v1"
    const val POSITIONS = "bitik.pos.v1"
    const val THUMBNAILS = "bitik.thumbs.v1"

    /** The page is our own, but what comes over the bridge is checked all the same. */
    private val OURS = Regex("bitik\\.[A-Za-z0-9._-]{1,60}")
    fun isOurs(key: String) = OURS.matches(key)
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

    private fun <R> list(rows: List<R>, json: (R) -> String) = rows.joinToString(",", "[", "]") { json(it) }
    private fun <R> obj(rows: List<R>, key: (R) -> String, json: (R) -> String) =
        rows.joinToString(",", "{", "}") { JsonText.quote(key(it)) + ":" + json(it) }
}

/** SQLite takes this sign away from the start of a text it is given in UTF-16, which is how Android gives it. */
private fun isByteOrderMark(c: Char) = c == '\uFEFF' || c == '\uFFFE'

/**
 * Characters that SQLite would not give back: it keeps UTF-8, which has no halves of characters (JavaScript has: a title
 * cut at 80 can end with one), a zero ends a text for some of its functions, and see isByteOrderMark().
 */
private fun isLost(s: String, i: Int) = s[i] == '\u0000' || JsonText.isHalf(s, i) || i == 0 && isByteOrderMark(s[i])

/** A text in the form in which the database keeps it. */
internal data class StoredText(val quoted: Boolean, val parts: List<String>) {
    fun text(): String {
        val whole = if (parts.size == 1) parts[0] else parts.joinToString("")
        return if (quoted) checkNotNull(JsonText.string(whole)) { "stored text" } else whole
    }

    companion object {
        /** At most 3 bytes a character in UTF-8: far below the 2 MB in which Android reads a row. */
        const val PART = 200_000

        fun of(text: String): StoredText {
            val quoted = text.indices.any { isLost(text, it) || isByteOrderMark(text[it]) }
            // a mark is dangerous at the start of a text, and so of any part: none is left as it is
            val s = if (quoted) JsonText.quote(text).replace("\uFEFF", "\\ufeff").replace("\uFFFE", "\\ufffe") else text
            if (s.length <= PART) return StoredText(quoted, listOf(s))
            val parts = ArrayList<String>(s.length / PART + 1)
            var at = 0
            while (at < s.length) {
                var end = minOf(at + PART, s.length)
                if (end < s.length && s[end - 1].isHighSurrogate()) end--      // never between the two halves of a character
                parts.add(s.substring(at, end))
                at = end
            }
            return StoredText(quoted, parts)
        }
    }
}

/** Everything the database holds for one localStorage key. [text] is null when the rows give the text back by themselves. */
internal data class WebContent(val key: String, val rows: Rows?, val text: StoredText?) {
    /** The value of the key, character for character. */
    fun original(): String = text?.text() ?: checkNotNull(rows) { "no content" }.text()

    /** Records of a typed key, 1 for any other. */
    val count: Int get() = rows?.count ?: 1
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

    private fun <R> list(text: String, row: (Int, String) -> R): List<R> =
        JsonText.items(text).orEmpty().take(MAX_ROWS).mapIndexed { i, raw -> row(i, raw) }

    private fun <R> byKey(text: String, row: (String, Int, String) -> R): List<R> {
        // as in JSON.parse: a repeated name keeps its first place and its last value
        val byName = LinkedHashMap<String, String>()
        for (m in JsonText.members(text).orEmpty()) byName[storable(m.name)] = m.raw
        return byName.entries.asSequence().filter { it.key.length <= MAX_FIELD }.take(MAX_ROWS)
            .mapIndexed { i, (name, raw) -> row(name, i, raw) }.toList()
    }

    private fun recent(ord: Int, raw: String): RecentRow {
        val f = fieldsOf(raw)
        val name = label(f["name"])
        return RecentRow(
            ord = ord, uri = exact(f["uri"]), name = name, nameFold = foldForSearch(name.orEmpty()), ext = extensionOf(name),
            mime = exact(f["mime"]), size = JsonText.long(f["size"]), openedAt = JsonText.long(f["t"]),
            fileKey = fileKey(name, f["size"]), json = stored(raw),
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
            copied = JsonText.boolean(f["copied"]) ?: false, fileKey = fileKey(name, f["size"]), json = stored(raw),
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

    /** extOf() of web/index.html. */
    fun extensionOf(name: String?): String {
        val dot = name?.lastIndexOf('.') ?: return ""
        val ext = if (dot < 0) "" else name.substring(dot + 1)
        return if (ext.isNotEmpty() && ext.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }) ext.lowercase(Locale.ROOT) else ""
    }

    /** name + '|' + (size || 0): posKey(), thumbKey() and recentMeta() of web/index.html. */
    private fun fileKey(name: String?, size: String?): String? = if (name == null) null else name + "|" + (JsonText.long(size) ?: 0)
}
