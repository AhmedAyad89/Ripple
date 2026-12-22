package app.ripple.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import app.ripple.claude.ClaudeReply
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.EntryKind
import app.ripple.core.Portion
import app.ripple.core.ReadingStatus
import app.ripple.core.TimeFrom
import app.ripple.ui.entry.EntryViewModel
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** The check sheet and Entry detail: correcting what was read. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class EntryTest {
    @get:Rule
    val compose = createComposeRule()
    private val app = TestApp()

    @Test
    fun `a meal that was just read can be put right with a few taps`() = runBlocking {
        logSoup()
        compose.waitFor("Saved · check while it’s fresh")
        captureScreenRoboImage("build/outputs/roborazzi/check-light.png")

        compose.onNodeWithContentDescription("Remove Sourdough").performClick()
        compose.waitFor(hasText("Sourdough") and !hasContentDescription("Remove Sourdough"))
        compose.onNodeWithText("Onion").performClick()
        compose.onNodeWithText("Large").performClick()
        compose.waitFor(hasText("Large") and isSelected())
        compose.onNodeWithText("Eaten out").performClick()
        compose.waitFor(hasText("Eaten out") and !isSelected())
        compose.onNodeWithText("Add").performClick()
        compose.onNode(hasSetTextAction() and hasText("Name")).performTextInput("Cumin")
        compose.onNodeWithText("Save").performClick()
        compose.waitFor("Cumin")
        compose.onNodeWithContentDescription("Rename").performClick()
        compose.onNode(hasSetTextAction() and hasText("Name")).performTextReplacement("My soup")
        compose.onNodeWithText("Save").performClick()
        compose.waitFor("My soup")

        val meal = entry().reading!!.meal!!
        assertEquals("My soup" to Portion.Large, meal.name to meal.portion)
        assertEquals(false, meal.eatenOut)
        assertEquals(
            listOf("Red lentils" to false, "Sourdough" to true, "Onion" to false, "Cumin" to false),
            meal.ingredients.map { it.name to it.removed }
        )
        assertEquals("no guess is left", 0, meal.ingredients.count { it.maybe })
        captureScreenRoboImage("build/outputs/roborazzi/check-corrected-light.png")

        compose.onNodeWithText("Large").performClick()
        compose.waitForTruth { runBlocking { entry().reading?.meal?.portion == null } }
        compose.waitForTruth { compose.onAllNodes(hasText("Large") and isSelected()).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Sourdough").performClick()
        compose.waitFor(hasContentDescription("Remove Sourdough"))
        compose.onNode(hasSetTextAction() and !hasContentDescription("What happened?")).performTextInput("with cream")
        compose.onNodeWithText("Save").performClick()
        compose.waitForTruth { runBlocking { entry().status == ReadingStatus.Pending } }
        assertEquals(Change.Words("with cream"), entry().corrections.last().change)
        assertNull("closed", app.today.checking)
    }

    @Test
    fun `the check sheet stays away while something else is being written`() = runBlocking {
        app.show(compose)
        app.today.addWords("lentil soup")
        app.today.save()
        compose.waitForTruth { app.today.isEmpty }
        compose.onNode(hasSetTextAction()).performTextInput("cof")
        app.claude.answers(SOUP_REPLY)
        app.reader.catchUp()
        compose.waitFor("Lentil soup, sourdough")
        assertNull(app.today.checking)
        Unit
    }

    @Test
    fun `the check sheet stays away when the user has moved on, or when it was no meal`() = runBlocking {
        app.show(compose)
        app.today.addWords("lentil soup")
        app.today.save()
        compose.waitForTruth { app.today.isEmpty }
        compose.onNode(hasText("Overview") and isSelectable()).performClick()
        compose.waitForIdle()
        app.claude.answers(SOUP_REPLY)
        app.reader.catchUp()
        compose.onNode(hasText("Today") and isSelectable()).performClick()
        compose.waitFor("Lentil soup, sourdough")
        assertNull(app.today.checking)

        app.today.addWords("onions tomorrow")
        app.today.save()
        compose.waitFor("onions tomorrow")
        app.claude.answers("""{"title":"Plan","occurredAt":null,"meal":null,"symptoms":[]}""")
        app.reader.catchUp()
        compose.waitForTruth { runBlocking { app.logged().none { it.status == ReadingStatus.Pending } } }
        assertNull(app.today.checking)
    }

    @Test
    fun `Entry detail shows everything, and a guessed time becomes certain`() = runBlocking {
        val photo = app.photos.add({ testPhoto() })!!
        val id = app.entries.save(
            EntryKind.Free("lentil soup at the café, they said no garlic", listOf(photo)),
            app.now
        )
        app.claude.answers(
            SOUP_REPLY.replace(
                "\"symptoms\":[]",
                """"symptoms":[{"name":"Tired","axis":"energy","severity":"mild","startedAt":null}]"""
            )
        )
        app.reader.catchUp()
        app.entries.correct(id, Change.Words("with a swirl of cream"))
        app.show(compose)
        compose.waitFor("Lentil soup, sourdough")
        compose.onNodeWithText("Lentil soup, sourdough").performClick()

        compose.waitFor(hasText("Lentil soup, sourdough") and isHeading())
        compose.waitForIdle()
        compose.draw("detail-light")
        compose.onNodeWithText("Saved · reading it now").assertExists()
        compose.onNodeWithText("Garlic left out, as you said.").assertExists()
        compose.onNodeWithText("Onion family").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Energy · mild").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("with a swirl of cream").performScrollTo().assertIsDisplayed()
        compose.draw("detail-end-light")

        compose.onNodeWithText("Today, ~13:05").performScrollTo().performClick()
        compose.onNodeWithText("Set").performClick()
        compose.waitFor("Today, 13:05")
        assertEquals(TimeFrom.Tapped, entry().timeFrom)

        compose.onNodeWithText("Today, 13:05").performClick()
        compose.onNodeWithContentDescription("Day after").assertIsNotEnabled()
        repeat(3) { compose.onNodeWithContentDescription("Day before").performClick() }
        compose.onNodeWithText("Set").performClick()
        compose.waitFor("Friday 18 Dec, 13:05")
    }

    @Test
    fun `a detail that is being written outlives the sheet, and keeps it open`() = runBlocking {
        logSoup()
        compose.waitFor("Saved · check while it’s fresh")
        val detail = compose.onNode(hasSetTextAction() and !hasContentDescription("What happened?"))
        detail.performTextInput("it was not for me")
        compose.onNode(hasText("Add") and hasAnySibling(hasSetTextAction())).performClick()
        compose.waitForTruth { runBlocking { entry().status == ReadingStatus.Pending } }
        detail.performTextInput("I only watched")
        app.claude.answers("""{"title":"Someone's soup","occurredAt":null,"meal":null,"symptoms":[]}""")
        app.reader.catchUp()
        compose.waitForTruth { runBlocking { entry().reading?.meal == null } }
        compose.waitForIdle()
        compose.onNodeWithText("I only watched").assertExists()
        assertNotNull("still open", app.today.checking)

        app.today.doneChecking()
        compose.waitForIdle()
        compose.onNode(hasText("lentil soup", substring = true)).performClick()
        compose.waitFor("I only watched")

        val afterAndroidEndedTheApp = EntryViewModel(app.entries, app.photos, app.clock, app.unread, app.saved)
        assertEquals("I only watched", afterAndroidEndedTheApp.detail(entry().id).text.toString())
    }

    @Test
    fun `the check sheet stays away when the user moves on before the entry is even saved`() = runBlocking {
        app.show(compose)
        app.today.addWords("lentil soup")
        app.today.save()
        app.today.stopWaiting()
        compose.waitForTruth { app.today.isEmpty }
        app.claude.answers(SOUP_REPLY)
        app.reader.catchUp()
        compose.waitFor("Lentil soup, sourdough")
        compose.waitForIdle()
        assertNull(app.today.checking)
    }

    @Test
    fun `a detail that can't be saved is not lost`() = runBlocking {
        logSoup()
        compose.waitFor("Saved · check while it’s fresh")
        app.refuseWrites()
        compose.onNode(hasSetTextAction() and !hasContentDescription("What happened?")).performTextInput("with cream")
        compose.onNode(hasText("Save") and isEnabled()).performClick()
        compose.waitForTruth { ShadowToast.getTextOfLatestToast() == "That could not be saved. Is the phone full?" }
        compose.onNodeWithText("with cream").assertExists()
        assertNotNull("still open", app.today.checking)
    }

    @Test
    fun `an entry that could not be read says so, and can be deleted`() = runBlocking {
        app.entries.save(EntryKind.Free("flat white"), app.now)
        app.claude.answers(ClaudeReply.Unusable)
        app.reader.catchUp()
        app.show(compose, dark = true)
        compose.waitFor("flat white")
        compose.onNodeWithText("flat white").performClick()
        compose.waitFor("Delete entry")
        compose.onNodeWithText("Try again").assertExists()
        compose.draw("detail-dark")

        compose.onNodeWithText("Delete entry").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Delete entry").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.waitFor("Nothing logged yet today.")
        compose.onNode(hasText("Today") and isSelectable()).assertIsSelected()
        Unit
    }

    private suspend fun logSoup() {
        app.show(compose)
        app.today.addWords("lentil soup and sourdough at the café, no garlic")
        app.today.save()
        compose.waitForTruth { app.today.isEmpty }
        app.claude.answers(SOUP_REPLY)
        app.reader.catchUp()
    }

    private suspend fun entry(): Entry = app.logged().single()
}
