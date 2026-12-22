package app.ripple.coach

import android.content.Context
import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import androidx.test.core.app.ApplicationProvider
import app.ripple.claude.ClaudeReply
import app.ripple.claude.Said
import app.ripple.claude.ToolCall
import app.ripple.claude.ToolResult
import app.ripple.core.Axis
import app.ripple.core.EntryKind
import app.ripple.core.Level
import app.ripple.core.RippleDay
import app.ripple.data.CallPurpose
import app.ripple.data.Days
import app.ripple.data.Entries
import app.ripple.data.Glucose
import app.ripple.data.HealthEvents
import app.ripple.data.Message
import app.ripple.data.Messages
import app.ripple.data.Notebook
import app.ripple.data.Records
import app.ripple.data.TestClock
import app.ripple.data.Trials
import app.ripple.data.Work
import app.ripple.data.inMemoryDatabase
import app.ripple.reading.FakeClaude
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the coach does by itself, on made-up days. It begins on a Wednesday at 10:00. */
@RunWith(RobolectricTestRunner::class)
class RoundsTest {
    private val database = inMemoryDatabase()
    private val clock = TestClock(Instant.parse("2026-12-16T09:00:00Z"))
    private val now get() = OffsetDateTime.now(clock)
    private val claude = FakeClaude()
    private val entries = Entries(database, clock, wake = {})
    private val messages = Messages(database, clock, wake = {})
    private val notebook = Notebook(database, clock)
    private val trials = Trials(database)
    private val records = Records(database, entries, Days(database), HealthEvents(database), Glucose(database))
    private val state = RoundsState(preferences())
    private val rounds =
        Rounds(claude, messages, records, notebook, trials, GlucoseSharing(preferences()), state, clock)

    /** So that it may do things by itself. */
    @Before
    fun talk() = runBlocking {
        messages.say("Hi")
        messages.answer(messages.waiting(), "Hello", Work())
    }

    @After
    fun close() = database.close()

    private suspend fun log(text: String, daysAgo: Long = 1) {
        entries.save(EntryKind.Free(text), now.minusDays(daysAgo))
        read()
    }

    /** As when Claude has read everything, and found nothing in it. */
    private suspend fun read() = database.useWriterConnection { it.executeSQL("UPDATE entry SET status = 'ready'") }

    private fun line(text: String) = ToolCall("add_to_note", mapOf("title" to "Onions", "line" to text))

    private fun question(text: String) = ToolCall("leave_question", mapOf("question" to text))

    private fun says(text: String, vararg calls: ToolCall, results: MutableList<ToolResult> = mutableListOf()) =
        claude.says { use ->
            calls.forEach { results += use(it) }
            ClaudeReply.Ok(Said(text), "model")
        }

    /** What came after that first answer. */
    private suspend fun said() = messages.all.first().drop(2)

    /** So that only the daily look is due. */
    private fun weekIsReviewed() = state.setTries(CallPurpose.WeeklyReview, LAST_WEEK, 3)

    @Test
    fun `each morning it looks at the day before, once, and only when there was something`() = runBlocking {
        weekIsReviewed()
        assertEquals("nothing logged", RoundOutcome.Nothing, rounds.run())
        assertEquals(0, claude.talks.size)

        log("quiche with onions", daysAgo = 0)
        assertEquals("today is not over", RoundOutcome.Nothing, rounds.run())
        assertEquals(0, claude.talks.size)

        clock.now += Duration.ofHours(20)
        assertEquals("at six it is too early", RoundOutcome.Nothing, rounds.run())
        assertEquals(0, claude.talks.size)

        clock.now += Duration.ofHours(2)
        says("Done", line("Quiche on Wednesday."))
        assertEquals(RoundOutcome.Nothing, rounds.run())
        val asked = claude.talks.single()
        assertEquals(CallPurpose.DailyLook, asked.purpose)
        assertTrue("“quiche with onions”" in asked.turns.single().text)
        assertFalse(asked.tools.any { it.name == "log_entry" })
        assertEquals(0, asked.searches)
        assertTrue("- 2026-12-17: Quiche on Wednesday." in notebook.all.first().last().body)
        assertEquals("it says nothing in the conversation", 0, said().size)

        rounds.run()
        assertEquals("not twice a day", 1, claude.talks.size)
    }

