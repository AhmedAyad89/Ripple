package app.ripple.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNativeBitmap

/** As when the phone is full. */
@Implements(Bitmap::class, callNativeMethodsByDefault = true)
class CannotCompress : ShadowNativeBitmap() {
    @Suppress("unused", "UNUSED_PARAMETER")
    @Implementation
    fun compress(format: Bitmap.CompressFormat, quality: Int, to: OutputStream): Boolean = false
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotosTest {
    @get:Rule val temporary = TemporaryFolder()
    private val folder by lazy { File(temporary.root, "photos") }
    private val photos by lazy { Photos(folder) }

    @Test
    fun `keeps a smaller upright copy without the place it was taken`() = runBlocking {
        val taken = photo(4000, 2000) {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setLatLong(12.5, 34.5)
        }
        val kept = photos.file(photos.add { taken.inputStream() }!!)

        val bitmap = BitmapFactory.decodeFile(kept.path)
        assertEquals(784 to 1568, bitmap.width to bitmap.height)
        // The left half was red. Turned a quarter to the right, that is the top.
        assertTrue(Color.red(bitmap.getPixel(392, 300)) > 200)
        assertTrue(Color.blue(bitmap.getPixel(392, 1300)) > 200)
        val exif = ExifInterface(kept)
        assertNull(exif.latLong)
        assertEquals(0, exif.rotationDegrees)
        assertEquals("nothing else is left behind", listOf(kept), folder.listFiles()?.toList())

        photos.delete(kept.name)
        assertEquals(0, folder.listFiles()?.size)
    }

    @Test
    fun `a small photo keeps its size, and what is no photo is not kept`() = runBlocking {
        val kept = photos.file(photos.add { photo(300, 200) {}.inputStream() }!!)
        val bitmap = BitmapFactory.decodeFile(kept.path)
        assertEquals(300 to 200, bitmap.width to bitmap.height)

        assertNull(photos.add { "not a photo".byteInputStream() })
        assertNull(photos.add { null })
        assertNull(photos.add { throw SecurityException("The other app changed its mind") })
    }

    @Test
    fun `one there is no room for is an error to the import, and not kept on Today`() = runBlocking {
        folder.writeText("a file where the folder should be")
        val taken = photo(300, 200) {}
        assertNull(photos.add { taken.inputStream() })
        assertThrows(IOException::class.java) { runBlocking { photos.keep { taken.inputStream() } } }
        assertNull("no picture, whether there is room or not", photos.keep { "not a photo".byteInputStream() })
    }

    @Test
    fun `a photo that Android clears away meanwhile is an error, not something else than a picture`() {
        val bytes = photo(300, 200) {}.readBytes()
        val cache = File(System.getProperty("java.io.tmpdir")!!)
        val cleared = object : ByteArrayInputStream(bytes) {
            // By now it has been copied.
            override fun close() = cache.listFiles { it.name.startsWith("photo") }!!.forEach { it.delete() }
        }
        assertThrows(IOException::class.java) { runBlocking { photos.keep { cleared } } }
        assertNull(runBlocking { photos.add { cleared } })
    }

    @Test
    @Config(shadows = [CannotCompress::class])
    fun `one that can't be compressed is an error and leaves nothing behind`() {
        val dot = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
        )
        assertThrows(IOException::class.java) { runBlocking { photos.keep { dot.inputStream() } } }
        assertEquals(0, folder.listFiles()?.size)
    }

    private fun photo(width: Int, height: Int, exif: ExifInterface.() -> Unit): File {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        Canvas(bitmap).apply {
            clipRect(0, 0, width / 2, height)
            drawColor(Color.RED)
        }
        val file = temporary.newFile()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(file).apply(exif).saveAttributes()
        return file
    }
}
