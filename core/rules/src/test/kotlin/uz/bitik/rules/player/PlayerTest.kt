package uz.bitik.rules.player

import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.rules.player.PlayerStatus.ENDED
import uz.bitik.rules.player.PlayerStatus.FAILED
import uz.bitik.rules.player.PlayerStatus.PAUSED
import uz.bitik.rules.player.PlayerStatus.PLAYING
import uz.bitik.rules.player.PlayerStatus.PREPARING

class PlayerTest {
    /** An engine and a phone that note what they are told, and refuse what the real ones would. */
    private class Desk(kind: MediaKind = MediaKind.VIDEO, begin: Kept = Kept()) : Engine, Player.Phone {
        val told = ArrayList<String>()
        var isPrepared = false
        var runs = false
        var isQuiet = false
        var hasSound = false
        var refuses = false
        var seeks = 0
        override var position = 0L
        override var buffered: Long? = null
        lateinit var shown: PlayerState
        val player = Player(kind, this, this, begin)

        private fun engine(what: String) { check(isPrepared) { "$what: the engine has no file" }; told += what }
        override fun play() { engine("play"); check(!runs); runs = true }
        override fun pause() { engine("pause"); check(runs); runs = false }
        override fun seek(to: Long, exact: Boolean) { engine("seek $to" + if (exact) "" else " roughly"); check(seeks++ == 0) { "it is still on its way" }; position = to }
        override fun quiet(on: Boolean) { engine("quiet $on"); isQuiet = on }
        override fun show(state: PlayerState) { shown = state }
        override fun takeSound(): Boolean { check(!hasSound); told += "sound"; hasSound = !refuses; return hasSound }
        override fun leaveSound() { check(hasSound); check(!runs) { "still playing" }; told += "no sound"; hasSound = false }

        fun prepared(length: Long = 100_000, canSeek: Boolean = true, hasPicture: Boolean = true, hasSound: Boolean = true) { isPrepared = true; player.prepared(Media(length, canSeek, hasPicture, hasSound)) }
        fun sought() { seeks = 0; player.sought() }
        /** As MediaPlayer does: it stands still, and only then says so. */
        fun ended() { runs = false; position = player.state.length; player.ended() }
        fun released() { isPrepared = false; runs = false; seeks = 0; player.released() }
        fun failed(error: PlayerError = PlayerError.UNPLAYABLE) { isPrepared = false; runs = false; player.failed(error) }
        fun said(vararg right: String, act: () -> Unit) { told.clear(); act(); assertEquals(right.toList(), told.toList()) }
        val status get() = player.state.status
    }
    private fun playing(kind: MediaKind = MediaKind.VIDEO, length: Long = 100_000, hasPicture: Boolean = kind == MediaKind.VIDEO) = Desk(kind).apply { player.front(true); prepared(length, hasPicture = hasPicture); assertEquals(PLAYING, status); told.clear() }

    @Test fun `it plays as soon as it is prepared and in front, whichever comes first`() {
        Desk().run { said { player.front(true) }; assertEquals(PREPARING, status); said("sound", "play") { prepared() }; assertEquals(PLAYING, status) }
        Desk().run { said { prepared() }; said("sound", "play") { player.front(true) }; assertEquals(PLAYING, status) }
    }

    @Test fun `left before it was prepared, it plays when it is back`() {
        Desk().run { player.front(true); player.front(false); said { prepared() }; said("sound", "play") { player.front(true) } }
        Desk().run { player.front(true); player.front(false); player.front(true); said("sound", "play") { prepared() } }
    }

    @Test fun `in the background it is still, and back it is as it was left`() {
        playing().run { said("pause", "no sound") { player.front(false) }; said("sound", "play") { player.front(true) } }
        playing().run { player.pause(); said { player.front(false); player.front(true) }; assertEquals(PAUSED, status) }
        playing().run { player.rest(); player.front(false); assertFalse(player.state.moves); player.rest(); player.front(true); assertTrue(player.state.hasControls && player.state.moves) }
    }

