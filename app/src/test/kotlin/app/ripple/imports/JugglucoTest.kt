package app.ripple.imports

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import android.os.Parcelable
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
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class JugglucoTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = TestClock(Instant.parse("2026-12-21T14:00:00Z"))

    /** What is really sent goes by the phone's own clock. */
    private val sentAt = Instant.now()

    private fun extras(mgdl: Int, at: Instant, sensor: String? = "MADE-UP-1") = Bundle().apply {
        putString("glucodata.Minute.SerialNumber", sensor)
        putInt("glucodata.Minute.mgdl", mgdl)
        putLong("glucodata.Minute.Time", at.toEpochMilli())
    }

    private fun intent() = Intent(JUGGLUCO_ACTION).setPackage(context.packageName)

    private fun listeners() = context.packageManager.queryBroadcastReceivers(intent(), 0)

    @Test
    fun `only what a sensor could have measured just now counts`() {
        val now = clock.now
        val reading = GlucoseReading(OffsetDateTime.parse("2026-12-21T15:00+01:00"), 104, "MADE-UP-1")
        assertEquals(reading, readingIn(extras(104, now), clock))
        assertEquals(null, readingIn(extras(0, now), clock))
        assertEquals(null, readingIn(extras(900, now), clock))
        assertEquals(null, readingIn(extras(104, now.plusSeconds(600)), clock))
        assertEquals(null, readingIn(extras(104, now.minusSeconds(90_000)), clock))
        assertEquals(null, readingIn(Bundle(), clock))
        assertEquals(null, readingIn(null, clock))
    }

    @Test
    fun `a reading counts whatever its sensor is called, also without a name`() {
        val names = listOf(" MADE-UP-1 ", null, "a".repeat(1000))
        assertEquals(
            listOf("MADE-UP-1", "", "a".repeat(64)),
            names.map { readingIn(extras(104, clock.now, it), clock)?.sensor }
        )
        val nameless = extras(104, clock.now).apply { remove("glucodata.Minute.SerialNumber") }
        assertEquals("", readingIn(nameless, clock)?.sensor)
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
        assertEquals(listOf(104), keptOf(intent().putExtras(extras(104, sentAt))))
    }

    /** Up to Android 12, looking for one of the extras reads them all. */
    @Test
    @Config(sdk = [30])
    fun `what can't be read is dropped, and the next reading is kept`() = runBlocking {
        val unreadable = intent().putExtras(extras(90, sentAt)).putExtra("other", Unknown())
        val parcel = Parcel.obtain()
        unreadable.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val sent = Intent.CREATOR.createFromParcel(parcel)
        parcel.recycle()
        sent.setExtrasClassLoader(object : ClassLoader(null) {})
        assertEquals(listOf(104), keptOf(sent, intent().putExtras(extras(104, sentAt))))
        withTimeout(5_000) { while (ShadowLog.getLogsForTag("JugglucoReceiver").isEmpty()) delay(20) }
    }

    /** Stands for a class of another app. */
    private class Unknown : Parcelable {
        override fun describeContents() = 0

        override fun writeToParcel(to: Parcel, flags: Int) = Unit
    }

    /** Sends these to the switched on receiver, and waits for the first that is kept. */
    private suspend fun keptOf(vararg sent: Intent): List<Int> {
        GlucoseSwitch(context).turn(on = true)
        sent.forEach(context::sendBroadcast)
        shadowOf(Looper.getMainLooper()).idle()
        val database = RippleDatabase.open(context)
        val day = RippleDay.of(sentAt.atZone(ZoneId.systemDefault()).toOffsetDateTime())
        val kept = withTimeout(5_000) {
            var found = Glucose(database).on(day).first()
            while (found.isEmpty()) {
                delay(20)
                found = Glucose(database).on(day).first()
            }
            found
        }
        database.close()
        return kept.map { it.mgdl }
    }
}
