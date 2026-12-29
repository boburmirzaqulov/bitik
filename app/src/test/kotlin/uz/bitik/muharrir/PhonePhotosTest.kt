package uz.bitik.muharrir

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.function.BooleanSupplier
import kotlin.concurrent.thread

/** A HEIC on its way to the page: whole or an error, one at a time, and nothing of it left when nobody wants it any more. The decoder here is a stand-in. */
class PhonePhotosTest {
    private val turn = Semaphore(1, true)
    private val jpeg = ByteArray(1_000_000) { (it * 31).toByte() }          // many times what fits into the pipe

    private inner class Pixels(val end: Int = jpeg.size, val before: () -> Unit = {}) : Unpacked {
        val isFree = CountDownLatch(1)
        override val width = 8064
        override val height = 6048
        override fun write(out: OutputStream): Boolean {
            before()
            for (at in 0 until end step 4096) out.write(jpeg, at, minOf(4096, end - at))
            return end == jpeg.size
        }
        override fun free() = isFree.countDown()
    }

    private val heic = byteArrayOf(0, 0, 0, 24) + "ftypheic".toByteArray() + ByteArray(4) + "mif1heic".toByteArray() + ByteArray(200_000) { it.toByte() }
    private val readers = Semaphore(2)

    private open class Bytes(val bytes: ByteArray) : Source {
        val isCancelled = CountDownLatch(1)
        override fun open(): InputStream? = bytes.inputStream()
        override fun cancel() = isCancelled.countDown()
    }
    /** An app that gives [first] of the file, or does not even open it, and then nothing until the test ends. */
    private inner class Hangs(val first: Int?) : Bytes(heic) {
        val hangs = CountDownLatch(1)
        val end = CountDownLatch(1)
        override fun open(): InputStream? {
            if (first == null) { hang(); return null }
            return object : InputStream() {
                var at = 0
                override fun read() = throw AssertionError("byte by byte")
                override fun read(b: ByteArray, off: Int, len: Int): Int { if (at == first) { hang(); return -1 }; at = first; heic.copyInto(b, off, 0, first); return first }
            }
        }
        private fun hang() { hangs.countDown(); end.await() }          // neither cancel nor close wakes it
    }

    private fun photos(patience: Long = 5000, idle: Long = 10_000) = PhonePhotos(turn, patience, idle, readers)
    private fun PhonePhotos.open(token: String, decoder: (BooleanSupplier) -> Unpacked?) = open(token, Bytes(heic)) { _, isLeft -> decoder(isLeft) }
    private fun Pixels.assertFree() = assertTrue("the pixels were not given back", isFree.await(5, TimeUnit.SECONDS))
    private fun assertNobodyWaits() { assertTrue("the turn was not given on", turn.tryAcquire(5, TimeUnit.SECONDS)); turn.release(); assertEquals(1, turn.availablePermits()) }

    @Test fun `the page reads all of it, and is told how large the original is`() {
        val pixels = Pixels()
        val photo = photos().open("a") { pixels }!!
        assertEquals(8064 to 6048, photo.width to photo.height)
        assertEquals("the WebView would take it for the length of the whole", 0, photo.stream.available())
        assertArrayEquals(jpeg, photo.stream.readBytes())
        pixels.assertFree(); assertNobodyWaits()
    }

    @Test fun `what could not be written to its end is an error for the page, not a picture with a grey half`() {
        for (broken in listOf(Pixels(end = 300_000), Pixels(before = { throw IllegalStateException("codec") }))) {
            val photo = photos().open("a") { broken }!!
            assertThrows(IOException::class.java) { photo.stream.readBytes() }
            broken.assertFree(); assertNobodyWaits()
        }
    }

    @Test fun `what the decoder says is passed on, and the next one gets its turn`() {
        assertThrows(IllegalStateException::class.java) { photos().open("a") { throw IllegalStateException("no decoder") } }
        assertNobodyWaits()
        assertNull(photos().open("a") { null }); assertNobodyWaits()
    }

