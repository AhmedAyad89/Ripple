package app.ripple.imports

import app.ripple.core.HealthData
import app.ripple.core.RippleDay
import app.ripple.data.HealthEvents
import app.ripple.data.TestClock
import app.ripple.data.inMemoryDatabase
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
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
        source.reads.zipWithNext { one, next -> assertEquals("no gap", one.second, next.first) }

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
    fun `after a long time away it reads again from a week before, and drops nothing`() = runBlocking {
        source.allowed = "Sleep"
        source.write(monday)
        import.sync()
        val before = clock.now
        source.lose("monday")
        source.forget()
        source.write(workout("january", "2027-01-20T18:00+01:00", 40, "Running"))
        source.reads.clear()
        clock.now += Duration.ofDays(40)

        assertTrue(import.sync())
        assertEquals(listOf("monday", "january"), kept())
        assertEquals(before - Duration.ofDays(7), source.reads.first().first)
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
}
