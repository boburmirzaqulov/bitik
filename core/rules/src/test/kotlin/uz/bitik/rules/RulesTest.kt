package uz.bitik.rules

import uz.bitik.i18n.Lang
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the page has no answer for, or what is worth reading as an example. */
class RulesTest {
    private val tashkent = TimeZone.getTimeZone("Asia/Tashkent")
    private fun recent(uri: String, name: String, t: Long? = 0, mime: String = "") = RecentFile(uri, name, extensionOf(name), mime, 1, t, fileKey(name, 1))
    private fun favourite(uri: String, name: String, title: String? = null) = Favourite("f$uri", uri, null, name, title, extensionOf(name), "", 1, 0, false, fileKey(name, 1))

    @Test fun `Uzbek names are found however they are typed`() {
        for ((typed, name) in listOf("ŞARTNOMA" to "şartnoma.pdf", "çek" to "ÇEK.pdf", "ö'z" to "ÖʻZ.pdf", "o'zbek" to "Oʻzbek.pdf", "o‘zbek" to "o`zbek.pdf", "ğalaba" to "ĞALABA.txt", "ҳисобот" to "ҲИСОБОТ.xlsx", "ўқув" to "ЎҚУВ.doc"))
            assertTrue(Query(typed).finds(name, null), "$typed in $name")
        assertTrue(!Query("shartnoma").finds("şartnoma.pdf", null), "the home page compares letters; the two alphabets are one only inside a document")
    }

    @Test fun `a new day begins at midnight of the phone's own zone`() {
        val now = 1766735280000          // 12:48 in Tashkent
        val midnight = now - (12 * 60 + 48) * 60_000L
        assertEquals(DayHeading.Today, DayHeading.of(midnight, now, tashkent))
        assertEquals(DayHeading.Yesterday, DayHeading.of(midnight - 1, now, tashkent))
        assertEquals(DayHeading.Today, DayHeading.of(now + 400L * 86_400_000, now, tashkent), "the clock was set back")
        assertEquals("" to DayHeading.Today, clockTime(null, tashkent) to DayHeading.of(null, now, tashkent))
    }

    @Test fun `groups keep the stored order also when the times do not`() {
        val now = 1766735280000; val day = 86_400_000L
        val groups = recentGroups(listOf(recent("a", "a", now), recent("b", "b", now - day), recent("c", "c", now + 9 * day), recent("content://org.telegram.x/1", "t", now)), emptyList(), Query(""), now, tashkent)
        assertEquals(listOf(DayHeading.Today to listOf("a", "c"), DayHeading.Yesterday to listOf("b")), groups.map { g -> g.heading to g.entries.map { it.file.uri } })
    }

    @Test fun `a name from another app cannot be endless`() {
        assertEquals("a.pdf", limitedName("a.pdf"))
        val long = limitedName("n".repeat(1_000_000) + ".docx")
        assertEquals(NAME_MAX, long.length); assertEquals(Kind.DOCX, FileType.of(long, "").kind)
        val emoji = limitedName("😀".repeat(600) + "x")          // the cut falls into the middle of one
        assertEquals(NAME_MAX - 1, emoji.length); assertTrue(emoji[0].isHighSurrogate())
    }

    @Test fun `only favourites and photos of the recent list may have a picture`() {
        val recents = listOf(recent("a", "hujjat.pdf"), recent("b", "rasm.jpg"), recent("content://org.telegram.x/1", "tg.jpg"), recent("d", "nomsiz", mime = "image/png"), recent("e", ""), recent("f", "x.png").copy(fileKey = ""))
        assertEquals(setOf("rasm.jpg|1", "nomsiz|1", "shartnoma.docx|1"), allowedPictures(listOf(favourite("c", "shartnoma.docx"), favourite("g", "")), recents))
    }

    @Test fun `the cover of a removed favourite waits for the undo, and no longer`() {
        val keeper = PictureKeeper(); val f = favourite("a", "a.pdf"); val kept = listOf("a.pdf|1", "begona.pdf|1")
        assertEquals(listOf("begona.pdf|1"), keeper.toDrop(kept, listOf(f), emptyList(), 0)); assertNull(keeper.nextCheck())
        assertEquals(listOf("begona.pdf|1"), keeper.toDrop(kept, emptyList(), emptyList(), 100))
        assertEquals(100 + PICTURE_GRACE, keeper.nextCheck())
        assertEquals(listOf("begona.pdf|1"), keeper.toDrop(kept, emptyList(), emptyList(), 99 + PICTURE_GRACE), "asked again: the wait does not start anew")
        assertEquals(kept, keeper.toDrop(kept, emptyList(), emptyList(), 100 + PICTURE_GRACE))
        assertEquals(emptyList(), keeper.toDrop(kept.take(1), listOf(f), emptyList(), 101 + PICTURE_GRACE), "starred again")
    }

    @Test fun `the line under a name`() {
        val pdf = FileType.of("a.pdf", "")
        assertEquals("PDF · 7 / 12-betda qolgansiz", metaLine(pdf, 5, ReadingPosition(0.5, 6, 0.0, 12, 0), Lang.UZ))
        assertEquals("PDF · 2,4 MB", metaLine(pdf, 2_516_582, null, Lang.UZ)); assertEquals("PDF", metaLine(pdf, null, null, Lang.UZ))
    }
}
