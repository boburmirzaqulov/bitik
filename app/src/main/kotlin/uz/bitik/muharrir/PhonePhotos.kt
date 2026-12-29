package uz.bitik.muharrir

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.function.BooleanSupplier

/** A picture whose pixels Android has unpacked: they are large, and [free] gives them back. */
internal interface Unpacked {
    /** As the file has it, also when fewer pixels were unpacked. */
    val width: Int
    val height: Int
    /** As an ordinary picture that every page can read. false: it could not be written to the end. */
    fun write(out: OutputStream): Boolean
    fun free()
}

/**
 * Pictures that no WebView can read and Android can (HEIC), on their way to the page of one screen: unpacked here, written as an ordinary picture and read by the page
 * while they are being written. Nothing is kept, in memory or on the disk. One at a time in the whole app, because each holds up to 100 MB for a moment; and
 * none for a document that was left ([keepOnly]): that is looked at between the steps, Android's decoder itself cannot be stopped.
 * No Android in it, so every order can be tested (PhonePhotosTest); the decoder is HeicDecoder.
 */
internal class PhonePhotos(private val turn: Semaphore = ONE, private val patience: Long = 20_000) {
    class Photo(@JvmField val width: Int, @JvmField val height: Int, @JvmField val stream: InputStream)

    fun interface Decoder {
        /** null: the document was left meanwhile. */
        @Throws(Exception::class)
        fun decode(isLeft: BooleanSupplier): Unpacked?
    }

    private class Job(val token: String) {
        @Volatile var isLeft = false
            private set
        private var pipe: InputStream? = null

        @Synchronized fun reads(from: InputStream) { pipe = from; if (isLeft) from.close() }
        /** Whoever still writes finds nobody at the other end, and stops. */
        @Synchronized fun leave() { isLeft = true; pipe?.close() }
    }

    /** What the page reads. An end that came too early is an error for it, not the end of the picture. */
    private class Pipe : PipedInputStream(64 * 1024) {
        @Volatile var isBroken = false

        override fun read(): Int = super.read().also { if (it < 0) check() }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it < 0) check() }
        /** The WebView takes this for the length of the whole; 0 is "not known". */
        override fun available(): Int = 0
        private fun check() { if (isBroken) throw IOException("the picture was not written to its end") }
    }

    private var now: Job? = null

    /** Waits until the pixels are there, so never on the main thread. null: left, or another one would not come to an end. */
    @Throws(Exception::class)
    fun open(token: String, decoder: Decoder): Photo? {
        val job = Job(token)
        synchronized(this) { now?.leave(); now = job }
        if (!turn.tryAcquire(patience, TimeUnit.MILLISECONDS)) return null
        var isHandedOver = false
        try {
            if (job.isLeft) return null
            val pixels = decoder.decode { job.isLeft } ?: return null
            try {
                val pipe = Pipe()
                val out = PipedOutputStream(pipe)
                job.reads(pipe)
                val photo = Photo(pixels.width, pixels.height, pipe)
                Thread({ write(pixels, pipe, out) }, "bitik-photo").start()
                isHandedOver = true
                return photo
            } finally {
                if (!isHandedOver) pixels.free()
            }
        } finally {
            if (!isHandedOver) turn.release()
        }
    }

    private fun write(pixels: Unpacked, pipe: Pipe, out: OutputStream) {
        var isWhole = false
        try {
            isWhole = pixels.write(out)
        } catch (_: IOException) {          // the page has left, and closed its end
        } catch (e: Throwable) {
            Journal.log("photo.write", e)
        } finally {
            pixels.free()
            turn.release()
            pipe.isBroken = !isWhole          // before the end is told
            try { out.close() } catch (_: IOException) { /* closed at the other end */ }
        }
    }

    /** The document with this token is on the page now, "" for none: a picture for another one is not wanted any more. */
    @Synchronized fun keepOnly(token: String?) {
        val job = now ?: return
        if (job.token != token) { job.leave(); now = null }
    }

    companion object {
        private val ONE = Semaphore(1, true)

        /** The most pixels that are unpacked, 100 MB of them: every phone's usual photo (12 MP) and the 24 MP of newer ones keep each pixel. */
        const val MOST = 25_000_000L
        /** What claims to be larger is not a photo. */
        const val ABSURD = 220_000_000L

        /**
         * Of how many pixels in a row one is unpacked; 0: not on this phone now. [free]: bytes of memory that Android can still give. Android's decoder has the
         * whole picture in memory once, whatever is asked of it, in a process of Android's own; the pixels unpacked here are there twice while they are being turned upright.
         */
        @JvmStatic fun step(width: Int, height: Int, free: Long): Int {
            val all = width.toLong() * height
            if (width <= 0 || height <= 0 || all > ABSURD || all * 4 > free) return 0
            val most = minOf(MOST, free / 8)
            var n = 1
            while ((width / n).toLong() * (height / n) > most) n++
            return n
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
