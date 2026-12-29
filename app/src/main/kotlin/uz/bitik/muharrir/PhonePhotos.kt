package uz.bitik.muharrir

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import java.util.function.BooleanSupplier
import kotlin.concurrent.withLock

/** A picture whose pixels Android has unpacked: they are large, and [free] gives them back. */
internal interface Unpacked {
    /** As the file has it, also when fewer pixels were unpacked. */
    val width: Int
    val height: Int
    /** As an ordinary picture that every page can read. false: it could not be written to the end. */
    fun write(out: OutputStream): Boolean
    fun free()
}

/** The file, from an app that may be slow, or never answer. */
internal interface Source {
    /** May hang. null: there is none. */
    @Throws(Exception::class)
    fun open(): InputStream?
    /** Nobody waits for it any more; called on another thread while [open] or a read may still hang. */
    fun cancel()
}

/**
 * Pictures that no WebView can read and Android can (HEIC), on their way to the page of one screen: read, unpacked here, written as an ordinary picture and read by the page
 * while they are being written. Nothing is kept, in memory or on the disk. Unpacked one at a time in the whole app, because each holds up to 200 MB for a moment; so nothing that
 * another app or the page decides the length of happens during a turn without a limit: the file is there before it begins, and a page that has stopped reading ends it.
 * None for a document that was left ([keepOnly]): that is looked at between the steps, Android's decoder itself cannot be stopped.
 * No Android in it, so every order can be tested (PhonePhotosTest); the decoder is HeicDecoder.
 *
 * [patience]: for the file and the turn together, in ms; with the unpacking it has to stay below the 45 s of the page (VIEW.image). [idle]: how long a page may leave a full pipe unread.
 * [readers]: the files being read at once. WebView's loader threads are few and shared by everything a page loads, so a file is read on a thread of its own, and a loader thread
 * is let go as soon as the document is left or the time is over. A thread that hangs in another app then costs its stack and 64 KB; so many at once mean that something is broken for good.
 */
internal class PhonePhotos(private val turn: Semaphore = ONE, private val patience: Long = 35_000, private val idle: Long = 10_000, private val readers: Semaphore = READERS) {
    class Photo(@JvmField val width: Int, @JvmField val height: Int, @JvmField val stream: InputStream)

    fun interface Decoder {
        /** [file]: the very bytes that were found to be a HEIC. null: the document was left meanwhile. */
        @Throws(Exception::class)
        fun decode(file: ByteBuffer, isLeft: BooleanSupplier): Unpacked?
    }

    private class Job(val token: String) {
        @Volatile var isLeft = false
            private set
        private var stop: (() -> Unit)? = null

        /** What ends the step that is being done now, if the document is left during it. */
        fun during(stop: () -> Unit) { synchronized(this) { this.stop = stop; isLeft }.let { if (it) stop() } }
        fun leave() { synchronized(this) { isLeft = true; stop.also { stop = null } }?.invoke() }
    }

    /** The bytes of one file, collected by a thread of its own. */
    private class Reading(private val source: Source) {
        private val isOver = CountDownLatch(1)
        private var bytes = ByteArray(0)
        private var n = 0
        private var isDropped = false
        private var isHeif = false
        private var failed: Throwable? = null
        private var from: InputStream? = null

        fun run() {
            try {
                source.open()?.use { read(it) }
            } catch (e: Throwable) {          // no memory for it, too: whoever waits is told
                synchronized(this) { failed = e; bytes = ByteArray(0) }
            } finally {
                isOver.countDown()
            }
        }

        private fun read(file: InputStream) {
            synchronized(this) { if (isDropped) return; from = file }
            val part = ByteArray(64 * 1024)          // all that a read which never returns holds on to
            while (true) {
                val k = file.read(part)
                synchronized(this) {
                    if (isDropped) return
                    if (k > 0) add(part, k)
                    if (!isHeif && (k < 0 || n >= HEAD)) { if (isHeif(bytes, minOf(n, HEAD))) isHeif = true else return }
                }
                if (k < 0) return
            }
        }

