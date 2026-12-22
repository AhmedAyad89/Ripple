package app.ripple.data

import androidx.room3.useReaderConnection
import app.ripple.core.GARMIN
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.RippleDay
import app.ripple.imports.night
import app.ripple.imports.workout
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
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
class HealthEventsTest {
    private val database = inMemoryDatabase()
    private val events = HealthEvents(database)
    private val monday = RippleDay(LocalDate.parse("2026-12-21"))

    @After
    fun close() = database.close()

    @Test
    fun `sleep and workouts come back as they were, by day`() = runBlocking {
        val sleep = night("a", "2026-12-20T23:30+01:00", "2026-12-21T06:50+01:00", HealthData.Sleep(12, 200, 90, 100))
        val lift = workout("b", "2026-12-21T18:00+01:00", 65, "Strength training")
        val twice = workout("c", "2026-12-21T18:01+01:00", 80, "Workout", app = "com.example.phone")
        val next = night("d", "2026-12-21T23:30+01:00", "2026-12-22T06:50+01:00")
        events.keep(listOf(next, twice, lift, sleep))
        assertEquals(listOf(sleep, lift), events.sessions(monday, monday).first())
        assertEquals(
            listOf(sleep, lift, next),
            events.sessions(monday, RippleDay(LocalDate.parse("2026-12-22"))).first()
        )

        events.keep(emptyList(), gone = listOf("b"))
        assertEquals(listOf(sleep, twice), events.sessions(monday, monday).first())
    }

    @Test
    fun `a night in which the clocks change keeps both its times`() = runBlocking {
        val sleep = night("a", "2026-10-24T23:30+02:00", "2026-10-25T07:00+01:00")
        events.keep(listOf(sleep))
        val sunday = RippleDay(LocalDate.parse("2026-10-25"))
        assertEquals(listOf(sleep), events.sessions(sunday, sunday).first())
    }

    @Test
    fun `a night that ends on another day in another app is still listed once`() = runBlocking {
        val garmin = night("garmin", "2026-12-20T21:00+01:00", "2026-12-21T01:58+01:00")
        val phone = night("phone", "2026-12-20T21:00+01:00", "2026-12-21T02:05+01:00", app = "com.example.phone")
        events.keep(listOf(garmin, phone))
        val sunday = RippleDay(LocalDate.parse("2026-12-20"))
        assertEquals(listOf(garmin), events.sessions(sunday, sunday).first())
        assertEquals(emptyList<HealthEvent>(), events.sessions(monday, monday).first())
    }

    @Test
    fun `a record not read again goes only if others cover half its time`() = runBlocking {
        val from = Instant.parse("2026-12-20T00:00:00Z")
        val until = Instant.parse("2026-12-22T00:00:00Z")
        val old = night("old", "2026-12-20T23:00+01:00", "2026-12-21T07:00+01:00")
        fun part(id: String, start: String, end: String) = night(id, "2026-12-$start+01:00", "2026-12-$end+01:00")
        suspend fun isKept(vararg read: HealthEvent): Boolean {
            events.keep(listOf(old))
            events.replace(from, until, read.toList())
            val isKept = "old" in ids()
            events.keep(emptyList(), gone = ids())
            return isKept
        }
        assertTrue(isKept())
        assertTrue(isKept(part("less", "20T23:00", "21T02:59")))
        assertFalse(isKept(part("half", "20T23:00", "21T03:00")))
        assertFalse(isKept(part("one", "20T22:00", "21T01:00"), part("two", "21T02:00", "21T04:00")))
        assertTrue("the same hours twice", isKept(part("x", "20T23:00", "21T02:00"), part("y", "20T23:00", "21T02:00")))
        assertTrue("another app", isKept(old.copy(externalId = "phone", app = "com.example.phone")))
        assertTrue("another kind", isKept(old.copy(externalId = "run", data = HealthData.Workout("Running"))))

        val pulse = old.copy(externalId = "old", end = old.start, data = HealthData.RestingHeartRate(50))
        events.keep(listOf(pulse))
        events.replace(from, until, listOf(pulse.copy(externalId = "new")))
        assertEquals("a moment goes by its start", listOf("new"), ids())
    }

    @Test
    fun `the words in saved rows stay the same`() = runBlocking {
        val at = OffsetDateTime.parse("2026-12-21T07:00+01:00")
        val all = listOf(
            HealthData.Sleep(awakeMinutes = 1, lightMinutes = 2, deepMinutes = 3, remMinutes = 4),
            HealthData.Workout("Yoga"),
            HealthData.Steps(5),
            HealthData.HeartRate(listOf(HealthData.HeartRate.Beat(0, 60))),
            HealthData.RestingHeartRate(50),
            HealthData.HeartRateVariability(45.5)
        )
        events.keep(all.mapIndexed { index, data -> HealthEvent("$index", GARMIN, at, at.plusMinutes(1), data) })
        assertEquals(
            listOf(
                """sleep {"awakeMin":1,"lightMin":2,"deepMin":3,"remMin":4}""",
                """workout {"name":"Yoga"}""",
                """steps {"count":5}""",
                """heart_rate {"beats":[[0,60]]}""",
                """resting_heart_rate {"bpm":50}""",
                """hrv {"rmssd":45.5}"""
            ),
            rows()
        )
    }

    @Test
    fun `there is one place the import has come to`() = runBlocking {
        assertEquals(null, events.sync.first())
        events.synced(HealthSync("Sleep", "1", Instant.EPOCH))
        val later = HealthSync("Sleep", "2", Instant.parse("2026-12-21T07:00:00Z"))
        events.synced(later)
        assertEquals(later, events.sync.first())
    }

    private suspend fun rows() = select("type || ' ' || details")

    private suspend fun ids() = select("external_id")

    private suspend fun select(column: String): List<String> = database.useReaderConnection { connection ->
        connection.usePrepared("SELECT $column FROM health_event ORDER BY external_id") {
            buildList { while (it.step()) add(it.getText(0)) }
        }
    }
}
