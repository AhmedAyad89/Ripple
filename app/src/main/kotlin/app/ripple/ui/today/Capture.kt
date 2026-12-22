package app.ripple.ui.today

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import app.ripple.R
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
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onWords)
        }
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
        speak = {
            context.orSay(R.string.no_speech) {
                speech.launch(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                )
            }
        }
    )
}

private const val MAX_PHOTOS = 5

private fun cameraFile(context: Context, name: String) = File(File(context.cacheDir, "camera"), name)

/** Runs [launch], or says [problem] when the phone has no app for it. */
private fun Context.orSay(@StringRes problem: Int, launch: () -> Unit) {
    try {
        launch()
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, problem, Toast.LENGTH_SHORT).show()
    }
}
