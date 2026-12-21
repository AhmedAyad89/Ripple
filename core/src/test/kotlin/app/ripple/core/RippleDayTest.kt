package app.ripple.core

import java.time.LocalDate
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

    private fun day(date: String) = RippleDay(LocalDate.parse(date))

    private fun dayOf(time: String) = OffsetDateTime.parse(time).let { RippleDay.of(it.toInstant(), it.offset) }
}