    @Test
    fun `a daily look may ask one thing, and doesn't change how a note reads`() = runBlocking {
        weekIsReviewed()
        notebook.start("Onions", "Fine so far.", Message.By.Coach)
        log("quiche")
        val results = mutableListOf<ToolResult>()
        val rewrite = ToolCall("write_note", mapOf("title" to "Onions", "body" to "All good."))
        val about = ToolCall("write_note", mapOf("title" to "About me", "body" to "Zinc in the morning."))
        says("Done", rewrite, about, question("Was the quiche with onions?"), question("And?"), results = results)
        rounds.run()
        assertEquals(listOf(true, false, false, true), results.map { it.isError })
        assertEquals("Was the quiche with onions?", said().single().text)
        assertEquals(Message.By.Coach, said().single().by)

        clock.now += Duration.ofDays(1)
        log("soup")
        results.clear()
        says("Done", question("What about the soup?"), results = results)
        rounds.run()
        assertTrue("the first is still open", results.single().isError)

        messages.say("Yes it was")
        clock.now += Duration.ofDays(1)
        log("rice")
        says("Done", question("What about the rice?"))
        rounds.run()
        assertEquals("What about the rice?", said().last().text)
    }

    @Test
    fun `how it counts and judges stays as it is while nobody is there`() = runBlocking {
        log("quiche")
        log("soup", daysAgo = 7)
        val title = "How I count and judge"
        val rewrite = ToolCall("write_note", mapOf("title" to title, "body" to "Count everything."))
        val add = ToolCall("add_to_note", mapOf("title" to title, "line" to "Count everything."))
        val results = mutableListOf<ToolResult>()
        says("A quiet week.", rewrite, add, results = results)
        rounds.run()
        says("Done", rewrite, add, results = results)
        rounds.run()
        assertEquals(listOf(CallPurpose.WeeklyReview, CallPurpose.DailyLook), claude.talks.map { it.purpose })
        assertEquals(List(4) { true }, results.map { it.isError })
        assertEquals(0, notebook.all.first().single { it.title == title }.versions)
    }

    @Test
    fun `the days between the reviewed week and the review are looked at`() = runBlocking {
        log("soup", daysAgo = 5)
        log("rice", daysAgo = 2)
        log("quiche", daysAgo = 1)
        says("A quiet week.")
        rounds.run()
        says("Done")
        rounds.run()
        val brief = claude.talks.last().turns.single().text
        assertEquals(CallPurpose.DailyLook, claude.talks.last().purpose)
        assertTrue("“rice”" in brief && "“quiche”" in brief)
        assertFalse("“soup”" in brief)
    }

    @Test
    fun `a review that keeps failing is left at three tries, and the daily look goes on`() = runBlocking {
        log("soup", daysAgo = 7)
        log("quiche")
        repeat(3) {
            claude.says { ClaudeReply.Busy }
            assertEquals(RoundOutcome.Nothing, rounds.run())
        }
        repeat(2) {
            says("Done")
            rounds.run()
            clock.now += Duration.ofDays(1)
            log("rice")
        }
        val review = CallPurpose.WeeklyReview
        val look = CallPurpose.DailyLook
        assertEquals(listOf(review, review, review, look, look), claude.talks.map { it.purpose })
    }

    @Test
    fun `the weekly note is kept in both places or in neither, and only once`() = runBlocking {
        log("soup", daysAgo = 7)
        database.useWriterConnection {
            it.executeSQL("CREATE TRIGGER full BEFORE INSERT ON coach_message BEGIN SELECT RAISE(ABORT, 'full'); END")
        }
        says("A quiet week.")
        assertTrue(runCatching { rounds.run() }.isFailure)
        assertEquals(null, notebook.weekly())

        database.useWriterConnection { it.executeSQL("DROP TRIGGER full") }
        says("A quiet week.")
        assertEquals(RoundOutcome.WeeklyNote, rounds.run())
        // As on a phone that was given the record from a backup.
        state.setTries(CallPurpose.WeeklyReview, LAST_WEEK, 0)
        assertEquals(RoundOutcome.Nothing, rounds.run())
        assertEquals(1, notebook.history(Notebook.WEEKLY).first().size)
        assertEquals(LAST_WEEK, messages.lastWeekly())
    }

