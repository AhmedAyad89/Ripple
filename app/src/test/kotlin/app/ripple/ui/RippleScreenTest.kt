package app.ripple.ui

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.text.input.clearText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.viewModelScope
import androidx.test.espresso.Espresso
import app.ripple.R
import app.ripple.claude.ClaudeReply
import app.ripple.claude.KeyState
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Change
import app.ripple.core.EntryKind
import app.ripple.core.GARMIN
import app.ripple.core.GlucoseReading
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.Level
import app.ripple.core.RippleDay
import app.ripple.core.TimeFrom
import app.ripple.data.CallPurpose
import app.ripple.data.HealthSync
import app.ripple.data.TokenUse
import app.ripple.imports.HealthImport
import app.ripple.imports.night
import app.ripple.imports.workout
import app.ripple.ui.entry.Unread
import app.ripple.ui.settings.SettingsViewModel
import app.ripple.ui.today.PhotoSource
import app.ripple.ui.today.TodayViewModel
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.TimeZone
import kotlin.math.exp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

private object FullPhone : OutputStream() {
    override fun write(b: Int) = throw IOException("No space left")
}

/** Uses the app the way a day goes, and draws the screens to app/build/outputs/roborazzi so they can be looked at. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class RippleScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private val app = TestApp()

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
        fillTheDay()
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
        fillTheDay()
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
    fun `Overview says so when a retry can't be saved`() = runBlocking {
        app.entries.save(EntryKind.Free("soup"), app.now.minusDays(1))
        app.claude.answers(ClaudeReply.Unusable)
        app.reader.catchUp()
        app.show(compose)
        openOverview("Day")
        compose.waitFor("Try again")
        app.refuseWrites()
        compose.onNodeWithText("Try again").performClick()
        compose.waitForTruth { ShadowToast.getTextOfLatestToast() == "That could not be saved. Is the phone full?" }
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

        val back = TodayViewModel(app.entries, app.photos, app.clock, app.saved)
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
        openOverview("Day")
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
    fun `a day in Overview has a chart and its entries, and goes no further than today`() = runBlocking {
        fillTheDay()
        app.entries.save(EntryKind.Free("rice, chicken"), app.now.minusDays(1))
        app.health.keep(
            listOf(
                night("night", "2026-12-20T23:30+01:00", "2026-12-21T07:05+01:00", HealthData.Sleep(awakeMinutes = 15)),
                workout("run", "2026-12-21T11:00+01:00", 40, "Running")
            )
        )
        app.show(compose)
        openOverview("Day")
        compose.onNode(hasText("Overview") and isHeading()).assertExists()
        compose.waitFor("rice, chicken")
        compose.onNodeWithText("Yesterday").assertExists()

        compose.onNodeWithContentDescription("Later").assertIsEnabled().performClick()
        compose.waitFor("Overall: meh")
        compose.onNodeWithContentDescription("Later").assertIsNotEnabled()
        compose.draw("overview-day-light")

        repeat(2) { compose.onNodeWithContentDescription("Earlier").performClick() }
        compose.waitFor("Saturday 19 Dec")
        compose.waitFor("Nothing logged.")
        compose.draw("overview-empty-light")
    }

    @Test
    fun `Overview opens on last week, and a tap opens a day of it`() = runBlocking {
        fillTheMonth()
        app.show(compose)
        compose.onNode(hasText("Overview") and isSelectable()).performClick()
        compose.waitFor("14 – 20 Dec")
        compose.onNodeWithText("Week").assertIsSelected()
        compose.draw("overview-week-light")

        compose.onNode(hasContentDescription("Thursday 17 Dec", substring = true)).performClick()
        compose.waitFor("Thursday 17 Dec")
        compose.onNodeWithText("Day").assertIsSelected()
        compose.onNodeWithText("Through the day").assertExists()
        Espresso.pressBack()
        compose.waitFor("14 – 20 Dec")

        compose.onNodeWithContentDescription("Later").performClick()
        compose.waitFor("21 – 27 Dec")
        compose.onNodeWithContentDescription("Later").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Tuesday 22 Dec").assertIsNotEnabled()
        Unit
    }

    @Test
    fun `each day of a week says in words what is drawn of it, and so does each part`() = runBlocking {
        fun at(time: String) = OffsetDateTime.parse("2026-12-$time+01:00")
        app.entries.save(EntryKind.Free("soup"), at("15T13:00"), timeTapped = true)
        app.claude.answers(SOUP_REPLY)
        app.entries.save(EntryKind.Free("bloated and tired"), at("15T15:00"), timeTapped = true)
        app.claude.answers(
            """{"title":"Bloating","occurredAt":null,"meal":null,"symptoms":[
                {"name":"Bloating","axis":"gut","severity":"mild","startedAt":null},
                {"name":"Tired","axis":"energy","severity":"mild","startedAt":null}]}"""
        )
        app.reader.catchUp()
        app.entries.save(EntryKind.BowelMovement(BristolForm(4), urgent = false), at("15T09:00"))
        app.entries.save(EntryKind.Free("rice, not read yet"), at("16T13:00"))
        app.health.keep(
            listOf(
                night("night", "2026-12-14T23:00+01:00", "2026-12-15T06:30+01:00"),
                workout("run", "2026-12-15T18:00+01:00", 40, "Running")
            )
        )
        app.show(compose)
        openOverview("Week")
        compose.waitFor(
            hasContentDescription(
                "Tuesday 15 Dec, 3 entries, Slept 7 h 30, 1 meal, 2 symptoms, 1 bowel movement, 1 workout"
            )
        )
        compose.onNodeWithContentDescription("Wednesday 16 Dec, 1 entry").assertExists()
        compose.onNodeWithContentDescription("Thursday 17 Dec, nothing logged").assertExists()

        // Left of the columns, which would hide them from TalkBack.
        val columns = compose.onNode(hasContentDescription("Monday 14 Dec", substring = true))
            .getUnclippedBoundsInRoot().left
        for ((title, note) in listOf("Sleep" to "average 7 h 30", "Training" to "1 workout, minutes")) {
            val heading = compose.onNode(isHeading() and hasText(title) and hasText(note, substring = true))
            assertTrue(title, heading.getUnclippedBoundsInRoot().left < columns)
        }
    }

    @Test
    fun `only when symptoms are left out does Overview say which are drawn`() = runBlocking {
        val week = "Tap a day to open it."
        val month = "Tap or slide across the chart to open a day."
        val note = " Where a day’s symptoms don’t fit, the strongest are drawn."

        suspend fun symptoms(vararg axes: String) {
            app.entries.save(EntryKind.Free("not well"), app.now.minusDays(1), timeTapped = true)
            val all = axes.joinToString { """{"name":"Made up","axis":"$it","severity":"mild","startedAt":null}""" }
            app.claude.answers("""{"title":"Not well","occurredAt":null,"meal":null,"symptoms":[$all]}""")
            app.reader.catchUp()
        }
        symptoms("gut", "energy")
        app.show(compose)
        openOverview("Week")
        compose.waitFor(week)
        compose.onNodeWithText("Month").performClick()
        compose.waitFor(month)
        symptoms("energy")
        compose.waitFor(month + note)
        compose.onNodeWithText("Week").performClick()
        compose.waitFor(week)
        symptoms("gut", "gut", "gut", "gut")
        compose.waitForTruth { app.overview.shown.value?.days?.maxOf { it.gut.size } == 5 }
        compose.waitFor(week)
        symptoms("gut")
        compose.waitFor(week + note)
    }

    @Test
    fun `usual sleep needs seven nights, and a nap is none`() = runBlocking {
        fun night(day: Int) = night("night$day", "2026-12-${day}T00:00+01:00", "2026-12-${day}T07:00+01:00")
        app.health.keep((10..15).map(::night) + night("nap", "2026-12-16T15:00+01:00", "2026-12-16T15:20+01:00"))
        app.show(compose)
        openOverview("Week")
        compose.waitFor("average 7 h 00")
        assertEquals(null, app.overview.shown.value?.usualSleep)

        app.health.keep(listOf(night(17)))
        val seven = Duration.ofHours(7)
        compose.waitForTruth { app.overview.shown.value?.usualSleep == seven..seven }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    fun `a week in large text on a small phone`() = runBlocking {
        RuntimeEnvironment.setFontScale(2f)
        fillTheMonth()
        app.show(compose)
        openOverview("Week")
        compose.waitFor("14 – 20 Dec")
        trainingStandsOverItsNote()
        compose.draw("overview-week-large-text-light")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xxhdpi")
    fun `a week on a very narrow phone`() = runBlocking {
        fillTheMonth()
        app.show(compose)
        openOverview("Week")
        compose.waitFor("14 – 20 Dec")
        trainingStandsOverItsNote()
    }

    /** The note doesn't fit beside the title, so it goes below it. */
    private fun trainingStandsOverItsNote() {
        val title = compose.onNodeWithText("Training", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val note = compose.onNode(hasText("dot = after 20:00", substring = true), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue("$title, $note", title.bottom <= note.top)
    }

    @Test
    fun `sliding across a month picks a day of it`() = runBlocking {
        fillTheMonth()
        app.show(compose)
        openOverview("Month")
        compose.waitFor("22 Nov – 21 Dec")
        compose.draw("overview-month-light")

        val column = compose.onNode(hasContentDescription("Monday 23 Nov", substring = true))
        column.slide(columns = 10)
        compose.waitFor("Thursday 3 Dec")
        captureScreenRoboImage("build/outputs/roborazzi/overview-month-sliding-light.png")
        column.performTouchInput { up() }
        compose.waitFor("Through the day")
        compose.onNodeWithText("Thursday 3 Dec").assertExists()

        openOverview("Month")
        compose.waitFor("22 Nov – 21 Dec")
        compose.onNodeWithContentDescription("Earlier").performClick()
        compose.waitFor("23 Oct – 21 Nov")
    }

    @Test
    fun `sliding past today picks today`() = runBlocking {
        app.show(compose)
        openOverview("Week")
        compose.onNodeWithContentDescription("Later").performClick()
        compose.waitFor("21 – 27 Dec")
        val column = compose.onNode(hasContentDescription("Monday 21 Dec", substring = true))
        column.slide(columns = 4)
        compose.waitFor(title("Today"))
        column.performTouchInput { up() }
        compose.waitFor("Nothing logged.")
        compose.onNode(title("Today")).assertExists()
        Unit
    }

    @Test
    fun `a slide that is cut short, or whose month goes away, opens nothing`() = runBlocking {
        app.show(compose)
        openOverview("Month")
        compose.waitFor("22 Nov – 21 Dec")
        val column = compose.onNode(hasContentDescription("Monday 23 Nov", substring = true))
        column.slide(columns = 10)
        compose.waitFor("Thursday 3 Dec")
        column.performTouchInput { cancel() }
        compose.waitFor("22 Nov – 21 Dec")
        compose.onNodeWithText("Month").assertIsSelected()

        column.slide(columns = 10)
        compose.waitFor("Thursday 3 Dec")
        app.overview.earlier()
        compose.waitFor("23 Oct – 21 Nov")
        compose.onNode(hasContentDescription("Saturday 24 Oct", substring = true)).performTouchInput { up() }
        compose.waitForIdle()
        compose.onNodeWithText("23 Oct – 21 Nov").assertExists()
        compose.onNodeWithText("Month").assertIsSelected()
        Unit
    }

    @Test
    fun `back from an opened day still leads to its week after moving on`() = runBlocking {
        app.show(compose)
        openOverview("Week")
        compose.waitFor("14 – 20 Dec")
        compose.onNode(hasContentDescription("Monday 14 Dec", substring = true)).performClick()
        compose.waitFor("Monday 14 Dec")
        compose.onNodeWithContentDescription("Earlier").performClick()
        compose.waitFor("Sunday 13 Dec")
        Espresso.pressBack()
        compose.waitFor("14 – 20 Dec")

        compose.onNode(hasContentDescription("Monday 14 Dec", substring = true)).performClick()
        compose.waitFor("Monday 14 Dec")
        compose.onNodeWithContentDescription("Later").performClick()
        compose.waitFor("Tuesday 15 Dec")
        Espresso.pressBack()
        compose.waitFor("14 – 20 Dec")
    }

    @Test
    fun `a month in the dark`() = runBlocking {
        fillTheMonth()
        app.show(compose, dark = true)
        openOverview("Week")
        compose.waitFor("14 – 20 Dec")
        compose.draw("overview-week-dark")
        openOverview("Month")
        compose.waitFor("22 Nov – 21 Dec")
        compose.draw("overview-month-dark")
    }

    @Test
    fun `Overview jumps to a date`() = runBlocking {
        app.show(compose)
        openOverview("Week")
        compose.onNodeWithContentDescription("Jump to a date").performClick()
        compose.onNodeWithText("Go").assertIsNotEnabled()
        compose.onNode(hasText("Wednesday, December 2, 2026", substring = true)).performClick()
        captureScreenRoboImage("build/outputs/roborazzi/overview-jump-light.png")
        compose.onNodeWithText("Go").performClick()
        compose.waitFor("30 Nov – 6 Dec")
    }

    @Test
    fun `the date that is picked is the day that opens, west of UTC too`() = runBlocking {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
        try {
            app.show(compose)
            openOverview("Day")
            compose.onNodeWithContentDescription("Jump to a date").performClick()
            compose.onNode(hasText("Wednesday, December 2, 2026", substring = true)).performClick()
            compose.onNodeWithText("Go").performClick()
            compose.waitFor("Wednesday 2 Dec")
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    @Test
    fun `Overview lists a night and a workout among what was logged`() = runBlocking {
        aDayWithAWatch()
        app.show(compose)
        openOverview("Day")
        compose.waitFor("Slept 7 h 20")
        compose.onNodeWithText("23:30 – 07:05 · Garmin").assertExists()
        compose.onNodeWithText("65 min · Garmin").assertExists()
        compose.draw("overview-watch-light")

        compose.onNodeWithContentDescription("Earlier").performClick()
        compose.waitFor("23:30 – 06:30 · Phone")
        compose.onNodeWithText("Nothing logged.").assertExists()
        Unit
    }

    @Test
    fun `Overview with a night and a workout in the dark`() = runBlocking {
        aDayWithAWatch()
        app.show(compose, dark = true)
        openOverview("Day")
        compose.waitFor("Slept 7 h 20")
        compose.draw("overview-watch-dark")
    }

    private suspend fun aDayWithAWatch() {
        app.entries.save(EntryKind.Free("rice, chicken"), app.now.minusDays(1).withHour(13))
        app.health.keep(
            listOf(
                night("night", "2026-12-19T23:30+01:00", "2026-12-20T07:05+01:00", HealthData.Sleep(awakeMinutes = 15)),
                workout("lift", "2026-12-20T18:00+01:00", 65, "Strength training"),
                night("before", "2026-12-18T23:30+01:00", "2026-12-19T06:30+01:00", app = "com.example.phone")
            )
        )
    }

    @Test
    fun `Overview shows any glucose there is, also while the switch is off`() = runBlocking {
        fillTheMonth()
        app.show(compose)
        openOverview("Week")
        compose.waitFor("14 – 20 Dec")
        compose.onNodeWithText("Glucose").assertDoesNotExist()

        wearSensors()
        assertFalse(app.glucoseSwitch.isOn.value)
        compose.waitFor("Glucose")
        compose.waitFor(hasContentDescription("mean glucose", substring = true))
        compose.onNode(hasText("Tap a day to open it.", substring = true)).performScrollTo()
        compose.draw("overview-week-glucose-light")
        openOverview("Month")
        compose.waitFor("22 Nov – 21 Dec")
        compose.onNode(hasText("Tap or slide across the chart", substring = true)).performScrollTo()
        compose.draw("overview-month-glucose-light")
        openOverview("Day")
        compose.waitFor("mmol/L")
        compose.onNode(hasContentDescription("mean glucose", substring = true)).assertExists()
        compose.draw("overview-day-glucose-light")
    }

    @Test
    fun `a day with glucose in the dark`() = runBlocking {
        fillTheMonth()
        wearSensors()
        app.show(compose, dark = true)
        openOverview("Day")
        compose.waitFor("mmol/L")
        compose.draw("overview-day-glucose-dark")
    }

    @Test
    fun `the glucose switch says what to do in Juggluco`() = runBlocking {
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitFor("Glucose sensor")
        compose.onNodeWithText("Glucose sensor").performClick()
        compose.waitFor(hasText("In Juggluco, tick app.ripple", substring = true))
        compose.draw("settings-glucose-light")
    }

    /**
     * Four days and a bit, with a hump after each meal, and one low reading in the silence from four to seven in the
     * morning. Yesterday a second sensor took over, and both were worn from eleven to four.
     */
    private suspend fun wearSensors() {
        val midnight = app.now.minusDays(4).withHour(0).withMinute(0)
        val change = midnight.plusDays(3)
        val readings = (0 until 5 * 24 * 12).map { midnight.plusMinutes(it * 5L) }
            .filter { it.hour !in 4..6 && it < app.now }
            .map {
                val sinceMeal = listOf(8, 13, 20).map { meal ->
                    it.hour + it.minute / 60.0 - meal
                }.filter { h -> h > 0 }
                val hump = sinceMeal.minOrNull()?.let { h -> 60 * h * exp(1 - h) } ?: 0.0
                GlucoseReading(it, (90 + hump + it.dayOfMonth % 3 * 5).toInt(), "MADE-UP-1")
            }
        app.glucose.keep(readings.filter { it.at < change.withHour(16) })
        app.glucose.keep(
            readings.filter { it.at >= change.withHour(11) }.map { it.copy(mgdl = it.mgdl - 15, sensor = "MADE-UP-2") }
        )
        app.glucose.keep(listOf(GlucoseReading(change.withHour(5).withMinute(30), mgdl = 48, "MADE-UP-1")))
    }

    @Test
    fun `Settings says where the import from Garmin stands`() = runBlocking {
        app.healthSource.isThere = false
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitFor("Not available")
        compose.onNodeWithText("Health Connect is missing, switched off or too old on this phone.").assertExists()

        app.healthSource.isThere = true
        app.settings.garminAsked()
        compose.waitFor("Connect")
        compose.onNode(
            hasText("Needs sleep, exercise, past data and background access.", substring = true)
        ).assertExists()
        compose.waitForTruth { ShadowToast.getTextOfLatestToast().orEmpty().startsWith("Ripple still can’t read") }
        compose.draw("settings-garmin-needs-light")

        app.healthSource.allowed = "Sleep"
        app.settings.garminAsked()
        val notRead = "Sleep and workouts, through Health Connect. Not read yet. The first time can take a minute."
        compose.waitFor(notRead)
        app.healthSource.trouble = IOException("Busy")
        assertFalse(HealthImport(app.healthSource, app.health, app.clock).sync())
        app.settings.lookForGarmin()
        compose.waitForIdle()
        compose.onNodeWithText(notRead).assertExists()

        app.health.synced(HealthSync("Sleep", "token", app.clock.now.minusSeconds(3600)))
        compose.waitFor("Sleep and workouts, through Health Connect. Last read: 14:42.")
        compose.draw("settings-garmin-light")
        app.health.synced(HealthSync("Sleep", "token", app.clock.now.minusSeconds(86_400)))
        compose.waitFor(hasText("Yesterday", substring = true))
    }

    @Test
    fun `Settings in the dark`() = runBlocking {
        app.healthSource.allowed = "Sleep"
        app.health.synced(HealthSync("Sleep", "token", app.clock.now.minusSeconds(3600)))
        app.show(compose, dark = true)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitFor("Connected")
        compose.draw("settings-garmin-dark")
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

    @Test
    fun `the key and the cost are in Settings`() = runBlocking {
        app.calls.log(CallPurpose.Reading, "model", TokenUse(1, 1, 1, 1), costMicroDollars = 1_234_567)
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitFor("$1.23")
        compose.onNodeWithText("Not set").assertExists().performClick()
        compose.onNode(hasSetTextAction()).performTextInput("made-up-key")
        captureScreenRoboImage("build/outputs/roborazzi/key-light.png")
        compose.onNodeWithText("Save").performClick()

        compose.waitFor("Set")
        assertEquals("made-up-key" to KeyState.Working, app.keys.current() to app.keys.state.value)
        compose.draw("settings-light")
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNode(hasText("Today") and isSelectable()).assertIsSelected()
        compose.onNode(hasText("Overview") and isSelectable()).assertIsNotSelected()
        Unit
    }

    @Test
    fun `restoring says what it would bring, and asks first`() = runBlocking {
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitFor("One zip with every entry and photo. Not exported yet.")

        app.settings.lookInto { "no zip".byteInputStream() }
        compose.waitForTruth {
            ShadowToast.getTextOfLatestToast() ==
                "That could not be used. Is it a whole Ripple export, and is there room for it?"
        }

        val zip = app.someExport()
        app.settings.lookInto { zip.inputStream() }
        compose.waitFor(hasText("The export holds 1 entry, logged on Monday 21 Dec.", substring = true))
        captureScreenRoboImage("build/outputs/roborazzi/restore-light.png")
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForTruth { app.settings.moving == null }
        assertEquals(0, app.restarts)

        app.settings.lookInto { zip.inputStream() }
        compose.waitFor("Replace")
        compose.onNodeWithText("Replace").performClick()
        compose.waitForTruth { app.restarts == 1 }
    }

    @Test
    fun `a restore puts back only the zip it showed, whatever another Settings looked into since`() = runBlocking {
        val shown = app.someExport("flat white")
        val other = app.someExport("tea")
        val first = app.settings
        val second = app.anotherSettings()
        first.lookInto { shown.inputStream() }
        compose.waitForTruth { first.found != null }
        second.lookInto { other.inputStream() }
        compose.waitForTruth { second.found != null }
        assertEquals("they look the same", first.found, second.found)

        first.restore()
        compose.waitForTruth { first.moving == null && first.message == R.string.not_restored }
        assertEquals(0, app.restarts)

        first.lookInto { shown.inputStream() }
        compose.waitForTruth { first.found != null }
        second.dontRestore()
        compose.waitForTruth { second.moving == null }
        first.restore()
        compose.waitForTruth { app.restarts == 1 }
        assertTrue(
            "the other's Cancel left it alone",
            File(RuntimeEnvironment.getApplication().filesDir, "restore").exists()
        )
    }

    @Test
    fun `the record of old Ripple is brought over once the user says so`() = runBlocking {
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitFor("Import from old Ripple")
        app.settings.lookIntoOld { "no zip".byteInputStream() }
        compose.waitForTruth {
            ShadowToast.getTextOfLatestToast() ==
                "That could not be used. Is it a whole export from old Ripple, and is there room for it?"
        }

        val zip = app.oldExport()
        app.settings.lookIntoOld { zip.inputStream() }
        compose.waitFor(hasText("Meals and notes: 6", substring = true))
        compose.onNode(hasText("from the last two months: 4.", substring = true)).assertExists()
        captureScreenRoboImage("build/outputs/roborazzi/old-import-light.png")
        val unpacked = File(RuntimeEnvironment.getApplication().filesDir, "old-ripple")
        assertTrue(unpacked.exists())
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForTruth { app.settings.moving == null && !unpacked.exists() }
        assertFalse(app.isReaderWoken)

        app.settings.lookIntoOld { zip.inputStream() }
        compose.waitFor("Bring over")
        compose.onNodeWithText("Bring over").performClick()
        // As when it is tapped twice.
        app.settings.bringOldOver()
        compose.waitForTruth { ShadowToast.getTextOfLatestToast() == "Everything has come over" }
        compose.waitForTruth { app.isReaderWoken }
        assertEquals(1, app.logged(RippleDay(LocalDate.parse("2026-12-10"))).size)

        app.settings.lookIntoOld { zip.inputStream() }
        compose.waitFor(hasText("Meals and notes: 6", substring = true))
        assertEquals("the second tap did nothing", "Everything has come over", ShadowToast.getTextOfLatestToast())
        compose.onNode(hasText("To be read again", substring = true)).assertDoesNotExist()
        Unit
    }

    @Test
    fun `an import from old Ripple that breaks off is said, and what came over is read`() = runBlocking {
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        val zip = app.oldExport()
        app.settings.lookIntoOld { zip.inputStream() }
        compose.waitFor("Bring over")
        app.refuseWrites()
        compose.onNodeWithText("Bring over").performClick()
        compose.waitForTruth {
            ShadowToast.getTextOfLatestToast() ==
                "Not everything came over. Is there room on the phone? Choose the export again to go on: nothing will double."
        }
        compose.waitForTruth { app.isReaderWoken }
    }

    @Test
    fun `an import from old Ripple goes on when the screen is gone`() = runBlocking {
        val zip = app.oldExport()
        app.settings.lookIntoOld { zip.inputStream() }
        compose.waitForTruth { app.settings.oldRecord != null }
        app.settings.bringOldOver()
        app.settings.viewModelScope.cancel()
        compose.waitForTruth { app.isReaderWoken }
        assertEquals(1, app.logged(RippleDay(LocalDate.parse("2026-12-10"))).size)
    }

    @Test
    fun `an import from old Ripple is left in peace when another is looked into and cancelled`() = runBlocking {
        lookAgainDuringAnImport().leaveOld()
        everythingOnce()
    }

    @Test
    fun `an import from old Ripple that is asked for during another adds nothing double`() = runBlocking {
        lookAgainDuringAnImport().bringOldOver()
        everythingOnce()
    }

    /** Closes Settings during an import, opens it again and picks the zip once more. Gives the second Settings. */
    private suspend fun lookAgainDuringAnImport(): SettingsViewModel {
        val zip = app.oldExport()
        val first = app.settings
        first.lookIntoOld { zip.inputStream() }
        compose.waitForTruth { first.oldRecord != null }
        val second = app.anotherSettings()
        app.holdUpWrites {
            first.bringOldOver()
            first.viewModelScope.cancel()
            val opened = CompletableDeferred<Unit>()
            second.lookIntoOld { zip.inputStream().also { opened.complete(Unit) } }
            assertNull("it waits its turn", withTimeoutOrNull(500) { opened.await() })
        }
        compose.waitForTruth { second.oldRecord != null }
        assertEquals("the first is done", 0, second.oldRecord?.toRead)
        return second
    }

    private suspend fun everythingOnce() {
        val unpacked = File(RuntimeEnvironment.getApplication().filesDir, "old-ripple")
        compose.waitForTruth { !unpacked.exists() }
        val days = listOf("2026-08-10", "2026-12-10", "2026-12-11")
        val all = days.flatMap { app.logged(RippleDay(LocalDate.parse(it))) }.map { it.kind as EntryKind.Free }
        assertEquals(
            listOf(
                "",
                "Climbing, 90 min",
                "Slept badly",
                "Yoghurt",
                "new shoes",
                "rice bowl for lunch\nno onion\nhalf of it"
            ),
            all.map { it.text }.sorted()
        )
        val photos = all.flatMap { it.photos }
        assertEquals(2, photos.size)
        assertTrue(photos.all { app.photos.file(it).exists() })
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    fun `what an import from old Ripple brings can be read to the end in a large font on a small phone`() {
        RuntimeEnvironment.setFontScale(2f)
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        val zip = app.oldExport()
        app.settings.lookIntoOld { zip.inputStream() }
        compose.waitFor("Bring over")
        captureScreenRoboImage("build/outputs/roborazzi/old-import-large-font.png")

        val text = compose.onNode(hasText("Each costs about as much as logging it now.", substring = true))
        text.performTouchInput { repeat(3) { swipeUp() } }
        compose.waitForIdle()
        val scrolled = text.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue("it did not fit", scrolled.maxValue() > 0)
        assertEquals(scrolled.maxValue(), scrolled.value())
        captureScreenRoboImage("build/outputs/roborazzi/old-import-large-font-end.png")
    }

    @Test
    fun `an export asked for while a zip is looked into still gets its turn`() = runBlocking {
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        val zip = app.someExport()
        var opened = false
        app.settings.lookInto { zip.inputStream() }
        app.settings.export(open = { null.also { opened = true } }, onFailed = {})
        compose.waitForTruth { opened && app.settings.moving == null }
        compose.waitFor("Replace")
    }

    @Test
    fun `an export that fails is said and cleared away`() = runBlocking {
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        var cleared = false
        app.settings.export(open = { null }, onFailed = { cleared = true })
        compose.waitForTruth { app.settings.moving == null && ShadowToast.shownToastCount() == 1 }
        assertFalse("never opened, so perhaps an older export", cleared)
        app.settings.export(open = { FullPhone }, onFailed = { cleared = true })
        compose.waitForTruth {
            ShadowToast.getTextOfLatestToast() == "That could not be exported. Is there room for it?"
        }
        compose.waitForTruth { cleared }
        compose.waitFor("One zip with every entry and photo. Not exported yet.")
    }

    /** The large title between the arrows, not the tab. */
    private fun title(text: String) = hasText(text) and !hasClickAction()

    /** Puts a finger down and slides it to the right, without lifting it. */
    private fun SemanticsNodeInteraction.slide(columns: Int) = performTouchInput {
        down(center)
        // The first half is past the slop, whatever that is.
        repeat(2) { moveBy(Offset(width * columns / 2f, 0f)) }
    }

    private fun openOverview(zoom: String) {
        compose.onNode(hasText("Overview") and isSelectable()).performClick()
        compose.waitFor(zoom)
        compose.onNodeWithText(zoom).performClick()
        compose.waitForIdle()
    }

    /** Thirty days up to today, all made up by counting. */
    private suspend fun fillTheMonth() {
        val watch = mutableListOf<HealthEvent>()
        for (ago in 0..29) {
            val day = app.now.minusDays(ago.toLong()).withHour(0).withMinute(0)
            if (ago % 11 != 4) {
                val asleep = day.minusMinutes(30L + ago * 37 % 90)
                watch +=
                    HealthEvent("night$ago", GARMIN, asleep, day.plusMinutes(360L + ago * 53 % 100), HealthData.Sleep())
            }
            if (ago % 3 == 1) {
                val start = day.plusHours(if (ago % 2 == 0) 20 else 17)
                watch +=
                    HealthEvent(
                        "lift$ago",
                        GARMIN,
                        start,
                        start.plusMinutes(30L + ago * 7 % 50),
                        HealthData.Workout("Lift")
                    )
            }
            // No logging on these, as on a trip.
            if (ago in 12..14 || ago == 0) continue
            for (hour in listOf(8, 13, 19 + ago % 3)) {
                app.entries.save(
                    EntryKind.Free("soup"),
                    day.plusHours(hour.toLong()).plusMinutes(ago * 11L % 60),
                    timeTapped = true
                )
                app.claude.answers(SOUP_REPLY)
            }
            if (ago % 4 == 1) {
                app.entries.save(EntryKind.Free("bloated"), day.plusHours(15), timeTapped = true)
                val severity = listOf("mild", "moderate", "severe")[ago % 3]
                app.claude.answers(
                    """{"title":"Bloating","occurredAt":null,"meal":null,"symptoms":[
                        {"name":"Bloating","axis":"gut","severity":"$severity","startedAt":null},
                        {"name":"Tired","axis":"energy","severity":"mild","startedAt":null}]}"""
                )
            }
            // One day has more than fit in a row, or in a lane of the usual height.
            val movements = if (ago == 2) 8 else 1 + ago % 2
            repeat(movements) {
                val form = BristolForm(if (ago % 5 == 1) 6 else 4)
                val hour = 9L + it * (if (movements > 2) 1 else 8)
                app.entries.save(EntryKind.BowelMovement(form, urgent = false), day.plusHours(hour))
            }
        }
        app.health.keep(watch)
        app.reader.catchUp()
    }

    /** Made up. */
    private suspend fun fillTheDay() {
        val morning = app.now.withHour(8).withMinute(10)
        app.entries.save(EntryKind.Free("flat white and a pastry"), morning)
        app.claude.answers(ClaudeReply.Unusable)
        app.reader.catchUp()
        app.entries.save(EntryKind.BowelMovement(BristolForm(4), urgent = true), morning.withHour(10))
        app.entries.save(EntryKind.Free("lentil soup and sourdough at the café, no garlic"), app.now.withHour(13))
        app.claude.answers(SOUP_REPLY)
        app.reader.catchUp()
        app.entries.save(EntryKind.Free("Bloated since lunch"), app.now.withHour(15).withMinute(20))
        app.claude.answers(
            """{"title":"Bloating","occurredAt":null,"meal":null,"symptoms":[
                {"name":"Bloating","axis":"gut","severity":"mild","startedAt":"2026-12-21T13:30"}]}"""
        )
        app.reader.catchUp()
        app.entries.save(EntryKind.Free("onions back tomorrow"), app.now)
        app.unread.value = Unread.Offline
        app.entries.save(EntryKind.DayTap(Axis.Overall, Level.Meh), app.now)
    }

    private companion object {
        val isChosen = isSelected()

        /** The chip, not the row of the same name, which also holds a time. */
        val isChip = hasClickAction() and !hasText("15:42")
    }
}
