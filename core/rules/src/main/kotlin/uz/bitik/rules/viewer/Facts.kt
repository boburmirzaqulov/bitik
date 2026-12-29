package uz.bitik.rules.viewer

import uz.bitik.i18n.Lang
import uz.bitik.i18n.Words
import uz.bitik.rules.Family
import uz.bitik.rules.shownName

/*
 * What the page tells about the document it shows (docs/native-migration.md, "Xabarlar"; tests/fixtures/viewer.tsv holds examples and every limit).
 * A document is hostile, and it sits in the same page as the code that writes this. So everything is cut or thrown away here once more: what is too long is
 * cut, what is not known is left out, and a text that cannot be read at all is no facts.
 */

/** The longest text of facts that is read at all. More than all parts at their limits, so an ordinary large document never comes near it. */
const val FACTS_MAX = 1_000_000
const val SHOWN_NAME_MAX = 300
const val SHEET_NAME_MAX = 100
const val SHEETS_MAX = 1000
const val META_MAX = 12
const val ABOUT_MAX = 40
const val PAGES_MAX = 1_000_000
/** The sentences of a card. */
const val SAYS_MAX = 4
/** The highest whole number of JavaScript that has no neighbour which looks the same: no page counts further. */
const val NUMBER_MAX = 9_007_199_254_740_991L
/** The page stops counting here ("100000+"). */
const val FOUND_MAX = 100_000
/** What can be searched for at once. */
const val WORD_MAX = 1000
/** The sizes of the reading view, in per cent: READ_STEPS in web/index.html. */
val READ_SIZES = listOf(85, 100, 115, 130, 150)
const val TOAST_MS_MIN = 1000
const val TOAST_MS_MAX = 60_000

/** The rows of ⋮ in their order, which is the same for every document. [byPage]: the page says whether it is there; the others follow from what else is known. [stays]: the menu stays open. */
enum class ViewerRow(val id: String, val byPage: Boolean = true, val stays: Boolean = false) {
    FIND("find"), PAGE("page", byPage = false), TURN("rot", stays = true), LANDSCAPE("land", stays = true), NIGHT("night", stays = true), FAVOURITE("fav"),
    NAME("name"), SHARE("share", byPage = false), OPEN_WITH("with", byPage = false), SAVE("save"), EDIT("edit", byPage = false), ABOUT("info", byPage = false),
}

enum class Look(val id: String) { BAR("bar"), PHOTO("photo") }
/** The button in the bar. [CELLS]: the sheet is edited in its place; [SAVE]: it is being edited. */
enum class Edit(val id: String) { NONE(""), OPEN("open"), CELLS("cells"), SAVE("save") }
enum class FootButton(val id: String) { PRETTY("pretty"), RAW("raw"), WRAP("wrap"), COPY("copy"), VIEW("view"), SOURCE("src") }
enum class ReadMode(val id: String) { READ("read"), PAGE("page") }

/** A piece of text for the user: a key of the dictionary with what goes into it, or, with [vars] null, text that is the same in every language (a size, an encoding). */
data class Said(val text: String, val vars: Map<String, Any>?) {
    fun text(lang: Lang): String = if (vars == null) text else Words.t(text, lang, vars)
}

sealed interface Foot {
    data class Buttons(val buttons: List<Pair<FootButton, Boolean>>) : Foot
    data class Sheets(val names: List<String>, val at: Int) : Foot
}

/** The reading view. [hasModes]: "Öqiş / Sahifa" is there too, not only the size. [preview]: what the fingers have reached while they pinch, 0 for none. */
data class Reading(val mode: ReadMode, val size: Int, val hasModes: Boolean, val isBusy: Boolean, val preview: Int)

/** A button of a card, in the order in which they stand. */
enum class CardButton(val id: String) { SAVE("save"), PLAY("play"), OPEN_WITH("with"), SHARE("share") }

/** What stands where the document goes. [Document] is also what cannot be read: then what the page has there is seen, and that is always right. */
sealed interface Place {
    enum class Id(val id: String) { OPENING("open"), PASSWORD("password"), CARD("card"), MEDIA("media"), FILES("list"), DOCUMENT("doc") }

