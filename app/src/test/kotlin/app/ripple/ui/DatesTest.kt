package app.ripple.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.ripple.core.RippleDay
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatesTest {
    @get:Rule
    val compose = createComposeRule()
    private val today = day("2026-12-21")

    private fun day(date: String) = RippleDay(LocalDate.parse(date))

    @Test
    fun `a span says its year when that is not this one`() {
        fun span(first: String, last: String) = spanOf(day(first), day(last), today)
        assertEquals("7 – 13 Dec", span("2026-12-07", "2026-12-13"))
        assertEquals("29 Dec – 4 Jan", span("2025-12-29", "2026-01-04"))
        assertEquals("28 Dec – 3 Jan 2027", span("2026-12-28", "2027-01-03"))
        assertEquals("1 – 7 Dec 2025", span("2025-12-01", "2025-12-07"))
    }

    @Test
    fun `so does a day`() {
        val spoken = mutableListOf<String>()
        compose.setContent {
            for (date in listOf("2026-12-20", "2026-01-01", "2025-12-31")) spoken += day(date).spoken(today)
        }
        compose.waitForIdle()
        assertEquals(listOf("Yesterday", "Thursday 1 Jan", "Wednesday 31 Dec 2025"), spoken)
    }
}
