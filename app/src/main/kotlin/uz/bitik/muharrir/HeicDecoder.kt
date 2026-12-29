package uz.bitik.muharrir

import android.annotation.TargetApi
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.CancellationSignal
import android.os.SystemClock
import android.util.Log
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.function.BooleanSupplier

/**
 * Android's own decoder for HEIC, Android 9 and later. It turns the picture upright, and of a burst or a sequence it takes the first one.
 * What goes to the page is a JPEG: HEIC photos have 8 bits, halved colour and no transparency, as JPEG has, and at 95 nothing of that is seen, while without loss
 * a photo would be 20 MB and seconds of work. The colours are sRGB, because the app's windows show no others. A gain map, where Android hands one over, goes along
 * as in any JPEG that a phone takes.
 */
@TargetApi(28)
internal object HeicDecoder {
    private const val QUALITY = 95

    /** null: the document was left meanwhile. Throws what Android says when it cannot: no decoder on this phone, a damaged file. */
    @JvmStatic
    @Throws(Exception::class)
    fun decode(context: Context, file: ByteBuffer, isLeft: BooleanSupplier): Unpacked? {
        val begin = SystemClock.elapsedRealtime()
        val source = ImageDecoder.createSource(file)
        val bytes = file.remaining().toLong()
        var width = 0
        var height = 0
        val pixels = try { ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // here only the header has been read
            if (isLeft.asBoolean) throw Left()
            if (!info.mimeType.startsWith("image/hei")) throw IOException("not HEIC")
            width = info.size.width
            height = info.size.height
            val step = PhonePhotos.step(width, height, bytes, free(context))
            if (step == 0) throw IOException("too large: $width x $height")
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            decoder.setTargetSampleSize(step)
        } } catch (_: Left) { return null }.let(::plain)
        if (isLeft.asBoolean) { pixels.recycle(); return null }
        Log.i("Bitik", "photo: ${width}x$height unpacked as ${pixels.width}x${pixels.height} in ${SystemClock.elapsedRealtime() - begin} ms")
        return object : Unpacked {
            override val width = width
            override val height = height
            override fun write(out: OutputStream) = pixels.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
            override fun free() = pixels.recycle()
        }
    }

    /** The file at [uri]; the app that has it is told when nobody waits any more. */
    @JvmStatic
    fun source(context: Context, uri: Uri): Source = object : Source {
        private val signal = CancellationSignal()
        override fun open() = context.contentResolver.openAssetFileDescriptor(uri, "r", signal)?.createInputStream()
        override fun cancel() = signal.cancel()
    }

    /** Thrown out of the decoder, which has no other way to be stopped after the header. */
    private class Left : RuntimeException()

    /** Android 13 and later unpack a photo with 10 bits as such, and cannot write that as JPEG. */
    private fun plain(pixels: Bitmap): Bitmap {
        if (pixels.config == Bitmap.Config.ARGB_8888) return pixels
        try {
            return pixels.copy(Bitmap.Config.ARGB_8888, false) ?: throw IOException("no memory for the copy")
        } finally {
            pixels.recycle()
        }
    }

    private fun free(context: Context): Long {
        val m = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(m)
        return m.availMem - m.threshold
    }
}
