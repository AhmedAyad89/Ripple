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

    private suspend fun rows(): List<String> = database.useReaderConnection { connection ->
        connection.usePrepared("SELECT type || ' ' || details FROM health_event ORDER BY external_id") {
            buildList { while (it.step()) add(it.getText(0)) }
        }
    }
}
