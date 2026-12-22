package app.ripple.coach

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.ripple.claude.ClaudeReply
import app.ripple.claude.Said
import app.ripple.claude.ToolCall
import app.ripple.claude.ToolResult
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.EntryKind
import app.ripple.core.FoodName
import app.ripple.core.GARMIN
import app.ripple.core.GlucoseReading
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.Ingredient
import app.ripple.core.Level
import app.ripple.core.Meal
import app.ripple.core.Reading
import app.ripple.core.RippleDay
import app.ripple.core.Severity
import app.ripple.core.Symptom
import app.ripple.data.Days
import app.ripple.data.Entries
import app.ripple.data.Glucose
import app.ripple.data.HealthEvents
import app.ripple.data.Message
import app.ripple.data.Messages
import app.ripple.data.Note
import app.ripple.data.Notebook
import app.ripple.data.Pinned
import app.ripple.data.Readings
import app.ripple.data.Records
import app.ripple.data.TestClock
import app.ripple.data.Trial
import app.ripple.data.Trials
import app.ripple.data.Work
import app.ripple.data.inMemoryDatabase
import app.ripple.reading.FakeClaude
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The coach over a made-up record, with a Claude that says what it is told to. */
@RunWith(RobolectricTestRunner::class)
class CoachTest {
    private val database = inMemoryDatabase()
    private val clock = TestClock(Instant.parse("2026-12-21T14:42:00Z"))
    private val now get() = OffsetDateTime.now(clock)
    private val claude = FakeClaude()
    private val entries = Entries(database, clock, wake = {})
    private val readings = Readings(database, clock)
    private val health = HealthEvents(database)
    private val glucose = Glucose(database)
    private val messages = Messages(database, clock, wake = {})
    private val sharing = GlucoseSharing(preferences())
    private val records = Records(database, entries, Days(database), health, glucose)
    private val notebook = Notebook(database, clock)
    private val trials = Trials(database)
    private val coach = Coach(claude, messages, records, entries, notebook, trials, sharing, clock)

    @After
    fun close() = database.close()

    private suspend fun fill() {
        val onion = Ingredient("Red onion", FoodName.of("onion"), listOf("Onion family"))
        val butter = Ingredient("Butter", FoodName.of("butter"), listOf("Lactose"), maybe = true)
        val meal = Meal("Soup", eatenOut = true, portion = null, listOf(onion, butter), leftOut = listOf("Garlic"))
        log("soup at the café", now.minusDays(1).withHour(13).withMinute(5), Reading("Soup", meal, emptyList()))
        val bloated = Symptom("Bloating", Axis.Gut, Severity.Mild, now.minusDays(1).withHour(14).withMinute(0))
        log("bloated", now.minusDays(1).withHour(16).withMinute(0), Reading("Bloating", null, listOf(bloated)))
        entries.save(EntryKind.BowelMovement(BristolForm(4), urgent = true), now.withHour(9).withMinute(0))
        entries.save(EntryKind.DayTap(Axis.Overall, Level.Meh), now)
        val night = now.withHour(0).withMinute(0)
        health.keep(
            listOf(
                HealthEvent("night", GARMIN, night, night.plusMinutes(400), HealthData.Sleep()),
                HealthEvent("lift", GARMIN, night.plusHours(10), night.plusHours(11), HealthData.Workout("Lift"))
            )
        )
        glucose.keep(listOf(GlucoseReading(now, 90, "a"), GlucoseReading(now.minusHours(1), 126, "a")))
    }

    private suspend fun log(text: String, at: OffsetDateTime, reading: Reading) {
        entries.save(EntryKind.Free(text), at, timeTapped = true)
        readings.store(readings.pending().single(), reading, null, "{}", "model", promptVersion = 1)
    }

    private fun ok(text: String) = ClaudeReply.Ok(Said(text), "model")

    private fun days(first: String, last: String) = ToolCall("get_days", mapOf("first" to first, "last" to last))

    private fun query(sql: String) = ToolCall("run_query", mapOf("sql" to sql))

    private fun save(words: String) = ToolCall("log_entry", mapOf("words" to words))

    /** What the tools gave back for [calls], in an answer to [words]. */
    private suspend fun results(words: String, vararg calls: ToolCall): List<ToolResult> {
        val results = mutableListOf<ToolResult>()
        claude.says { use ->
            calls.forEach { results += use(it) }
            ok("Here you are.")
        }
        messages.say(words)
        assertEquals(AnswerOutcome.Done, coach.answer())
        return results
    }

