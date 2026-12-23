package app.ripple.ui.settings

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.viewModelScope
import app.ripple.R
import app.ripple.backup.FakeFolder
import app.ripple.claude.KeyState
import app.ripple.core.EntryKind
import app.ripple.core.RippleDay
import app.ripple.data.CallPurpose
import app.ripple.data.HealthSync
import app.ripple.data.TokenUse
import app.ripple.imports.HealthImport
import app.ripple.ui.TestApp
import app.ripple.ui.draw
import app.ripple.ui.waitFor
import app.ripple.ui.waitForTruth
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate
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

/** Goes through Settings with a made-up record, and draws it to app/build/outputs/roborazzi. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private val app = TestApp()

    @Test
    fun `the glucose switch says what to do in Juggluco`() = runBlocking {
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitFor("Glucose sensor")
        compose.onNodeWithText("Glucose sensor").performClick()
        compose.waitFor(hasText("In Juggluco, tick app.ripple", substring = true))
        compose.draw("settings-glucose-light")
    }

    @Test
    fun `glucose is shared with the coach until it is switched off`() = runBlocking {
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitFor("Share glucose with the coach")
        assertTrue(app.sharing.isOn.value)
        compose.onNodeWithText("Share glucose with the coach").performClick()
        compose.waitForIdle()
        assertFalse(app.sharing.isOn.value)
        compose.draw("settings-coach-light")
    }

    @Test
    fun `the coach looks by itself until the user switches it off`() = runBlocking {
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitFor("Weekly note")
        assertTrue(app.roundsState.isOn.value)
        compose.onNodeWithText("Weekly note").performClick()
        compose.waitForIdle()
        assertFalse(app.roundsState.isOn.value)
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
    fun `the key and the cost are in Settings`() = runBlocking {
        app.calls.log(CallPurpose.Reading, "model", TokenUse(1, 1, 1, 1), costMicroDollars = 1_234_567)
        app.calls.log(CallPurpose.Tagging, "model", TokenUse(1, 1, 1, 1), costMicroDollars = 10_000)
        app.calls.log(CallPurpose.Conversation, "model", TokenUse(1, 1, 1, 1), costMicroDollars = 400_000)
        app.calls.log(CallPurpose.DailyLook, "model", TokenUse(1, 1, 1, 1), costMicroDollars = 100_000)
        app.calls.log(CallPurpose.WeeklyReview, "model", TokenUse(1, 1, 1, 1), costMicroDollars = 500_000)
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitFor("$2.24")
        compose.onNodeWithText("Reading entries: $1.24\nTalking with the coach: $0.40\nThe coach by itself: $0.60")
            .assertExists()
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
    fun `the weekly backup says where it goes, and can be turned off`() = runBlocking {
        val folder = FakeFolder.setUp()
        app.show(compose)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitFor("Puts a copy of everything into a folder you choose, by itself.")
        compose.draw("settings-backup-off-light")
        compose.onNodeWithText("Weekly backup").performClick()
        compose.waitFor("Choose a folder")
        captureScreenRoboImage("build/outputs/roborazzi/backup-sheet-light.png")

        app.settings.backUpTo(folder.tree)
        compose.waitFor(hasText("Into “Ripple”. No backup there yet."))
        app.weekly.keepUp()
        compose.waitFor(hasText("Into “Ripple”. Last backup: Monday 21 Dec."))
        compose.waitFor("Choose a folder again")
        captureScreenRoboImage("build/outputs/roborazzi/backup-sheet-on-light.png")
        compose.onNodeWithText("Turn off").performClick()
        compose.waitForTruth { app.weekly.folder.value == null }
        compose.waitFor("Puts a copy of everything into a folder you choose, by itself.")
        assertEquals(1, folder.names().size)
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
}
