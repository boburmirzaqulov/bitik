package uz.bitik.data

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** From the texts the page stores to rows, and back. */
class WebMapperTest {
    private fun recents(text: String) = (WebMapper.map(WebKeys.RECENT, text).rows as Rows.Recent).rows
    private fun favourites(text: String) = (WebMapper.map(WebKeys.FAVOURITES, text).rows as Rows.Favourites).rows
    private fun positions(text: String) = (WebMapper.map(WebKeys.POSITIONS, text).rows as Rows.Positions).rows
    private fun thumbnails(text: String) = (WebMapper.map(WebKeys.THUMBNAILS, text).rows as Rows.Thumbnails).rows

    @Test fun `what the page writes is held by the rows alone`() {
        for ((key, text) in listOf(WebKeys.RECENT to Samples.RECENT, WebKeys.FAVOURITES to Samples.FAVOURITES, WebKeys.POSITIONS to Samples.POSITIONS, WebKeys.THUMBNAILS to Samples.THUMBNAILS)) {
            val c = WebMapper.map(key, text)
            assertNull(c.text, "$key: the text had to be kept beside the rows")
            assertTrue(c.count >= 2); assertEquals(text, c.original())
        }
        for (key in listOf(WebKeys.RECENT, WebKeys.FAVOURITES)) assertEquals(WebContent(key, WebMapper.map(key, "x").rows, null), WebMapper.map(key, "[]"))
    }

    @Test fun `recent files`() {
        val (pdf, photo) = recents(Samples.RECENT)
        assertEquals(RecentRow(0, 0, "content://docs/document/primary%3ADownload%2Fhisobot.pdf", "Hisobot 2026.PDF", "hisobot 2026.pdf", "pdf", "application/pdf",
            123456, 1766500000000, "Hisobot 2026.PDF|123456", Samples.RECENT.substring(1, Samples.RECENT.indexOf("},{") + 1)), pdf)
        assertEquals(1, photo.ord); assertEquals(-1, photo.size); assertEquals("rasm.jpg|-1", photo.fileKey)          // as posKey() in the page makes it
        assertNull(photo.toModel()!!.size, "an unknown size is not a size")
    }

    @Test fun `favourites, with and without a title and the newer fields`() {
        val (named, inArchive, old) = favourites(Samples.FAVOURITES)
        assertEquals("fmabc1234", named.favId); assertEquals("Ijara şartnomasi", named.title); assertEquals("ijara şartnomasi", named.titleFold)
        assertEquals("content://org.telegram.messenger.provider/media/2_5287.pdf", named.src)
        assertEquals("2_5287.pdf|5000", named.fileKey); assertTrue(named.copied); assertEquals(1766500000001, named.addedAt)
        assertNull(inArchive.title); assertEquals("", inArchive.titleFold); assertEquals("arc:arxiv.zip/papka/ichki.docx", inArchive.src); assertEquals("ichki.docx|0", inArchive.fileKey)
        assertEquals(FavouriteRow(0, 2, "fold", "content://docs/document/7", null, "eski.doc", "eski.doc", null, "", "doc", null, null, null, false, "eski.doc|0",
            """{"id":"fold","uri":"content://docs/document/7","name":"eski.doc"}"""), old)
        assertEquals(Favourite("fold", "content://docs/document/7", null, "eski.doc", null, "doc", "", null, 0, false, "eski.doc|0"), old.toModel())
        assertNull(favourites("""[{"uri":"a","name":"b","title":""}]""").single().title)
    }

    @Test fun `reading positions`() {
        val p = positions(Samples.POSITIONS).associateBy { it.fileKey }
        val pdf = p.getValue("Hisobot 2026.PDF|123456")
        assertEquals(PositionRow("Hisobot 2026.PDF|123456", 0, 1766500000000, 0.51234, 0.0, 1.25, 6, 0.0312, 12, null, null, pdf.json), pdf)
        assertEquals(2, p.getValue("arxiv.zip/papka/jadval.xlsx|900").sheet)
        assertEquals(90, p.getValue("rasm.jpg|77").rotation)
        assertTrue("\"a\":{\"i\":14,\"o\":0.5}" in p.getValue("ichki.docx|0").json)
        val old = p.getValue("eski.pdf|5")
        assertEquals(1, old.page); assertNull(old.pageCount); assertEquals(4, old.ord)
    }

    @Test fun `pictures, and only an id that is one`() {
        val (cover, photo) = thumbnails(Samples.THUMBNAILS)
        assertEquals("0123456789abcdef01234567", cover.thumbId)
        assertEquals(Thumbnail("fedcba9876543210fedcba98", true, 192, 144), photo.toModel())
        for (bad in listOf("../../databases/x", "0123456789ABCDEF01234567", "0123456789abcdef0123456", "")) {
            val r = thumbnails("""{"a|1":{"id":"$bad","k":"c"}}""").single()
            assertNull(r.thumbId); assertNull(r.toModel())
        }
    }

