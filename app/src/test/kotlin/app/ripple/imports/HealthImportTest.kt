package app.ripple.imports

import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.RippleDay
import app.ripple.data.HealthEvents
import app.ripple.data.RippleDatabase
import app.ripple.data.TestClock
import app.ripple.data.count
import app.ripple.data.inMemoryDatabase
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HealthImportTest {
    private val database = inMemoryDatabase()
    private val events = HealthEvents(database)
    private val source = FakeHealth()
    private val clock = TestClock(Instant.parse("2026-12-21T08:00:00Z"))
    private val import = HealthImport(source, events, clock)

    private val monday = night("monday", "2026-12-20T23:30+01:00", "2026-12-21T06:50+01:00")
    private val run = workout("run", "2026-12-19T18:00+01:00", 40, "Running")

    @After
    fun close() = database.close()

    private suspend fun kept() = events.sessions(
        RippleDay(LocalDate.parse("2026-01-01")),
        RippleDay(LocalDate.parse("2027-12-31"))
    ).first().map { it.externalId }

    @Test
    fun `nothing is read before the user allows it`() = runBlocking {
        source.write(monday)
        assertTrue(import.sync())
        assertEquals(emptyList<String>(), kept())
        assertEquals(null, events.sync.first())
    }

    @Test
    fun `the first time reads three months, then only what is new`() = runBlocking {
        source.allowed = "Sleep"
        source.write(run)
        source.write(monday)
        source.write(workout("older", "2026-08-01T18:00+01:00", 40, "Running"))
        assertTrue(import.sync())
        assertEquals(listOf("run", "monday"), kept())
        assertEquals(
            clock.now - Duration.ofDays(90) to clock.now,
            source.reads.first().first to source.reads.last().second
        )
        source.reads.zipWithNext { one, next ->
            assertEquals("a night on the border is whole in one", one.second - Duration.ofDays(1), next.first)
        }

        source.reads.clear()
        clock.now += Duration.ofDays(1)
        source.write(night("tuesday", "2026-12-21T23:00+01:00", "2026-12-22T07:00+01:00"))
        source.write(monday.copy(data = HealthData.Sleep(awakeMinutes = 12)))
        source.delete("run")
        assertTrue(import.sync())
        assertEquals(listOf("monday", "tuesday"), kept())
        assertEquals(emptyList<Any>(), source.reads)
        assertEquals(clock.now, events.sync.first()!!.at)
        val day = RippleDay(LocalDate.parse("2026-12-21"))
        assertEquals(HealthData.Sleep(awakeMinutes = 12), events.sessions(day, day).first().single().data)
    }

    @Test
    fun `after a long time away it reads again, and drops nothing`() = runBlocking {
        source.allowed = "Sleep"
        source.write(monday)
        import.sync()
        source.lose("monday")
        source.forget()
        source.write(workout("january", "2027-01-20T18:00+01:00", 40, "Running"))
        source.reads.clear()
        clock.now += Duration.ofDays(40)

        assertTrue(import.sync())
        assertEquals(listOf("monday", "january"), kept())
        assertEquals(clock.now - Duration.ofDays(90), source.reads.first().first)
    }

    @Test
    fun `once more kinds may be read, their past is read too`() = runBlocking {
        source.allowed = "Sleep"
        import.sync()
        source.reads.clear()
        source.allowed = "Sleep,Steps"
        import.sync()
        assertEquals(clock.now - Duration.ofDays(90), source.reads.first().first)
        source.reads.clear()
        import.sync()
        assertEquals(emptyList<Any>(), source.reads)
    }

    @Test
    fun `a read that breaks off is done again`() = runBlocking {
        source.allowed = "Sleep"
        source.write(monday)
        source.trouble = IOException("Busy")
        assertFalse(import.sync())
        assertEquals(null, events.sync.first())
        assertTrue(import.sync())
        assertEquals(listOf("monday"), kept())
    }

    @Test
    fun `a first read that breaks off halfway starts over`() = runBlocking {
        source.allowed = "Sleep"
        source.write(monday)
        source.write(workout("september", "2026-09-26T18:00+01:00", 40, "Running"))
        source.duringRead = { if (source.reads.size == 4) throw IOException("Ripple was closed") }
        assertFalse(import.sync())
        assertEquals(null, events.sync.first())
        assertTrue(import.sync())
        assertEquals(listOf("september", "monday"), kept())
    }

    /** The night was deleted, and written again with another start, since the last sync. */
    private suspend fun aNightReplaced() {
        source.allowed = "Sleep"
        source.write(monday)
        import.sync()
        source.delete("monday")
        source.write(night("corrected", "2026-12-21T00:30+01:00", "2026-12-21T06:50+01:00"))
        source.reads.clear()
    }

    @Test
    fun `when Health Connect is busy, the changes wait for the next time`() = runBlocking {
        aNightReplaced()
        val before = events.sync.first()
        source.trouble = IllegalStateException("Rate limit exceeded")
        assertFalse(import.sync())
        assertEquals(before, events.sync.first())
        assertTrue(import.sync())
        assertEquals(listOf("corrected"), kept())
        assertEquals("nothing had to be read again", emptyList<Any>(), source.reads)
    }

    @Test
    fun `changes that can't be followed for more than a week are given up, and all is read again`() = runBlocking {
        aNightReplaced()
        clock.now += Duration.ofDays(8)
        source.trouble = IllegalStateException("Token too old")
        assertTrue(import.sync())
        assertEquals(listOf("corrected"), kept())
        assertEquals(clock.now, events.sync.first()!!.at)
    }

    @Test
    fun `a deletion still counts when more kinds may be read by then`() = runBlocking {
        source.allowed = "Sleep"
        source.write(monday)
        import.sync()
        source.delete("monday")
        source.allowed = "Sleep,Steps"
        assertTrue(import.sync())
        assertEquals(emptyList<String>(), kept())
    }

    @Test
    fun `a kind that may no longer be read stays as it is`() = runBlocking {
        source.allowed = "Sleep,Steps"
        source.write(monday)
        source.write(steps("steps", "2026-12-20T18:00+01:00", 60, 4_000))
        import.sync()
        source.allowed = "Sleep"
        // The old token asks for steps too.
        source.trouble = SecurityException("Not allowed")
        assertTrue(import.sync())
        assertEquals("Sleep", events.sync.first()!!.types)
        assertEquals(2, database.count("health_event"))
    }

    @Test
    fun `half a year away leaves no gap`() = runBlocking {
        source.allowed = "Sleep"
        import.sync()
        source.write(workout("january", "2026-12-28T18:00+01:00", 40, "Running"))
        source.forget()
        clock.now += Duration.ofDays(200)
        assertTrue(import.sync())
        assertEquals(listOf("january"), kept())
    }

    @Test
    fun `records that come back under another id take the place of the old ones`() = runBlocking {
        source.allowed = "Sleep,Steps"
        // One week ends and the next begins at 09:00 on the 8th.
        val border = night("border", "2026-12-07T23:30+01:00", "2026-12-08T09:30+01:00")
        val walk = steps("walk", "2026-12-20T18:00+01:00", 60, 4_000)
        listOf(monday, border, walk).forEach(source::write)
        import.sync()
        assertTrue("it lies across a border", source.reads.any { it.first + Duration.ofDays(1) in border.span })

        listOf(monday, border, walk).forEach {
            source.lose(it.externalId)
            source.write(it.copy(externalId = "new ${it.externalId}", end = it.end.minusMinutes(20)))
        }
        source.forget()
        assertTrue(import.sync())
        assertEquals(listOf("new border", "new monday"), kept())
        assertEquals("steps don't double", 3, database.count("health_event"))
    }

    private val HealthEvent.span get() = start.toInstant()..end.toInstant()

    @Test
    fun `an empty Health Connect takes nothing away`() = runBlocking {
        source.allowed = "Sleep"
        val before = workout("before", "2026-09-20T18:00+01:00", 40, "Running")
        events.keep(listOf(before))
        source.write(monday)
        source.write(run)
        import.sync()
        source.lose("monday")
        source.lose("run")
        // Not a stand-in for the one before, which was not read.
        source.write(before.copy(externalId = "same again"))
        source.forget()
        assertTrue(import.sync())
        assertEquals(listOf("before", "run", "monday"), kept())
    }

    @Test
    fun `what is written while the past is read comes with the next changes`() = runBlocking {
        source.allowed = "Sleep"
        source.write(monday)
        source.duringRead = { if (source.reads.last().second == clock.now) source.write(run) }
        import.sync()
        assertEquals(listOf("monday"), kept())
        source.duringRead = {}
        import.sync()
        assertEquals(listOf("run", "monday"), kept())
    }

    @Test
    fun `two at once read only once`() = runBlocking {
        source.allowed = "Sleep"
        awaitAll(async { import.sync() }, async { import.sync() })
        assertEquals(source.reads.distinct(), source.reads)
    }

    @Test
    fun `changes that could not be kept are asked for again`() = runBlocking {
        source.allowed = "Sleep"
        import.sync()
        val before = events.sync.first()
        source.write(monday)
        database.sql("CREATE TRIGGER full BEFORE INSERT ON health_event BEGIN SELECT RAISE(ABORT, 'full'); END")
        assertFalse(import.sync())
        assertEquals(before, events.sync.first())
        database.sql("DROP TRIGGER full")
        assertTrue(import.sync())
        assertEquals(listOf("monday"), kept())
    }

    private suspend fun RippleDatabase.sql(statement: String) = useWriterConnection { it.executeSQL(statement) }
}
