package uz.bitik.muharrir

import org.junit.Assert.assertEquals
import org.junit.Test
import uz.bitik.rules.player.PlayerError

/** What of the player's joints needs no phone. The rest is tests/device/places.test.js. */
class PhoneEngineTest {
    @Test fun `the picture keeps its shape and is as large as it fits, upright and on its side`() {
        assertEquals(1080 to 608, fitted(1080, 2400, 1920, 1080))
        assertEquals(1920 to 1080, fitted(2400, 1080, 1920, 1080))
        assertEquals(608 to 1080, fitted(2400, 1080, 1080, 1920))
        assertEquals("a small one is enlarged", 1080 to 1080, fitted(1080, 2400, 64, 64))
        assertEquals("not known yet", 1080 to 2400, fitted(1080, 2400, 0, 0))
        assertEquals("a strip", 1080 to 1, fitted(1080, 2400, 30000, 2))
    }

    @Test fun `a picture that the phone cannot decode is an error, a sound is not, nor is anything else that MediaPlayer mentions`() {
        assertEquals(PlayerError.UNPLAYABLE, errorIn(805))
        for (other in listOf(1, 3, 700, 701, 702, 703, 800, 801, 802, 804, 901, 902)) assertEquals("$other", null, errorIn(other))
    }

    @Test fun `the journal hears a type and nothing that another app could have put in its place`() {
        assertEquals("video/mp4", mediaType("video/mp4"))
        assertEquals("audio/x-ms-wma", mediaType("audio/x-ms-wma"))
        for (no in listOf(null, "", "video/*", "text/plain", "video/mp4; name=oila.mp4", "video/content://a/b", "video/" + "a".repeat(41))) assertEquals("$no", "", mediaType(no))
    }
}
