package app.ripple.ui.today

import androidx.compose.foundation.text.input.clearText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.ripple.backup.FakeFolder
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Change
import app.ripple.core.EntryKind
import app.ripple.core.Level
import app.ripple.core.RippleDay
import app.ripple.core.TimeFrom
import app.ripple.imports.night
import app.ripple.ui.SOUP_REPLY
import app.ripple.ui.TestApp
import app.ripple.ui.draw
import app.ripple.ui.fillTheDay
import app.ripple.ui.openOverview
import app.ripple.ui.testPhoto
import app.ripple.ui.waitFor
import app.ripple.ui.waitForTruth
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** Uses Today the way a day goes, and draws it to app/build/outputs/roborazzi so it can be looked at. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class TodayScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private val app = TestApp()

    @Test
    fun `Today says so when the weekly backup is two weeks late, and only then`() = runBlocking {
        val folder = FakeFolder.setUp()
        app.weekly.use(folder.tree)
        app.weekly.keepUp()
        folder.isGone = true
        app.clock.now += Duration.ofDays(13)
        app.weekly.keepUp()
        app.show(compose, dark = true)
        compose.waitFor("Nothing logged yet today.")
        compose.onNode(hasText("No backup", substring = true)).assertDoesNotExist()

        app.clock.now += Duration.ofDays(1)
        app.today.refresh()
        compose.waitFor("No backup since Monday 21 Dec")
        compose.draw("today-backup-late-dark")
        compose.onNodeWithText("No backup since Monday 21 Dec").performClick()
        compose.waitFor(hasText("Into “Ripple”. Last backup: Monday 21 Dec. The last try failed.", substring = true))
        compose.draw("settings-backup-failed-dark")
    }

    @Test
    fun `words are saved at once and the row fills in when they are read`() = runBlocking {
        app.show(compose)
        compose.waitFor("Nothing logged yet today.")
        compose.draw("today-empty-light")

        compose.onNode(hasSetTextAction()).performClick()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("lentil soup at the café, no garlic")
        compose.draw("composing-light")
        compose.onNodeWithText("Save").performClick()

        compose.waitFor("Saved · reading it now")
        compose.onNodeWithText("lentil soup at the café, no garlic").assertExists()
        assertEquals(TimeFrom.Saved, app.logged().single().timeFrom)
        assertTrue("the draft is gone", app.today.isEmpty)

        app.claude.answers(SOUP_REPLY)
        app.reader.catchUp()
        compose.waitFor("Looks right")
        compose.onNodeWithText("Looks right").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Lentil soup, sourdough").assertExists()
        compose.onNodeWithText("Red lentils, Sourdough · eaten out").assertExists()
        compose.onNodeWithText("~13:05").assertExists()
        Unit
    }

    @Test
    fun `a full day`() = runBlocking {
        app.fillTheDay()
        app.show(compose)
        compose.waitFor("Lentil soup, sourdough")
        compose.onNodeWithText("Gut · mild · since 13:30").assertExists()
        compose.onNodeWithText("Bristol 4 · urgent").assertExists()
        compose.onNodeWithText("Try again").assertExists()
        compose.draw("today-light")

        compose.onNodeWithText("Try again").performClick()
        compose.waitForTruth { compose.onAllNodes(hasText("Try again")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun `a full day in the dark`() = runBlocking {
        app.fillTheDay()
        app.show(compose, dark = true)
        compose.waitFor("Lentil soup, sourdough")
        compose.onNodeWithText("Gut, sleep, energy").performClick()
        compose.waitForIdle()
        compose.draw("today-dark")
    }

    @Test
    fun `a level is one tap, and tapping it again clears it`() = runBlocking {
        app.show(compose)
        compose.onNodeWithText("Meh").performClick()
        compose.waitForTruth { runBlocking { app.logged() }.isNotEmpty() }
        assertEquals(EntryKind.DayTap(Axis.Overall, Level.Meh), app.logged().single().kind)
        compose.waitFor(hasText("Meh") and isChosen)
        compose.onNodeWithText("Nothing logged yet today.").assertExists()

        compose.onNodeWithText("Meh").performClick()
        compose.waitForTruth { runBlocking { app.logged() }.isEmpty() }
        compose.waitForTruth { compose.onAllNodes(isChosen and hasText("Meh")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun `a bowel movement starts at the usual form`() = runBlocking {
        app.show(compose)
        compose.onNodeWithText("Bowel movement").performClick()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("3").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitFor("Bristol 3")

        compose.onNode(hasText("Bowel movement") and isChip).performClick()
        compose.waitFor("Type 3 · firm with cracks")
        compose.onNodeWithText("3").assertIsSelected()
        compose.onNodeWithText("Urgent").performClick()
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/bowel-light.png")
        compose.onNodeWithText("Save").performClick()
        compose.waitFor("Bristol 3 · urgent")
        assertEquals(2, app.logged().size)
    }

    @Test
    fun `an entry can be set earlier while composing`() = runBlocking {
        app.show(compose)
        app.today.addWords("coffee")
        compose.onNodeWithText("Now").performClick()
        compose.onNodeWithText("Today, 15:42").assertExists()
        captureScreenRoboImage("build/outputs/roborazzi/time-light.png")
        compose.onNodeWithText("Cancel").performClick()

        app.today.pickTime(app.now.minusHours(20))
        compose.waitFor("Yesterday, 19:42")
        compose.draw("composing-yesterday-light")
        compose.onNodeWithText("Yesterday, 19:42").performClick()
        compose.onAllNodesWithText("Yesterday, 19:42").assertCountEquals(2)
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitForTruth { app.today.isEmpty }
        val yesterday = app.logged(RippleDay.of(app.now.minusDays(1))).single()
        assertEquals(app.now.minusHours(20) to TimeFrom.Tapped, yesterday.occurredAt to yesterday.timeFrom)
        compose.waitForTruth { ShadowToast.getTextOfLatestToast() == "Saved to yesterday" }
    }

    @Test
    fun `an entry that turns out to be of another day says where it went`() = runBlocking {
        app.show(compose)
        app.today.addWords("on Saturday I had soup")
        app.today.save()
        // The same words stand in the input until it is saved.
        compose.waitForTruth { app.today.isEmpty }
        compose.waitFor("on Saturday I had soup")
        assertEquals("it is on Today, so there is nothing to say", 0, ShadowToast.shownToastCount())

        app.claude.answers(SOUP_REPLY.replace("2026-12-21T13:05", "2026-12-19T13:05"))
        app.reader.catchUp()
        compose.waitForTruth { ShadowToast.getTextOfLatestToast() == "Saved to Saturday 19 Dec" }
    }

    @Test
    fun `entries corrected in Entry detail say where they are once Today is back`() = runBlocking {
        for (words in listOf("soup", "rice", "tea", "cake")) app.entries.save(EntryKind.Free(words), app.now)
        app.show(compose)
        compose.waitFor("soup")
        val (cake, tea, rice, soup) = app.logged().map { it.id }
        compose.onNodeWithText("tea").performClick()
        compose.waitFor("Delete entry")
        app.entries.correct(soup, Change.Time(app.now.minusDays(1)))
        app.entries.correct(rice, Change.Time(app.now.minusDays(2)))
        app.entries.correct(tea, Change.Time(app.now.minusDays(1)))
        app.entries.correct(cake, Change.Time(app.now.minusDays(3)))
        compose.waitForTruth { app.today.gone.size == 4 }
        app.entries.correct(tea, Change.Time(app.now))
        app.entries.delete(cake)
        assertEquals(0, ShadowToast.shownToastCount())

        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitForTruth { app.today.gone.isEmpty() }
        assertEquals("not for the one that is back, nor the deleted one", 2, ShadowToast.shownToastCount())
        assertTrue(ShadowToast.showedToast("Saved to yesterday"))
        assertTrue(ShadowToast.showedToast("Saved to Saturday 19 Dec"))
    }

    @Test
    fun `an entry moved to a day that has just begun is not said to be elsewhere`() = runBlocking {
        app.entries.save(EntryKind.Free("soup"), app.now)
        app.show(compose)
        compose.waitFor("soup")
        app.clock.now += Duration.ofHours(11)
        app.entries.correct(app.logged(RippleDay.of(app.now.minusDays(1))).single().id, Change.Time(app.now))
        compose.waitFor("Nothing logged yet today.")
        compose.waitForTruth { app.today.gone.isEmpty() }
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test
    fun `an entry that is deleted goes without a word`() = runBlocking {
        app.show(compose)
        app.today.saveBowelMovement(BristolForm(4), urgent = false, time = null, onSaved = {})
        compose.waitFor("Bristol 4")
        app.entries.delete(app.logged().single().id)
        compose.waitForTruth { app.today.gone.isEmpty() }
        compose.waitFor("Nothing logged yet today.")
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test
    fun `a draft survives the app being closed by Android`() = runBlocking {
        app.show(compose)
        compose.onNode(hasSetTextAction()).performTextInput("soup")
        var cleared = 0
        app.today.addPhotos(
            listOf(
                PhotoSource({ testPhoto() }, onKept = { cleared++ }),
                PhotoSource({ throw SecurityException("No longer yours") }, onKept = { cleared++ })
            )
        )
        compose.waitForTruth { app.today.photoNames.isNotEmpty() && app.today.canSave }
        assertEquals("only what was kept is cleared away", 1, cleared)
        app.today.addWords("and bread")
        app.today.pickTime(app.now.minusHours(1))
        compose.waitForIdle()
        compose.draw("draft-light")

        val back = TodayViewModel(app.entries, app.photos, app.weekly, app.clock, app.saved)
        assertEquals("soup and bread", back.text.text.toString())
        assertEquals(app.now.minusHours(1), back.time)
        assertTrue(back.photo(back.photoNames.single()).exists())

        compose.onNodeWithContentDescription("Remove photo").performClick()
        compose.waitForTruth { isGone(back.photoNames.single()) }
    }

    @Test
    fun `a draft from before the save can't delete the photo of the saved entry`() = runBlocking {
        val photo = app.photos.add { testPhoto() }!!
        app.entries.save(EntryKind.Free("soup", listOf(photo)), app.now)
        app.saved["photos"] = arrayListOf(photo)
        app.show(compose)
        assertEquals(listOf(photo), app.today.photoNames)
        app.today.removePhoto(photo)
        assertTrue(app.today.isEmpty)
        waitForRemovals()
        assertFalse(isGone(photo))
    }

    /** Files go in the background, one after the other, so once a new one has gone, those before it would have too. */
    private fun waitForRemovals() {
        app.today.addPhotos(listOf(PhotoSource({ testPhoto() })))
        compose.waitForTruth { app.today.photoNames.isNotEmpty() && !app.today.isBusy }
        val photo = app.today.photoNames.single()
        app.today.removePhoto(photo)
        compose.waitForTruth { isGone(photo) }
    }

    /** Here, unlike on a phone, a thumbnail that is loaded too late leaves an empty file where the photo was. */
    private fun isGone(photo: String) = app.photos.file(photo).length() == 0L

    @Test
    fun `what is added while an entry is being saved is kept for the next`() = runBlocking {
        app.show(compose)
        app.today.addPhotos(listOf(PhotoSource({ testPhoto() })))
        compose.waitForTruth { app.today.canSave }
        val photo = app.today.photoNames.single()
        app.today.addWords("soup")
        app.today.save()
        app.today.addWords("coffee")
        app.today.removePhoto(photo)
        compose.waitForTruth { !app.today.isBusy }
        assertEquals("coffee", app.today.text.text.toString())
        assertEquals(EntryKind.Free("soup", listOf(photo)), app.logged().single().kind)
        assertFalse(isGone(photo))

        app.today.removePhoto(photo)
        waitForRemovals()
        assertFalse("a tap that came too late", isGone(photo))
    }

    @Test
    fun `when nothing can be written, the draft stays and the user is told`() = runBlocking {
        app.show(compose)
        app.today.addWords("soup")
        app.refuseWrites()
        app.today.save()
        compose.waitForTruth { ShadowToast.getTextOfLatestToast() == "That could not be saved. Is the phone full?" }
        assertEquals("soup", app.today.text.text.toString())
        assertTrue("it can be tried again", app.today.canSave)

        app.today.text.clearText()
        compose.onNode(hasText("Bowel movement")).performClick()
        compose.onNodeWithText("3").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitForTruth { !app.today.isBusy }
        compose.onNodeWithText("Type 3 · firm with cracks").assertExists()
        Unit
    }

    @Test
    fun `a new day starts afresh, on Overview too`() = runBlocking {
        app.show(compose)
        app.today.tapLevel(Axis.Gut, Level.Bad)
        compose.waitForTruth { !app.today.isBusy }
        compose.openOverview("Day")
        repeat(3) { compose.onNodeWithContentDescription("Earlier").performClick() }
        compose.onNode(hasText("Today") and isSelectable()).performClick()
        compose.waitForIdle()

        app.clock.now += Duration.ofDays(1)
        app.today.tapLevel(Axis.Gut, Level.Bad)
        compose.waitForTruth { !app.today.isBusy }
        assertEquals(EntryKind.DayTap(Axis.Gut, Level.Bad), app.logged().single().kind)
        compose.onNode(hasText("Overview") and isSelectable()).performClick()
        compose.waitFor("21 – 27 Dec")
        compose.onNodeWithText("Week").assertIsSelected()
        Unit
    }

    @Test
    fun `a symptom since the evening before says which day`() = runBlocking {
        app.entries.save(EntryKind.Free("bloated since last night"), app.now)
        app.claude.answers(
            """{"title":"Bloating","occurredAt":null,"meal":null,"symptoms":[
                {"name":"Bloating","axis":"gut","severity":"mild","startedAt":"2026-12-20T19:00"}]}"""
        )
        app.reader.catchUp()
        app.show(compose)
        compose.waitFor("Gut · mild · since Sunday 19:00")
    }

    @Test
    fun `after two in the morning Today is a new day`() = runBlocking {
        app.entries.save(EntryKind.Free("soup"), app.now)
        app.show(compose)
        compose.waitFor("soup")
        app.clock.now += Duration.ofHours(11)
        app.today.refresh()
        compose.waitFor("Nothing logged yet today.")
        compose.onNodeWithText("Tuesday").assertExists()
        Unit
    }

    private companion object {
        val isChosen = isSelected()

        /** The chip, not the row of the same name, which also holds a time. */
        val isChip = hasClickAction() and !hasText("15:42")
    }
}
