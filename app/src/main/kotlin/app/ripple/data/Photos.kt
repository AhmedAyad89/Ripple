package app.ripple.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The photos of entries, in the app's own storage. Only a smaller copy is kept, without what the camera wrote beside
 * the picture, such as the place it was taken.
 */
class Photos(private val folder: File) {
    fun file(name: String) = File(folder, name)

    /** As [keep], but null as well when the photo can't be opened or there is no room for it. */
    suspend fun add(open: () -> InputStream?): String? = try {
        keep(open)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // The photo may come from another app, which can fail in any way it likes.
        Log.w("Photos", "Could not keep a photo", e)
        null
    }

    /**
     * Keeps an upright copy of what [open] opens, at most [MAX_EDGE] pixels long, and returns its name. Null if it is no
     * picture that can be read. Throws when it can't be copied, as when the phone is full, or when the copy is gone.
     */
    suspend fun keep(open: () -> InputStream?): String? = withContext(Dispatchers.IO) {
        folder.mkdirs()
        val raw = File.createTempFile("photo", null)
        try {
            open()?.use { from -> raw.outputStream().use { from.copyTo(it) } }
            readUpright(raw)?.let { bitmap -> "${UUID.randomUUID()}.jpg".also { write(bitmap, file(it)) } }
        } finally {
            raw.delete()
        }
    }

    fun delete(name: String) {
        file(name).delete()
    }

    /** Throws, and leaves nothing behind, when it does not fit on the phone. */
    private fun write(bitmap: Bitmap, file: File) = try {
        file.outputStream().use {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)) throw IOException("Could not write a photo")
        }
    } catch (e: IOException) {
        file.delete()
        throw e
    }

    private fun readUpright(raw: File): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        raw.decode(size)
        val longEdge = max(size.outWidth, size.outHeight)
        if (longEdge <= 0) return null
        // Halving while reading keeps a large photo out of memory. The rest of the way is an exact scale.
        val options = BitmapFactory.Options().apply {
            inSampleSize = generateSequence(1) { it * 2 }.takeWhile { longEdge / it >= MAX_EDGE }.lastOrNull() ?: 1
        }
        val read = raw.decode(options) ?: return null
        val scale = (MAX_EDGE.toFloat() / max(read.width, read.height)).coerceAtMost(1f)
        val exif = ExifInterface(raw)
        val matrix = Matrix().apply {
            postScale(if (exif.isFlipped) -scale else scale, scale)
            postRotate(exif.rotationDegrees.toFloat())
        }
        return Bitmap.createBitmap(read, 0, 0, read.width, read.height, matrix, true)
    }

    /** Unlike [BitmapFactory.decodeFile], throws when there is no file. Android may have cleared the cache. */
    private fun File.decode(options: BitmapFactory.Options): Bitmap? =
        inputStream().use { BitmapFactory.decodeStream(it, null, options) }

    private companion object {
        /** Sharp enough to read a menu by, at a few hundred kilobytes a photo in the phone and in every export. */
        const val MAX_EDGE = 1568
        const val QUALITY = 80
    }
}
