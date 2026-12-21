package app.ripple.data

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.EntryKind
import app.ripple.core.Level
import app.ripple.core.ReadingStatus
import app.ripple.core.RippleDay
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EntriesTest {
    private val database = Room.inMemoryDatabaseBuilder<RippleDatabase>(
        ApplicationProvider.getApplicationContext<Context>()
    )
        .setDriver(AndroidSQLiteDriver())
        .build()
    private val now = Instant.parse("2026-12-21T14:00:00Z")
    private val entries = Entries(database, Clock.fixed(now, ZoneOffset.UTC))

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
    fun `a day runs from two to two by each entry's own offset`() = runBlocking {
        save("too early", "2026-12-21T01:59:59+01:00")
        save("first", "2026-12-21T02:00:00+01:00")
        save("in Auckland", "2026-12-21T03:00:00+13:00")
        save("in Honolulu", "2026-12-22T01:30:00-10:00")
        save("too late", "2026-12-22T02:00:00+01:00")

        val texts = entries.on(day("2026-12-21")).first().map { (it.kind as EntryKind.Free).text }

        assertEquals(setOf("first", "in Auckland", "in Honolulu"), texts.toSet())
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

        val rows = database.entryDao().between(0, Long.MAX_VALUE).first().map { it.entry }.sortedBy { it.id }
        assertEquals(words.values.toList(), rows.map { listOf(it.kind, it.status, it.tapAxis, it.tapLevel) })

        // Nothing marks an entry failed yet, so put that word in by hand.
        database.entryDao().insert(rows.first().copy(id = 0, status = "failed"))
        val statuses = entries.on(day("2026-12-21")).first().map { it.status }
        assertEquals(ReadingStatus.entries.toSet(), statuses.toSet())
    }

    private suspend fun save(text: String, time: String) = entries.save(EntryKind.Free(text), at(time))

    private fun at(time: String) = OffsetDateTime.parse(time)

    private fun day(date: String) = RippleDay(LocalDate.parse(date))
}
