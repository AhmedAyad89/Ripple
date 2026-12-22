package app.ripple.data

import app.ripple.core.GlucoseReading
import app.ripple.core.RippleDay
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
class GlucoseTest {
    private val database = inMemoryDatabase()
    private val glucose = Glucose(database)
    private val monday = RippleDay(LocalDate.parse("2026-12-21"))

    @After
    fun close() = database.close()

    private fun reading(at: String, mgdl: Int, sensor: String = "MADE-UP-1") =
        GlucoseReading(OffsetDateTime.parse(at), mgdl, sensor)

    private suspend fun shortOf(day: RippleDay) =
        glucose.days(day, day).first().getValue(day).let { listOf(it.lowest, it.highest, it.mean) }
            .map { Math.round(it * 10) / 10f }

    @Test
    fun `readings come back by day, each only once`() = runBlocking {
        val late = reading("2026-12-22T01:59:00+01:00", 120)
        val noon = reading("2026-12-21T12:00:00+01:00", 90)
        glucose.keep(listOf(late, noon, reading("2026-12-22T02:00:00+01:00", 200)))
        glucose.keep(listOf(reading("2026-12-21T12:00:00.500+01:00", 91)))
        assertEquals(listOf(noon, late), glucose.on(monday).first())

        val days = glucose.days(monday - 1, monday + 1).first()
        assertEquals(setOf(monday, monday + 1), days.keys)
        assertEquals(listOf(5.0f, 6.7f, 5.8f), shortOf(monday))
    }

    @Test
    fun `two sensors in the same second are two readings, and one sensor's are one`() = runBlocking {
        val noon = "2026-12-21T12:00:00+01:00"
        val sensors = listOf("", "MADE-UP-1", "MADE-UP-2")
        repeat(2) { glucose.keep(sensors.map { reading(noon, 90, it) }) }
        assertEquals(sensors, glucose.on(monday).first().map { it.sensor }.sorted())
    }

    @Test
    fun `a day's range and mean are of all its sensors`() = runBlocking {
        glucose.keep(
            listOf(
                reading("2026-12-21T12:00:00+01:00", 90),
                reading("2026-12-21T12:05:00+01:00", 108),
                reading("2026-12-21T12:01:00+01:00", 72, "MADE-UP-2")
            )
        )
        assertEquals(listOf(4.0f, 6.0f, 5.0f), shortOf(monday))
    }
}
