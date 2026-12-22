package app.ripple.reading

import app.ripple.claude.ClaudeApi
import app.ripple.claude.ClaudeReply
import app.ripple.claude.KeyState
import app.ripple.claude.testKeys
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.FoodName
import app.ripple.core.ReadingStatus
import app.ripple.core.TimeFrom
import app.ripple.data.AiCalls
import app.ripple.data.TestClock
import app.ripple.data.inMemoryDatabase
import java.io.File
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What to look for in the reply to [words]. All made up. */
private class Example(val words: String, val expect: String)

private val EXAMPLES = listOf(
    Example("flat white and a pastry", "a meal; milk in the coffee; no portion; pastry is wheat"),
    Example("lentil soup at the café, no garlic, had about half", "eaten out; small; garlic only under leftOut"),
    Example("Bloated since lunch, quite bad", "no meal; gut, moderate or severe, since about 13:00"),
    Example("pasta with pesto last night, slept badly", "a meal and a sleep symptom; one time for the entry"),
    Example("lots of energy today", "energy, good"),
    Example("bringing onions back tomorrow", "no meal and no symptom; no time"),
    Example("skipped the magnesium", "no meal and no symptom"),
    Example("toast at 8 this morning, onions fried in butter", "08:00; onion under its known name; lactose for butter"),
    Example("woke up at 4 and couldn't get back to sleep", "sleep; not a time in the future"),
    Example("starter was bruschetta, then risotto, then sorbet", "one meal; a few likely guesses, marked maybe"),
    Example("yesterday was meh", "overall, mild; the time is yesterday")
)

/**
 * Has the real Claude read a few entries and writes down what it says, to be read by a person before and after a change
 * to the prompt. It checks nothing, and is skipped unless there is a key: see docs/development.md.
 */
@RunWith(RobolectricTestRunner::class)
class ReadingExamples {
    @Test
    fun `read the examples`() = runBlocking {
        val key = System.getenv("RIPPLE_CLAUDE_KEY")
        assumeNotNull(key)
        val database = inMemoryDatabase()
        val written = OffsetDateTime.parse("2026-12-21T15:00:00+01:00")
        val keys = testKeys().apply { set(key!!) }
        val calls = AiCalls(database, TestClock(written.toInstant()))
        val claude = ClaudeApi(keys, calls)
        val replies = EXAMPLES.map { example ->
            val entry = Entry(
                EntryId(1),
                written,
                TimeFrom.Saved,
                written.toInstant(),
                ReadingStatus.Pending,
                EntryKind.Free(example.words)
            )
            val reply = claude.ask(
                readingRequest(entry, photos = emptyList(), listOf("onion", "butter").map(FoodName::of))
            )
            assertEquals("the key works", KeyState.Working, keys.state.value)
            val said = (reply as? ClaudeReply.Ok)?.answer ?: reply.toString()
            "## ${example.words}\n\nExpected: ${example.expect}\n\n```json\n$said\n```\n"
        }
        val cost = calls.costSince(Instant.EPOCH).first().values.sum() / 1e6
        File("build/reading-examples.md").writeText(
            "# Prompt version $PROMPT_VERSION, $cost dollars\n\n${replies.joinToString("\n")}"
        )
        database.close()
    }
}
