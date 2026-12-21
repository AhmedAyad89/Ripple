package app.ripple.reading

import app.ripple.claude.ClaudeReply
import app.ripple.claude.ClaudeRequest
import app.ripple.core.Axis
import app.ripple.core.Change
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.FoodName
import app.ripple.core.Ingredient
import app.ripple.core.Meal
import app.ripple.core.Portion
import app.ripple.core.Reading
import app.ripple.core.ReadingStatus
import app.ripple.core.Severity
import app.ripple.core.Symptom
import app.ripple.core.TimeFrom
import app.ripple.data.CallPurpose
import app.ripple.data.Entries
import app.ripple.data.Photos
import app.ripple.data.Readings
import app.ripple.data.TestClock
import app.ripple.data.inMemoryDatabase
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderTest {
    @get:Rule val folder = TemporaryFolder()
    private val database = inMemoryDatabase()

    /** 15:00 where the user is. */
    private val clock = TestClock(Instant.parse("2026-12-21T14:00:00Z"))
    private val now = OffsetDateTime.parse("2026-12-21T15:00:00+01:00")
    private val entries = Entries(database, clock, wake = {})
    private val readings = Readings(database, clock)
    private val claude = FakeClaude()
    private val reader by lazy { Reader(claude, readings, Photos(folder.root)) }

    private val soup = """
        {"title":"Lentil soup, bloated","occurredAt":"2026-12-21T13:00",
         "meal":{"name":"Lentil soup","eatenOut":true,"portion":"large","ingredients":[
           {"name":"Red lentils","food":"Red lentil","tags":["Pulses (GOS)"],"maybe":false},
           {"name":"Carrot","food":"carrot","tags":[],"maybe":true}],"leftOut":["Garlic"]},
         "symptoms":[{"name":"Bloating","axis":"gut","severity":"mild","startedAt":"2026-12-21T14:30"}]}
    """
    private val receipt = """{"title":"Parking receipt","occurredAt":null,"meal":null,"symptoms":[]}"""

    @After
    fun close() = database.close()

    @Test
    fun `an entry becomes a meal and symptoms, at the time its words tell`() = runBlocking {
        folder.newFile("a.jpg").writeBytes(byteArrayOf(1, 2, 3))
        val id = save("lentil soup at one, large, no garlic", "a.jpg", "gone.jpg")
        claude.answers(soup)

        assertEquals(ReadOutcome.Done, reader.catchUp())

        val meal = Meal(
            "Lentil soup",
            eatenOut = true,
            Portion.Large,
            listOf(
                Ingredient("Red lentils", FoodName.of("red lentil"), listOf("Pulses (GOS)")),
                Ingredient("Carrot", FoodName.of("carrot"), emptyList(), maybe = true)
            ),
            leftOut = listOf("Garlic")
        )
        val symptom = Symptom("Bloating", Axis.Gut, Severity.Mild, now.withHour(14).withMinute(30))
        val entry = entry(id)
        assertEquals(Reading("Lentil soup, bloated", meal, listOf(symptom)), entry.reading)
        assertEquals(now.withHour(13) to TimeFrom.Words, entry.occurredAt to entry.timeFrom)

        val asked = claude.asked.single()
        assertArrayEquals(byteArrayOf(1, 2, 3), (asked.content.first() as ClaudeRequest.Photo).jpeg)
        assertEquals(
            "Written: 2026-12-21T15:00 (Monday)\nPhotos: 1\nWords: lentil soup at one, large, no garlic",
            asked.words
        )
        assertEquals("no foods are known yet", 1, asked.instructions.size)
    }

    @Test
    fun `an entry with no food and no symptom is fine`() = runBlocking {
        folder.newFile("receipt.jpg").writeBytes(byteArrayOf(1))
        val id = save("", "receipt.jpg")
        claude.answers(receipt)
        reader.catchUp()
        assertEquals(Reading("Parking receipt", null, emptyList()), entry(id).reading)
        assertEquals(now to TimeFrom.Saved, entry(id).occurredAt to entry(id).timeFrom)
    }

    @Test
    fun `a correction in words has everything read again, taps included`() = runBlocking {
        val id = save("lentil soup")
        claude.answers(soup)
        reader.catchUp()
        entries.correct(id, Change.RemoveIngredient("Carrot", FoodName.of("carrot")))
        entries.correct(id, Change.Time(now.withHour(12)))
        assertTrue("taps alone don't need Claude", readings.pending().isEmpty())
        clock.now += java.time.Duration.ofHours(1)
        entries.correct(id, Change.Words("with cream"))
        claude.answers(soup)
        reader.catchUp()

        val asked = claude.asked.last()
        assertEquals(
            """
            Written: 2026-12-21T15:00 (Monday)
            Happened, set by tapping: 2026-12-21T12:00 (Monday)
            Words: lentil soup

            Corrections:
            - 2026-12-21T15:00 (Monday), by tapping: "Carrot" was not in it
            - 2026-12-21T16:00 (Monday), in words: with cream
            """.trimIndent(),
            asked.words
        )
        assertEquals("Known foods:\nred lentil\ncarrot", asked.instructions[1])
        assertEquals("the tap wins over the words", now.withHour(12), entry(id).occurredAt)
        assertTrue(entry(id).reading!!.meal!!.ingredients.single { it.name == "Carrot" }.removed)
    }

    @Test
    fun `a time that can't be right is left out`() = runBlocking {
        listOf("2026-12-21T19:30", "yesterday").forEach { time ->
            val id = save("onions tonight")
            claude.answers(receipt.replace("null,\"meal", "\"$time\",\"meal"))
            reader.catchUp()
            assertEquals(now to TimeFrom.Saved, entry(id).occurredAt to entry(id).timeFrom)
        }
    }

    @Test
    fun `what waits is read newest first, and an entry logged meanwhile gets its turn`() = runBlocking {
        val first = save("first")
        val second = save("second")
        claude.answers(receipt) { save("third") }
        claude.answers(receipt)
        claude.answers(receipt)
        assertEquals(ReadOutcome.Done, reader.catchUp())
        assertEquals(listOf("second", "third", "first"), claude.asked.map { it.words.substringAfter("Words: ") })
        assertEquals(listOf(ReadingStatus.Ready, ReadingStatus.Ready), listOf(first, second).map { entry(it).status })
    }

    @Test
    fun `an entry corrected while it was read is read again`() = runBlocking {
        val id = save("soup")
        claude.answers(soup) { entries.correct(id, Change.Words("and a coffee")) }
        claude.answers(receipt)
        reader.catchUp()
        assertEquals("Parking receipt", entry(id).reading?.title)
    }

    @Test
    fun `replies that are no use fail only their own entry`() = runBlocking {
        val good = save("good")
        val odd = save("odd")
        val declined = save("declined")
        claude.answers(ClaudeReply.Unusable)
        claude.answers(soup.replace("\"gut\"", "\"feet\""))
        claude.answers(receipt)
        assertEquals(ReadOutcome.Done, reader.catchUp())
        assertEquals(
            listOf(ReadingStatus.Failed, ReadingStatus.Failed, ReadingStatus.Ready),
            listOf(declined, odd, good).map { entry(it).status }
        )
        assertNull(entry(odd).reading)
    }

    @Test
    fun `an entry that was only a photo fails when the photo is gone`() = runBlocking {
        val id = save("", "gone.jpg")
        assertEquals(ReadOutcome.Done, reader.catchUp())
        assertEquals(ReadingStatus.Failed, entry(id).status)
        assertEquals(0, claude.asked.size)
    }

    @Test
    fun `trouble that passes leaves entries waiting`() = runBlocking {
        val older = save("older")
        val newer = save("newer")
        claude.answers(ClaudeReply.Offline)
        assertEquals(ReadOutcome.Offline, reader.catchUp())
        claude.answers(ClaudeReply.KeyTrouble)
        assertEquals(ReadOutcome.KeyTrouble, reader.catchUp())
        assertEquals(listOf(newer, older), readings.pending().map { it.id })

        claude.answers(ClaudeReply.Busy)
        claude.answers(receipt)
        assertEquals(ReadOutcome.Busy, reader.catchUp())
        assertEquals("the others still get their turn", listOf(newer), readings.pending().map { it.id })
    }

    @Test
    fun `a food added by tap gets its tags`() = runBlocking {
        val id = save("lentil soup")
        claude.answers(soup)
        reader.catchUp()
        entries.correct(id, Change.HasIngredient("Oat milk"))
        claude.answers("""{"foods":[{"food":"Oat milk","tags":["Wheat and grains"]},{"food":"beer","tags":[]}]}""")
        reader.catchUp()

        assertEquals(CallPurpose.Tagging, claude.asked.last().purpose)
        assertEquals("oat milk", claude.asked.last().words)
        assertEquals(listOf("Wheat and grains"), entry(id).reading?.meal?.ingredients?.last()?.tags)
    }

    @Test
    fun `a food is asked about only once, whatever comes back`() = runBlocking {
        val id = save("lentil soup")
        claude.answers(soup)
        reader.catchUp()
        listOf(ClaudeReply.Unusable, ClaudeReply.Ok("""{"foods":[{"food":"beer","tags":[]}]}""", "model")).forEach {
            entries.correct(id, Change.HasIngredient("Food ${claude.asked.size}"))
            claude.answers(it)
            reader.catchUp()
            reader.catchUp()
        }
        assertEquals(3, claude.asked.size)
    }

    private suspend fun save(text: String, vararg photos: String) =
        entries.save(EntryKind.Free(text, photos.toList()), now)

    private suspend fun entry(id: EntryId) = entries.watch(id).first()!!
}