    @Test fun `every odd text comes back exactly`() {
        for (key in listOf(WebKeys.RECENT, WebKeys.FAVOURITES, WebKeys.POSITIONS, WebKeys.THUMBNAILS, "bitik.read")) for (text in Samples.ODD) {
            val c = WebMapper.map(key, text)
            assertEquals(text, c.original(), "$key: ${text.take(60)}")
            c.text?.stored?.let { assertTrue(it.indices.none { i -> JsonText.isHalf(it, i) || it[i] in "\u0000\uFFFE\uFFFF" }); assertTrue(!it.startsWith("\uFEFF")) }
            c.rows?.let { assertTrue(it.count <= c.count) }
        }
    }

    @Test fun `fields and shapes this version does not know are kept`() {
        val text = """[{"uri":"a","name":"b.txt","rang":"#fff","ichki":{"x":[1,2.50,null]},"t":5}]"""
        val c = WebMapper.map(WebKeys.RECENT, text)
        assertNull(c.text)
        assertEquals(text.substring(1, text.length - 1), recents(text).single().json)
        val v2 = """{"v":2,"items":[{"uri":"a"}]}"""          // a list that became an object in some later version
        assertEquals(0, WebMapper.map(WebKeys.FAVOURITES, v2).count); assertEquals(v2, WebMapper.map(WebKeys.FAVOURITES, v2).original())
        assertEquals(0, WebMapper.map(WebKeys.POSITIONS, "[1]").count)
    }

    @Test fun `duplicates stay in a list, and a repeated name counts once with its last value`() {
        val one = """{"uri":"a","name":"b"}"""
        assertEquals(listOf(0, 1), recents("[$one,$one]").map { it.ord })
        assertEquals(listOf("""{"t":2}"""), positions("""{"a|1":{"t":1},"a|1":{"t":2}}""").map { it.json })
        assertEquals("c", recents("""[{"uri":"a","name":"b","uri":"c"}]""").single().uri)
    }

    @Test fun `values of the wrong type or size become unknown, not wrong`() {
        val r = recents("""[{"uri":7,"name":{"x":1},"mime":null,"size":"12","t":"kecha"},null,5]""")
        assertEquals(3, r.size)
        for (x in r) { assertNull(x.uri); assertNull(x.name); assertNull(x.mime); assertNull(x.size); assertNull(x.openedAt); assertNull(x.fileKey); assertNull(x.toModel()) }
        assertEquals(1500, recents("""[{"size":1.5e3}]""").single().size); assertNull(recents("""[{"size":1.5}]""").single().size)
        assertNull(recents("""[{"size":123456789012345678901234567890}]""").single().size)
        assertNull(positions("""{"a|1":{"p":99999999999,"y":1E400}}""").single().run { page ?: y })
        val long = recents("""[{"uri":"${"u".repeat(9000)}","name":"${"n".repeat(9000)}"}]""").single()
        assertNull(long.uri, "half an address is a wrong address"); assertEquals(WebMapper.MAX_FIELD, long.name!!.length)
    }

    @Test fun `half characters and zeros do not reach the columns`() {
        val r = favourites("""[{"uri":"a","name":"x","title":"kesik \ud83d"},{"uri":"b\ud83d","name":"\u0000y"}]""")
        assertEquals("kesik \uFFFD", r[0].title); assertNull(r[1].uri); assertEquals("\uFFFDy", r[1].name)
        assertNull(WebMapper.map(WebKeys.FAVOURITES, """[{"uri":"a","name":"x","title":"kesik \ud83d"}]""").text, "the escaped record itself is plain text")
    }

    @Test fun `a file key is what the page makes, or unknown`() {
        fun key(name: String, size: String) = recents("""[{"uri":"a","name":$name,"size":$size}]""").single().fileKey
        assertEquals("a|0", key("\"a\"", "null")); assertEquals("a|1000", key("\"a\"", "1e3")); assertNull(key("\"a\"", "\"123\"")); assertNull(key("\"a\"", "1.5"))
        assertNull(key("\"kesik \\ud83d\"", "1"), "the changed name could be another file's"); assertNull(key("\"${"n".repeat(9000)}\"", "1"))
        // such a name has no row among the positions either, but is counted: the page counts it too
        val c = WebMapper.map(WebKeys.POSITIONS, """{"kesik \ud83d|1":{"t":1},"b|2":{"t":2}}""")
        assertEquals(1, c.rows!!.count); assertEquals(2, c.count)
    }

    @Test fun `the extension, as the page finds it`() {
        for ((name, ext) in listOf("a.PDF" to "pdf", "a.tar.gz" to "gz", "nom" to "", "a." to "", ".env" to "env", "a.çç" to "", "a.b c" to "", "a.7z" to "7z"))
            assertEquals(ext, WebMapper.extensionOf(name), name)
    }

    @Test fun `nothing to write when nothing changed`() {
        val c = WebMapper.map(WebKeys.FAVOURITES, Samples.FAVOURITES)
        assertNull(ContentChange.between(WebKeys.FAVOURITES, c, WebMapper.map(WebKeys.FAVOURITES, Samples.FAVOURITES)))
        assertNull(ContentChange.between("bitik.lang", null, null))
        val gone = assertNotNull(ContentChange.between(WebKeys.FAVOURITES, c, null))
        assertNull(gone.value); assertEquals(emptyList(), gone.favourites); assertNull(gone.recent)
    }
}