    private suspend fun talk() = messages.all.first()

    @Test
    fun `it is told when it is, what was said and what the record holds`() = runBlocking {
        fill()
        claude.says("Hello.")
        messages.say("Hi")
        coach.answer()
        clock.now += Duration.ofMinutes(3)
        claude.says("It was fine.")
        messages.say("How was today?")
        coach.answer()

        val asked = claude.talks.last()
        assertEquals(
            listOf("(Mon 21 Dec 2026, 15:42)\nHi", "Hello.", "(Mon 21 Dec 2026, 15:45)\nHow was today?"),
            asked.turns.map { it.text }
        )
        assertEquals(listOf(true, false, true), asked.turns.map { it.byUser })
        assertEquals(
            """
            It is Mon 21 Dec 2026, 15:45. The day in the record is 2026-12-21.
            The first entry is from 2026-12-20. In the last 2 days something was logged on 2, and 2 have a level on at least one axis.
            """.trimIndent(),
            asked.note.substringBefore("\n\n")
        )
        assertEquals(listOf("Hi", "Hello.", "How was today?", "It was fine."), talk().map { it.text })
        assertTrue(talk().all { it.state == Message.State.Said })
        assertNull(coach.doing.value)
    }

    @Test
    fun `days are told whole, with what is a guess and what is not known`() = runBlocking {
        fill()
        val (days) = results("How was it?", days("2026-12-20", "2026-12-21"))
        assertEquals(
            """
            Sun 20 Dec 2026 (2026-12-20)
            Levels: overall unknown, gut meh (guess), sleep unknown, energy unknown
            - 13:05 [entry 1] “soup at the café”; meal: Soup, made of Red onion, Butter (maybe), without Garlic, eaten out
            - 16:00 [entry 2] “bloated”; felt: Bloating (gut, mild, since 14:00)

            Mon 21 Dec 2026 (2026-12-21)
            Levels: overall meh (tapped), gut fine (guess), sleep unknown, energy unknown
            Slept 6 h 40 min
            Workout at 10:00: Lift, 1 h 0 min
            Glucose in mmol/L: lowest 5.0, highest 7.0, mean 6.0
            - 09:00 [entry 3] Bowel movement, Bristol 4, urgent
            """.trimIndent(),
            days.text
        )
    }

    @Test
    fun `what it looked at is kept with the answer`() = runBlocking {
        fill()
        val sql = "SELECT day, COUNT(*) AS n FROM symptoms GROUP BY day"
        val (counted, broken, wrong) = results(
            "How often?",
            query(sql),
            query("DELETE FROM entries"),
            days("yesterday", "today")
        )
        assertEquals("day | n\n2026-12-20 | 1\n(1 row)", counted.text)
        assertTrue(broken.isError)
        assertTrue(wrong.isError)

        val looks = talk().last().work.looks
        assertEquals(listOf(Work.Look(query = sql, rows = 1), Work.Look(query = "DELETE FROM entries")), looks)
        assertEquals("nothing was deleted", 4, entries.between(RippleDay.FIRST, RippleDay.of(now)).first().size)
    }

    @Test
    fun `glucose is kept from it when the user says so`() = runBlocking {
        fill()
        sharing.turn(false)
        val (days, query) = results("How was it?", days("2026-12-21", "2026-12-21"), query("SELECT * FROM glucose"))
        assertFalse("Glucose" in days.text)
        assertTrue(query.isError)
        val asked = claude.talks.single()
        assertTrue("keeps glucose from you" in asked.note)
        assertFalse(asked.tools.any { "glucose" in it.description })
        assertFalse("the setting is remembered", GlucoseSharing(preferences()).isOn.value)
    }

    @Test
    fun `it can save the user's own words and no others`() = runBlocking {
        val (made, saved, again) = results(
            "Can you log this: I had a big\ncoffee at noon",
            save("The user had a coffee"),
            save("I had a big coffee"),
            save("I had a big coffee")
        )
        assertTrue(made.isError)
        assertFalse(saved.isError)
        assertFalse(again.isError)
        val entry = entries.on(RippleDay.of(now)).first().single()
        assertEquals(EntryKind.Free("I had a big\ncoffee"), entry.kind)
        assertEquals(now, entry.occurredAt)
        assertEquals("it waits to be read like any other", listOf(entry.id), readings.pending().map { it.id })
        assertEquals(listOf(entry.id), talk().last().work.entries)
    }