        private fun add(part: ByteArray, k: Int) {
            if (n + k > MOST_BYTES) throw IOException("too many bytes")
            if (n + k > bytes.size) bytes = bytes.copyOf(maxOf(n + k, minOf(bytes.size * 2, MOST_BYTES)))
            part.copyInto(bytes, n, 0, k); n += k
        }

        /** null: no HEIC, or dropped. */
        fun await(ms: Long): ByteBuffer? {
            if (!isOver.await(ms, TimeUnit.MILLISECONDS)) { drop(); throw IOException("the file did not come in time") }
            synchronized(this) {
                if (isDropped) return null          // what a stopped source says is no fault
                failed?.let { throw it }
                return if (isHeif) ByteBuffer.wrap(bytes, 0, n) else null
            }
        }

        fun drop() {
            val file = synchronized(this) { if (isDropped) return; isDropped = true; bytes = ByteArray(0); from }
            val wasOver = isOver.count == 0L
            isOver.countDown()
            if (wasOver) return
            try { source.cancel() } catch (_: Exception) { /* the other app is gone */ }
            try { file?.close() } catch (_: IOException) { /* it hangs, or is closed */ }
        }
    }

    /**
     * From the thread that writes the picture to those of the WebView, which may be another one for each part. (PipedInputStream takes the end of the thread that read last for the end of
     * the reading, and has no limit to its waiting.) An end that came too early is an error for the page, not the end of the picture.
     */
    private class Pipe(private val idle: Long) : InputStream() {
        private val lock = ReentrantLock()
        private val changed = lock.newCondition()
        private val ring = ByteArray(64 * 1024)
        private var start = 0
        private var count = 0
        private var isClosed = false
        private var isEnded = false
        private var isWhole = false