    @Test fun `one at a time in the whole app, also from two screens`() {
        val first = Pixels()
        val second = Pixels()
        val one = photos().open("a") { first }!!          // unpacked, and not read yet
        assertNull("another screen waits only so long", photos(patience = 50).open("b") { error("two at a time") })
        var two: PhonePhotos.Photo? = null
        val waiting = thread { two = photos().open("b") { assertEquals("the first one is still there", 0L, first.isFree.count); second } }
        assertArrayEquals(jpeg, one.stream.readBytes())
        waiting.join(5000)
        assertArrayEquals(jpeg, two!!.stream.readBytes())
        second.assertFree(); assertNobodyWaits()
    }

    @Test fun `a document that is left while its picture is written gives everything back, though nobody reads or closes the stream`() {
        val pixels = Pixels()
        val screen = photos()
        val photo = screen.open("a") { pixels }!!
        screen.keepOnly("a")
        assertFalse("it is still the document on the page", pixels.isFree.await(200, TimeUnit.MILLISECONDS))
        screen.keepOnly("")
        pixels.assertFree(); assertNobodyWaits()
        assertThrows(IOException::class.java) { photo.stream.readBytes() }
    }

    @Test fun `a document that is left while Android unpacks it is not written any more, and one that waits is not begun`() {
        val screen = photos()
        val pixels = Pixels(before = { error("written for nobody") })
        var isTold = false
        val photo = screen.open("a") { isLeft -> screen.keepOnly("b"); isTold = isLeft.asBoolean; pixels }
        assertTrue(isTold)
        if (photo != null) assertThrows(IOException::class.java) { photo.stream.readBytes() }
        pixels.assertFree(); assertNobodyWaits()

        turn.acquire()
        var isBegun = false
        val waiting = thread { assertNull(screen.open("c") { isBegun = true; null }) }
        while (waiting.isAlive && !turn.hasQueuedThreads()) Thread.sleep(5)
        screen.keepOnly(null); turn.release(); waiting.join(5000)
        assertFalse(isBegun); assertNobodyWaits()
    }

    @Test fun `the next picture of the same screen ends the one before it`() {
        val old = Pixels()
        val new = Pixels()
        val screen = photos()
        assertNotNull(screen.open("a") { old })
        val photo = screen.open("b") { new }!!
        old.assertFree()
        assertArrayEquals(jpeg, photo.stream.readBytes())
        new.assertFree(); assertNobodyWaits()
    }

    @Test fun `an app that never answers holds nobody up, and costs its loader thread only until the document is left`() {
        for (source in listOf(Hangs(null), Hangs(0), Hangs(100), Hangs(5000))) {
            val screen = photos()
            var said: Any? = "waits"
            val loader = thread { said = screen.open("a", source) { _, _ -> error("not the whole file") } }
            assertTrue(source.hangs.await(5, TimeUnit.SECONDS))
            val pixels = Pixels()          // another screen, meanwhile
            assertArrayEquals(jpeg, photos().open("b") { pixels }!!.stream.readBytes())
            pixels.assertFree(); assertNobodyWaits()
            assertTrue("it waits still", loader.isAlive)
            screen.keepOnly("")
            loader.join(2000); assertFalse("the loader thread is not let go", loader.isAlive); assertNull(said)
            assertTrue("the other app is not told", source.isCancelled.await(2, TimeUnit.SECONDS))
            source.end.countDown()
            assertTrue("the thread that read is still counted", readers.tryAcquire(2, 5, TimeUnit.SECONDS)); readers.release(2)
        }
    }

    @Test fun `what the other app throws when it is stopped does not reach the main thread, which says that the document is left`() {
        val hangs = CountDownLatch(1)
        val end = CountDownLatch(1)
        val source = object : Bytes(heic) {
            override fun open() = object : InputStream() {
                override fun read() = throw AssertionError("byte by byte")
                override fun read(b: ByteArray, off: Int, len: Int): Int { hangs.countDown(); end.await(); return -1 }
                override fun close() = throw IllegalStateException("close")
            }
            override fun cancel() = throw SecurityException("cancel")
        }
        val screen = photos()
        val loader = thread { assertNull(screen.open("a", source) { _, _ -> null }) }
        assertTrue(hangs.await(5, TimeUnit.SECONDS))
        screen.keepOnly("")
        loader.join(2000); assertFalse(loader.isAlive)
        end.countDown(); assertTrue(readers.tryAcquire(2, 5, TimeUnit.SECONDS)); readers.release(2)
    }

