package uz.bitik.data

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class DigestTest {
    /** The same pairs are checked against digest() of web/store.js in tests/web/store.test.js: change both or none. */
    @Test fun `the fingerprint is the one the page computes`() {
        for ((text, want) in VECTORS) assertEquals(want, digest(text), text)
        assertNotEquals(digest("ab"), digest("ba"))
    }

    private companion object {
        val VECTORS = listOf("" to "811c9dc51b873593", "bitik" to "b2c7c6506bd65e32", "Özbekça 😀 \uD83D" to "4f753861773403cf")
    }
}
