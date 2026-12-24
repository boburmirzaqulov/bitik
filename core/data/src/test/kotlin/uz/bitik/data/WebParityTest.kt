package uz.bitik.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** This module against the page: web-parity.json holds what the page's own functions answer (tests/data-parity.test.js makes it). */
class WebParityTest {
    @get:Rule val folder = TemporaryFolder()

    private val fixture = JsonText.fields(assertNotNull(javaClass.getResource("/web-parity.json")).readText().trim())!!

    private fun strings(raw: String?) = JsonText.items(raw!!)!!.map { JsonText.string(it)!! }
    private fun pairs(name: String) = JsonText.items(fixture.getValue(name))!!.map { strings(it) }.also { assertTrue(it.size >= 5, name) }

    @Test fun `both sides copy the same keys, up to the same length`() {
        assertEquals(strings(fixture["keys"]).toSet(), WebKeys.ALL)
        assertEquals(strings(fixture["keys"]).size, WebKeys.ALL.size)
        assertEquals(JsonText.int(fixture["max"]), WebKeys.MAX_TEXT)
        assertTrue("bitik.doc.v1" !in WebKeys.ALL && "bitik.errlog.v1" !in WebKeys.ALL)
    }

    @Test fun `fingerprints, folding and extensions`() {
        for ((text, want) in pairs("digests")) assertEquals(want, digest(text))
        for ((text, want) in pairs("folds")) assertEquals(want, foldForSearch(text))
        for ((text, want) in pairs("extensions")) assertEquals(want, WebMapper.extensionOf(text), text)
    }

    @Test fun `a file key is the page's or unknown, never another one`() {
        val unknown = ArrayList<String>()
        for ((record, want) in pairs("fileKeys")) {
            val recent = (WebMapper.map(WebKeys.RECENT, "[$record]").rows as Rows.Recent).rows.single().fileKey
            val favourite = (WebMapper.map(WebKeys.FAVOURITES, "[$record]").rows as Rows.Favourites).rows.single().fileKey
            assertEquals(recent, favourite)
            if (recent == null) unknown += record else assertEquals(want, recent, record)
        }
        val sizes = listOf("1.5", "1e-7", "\"123\"", "\"0\"", "\"abc\"", "true", "[]", "[5]", "{}", "12345678901234567890", "9007199254740993", "1e21", "1E400")
        assertEquals(sizes.map { """{"uri":"u","name":"a.pdf","size":$it}""" } + listOf("""{"uri":"u","size":1}""", """{"uri":"u","name":"kesik \ud83d","size":7}"""), unknown)
    }

    @Test fun `lists and searches show what the page shows, in its order`() = runBlocking {
        val db = testDatabase(File(folder.root, "test.db"))
        try {
            val store = MirrorStore({ db }, { 0 }) { place, e -> throw AssertionError(place, e) }
            store.set(WebKeys.RECENT, JsonText.string(fixture["recents"])!!); store.set(WebKeys.FAVOURITES, JsonText.string(fixture["favourites"])!!)
            val library = LibraryRepository { db }
            val searches = JsonText.items(fixture.getValue("searches"))!!.map { JsonText.fields(it)!! }
            assertTrue(searches.size > 15)
            for (s in searches) {
                val query = JsonText.string(s["query"])!!
                assertEquals(strings(s["recents"]), library.findRecentFiles(query).map { it.uri }, "recent files for ${JsonText.quote(query)}")
                assertEquals(strings(s["favourites"]), library.findFavourites(query).map { it.uri }, "favourites for ${JsonText.quote(query)}")
            }
            val all = searches.first { it["query"] == "\"\"" }
            assertEquals(strings(all["recents"]), library.recentFiles().first().map { it.uri })
            assertEquals(strings(all["favourites"]), library.favourites().first().map { it.uri })
        } finally { db.close() }
    }

}
