package uz.bitik.rules

/**
 * One record of a list as merging sees it. [record] is whatever the store keeps (it is handed back untouched, with the
 * fields this version does not know) and has to be comparable with equals; [uri] and [id] say which file it is, [time]
 * when it was opened, starred or saved.
 */
class Entry<out R>(val record: R, uri: String? = null, id: String? = null, time: Long? = null, val hasTitle: Boolean = false) {
    val time: Long? = knownTime(time)
    /** An address is there once in a list; a record without one is known by its id, and without both only by itself. */
    val identity: Any = if (!uri.isNullOrEmpty()) uri else if (!id.isNullOrEmpty()) listOf("id", id) else listOf(record)
}

private const val DAY = 86_400_000L

/** The age by which records are compared. A time more than a day ahead was written by a wrong clock, and as the newest it would win for years: it counts as the oldest. */
private fun Entry<*>.age(now: Long): Long = time?.takeIf { it - DAY <= now } ?: Long.MIN_VALUE

// ---------------------------------------------------------------- a change on top of the present state (three ways)

/**
 * [current] with what a page did: it had read [old] and wrote [new]. Only the difference counts, so a page that has not
 * heard of a change made elsewhere does not undo it:
 *
 * - what is in [old] and not in [new] was removed, unless the list was merely cut at [max];
 * - what is only in [new] was added, and a record that differs was changed. Changed here and in [current]: the newer one, the page's if they are even;
 * - removed on one side and changed on the other: it stays removed (a rename does not bring a favourite back), except when its time is
 *   another one: then the file was opened or starred again.
 *
 * [old] is null when it could not be read: then only additions count. The same change applied again changes nothing.
 */
fun <R> withChange(current: List<Entry<R>>, old: List<Entry<R>>?, new: List<Entry<R>>, now: Long, max: Int = Int.MAX_VALUE): List<Entry<R>> {
    val before = old?.let(::byIdentity)
    val after = byIdentity(new)
    val lastKept = old?.indexOfLast { it.identity in after } ?: -1
    val cut = if (old != null && new.size >= max) old.drop(lastKept + 1).mapTo(HashSet()) { it.identity } else emptySet()
    val out = current.filterTo(ArrayList()) { !isRemoved(it, before?.get(it.identity), it.identity in after || it.identity in cut) }
    new.forEachIndexed { i, e ->
        if (after[e.identity] !== e) return@forEachIndexed          // twice in a damaged list: the first one speaks
        val at = out.indexOfFirst { it.identity == e.identity }
        val here = out.getOrNull(at)
        if (!isTaken(here, before?.get(e.identity), e, old == null, now)) return@forEachIndexed
        if (here != null && here.time == e.time) { out[at] = e; return@forEachIndexed }          // a new name: it stays where it is
        if (here != null) out.removeAt(at)
        // where the page has it: behind the nearest record above it that is still there
        val above = (i - 1 downTo 0).firstNotNullOfOrNull { k -> out.indexOfFirst { it.identity == new[k].identity }.takeIf { it >= 0 } }
        out.add(if (above == null) 0 else above + 1, e)
    }
    return if (out.size > max) out.take(max) else out
}

/** The same for records by file key (reading positions, pictures), of which the oldest leave beyond [max]. */
fun <R> withChange(current: Map<String, Entry<R>>, old: Map<String, Entry<R>>?, new: Map<String, Entry<R>>, now: Long, max: Int): Map<String, Entry<R>> {
    val oldestKept = old?.filterKeys { it in new }?.values?.minOfOrNull { it.time ?: Long.MIN_VALUE }
    fun isCut(e: Entry<R>) = new.size >= max && (oldestKept == null || (e.time ?: Long.MIN_VALUE) <= oldestKept)
    val out = LinkedHashMap<String, Entry<R>>()
    for ((key, e) in current) { val was = old?.get(key); if (!isRemoved(e, was, key in new || (was != null && isCut(was)))) out[key] = e }
    for ((key, e) in new) if (isTaken(out[key], old?.get(key), e, old == null, now)) out[key] = e
    return withoutOldest(out, max, now)
}

private fun <R> isRemoved(here: Entry<R>, was: Entry<R>?, stillThere: Boolean) = was != null && !stillThere && here.time == was.time

/** Whether the page's [e] replaces [here] (null: it is not there now); [was] is what the page had read. */
private fun <R> isTaken(here: Entry<R>?, was: Entry<R>?, e: Entry<R>, onlyAdditions: Boolean, now: Long): Boolean = when {
    here == null -> was == null || was.time != e.time
    onlyAdditions || here.record == e.record || was?.record == e.record -> false
    was == null -> e.age(now) > here.age(now)
    // nobody else touched it: the change counts whatever the clock says
    here.record == was.record -> true
    else -> e.age(now) >= here.age(now)
}

private fun <R> byIdentity(list: List<Entry<R>>): Map<Any, Entry<R>> = HashMap<Any, Entry<R>>().apply { for (e in list) if (e.identity !in this) put(e.identity, e) }

private fun <R> withoutOldest(records: LinkedHashMap<String, Entry<R>>, max: Int, now: Long): Map<String, Entry<R>> {
    for (key in oldestBeyond(max, records) { it.age(now) }) records.remove(key)
    return records
}