    @Test fun `without anybody leaving, a file that does not come is given up in time, and so many of them at once are refused`() {
        val hang = List(2) { Hangs(100) }
        for (source in hang) assertThrows(IOException::class.java) { photos(patience = 50).open("a", source) { _, _ -> error("not the whole file") } }
        for (source in hang) assertEquals(0L, source.isCancelled.count)
        assertNobodyWaits()
        assertThrows(IOException::class.java) { photos().open("b", object : Bytes(heic) { override fun open() = error("one more thread") }) { _, _ -> null } }
        hang.forEach { it.end.countDown() }
        assertTrue(readers.tryAcquire(2, 5, TimeUnit.SECONDS)); readers.release(2)
        assertNull(photos().open("c") { null })
    }

    @Test fun `the decoder gets the bytes that were looked at, all of them, and nothing that is no HEIC`() {
        var opened = 0
        val changing = object : Bytes(heic) { override fun open() = (if (opened++ == 0) bytes else ByteArray(500)).inputStream() }
        photos().open("a", changing) { file, _ -> assertArrayEquals(heic, ByteArray(file.remaining()).also { file.get(it) }); null }
        assertEquals("another file may come the second time", 1, opened)
        for (other in listOf(ByteArray(0), ByteArray(100_000), heic.copyOf(15))) assertNull(photos().open("a", Bytes(other)) { _, _ -> error("not for Android's decoder") })
        assertNull(photos().open("a", object : Bytes(heic) { override fun open(): InputStream? = null }) { _, _ -> error("no file") })
        assertThrows(SecurityException::class.java) { photos().open("a", object : Bytes(heic) { override fun open() = throw SecurityException() }) { _, _ -> null } }
        assertNobodyWaits()
    }

