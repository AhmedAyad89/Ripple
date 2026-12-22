package app.ripple.ui.overview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import app.ripple.claude.ClaudeReply
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.DayLevel
import app.ripple.core.EntryKind
import app.ripple.core.GlucoseReading
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.Level
import app.ripple.core.RippleDay
import app.ripple.core.tappedLevels
import app.ripple.data.Message
import app.ripple.imports.night
import app.ripple.imports.workout
import app.ripple.ui.LevelColors
import app.ripple.ui.SOUP_REPLY
import app.ripple.ui.TestApp
import app.ripple.ui.draw
import app.ripple.ui.fillHalfAYear
import app.ripple.ui.fillTheDay
import app.ripple.ui.fillTheMonth
import app.ripple.ui.openOverview
import app.ripple.ui.waitFor
import app.ripple.ui.waitForTruth
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.util.TimeZone
import kotlin.math.exp
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** Looks back in Overview, on made-up days, and draws it to app/build/outputs/roborazzi. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class OverviewScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private val app = TestApp()

    @Test
    fun `Overview says so when a retry can't be saved`() = runBlocking {
        app.entries.save(EntryKind.Free("soup"), app.now.minusDays(1))
        app.claude.answers(ClaudeReply.Unusable)
        app.reader.catchUp()
        app.show(compose)
        compose.openOverview("Day")
        compose.waitFor("Try again")
        app.refuseWrites()
        compose.onNodeWithText("Try again").performClick()
        compose.waitForTruth { ShadowToast.getTextOfLatestToast() == "That could not be saved. Is the phone full?" }
    }

    @Test
    fun `a day in Overview has a chart and its entries, and goes no further than today`() = runBlocking {
        app.fillTheDay()
        app.entries.save(EntryKind.Free("rice, chicken"), app.now.minusDays(1))
        app.health.keep(
            listOf(
                night("night", "2026-12-20T23:30+01:00", "2026-12-21T07:05+01:00", HealthData.Sleep(awakeMinutes = 15)),
                workout("run", "2026-12-21T11:00+01:00", 40, "Running")
            )
        )
        app.show(compose)
        compose.openOverview("Day")
        compose.onNode(hasText("Overview") and isHeading()).assertExists()
        compose.waitFor("rice, chicken")
        compose.onNodeWithText("Yesterday").assertExists()

        compose.onNodeWithContentDescription("Later").assertIsEnabled().performClick()
        compose.waitFor(hasContentDescription("overall meh"))
        compose.onNodeWithContentDescription("Later").assertIsNotEnabled()
        compose.draw("overview-day-light")

        repeat(2) { compose.onNodeWithContentDescription("Earlier").performClick() }
        compose.waitFor("Saturday 19 Dec")
        compose.waitFor("Nothing logged.")
        compose.onNodeWithContentDescription("overall unknown").assertExists()
        compose.draw("overview-empty-light")
    }

    @Test
    fun `Overview opens on last week, and a tap opens a day of it`() = runBlocking {
        app.fillTheMonth()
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
        app.entries.save(EntryKind.DayTap(Axis.Energy, Level.Fine), at("15T21:00"))
        app.entries.save(EntryKind.Free("rice, not read yet"), at("16T13:00"))
        app.health.keep(
            listOf(
                night("night", "2026-12-14T23:00+01:00", "2026-12-15T06:30+01:00"),
                workout("run", "2026-12-15T18:00+01:00", 40, "Running")
            )
        )
        app.show(compose)
        compose.openOverview("Week")
        compose.waitFor(
            hasContentDescription(
                "Tuesday 15 Dec, gut perhaps meh, energy fine, 4 entries, Slept 7 h 30, 1 meal, 2 symptoms, " +
                    "1 bowel movement, 1 workout"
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
    fun `a day has a level for each axis, which follows what is logged`() = runBlocking {
        app.entries.save(EntryKind.BowelMovement(BristolForm(4), urgent = false), app.now)
        app.show(compose)
        compose.openOverview("Day")
        compose.onNodeWithContentDescription("Later").performClick()
        compose.waitFor(hasContentDescription("gut perhaps fine"))
        for (axis in listOf("overall", "sleep", "energy")) {
            compose.onNodeWithContentDescription("$axis unknown").assertExists()
        }
        // What is seen is not read out as well.
        compose.onNodeWithText("Unknown").assertDoesNotExist()

        app.entries.save(EntryKind.DayTap(Axis.Gut, Level.Bad), app.now)
        compose.waitFor(hasContentDescription("gut bad"))
    }

    @Test
    fun `an earlier day is tapped as today is, and tapping again brings the guess back`() = runBlocking {
        val yesterday = RippleDay.of(app.now) - 1
        app.entries.save(EntryKind.BowelMovement(BristolForm(6), urgent = false), app.now.minusDays(1))
        app.show(compose)
        compose.openOverview("Day")
        compose.waitFor("How was this day?")
        compose.waitFor(hasContentDescription("gut perhaps meh"))
        val bad = hasText("Bad") and isSelectable()
        // Overall, gut, sleep, energy. A guess is not a choice of the user's.
        compose.onNode(isSelected() and hasText("Meh")).assertDoesNotExist()
        compose.onAllNodes(bad)[1].performScrollTo().performClick()
        compose.waitFor(hasContentDescription("gut bad"))
        compose.onAllNodes(bad)[1].assertIsSelected()
        assertEquals(mapOf(Axis.Gut to Level.Bad), app.logged(yesterday).tappedLevels())
        assertEquals(emptyList<Any>(), app.logged())
        // It has its own place, so the list doesn't have it too.
        compose.onNodeWithText("Gut: bad").assertDoesNotExist()
        compose.draw("overview-day-taps-light")

        compose.onAllNodes(bad)[1].performClick()
        compose.waitFor(hasContentDescription("gut perhaps meh"))
        assertEquals(emptyMap<Axis, Level>(), app.logged(yesterday).tappedLevels())
    }

    @Test
    fun `a tap shows before the days are built`() = runBlocking {
        app.show(compose, buildsDays = false)
        compose.openOverview("Day")
        compose.waitFor("How was this day?")
        compose.onAllNodes(hasText("Bad") and isSelectable())[0].performClick()
        compose.waitFor(hasContentDescription("overall bad"))
        compose.onAllNodes(hasText("Bad") and isSelectable())[0].assertIsSelected()
        assertEquals(emptyMap<Axis, DayLevel>(), app.overview.shown.value?.days?.single()?.levels)
    }

    @Test
    fun `a day that is only tapped is a logged one`() = runBlocking {
        app.show(compose)
        compose.openOverview("Day")
        compose.waitFor("How was this day?")
        compose.onNodeWithText("Nothing logged.").assertExists()
        compose.onAllNodes(hasText("Bad") and isSelectable())[0].performClick()
        compose.waitFor(hasContentDescription("overall bad"))
        compose.onNodeWithText("Nothing logged.").assertDoesNotExist()
    }

    @Test
    fun `a tap goes to the day on the screen, also when that has ended meanwhile`() = runBlocking {
        app.clock.now = Instant.parse("2026-12-22T00:30:00Z")
        val shown = RippleDay.of(app.now)
        app.show(compose)
        compose.openOverview("Day")
        compose.onNodeWithContentDescription("Later").performClick()
        compose.waitFor("How was today?")
        app.clock.now += Duration.ofMinutes(40)
        compose.onAllNodes(hasText("Bad") and isSelectable())[0].performClick()
        compose.waitFor(hasContentDescription("overall bad"))
        assertEquals(mapOf(Axis.Overall to Level.Bad), app.logged(shown).tappedLevels())
        assertEquals(emptyList<Any>(), app.logged(shown + 1))
    }

    @Test
    fun `a day known only from a note after midnight has its level, and nothing logged`() = runBlocking {
        aNoteOnSleep(app.now.withHour(1).withMinute(0))
        app.show(compose)
        compose.openOverview("Day")
        compose.onNodeWithContentDescription("Later").performClick()
        compose.waitFor(hasContentDescription("sleep perhaps meh"))
        compose.onNodeWithText("Nothing logged.").assertExists()
        Unit
    }

    @Test
    fun `a day to come says nothing of a level it already has`() = runBlocking {
        app.clock.now = Instant.parse("2026-12-22T00:30:00Z")
        aNoteOnSleep(app.now)
        app.show(compose)
        compose.openOverview("Week")
        compose.onNodeWithContentDescription("Later").performClick()
        compose.waitForTruth { app.overview.shown.value?.days?.any { it.levels.isNotEmpty() } == true }
        compose.onNodeWithContentDescription("Monday 21 Dec, 1 entry, 1 symptom").assertExists()
        compose.onNodeWithContentDescription("Tuesday 22 Dec").assertExists()
        Unit
    }

    private suspend fun aNoteOnSleep(at: OffsetDateTime) {
        app.entries.save(EntryKind.Free("can't sleep"), at, timeTapped = true)
        app.claude.answers(
            """{"title":"Awake","occurredAt":null,"meal":null,"symptoms":[
                {"name":"Awake","axis":"sleep","severity":"mild","startedAt":null}]}"""
        )
        app.reader.catchUp()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xxhdpi")
    fun `the marks of a month don't touch on a very narrow phone`() = runBlocking {
        for (ago in 1L..5L) app.entries.save(EntryKind.DayTap(Axis.Overall, Level.Bad), app.now.minusDays(ago))
        app.show(compose)
        compose.openOverview("Month")
        compose.waitFor("22 Nov – 21 Dec")
        compose.waitFor(hasContentDescription("Sunday 20 Dec, overall bad", substring = true))
        fun bounds(matcher: SemanticsMatcher) =
            compose.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val lanes = bounds(hasText("Overall")).top.toInt()..bounds(hasText("Energy")).bottom.toInt()
        val left = bounds(hasContentDescription("Sunday 22 Nov", substring = true)).left
        val right = bounds(hasContentDescription("Monday 21 Dec", substring = true)).right
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        for (day in 1..29) {
            val edge = (left + (right - left) * day / 30).toInt()
            assertEquals("before day $day", 1, lanes.map { pixels[edge, it] }.distinct().size)
        }
    }

    @Test
    fun `only when symptoms are left out does Overview say which are drawn`() = runBlocking {
        val week = "Tap a day to open it. Swipe for other weeks."
        val month = "Tap a day to mark it, again to open it."
        val note = " Where a day’s symptoms don’t fit, the strongest are drawn."

        suspend fun symptoms(vararg axes: String) {
            app.entries.save(EntryKind.Free("not well"), app.now.minusDays(1), timeTapped = true)
            val all = axes.joinToString { """{"name":"Made up","axis":"$it","severity":"mild","startedAt":null}""" }
            app.claude.answers("""{"title":"Not well","occurredAt":null,"meal":null,"symptoms":[$all]}""")
            app.reader.catchUp()
        }
        symptoms("gut", "energy")
        app.show(compose)
        compose.openOverview("Week")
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
        compose.openOverview("Week")
        compose.waitFor("average 7 h 00")
        assertEquals(emptyMap<RippleDay, Duration>(), app.overview.shown.value?.usualSleep)

        app.health.keep(listOf(night(17)))
        // From the day after the seventh night on.
        val sunday = RippleDay.of(app.now) - 1
        val usual = listOf(sunday - 2, sunday - 1, sunday).associateWith { Duration.ofHours(7) }
        compose.waitForTruth { app.overview.shown.value?.usualSleep == usual }
    }

    @Test
    fun `the usual band reaches from a night that is just too short to one as much longer`() = runBlocking {
        fun night(day: Int, minutes: Long): HealthEvent {
            val end = OffsetDateTime.parse("2026-12-%02dT07:30+01:00".format(day))
            return night("night$day", end.minusMinutes(minutes).toString(), end.toString())
        }
        // Eight hours are usual. Saturday the 19th has no night, so nothing hides the band there.
        app.health.keep((1..14).map { night(it, 480) } + night(15, 435) + night(16, 525) + night(17, 480))
        app.show(compose)
        compose.openOverview("Week")
        compose.waitForTruth { app.overview.shown.value?.usualSleep?.size == 7 }
        compose.waitFor(hasContentDescription("Saturday 19 Dec", substring = true))
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        fun column(day: String): Pair<Int, IntRange> {
            val node = compose.onNode(hasContentDescription(day, substring = true), useUnmergedTree = true)
            val bounds = node.fetchSemanticsNode().boundsInRoot
            return bounds.center.x.toInt() to bounds.top.toInt()..<bounds.bottom.toInt()
        }
        val blue = Color(0xFF56708F)
        fun topOfBar(day: String) = column(day).let { (x, ys) -> ys.first { pixels[x, it] == blue } }
        val top = topOfBar("Wednesday 16 Dec")
        val bottom = topOfBar("Tuesday 15 Dec")
        val (x) = column("Saturday 19 Dec")
        val band = pixels[x, (top + bottom) / 2]
        assertEquals(listOf(band), (top + 1..<bottom - 1).map { pixels[x, it] }.distinct())
        assertNotEquals(band, pixels[x, top - 2])
        assertNotEquals(band, pixels[x, bottom + 2])
    }

    @Test
    @Config(qualifiers = "w320dp-h740dp-xxhdpi")
    fun `a day's levels in large text on a small phone`() = runBlocking {
        RuntimeEnvironment.setFontScale(2f)
        app.fillTheMonth()
        app.show(compose)
        compose.openOverview("Day")
        compose.waitFor(hasContentDescription("gut perhaps bad"))
        compose.draw("overview-day-large-text-light")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    fun `a week in large text on a small phone`() = runBlocking {
        RuntimeEnvironment.setFontScale(2f)
        app.fillTheMonth()
        app.show(compose)
        compose.openOverview("Week")
        compose.waitFor("14 – 20 Dec")
        trainingStandsOverItsNote()
        compose.draw("overview-week-large-text-light")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xxhdpi")
    fun `a week on a very narrow phone`() = runBlocking {
        app.fillTheMonth()
        app.show(compose)
        compose.openOverview("Week")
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
    fun `trials are drawn over the days they ran`() = runBlocking {
        app.fillHalfAYear()
        val today = RippleDay.of(app.now)
        val note = app.notes.start("Onions", "Fine so far.", Message.By.Coach)!!
        app.trials.start("Onions back", today - 12, until = null, note)
        app.trials.start("No coffee after noon", today - 3, until = null, note)
        app.trials.start("Dairy off", today - 50, until = null, note)
        app.trials.change(app.trials.all.first().last().copy(last = today - 20))
        app.trials.start("Bed by eleven", today + 1, until = null, note)
        app.show(compose)
        compose.openOverview("Week")
        compose.waitFor(hasContentDescription("trial Onions back, trial No coffee after noon", substring = true))
        compose.draw("overview-week-trials-light")
        compose.openOverview("Month")
        compose.waitFor(hasContentDescription("trial Dairy off", substring = true))
        compose.draw("overview-month-trials-light")
        compose.openOverview("6 months")
        compose.waitFor(hasContentDescription("Week of", substring = true))
        assertTrue(compose.onAllNodes(hasContentDescription("Bed by", true)).fetchSemanticsNodes().isEmpty())
        compose.draw("overview-half-year-trials-light")
        compose.openOverview("Day")
        compose.waitFor(hasText("Onions back · Day", substring = true))
    }

    @Test
    fun `in a month a tap marks a day, and a second one or Open opens it`() = runBlocking {
        app.fillTheMonth()
        app.show(compose)
        compose.openOverview("Month")
        compose.waitFor("22 Nov – 21 Dec")
        compose.draw("overview-month-light")

        fun column(day: String) = compose.onNode(hasContentDescription(day, substring = true))
        column("Monday 23 Nov").performClick()
        compose.waitFor("Monday 23 Nov")
        // Another tap marks another day.
        column("Thursday 3 Dec").performClick()
        compose.waitFor(title("Thursday 3 Dec"))
        column("Thursday 3 Dec").assertIsSelected()
        column("Monday 23 Nov").assertIsNotSelected()
        compose.onNodeWithText("Month").assertIsSelected()
        compose.draw("overview-month-marked-light")
        column("Thursday 3 Dec").performClick()
        compose.waitFor("Through the day")
        compose.onNode(title("Thursday 3 Dec")).assertExists()
        Espresso.pressBack()
        compose.waitFor(title("22 Nov – 21 Dec"))

        column("Friday 4 Dec").performClick()
        compose.onNodeWithText("Open").performClick()
        compose.waitFor("Through the day")
        compose.onNode(title("Friday 4 Dec")).assertExists()

        // Without a tap to open it, the zoom above leads to it too.
        compose.openOverview("Month")
        compose.waitFor(title("22 Nov – 21 Dec"))
        column("Monday 23 Nov").performClick()
        compose.openOverview("Week")
        compose.waitFor(title("23 – 29 Nov"))
        compose.openOverview("Month")
        compose.waitFor(title("22 Nov – 21 Dec"))
        compose.onNodeWithContentDescription("Earlier").performClick()
        compose.waitFor("23 Oct – 21 Nov")
    }

    @Test
    fun `six months open a week, and back leads through it`() = runBlocking {
        app.fillHalfAYear()
        app.show(compose)
        compose.openOverview("6 months")
        compose.waitFor("29 Jun – 27 Dec")
        compose.waitFor(
            hasContentDescription(
                "Week of 14 – 20 Dec, overall 1 fine, 3 meh, 1 bad, 2 unknown, gut 3 fine, 1 meh, 1 bad, 2 unknown, " +
                    "4 of them guesses, sleep 5 fine, 2 meh, 7 of them guesses, Slept 7 h 30 on average"
            )
        )
        // Of the running week only the days so far count.
        compose.waitFor(
            hasContentDescription(
                "Week of 21 – 27 Dec, overall 1 fine, gut 1 fine, sleep 1 meh, 1 of them a guess, " +
                    "Slept 6 h 00 on average"
            )
        )
        compose.waitFor(
            hasContentDescription("Week of 30 Nov – 6 Dec", substring = true) and
                hasContentDescription("on average, 2 workouts", substring = true)
        )
        compose.draw("overview-half-year-light")
        val week = compose.onNode(hasContentDescription("Week of 7 – 13 Dec", substring = true))
        week.performClick()
        compose.waitFor(title("7 – 13 Dec"))
        compose.onNodeWithText("6 months").assertIsSelected()
        week.performClick()
        compose.waitForTruth { app.overview.shown.value?.zoom == Zoom.Week }
        compose.waitFor(title("7 – 13 Dec"))
        compose.onNodeWithText("Week").assertIsSelected()
        compose.onNode(hasContentDescription("Tuesday 8 Dec", substring = true)).performClick()
        compose.waitFor(title("Tuesday 8 Dec"))
        Espresso.pressBack()
        compose.waitFor(title("7 – 13 Dec"))
        Espresso.pressBack()
        compose.waitFor(title("29 Jun – 27 Dec"))

        compose.onNodeWithContentDescription("Later").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Earlier").performClick()
        compose.waitFor("29 Dec – 28 Jun")
        compose.onNodeWithContentDescription("Later").performClick()
        compose.waitFor("29 Jun – 27 Dec")
    }

    @Test
    fun `each week of six months opens itself`() = runBlocking {
        app.show(compose)
        compose.openOverview("6 months")
        compose.waitFor(title("29 Jun – 27 Dec"))
        // The first and the last.
        for (week in listOf("29 Jun – 5 Jul", "21 – 27 Dec")) {
            repeat(2) { compose.onNodeWithContentDescription("Week of $week, nothing known").performClick() }
            compose.waitForTruth { app.overview.shown.value?.zoom == Zoom.Week }
            compose.waitFor(title(week))
            compose.onNodeWithText("Week").assertIsSelected()
            Espresso.pressBack()
            compose.waitFor(title("29 Jun – 27 Dec"))
        }
        Unit
    }

    @Test
    fun `in six months a tap, a guess and a day that is not known differ, even without their colour`() {
        val black = LevelColors(Color.Black, Color.Black, Color.Black)
        val drawn = listOf(DayLevel(Level.Fine, isTapped = true), DayLevel(Level.Fine, isTapped = false), null).map {
            val image = ImageBitmap(21, 15)
            CanvasDrawScope().draw(Density(3f), LayoutDirection.Ltr, Canvas(image), Size(21f, 15f)) {
                levelBlock(it, Offset.Zero, size, black, Color.Black)
            }
            image.toPixelMap()
        }
        assertEquals(3, drawn.distinctBy { it.buffer.toList() }.size)
        // Only an outline, since anything filled looks like a guess.
        assertEquals(Color.Transparent, drawn.last()[10, 7])
    }

    @Test
    fun `six months in the dark`() = runBlocking {
        app.fillHalfAYear()
        app.show(compose, dark = true)
        compose.openOverview("6 months")
        compose.waitFor(hasContentDescription("Week of 14 – 20 Dec, overall", substring = true))
        compose.draw("overview-half-year-dark")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    fun `six months in large text on a small phone`() = runBlocking {
        RuntimeEnvironment.setFontScale(2f)
        app.fillHalfAYear()
        app.show(compose)
        compose.openOverview("6 months")
        compose.waitFor(hasContentDescription("Week of 14 – 20 Dec, overall", substring = true))
        compose.draw("overview-half-year-large-text-light")
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xxhdpi")
    fun `no zoom's name is cut off in large text on a very narrow phone`() = runBlocking {
        RuntimeEnvironment.setFontScale(2f)
        app.fillHalfAYear()
        app.show(compose)
        compose.openOverview("6 months")
        compose.waitFor(hasContentDescription("Week of 14 – 20 Dec, overall", substring = true))
        compose.draw("overview-half-year-narrow-large-text-light")
        for (zoom in listOf("Day", "Week", "Month", "6 months")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(zoom).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse(zoom, layouts.single().hasVisualOverflow)
        }
    }

    @Test
    fun `a swipe leads to the earlier and the later span at every zoom, and never past now`() = runBlocking {
        app.show(compose)
        for ((zoom, now, before) in listOf(
            Triple("Week", "21 – 27 Dec", "14 – 20 Dec"),
            Triple("Day", "Today", "Yesterday"),
            Triple("Month", "22 Nov – 21 Dec", "23 Oct – 21 Nov"),
            Triple("6 months", "29 Jun – 27 Dec", "29 Dec – 28 Jun")
        )) {
            compose.openOverview(zoom)
            compose.waitForTruth { app.overview.shown.value?.zoom?.days == ZOOM_DAYS[zoom] }
            val later = compose.onNodeWithContentDescription("Later")
            while (app.overview.shown.value!!.let { it.last < it.today }) {
                later.performClick()
                compose.waitForIdle()
            }
            compose.waitFor(title(now))
            compose.onRoot().performTouchInput { swipeLeft() }
            compose.waitForIdle()
            compose.onNode(title(now)).assertExists()
            compose.onRoot().performTouchInput { swipeRight() }
            compose.waitFor(title(before))
            compose.onRoot().performTouchInput { swipeLeft() }
            compose.waitFor(title(now))
        }
    }

    @Test
    fun `a swipe that starts on a level changes the day and sets nothing`() = runBlocking {
        app.show(compose)
        compose.openOverview("Day")
        compose.waitFor("How was this day?")
        compose.onAllNodes(hasText("Fine") and isSelectable())[0].performTouchInput {
            swipe(center, center + Offset(200.dp.toPx(), 0f))
        }
        compose.waitFor(title("Saturday 19 Dec"))
        compose.waitForIdle()
        for (daysAgo in 0..2) assertEquals(emptyList<Any>(), app.logged(RippleDay.of(app.now) - daysAgo))
    }

    @Test
    fun `one tap too many opens nothing more`() = runBlocking {
        app.show(compose)
        compose.openOverview("Month")
        compose.waitFor(title("22 Nov – 21 Dec"))
        val day = app.overview.shown.value!!.first + 3
        compose.runOnIdle { repeat(2) { app.overview.open(day, from = Zoom.Month) } }
        compose.waitForTruth { app.overview.shown.value?.zoom == Zoom.Day }
        Espresso.pressBack()
        compose.waitFor(title("22 Nov – 21 Dec"))

        compose.openOverview("6 months")
        compose.waitFor(title("29 Jun – 27 Dec"))
        val week = app.overview.shown.value!!.first
        compose.runOnIdle { repeat(2) { app.overview.open(week, from = Zoom.HalfYear) } }
        compose.waitFor(title("29 Jun – 5 Jul"))
        compose.onNodeWithText("Week").assertIsSelected()
        Unit
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xxhdpi")
    fun `a marked day in large text on a very narrow phone`() = runBlocking {
        RuntimeEnvironment.setFontScale(2f)
        app.show(compose)
        compose.openOverview("Month")
        compose.waitFor(title("22 Nov – 21 Dec"))
        compose.onNode(hasContentDescription("Wednesday 2 Dec", substring = true)).performClick()
        compose.waitFor("Open")
        compose.draw("overview-month-marked-large-text-light")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    fun `marking a day moves nothing, on a small phone too`() = runBlocking {
        app.show(compose)
        compose.openOverview("Month")
        compose.waitFor(title("22 Nov – 21 Dec"))
        val column = compose.onNode(hasContentDescription("Thursday 3 Dec", substring = true))
        val place = column.getUnclippedBoundsInRoot()
        column.performClick()
        compose.waitFor("Open")
        assertEquals(place, column.getUnclippedBoundsInRoot())
        compose.draw("overview-month-marked-small-light")
    }

    @Test
    fun `what is shown follows the finger, and settles in its place`() = runBlocking {
        app.show(compose)
        compose.openOverview("Week")
        compose.waitFor(title("14 – 20 Dec"))
        fun left() = compose.onNode(hasContentDescription("Monday", substring = true)).getUnclippedBoundsInRoot().left
        val place = left()
        compose.onRoot().slide(by = 0.25f)
        assertTrue(left() > place + 40.dp)
        captureScreenRoboImage("build/outputs/roborazzi/overview-week-swiping-light.png")
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(place, left())
        compose.onNode(title("14 – 20 Dec")).assertExists()

        // Slowly too, if it is far enough.
        compose.onRoot().slide(by = 0.6f)
        compose.onRoot().performTouchInput { up() }
        compose.waitFor(title("7 – 13 Dec"))
        compose.waitForIdle()
        assertEquals(place, left())
    }

    @Test
    fun `a swipe that is taken back or cut short, and a scroll, change nothing`() = runBlocking {
        app.fillTheMonth()
        app.show(compose)
        compose.openOverview("Week")
        compose.waitFor(title("14 – 20 Dec"))
        val root = compose.onRoot()
        fun nothingChanged() {
            compose.waitForIdle()
            compose.onNode(title("14 – 20 Dec")).assertExists()
            compose.onNodeWithText("Week").assertIsSelected()
        }
        root.slide(by = 0.6f)
        root.slideOn(by = -0.55f)
        root.performTouchInput { up() }
        nothingChanged()

        root.slide(by = 0.6f)
        root.performTouchInput { cancel() }
        nothingChanged()

        // A thumb goes aside a little as it scrolls.
        root.performTouchInput { swipe(center, center + Offset(width * 0.35f, -height * 0.4f)) }
        nothingChanged()
    }

    @Test
    fun `back from an opened day still leads to its week after moving on`() = runBlocking {
        app.show(compose)
        compose.openOverview("Week")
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
        app.fillTheMonth()
        app.show(compose, dark = true)
        compose.openOverview("Week")
        compose.waitFor("14 – 20 Dec")
        compose.draw("overview-week-dark")
        compose.openOverview("Month")
        compose.waitFor("22 Nov – 21 Dec")
        compose.draw("overview-month-dark")
    }

    @Test
    fun `Overview jumps to a date`() = runBlocking {
        app.show(compose)
        compose.openOverview("Week")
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
            compose.openOverview("Day")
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
        compose.openOverview("Day")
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
        compose.openOverview("Day")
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
        app.fillTheMonth()
        app.show(compose)
        compose.openOverview("Week")
        compose.waitFor("14 – 20 Dec")
        compose.onNodeWithText("Glucose").assertDoesNotExist()

        wearSensors()
        assertFalse(app.glucoseSwitch.isOn.value)
        compose.waitFor("Glucose")
        compose.waitFor(hasContentDescription("mean glucose", substring = true))
        compose.onNode(hasText("Tap a day to open it.", substring = true)).performScrollTo()
        compose.draw("overview-week-glucose-light")
        compose.openOverview("Month")
        compose.waitFor("22 Nov – 21 Dec")
        compose.onNode(hasText("Tap a day to mark it", substring = true)).performScrollTo()
        compose.draw("overview-month-glucose-light")
        compose.openOverview("Day")
        compose.waitFor("mmol/L")
        compose.onNode(hasContentDescription("mean glucose", substring = true)).assertExists()
        compose.draw("overview-day-glucose-light")
    }

    @Test
    fun `a day with glucose in the dark`() = runBlocking {
        app.fillTheMonth()
        wearSensors()
        app.show(compose, dark = true)
        compose.openOverview("Day")
        compose.waitFor("mmol/L")
        compose.draw("overview-day-glucose-dark")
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

    /** The large title between the arrows, not the tab. */
    private fun title(text: String) = hasText(text) and !hasClickAction()

    /** Puts a finger down and slides it slowly to the right, by this share of the width, without lifting it. */
    private fun SemanticsNodeInteraction.slide(by: Float) {
        performTouchInput { down(center - Offset(width * 0.3f, 0f)) }
        slideOn(by)
    }

    private fun SemanticsNodeInteraction.slideOn(by: Float) = performTouchInput {
        repeat(20) { moveBy(Offset(width * by / 20, 0f), delayMillis = 100) }
    }

    private companion object {
        val ZOOM_DAYS = mapOf("Day" to 1, "Week" to 7, "Month" to 30, "6 months" to 26 * 7)
    }
}