    data object Opening : Place
    data object Password : Place
    /** The list of an archive. */
    data object Files : Place
    data object Document : Place
    /** The file cannot be shown, and [says] why, one sentence after the other; or, with [isMedia], another screen plays it. [size]: that of the file, "" when nobody knows it. */
    data class Card(val isMedia: Boolean, val says: List<Said>, val size: String, val buttons: List<CardButton>) : Place
}

/** What the page has to know before it goes on with what the user wanted. [no] tells one question from the next, which may be about the same. */
data class Ask(val no: Long, val about: About) {
    /** [answers]: those that the question has, and no other is sent. [Answer.KEEP] is always among them: Back, a tap beside it. */
    enum class About(val q: String, val of: String, vararg val answers: Answer) {
        /** A table has changes that are not saved, and is about to be closed, its editing is to end, or another file is to be opened over it. */
        CLOSE("unsaved", "close", Answer.SAVE, Answer.DROP, Answer.KEEP), EDIT_END("unsaved", "edit", Answer.SAVE, Answer.DROP, Answer.KEEP), OPEN("unsaved", "open", Answer.SAVE, Answer.DROP, Answer.KEEP),
        /** Half a formula is typed in a cell, and it would take the place of what the cell has. Two buttons. After [Answer.DROP] the question about unsaved changes may follow. */
        FORMULA("formula", "", Answer.EDIT, Answer.DROP, Answer.KEEP),
    }

    /** [DROP]: go on without it. [KEEP]: everything stays as it is. [EDIT]: the same, and the cell has the keyboard again. */
    enum class Answer(val id: String) { SAVE("save"), DROP("drop"), KEEP("keep"), EDIT("edit") }
}

/** Everything about the document that the bars show. [rows] and [on]: only of those that the page speaks for. */
data class ViewerFacts(
    val look: Look, val token: String, val isFull: Boolean, val tag: String, val family: Family, val name: String, val title: String, val meta: List<Said>,
    val edit: Edit, val rows: Set<ViewerRow>, val on: Set<ViewerRow>, val pages: Int, val foot: Foot?, val reading: Reading?, val place: Place, val ask: Ask?,
) {
    companion object {
        /** null: not JSON, too long, or without a name. */
        fun read(json: String): ViewerFacts? {
            val o = objectOf(json) ?: return null
            val name = shown(o["name"], SHOWN_NAME_MAX) ?: return null
            return ViewerFacts(
                look = o.one("look", Look.entries, Look::id) ?: Look.BAR,
                token = (o["token"] as? String)?.takeIf { it.length <= SHOWN_NAME_MAX }.orEmpty(),
                isFull = o["full"] == true,
                tag = shown(o["tag"], 5).orEmpty(),
                family = o.one("fam", Family.entries, Family::code) ?: Family.OTHER,
                name = name, title = shown(o["title"], SHOWN_NAME_MAX).orEmpty(),
                meta = o.list("meta").asSequence().mapNotNull(::said).take(META_MAX).toList(),
                edit = o.one("edit", Edit.entries, Edit::id) ?: Edit.NONE,
                rows = o.rows("rows"), on = o.rows("on"),
                pages = whole(o["pages"], 0..PAGES_MAX) ?: 0,
                foot = foot(o["foot"]), reading = reading(o["read"]), place = place(o["place"]), ask = ask(o["ask"]),
            )
        }

        private fun Map<*, *>.rows(field: String): Set<ViewerRow> { val ids = list(field).toSet(); return ViewerRow.entries.filterTo(LinkedHashSet()) { it.byPage && it.id in ids } }

        private fun foot(value: Any?): Foot? {
            val o = value as? Map<*, *> ?: return null
            val sheets = o.list("tabs").asSequence().take(SHEETS_MAX).map { shown(it, SHEET_NAME_MAX).orEmpty() }.toList()
            if (sheets.isNotEmpty()) return Foot.Sheets(sheets, whole(o["at"], sheets.indices) ?: 0)
            return o.list("seg").mapNotNull { b -> (b as? List<*>)?.takeIf { it.size == 2 }?.let { (id, on) -> FootButton.entries.find { it.id == id }?.to(on == true) } }
                .distinctBy { it.first }.takeIf { it.isNotEmpty() }?.let { Foot.Buttons(it) }
        }

        private fun reading(value: Any?): Reading? {
            val o = value as? Map<*, *> ?: return null
            fun size(field: String) = READ_SIZES.find { it.toDouble() == o[field] }
            return Reading(o.one("mode", ReadMode.entries, ReadMode::id) ?: ReadMode.READ, size("size") ?: 100, o["modes"] == true, o["busy"] == true, size("preview") ?: 0)
        }

        /** A sentence of a card is a key of the dictionary. A finished text would be shown as the app's own words, whatever it says, so there is none. */
        private fun place(value: Any?): Place {
            val o = value as? Map<*, *> ?: return Place.Document
            return when (val id = o.one("is", Place.Id.entries, Place.Id::id)) {
                Place.Id.OPENING -> Place.Opening
                Place.Id.PASSWORD -> Place.Password
                Place.Id.FILES -> Place.Files
                Place.Id.CARD, Place.Id.MEDIA -> {
                    val says = o.list("says").asSequence().filter { it is List<*> }.mapNotNull(::said).take(SAYS_MAX).toList()
                    val buttons = o.list("acts").toSet()
                    if (says.isEmpty()) Place.Document else Place.Card(id == Place.Id.MEDIA, says, shown(o["size"], SHEET_NAME_MAX).orEmpty(), CardButton.entries.filter { it.id in buttons })
                }
                Place.Id.DOCUMENT, null -> Place.Document
            }
        }

        private fun ask(value: Any?): Ask? {
            val o = value as? Map<*, *> ?: return null
            return Ask(number(o["no"]) ?: return null, Ask.About.entries.find { it.q == o["q"] && it.of == o["of"] } ?: return null)
        }
    }
}

