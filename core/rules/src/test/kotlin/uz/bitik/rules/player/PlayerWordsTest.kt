package uz.bitik.rules.player

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.i18n.Lang

class PlayerWordsTest {
    @Test fun `times`() {
        assertEquals(listOf("0:00", "0:07", "0:59", "1:00", "12:30", "59:59", "1:00:00", "1:02:03", "100:00:00"), listOf(0L, 7_999, 59_999, 60_000, 750_000, 3_599_999, 3_600_000, 3_723_000, 360_000_000).map(::clock))
        assertEquals("0:00", clock(-1)); assertEquals(NO_LENGTH, lengthText(0)); assertEquals(NO_LENGTH, lengthText(-1)); assertEquals("0:00", lengthText(400)); assertEquals("1:05", lengthText(65_000))
    }

    @Test fun `every error has its own words, for a video and for a sound, in every language`() {
        for (lang in Lang.entries) assertEquals(6, MediaKind.entries.flatMap { kind -> PlayerError.entries.map { it.text(kind, lang) } }.toSet().size, "$lang")
        for (kind in MediaKind.entries) for (error in PlayerError.entries) assertEquals(Lang.entries.size, Lang.entries.map { error.text(kind, it) }.toSet().size, "$kind $error is not in the dictionary")
    }

    @Test fun `what Android's player says of an error`() {
        assertEquals(PlayerError.UNREADABLE, PlayerError.ofMediaPlayer(-1004)); assertEquals(PlayerError.DAMAGED, PlayerError.ofMediaPlayer(-1007))
        for (other in listOf(-1010, -110, 0, Int.MIN_VALUE)) assertEquals(PlayerError.UNPLAYABLE, PlayerError.ofMediaPlayer(other))
    }

    private val hour = 3_600_000L
    private fun at(position: Long, length: Long = hour, status: PlayerStatus = PlayerStatus.PAUSED, canSeek: Boolean = true) = placeOf(PlayerState(status, position, length, canSeek = canSeek))

    @Test fun `a place worth keeping`() {
        assertEquals(Place.Keep(600_000, hour), at(600_000)); assertEquals(Place.Keep(10_000, hour), at(10_000))
        assertEquals(Place.Forget, at(9_999)); assertEquals(Place.Forget, at(hour, status = PlayerStatus.ENDED))
        assertEquals(Place.Forget, at(hour - 180_000)); assertTrue(at(hour - 180_001) is Place.Keep)          // a twentieth of an hour
        assertEquals(Place.Forget, at(3 * hour - 180_000, 3 * hour)); assertTrue(at(3 * hour - 180_001, 3 * hour) is Place.Keep)
        assertEquals(Place.Forget, at(100_000, 299_999)); assertTrue(at(100_000, 300_000) is Place.Keep)
        for (status in listOf(PlayerStatus.PREPARING, PlayerStatus.FAILED)) assertEquals(Place.Leave, at(600_000, status = status))
        assertEquals(Place.Leave, at(600_000, 0, canSeek = false))
    }

    @Test fun `where it begins`() {
        assertEquals(600_000, beginAt(600_000, hour, hour)); assertEquals(600_000, beginAt(600_000, hour, hour - 40))
        assertEquals(0, beginAt(600_000, hour, hour + 5_000)); assertEquals(600_000, beginAt(600_000, 0, hour))
    }
}
