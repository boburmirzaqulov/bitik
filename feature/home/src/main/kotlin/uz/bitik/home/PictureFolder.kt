package uz.bitik.home

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.IOException

/** The files that web/thumbs.js makes, as the page would get them: [dir] is `thumbs` in getNoBackupFilesDir(), a name is an id and nothing else. */
class PictureFolder(private val dir: File) : PictureFiles {
    override fun read(id: String): ImageBitmap? {
        val bytes = bytes(id) ?: return null
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth !in 1..SIDE_MAX || size.outHeight !in 1..SIDE_MAX) return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }

    /** Checked as if somebody else had written them: a few KB may unfold into any size. */
    internal fun bytes(id: String): ByteArray? {
        val file = file(id) ?: return null
        val bytes = try { if (file.length() !in 1..BYTES_MAX) return null else file.readBytes() } catch (_: IOException) { return null }
        return bytes.takeIf { it.size <= BYTES_MAX && isPicture(it) }
    }

    override fun drop(ids: List<String>) { for (id in ids) file(id)?.delete() }
    override fun clear() { dir.listFiles()?.forEach { it.delete() } }

    private fun file(id: String): File? = if (ID.matches(id)) File(dir, id) else null

    private companion object {
        val ID = Regex("[0-9a-f]{24}")
        /** THUMB_MAX of AppFiles.java. */
        const val BYTES_MAX = 80 * 1024L
        /** The page makes them 258 × 336 at the most. */
        const val SIDE_MAX = 512

        /** JPEG or WebP, by the first bytes. */
        fun isPicture(b: ByteArray): Boolean {
            fun at(i: Int, text: String) = b.size >= i + text.length && text.indices.all { b[i + it].toInt() == text[it].code }
            return b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte() || at(0, "RIFF") && at(8, "WEBP")
        }
    }
}
