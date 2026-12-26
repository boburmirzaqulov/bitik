package uz.bitik.home

import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import uz.bitik.home.settings.SettingsEvent
import uz.bitik.rules.Thumbnail

class PicturesTest {
    private fun thumb(id: String) = Thumbnail(id, false, 258, 336)
    private fun key(name: String) = "$name|1000"
    private fun books(vararg stars: String) = Books(favourites = stars.map { star(it) }, pictures = stars.associate { key("$it.pdf") to thumb("id-$it") })
    private fun Pretended.sees(uri: String, yes: Boolean = true) = on(if (yes) HomeEvent.PictureInSight(key("$uri.pdf")) else HomeEvent.PictureOutOfSight(key("$uri.pdf")))
    private fun Pretended.shown() = home.pictures?.keys?.map { it.substringBefore('.') }?.sorted()

    @Test fun `only what is in sight is read, once, and what went stays for a while`() {
        val p = Pretended(books("a", "b", "c")); assertEquals(emptyList(), p.pictures.read)
        p.sees("a"); p.sees("a"); p.sees("nobody"); assertEquals(listOf("id-a"), p.pictures.read); assertEquals(listOf("a"), p.shown())
        p.sees("a", false); p.sees("a", false); p.sees("a"); assertEquals(listOf("id-a"), p.pictures.read)
    }

    @Test fun `memory has a bound, and what is in sight is never what goes`() {
        val names = (10..60).map { "n$it" }.toTypedArray()
        val p = Pretended(books(*names))
        p.sees("n10"); p.sees("n10")
        for (n in names.drop(1)) { p.sees(n); p.sees(n, false) }
        val most = (Pictures.SPARE / (4 * 258 * 336)).toInt()
        assertEquals(listOf("n10") + names.takeLast(most), p.shown()); assertTrue(most in 15..25)
        p.sees("n10", false); assertEquals(most + 1, p.shown()!!.size, "one of two places is still there")
        p.sees("n10", false); assertEquals(most, p.shown()!!.size); assertTrue("n10" in p.shown()!!, "the last to go")
    }

    @Test fun `a picture that went out of sight before it was read is not shown`() {
        val p = Pretended(books("a")); p.model.on(HomeEvent.PictureInSight(key("a.pdf"))); p.model.on(HomeEvent.PictureOutOfSight(key("a.pdf"))); p.run()
        assertEquals(emptyList(), p.shown()); p.sees("a"); assertEquals(listOf("a"), p.shown())
        val slow = Pretended(books("a")); slow.stuck = true; slow.sees("a"); slow.sees("a", false); slow.stuck = false; slow.run()
        assertEquals(emptyList(), slow.phone.failures, "and that is no failure")
    }

    @Test fun `only favourites and photos among the recent files`() {
        val p = Pretended(Books(
            recent = listOf(recentFile("a"), recentFile("p", "p.jpg"), recentFile("content://org.telegram.messenger.provider/1", "t.jpg")), favourites = listOf(star("s")),
            pictures = listOf("a.pdf", "p.jpg", "t.jpg", "s.pdf", "x.pdf").associate { key(it) to thumb("id-$it") },
        ))
        for (n in listOf("a.pdf", "p.jpg", "t.jpg", "s.pdf", "x.pdf")) p.on(HomeEvent.PictureInSight(key(n)))
        assertEquals(setOf(key("p.jpg"), key("s.pdf")), p.home.pictures!!.keys); assertEquals(setOf("id-p.jpg", "id-s.pdf"), p.pictures.read.toSet())
        assertEquals(setOf("id-a.pdf", "id-t.jpg", "id-x.pdf"), p.pictures.dropped.toSet(), "and the others do not stay on the disk")
    }

    @Test fun `nothing is deleted before the lists are certain`() {
        val p = Pretended(Books(isSource = false, recent = listOf(recentFile("a")), pictures = mapOf(key("a.pdf") to thumb("id"))), pageWasLate = true)
        p.pass(60_000); assertEquals(emptyList(), p.pictures.dropped); p.sees("a"); assertEquals(emptyList(), p.pictures.read)
    }

    @Test fun `switched off there are none, in memory or on the disk, and switched on there are new ones`() {
        val p = Pretended(books("a")); p.sees("a"); p.on(HomeEvent.Settings)
        p.on(SettingsEvent.FilePictures(false)); assertNull(p.home.pictures); assertEquals(1, p.pictures.clears); assertEquals(emptyMap(), p.store.library.pictures)
        p.on(SettingsEvent.NightReading(true)); assertEquals(1, p.pictures.clears)
        p.on(SettingsEvent.FilePictures(true)); assertEquals(emptyList(), p.shown())
        p.store.library = p.store.library.copy(pictures = books("a").pictures); p.run(); assertEquals(listOf("a"), p.shown())
        val off = Pretended(books("a").copy(settings = HomeSettings(filePictures = false))); off.sees("a"); assertEquals(emptyList(), off.pictures.read); assertEquals(1, off.pictures.clears); assertNull(off.home.pictures)
    }

    @Test fun `a picture outlives its star as long as the undo`() {
        val p = Pretended(books("a", "b")); p.sees("a")
        p.act(p.cover("a"), FileAction.Unfavourite); assertEquals(emptyList(), p.shown()); p.pass(4_000); p.tapToast(); p.pass(60_000)
        assertEquals(emptyList(), p.pictures.dropped); assertEquals(listOf("a"), p.shown())
        p.act(p.cover("a"), FileAction.Unfavourite); p.pass(5_900); assertEquals(emptyList(), p.pictures.dropped); p.pass(400); assertEquals(listOf("id-a"), p.pictures.dropped)
    }

    @Test fun `a picture that is made anew takes the old one's place, and a bad one is not asked for again`() {
        val p = Pretended(books("a", "b")); p.pictures.give = { if (it == "id-b") null else PretendedPicture() }
        p.sees("a"); p.sees("b"); p.sees("b", false); p.sees("b"); assertEquals(listOf("id-a", "id-b"), p.pictures.read)
        val old = assertNotNull(p.home.pictures!![key("a.pdf")])
        p.store.library = p.store.library.copy(pictures = mapOf(key("a.pdf") to thumb("new"))); p.run(); assertTrue(p.home.pictures!![key("a.pdf")] !== old)
    }

    @Test fun `a file is a picture by its name, size and first bytes, or it is nothing`() {
        val dir = File.createTempFile("bitik", "thumbs").also { it.delete(); it.mkdirs() }
        try {
            val folder = PictureFolder(dir); val id = "0123456789abcdef01234567"
            fun put(name: String, bytes: ByteArray) = File(dir, name).writeBytes(bytes)
            val jpeg = byteArrayOf(-1, -40, -1, 0); val webp = "RIFF1234WEBP".toByteArray()
            put(id, jpeg); assertNotNull(folder.bytes(id)); put(id, webp); assertNotNull(folder.bytes(id))
            for (bad in listOf(ByteArray(0), "<svg".toByteArray(), "RIFF1234WAVE".toByteArray(), jpeg + ByteArray(80 * 1024))) { put(id, bad); assertNull(folder.bytes(id)) }
            put("x", jpeg); for (name in listOf("x", "../${dir.name}/x", id.uppercase(), "$id/", "")) assertNull(folder.bytes(name))
            folder.drop(listOf("x", "../${dir.name}/$id")); assertEquals(2, dir.list()!!.size); folder.drop(listOf(id)); assertEquals(1, dir.list()!!.size); folder.clear(); assertEquals(0, dir.list()!!.size)
            assertNull(folder.bytes(id))
        } finally { dir.deleteRecursively() }
    }
}