// ---------------------------------------------------------------- the move from the page's copy (two ways, once)

/** Everything one copy holds. [positions] and [pictures] are by file key, [settings] by their localStorage key. */
class LibraryCopy<out R>(
    val recent: List<Entry<R>> = emptyList(),
    val favourites: List<Entry<R>> = emptyList(),
    val positions: Map<String, Entry<R>> = emptyMap(),
    val pictures: Map<String, Entry<R>> = emptyMap(),
    val settings: Map<String, String> = emptyMap(),
) {
    internal fun newest(now: Long): Long = (recent.asSequence() + favourites + positions.values).maxOfOrNull { it.age(now) } ?: Long.MIN_VALUE
}

/** What the user did on the native screens before the page had spoken: in the lists, by [Entry.identity], and the keys of the [settings] chosen there. Kept until the store is the source. */
class BeforeTheMove(val removedRecent: Set<Any> = emptySet(), val removedFavourites: Set<Any> = emptySet(), val renamedFavourites: Set<Any> = emptySet(), val settings: Set<String> = emptySet()) {
    operator fun plus(b: BeforeTheMove) = BeforeTheMove(removedRecent + b.removedRecent, removedFavourites + b.removedFavourites, renamedFavourites + b.renamedFavourites, settings + b.settings)
}

/**
 * One library out of the page's copy and the native one, when the native store takes over (docs/native-migration.md, "Manba
 * qanday almashadi"). Either can be behind: the WebView writes localStorage to the disk late, the native copy may have
 * missed a call. Which of the two happened cannot be known, so record by record:
 *
 * - what only one copy has stays, except for the oldest beyond the limits, and for what [done] says was removed.
 *   The price: a file removed shortly before the move can come back;
 * - of two versions the newer one counts. A rename leaves no time: [done] knows the latest ones; otherwise a favourite with a title goes before the same
 *   one without;
 * - a setting that [done] names is the native copy's: pictures that were switched off stay off;
 * - what has no time (the other settings, one title or another, the order of equally old records) comes from the copy with the newest record, from
 *   the page if they are even.
 *
 * Two equal copies come out unchanged, and merging the result with one of them again changes nothing.
 */
fun <R> migrate(page: LibraryCopy<R>, native: LibraryCopy<R>, now: Long, done: BeforeTheMove = BeforeTheMove()): LibraryCopy<R> {
    val renamed = native.favourites.filter { it.identity in done.renamedFavourites }.associateBy { it.identity }
    val spoken = LibraryCopy(
        // removed and then added again: it is in the native copy
        page.recent.filter { it.identity !in done.removedRecent },
        page.favourites.filter { it.identity !in done.removedFavourites }.map { renamed[it.identity] ?: it },
        page.positions, page.pictures, page.settings - done.settings,
    )
    val (base, other) = if (native.newest(now) > page.newest(now)) native to spoken else spoken to native
    return LibraryCopy(
        recent = union(base.recent, other.recent, now).take(RECENT_MAX),
        favourites = union(base.favourites, other.favourites, now),
        positions = union(base.positions, other.positions, POSITIONS_MAX, now),
        pictures = union(base.pictures, other.pictures, PICTURES_MAX, now),
        settings = other.settings + base.settings,
    )
}

private fun <R> better(base: Entry<R>, other: Entry<R>?, now: Long): Entry<R> {
    if (other == null) return base
    val a = base.age(now)
    val b = other.age(now)
    return if (b > a || (b == a && other.hasTitle && !base.hasTitle)) other else base
}

/** Both lists keep their own order; between them the newer record comes first. */
private fun <R> union(base: List<Entry<R>>, other: List<Entry<R>>, now: Long): List<Entry<R>> {
    // should a damaged list have an address twice, only the better one of the two is compared, and both stay
    val mine = base.groupingBy { it.identity }.reduce { _, a, b -> better(a, b, now) }
    val theirs = other.groupingBy { it.identity }.reduce { _, a, b -> better(a, b, now) }
    val ours = base.map { if (it === mine[it.identity]) better(it, theirs[it.identity], now) else it }
    val added = other.filter { it.identity !in mine }
    if (added.isEmpty()) return ours
    // the newest from here to the end: one record with a wrong time on top must not let older ones in above the rest
    val newestBelow = LongArray(ours.size + 1) { Long.MIN_VALUE }
    for (i in ours.indices.reversed()) newestBelow[i] = maxOf(ours[i].age(now), newestBelow[i + 1])
    val out = ArrayList<Entry<R>>(ours.size + added.size)
    var i = 0
    for (e in added) {
        while (i < ours.size && newestBelow[i] >= e.age(now)) out += ours[i++]
        out += e
    }
    while (i < ours.size) out += ours[i++]
    return out
}

private fun <R> union(base: Map<String, Entry<R>>, other: Map<String, Entry<R>>, max: Int, now: Long): Map<String, Entry<R>> {
    val all = LinkedHashMap<String, Entry<R>>()
    for ((key, e) in base) all[key] = better(e, other[key], now)
    for ((key, e) in other) if (key !in all) all[key] = e
    return withoutOldest(all, max, now)
}
