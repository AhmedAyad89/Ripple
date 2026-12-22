package app.ripple.ui

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import app.ripple.core.Change
import app.ripple.ui.parts.QuietButton
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.robolectric.shadows.ShadowToast

/** Dictates on Today, with a speech service that hears what the test says. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class DictationTest {
    @get:Rule
    val compose = createComposeRule()
    private val app = TestApp()
    private val phone = ApplicationProvider.getApplicationContext<Application>()
    private val recognizer: SpeechRecognizer get() = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
    private val service: ShadowSpeechRecognizer get() = shadowOf(recognizer)
    private val draft get() = app.today.text.text.toString()

    private fun addSpeechService() {
        val name = ComponentName(phone, "Speech")
        shadowOf(phone.packageManager).addServiceIfNotPresent(name)
        shadowOf(
            phone.packageManager
        ).addIntentFilterForService(name, IntentFilter(RecognitionService.SERVICE_INTERFACE))
    }

    private fun listen(dark: Boolean = false) {
        addSpeechService()
        shadowOf(phone).grantPermissions(Manifest.permission.RECORD_AUDIO)
        app.show(compose, dark)
        compose.onNodeWithContentDescription("Speak").performClick()
        compose.onNodeWithText("Listening").assertExists()
    }

    private fun heard(words: String) =
        Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(words)) }

    /** The service only tells what it is hearing when it was asked to. */
    private fun hearing(words: String) {
        if (service.lastRecognizerIntent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)) {
            service.triggerOnPartialResults(heard(words))
        }
    }

    private val isLong get() = service.lastRecognizerIntent.hasExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION)

    /** Lets the service answer, and [Dictation] try again. */
    private fun pass(millis: Long = 300) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        compose.waitForIdle()
    }

    private fun assertClosed() = compose.onNodeWithText("Listening").assertDoesNotExist()

    @Test
    fun `listens through pauses until Done`() {
        listen()
        captureScreenRoboImage("build/outputs/roborazzi/listening-empty-light.png")
        val request = service.lastRecognizerIntent
        val bound = request.getStringExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION)
        assertTrue("the named extra is set too", request.getIntExtra(bound, 0) > 0)

        service.triggerOnSegmentResults(heard("Lentil soup at the café"))
        hearing("with two slices of")
        pass()
        compose.onNodeWithText("Lentil soup at the café with two slices of").assertExists()
        captureScreenRoboImage("build/outputs/roborazzi/listening-light.png")
        assertEquals("", draft)

        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Done").assertIsNotEnabled()
        service.triggerOnSegmentResults(heard("with two slices of sourdough"))
        service.triggerOnEndOfSegmentedSession()
        pass()
        assertClosed()
        assertEquals("Lentil soup at the café with two slices of sourdough", draft)
    }

    @Test
    fun `draws in dark, and shows the end of long words`() {
        listen(dark = true)
        service.triggerOnSegmentResults(heard((1..80).joinToString(" ") { "and spoon $it" }))
        pass()
        captureScreenRoboImage("build/outputs/roborazzi/listening-long-dark.png")
    }

    @Test
    fun `listens again when the service ends at a pause`() {
        listen()
        service.triggerOnResults(heard("Coffee"))
        pass()
        // Nothing said for a while.
        repeat(5) {
            service.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
            pass()
        }
        service.triggerOnResults(heard("and a banana"))
        pass()
        compose.onNodeWithText("Coffee and a banana").assertExists()
        compose.onNodeWithText("Done").performClick()
        service.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        pass()
        assertClosed()
        assertEquals("Coffee and a banana", draft)
    }

    @Test
    fun `does without long sessions when the service can't do them`() {
        listen()
        service.triggerOnError(SpeechRecognizer.ERROR_CLIENT)
        pass()
        assertNull(service.lastRecognizerIntent.getStringExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION))
        compose.onNodeWithText("Listening").assertExists()
    }

    @Test
    fun `keeps the words when the service fails for good`() {
        listen()
        hearing("Rice")
        repeat(4) {
            if (!service.isDestroyed) service.triggerOnError(SpeechRecognizer.ERROR_NETWORK)
            pass()
        }
        assertClosed()
        assertEquals("Rice", draft)
        assertEquals("Dictation stopped. What was heard is kept.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `Done doesn't wait forever for a service that is silent`() {
        listen()
        hearing("Rice")
        pass()
        compose.onNodeWithText("Done").performClick()
        pass(4_000)
        assertClosed()
        assertEquals("Rice", draft)
    }

    @Test
    fun `Done between two sessions ends at once`() {
        listen()
        hearing("Rice")
        shadowOf(Looper.getMainLooper()).idle()
        service.triggerOnError(SpeechRecognizer.ERROR_NETWORK)
        compose.onNodeWithText("Done").performClick()
        assertClosed()
        assertEquals("Rice", draft)
    }

    @Test
    fun `closing the sheet keeps the words`() {
        app.today.text.edit { append("Lunch:") }
        listen()
        hearing("rice")
        pass()
        Espresso.pressBack()
        pass()
        assertClosed()
        assertEquals("Lunch: rice", draft)
        assertTrue("the microphone is let go", service.isDestroyed)
    }

    @Test
    fun `stops when nothing is said for two minutes`() {
        listen()
        compose.mainClock.advanceTimeBy(121_000)
        pass(4_000)
        assertClosed()
    }

    @Test
    fun `a meal that is read meanwhile does not interrupt`() = runBlocking {
        app.show(compose)
        compose.onNode(hasSetTextAction()).performTextInput("lentil soup")
        compose.onNodeWithText("Save").performClick()
        compose.waitFor("Saved · reading it now")
        addSpeechService()
        shadowOf(phone).grantPermissions(Manifest.permission.RECORD_AUDIO)
        compose.onNodeWithContentDescription("Speak").performClick()
        app.claude.answers(SOUP_REPLY)
        app.reader.catchUp()
        compose.waitFor("Lentil soup, sourdough")
        compose.onNodeWithText("Listening").assertExists()
        compose.onNodeWithText("Looks right").assertDoesNotExist()
        Unit
    }

    /** Only a button that dictates, in an app that [owner] and [registry] can play tricks on. */
    private fun showButton(
        owner: LifecycleOwner = TestOwner(),
        registry: ActivityResultRegistry? = null,
        onWords: (String) -> Unit
    ) {
        addSpeechService()
        compose.setContent {
            val results = LocalActivityResultRegistryOwner.current!!
            val resultsOwner = object : ActivityResultRegistryOwner {
                override val activityResultRegistry = registry ?: results.activityResultRegistry
            }
            CompositionLocalProvider(
                LocalLifecycleOwner provides owner,
                LocalActivityResultRegistryOwner provides resultsOwner
            ) {
                RippleTheme(false) { QuietButton("Speak", rememberSpeech(onWords)) }
            }
        }
        compose.onNodeWithText("Speak").performClick()
        pass()
    }

    private class TestOwner : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
    }

    @Test
    fun `leaving the app stops the microphone and keeps the words`() {
        val owner = TestOwner()
        var said = ""
        shadowOf(phone).grantPermissions(Manifest.permission.RECORD_AUDIO)
        showButton(owner) { said = it }
        compose.onNodeWithText("Listening").assertExists()
        hearing("rice")
        pass()
        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        pass()
        assertClosed()
        assertEquals("rice", said)
        assertTrue(service.isDestroyed)
    }

    @Test
    fun `coming back before the sheet is gone leaves the microphone off`() {
        val owner = TestOwner()
        var said = ""
        shadowOf(phone).grantPermissions(Manifest.permission.RECORD_AUDIO)
        showButton(owner) { said = it }
        hearing("rice")
        pass()
        compose.runOnUiThread {
            owner.lifecycle.currentState = Lifecycle.State.CREATED
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        pass()
        assertClosed()
        assertEquals("rice", said)
        assertTrue(service.isDestroyed)
    }

    @Test
    fun `does not listen when the microphone is refused`() {
        val refuses = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?
            ) {
                dispatchResult(requestCode, false)
            }
        }
        showButton(registry = refuses) {}
        pass()
        assertClosed()
        assertTrue(ShadowToast.getTextOfLatestToast().startsWith("Dictation needs the microphone."))
    }

    @Test
    fun `a passing problem does not end long sessions`() {
        listen()
        service.triggerOnSegmentResults(heard("Coffee"))
        service.triggerOnError(SpeechRecognizer.ERROR_NETWORK)
        pass()
        assertTrue("still through pauses", isLong)
        service.triggerOnError(SpeechRecognizer.ERROR_NETWORK)
        pass()
        assertFalse("not when it keeps failing", isLong)
        compose.onNodeWithText("Coffee").assertExists()
    }

    @Test
    fun `problems with words in between don't add up`() {
        listen()
        repeat(5) {
            service.triggerOnResults(heard("one"))
            service.triggerOnError(SpeechRecognizer.ERROR_NETWORK)
            pass()
        }
        compose.onNodeWithText("one one one one one").assertExists()
        compose.onNodeWithText("Listening").assertExists()
    }

    @Test
    fun `a correction can be dictated`() = runBlocking {
        addSpeechService()
        shadowOf(phone).grantPermissions(Manifest.permission.RECORD_AUDIO)
        app.show(compose)
        app.today.addWords("lentil soup")
        app.today.save()
        compose.waitForTruth { app.today.isEmpty }
        app.claude.answers(SOUP_REPLY)
        app.reader.catchUp()
        compose.waitFor("Looks right")

        val inSheet = hasContentDescription("Speak") and
            hasAnyAncestor(hasAnyDescendant(hasContentDescription("Add a detail")))
        compose.onNode(inSheet and !hasAnyAncestor(hasAnyDescendant(hasText("What happened?")))).performClick()
        pass()
        service.triggerOnSegmentResults(heard("with cream"))
        compose.onNodeWithText("Done").performClick()
        service.triggerOnEndOfSegmentedSession()
        pass()
        assertClosed()
        compose.onNodeWithText("Save").performClick()
        compose.waitForTruth {
            runBlocking { app.logged().single().corrections.lastOrNull()?.change == Change.Words("with cream") }
        }
    }

    @Test
    fun `says so when the phone takes no dictation`() {
        app.show(compose)
        compose.onNodeWithContentDescription("Speak").performClick()
        assertEquals("This phone has no app that takes dictation", ShadowToast.getTextOfLatestToast())
        assertClosed()
    }
}
