package uz.bitik.data

import uz.bitik.rules.BeforeTheMove
import uz.bitik.rules.Entry
import uz.bitik.rules.LibraryCopy
import uz.bitik.rules.NAME_MAX
import uz.bitik.rules.PICTURES_MAX
import uz.bitik.rules.POSITIONS_MAX
import uz.bitik.rules.RECENT_MAX
import uz.bitik.rules.limitedName
import uz.bitik.rules.migrate
import uz.bitik.rules.withChange

/**
 * The texts of the keys as records for the rules of merging (Merge.kt in :core:rules), and back. A record is its own JSON text,
 * so what this version does not know in it survives. Of a damaged text the records before the damage are taken; one that
 * is no object, or that has no address in a list, is no file and is left out.
 */
internal object Records {
    private val LISTS = setOf(WebKeys.RECENT, WebKeys.FAVOURITES)
    private val OBJECTS = setOf(WebKeys.POSITIONS, WebKeys.THUMBNAILS)

    fun isReadable(key: String, text: String) = when (key) {
        in LISTS, in OBJECTS -> WebMapper.isWhole(key, text, orEmpty = true)
        WebKeys.GONE -> JsonText.items(text)?.all { JsonText.string(it) != null } == true
        else -> true
    }

    /** [current] after somebody who had read [old] (null: that is not known; "": there was nothing) wrote [new], null for removed. */
    fun changed(key: String, current: String?, old: String?, new: String?, now: Long): String? {
        val before = old?.takeIf { it.isEmpty() || isReadable(key, it) }
        val here = if (key in LISTS) list(current) else emptyList()          // read once if nobody else changed it, as nearly always: the page stands still meanwhile
        val text = when (key) {
            in LISTS -> text(withChange(here, if (before == current) here else before?.let(::list), list(new), now, if (key == WebKeys.RECENT) RECENT_MAX else Int.MAX_VALUE))
            in OBJECTS -> text(withChange(byKey(current), before?.let(::byKey), byKey(new), now, if (key == WebKeys.POSITIONS) POSITIONS_MAX else PICTURES_MAX))
            WebKeys.GONE -> { val had = ids(before); val has = ids(new); return idsText(ids(current) - (had - has) + (has - had)) }
            else -> return new
        }
        return text.takeIf { new != null || it.length > 2 }
    }

    /** Two copies of which neither is known to be the right one. */
    fun merged(page: Map<String, String>, native: Map<String, String>, now: Long, done: BeforeTheMove = BeforeTheMove()): Map<String, String> {
        val all = migrate(copyOf(page), copyOf(native), now, done)
        val texts = mapOf(WebKeys.RECENT to text(all.recent), WebKeys.FAVOURITES to text(all.favourites), WebKeys.POSITIONS to text(all.positions), WebKeys.THUMBNAILS to text(all.pictures))
        val gone = idsText(ids(page[WebKeys.GONE]) + ids(native[WebKeys.GONE]))          // whoever deletes a copy asks the list first
        return all.settings + texts.filterKeys { it in page || it in native } + if (gone == null) emptyMap() else mapOf(WebKeys.GONE to gone)
    }

    /** [good] and the records that only the doubtful [other] has. What both have is never taken from the doubtful one, nor is a setting. */
    fun withMissing(good: Map<String, String>, other: Map<String, String>, now: Long): Map<String, String> {
        val missing = other.filterKeys { it in LISTS || it in OBJECTS }.mapValues { (key, text) ->
            if (key in LISTS) { val has = list(good[key]).mapTo(HashSet()) { it.identity }; text(list(text).filter { it.identity !in has }) }
            else { val has = byKey(good[key]).keys; text(byKey(text) - has) }
        }.filterValues { it.length > 2 }
        return if (missing.isEmpty()) good else good + merged(good.filterKeys { it in missing }, missing, now)
    }

    /** What the user did to a list between two texts, by address. */
    fun removed(was: String?, now: String?): Set<String> = list(was).addresses() - list(now).addresses()
    fun renamed(was: String?, now: String?): Set<String> { val old = list(was).associateBy { it.identity }; return list(now).filter { e -> old[e.identity].let { it != null && it.time == e.time && it.record != e.record } }.addresses() }
    private fun List<Entry<String>>.addresses() = mapTo(HashSet()) { it.identity as String }

    private fun copyOf(texts: Map<String, String>) = LibraryCopy(
        list(texts[WebKeys.RECENT]), list(texts[WebKeys.FAVOURITES]), byKey(texts[WebKeys.POSITIONS]), byKey(texts[WebKeys.THUMBNAILS]),
        texts.filterKeys { it !in LISTS && it !in OBJECTS && it != WebKeys.GONE },
    )

    private fun ids(text: String?): Set<String> = JsonText.items(text.orEmpty()).orEmpty().mapNotNullTo(LinkedHashSet(), JsonText::string)
    private fun idsText(ids: Set<String>): String? = if (ids.isEmpty()) null else ids.joinToString(",", "[", "]", transform = JsonText::quote)

    private fun list(text: String?): List<Entry<String>> = JsonText.readable(text.orEmpty(), '[').mapNotNull { (_, raw) ->
        val f = JsonText.fields(raw).orEmpty()
        val uri = JsonText.string(f["uri"])
        if (uri.isNullOrEmpty()) null else Entry(withShortName(raw, f["name"]), uri, null, JsonText.long(f["t"]), !JsonText.string(f["title"]).isNullOrEmpty())
    }.distinctBy { it.identity }          // an address twice in a list that somebody damaged: the first one speaks, as in withChange

    private fun byKey(text: String?): Map<String, Entry<String>> =
        JsonText.readable(text.orEmpty(), '{').filter { it.raw.startsWith("{") }.associate { (name, raw) -> withShortName(name) to Entry(raw, time = JsonText.long(JsonText.fields(raw)?.get("t"))) }

    /** "name|size" or "archive/name|size" (fileKey in :core:rules): it is cut where the name of the file is, or the place and the picture would no longer be found. */
    private fun withShortName(key: String): String {
        if (key.length <= NAME_MAX) return key
        val end = key.indexOf('/').takeIf { it >= 0 } ?: key.lastIndexOf('|').takeIf { it >= 0 } ?: key.length
        return limitedName(key.substring(0, end)) + key.substring(end)
    }

    /** Another app may give a file a name of any length, and one such record would make the whole list too long to keep. */
    private fun withShortName(raw: String, name: String?): String {
        val long = JsonText.string(name) ?: return raw
        val short = limitedName(long)
        return if (short == long) raw else JsonText.fields(raw).orEmpty().entries.joinToString(",", "{", "}") { JsonText.quote(it.key) + ":" + if (it.key == "name") JsonText.quote(short) else it.value }
    }

    private fun text(list: List<Entry<String>>) = list.joinToString(",", "[", "]") { it.record }
    private fun text(map: Map<String, Entry<String>>) = map.entries.joinToString(",", "{", "}") { JsonText.quote(it.key) + ":" + it.value.record }
}
