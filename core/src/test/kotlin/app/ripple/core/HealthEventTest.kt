package app.ripple.core

import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthEventTest {
    private fun event(id: String, start: String, end: String, data: HealthData, app: String = GARMIN) = HealthEvent(
        id,
        app,
        OffsetDateTime.parse("2026-12-$start+01:00"),
        OffsetDateTime.parse("2026-12-$end+01:00"),
        data
    )

    private val sleep = HealthData.Sleep()

    @Test
    fun `a night belongs to the morning it ends on, a workout to the day it starts`() {
        val monday = RippleDay(LocalDate.parse("2026-12-21"))
        assertEquals(monday, event("a", "20T23:30", "21T06:50", sleep).day)
        assertEquals("a nap", monday, event("b", "21T15:00", "21T15:30", sleep).day)
        assertEquals(monday, event("c", "21T23:30", "22T02:30", HealthData.Workout("Dancing")).day)
    }

    @Test
    fun `time awake is not sleep`() {
        val night = event("a", "20T23:00", "21T07:00", HealthData.Sleep(awakeMinutes = 40))
        assertEquals(Duration.ofMinutes(440), night.asleep)
        assertEquals(Duration.ofHours(8), night.copy(data = sleep).asleep)
    }

    @Test
    fun `a night two apps recorded counts once, as Garmin has it`() {
        val garmin = event("garmin", "20T23:30", "21T06:50", sleep)
        val phone = event("phone", "20T22:00", "21T08:00", sleep, app = "com.example.phone")
        val nap = event("nap", "21T15:00", "21T15:30", sleep, app = "com.example.phone")
        assertEquals(listOf(garmin, nap), listOf(nap, phone, garmin).withoutDoubles())

        val shorter = event("shorter", "20T23:00", "21T05:00", sleep, app = "com.example.other")
        assertEquals("without Garmin, the longest", listOf(phone), listOf(shorter, phone).withoutDoubles())
    }

    @Test
    fun `one that starts as another ends is not the same`() {
        val run = event("run", "21T18:00", "21T18:30", HealthData.Workout("Running"))
        val yoga = event("yoga", "21T18:30", "21T19:00", HealthData.Workout("Yoga"))
        assertEquals(listOf(run, yoga), listOf(yoga, run).withoutDoubles())
    }
}
