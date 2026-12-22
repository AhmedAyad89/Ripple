package app.ripple.imports

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.ripple.core.GlucoseReading
import app.ripple.core.RippleDay
import app.ripple.data.Glucose
import app.ripple.data.RippleDatabase
import app.ripple.data.TestClock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class JugglucoTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = TestClock(Instant.parse("2026-12-21T14:00:00Z"))

    private fun extras(mgdl: Int, at: Instant) = Bundle().apply {
        putInt("glucodata.Minute.mgdl", mgdl)
        putLong("glucodata.Minute.Time", at.toEpochMilli())
    }

    private fun intent() = Intent(JUGGLUCO_ACTION).setPackage(context.packageName)

    private fun listeners() = context.packageManager.queryBroadcastReceivers(intent(), 0)

    @Test
    fun `only what a sensor could have measured just now counts`() {
        val now = clock.now
        val reading = GlucoseReading(OffsetDateTime.parse("2026-12-21T15:00+01:00"), 104)
        assertEquals(reading, readingIn(extras(104, now), clock))
        assertEquals(null, readingIn(extras(0, now), clock))
        assertEquals(null, readingIn(extras(900, now), clock))
        assertEquals(null, readingIn(extras(104, now.plusSeconds(600)), clock))
        assertEquals(null, readingIn(extras(104, now.minusSeconds(90_000)), clock))
        assertEquals(null, readingIn(Bundle(), clock))
        assertEquals(null, readingIn(null, clock))
    }

    @Test
    fun `Juggluco only finds Ripple while it is switched on`() {
        val switch = GlucoseSwitch(context)
        assertFalse(switch.isOn.value)
        assertEquals(0, listeners().size)
        switch.turn(on = true)
        assertEquals(1, listeners().size)
        assertTrue("remembered", GlucoseSwitch(context).isOn.value)
        switch.turn(on = false)
        assertEquals(0, listeners().size)
    }

    @Test
    fun `a reading that is sent is kept`() = runBlocking {
        GlucoseSwitch(context).turn(on = true)
        val now = Instant.now()
        context.sendBroadcast(intent().putExtras(extras(104, now)))
        shadowOf(Looper.getMainLooper()).idle()
        val database = RippleDatabase.open(context)
        val day = RippleDay.of(now.atZone(ZoneId.systemDefault()).toOffsetDateTime())
        val kept = withTimeout(5_000) {
            var found = Glucose(database).on(day).first()
            while (found.isEmpty()) {
                delay(20)
                found = Glucose(database).on(day).first()
            }
            found
        }
        assertEquals(listOf(104), kept.map { it.mgdl })
        database.close()
    }
}