    @Test fun `play and pause`() = playing().run {
        said("pause", "no sound") { player.toggle() }; assertEquals(PAUSED, status)
        said("sound", "play") { player.toggle() }; assertEquals(PLAYING, status)
        said { player.play() }
        Desk().run { player.front(true); player.toggle(); said { prepared() }; assertEquals(PAUSED, status) }          // paused before there was anything to pause
    }

    @Test fun `ten seconds from where it is on its way to, and not beyond the ends`() = playing().run {
        position = 30_000; player.tick()
        said("seek 40000") { player.ahead() }; said { player.ahead(); player.ahead() }          // the engine is asked again when it has arrived
        assertEquals(60_000, player.state.position); assertTrue(player.state.isLate)
        said("seek 60000") { sought() }; sought(); assertFalse(player.state.isLate); assertEquals(PLAYING, status)
        position = 4_000; player.tick(); player.back(); sought(); assertEquals(0, player.state.position); assertEquals(PLAYING, status)
        position = 95_000; player.tick(); said("seek 100000", "pause", "no sound") { player.ahead() }; sought(); assertEquals(ENDED, status)
        said("seek 90000") { player.back() }; assertEquals(PAUSED, status)
    }

    @Test fun `under the finger it is still, the picture follows, and it plays on`() = playing().run {
        said("pause", "seek 20000 roughly") { player.drag(20_000) }
        said { player.drag(30_000); player.drag(40_000) }
        assertEquals(PLAYING, status); assertTrue(player.state.isDragged && player.state.hasControls && !player.state.hides)
        position = 20_000; player.tick(); assertEquals(40_000, player.state.position)
        said("seek 40000 roughly") { sought() }
        said("play") { player.drop() }; said("seek 40000") { sought() }          // the same place, but now exactly
        said { sought() }; assertEquals(PLAYING, status)
        said("pause", "seek 100000 roughly") { player.drag(1_000_000) }; assertEquals(PLAYING, status); sought()          // past the end and back again
        player.drag(50_000); sought(); said("seek 50000", "play") { player.drop() }
    }

    @Test fun `let go at the end it has ended, paused it stays paused`() {
        playing().run { player.drag(100_000); sought(); said("seek 100000", "no sound") { player.drop() }; assertEquals(ENDED, status) }
        playing().run { player.pause(); player.drag(5_000); player.drop(); sought(); sought(); assertEquals(PAUSED, status); assertFalse(runs) }
        playing().run { player.drag(5_000); said("no sound") { player.front(false) }; assertFalse(player.state.isDragged); sought(); said("sound", "play") { player.front(true) } }
    }

    @Test fun `the end, and from the beginning again`() = playing().run {
        said("no sound") { ended() }; assertEquals(ENDED, status); assertEquals(100_000, player.state.position); assertTrue(player.state.hasControls)
        said("seek 0", "sound", "play") { player.toggle() }; assertEquals(PLAYING, status); assertEquals(0, player.state.position)
        sought(); player.drag(3_000); ended(); assertEquals(PLAYING, status)
    }

    @Test fun `sent back just before it comes to the end, it plays on from there`() = playing().run {
        position = 99_900; player.tick(); player.back()
        said("play") { ended() }; assertEquals(PLAYING, status); assertEquals(89_900, player.state.position); assertTrue(runs)          // it stood still by itself, and nobody else would start it again
        said { sought() }; assertTrue(runs)
        playing().run { player.back(); said { player.pause(); told.clear(); ended() }; assertEquals(PAUSED, status) }
    }

    @Test fun `the sound is gone for good, for a while, for a word`() {
        playing().run { said("pause", "no sound") { player.sound(SoundChange.LOST) }; said { player.sound(SoundChange.BACK) }; assertEquals(PAUSED, status) }
        playing().run { said("pause") { player.sound(SoundChange.AWAY) }; assertEquals(PAUSED, status); said("play") { player.sound(SoundChange.BACK) }; assertEquals(PLAYING, status) }
        playing().run { said("quiet true") { player.sound(SoundChange.QUIET) }; assertEquals(PLAYING, status); said("quiet false") { player.sound(SoundChange.BACK) } }
        playing().run { player.sound(SoundChange.QUIET); said("quiet false", "pause") { player.sound(SoundChange.AWAY) }; said("play") { player.sound(SoundChange.BACK) } }
        playing().run { player.sound(SoundChange.QUIET); said("pause", "quiet false", "no sound") { player.pause() } }
    }

