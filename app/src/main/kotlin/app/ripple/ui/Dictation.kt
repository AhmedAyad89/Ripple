package app.ripple.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Listens through the phone's own speech service until [done], however long the pauses are. From Android 13 on one
 * session can run through them. Where the service ends it anyway, the next one starts at once. [onEnd] is called once,
 * with everything that was heard, also when dictation [failed][onEnd]. Needs the microphone permission.
 */
class Dictation(private val context: Context, private val onEnd: (words: String, failed: Boolean) -> Unit) :
    RecognitionListener {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var throughPauses = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    private var longWorked = false

    /** In a row, with nothing heard in between. */
    private var failures = 0
    private var ended = false

    private var kept by mutableStateOf("")

    /** What is being said right now. The service may still change its mind about it. */
    private var hearing by mutableStateOf("")

    val words get() = "$kept $hearing".trim()

    /** Done was tapped, and the last words are still being worked out. */
    var isEnding by mutableStateOf(false)
        private set

    fun start() {
        // The app can come back before its sheet is gone.
        if (ended) return
        val recognizer = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(this)
            recognizer = it
        }
        recognizer.startListening(request())
    }

    fun done() {
        if (isEnding || ended) return
        isEnding = true
        main.removeCallbacksAndMessages(null)
        val recognizer = recognizer ?: return end()
        recognizer.stopListening()
        main.postDelayed({ end() }, LAST_WORDS_MILLIS)
    }

    /** Stops at once, with the words as they are now. */
    fun end(failed: Boolean = false) {
        if (ended) return
        ended = true
        forget()
        onEnd(words, failed)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        if (!ended) partialResults.words()?.let { hearing = it }
    }

    override fun onSegmentResults(segmentResults: Bundle) {
        longWorked = true
        keep(segmentResults.words())
    }

    override fun onEndOfSegmentedSession() {
        keep(null)
        next()
    }

    override fun onResults(results: Bundle?) {
        keep(results.words())
        next()
    }

    override fun onError(error: Int) {
        if (ended) return
        keep(null)
        if (isEnding) return end()
        if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
            if (++failures == MAX_FAILURES) return end(failed = true)
            // Perhaps this service can't do long sessions. One that did just had a passing problem.
            if (!longWorked || failures > 1) throughPauses = false
        }
        // Needs a new one, a moment later, or the service may say that it is still busy.
        forget()
        main.postDelayed(::start, RETRY_MILLIS)
    }

    /** Keeps the [final] words, or without any the ones heard until now. */
    private fun keep(final: String?) {
        if (ended) return
        val heard = final ?: hearing
        hearing = ""
        if (heard.isEmpty()) return
        kept = "$kept $heard".trim()
        failures = 0
    }

    private fun next() {
        if (ended) return
        if (isEnding) end() else start()
    }

    private fun forget() {
        main.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
    }

    private fun request() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        if (throughPauses) {
            // Names the extra that says when the session ends. Its other choice, a length of silence, is often ignored.
            val length = RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS
            putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, length)
            putExtra(length, SESSION_MILLIS)
        }
    }

    private fun Bundle?.words(): String? =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.ifEmpty { null }

    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit

    private companion object {
        const val SESSION_MILLIS = 600_000
        const val LAST_WORDS_MILLIS = 3_000L
        const val RETRY_MILLIS = 250L
        const val MAX_FAILURES = 3
    }
}
