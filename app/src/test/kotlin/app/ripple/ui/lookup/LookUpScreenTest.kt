package app.ripple.ui.lookup

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import app.ripple.ui.TestApp
import app.ripple.ui.draw
import app.ripple.ui.fillTheMonth
import app.ripple.ui.openOverview
import app.ripple.ui.waitFor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Looks up foods, tags and symptoms in a made-up month, and draws it to app/build/outputs/roborazzi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class LookUpScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private val app = TestApp()

    private fun lookUp() {
        compose.openOverview("Week")
        compose.onNodeWithContentDescription("Look something up").performClick()
    }

    @Test
    fun `a food is looked up, and back leads the same way`() = runBlocking {
        app.fillTheMonth()
        app.show(compose)
        lookUp()
        compose.waitFor("Sourdough bread")
        compose.draw("look-up-light")

        compose.onNode(hasSetTextAction()).performTextInput("lentils")
        compose.waitFor("Red lentil")
        compose.onNodeWithText("Sourdough bread").assertDoesNotExist()
        compose.onNodeWithText("Red lentil").performClick()

        compose.waitFor("On 26 days in the last six months.")
        compose.onNodeWithText("Food · Pulses (GOS)").assertExists()
        compose.waitFor(hasContentDescription("Before: gut perhaps fine"))
        compose.draw("topic-food-light")
        compose.onNodeWithText("Overall").performClick()
        compose.waitFor(hasContentDescription("Day: overall fine"))

        assertEquals(10, compose.onAllNodesWithText("Lentil soup, sourdough").fetchSemanticsNodes().size)
        compose.onNodeWithText("Show all 78").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(78, compose.onAllNodesWithText("Lentil soup, sourdough").fetchSemanticsNodes().size)

        compose.onAllNodesWithText("Lentil soup, sourdough")[0].performScrollTo().performClick()
        compose.waitFor("What Ripple understood")
        Espresso.pressBack()
        compose.waitFor("Food · Pulses (GOS)")
        Espresso.pressBack()
        compose.waitFor("Red lentil")
        compose.onNodeWithText("lentils").assertExists()
        Espresso.pressBack()
        compose.waitFor("14 – 20 Dec")
    }

    @Test
    fun `a guessed ingredient says maybe, and a symptom how strong it was`() = runBlocking {
        app.fillTheMonth()
        app.show(compose, dark = true)
        lookUp()
        compose.waitFor("Onion family")
        compose.onNodeWithText("Onion family").performClick()
        compose.waitFor("Tag · onion")
        compose.onAllNodesWithText("Lentil soup, sourdough · Onion · maybe")[0].assertExists()
        Espresso.pressBack()
        compose.waitFor("Bloating")
        compose.onNodeWithText("Bloating").performClick()
        compose.waitFor("bloated · severe")
        compose.draw("topic-symptom-dark")
    }

    @Test
    fun `nothing to look up, or nothing by that name, is said`() = runBlocking {
        app.show(compose)
        lookUp()
        compose.waitFor("Foods, tags and symptoms appear here once entries have been read.")
        compose.onNode(hasSetTextAction()).performTextReplacement("beet")
        compose.waitFor("Nothing by that name in your entries.")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    fun `a page in large text on a small phone`() = runBlocking {
        RuntimeEnvironment.setFontScale(2f)
        app.fillTheMonth()
        app.show(compose)
        lookUp()
        compose.waitFor("Onion")
        compose.onNode(hasText("Onion")).performClick()
        compose.waitFor(hasText("Food · Onion family"))
        compose.draw("topic-large-text-light")
    }
}
