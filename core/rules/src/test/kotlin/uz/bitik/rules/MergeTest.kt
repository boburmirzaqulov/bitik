package uz.bitik.rules

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Bringing two copies together: first the sequences in which a file could be lost, then many made at random. */
class MergeTest {
    private val now = 1_000_000_000_000L
    private data class Rec(val uri: String, val t: Long?, val title: String? = null, val extra: Int = 0)
    private fun e(r: Rec) = Entry(r, r.uri, "id" + r.uri, r.t, r.title != null)
    private fun list(vararg r: Rec) = r.map(::e)
    private fun List<Entry<Rec>>.recs() = map { it.record }
    private fun List<Entry<Rec>>.uris() = map { it.record.uri }
    private fun change(current: List<Rec>, old: List<Rec>?, new: List<Rec>, max: Int = Int.MAX_VALUE) = withChange(current.map(::e), old?.map(::e), new.map(::e), now, max).recs()

    private val f = Rec("f", 10); private val g = Rec("g", 9); private val h = Rec("h", 8)

    // ---- three ways

    @Test fun `a page that has not heard of a rename removes another favourite`() =
        assertEquals(listOf(g.copy(title = "Yangi")), change(listOf(f, g.copy(title = "Yangi")), listOf(f, g), listOf(g)))

    @Test fun `a page that has not heard of a removal does not undo it`() {
        assertEquals(listOf(Rec("n", 11), g), change(listOf(g), listOf(f, g), listOf(Rec("n", 11), f, g)))
        assertEquals(listOf(g), change(listOf(g), listOf(f, g), listOf(f.copy(title = "Nom"), g)), "nor does a new name")
        assertEquals(listOf(f.copy(t = 20), g), change(listOf(g), listOf(f, g), listOf(f.copy(t = 20), g)), "starring it again does")
    }

    @Test fun `what was changed elsewhere since is not removed with the old version`() =
        assertEquals(listOf(f.copy(t = 20)), change(listOf(f.copy(t = 20), g), listOf(f, g), listOf()))

    @Test fun `with an unreadable old text only additions count`() {
        val now = listOf(f.copy(title = "Yangi"), g)
        assertEquals(listOf(Rec("n", 11), f.copy(title = "Yangi"), g), change(now, null, listOf(Rec("n", 11), f.copy(title = "Eski"))))
    }

    @Test fun `undo puts the favourite back where it was`() = assertEquals(listOf(f, g, h), change(listOf(f, h), listOf(f, h), listOf(f, g, h)))

    @Test fun `opening a file again brings it to the top, also after the clock was set back`() {
        assertEquals(listOf(h.copy(t = 3), f, g), change(listOf(f, g, h), listOf(f, g, h), listOf(h.copy(t = 3), f, g)))
    }

    @Test fun `of two changes the newer one counts, but not one from the future`() {
        val old = listOf(f)
        assertEquals(listOf(f.copy(t = 30)), change(listOf(f.copy(t = 30)), old, listOf(f.copy(t = 20))))
        assertEquals(listOf(f.copy(t = 20)), change(listOf(f.copy(t = now + 2 * 86_400_000L)), old, listOf(f.copy(t = 20))))
        assertEquals(listOf(f.copy(title = "B")), change(listOf(f.copy(title = "A")), old, listOf(f.copy(title = "B"))), "as old as each other: the later message")
    }

    @Test fun `a list cut at its limit has removed nothing`() {
        val old = List(40) { Rec("u$it", 100L - it) }; val new = listOf(Rec("n", 200)) + old.dropLast(1)
        assertEquals(new, change(old, old, new, 40))
        val present = old.drop(10)          // ten were removed in the native list meanwhile: there is room for the one the page cut
        assertEquals(listOf(Rec("n", 200)) + present, change(present, old, new, 40))
        assertEquals(old.dropLast(1), change(old, old, old.dropLast(1), 40), "one less without a new one is a removal")
    }