    @Test fun `a file with more bytes than any photo is given up at the limit, and not read to its end`() {
        class Long(val size: Int) : Bytes(heic) {
            var given = 0
            override fun open() = object : InputStream() {
                override fun read() = throw AssertionError("byte by byte")
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (given == size) return -1
                    if (given == 0) { heic.copyInto(b, off, 0, 1000); given = 1000; return 1000 }
                    return minOf(len, size - given).also { given += it }
                }
            }
        }
        var got = 0
        assertNull(photos().open("a", Long(PhonePhotos.MOST_BYTES)) { file, _ -> got = file.remaining(); null })
        assertEquals(PhonePhotos.MOST_BYTES, got)
        val endless = Long(Int.MAX_VALUE)
        assertThrows(IOException::class.java) { photos().open("a", endless) { _, _ -> error("too many") } }
        assertTrue(endless.given < PhonePhotos.MOST_BYTES + 100_000); assertNobodyWaits()
    }

    @Test fun `a page that stops reading gives the pixels and the turn back by itself, a slow one is waited for`() {
        val pixels = Pixels()
        val photo = photos(idle = 100).open("a") { pixels }!!
        photo.stream.read(ByteArray(1000))
        pixels.assertFree(); assertNobodyWaits()
        assertThrows("half a picture", IOException::class.java) { photo.stream.readBytes() }

        val slow = photos(idle = 400).open("a") { Pixels() }!!.stream
        val got = java.io.ByteArrayOutputStream()
        val part = ByteArray(64 * 1024)
        while (true) { val k = slow.read(part); if (k < 0) break; got.write(part, 0, k); Thread.sleep(40) }
        assertArrayEquals(jpeg, got.toByteArray())
    }

    @Test fun `the parts of a picture may be read by threads that end`() {
        val stream = photos().open("a") { Pixels() }!!.stream
        val got = java.io.ByteArrayOutputStream()
        repeat(3) { thread { ByteArray(1000).let { got.write(it, 0, stream.read(it)) } }.join() }
        Thread.sleep(1200)          // PipedOutputStream looks once a second whether the reader lives
        got.write(stream.readBytes())
        assertArrayEquals(jpeg, got.toByteArray())
    }

    @Test fun `how much is unpacked is decided by the size in the header and by the memory there is for all of it together`() {
        val mb = 1L shl 20
        fun step(w: Int, h: Int, free: Long = 4096 * mb, file: Long = 3 * mb) = PhonePhotos.step(w, h, file, free)
        assertEquals("12 MP, every phone", 1, step(4032, 3024))
        assertEquals("24 MP, newer ones", 1, step(5712, 4284))
        assertEquals("48 MP: 12 are left", 2, step(8064, 6048))
        assertEquals("200 MP", 3, step(16320, 12240))
        assertEquals("12 MP: the whole one has room, the pixels twice have, but not both", 2, step(4032, 3024, 110 * mb))
        assertEquals("the same with room for both", 1, step(4032, 3024, 143 * mb)); assertEquals("but the bytes of the file", 2, step(4032, 3024, 143 * mb, 20 * mb))
        assertEquals("where the whole picture has no room", 0, step(8064, 6048, 150 * mb))
        assertEquals("nor with its file", 0, step(4032, 3024, 60 * mb, 14 * mb))
        assertEquals("a phone that is short of memory", 0, step(4032, 3024, -5))
        assertEquals("no photo", 0, step(65535, 65535)); assertEquals(0, step(Int.MAX_VALUE, Int.MAX_VALUE)); assertEquals(0, step(0, 100)); assertEquals(0, step(100, -1))
        assertEquals("a panorama", 1, step(16000, 1500)); assertEquals(1, step(1, 1))
        for (free in 50L..3000L step 50) for (file in listOf(1L, 10L, 55L)) for ((w, h) in listOf(4032 to 3024, 5712 to 4284, 8064 to 6048, 16320 to 12240)) {
            val n = step(w, h, free * mb, file * mb)
            // turned upright: two of them beside the whole one; 10 bits made 8: again two, the first pair is gone by then
            if (n > 0) assertTrue("$w x $h, $file of $free MB: 1 in $n", file * mb + w.toLong() * h * 4 + (w / n).toLong() * (h / n) * 4 * 2 <= free * mb)
        }
    }

    @Test fun `HEIC is known by how the file begins, and nothing else gets to Android's decoder`() {
        fun box(major: String, vararg more: String, length: Int = 16 + 4 * more.size): ByteArray =
            byteArrayOf(0, 0, (length shr 8).toByte(), length.toByte()) + "ftyp$major".toByteArray() + ByteArray(4) + more.joinToString("").toByteArray() + ByteArray(40)
        fun isHeif(b: ByteArray, n: Int = b.size) = PhonePhotos.isHeif(b, n)
        assertTrue("an iPhone", isHeif(box("heic", "mif1", "MiHE", "MiPr", "miaf", "MiHB", "heic")))
        assertTrue("Android", isHeif(box("mif1", "heic")))
        assertTrue("a sequence", isHeif(box("hevc", "msf1")))
        assertFalse("AVIF", isHeif(box("avif", "mif1", "miaf")))
        assertFalse("AVIF under the common name", isHeif(box("mif1", "miaf", "avif")))
        assertFalse("a video", isHeif(box("isom", "mp42", "avc1")))
        assertFalse("a brand after the end of the box is none", isHeif(box("isom", "mp42", "heic", length = 20)))
        assertFalse("the version is no brand", isHeif(byteArrayOf(0, 0, 0, 16) + "ftypisomheic".toByteArray() + ByteArray(40)))
        assertFalse("a JPEG called .heic", isHeif(byteArrayOf(-1, -40, -1, -31) + ByteArray(60)))
        assertFalse("nothing", isHeif(ByteArray(0))); assertFalse(isHeif(box("heic"), 15)); assertFalse("a length of 1 or 0", isHeif(box("heic", length = 1)))
        assertFalse("a length below zero", isHeif(byteArrayOf(-1, -1, -1, -1) + "ftypheic".toByteArray() + ByteArray(40)))
    }
}
