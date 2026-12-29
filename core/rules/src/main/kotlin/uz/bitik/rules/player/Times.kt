package uz.bitik.rules.player

/** "0:07", "12:30", "1:02:03". Seconds that are over, not the nearest: at the end it is the length itself. */
fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (s < 3600) "${s / 60}:${two(s % 60)}" else "${s / 3600}:${two(s / 60 % 60)}:${two(s % 60)}"
}

/** The length of a file that does not say it. */
const val NO_LENGTH = "–:––"

fun lengthText(ms: Long): String = if (ms > 0) clock(ms) else NO_LENGTH

/** What is to be done about the place where somebody stopped. Nothing keeps it yet. */
sealed interface Place {
    /** [length]: of the file, to know it again by ([beginAt]). */
    data class Keep(val at: Long, val length: Long) : Place
    /** It was seen to its end or hardly begun: the next time it begins at the beginning. */
    data object Forget : Place
    /** Nothing was learned: it never came as far as playing. What was kept before stays. */
    data object Leave : Place
}

/** A song and a short clip are begun anew. */
private const val WORTH_LENGTH = 5 * 60_000L
private const val HARDLY_BEGUN = 10_000L
/** The names at the end of a film: a twentieth of it, and not more than this. */
private const val LAST_MOST = 3 * 60_000L

fun placeOf(state: PlayerState): Place = when {
    state.status == PlayerStatus.PREPARING || state.status == PlayerStatus.FAILED || !state.canSeek -> Place.Leave
    state.length < WORTH_LENGTH || state.position < HARDLY_BEGUN || state.position >= state.length - minOf(state.length / 20, LAST_MOST) -> Place.Forget
    else -> Place.Keep(state.position, state.length)
}

/** The same file is as long as before; another phone or another Android may count the last frame differently. */
private const val SAME_LENGTH = 1000L

/** Where a file begins that is [length] long, when somebody stopped at [kept] of one that was [of] long; 0: how long that was is not known, and the place is taken as it is. */
fun beginAt(kept: Long, of: Long, length: Long): Long = if (of > 0 && kotlin.math.abs(of - length) > SAME_LENGTH) 0 else kept