    @Test fun `positions - the same rules, and the oldest leave`() {
        fun pos(vararg p: Pair<String, Long>) = p.associate { (k, t) -> k to Entry(Rec(k, t), time = t) }
        fun Map<String, Entry<Rec>>.times() = mapValues { it.value.time }
        assertEquals(mapOf<String, Long?>("b" to 7), withChange(pos("a" to 1, "b" to 7), pos("a" to 1, "b" to 2), pos("b" to 5), now, 150).times())
        val old = pos(*Array(150) { "k$it" to it + 10L }); val new = old - "k0" + pos("n" to 999)
        assertEquals(new.times(), withChange(old, old, new, now, 150).times())
        assertEquals(old.minus("k5").times() + ("n" to 999L), withChange(old - "k5", old, new, now, 150).times(), "room for the one the page cut")
        // a place saved while the clock said 2030 does not win until 2030
        assertEquals(50, withChange(pos("a" to now * 2), pos("a" to 1), pos("a" to 50), now, 150).times()["a"])
    }

    // ---- two ways

    private fun copy(recent: List<Rec> = emptyList(), favourites: List<Rec> = emptyList(), positions: List<Rec> = emptyList(), settings: Map<String, String> = emptyMap()) =
        LibraryCopy(recent.map(::e), favourites.map(::e), positions.associate { it.uri to e(it) }, emptyMap(), settings)
    private fun LibraryCopy<Rec>.seen() = listOf(recent.recs(), favourites.recs(), positions.mapValues { it.value.record }, settings)

    @Test fun `files that only the store had received stay although a wrong clock makes both copies even`() {
        val wrong = Rec("w", now + 900 * 86_400_000L)
        val m = migrate(copy(recent = listOf(wrong, h)), copy(recent = listOf(g, wrong, h)), now)
        assertEquals(setOf("w", "g", "h"), m.recent.uris().toSet())
        val order = migrate(copy(recent = listOf(wrong, Rec("a", 9), Rec("b", 8))), copy(recent = listOf(Rec("old", 7))), now)
        assertEquals(listOf("w", "a", "b", "old"), order.recent.uris(), "a wrong time on top does not let an old file in above the rest")
        assertEquals(50, migrate(copy(positions = listOf(wrong)), copy(positions = listOf(Rec("w", 50))), now).positions["w"]!!.time)
    }

    @Test fun `an empty page after its storage was lost takes nothing away`() {
        val native = copy(listOf(f, g), listOf(h), listOf(f), mapOf("bitik.lang" to "ru"))
        assertEquals(native.seen(), migrate(copy(), native, now).seen())
        assertEquals(native.seen(), migrate(native, copy(), now).seen())
    }

    @Test fun `what was done in the native lists before the page spoke stays done`() {
        val page = copy(recent = listOf(f, g), favourites = listOf(f, g, h))
        val native = copy(recent = listOf(g), favourites = listOf(g.copy(title = null), h))
        val done = BeforeTheMove(removedRecent = setOf("f"), removedFavourites = setOf("f"), renamedFavourites = setOf("g"))
        val m = migrate(copy(page.recent.recs(), listOf(f, g.copy(title = "Eski"), h)), native, now, done)
        assertEquals(listOf("g"), m.recent.uris()); assertEquals(listOf(g, h), m.favourites.recs())
        assertEquals(listOf(f, g), migrate(page, copy(favourites = listOf(f, g)), now, BeforeTheMove(removedFavourites = setOf("f", "h"))).favourites.recs(), "removed and starred again")
    }

    @Test fun `a setting that was chosen before the page spoke is the native one, whichever copy is newer`() {
        val page = copy(listOf(Rec("y", 50)), settings = mapOf("pictures" to "1", "lang" to "uz", "theme" to "dark")); val native = copy(listOf(Rec("x", 5)), settings = mapOf("pictures" to "0", "lang" to "en", "theme" to "light"))
        assertEquals(mapOf("pictures" to "0", "lang" to "uz", "theme" to "dark"), migrate(page, native, now, BeforeTheMove(settings = setOf("pictures"))).settings)
    }