    @Test fun `what somebody does while the sound is away`() {
        playing().run { player.sound(SoundChange.AWAY); said("no sound") { player.pause() }; said { player.sound(SoundChange.BACK) }; assertEquals(PAUSED, status) }
        playing().run { player.sound(SoundChange.AWAY); said("no sound", "sound", "play") { player.toggle() }; assertEquals(PLAYING, status) }          // wanted now
        playing().run { player.sound(SoundChange.AWAY); said("no sound") { player.front(false) }; said("sound", "play") { player.front(true) } }
    }

    @Test fun `no sound to be had, a call is going on`() = Desk().run {
        refuses = true; player.front(true); said("sound") { prepared() }; assertEquals(PAUSED, status)
        assertTrue(player.state.isBusy)          // and it says so, until something else is done
        said("sound") { player.play() }; assertEquals(PAUSED, status); assertTrue(player.state.isBusy); player.tick(); assertTrue(player.state.isBusy)
        player.pause(); assertFalse(player.state.isBusy); player.play(); assertTrue(player.state.isBusy); player.front(false); assertFalse(player.state.isBusy); player.front(true)
        refuses = false; said("sound", "play") { player.play() }; assertFalse(player.state.isBusy)
    }

    @Test fun `without a sound of its own it leaves everybody else's alone`() = Desk().run {
        player.front(true); said("play") { prepared(hasSound = false) }; said { player.unplugged(); player.sound(SoundChange.LOST) }; assertEquals(PLAYING, status); said("pause") { player.pause() }
    }

    @Test fun `without the headphones nothing goes on aloud`() {
        playing().run { said("pause", "no sound") { player.unplugged() }; assertEquals(PAUSED, status) }
        playing().run { player.sound(SoundChange.AWAY); player.unplugged(); said { player.sound(SoundChange.BACK) } }
        playing().run { player.front(false); player.unplugged(); said { player.front(true) } }
        Desk().run { player.front(true); player.unplugged(); said { prepared() } }
    }

    @Test fun `the activity is made again`() {
        val old = playing().apply { position = 42_000; player.tick(); player.front(false) }.player.kept
        assertEquals(Kept(42_000, isOn = true, length = 100_000), old)
        Desk(begin = old).run { player.front(true); said("seek 42000", "sound", "play") { prepared() }; assertEquals(42_000, player.state.position) }
        Desk(begin = old.copy(isOn = false)).run { player.front(true); said("seek 42000") { prepared() }; assertEquals(PAUSED, status) }
        Desk(begin = old).run { assertEquals(old, player.kept) }          // and once more before it was prepared
        val end = playing().apply { ended() }.player.kept
        Desk(begin = end).run { player.front(true); prepared(); assertEquals(ENDED, status); sought(); said("seek 0", "sound", "play") { player.play() } }
        Desk(begin = old).run { player.front(true); said("sound", "play") { prepared(length = 60_000) } }          // another file by now
        Desk(begin = old.copy(length = 0)).run { player.front(true); prepared(canSeek = false); assertEquals(0, player.state.position) }
    }

    @Test fun `prepared a second time it goes on where it was`() = playing().run {
        position = 42_000; player.tick(); player.front(false); said { released() }; assertEquals(PREPARING, status)
        said { player.front(true) }; said("seek 42000", "sound", "play") { prepared() }
        said("no sound") { released() }          // also while it plays: it is not told to pause what it does not have
    }

    @Test fun `an error is the end of it`() {
        for (before in listOf(Desk().apply { player.front(true) }, playing(), playing().apply { player.drag(5_000) })) before.run {
            failed(PlayerError.DAMAGED); assertEquals(FAILED, status); assertEquals(PlayerError.DAMAGED, player.state.error); assertFalse(hasSound); assertTrue(player.state.hasControls)
            said { player.play(); player.toggle(); player.ahead(); player.drag(5); player.drop(); player.front(false); player.front(true); player.tick(); player.sought(); player.ended(); player.prepared(Media(5, true, true)); failed() }
            assertEquals(PlayerError.DAMAGED, player.state.error)
        }
    }

