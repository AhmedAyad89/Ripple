package app.ripple.ui.lookup

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.test.espresso.Espresso
import app.ripple.core.EntryKind
import app.ripple.ui.SOUP_REPLY
import app.ripple.ui.TestApp
import app.ripple.ui.draw
import app.ripple.ui.fillTheDay
import app.ripple.ui.fillTheMonth
import app.ripple.ui.openOverview
import app.ripple.ui.waitFor
import java.time.Duration
import java.time.OffsetDateTime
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
    val compose = createAndroidComposeRule<ComponentActivity>()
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

        // Three meals a day, and the day's marks only once.
        assertEquals(10, countDays())
        assertEquals(30, countMeals())
        compose.onNodeWithText("Show 16 more days").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(26, countDays())
        assertEquals(78, countMeals())
        compose.onNodeWithText("Show", substring = true).assertDoesNotExist()

        compose.onAllNodesWithText("Lentil soup, sourdough")[77].performScrollTo().performClick()
        compose.waitFor("What Ripple understood")
        Espresso.pressBack()
        // The page is as it was left.
        compose.waitFor("Food · Pulses (GOS)")
        compose.onAllNodesWithText("Lentil soup, sourdough")[77].assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("Day: overall fine"))[0].assertExists()
        Espresso.pressBack()
        // Opened from the list, it starts afresh.
        compose.waitFor("Red lentil")
        compose.onNodeWithText("Red lentil").performClick()
        compose.waitFor(hasContentDescription("Before: gut perhaps fine"))
        assertEquals(10, countDays())
        compose.onNodeWithText("Food · Pulses (GOS)").assertIsDisplayed()
        Espresso.pressBack()
        compose.waitFor("Red lentil")
        compose.onNodeWithText("lentils").assertExists()
        Espresso.pressBack()
        compose.waitFor("14 – 20 Dec")
        compose.onNodeWithContentDescription("Look something up").performClick()
        compose.waitFor("Sourdough bread")
        compose.onNodeWithText("lentils").assertDoesNotExist()
    }

    private fun countDays() =
        compose.onAllNodes(hasContentDescription("Day: ", substring = true)).fetchSemanticsNodes().size

    private fun countMeals() = compose.onAllNodesWithText("Lentil soup, sourdough").fetchSemanticsNodes().size

    @Test
    fun `a page that is still open the next day counts from that day`() = runBlocking {
        app.fillTheDay()
        app.show(compose)
        lookUp()
        compose.waitFor("Red lentil")
        compose.onNodeWithText("Red lentil").performClick()
        compose.waitFor("Food · Pulses (GOS)")
        compose.onNodeWithText("Today").assertExists()
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        app.clock.now += Duration.ofDays(1)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitFor("Yesterday")
        compose.onNodeWithText("Today").assertDoesNotExist()
    }

    @Test
    fun `what came from old Ripple and was never read is said to be missing`() = runBlocking {
        app.fillTheDay()
        app.entries.saveOld(
            EntryKind.Free("lentil soup"),
            app.now.minusMonths(3),
            oldId = "1",
            name = "Lentil soup",
            isMeal = true,
            nameByHand = false,
            toRead = false
        )
        app.show(compose)
        lookUp()
        compose.waitFor("Red lentil")
        compose.onNodeWithText("Red lentil").performClick()
        compose.waitFor("On 1 day in the last six months.")
        compose.onNodeWithText("What came from old Ripple up to 21 Sep 2026", substring = true).assertExists()
        compose.draw("topic-never-read-light")
    }

    @Test
    fun `a tag with many foods names the first few`() = runBlocking {
        app.entries.save(EntryKind.Free("a big buffet"), app.now)
        val ingredients = (1..100).joinToString {
            """{"name":"Dish $it","food":"dish $it","tags":["Buffet"],"maybe":false}"""
        }
        app.claude.answers(
            """{"title":"Buffet","occurredAt":null,"meal":{"name":"Big buffet","eatenOut":true,"portion":null,
                "ingredients":[$ingredients],"leftOut":[]},"symptoms":[]}"""
        )
        app.reader.catchUp()
        app.show(compose, dark = true)
        lookUp()
        compose.waitFor("Buffet")
        compose.onNodeWithText("Buffet").performClick()
        compose.waitFor("Tag · dish 1, dish 2, dish 3, dish 4, dish 5 and 95 more")
        compose.draw("topic-tag-dark")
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
        Espresso.pressBack()
        compose.waitFor("Tired")
        compose.onNodeWithText("Tired").performClick()
        // Its own, and not the gut's.
        compose.waitFor(hasContentDescription("Day: energy", substring = true))
    }

    @Test
    fun `nothing to look up, or nothing by that name, is said`() = runBlocking {
        app.show(compose)
        lookUp()
        compose.waitFor("Foods, tags and symptoms appear here once entries have been read.")
        compose.onNode(hasSetTextAction()).performTextReplacement("beet")
        compose.waitFor("No food, tag or symptom by that name.")
    }

    @Test
    @Config(qualifiers = "w320dp-h320dp-xxhdpi")
    fun `back from a page leads to the same place in the list`() = runBlocking<Unit> {
        app.fillTheMonth()
        app.show(compose)
        lookUp()
        compose.waitFor("Bloating")
        compose.onNodeWithText("Bloating").assertIsNotDisplayed()
        compose.onNodeWithText("Bloating").performScrollTo().performClick()
        compose.waitFor("Symptom or feeling")
        Espresso.pressBack()
        compose.waitFor("Bloating")
        compose.onNodeWithText("Bloating").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xxhdpi")
    fun `a page in large text on a small phone`() = runBlocking {
        RuntimeEnvironment.setFontScale(2f)
        // The longest a day can be.
        app.entries.save(EntryKind.Free("soup"), OffsetDateTime.parse("2025-12-24T13:00+01:00"), timeTapped = true)
        app.claude.answers(SOUP_REPLY)
        app.reader.catchUp()
        app.fillTheDay()
        app.show(compose)
        lookUp()
        compose.waitFor("Onion")
        compose.onNode(hasText("Onion")).performClick()
        compose.waitFor(hasText("Food · Onion family"))
        compose.onNodeWithText("Wednesday 24 Dec 2025").performScrollTo()
        compose.draw("topic-large-text-light")
    }
}
