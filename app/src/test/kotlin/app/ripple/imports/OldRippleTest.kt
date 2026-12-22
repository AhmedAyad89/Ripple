package app.ripple.imports

import android.content.Context
import androidx.room3.useReaderConnection
import androidx.test.core.app.ApplicationProvider
import app.ripple.core.EntryKind
import app.ripple.core.HealthData
import app.ripple.core.ReadingStatus
import app.ripple.core.RippleDay
import app.ripple.data.Entries
import app.ripple.data.Glucose
import app.ripple.data.HealthEvents
import app.ripple.data.Photos
import app.ripple.data.TestClock
import app.ripple.data.count
import app.ripple.data.inMemoryDatabase
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipInputStream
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
class OldRippleTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = TestClock(Instant.parse("2026-12-21T14:00:00Z"), ZoneId.of("Europe/Berlin"))
    private val database = inMemoryDatabase()
    private var wakes = 0
    private val entries = Entries(database, clock, wake = { wakes++ })
    private val photoFolder = File(context.filesDir, "photos")
    private val health = HealthEvents(database)
    private val glucose = Glucose(database)
    private val oldRipple = OldRipple(context, entries, Photos(photoFolder), health, glucose, clock)
    private val from = RippleDay(LocalDate.parse("2026-01-01"))
    private val to = RippleDay(LocalDate.parse("2026-12-31"))

    @After
    fun close() = database.close()

    private suspend fun bringOver(): Boolean {
        val zip = oldExport(context)
        assertEquals(
            OldRecord(entries = 6, toRead = 4, sessions = 2, readings = 1),
            oldRipple.look { zip.inputStream() }
        )
        return oldRipple.bringOver()
    }

    @Test
    fun `what was logged comes over, and only the last two months wait to be read`() = runBlocking {
        assertTrue(bringOver())
        val all = entries.between(from, to).first().associateBy { (it.kind as EntryKind.Free).text }
        assertEquals(
            setOf(
                "rice bowl for lunch\nno onion\nhalf of it",
                "",
                "Yoghurt",
                "Slept badly",
                "Climbing, 90 min",
                "new shoes"
            ),
            all.keys
        )
        val bowl = all.getValue("rice bowl for lunch\nno onion\nhalf of it")
        assertEquals("2026-12-10T13:00+01:00", bowl.occurredAt.toString())
        assertEquals(ReadingStatus.Pending, bowl.status)
        assertEquals("until it is read", "Rice bowl", bowl.reading?.meal?.name)
        assertTrue(File(photoFolder, (bowl.kind as EntryKind.Free).photos.single()).exists())

        val pasta = all.getValue("")
        assertEquals("in summer time", "2026-08-10T19:00+02:00", pasta.occurredAt.toString())
        assertEquals(ReadingStatus.Ready to "Pasta", pasta.status to pasta.reading?.meal?.name)
        assertEquals(1, (pasta.kind as EntryKind.Free).photos.size)
        val yoghurt = all.getValue("Yoghurt")
        assertEquals("its photo is gone", EntryKind.Free("Yoghurt"), yoghurt.kind)
        assertEquals(ReadingStatus.Ready, yoghurt.status)
        assertEquals(null, all.getValue("Slept badly").reading)
        assertEquals("the caller wakes the reader once", 0, wakes)
        assertFalse(File(context.cacheDir, "old-ripple").exists())
    }

    @Test
    fun `nights, workouts, samples and glucose come over`() = runBlocking {
        bringOver()
        val (night, run) = health.sessions(from, to).first()
        assertEquals("night" to HealthData.Sleep(20, 300, 80, 80), night.externalId to night.data)
        assertEquals("2026-12-11T07:00+01:00", night.end.toString())
        assertEquals("run" to HealthData.Workout("Running"), run.externalId to run.data)
        assertEquals(
            listOf(
                """beats heart_rate {"beats":[[0,60],[60,65]]}""",
                """resting resting_heart_rate {"bpm":52}""",
                """steps steps {"count":90}"""
            ),
            samples()
        )
        assertEquals(
            listOf(120 to "MADE-UP-1"),
            glucose.on(RippleDay(LocalDate.parse("2026-12-10"))).first().map {
                it.mgdl to
                    it.sensor
            }
        )
    }

    @Test
    fun `doing it again changes nothing, and what is here already stays`() = runBlocking {
        val richer =
            night("night", "2026-12-10T23:00+01:00", "2026-12-11T07:01+01:00", HealthData.Sleep(25, 300, 80, 76))
        health.keep(listOf(richer))
        bringOver()
        entries.delete(entries.between(from, to).first().first { (it.kind as EntryKind.Free).text == "Yoghurt" }.id)
        val photos = photoFolder.list()!!.size
        assertTrue(bringOver())
        assertEquals(5, entries.between(from, to).first().size)
        assertEquals("the deleted one stays deleted", 6, database.count("entry"))
        assertEquals(photos, photoFolder.list()!!.size)
        assertEquals(richer, health.sessions(from, to).first().first())
        assertEquals(1, database.count("glucose_reading"))
    }

    @Test
    fun `anything else is refused`() = runBlocking {
        val zip = oldExport(context)
        assertEquals(null, oldRipple.look { "no zip".byteInputStream() })
        assertEquals(null, oldRipple.look { zip.copyOf(zip.size / 2).inputStream() })
        assertEquals(null, oldRipple.look { null })
        assertFalse("nothing was looked into", oldRipple.bringOver())
        assertEquals(0, database.count("entry"))
    }

    @Test
    fun `an export that failed halfway is refused`() = runBlocking {
        val whole = databaseIn(oldExport(context))
        assertEquals("in write-ahead-log mode", 2, whole[18].toInt())
        assertEquals("empty", null, oldRipple.look { oldExport(ByteArray(0)).inputStream() })
        val cut = whole.copyOf(whole.size / 2)
        assertEquals("cut short", null, oldRipple.look { oldExport(cut).inputStream() })
        // The number of the version is at 60 to 63, in the header of the file.
        val other = whole.copyOf().also { it[63] = 2 }
        assertEquals("an older version", null, oldRipple.look { oldExport(other).inputStream() })
        // Page 2 is the first table's.
        val pageSize = 4096
        val broken = whole.copyOf().also { it.fill(0x55, pageSize, 2 * pageSize) }
        assertEquals("a broken page", null, oldRipple.look { oldExport(broken).inputStream() })
        assertFalse(File(context.cacheDir, "old-ripple").exists())
    }

    private fun databaseIn(zip: ByteArray): ByteArray = ZipInputStream(zip.inputStream()).use {
        generateSequence { it.nextEntry }.first { entry -> entry.name == "old-ripple.db" }
        it.readBytes()
    }

    private suspend fun samples(): List<String> = database.useReaderConnection { connection ->
        connection.usePrepared(
            """SELECT external_id || ' ' || type || ' ' || details FROM health_event
                WHERE type NOT IN ('sleep', 'workout') ORDER BY external_id"""
        ) { buildList { while (it.step()) add(it.getText(0)) } }
    }
}
