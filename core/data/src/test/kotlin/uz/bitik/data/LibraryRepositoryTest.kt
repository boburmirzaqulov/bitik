package uz.bitik.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What phase 2 will ask, over the real database filled by the mirror. */
class LibraryRepositoryTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var db: BitikDatabase
    private lateinit var store: MirrorStore
    private lateinit var library: LibraryRepository

    @Before fun open() {
        db = testDatabase(File(folder.root, "test.db"))
        store = MirrorStore({ db }, { 0 }) { place, e -> throw AssertionError(place, e) }
        library = LibraryRepository { db }
    }
    @After fun close() { db.close() }

    @Test fun `lists come in the stored order, without records that cannot be opened`() = runBlocking {
        store.set(WebKeys.RECENT, """[{"uri":"b","name":"2.pdf","t":5},null,{"name":"manzilsiz"},{"uri":"a","name":"1.pdf","t":9}]""")
        store.set(WebKeys.FAVOURITES, Samples.FAVOURITES)
        assertEquals(listOf("b", "a"), library.recentFiles().first().map { it.uri })
        assertEquals(listOf("Ijara şartnomasi", null, null), library.favourites().first().map { it.title })
    }

    @Test fun `positions and pictures are found by the file key of a list entry`() = runBlocking {
        store.set(WebKeys.RECENT, Samples.RECENT); store.set(WebKeys.FAVOURITES, Samples.FAVOURITES)
        store.set(WebKeys.POSITIONS, Samples.POSITIONS); store.set(WebKeys.THUMBNAILS, Samples.THUMBNAILS)
        val at = library.readingPositions().first()[library.recentFiles().first()[0].fileKey]!!
        assertEquals(6 to 12, at.page to at.pageCount)
        assertEquals("0123456789abcdef01234567", library.thumbnails().first()[library.favourites().first()[0].fileKey]!!.id)
    }

    @Test fun `search finds what the web search finds`() = runBlocking {
        store.set(WebKeys.RECENT, """[{"uri":"content://t/1","name":"2_5287.pdf"},{"uri":"b","name":"100%_YANGI Oʻquv reja.docx"},{"uri":"c","name":"ҲИСОБОТ.xlsx"}]""")
        store.set(WebKeys.FAVOURITES, """[{"id":"f","uri":"copy","src":"content://t/1","name":"2_5287.pdf","title":"Ijara ŞARTNOMASI"},{"id":"g","uri":"z","name":"boşqa.txt"}]""")
        suspend fun recent(q: String) = library.findRecentFiles(q).map { it.uri }
        assertEquals(listOf("content://t/1"), recent(" şartnoma "), "a recent file goes by its favourite's title too")
        assertEquals(listOf("content://t/1"), recent("5287"))
        assertEquals(listOf("b"), recent("o'QUV")); assertEquals(listOf("c"), recent("ҳисоб"))
        assertEquals(listOf("b"), recent("%_")); assertEquals(emptyList(), recent("yo'q"))
        assertEquals(3, recent("").size)
        assertEquals(listOf("copy"), library.findFavourites("Şartnoma").map { it.uri }); assertEquals(listOf("copy"), library.findFavourites("5287").map { it.uri })
        assertEquals(2, library.findFavourites("  ").size)
    }

    @Test fun `settings, and none where the user chose none`() = runBlocking {
        store.set("bitik.theme", "dark")
        assertEquals("dark", library.setting(WebSetting.THEME).first())
        assertNull(library.setting(WebSetting.LANGUAGE).first())
    }

    @Test fun `a flow tells about a change of its own answer only`() = runBlocking {
        store.set(WebKeys.FAVOURITES, """[{"id":"f","uri":"a","name":"n"}]""")
        val seen = Channel<List<String?>>(Channel.UNLIMITED)
        val job = launch(Dispatchers.Default) { library.favourites().collect { l -> seen.send(l.map { it.title }) } }
        suspend fun next() = withTimeout(10_000) { seen.receive() }
        assertEquals(listOf(null), next())
        store.set(WebKeys.FAVOURITES, """[{"id":"f","uri":"a","name":"n","yangi":1}]""")          // a field nobody here knows
        store.set(WebKeys.FAVOURITES, """[{"id":"f","uri":"a","name":"n","title":"Nom"}]""")
        assertEquals(listOf("Nom"), next())
        job.cancel()
    }
}
