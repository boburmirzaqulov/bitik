package uz.bitik.rules

import uz.bitik.i18n.Lang
import java.io.File
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** The Kotlin side against tests/fixtures/rules.tsv: what the page's own functions answer (tests/lib/rules-fixture.js). */
class FixtureTest {
    private val records: Map<String, List<List<String?>>> =
        File(System.getProperty("bitik.rules.fixture") ?: error("run this with Gradle: it says where the fixture is")).readText().trimEnd('\n').split('\n')
            .map { line -> line.split('\t').map(::field) }
            .groupBy({ it[0]!! }, { it.drop(1) })

    private fun field(s: String): String? {
        if (s == "\\N") return null
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            out.append(if (c != '\\') c else when (val e = s[i++]) {
                't' -> '\t'; 'n' -> '\n'; 'r' -> '\r'; '\\' -> '\\'
                'u' -> s.substring(i, i + 4).toInt(16).toChar().also { i += 4 }
                else -> error("unknown escape \\$e in: $s")
            })
        }
        return out.toString()
    }

    private fun of(kind: String, atLeast: Int) = records[kind].orEmpty().also { assertTrue(it.size >= atLeast, "only ${it.size} '$kind' records in the fixture") }

    private fun same(what: Any?, page: String?, kotlin: String?) {
        if (page != kotlin) fail("$what\n  expected (the page): $page\n  actual (Kotlin):     $kotlin\nIf the page changed on purpose: node tests/lib/rules-fixture.js")
    }

    @Test fun `no kind of record is left unread`() = assertEquals<Set<String>>(
        setOf("limit", "family", "type", "size", "fold", "base", "shown", "title", "temporary", "folder", "key", "day", "recent", "favourite", "position", "home", "allowed", "opened", "forget"), records.keys)

    @Test fun `limits and families`() {
        val limits = mapOf("title" to TITLE_MAX, "positions" to POSITIONS_MAX, "pictures" to PICTURES_MAX, "grace" to PICTURE_GRACE, "fold" to SHELF_FOLD)
        assertEquals<Map<String?, String?>>(of("limit", 5).associate { it[0] to it[1] }, limits.map { (k, v) -> k to v.toString() }.toMap())
        assertEquals<Map<String?, String?>>(of("family", 10).associate { it[0] to it[1] }, Family.entries.associate { it.code to it.label })
    }

    @Test fun `the type of every file`() {
        for ((name, mime, kind, family, ext, tag) in of("type", 200).map(::Six)) {
            val t = FileType.of(name, mime)
            same("$name, $mime", listOf(kind, family, ext, tag).toString(), listOf(t.kind.code, t.family.code, t.ext, t.tag).toString())
        }
        val known = of("type", 200).mapNotNull { r -> r[0]!!.takeIf { it.startsWith("x.") }?.drop(2) }.toSet()
        for (kind in Kind.entries) for (ext in kind.extensions) assertTrue(ext in known, "the page does not know .$ext")
    }
    private class Six(private val r: List<String?>) { operator fun component1() = r[0]!!; operator fun component2() = r[1]!!; operator fun component3() = r[2]; operator fun component4() = r[3]; operator fun component5() = r[4]; operator fun component6() = r[5] }

    @Test fun `names, titles, sizes, keys and passing files`() {
        for ((n, text) in of("size", 20)) same("size $n", text, sizeText(n?.toLong()))
        for ((s, folded) in of("fold", 50)) same("fold $s", folded, foldForSearch(s!!))
        for ((n, base) in of("base", 30)) { same("base name of $n", base, baseName(n!!)); same("label of $n", base, favouriteLabel(n, "")) }
        for ((n, shown) in of("shown", 30)) same("$n on the screen", shown, shownName(n!!))
        for ((typed, name, title) in of("title", 15)) same("title '$typed' for $name", title, cleanTitle(typed!!, name!!))
        for ((uri, passing) in of("temporary", 10)) same(uri, passing, isTemporaryFile(uri!!).toString())
        for ((uri, folder) in of("folder", 20)) same(uri, folder, ownCopyFolder(uri!!).orEmpty())
        for ((name, size, archive, key) in of("key", 10)) same("$archive / $name", key, fileKey(name!!, size?.toLong(), archive))
    }

    @Test fun `days and hours in every zone and language`() {
        for (r in of("day", 400)) {
            val zone = TimeZone.getTimeZone(r[0])
            val now = r[1]!!.toLong(); val time = r[2]?.toLong()
            val what = "$time at $now in ${r[0]}"
            same(what, r[3], clockTime(time, zone))
            for (lang in Lang.entries) same("$what, $lang", r[4 + lang.ordinal], DayHeading.of(time, now, zone).text(lang))
        }
    }

    private fun recent(set: String) = records["recent"].orEmpty().filter { it[0] == set }.map { (_, uri, name, mime, size) -> uri to Triple(name!!, mime!!, size!!.toLong()) }
        .zip(records["recent"].orEmpty().filter { it[0] == set }.map { it[5]?.toLong() })
        .map { (f, t) -> RecentFile(f.first!!, f.second.first, extensionOf(f.second.first), f.second.second, f.second.third, t, fileKey(f.second.first, f.second.third)) }

    private fun favourites(set: String) = records["favourite"].orEmpty().filter { it[0] == set }.map { r ->
        Favourite(r[1], r[2]!!, r[3], r[4]!!, r[5], extensionOf(r[4]), r[6]!!, r[7]!!.toLong(), r[8]!!.toLong(), false, fileKey(r[4]!!, r[7]!!.toLong()))
    }

    private fun positions(set: String) = records["position"].orEmpty().filter { it[0] == set }.associate { r ->
        r[1]!! to ReadingPosition(r[3]!!.toDouble(), r[4]?.toInt(), r[5]?.toDouble() ?: 0.0, r[6]?.toInt(), r[2]!!.toLong())
    }

    @Test fun `the lists as the page shows them, searched and not`() {
        for (r in of("home", 180)) {
            val (set, code, zoneId, now, typed) = r
            val lang = Lang.ofCode(code)!!; val zone = TimeZone.getTimeZone(zoneId); val query = Query(typed!!)
            val files = recent(set!!); val favs = favourites(set); val at = positions(set)
            fun line(name: String, mime: String, size: Long?, key: String) = metaLine(FileType.of(name, mime), size, at[key], lang)
            val rows = recentGroups(files, favs, query, now!!.toLong(), zone).flatMap { g ->
                listOf("# " + g.heading.text(lang)) + g.entries.map { e ->
                    val f = e.file
                    // the page numbers its rows after leaving out the passing files
                    listOf("${files.filterNot { isTemporaryFile(it.uri) }.indexOf(f)}" + (if (e.favourite != null) "*" else ""), FileType.of(f.name, f.mime).tag, shownName(e.label), line(f.name, f.mime, f.size, f.fileKey), clockTime(f.openedAt, zone)).joinToString(" | ")
                }
            }
            same("recent files, $set, $lang, '$typed'", r[5], rows.joinToString("\n"))
            val shelf = findFavourites(favs, query).map { f ->
                val tag = FileType.of(f.name, f.mime).tag
                (if (query.isEmpty) listOf(f.id, tag, shownName(favouriteLabel(f.name, f.title))) else listOf(f.id, tag, shownName(f.title?.ifEmpty { null } ?: f.name), line(f.name, f.mime, f.size, f.fileKey), "")).joinToString(" | ")
            }
            same("favourites, $set, $lang, '$typed'", r[6], shelf.joinToString("\n"))
        }
    }

    @Test fun `which pictures may be kept`() {
        for ((set, keys) in of("allowed", 3)) same("pictures of $set", keys, allowedPictures(favourites(set!!), recent(set)).sorted().joinToString("\n"))
    }

    @Test fun `what enters the lists and what leaves them`() {
        fun words(s: String?) = s!!.split(' ').filter { it.isNotEmpty() }
        for ((had, uri, now) in of("opened", 10)) assertEquals(words(now), openedFirst(words(had), uri!!) { it }, "$uri into $had")
        for ((what, had, left) in of("forget", 12)) {
            val ages = words(had).associate { it.substringBefore(':') to it.substringAfter(':').toLong() }
            val gone = oldestBeyond(if (what == "positions") POSITIONS_MAX else PICTURES_MAX, ages) { it }
            assertEquals(words(left), ages.keys.filter { it !in gone }, what)
        }
    }
}