    @Test fun `the controls go by themselves only while a picture plays and nobody needs them`() {
        fun Desk.hidden(): Boolean { player.rest(); return !player.state.hasControls }
        Desk().run { player.front(true); assertFalse(player.state.hides); assertFalse(hidden()) }
        playing().run { assertTrue(player.state.hides); assertTrue(hidden()); assertFalse(player.state.hides); player.pause(); assertTrue(player.state.hasControls); assertFalse(hidden()) }
        playing().run { player.rest(); player.reader(true); assertTrue(player.state.hasControls); assertFalse(hidden()); player.tapped(); assertTrue(player.state.hasControls); player.reader(false); assertTrue(hidden()) }
        playing().run { player.drag(5); assertFalse(hidden()); player.drop(); assertTrue(hidden()) }
        playing().run { player.rest(); ended(); assertTrue(player.state.hasControls) }
        playing().run { player.rest(); player.sound(SoundChange.AWAY); assertTrue(player.state.hasControls) }
        playing().run { player.rest(); player.unplugged(); assertTrue(player.state.hasControls) }
        playing(MediaKind.SOUND).run { assertFalse(player.state.hides); assertFalse(hidden()); player.tapped(); assertTrue(player.state.hasControls) }
        playing(hasPicture = false).run { assertFalse(hidden()) }          // a video file without a picture
    }

    @Test fun `a tap shows and hides them, a key shows them, and each use lets them stay as long again`() = playing().run {
        player.tapped(); assertFalse(player.state.hasControls); player.tapped(); assertTrue(player.state.hasControls && player.state.hides)
        player.tapped(); val before = player.state.calls; player.ahead(); assertTrue(player.state.hasControls); assertEquals(before + 1, player.state.calls)
    }

    @Test fun `paused, only a tap puts them away, and they stay away until the next one`() {
        playing().run {
            player.pause(); assertFalse(player.state.hides); player.rest(); assertTrue(player.state.hasControls)
            player.tapped(); assertFalse(player.state.hasControls); player.tick(); player.rest(); assertFalse(player.state.hasControls); assertEquals(PAUSED, status)
            player.tapped(); assertTrue(player.state.hasControls); assertFalse(player.state.hides)
            player.tapped(); player.reader(true); assertTrue(player.state.hasControls); player.tapped(); assertTrue(player.state.hasControls)
        }
        playing().run { ended(); player.tapped(); assertFalse(player.state.hasControls); player.front(false); player.front(true); assertTrue(player.state.hasControls) }
        playing(MediaKind.SOUND).run { player.pause(); player.tapped(); assertTrue(player.state.hasControls) }
        Desk().run { player.front(true); player.tapped(); assertTrue(player.state.hasControls) }
    }

    @Test fun `without a length there is no way to another place`() = Desk().run {
        player.front(true); prepared(length = -1); assertFalse(player.state.canSeek); assertEquals(0, player.state.length)
        said { player.ahead(); player.back(); player.drag(5_000); player.drop() }; assertFalse(player.state.isDragged)
        position = 5_000; player.tick(); assertEquals(5_000, player.state.position)
        runs = false; player.ended(); assertEquals(ENDED, status); assertEquals(5_000, player.state.position); said("sound", "play") { player.play() }; assertEquals(0, player.state.position)
    }

    @Test fun `it looks where the engine is, but not while that is on its way`() = playing().run {
        position = 7_000; buffered = 50_000; player.tick(); assertEquals(7_000, player.state.position); assertEquals(50_000, player.state.buffered); assertTrue(player.state.moves)
        player.ahead(); position = 7_100; player.tick(); assertEquals(17_000, player.state.position)
        player.pause(); assertTrue(player.state.moves)
        seeks = 0; repeat(16) { player.tick() }          // it never says that it has arrived
        assertFalse(player.state.moves); said("seek 17100") { player.ahead() }
    }

