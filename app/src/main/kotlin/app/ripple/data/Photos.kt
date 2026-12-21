package app.ripple.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The photos of entries, in the app's own storage. Only a smaller copy is kept, without what the camera wrote beside
 * the picture, such as the place it was taken.
 */
class Photos(private val folder: File) {
    fun file(name: String) = File(folder, name)

    /** Keeps an upright copy of [source], at most [MAX_EDGE] pixels long, and returns its name. Null if unreadable. */
    suspend fun add(source: InputStream): String? = withContext(Dispatchers.IO) {
        folder.mkdirs()
        val raw = File.createTempFile("photo", null)
        try {
            source.use { from -> raw.outputStream().use { from.copyTo(it) } }
            val bitmap = readUpright(raw) ?: return@withContext null
            val name = "${UUID.randomUUID()}.jpg"
            file(name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            name
        } catch (_: IOException) {
            null
        } finally {
            raw.delete()
        }
    }

    fun delete(name: String) {
        file(name).delete()
    }

    private fun readUpright(raw: File): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(raw.path, size)
        val longEdge = max(size.outWidth, size.outHeight)
        if (longEdge <= 0) return null
        // Halving while reading keeps a large photo out of memory. The rest of the way is an exact scale.
        val options = BitmapFactory.Options().apply {
            inSampleSize = generateSequence(1) { it * 2 }.takeWhile { longEdge / it >= MAX_EDGE }.lastOrNull() ?: 1
        }
        val read = BitmapFactory.decodeFile(raw.path, options) ?: return null
        val scale = (MAX_EDGE.toFloat() / max(read.width, read.height)).coerceAtMost(1f)
        val exif = ExifInterface(raw)
        val matrix = Matrix().apply {
            postScale(if (exif.isFlipped) -scale else scale, scale)
            postRotate(exif.rotationDegrees.toFloat())
        }
        return Bitmap.createBitmap(read, 0, 0, read.width, read.height, matrix, true)
    }

    private companion object {
        /** Claude reads nothing finer than this. */
        const val MAX_EDGE = 1568
        const val QUALITY = 80
    }
}
