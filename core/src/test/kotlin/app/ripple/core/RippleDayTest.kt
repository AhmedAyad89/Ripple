package app.ripple.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class RippleDayTest {
    @Test
    fun `just before two in the morning still belongs to the day before`() {
        assertEquals(day("2026-12-20"), dayOf("2026-12-21T01:59:59+01:00"))
    }

    @Test
    fun `two in the morning starts the new day`() {
        assertEquals(day("2026-12-21"), dayOf("2026-12-21T02:00:00+01:00"))
    }

    @Test
    fun `the offset stored on the entry decides the day, not UTC`() {
        // One instant, logged in two places: evening in New York, already the next morning in Tokyo.
        assertEquals(day("2026-12-20"), dayOf("2026-12-20T19:00:00-05:00"))
        assertEquals(day("2026-12-21"), dayOf("2026-12-21T09:00:00+09:00"))
    }

    @Test
    fun `a time without a date is on the same day, or the day before if it has yet to come`() {
        fun near(around: String, time: String, now: String = around) =
            RippleDay.timeNear(at(around), LocalTime.parse(time), at(now).toInstant()).toString()

        assertEquals("2026-12-21T13:00+01:00", near("2026-12-21T15:42+01:00", "13:00"))
        assertEquals("2026-12-20T19:30+01:00", near("2026-12-21T15:42+01:00", "19:30"))
        assertEquals("just after midnight", "2026-12-20T22:00+01:00", near("2026-12-21T00:30+01:00", "22:00"))
        assertEquals("last night", "2026-12-21T01:00+01:00", near("2026-12-21T15:42+01:00", "01:00"))
        assertEquals("2026-12-19T21:00-05:00", near("2026-12-19T09:00-05:00", "21:00", now = "2026-12-21T15:42+01:00"))
    }

    private fun at(time: String) = OffsetDateTime.parse(time)

    private fun day(date: String) = RippleDay(LocalDate.parse(date))

    private fun dayOf(time: String) = RippleDay.of(at(time))
}