    @Test fun `titles and settings - the newer copy, the page if they are even`() {
        val a = copy(listOf(Rec("x", 5)), listOf(f.copy(title = "A")), settings = mapOf("k" to "a", "only" to "1")); val b = copy(listOf(Rec("x", 5)), listOf(f.copy(title = "B")), settings = mapOf("k" to "b"))
        assertEquals("A" to "a", migrate(a, b, now).let { it.favourites[0].record.title to it.settings["k"] })
        val newer = copy(listOf(Rec("y", 50)), listOf(f.copy(title = "B")), settings = mapOf("k" to "b"))
        assertEquals("B" to "b", migrate(a, newer, now).let { it.favourites[0].record.title to it.settings["k"] }); assertEquals("1", migrate(a, newer, now).settings["only"])
        assertEquals("A", migrate(copy(favourites = listOf(f)), copy(favourites = listOf(f.copy(title = "A"))), now).favourites[0].record.title, "a name somebody gave goes before none")
    }

    // ---- at random

    /** Runs with 3000 different seeds; a failure names its seed. */
    private fun many(test: (Random) -> Unit) { for (seed in 0 until 3000) try { test(Random(seed)) } catch (x: Throwable) { throw AssertionError("seed $seed: ${x.message}", x) } }

    private fun Random.time(): Long? = when (nextInt(12)) { 0 -> null; 1 -> now + nextLong(2, 900) * 86_400_000; else -> nextLong(1, 60) }
    private fun Random.record(uri: String) = Rec(uri, time(), if (nextInt(3) == 0) "T${nextInt(3)}" else null, nextInt(2))
    private fun Random.records(max: Int = 9) = (0 until 12).shuffled(this).take(nextInt(max)).map { record("u$it") }

    /** A session of the app on one copy of the list. Answers the list and what it removed. */
    private fun Random.session(from: List<Rec>, mark: String): Pair<List<Rec>, Set<String>> {
        val l = from.toMutableList(); val removed = HashSet<String>()
        repeat(nextInt(4)) {
            when (nextInt(4)) {
                0 -> if (l.isNotEmpty()) removed += l.removeAt(nextInt(l.size)).uri
                1 -> if (l.isNotEmpty()) { val i = nextInt(l.size); l[i] = l[i].copy(title = mark + nextInt(9)) }
                2 -> { val uri = "u${nextInt(12)}"; l.removeAll { r -> r.uri == uri }; l.add(0, Rec(uri, nextLong(100, 200))); removed -= uri }
                3 -> l.add(nextInt(l.size + 1), Rec(mark + nextInt(1000) + "x$it", nextLong(100, 200)))
            }
        }
        return l to removed
    }

    @Test fun `three ways - nothing is lost, what was removed stays removed, twice is once`() = many { r ->
        val old = r.records()
        val (native, goneThere) = r.session(old, "n")
        val (page, goneHere) = r.session(old, "p")
        val result = change(native, old, page)
        val uris = result.map { it.uri }
        assertEquals(uris.distinct(), uris, "one file twice")
        val was = old.associateBy { it.uri }
        for (x in (native + page).map { it.uri }.toSet() - goneThere - goneHere) assertTrue(x in uris, "$x is lost: $old / $native / $page -> $result")
        // opened or starred anew on the other side is the only way back
        fun anew(l: List<Rec>, uri: String) = l.any { it.uri == uri && it.t != was[uri]?.t }
        for (x in goneHere) if (!anew(native, x)) assertTrue(x !in uris, "$x is back, the page had removed it")
        for (x in goneThere) if (!anew(page, x)) assertTrue(x !in uris, "$x is back, it had been removed natively")
        for (x in result) assertTrue(x in native || x in page, "made up: $x")
        assertEquals(result, change(result, old, page), "the same change again")
        assertEquals(page, change(old, old, page), "nobody else changed anything: exactly what the page wrote")
        assertEquals(native, change(native, old, old), "a page that changed nothing")
        assertTrue(change(native, null, page).map { it.uri }.containsAll((native + page).map { it.uri }), "unreadable old text")
        assertTrue(change(native, null, page).containsAll(native), "unreadable old text: nothing that is there changes")
    }

