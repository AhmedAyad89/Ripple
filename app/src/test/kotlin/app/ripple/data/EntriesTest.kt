package app.ripple.data

import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.FoodName
import app.ripple.core.Level
import app.ripple.core.Meal
import app.ripple.core.Portion
import app.ripple.core.Reading
import app.ripple.core.ReadingStatus
import app.ripple.core.RippleDay
import app.ripple.core.Severity
import app.ripple.core.TimeFrom
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EntriesTest {
    private val database = inMemoryDatabase()
    private val now = Instant.parse("2026-12-21T14:00:00Z")
    private var wakes = 0
    private val entries = Entries(database, TestClock(now), wake = { wakes++ })
    private val readings = Readings(database, TestClock(now))

    @After
    fun close() = database.close()

    @Test
    fun `every kind comes back as it was saved, newest first`() = runBlocking {
        val soup = EntryKind.Free("Lentil soup", listOf("b.jpg", "a.jpg"))
        val bowel = EntryKind.BowelMovement(BristolForm(4), urgent = true)
        val tap = EntryKind.DayTap(Axis.Gut, Level.Meh)
        val id = entries.save(soup, at("2026-12-21T13:05:00+01:00"))
        entries.save(tap, at("2026-12-21T21:00:00+01:00"))
        entries.save(bowel, at("2026-12-21T10:40:00+01:00"))

        val saved = entries.on(day("2026-12-21")).first()

        assertEquals(listOf(tap, soup, bowel), saved.map { it.kind })
        assertEquals(listOf(ReadingStatus.Ready, ReadingStatus.Pending, ReadingStatus.Ready), saved.map { it.status })
        assertEquals(id, saved[1].id)
        assertEquals(at("2026-12-21T13:05:00+01:00"), saved[1].occurredAt)
        assertEquals(now, saved[1].createdAt)
    }

    @Test
    fun `a photo belongs to its entry, also once that is deleted`() = runBlocking {
        val id = entries.save(EntryKind.Free("soup", listOf("soup.jpg")), at("2026-12-21T13:05:00+01:00"))
        entries.delete(id)
        assertEquals(listOf(true, false), listOf("soup.jpg", "other.jpg").map { entries.hasPhoto(it) })
    }

    @Test
    fun `a day runs from two to two by each entry's own offset`() = runBlocking {
        save("too early", "2026-12-21T01:59:59+01:00")
        save("first", "2026-12-21T02:00:00+01:00")
        save("in Auckland", "2026-12-21T03:00:00+13:00")
        save("in Honolulu", "2026-12-22T01:30:00-10:00")
        save("too late", "2026-12-22T02:00:00+01:00")

        val texts = entries.on(day("2026-12-21")).first().map { (it.kind as EntryKind.Free).text }

        assertEquals(setOf("first", "in Auckland", "in Honolulu"), texts.toSet())
    }

    @Test
    fun `the day in SQL is the day in code`() = runBlocking {
        val offsets = listOf("-10:00", "-03:30", "Z", "+01:00", "+05:45", "+14:00")
        val times = listOf("00:00:00", "01:59:59.999", "02:00:00", "12:00:00", "23:59:59")
        // Two ends of a year, a leap day and the night the clocks change.
        val dates = listOf("2026-12-31", "2027-01-01", "2028-02-29", "2028-03-01", "2026-10-25")
        for (date in dates) {
            for (time in times) for (offset in offsets) save("$date $time $offset", "${date}T$time$offset")
        }

        val rows = database.entryDao().between("2000-01-01", "2100-01-01").first()
        assertEquals(dates.size * times.size * offsets.size, rows.size)
        rows.forEach { assertEquals(it.entry.text, it.toEntry().day.toString(), it.entry.day) }
    }

    /** Saved rows hold these words for good. If this fails, migrate the old rows or undo the rename. */
    @Test
    fun `the stored words stay the same, and are read back`() = runBlocking {
        val time = at("2026-12-21T12:00:00+01:00")
        val words = mapOf(
            EntryKind.Free("Soup") to listOf("free", "pending", null, null),
            EntryKind.BowelMovement(BristolForm(4), urgent = false) to listOf("bowel", "ready", null, null),
            EntryKind.DayTap(Axis.Overall, Level.Fine) to listOf("day_tap", "ready", "overall", "fine"),
            EntryKind.DayTap(Axis.Gut, Level.Meh) to listOf("day_tap", "ready", "gut", "meh"),
            EntryKind.DayTap(Axis.Sleep, Level.Bad) to listOf("day_tap", "ready", "sleep", "bad"),
            EntryKind.DayTap(Axis.Energy, Level.Fine) to listOf("day_tap", "ready", "energy", "fine")
        )
        words.keys.forEach { entries.save(it, time) }

        val rows = database.entryDao().between("2026-12-21", "2026-12-21").first().map { it.entry }.sortedBy { it.id }
        assertEquals(words.values.toList(), rows.map { listOf(it.kind, it.status, it.tapAxis, it.tapLevel) })

        readings.fail(entries.on(day("2026-12-21")).first().first { it.kind is EntryKind.Free })
        val statuses = entries.on(day("2026-12-21")).first().map { it.status }
        assertEquals(setOf(ReadingStatus.Failed, ReadingStatus.Ready), statuses.toSet())
    }

    @Test
    fun `the words for what was read and what it cost stay the same too`() {
        assertEquals(listOf("small", "medium", "large"), Portion.entries.map { it.stored })
        assertEquals(listOf("good", "mild", "moderate", "severe"), Severity.entries.map { it.stored })
        assertEquals(listOf("overall", "gut", "sleep", "energy"), Axis.entries.map { it.stored })
        assertEquals(listOf("pending", "ready", "failed"), ReadingStatus.entries.map { it.stored })
        assertEquals(
            listOf("reading", "tagging", "conversation", "dailylook", "weeklyreview"),
            CallPurpose.entries.map { it.stored }
        )
        assertEquals(listOf("user", "coach"), Message.By.entries.map { it.stored })
        assertEquals(listOf("said", "waiting", "failed"), Message.State.entries.map { it.stored })
    }

    /** Like the test above, for the corrections. */
    @Test
    fun `the stored corrections stay the same, and are read back`() = runBlocking {
        val id = save("Soup", "2026-12-21T12:00:00+01:00")
        val stored = mapOf(
            Change.Words("with cream") to ("words" to """{"text":"with cream"}"""),
            Change.Time(at("2026-12-21T11:00:00+01:00")) to ("time" to "{}"),
            Change.Rename("Broth") to ("rename" to """{"name":"Broth"}"""),
            Change.SetEatenOut(true) to ("eaten_out" to """{"eatenOut":true}"""),
            Change.SetPortion(Portion.Large) to ("portion" to """{"portion":"large"}"""),
            Change.SetPortion(null) to ("portion" to "{}"),
            Change.RemoveIngredient("Onions", FoodName.of("onion")) to
                ("remove_ingredient" to """{"name":"Onions","food":"onion"}"""),
            Change.HasIngredient("Cumin") to ("has_ingredient" to """{"name":"Cumin","food":"cumin"}""")
        )
        stored.keys.forEach { entries.correct(id, it) }

        val rows = database.entryDao().get(id.value)!!.edits.sortedBy { it.id }
        assertEquals(stored.values.toList(), rows.map { it.type to it.payload })
        assertEquals(stored.keys.toList(), entry(id).corrections.map { it.change })
    }

    @Test
    fun `the time in effect is the tapped one, then the one in the words, then the one first saved`() = runBlocking {
        val id = save("Dinner last night", "2026-12-21T09:00:00+01:00")
        assertEquals(TimeFrom.Saved, entry(id).timeFrom)

        read(id, at("2026-12-20T19:30:00+01:00"))
        assertEquals(at("2026-12-20T19:30:00+01:00") to TimeFrom.Words, entry(id).time)
        assertEquals(listOf(id), entries.on(day("2026-12-20")).first().map { it.id })
        assertEquals(emptyList<Entry>(), entries.on(day("2026-12-21")).first())

        entries.correct(id, Change.Time(at("2026-12-20T20:15:00+01:00")))
        entries.correct(id, Change.Time(at("2026-12-20T20:30:00+02:00")))
        assertEquals(at("2026-12-20T20:30:00+02:00") to TimeFrom.Tapped, entry(id).time)

        entries.correct(id, Change.Words("no, it was at six"))
        read(id, at("2026-12-20T18:00:00+01:00"))
        assertEquals(at("2026-12-20T20:30:00+02:00") to TimeFrom.Tapped, entry(id).time)
    }

    @Test
    fun `a time tapped while composing beats the words`() = runBlocking {
        val saved = at("2026-12-21T08:00:00+01:00")
        val id = entries.save(EntryKind.Free("Breakfast at nine"), saved, timeTapped = true)
        read(id, at("2026-12-21T09:00:00+01:00"))
        assertEquals(saved to TimeFrom.Tapped, entry(id).time)
    }

    @Test
    fun `a day has one live tap for each axis`() = runBlocking {
        entries.save(EntryKind.DayTap(Axis.Gut, Level.Bad), at("2026-12-20T22:00:00+01:00"))
        entries.save(EntryKind.DayTap(Axis.Gut, Level.Meh), at("2026-12-21T12:00:00+01:00"))
        entries.save(EntryKind.DayTap(Axis.Energy, Level.Fine), at("2026-12-21T12:00:00+01:00"))
        // Half past one at night still belongs to the 21st.
        entries.save(EntryKind.DayTap(Axis.Gut, Level.Fine), at("2026-12-22T01:30:00+01:00"))

        suspend fun taps(date: String) = entries.on(day(date)).first().map { it.kind }
        val gut = EntryKind.DayTap(Axis.Gut, Level.Fine)
        val energy = EntryKind.DayTap(Axis.Energy, Level.Fine)
        assertEquals(listOf(gut, energy), taps("2026-12-21"))
        assertEquals(listOf(EntryKind.DayTap(Axis.Gut, Level.Bad)), taps("2026-12-20"))

        entries.clearDayTap(Axis.Gut, day("2026-12-21"))
        assertEquals(listOf(energy), taps("2026-12-21"))
    }

    @Test
    fun `a level is set for any day, changed, and cleared by the same tap`() = runBlocking {
        val clock = TestClock(now, ZoneId.of("Europe/Berlin"))
        val entries = Entries(database, clock, wake = {})
        val today = RippleDay.of(OffsetDateTime.now(clock))
        // In July the clocks were an hour ahead.
        for ((day, at) in listOf(
            today to OffsetDateTime.now(clock),
            today - 1 to (today - 1).date.atTime(12, 0).atOffset(ZoneOffset.ofHours(1)),
            day("2026-07-01") to at("2026-07-01T12:00:00+02:00")
        )) {
            entries.tapLevel(day, Axis.Gut, Level.Bad)
            entries.tapLevel(day, Axis.Gut, Level.Meh)
            val tap = entries.on(day).first().single()
            assertEquals(EntryKind.DayTap(Axis.Gut, Level.Meh) to at, tap.kind to tap.occurredAt)
            entries.tapLevel(day, Axis.Gut, Level.Meh)
            assertEquals(emptyList<Entry>(), entries.on(day).first())
        }
    }

    @Test
    fun `a deleted entry is gone from every list, but its row stays`() = runBlocking {
        val id = save("Soup", "2026-12-21T12:00:00+01:00")
        entries.delete(id)

        assertNull(entries.watch(id).first())
        assertEquals(emptyList<Entry>(), entries.on(day("2026-12-21")).first())
        assertEquals(emptyList<Entry>(), readings.pending())
        assertEquals(1, database.count("entry"))
    }

    @Test
    fun `only something to read wakes the reader`() = runBlocking {
        entries.save(EntryKind.BowelMovement(BristolForm(4), urgent = false), at("2026-12-21T10:40:00+01:00"))
        assertEquals(0, wakes)
        val id = save("Soup", "2026-12-21T12:00:00+01:00")
        assertEquals(1, wakes)
        read(id, occurredAt = null)

        entries.correct(id, Change.SetEatenOut(true))
        entries.correct(id, Change.Time(at("2026-12-21T11:00:00+01:00")))
        assertEquals(1, wakes)
        assertEquals(ReadingStatus.Ready, entry(id).status)

        entries.correct(id, Change.HasIngredient("Cumin"))
        assertEquals("a food nobody has tagged", 2, wakes)
        entries.correct(id, Change.Words("with cream"))
        assertEquals(3, wakes)
        assertEquals(ReadingStatus.Pending, entry(id).status)
    }

    @Test
    fun `the usual form is the one logged most often lately`() = runBlocking {
        assertNull(entries.usualBristolForm())
        listOf(3, 4, 4, 5).forEach {
            entries.save(EntryKind.BowelMovement(BristolForm(it), urgent = false), at("2026-12-21T10:40:00+01:00"))
        }
        assertEquals(BristolForm(4), entries.usualBristolForm())
    }

    private val Entry.time get() = occurredAt to timeFrom

    private suspend fun entry(id: EntryId) = entries.watch(id).first()!!

    private suspend fun read(id: EntryId, occurredAt: OffsetDateTime?) {
        val meal = Meal("Soup", eatenOut = false, portion = null, ingredients = emptyList())
        readings.store(entry(id), Reading("Soup", meal, emptyList()), occurredAt, "{}", "model", promptVersion = 1)
    }

    private suspend fun save(text: String, time: String) = entries.save(EntryKind.Free(text), at(time))

    private fun at(time: String) = OffsetDateTime.parse(time)

    private fun day(date: String) = RippleDay(LocalDate.parse(date))
}