    @Test fun `an answer that comes too late is not about the next place`() = playing().run {
        fun late() { seeks = 0; repeat(16) { player.tick() } }
        player.ahead(); late(); player.ahead(); assertTrue(player.state.isLate)
        player.sought(); assertTrue(player.state.isLate); sought(); assertFalse(player.state.isLate)          // first the late one, then its own
        // one that never comes costs the next place its own answer, but only that one
        player.ahead(); late(); player.ahead(); sought(); assertTrue(player.state.isLate); late(); assertFalse(player.state.isLate)
        player.ahead(); sought(); assertFalse(player.state.isLate)
        player.back(); late(); released(); prepared(); sought(); assertFalse(player.state.isLate)          // and one that was let go of owes nothing
    }

    /** Whatever happens in whatever order: [Desk] refuses what a real engine would, and what is shown is true. */
    @Test fun `any order at all`() {
        repeat(3_000) { seed ->
            val r = Random(seed)
            val desk = Desk(if (r.nextBoolean()) MediaKind.VIDEO else MediaKind.SOUND)
            val done = ArrayList<String>()
            val p = desk.player
            var inFront = false
            var hasReader = false
            try {
                repeat(60) {
                    val before = desk.status
                    val what = r.nextInt(20)
                    done += "$what"
                    when (what) {
                        0 -> if (before == PREPARING) desk.prepared(if (r.nextInt(5) == 0) 0 else 100_000, hasPicture = r.nextBoolean(), hasSound = r.nextInt(4) > 0)
                        1 -> if (r.nextInt(8) == 0) desk.failed()
                        2 -> if (desk.runs) { desk.ended() }
                        3, 4 -> if (desk.seeks > 0) desk.sought()
                        5 -> p.toggle(); 6 -> p.play(); 7 -> p.pause(); 8 -> p.back(); 9 -> p.ahead()
                        10 -> p.drag(r.nextLong(-5, 110_000)); 11 -> p.drop(); 12 -> p.tapped(); 13 -> p.rest()
                        14, 15 -> { inFront = !inFront; p.front(inFront) }
                        16 -> { val c = SoundChange.entries[r.nextInt(4)]; p.sound(c) }
                        17 -> p.unplugged(); 18 -> { hasReader = !hasReader; p.reader(hasReader) }
                        19 -> if (desk.isPrepared && r.nextInt(3) == 0) desk.released() else p.tick()
                    }
                    val s = p.state
                    if (desk.runs) check(inFront && s.status == PLAYING && !s.isDragged) { "it plays" }
                    if (s.status == PLAYING) check(inFront.not() || desk.runs || s.isDragged) { "it says that it plays" }
                    check(desk.hasSound.not() || inFront) { "it keeps the sound in the background" }
                    if (!s.hasControls) check(s.status != FAILED && s.status != PREPARING && s.hasPicture && !s.isDragged && !hasReader) { "no controls" }
                    check(s.position in 0..maxOf(s.length, if (s.length == 0L) Long.MAX_VALUE else 0)) { "at ${s.position} of ${s.length}" }
                    if (before == PLAYING && s.status != PLAYING) check(s.hasControls) { "it has stopped, and there are no controls" }
                    if (s.isBusy) check(s.status != PLAYING) { "it plays and says that it cannot" }
                    check((s.error != null) == (s.status == FAILED))
                    check(what in 6..6 || before != FAILED || s.status == FAILED)
                }
            } catch (e: IllegalStateException) { throw AssertionError("seed $seed, after ${done.joinToString(" ")}: ${e.message}", e) }
        }
    }

    @Test fun `nothing is shown twice`() {
        var shows = 0
        val player = Player(MediaKind.VIDEO, object : Engine { override fun play() {}; override fun pause() {}; override fun seek(to: Long, exact: Boolean) {}; override fun quiet(on: Boolean) {}; override val position = 0L },
            object : Player.Phone { override fun show(state: PlayerState) { shows++ }; override fun takeSound() = true; override fun leaveSound() {} })
        player.front(true); assertEquals(1, shows); player.prepared(Media(5_000, hasPicture = true)); assertEquals(2, shows)
        player.tick(); player.reader(false); player.front(true); assertEquals(2, shows)
        assertNull(player.state.buffered)
    }
}
