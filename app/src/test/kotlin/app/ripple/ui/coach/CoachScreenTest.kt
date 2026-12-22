package app.ripple.ui.coach

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import app.ripple.claude.ClaudeReply
import app.ripple.claude.Said
import app.ripple.claude.ToolCall
import app.ripple.core.EntryKind
import app.ripple.core.RippleDay
import app.ripple.data.Message
import app.ripple.data.Pinned
import app.ripple.ui.TestApp
import app.ripple.ui.draw
import app.ripple.ui.entry.Unread
import app.ripple.ui.waitFor
import app.ripple.ui.waitForTruth
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Talks to a coach whose answers are made up, and draws it to app/build/outputs/roborazzi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class CoachScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private val app = TestApp()

    private fun openCoach(dark: Boolean = false) {
        app.show(compose, dark)
        compose.onNode(hasText("Coach") and isSelectable()).performClick()
    }

    /** A conversation of two days. */
    private suspend fun talk() {
        val today = app.clock.now
        app.clock.now -= Duration.ofDays(1)
        app.messages.say("How has my gut been this month?")
        app.claude.says { use ->
            use(ToolCall("get_days", mapOf("first" to "2026-12-14", "last" to "2026-12-20")))
            use(ToolCall("run_query", mapOf("sql" to "SELECT gut, COUNT(*) FROM days GROUP BY gut")))
            val text = "Better than it sounds: **3 bad days** out of 17 that have a level. 11 days are unknown.\n\n" +
                "- Two of the three came the day after a late dinner\n- One had nothing unusual before it\n\n" +
                "Most of these levels are the app's guesses, so take it as a rough picture."
            val source = Said.Source("Late meals and the gut: a review", "https://example.org/review")
            ClaudeReply.Ok(Said(text, listOf("late meals gut symptoms review"), listOf(source)), "model")
        }
        app.coach.answer()
        app.clock.now = today
        app.messages.say("Log for me: had a coffee at noon")
        app.claude.says { use ->
            use(ToolCall("log_entry", mapOf("words" to "had a coffee at noon")))
            ClaudeReply.Ok(Said("Done, it's in today's list."), "model")
        }
        app.coach.answer()
    }

    @Test
    fun `before anything is said it offers a few questions`() = runBlocking {
        openCoach()
        compose.waitFor("Ask about your record")
        compose.draw("coach-empty-light")
        compose.onNodeWithContentDescription("Send").assertIsNotEnabled()

        compose.onNodeWithText("What came before my bad days?").performClick()
        compose.onNodeWithContentDescription("Send").performClick()
        compose.waitFor("Thinking…")
        compose.waitFor("What came before my bad days?")
        assertEquals("What came before my bad days?", app.messages.all.first().single().text)
        assertEquals("", app.coachModel.text.text.toString())
    }

    @Test
    fun `the weekly note stands out, and offers to tell of the next`() = runBlocking {
        app.entries.save(EntryKind.Free("Quiche with onions"), app.now.minusDays(3))
        app.claude.answers(ClaudeReply.Unusable)
        app.reader.catchUp()
        app.messages.say("Hi")
        app.claude.says("Hello")
        app.coach.answer()
        app.claude.says(
            "A mostly steady week: **gut fine on four days**, meh on one, and two I can't tell.\n\n" +
                "- You slept shorter on Thursday and Friday, and wrote that you were tired both times\n" +
                "- Onions came up twice. One of those evenings was meh, which says little yet\n\n" +
                "If you want to know more about onions, two weeks without them would tell more than another week like this."
        )
        app.rounds.run()
        app.show(compose, isCoachWanted = true)
        compose.waitFor("Weekly note · 14 – 20 Dec")
        compose.onNodeWithText("Notify me when the next one is ready").assertExists()
        compose.draw("weekly-note-light")
    }

    @Test
    fun `an answer comes with what it rests on and what it saved`() = runBlocking {
        talk()
        openCoach()
        compose.waitFor("Done, it's in today's list.")
        compose.onNodeWithText("Yesterday").assertExists()
        compose.draw("coach-light")

        compose.onNodeWithText("What this rests on").performClick()
        compose.waitFor("Days 2026-12-14 to 2026-12-20")
        compose.onNodeWithText("SELECT gut, COUNT(*) FROM days GROUP BY gut").assertExists()
        compose.onNodeWithText("Late meals and the gut: a review").assertExists()
        compose.draw("coach-rests-on-light")

        compose.onNodeWithText("Saved as an entry").performClick()
        compose.waitFor("had a coffee at noon")
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitFor("Done, it's in today's list.")
    }

    @Test
    fun `a note can be read, changed, brought back and talked about`() = runBlocking {
        app.clock.now -= Duration.ofDays(3)
        val onions = app.notes.start("Onions", "## How it looks now\nToo early to say.", Message.By.Coach)!!
        app.clock.now += Duration.ofDays(3)
        app.messages.say("Onions were fine again")
        val body = "## How it looks now\nGoing without trouble so far: gut was bad on **1 of 13** days with a level " +
            "(2 unknown), against 2 of 13 before.\n\n## What this rests on\nThe diary alone.\n\n" +
            "## Day by day\n- 2026-12-21: A burger eaten out, and a fine day after it."
        app.claude.says { use ->
            use(ToolCall("read_note", mapOf("title" to "Onions")))
            use(ToolCall("write_note", mapOf("title" to "Onions", "body" to body)))
            ClaudeReply.Ok(Said("Good to hear."), "model")
        }
        app.coach.answer()
        app.notes.write(Pinned.AboutMe.id, "Magnesium at night. No allergies.", was = "", Message.By.User)
        openCoach()
        compose.waitFor("In the notebook · Onions")
        compose.onNodeWithText("Notebook").performClick()
        compose.waitFor("edited by you")
        compose.draw("notebook-light")

        compose.onNodeWithText("Onions").performClick()
        compose.waitFor("Written by the coach · Today")
        compose.draw("note-light")
        compose.onNodeWithText("History").performClick()
        compose.waitFor("Now")
        compose.onNodeWithText("Written by the coach · Friday", substring = true).performClick()
        compose.waitFor("Bring this back")
        compose.draw("note-history-light")
        compose.onNodeWithText("Bring this back").performClick()
        compose.waitFor("Written by you · Today")

        compose.onNodeWithText("Edit").performClick()
        compose.onNode(hasSetTextAction()).performTextInput(" Or is it?")
        compose.onNodeWithText("Save").performClick()
        compose.waitFor("Too early to say. Or is it?")
        assertEquals(4, app.notes.history(onions).first().size)

        compose.onNodeWithText("Talk about this note").performClick()
        compose.waitFor("Good to hear.")
        assertEquals("About your note “Onions”: ", app.coachModel.text.text.toString())
    }

    @Test
    fun `an edit is not lost, nor what the coach wrote meanwhile`() = runBlocking {
        openCoach()
        compose.onNodeWithText("Notebook").performClick()
        compose.waitFor("About me")
        compose.onNodeWithText("About me").performClick()
        compose.waitFor("Edit")
        compose.onNodeWithText("Edit").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Vitamin D")
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitFor("Discard what you wrote?")
        compose.onNodeWithText("Keep writing").performClick()

        app.notes.write(Pinned.AboutMe.id, "Hives from hazelnuts.", was = "", Message.By.Coach)
        compose.waitFor("Hives from hazelnuts.")
        compose.draw("note-changed-light")
        compose.onNodeWithText("Save").performClick()
        compose.waitFor("Written by you · Today")
        assertEquals(
            listOf("Vitamin D", "Hives from hazelnuts."),
            app.notes.history(Pinned.AboutMe.id).first().map { it.body }
        )

        compose.onNodeWithText("Edit").performClick()
        compose.onNode(hasSetTextAction()).performTextInput(" at noon")
        Espresso.pressBack()
        compose.waitFor("Discard what you wrote?")
        compose.onNodeWithText("Discard").performClick()
        compose.waitFor("Vitamin D")
        assertEquals(2, app.notes.history(Pinned.AboutMe.id).first().size)
    }

    @Test
    fun `a trial is seen where it matters, and can be ended and gone on with`() = runBlocking {
        val today = RippleDay.of(app.now)
        val onions = app.notes.start("Onions", "## How it looks now\nFine so far.", Message.By.Coach)!!
        app.trials.start("Onions back", today - 14, until = today + 2, onions)
        app.trials.start("No coffee after noon", today + 1, until = null, onions)
        app.messages.say("Hi")
        openCoach()
        compose.waitFor("Onions back · Day 15")
        compose.onNodeWithText("Notebook").performClick()
        compose.waitFor("No coffee after noon")
        compose.draw("notebook-trials-light")

        compose.onNodeWithText("Onions back").performClick()
        compose.waitFor("Call off")
        compose.draw("note-trials-light")
        compose.onNodeWithText("Call off").performClick()
        compose.waitFor("Call off “No coffee after noon”?")
        compose.onAllNodesWithText("Call off").onLast().performClick()
        compose.waitForTruth { compose.onAllNodesWithText("Call off").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("End").performClick()
        compose.waitFor("Go on")
        assertEquals(today, app.trials.all.first().single().last)
        compose.onNodeWithText("Go on").performClick()
        compose.waitFor("End")
        assertEquals(null, app.trials.all.first().single().last)
    }

    @Test
    fun `an empty notebook has its two pinned notes`() = runBlocking {
        openCoach(dark = true)
        compose.onNodeWithText("Notebook").performClick()
        compose.waitFor("How I count and judge")
        compose.draw("notebook-empty-dark")
        compose.onNodeWithText("About me").performClick()
        compose.waitFor("Edit")
        compose.onNodeWithText("Edit").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Vitamin D in the morning")
        app.refuseWrites()
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Vitamin D in the morning").assertExists()
        Unit
    }

    @Test
    fun `draws in dark`() = runBlocking {
        talk()
        openCoach(dark = true)
        compose.waitFor("Done, it's in today's list.")
        compose.draw("coach-dark")
    }

    @Test
    fun `it says what it is doing, and why there is no answer yet`() = runBlocking {
        val goOn = CompletableDeferred<Unit>()
        app.claude.says { use ->
            use(ToolCall("run_query", mapOf("sql" to "SELECT 1")))
            goOn.await()
            ClaudeReply.Refused("Web search is not enabled for this organization.")
        }
        app.unanswered.value = Unread.NoKey
        openCoach()
        compose.waitFor("Ask about your record")
        compose.onNode(hasSetTextAction()).performTextInput("Hello?")
        compose.onNodeWithContentDescription("Send").performClick()
        compose.waitFor("Add a Claude key in Settings to get an answer")
        app.unanswered.value = Unread.Offline
        compose.waitFor("Will be answered once there is a connection")

        val answering = launch(Dispatchers.IO) { app.coach.answer() }
        compose.waitFor("Thinking…")
        goOn.complete(Unit)
        answering.join()
        compose.waitFor("The coach could not answer this.")
        compose.onNodeWithText("Claude’s reason: Web search is not enabled for this organization.").assertExists()
        compose.draw("coach-failed-light")
        compose.onNodeWithText("Try again").performClick()
        compose.waitForTruth { runBlocking { app.messages.all.first().single().state } == Message.State.Waiting }
    }

    @Test
    fun `words that can't be sent come back`() = runBlocking {
        app.entries.save(EntryKind.Free("toast"), app.now)
        openCoach()
        compose.waitFor("Ask about your record")
        app.refuseWrites()
        compose.onNode(hasSetTextAction()).performTextInput("Hello?")
        compose.onNodeWithContentDescription("Send").performClick()
        compose.waitForTruth { app.coachModel.text.text.toString() == "Hello?" }
    }
}
