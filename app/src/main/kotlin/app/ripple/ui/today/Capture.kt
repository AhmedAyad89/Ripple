package app.ripple.ui.today

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import app.ripple.R
import app.ripple.ui.orSay
import app.ripple.ui.rememberSpeech
import java.io.File
import java.io.InputStream

/** A photo that is still elsewhere. Once a copy is kept, [onKept] may clear it away. */
class PhotoSource(val open: () -> InputStream?, val onKept: () -> Unit = {})

/** The ways in besides typing. Each opens another app, which hands back what it got. */
class Capture(val takePhoto: () -> Unit, val pickPhotos: () -> Unit, val speak: () -> Unit)

@Composable
fun rememberCapture(onPhotos: (List<PhotoSource>) -> Unit, onWords: (String) -> Unit): Capture {
    val context = LocalContext.current
    // Kept through the camera app, which may push this one out of memory.
    var taking by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = taking?.let { cameraFile(context, it) }
        taking = null
        if (taken && file != null) {
            onPhotos(listOf(PhotoSource(file::inputStream, onKept = { file.delete() })))
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)) {
        onPhotos(it.map { uri -> PhotoSource({ context.contentResolver.openInputStream(uri) }) })
    }
    return Capture(
        takePhoto = {
            val name = "${System.currentTimeMillis()}.jpg"
            val file = cameraFile(context, name)
            file.parentFile?.mkdirs()
            taking = name
            context.orSay(R.string.no_camera) {
                camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
            }
        },
        pickPhotos = {
            context.orSay(R.string.no_gallery) {
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        },
        speak = rememberSpeech(onWords)
    )
}

private const val MAX_PHOTOS = 5

private fun cameraFile(context: Context, name: String) = File(File(context.cacheDir, "camera"), name)