    @Test
    fun `an answer that starts over doesn't save twice`() = runBlocking {
        claude.says { use ->
            use(save("had a coffee"))
            ClaudeReply.Offline
        }
        messages.say("Please log: had a coffee")
        assertEquals(AnswerOutcome.Offline, coach.answer())
        assertEquals(Message.State.Waiting, talk().single().state)

        clock.now += Duration.ofMinutes(20)
        claude.says { use ->
            use(save("had a coffee"))
            ok("Done.")
        }
        coach.answer()
        val entry = entries.on(RippleDay.of(now)).first().single()
        assertEquals(listOf(entry.id), talk().last().work.entries)
    }

    private fun read(title: String) = ToolCall("read_note", mapOf("title" to title))

    private fun write(title: String, body: String) = ToolCall("write_note", mapOf("title" to title, "body" to body))

    private fun add(title: String, line: String) = ToolCall("add_to_note", mapOf("title" to title, "line" to line))

    private suspend fun note(title: String): Note = notebook.all.first().first { it.title == title }

    @Test
    fun `it has the pinned notes in full before it, and how the others begin`() = runBlocking {
        notebook.write(Pinned.AboutMe.id, "Magnesium at night.\nHives from hazelnuts.", was = "", Message.By.User)
        notebook.start("Onions", "## How it looks now\nFine so far.\nMore below.", Message.By.Coach)
        val (onions, none) = results("Hi", read("onions"), read("Garlic"))

        val told = claude.talks.single().note
        assertTrue("Magnesium at night.\nHives from hazelnuts." in told)
        assertTrue("Compare periods of the same length" in told)
        assertTrue("- Onions: Fine so far." in told)
        assertFalse("More below." in told)
        assertTrue(onions.text.endsWith("More below."))
        assertTrue(none.isError)
    }

    @Test
    fun `it writes notes, keeps what they said before, and says which`() = runBlocking {
        val before = Pinned.Conventions.atFirst
        results(
            "I take magnesium at night",
            write("About me", "Magnesium at night."),
            add("Sleep", "First night with\nmagnesium."),
            add("Sleep", "First night with magnesium."),
            read("Sleep"),
            write("sleep", "## How it looks now\nToo early to say."),
            add("Sleep", "Slept well."),
            write("Empty", " ")
        )
        assertEquals("Magnesium at night.", note("About me").body)
        assertEquals("the same line again is not added", 3, note("Sleep").versions)
        assertEquals(
            "## How it looks now\nToo early to say.\n\n## Day by day\n- 2026-12-21: Slept well.",
            note("Sleep").body
        )
        val history = notebook.history(note("Sleep").id).first()
        assertEquals("## Day by day\n- 2026-12-21: First night with magnesium.", history.last().body)
        assertEquals("untouched", before, note("How I count and judge").body)
        assertEquals(listOf("About me", "Sleep"), talk().last().work.notes.map { it.title })
        assertEquals(3, notebook.all.first().size)
    }

    private fun start(what: String, first: String, vararg more: Pair<String, String>) =
        ToolCall("start_trial", mapOf("what" to what, "first" to first, "note" to "Onions", *more))

    private fun change(trial: Long, vararg what: Pair<String, String>) =
        ToolCall("change_trial", mapOf("trial" to "$trial", *what))