    @Test
    fun `once a week it writes the weekly note, in the conversation and in the notebook`() = runBlocking {
        log("soup", daysAgo = 7)
        entries.save(EntryKind.DayTap(Axis.Gut, Level.Bad), now.minusDays(8))
        says("A quiet week.")
        assertEquals(RoundOutcome.WeeklyNote, rounds.run())
        val asked = claude.talks.single()
        assertEquals(CallPurpose.WeeklyReview, asked.purpose)
        assertTrue(
            "- Week of 2026-12-07: logged on 2 of 7 days; overall 0 fine, 0 meh, 0 bad, 7 unknown, 0 guessed; " +
                "gut 0 fine, 0 meh, 1 bad, 6 unknown, 0 guessed;" in asked.turns.single().text
        )
        assertEquals("2026-12-07", said().single().work.week)
        assertEquals("A quiet week.", notebook.weekly()?.body)

        assertEquals("the daily look is done with it", RoundOutcome.Nothing, rounds.run())
        assertEquals(1, claude.talks.size)

        // The next one on Monday, which is told of the last.
        clock.now += Duration.ofDays(5)
        log("rice")
        says("A better week.")
        assertEquals(RoundOutcome.WeeklyNote, rounds.run())
        assertTrue("A quiet week." in claude.talks.last().turns.single().text)
        assertEquals(
            listOf("A better week.", "A quiet week."),
            notebook.history(Notebook.WEEKLY).first().map {
                it.body
            }
        )

        clock.now += Duration.ofDays(14)
        assertEquals("nothing was logged", RoundOutcome.Nothing, rounds.run())
        assertEquals(2, claude.talks.size)
    }

    @Test
    fun `trouble is tried again, but what may have been paid for only a few times`() = runBlocking {
        weekIsReviewed()
        log("quiche")
        repeat(5) {
            claude.says { ClaudeReply.Offline }
            assertEquals(RoundOutcome.TryAgain, rounds.run())
        }
        claude.says { ClaudeReply.KeyTrouble }
        assertEquals(RoundOutcome.Nothing, rounds.run())
        claude.says { ClaudeReply.Busy }
        assertEquals("the next run tries again", RoundOutcome.Nothing, rounds.run())
        repeat(2) {
            claude.says { throw CancellationException("Android stops the job") }
            assertTrue(runCatching { rounds.run() }.isFailure)
        }
        val asked = claude.talks.size
        assertEquals("left at that until tomorrow", RoundOutcome.Nothing, rounds.run())
        assertEquals(asked, claude.talks.size)

        clock.now += Duration.ofDays(1)
        says("Done")
        rounds.run()
        assertTrue("the day it couldn't look at comes along", "“quiche”" in claude.talks.last().turns.single().text)
    }

    @Test
    fun `it waits for entries that are still to be read, but not for ever`() = runBlocking {
        weekIsReviewed()
        entries.save(EntryKind.Free("quiche"), now.minusDays(1))
        assertEquals(RoundOutcome.TryAgain, rounds.run())
        read()
        entries.save(EntryKind.Free("coffee"), now)
        says("Done")
        assertEquals("today's don't matter yet", RoundOutcome.Nothing, rounds.run())
        assertEquals(1, claude.talks.size)

        clock.now += Duration.ofDays(1)
        repeat(6) { assertEquals(RoundOutcome.TryAgain, rounds.run()) }
        assertEquals(1, claude.talks.size)
        says("Done")
        assertEquals("one that never gets read", RoundOutcome.Nothing, rounds.run())
        assertTrue("“coffee”" in claude.talks.last().turns.single().text)
    }

    @Test
    fun `the review waits for them too`() = runBlocking {
        entries.save(EntryKind.Free("soup"), now.minusDays(7))
        assertEquals(RoundOutcome.TryAgain, rounds.run())
        read()
        says("A quiet week.")
        assertEquals(RoundOutcome.WeeklyNote, rounds.run())
    }

    @Test
    fun `it does nothing before its first answer`() = runBlocking {
        database.useWriterConnection { it.executeSQL("DELETE FROM coach_message") }
        log("soup", daysAgo = 7)
        assertEquals(RoundOutcome.Nothing, rounds.run())
        messages.say("Hello?")
        assertEquals("not answered yet", RoundOutcome.Nothing, rounds.run())
        messages.fail(messages.waiting(), "No.")
        assertEquals("nor when that failed", RoundOutcome.Nothing, rounds.run())
        assertEquals(0, claude.talks.size)

        messages.retry(messages.all.first().single())
        messages.answer(messages.waiting(), "Hello", Work())
        says("A quiet week.")
        assertEquals(RoundOutcome.WeeklyNote, rounds.run())
    }

    @Test
    fun `it does nothing when the user says so`() = runBlocking {
        log("quiche")
        state.turn(false)
        assertEquals(RoundOutcome.Nothing, rounds.run())
        assertEquals(0, claude.talks.size)
        assertFalse("the setting is remembered", RoundsState(preferences()).isOn.value)
    }

    private fun preferences() =
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("coach", Context.MODE_PRIVATE)

    private companion object {
        val LAST_WEEK = RippleDay(LocalDate.parse("2026-12-07"))
    }
}