/** The answer to "Fayl haqida": what stands on the left and on the right, finished texts. null: it cannot be read. */
fun readAbout(json: String): List<Pair<String, String>>? {
    fun row(r: Any?): Pair<String, String>? {
        val (left, right) = (r as? List<*>)?.takeIf { it.size == 2 } ?: return null
        return (shown(left, SHEET_NAME_MAX) ?: return null) to (shown(right, SHOWN_NAME_MAX) ?: return null)
    }
    return (parsed(json) as? List<*>)?.asSequence()?.mapNotNull(::row)?.take(ABOUT_MAX)?.toList()?.takeIf { it.isNotEmpty() }
}

/** [key] of the dictionary with [vars], an object as JSON; null: it is no key. */
fun saidOf(key: String, vars: String): Said? = if (!Words.has(key)) null else Said(key, varsOf(objectOf(vars)))

private fun said(piece: Any?): Said? = when (piece) {
    is String -> shown(piece, SHEET_NAME_MAX)?.takeIf { it.isNotEmpty() }?.let { Said(it, null) }
    is List<*> -> (piece.firstOrNull() as? String)?.takeIf(Words::has)?.let { Said(it, varsOf(piece.getOrNull(1) as? Map<*, *>)) }
    else -> null
}

private fun varsOf(o: Map<*, *>?): Map<String, Any> {
    val out = LinkedHashMap<String, Any>()
    for ((k, v) in o.orEmpty().entries.take(4)) out[k as String] = if (v is Double) v else shown(v, SHOWN_NAME_MAX) ?: continue
    return out
}

private fun parsed(json: String): Any? = try { if (json.length > FACTS_MAX) null else Json.read(json) } catch (_: Json.Bad) { null }
private fun objectOf(json: String): Map<*, *>? = parsed(json) as? Map<*, *>

private fun Map<*, *>.list(field: String): List<*> = this[field] as? List<*> ?: emptyList<Any>()
private fun <T> Map<*, *>.one(field: String, all: List<T>, id: (T) -> String): T? = all.find { id(it) == this[field] }

private fun shown(value: Any?, max: Int): String? = (value as? String)?.let { shownName(cut(it, max)) }

/** Never half of a character. */
internal fun cut(text: String, max: Int): String = if (text.length <= max) text else text.take(if (text[max - 1].isHighSurrogate()) max - 1 else max)

private fun number(value: Any?): Long? = (value as? Double)?.takeIf { it >= 1 && it <= 9_007_199_254_740_991.0 }?.toLong()
private fun whole(value: Any?, range: IntRange): Int? = (value as? Double)?.toInt()?.coerceIn(range)