        val out = object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int): Unit = lock.withLock {
                var at = off
                while (at < off + len) {
                    var left = TimeUnit.MILLISECONDS.toNanos(idle)
                    while (count == ring.size && !isClosed) {
                        if (left <= 0) { isClosed = true; changed.signalAll(); throw IOException("nobody reads the picture") }
                        left = changed.awaitNanos(left)
                    }
                    if (isClosed) throw IOException("closed")
                    val end = (start + count) % ring.size
                    val k = minOf(off + len - at, ring.size - count, ring.size - end)
                    b.copyInto(ring, end, at, at + k); at += k; count += k
                    changed.signalAll()
                }
            }
        }

        fun end(whole: Boolean) = lock.withLock { isEnded = true; isWhole = whole; changed.signalAll() }

        override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF }
        override fun read(b: ByteArray, off: Int, len: Int): Int = lock.withLock {
            if (len == 0) return 0
            while (count == 0 && !isEnded && !isClosed) changed.await()
            if (isClosed) throw IOException("closed")
            if (count == 0) { if (isWhole) return -1; throw IOException("the picture was not written to its end") }
            val k = minOf(len, count, ring.size - start)
            ring.copyInto(b, off, start, start + k); start = (start + k) % ring.size; count -= k
            changed.signalAll()
            k
        }
        /** The WebView takes this for the length of the whole; 0 is "not known". */
        override fun available(): Int = 0
        /** Whoever still writes finds nobody at the other end, and stops. */
        override fun close() = lock.withLock { isClosed = true; changed.signalAll() }
    }

    private var now: Job? = null

    /** Waits until the pixels are there, so never on the main thread. null: no HEIC, left, or another one would not come to an end. */
    @Throws(Exception::class)
    fun open(token: String, source: Source, decoder: Decoder): Photo? {
        val job = Job(token)
        synchronized(this) { now.also { now = job } }?.leave()
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(patience)
        val file = read(job, source) ?: return null
        if (!takeTurn(job, end)) return null
        var isHandedOver = false
        try {
            val pixels = decoder.decode(file) { job.isLeft } ?: return null
            try {
                val pipe = Pipe(idle)
                job.during(pipe::close)
                val photo = Photo(pixels.width, pixels.height, pipe)
                Thread({ write(pixels, pipe) }, "bitik-photo").start()
                isHandedOver = true
                return photo
            } finally {
                if (!isHandedOver) pixels.free()
            }
        } finally {
            if (!isHandedOver) turn.release()
        }
    }

    private fun read(job: Job, source: Source): ByteBuffer? {
        if (!readers.tryAcquire()) throw IOException("too many files that do not come")
        val reading = Reading(source)
        var isStarted = false
        try {
            Thread({ try { reading.run() } finally { readers.release() } }, "bitik-photo-file").apply { isDaemon = true }.start()
            isStarted = true
        } finally {
            if (!isStarted) readers.release()
        }
        job.during(reading::drop)
        return reading.await(patience)
    }

    /** In short waits: one that was left goes at once, and with it the bytes of its file. */
    private fun takeTurn(job: Job, end: Long): Boolean {
        while (!job.isLeft) {
            val left = end - System.nanoTime()
            if (turn.tryAcquire(left.coerceIn(0, 200_000_000), TimeUnit.NANOSECONDS)) { if (!job.isLeft) return true; turn.release(); return false }
            if (left <= 0) return false
        }
        return false
    }

    private fun write(pixels: Unpacked, pipe: Pipe) {
        var isWhole = false
        try {
            isWhole = pixels.write(pipe.out)
        } catch (_: IOException) {          // the page has left, or does not read
        } catch (e: Throwable) {
            Journal.log("photo.write", e)
        } finally {
            pixels.free()
            turn.release()
            pipe.end(isWhole)
        }
    }

    /** The document with this token is on the page now, "" for none: a picture for another one is not wanted any more. */
    fun keepOnly(token: String?) {
        synchronized(this) { now?.takeIf { it.token != token }?.also { now = null } }?.leave()
    }

    companion object {
        private val ONE = Semaphore(1, true)
        private val READERS = Semaphore(8)

        /** The brands of a file are looked for in so many bytes of it. */
        private const val HEAD = 256
        /** The most bytes of a file, because it is held in the app's own memory, of which some phones give 192 MB: two bits for each pixel of the largest picture that is unpacked at
         *  all ([ABSURD]), and a camera's HEIC has fewer (12 MP: 1 to 3 MB). */
        const val MOST_BYTES = 55_000_000

        /** The most pixels that are unpacked, 100 MB of them: every phone's usual photo (12 MP) and the 24 MP of newer ones keep each pixel. */
        const val MOST = 25_000_000L
        /** What claims to be larger is not a photo. */
        const val ABSURD = 220_000_000L

        /**
         * Of how many pixels in a row one is unpacked; 0: not on this phone now. [free]: bytes of memory that Android can still give. All that is held at one time has to fit into it together:
         * the [file], which may already be taken off and is counted all the same; the whole picture, which Android's decoder has once in a process of its own, whatever is asked of it; and the pixels
         * unpacked here twice, while they are turned upright, and once more twice, one after the other, when 10 bits become 8. Each takes 4 bytes a pixel, with 10 bits too.
         */
        @JvmStatic fun step(width: Int, height: Int, file: Long, free: Long): Int {
            val all = width.toLong() * height
            if (width <= 0 || height <= 0 || all > ABSURD) return 0
            val most = minOf(MOST, (free - file - all * 4) / (4 * 2))
            if (most <= 0) return 0
            var n = 1
            while ((width / n).toLong() * (height / n) > most) n++
            return if (width / n > 0 && height / n > 0) n else 0
        }

        /**
         * Does a file that begins like this hold a HEIC/HEIF picture? The name does not say it: phones send a JPEG as .heic and a HEIC as .jpg. AVIF is built the same
         * way and is not taken: the WebView reads it, in a process of its own that has no rights. So no other decoder of Android's ever sees a file from here.
         */
        @JvmStatic fun isHeif(head: ByteArray, n: Int): Boolean {
            fun int(at: Int) = (0..3).fold(0) { v, i -> (v shl 8) or (head[at + i].toInt() and 0xFF) }
            fun name(at: Int) = String(head, at, 4, Charsets.ISO_8859_1)
            if (n < 16 || name(4) != "ftyp") return false
            val end = int(0).let { if (it < 16) return false else minOf(it, n) }
            val brands = (listOf(8) + (16..end - 4 step 4)).map(::name)
            return brands.any { it in HEIF } && brands.none { it in AVIF }
        }
        private val HEIF = setOf("heic", "hevc", "mif1", "msf1")
        private val AVIF = setOf("avif", "avis")
    }
}