    @Test
    fun `it starts a trial, is told of it later, and ends it`() = runBlocking {
        val started = results(
            "Yes, let's bring onions back from tomorrow",
            start("Onions back", "tomorrow"),
            start("Onions back", "2026-12-22", "until" to "2026-12-01"),
            start("Onions back", "2026-12-22", "until" to "2027-01-05"),
            start("onions back", "2026-12-23")
        )
        assertEquals(listOf(true, true, false, true), started.map { it.isError })
        val trial = trials.all.first().single()
        val note = note("Onions")
        assertEquals(note.id, trial.note)
        assertTrue("Trial “Onions back” from 2026-12-22, until about 2027-01-05." in note.body)
        assertEquals(listOf(Work.ChangedTrial("Onions back", note.id.value, isNew = true)), talk().last().work.trials)

        clock.now += Duration.ofDays(3)
        val ended = results(
            "I stopped yesterday",
            change(9, "last" to "2026-12-23"),
            change(trial.id, "last" to "2026-12-30"),
            change(trial.id, "last" to "2026-12-23")
        )
        assertEquals(listOf(true, true, false), ended.map { it.isError })
        assertTrue(
            "- number ${trial.id}, “Onions back”: running since 2026-12-22, today is day 3, look how it went around " +
                "2027-01-05; its note is “Onions”" in claude.talks.last().note
        )
        assertEquals("2026-12-23", trials.all.first().single().last.toString())

        val wrong = results(
            "Change it",
            change(trial.id, "last" to "2025-12-23"),
            change(trial.id, "first" to "2026-12-24"),
            change(trial.id, "first" to "2020-01-01"),
            change(trial.id, "until" to "2026-12-01"),
            change(trial.id, "what" to "Bringing onions back in small and then larger amounts")
        )
        assertTrue(wrong.all { it.isError })
        assertEquals("2026-12-22 to 2026-12-23", trials.all.first().single().let { "${it.first} to ${it.last}" })

        val never = ToolCall("change_trial", mapOf("trial" to "${trial.id}", "never_began" to true))
        assertTrue("Taken out" in results("In fact I never began", never).single().text)
        assertEquals(emptyList<Trial>(), trials.all.first())
    }

    @Test
    fun `a trial that can't be noted is not started`() = runBlocking {
        notebook.start("Onions", "x".repeat(9_990), Message.By.User)
        val (refused) = results("Yes", start("Onions back", "2026-12-22"))
        assertTrue(refused.isError)
        assertEquals(emptyList<Trial>(), trials.all.first())
    }

    @Test
    fun `an answer that starts over names the trial it had started`() = runBlocking {
        claude.says { use ->
            use(start("Onions back", "2026-12-22"))
            ClaudeReply.Busy
        }
        messages.say("Yes")
        coach.answer()
        claude.says { use ->
            assertFalse(use(start("Onions back", "2026-12-22")).isError)
            ok("Started.")
        }
        coach.answer()
        val work = talk().last().work
        assertEquals(listOf("Onions back" to true), work.trials.map { it.what to it.isNew })
        assertEquals(listOf("Onions"), work.notes.map { it.title })
        assertEquals(1, trials.all.first().size)
    }

    @Test
    fun `how the coach counts at first can be brought back`() = runBlocking {
        val id = Pinned.Conventions.id
        val atFirst = note("How I count and judge").body
        assertFalse(notebook.write(id, "Count weeks.", was = "Something else", Message.By.User))
        assertTrue(notebook.write(id, "Count weeks.", was = atFirst, Message.By.User))
        assertEquals(listOf("Count weeks.", atFirst), notebook.history(id).first().map { it.body })
        assertEquals("no second one of a title", null, notebook.start("about ME", "Me", Message.By.Coach))
    }

    @Test
    fun `a line goes to its part of the note, and is named again when the answer starts over`() = runBlocking {
        notebook.start("Onions", "Fine.\n\n## Day by day\n- 2026-12-01: Soup.\n\n## Mine\nMy part.", Message.By.User)
        claude.says { use ->
            use(add("Onions", "Quiche."))
            ClaudeReply.Offline
        }
        messages.say("Had quiche")
        coach.answer()
        claude.says { use ->
            use(add("Onions", "Quiche."))
            ok("Noted.")
        }
        coach.answer()
        assertEquals(
            "Fine.\n\n## Day by day\n- 2026-12-01: Soup.\n- 2026-12-21: Quiche.\n\n## Mine\nMy part.",
            note("Onions").body
        )
        assertEquals(listOf("Onions"), talk().last().work.notes.map { it.title })
    }

    @Test
    fun `it can't write over what it has not seen`() = runBlocking {
        val onions = notebook.start("Onions", "Fine so far.\nMY OWN LINE", Message.By.User)!!
        val results = mutableListOf<ToolResult>()
        claude.says { use ->
            results += use(write("Onions", "Fine."))
            results += use(read("Onions"))
            notebook.write(onions, "Not fine at all.", was = "Fine so far.\nMY OWN LINE", Message.By.User)
            results += use(add("Onions", "A quiet day."))
            results += use(write("Onions", "Fine."))
            results += use(write("Onions", "Not fine, they say."))
            ok("Noted.")
        }
        messages.say("Hi")
        coach.answer()
        assertEquals(listOf(true, false, false, true, false), results.map { it.isError })
        assertTrue("MY OWN LINE" in results[0].text)
        assertTrue("Not fine at all." in results[3].text)
        assertEquals(
            listOf("Not fine, they say.", "Not fine at all.", "Fine so far.\nMY OWN LINE"),
            notebook.history(onions).first().map { it.body }.filterNot { "Day by day" in it }
        )
    }