    @Test fun `three ways - only the limit takes the recent files away`() = many { r ->
        val old = List(r.nextInt(36, 41)) { Rec("u$it", 1000L - it) }
        var native = old
        repeat(r.nextInt(1, 4)) { native = if (r.nextInt(3) > 0) openedFirst(native, Rec("n$it", 2000L + it)) { x -> x.uri } else native - native.random(r) }
        val opens = r.nextBoolean()
        val dropped = old.random(r)
        val page = if (opens) openedFirst(old, Rec("p", 3000)) { it.uri } else old - dropped
        val result = change(native, old, page, RECENT_MAX)
        assertTrue(result.size <= RECENT_MAX)
        val all = (if (opens) native + page[0] else native - dropped).sortedByDescending { it.t }
        assertEquals(all.take(RECENT_MAX).toSet(), result.toSet())
        assertEquals(result, change(result, old, page, RECENT_MAX))
    }

    @Test fun `two ways - nothing is lost and the same again changes nothing`() = many { r ->
        val a = copy(r.records(), r.records(), r.records(), if (r.nextBoolean()) mapOf("k" to "a") else emptyMap()); val b = copy(r.records(), r.records(), r.records(), mapOf("k" to "b", "l" to "b"))
        val m = migrate(a, b, now)
        fun all(of: (LibraryCopy<Rec>) -> Collection<Entry<Rec>>) { assertEquals((of(a) + of(b)).map { it.record.uri }.toSet(), of(m).map { it.record.uri }.toSet()); assertEquals(of(m).size, of(m).map { it.record.uri }.toSet().size) }
        all { it.recent }; all { it.favourites }; all { it.positions.values }
        assertEquals(a.settings.keys + b.settings.keys, m.settings.keys)
        for (x in m.favourites) { val both = (a.favourites + b.favourites).filter { it.identity == x.identity }; assertTrue(both.all { better(it, x) }, "$x was not the newest of ${both.recs()}") }
        assertEquals(a.seen(), migrate(a, a, now).seen())
        assertEquals(m.seen(), migrate(m, b, now).seen()); assertEquals(m.seen(), migrate(m, a, now).seen())
    }
    /** x is at least as new as other. */
    private fun better(other: Entry<Rec>, x: Entry<Rec>): Boolean {
        fun age(t: Long?) = t?.takeIf { it <= now + 86_400_000 } ?: Long.MIN_VALUE
        return age(x.time) >= age(other.time)
    }

    @Test fun `two ways - with believable different times it does not matter which copy is which`() = many { r ->
        fun sorted(from: Int) = (0 until 70).shuffled(r).take(r.nextInt(45)).map { Rec("u$it", 1000L + it * 2 + from * r.nextInt(2)) }.sortedByDescending { it.t }
        val a = copy(sorted(0).take(40), sorted(0), sorted(0)); val b = copy(sorted(1).take(40), sorted(1), sorted(1))
        val m = migrate(a, b, now)
        assertEquals(m.seen(), migrate(b, a, now).seen())
        assertEquals(m.recent.recs().sortedByDescending { it.t }, m.recent.recs())
        val best = (a.recent + b.recent).recs().groupBy { it.uri }.values.map { v -> v.maxBy { it.t!! } }.sortedByDescending { it.t }
        assertEquals(best.take(RECENT_MAX).map { it.t }, m.recent.recs().map { it.t })
    }

    @Test fun `two ways - 150 places are left, the newest`() {
        val a = copy(positions = List(150) { Rec("a$it", 2L * it) }); val b = copy(positions = List(150) { Rec("b$it", 2L * it + 1) })
        assertEquals((150L until 300).toSet(), migrate(a, b, now).positions.values.map { it.time }.toSet())
    }

    @Test fun `a damaged list with one address twice stays as it is`() {
        val twice = copy(favourites = listOf(f, g, f.copy(t = 3)))
        assertEquals(twice.seen(), migrate(twice, twice, now).seen())
        assertEquals(twice.favourites.recs(), change(twice.favourites.recs(), twice.favourites.recs(), twice.favourites.recs()))
    }
}
