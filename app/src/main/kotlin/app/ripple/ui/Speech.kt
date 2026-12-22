package app.ripple.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.ripple.R
import app.ripple.ui.parts.PrimaryButton
import app.ripple.ui.parts.RippleSheet
import kotlinx.coroutines.delay

/** Opens a sheet that listens until the user is done, and hands back what was said. */
@Composable
fun rememberSpeech(onWords: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    var listening by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) listening = true else context.say(R.string.no_microphone)
    }
    if (listening) {
        ListeningSheet(onEnd = { words, failed ->
            listening = false
            if (words.isNotEmpty()) onWords(words)
            if (failed) context.say(R.string.dictation_failed)
        })
    }
    return {
        // Answers at once when it was allowed before.
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            ask.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            context.say(R.string.no_speech)
        }
    }
}

@Composable
private fun ListeningSheet(onEnd: (words: String, failed: Boolean) -> Unit) {
    val context = LocalContext.current
    val currentOnEnd by rememberUpdatedState(onEnd)
    val dictation = remember { Dictation(context) { words, failed -> currentOnEnd(words, failed) } }
    // Android gives no microphone to an app in the background.
    LifecycleResumeEffect(dictation) {
        dictation.start()
        onPauseOrDispose { dictation.end() }
    }
    val words = dictation.words
    LaunchedEffect(words) {
        delay(FORGOTTEN_MILLIS)
        dictation.done()
    }
    RippleSheet(onDismiss = { dictation.end() }) {
        Text(stringResource(R.string.listening), style = MaterialTheme.typography.titleLarge)
        val scroll = rememberScrollState()
        LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
        Text(
            words.ifEmpty { stringResource(R.string.listening_hint) },
            Modifier.fillMaxWidth().heightIn(96.dp, 240.dp).verticalScroll(scroll).keepScreenOn(),
            color = if (words.isEmpty()) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            style = MaterialTheme.typography.bodyMedium
        )
        PrimaryButton(
            stringResource(R.string.done),
            dictation::done,
            Modifier.fillMaxWidth(),
            enabled = !dictation.isEnding
        )
    }
}

/** With nothing said for this long, the phone was probably put down. */
private const val FORGOTTEN_MILLIS = 120_000L

/** Runs [launch], or says [problem] when the phone has no app for it. */
fun Context.orSay(@StringRes problem: Int, launch: () -> Unit) {
    try {
        launch()
    } catch (_: ActivityNotFoundException) {
        say(problem)
    }
}

private fun Context.say(@StringRes problem: Int) = Toast.makeText(this, problem, Toast.LENGTH_LONG).show()