    @Test
    fun `what comes in while it answers is answered next`() = runBlocking {
        claude.says {
            messages.say("And energy?")
            ok("Your gut was fine.")
        }
        claude.says("So was your energy.")
        messages.say("How was my gut?")
        assertEquals(AnswerOutcome.Done, coach.answer())

        assertEquals(
            listOf("How was my gut?", "Your gut was fine.", "And energy?"),
            claude.talks.last().turns.map { it.text.substringAfter("\n") }
        )
        assertTrue(talk().all { it.state == Message.State.Said })
    }

    @Test
    fun `it knows what it asked when the user's first words are the answer`() = runBlocking {
        messages.leave("Was the quiche with onions?", Work(isQuestion = true))
        messages.say("Yes")
        claude.says("Noted.")
        coach.answer()
        val turns = claude.talks.single().turns
        assertEquals(listOf(true, false, true), turns.map { it.byUser })
        assertEquals("Was the quiche with onions?", turns[1].text)
    }

    @Test
    fun `it is given the last thirty messages, and the user's comes first`() = runBlocking {
        repeat(20) {
            claude.says("Answer $it")
            messages.say("Question $it")
            coach.answer()
        }
        val turns = claude.talks.last().turns
        assertEquals(31, turns.size)
        assertTrue(turns.first().byUser)
        assertTrue(turns.last().text.endsWith("Question 19"))
    }

    @Test
    fun `trouble leaves the message waiting, and an answer that is none says so`() = runBlocking {
        messages.say("Hello?")
        claude.says { ClaudeReply.Busy }
        assertEquals(AnswerOutcome.Busy, coach.answer())
        claude.says { ClaudeReply.KeyTrouble }
        assertEquals(AnswerOutcome.KeyTrouble, coach.answer())
        assertEquals(listOf(Message.State.Waiting), talk().map { it.state })

        claude.says { ClaudeReply.Unusable }
        assertEquals(AnswerOutcome.Done, coach.answer())
        assertEquals(listOf(Message.State.Failed), talk().map { it.state })

        claude.says("Hi.")
        messages.say("Anyone?")
        coach.answer()
        assertEquals("left out, since it may be why", 1, claude.talks.last().turns.size)

        messages.retry(talk().first())
        claude.says("Here.")
        coach.answer()
        assertEquals(listOf("Hello?", "Anyone?", "Hi.", "Here."), talk().map { it.text })
        assertTrue(talk().all { it.state == Message.State.Said })
    }

    @Test
    fun `an answer that was stopped again and again is given up`() = runBlocking {
        messages.say("Hello?")
        repeat(4) {
            claude.says { throw CancellationException("Android stops the job") }
            assertTrue(runCatching { coach.answer() }.isFailure)
        }
        messages.say("And now?")
        claude.says("Now I am here.")
        assertEquals(AnswerOutcome.Done, coach.answer())
        assertEquals(listOf(Message.State.Failed, Message.State.Said), talk().take(2).map { it.state })
    }

    @Test
    fun `everything said while offline is answered`() = runBlocking {
        repeat(33) { messages.say("Question $it") }
        claude.says("All of it.")
        coach.answer()
        assertEquals(33, claude.talks.single().turns.size)
        assertTrue(talk().all { it.state == Message.State.Said })
    }

    @Test
    fun `it can only save whole words, and as the user wrote them`() = runBlocking {
        val (half, part, whole) = results(
            "I did not eat pizza and felt unwell. Didn’t\nsleep, too.",
            save("well"),
            save("eat piz"),
            save("didn't sleep, too")
        )
        assertTrue(half.isError)
        assertTrue(part.isError)
        assertFalse(whole.isError)
        assertEquals(EntryKind.Free("Didn’t\nsleep, too"), entries.on(RippleDay.of(now)).first().single().kind)
    }

    private fun preferences() =
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("coach", Context.MODE_PRIVATE)
}
