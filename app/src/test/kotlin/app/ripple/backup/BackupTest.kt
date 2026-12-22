package app.ripple.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Change
import app.ripple.core.EntryKind
import app.ripple.core.GlucoseReading
import app.ripple.core.Level
import app.ripple.core.Portion
import app.ripple.core.RippleDay
import app.ripple.core.buildDays
import app.ripple.data.AiCalls
import app.ripple.data.CallPurpose
import app.ripple.data.Days
import app.ripple.data.Entries
import app.ripple.data.Glucose
import app.ripple.data.HealthEvents
import app.ripple.data.HealthSync
import app.ripple.data.Message
import app.ripple.data.Messages
import app.ripple.data.Notebook
import app.ripple.data.Photos
import app.ripple.data.Readings
import app.ripple.data.RecordSummary
import app.ripple.data.RippleDatabase
import app.ripple.data.TestClock
import app.ripple.data.TokenUse
import app.ripple.data.Trials
import app.ripple.data.Work
import app.ripple.data.writeVersion1
import app.ripple.data.writeVersion4
import app.ripple.imports.night
import app.ripple.reading.FakeClaude
import app.ripple.reading.Reader
import app.ripple.ui.SOUP_REPLY
import app.ripple.ui.testPhoto
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = TestClock(Instant.parse("2026-12-21T14:00:00Z"))
    private val now = OffsetDateTime.parse("2026-12-21T15:00:00+01:00")
    private val file = RippleDatabase.file(context)
    private val photoFolder = File(context.filesDir, "photos")
    private val photos = Photos(photoFolder)
    private var restarts = 0
    private var database = RippleDatabase.open(context)
    private val entries get() = Entries(database, clock, wake = {})
    private var backup = backupOf(database)

    /** Only one at a time, as in the app. */
    private fun backupOf(database: RippleDatabase) = Backup(
        context,
        database,
        photos,
        clock,
        context.getSharedPreferences("backup", Context.MODE_PRIVATE),
        restart = { restarts++ }
    )

    @After
    fun close() = database.close()

    @Test
    fun `everything is the same after an export and a restore`() = runBlocking {
        logADay()
        val before = everything()
        val zip = export()
        assertEquals(LocalDate.parse("2026-12-21"), backup.lastExport.value)

        database.close()
        openDatabase()
        entries.save(EntryKind.Free("logged after the export", listOf(photos.add { testPhoto() }!!)), now)
        assertEquals(RecordSummary(entries = 3, latest = clock.now), replaceWith(zip))
        assertEquals(1, restarts)
        startAgain()

        assertEquals(before, everything())
        entries.save(EntryKind.Free("and it goes on"), now)
        Unit
    }

    @Test
    fun `a phone that switches off half way through a restore finishes it at the next start`() = runBlocking {
        logADay()
        val before = everything()
        val zip = export()
        replaceWith(zip)
        database.close()
        // As if it had stopped just after the photos were in place.
        photoFolder.deleteRecursively()
        File(context.filesDir, "restore/photos").renameTo(photoFolder)
        startAgain()
        assertEquals(before, everything())

        startAgain()
        assertEquals("starting once more changes nothing", before, everything())
    }

    @Test
    fun `an export from the first version can still be restored`() = runBlocking {
        val old = File(context.cacheDir, "old.db").also(::writeVersion1)
        val zip = zipOf("photos/soup.jpg" to byteArrayOf(1, 2, 3), "ripple.db" to old.readBytes())

        val holds = RecordSummary(entries = 3, latest = Instant.ofEpochMilli(1_797_861_600_000))
        assertEquals(holds, replaceWith(zip))
        startAgain()

        val soup = entries.on(RippleDay(LocalDate.parse("2026-12-20"))).first().single()
        assertEquals(EntryKind.Free("lentil soup last night", listOf("soup.jpg")), soup.kind)
        assertTrue(photos.file("soup.jpg").exists())
        // Written by this version now, so it can be exported and restored again.
        assertEquals(Found.Export(holds), export().let { again -> backup.look { ByteArrayInputStream(again) } })
    }

    @Test
    fun `an export with entries from old Ripple in version 4 can still be restored`() = runBlocking {
        val old = File(context.cacheDir, "old.db").also(::writeVersion4)
        replaceWith(zipOf("ripple.db" to old.readBytes()))
        startAgain()
        assertEquals(setOf("1", "2", "it's \"x\"", "4"), entries.oldIds())
    }

    @Test
    fun `an export waits for the one before it`() = runBlocking {
        entries.save(EntryKind.Free("soup"), now)
        val opened = CompletableDeferred<Unit>()
        val goOn = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        val first = launch(Dispatchers.Default) {
            backup.export {
                opened.complete(Unit)
                runBlocking { goOn.await() }
                order += "first"
                ByteArrayOutputStream()
            }
        }
        opened.await()
        val second = launch(Dispatchers.Default) {
            backup.export {
                order += "second"
                ByteArrayOutputStream()
            }
        }
        try {
            assertNull(withTimeoutOrNull(500) { second.join() })
            assertEquals(emptyList<String>(), order)
        } finally {
            goOn.complete(Unit)
        }
        joinAll(first, second)
        assertEquals(listOf("first", "second"), order)
    }

    @Test
    fun `an export holds the database and the photos, and nothing else`() = runBlocking {
        context.getSharedPreferences("secrets", Context.MODE_PRIVATE).edit().putString("key", "made-up").commit()
        logADay()
        val names = ZipInputStream(export().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name }.toList()
        }
        assertEquals(listOf("photos/${photoFolder.list()!!.single()}", "ripple.db"), names)
    }

    @Test
    fun `a photo that two entries share is exported once`() = runBlocking {
        val photo = photos.add { testPhoto() }!!
        repeat(2) { entries.save(EntryKind.Free("the same draft", listOf(photo)), now) }
        val zip = export()
        assertEquals(Found.Export(RecordSummary(2, clock.now)), backup.look { ByteArrayInputStream(zip) })

        startAgain()
        assertFalse("what was not confirmed is cleared away", File(context.filesDir, "restore-unpacked").exists())
    }

    @Test
    fun `an export that fails is not counted as one`() {
        val full = object : OutputStream() {
            override fun write(b: Int) = throw IOException("Full")
        }
        assertThrows(IOException::class.java) { runBlocking { backup.export { full } } }
        assertThrows(IOException::class.java) { runBlocking { backup.export { null } } }
        assertEquals(null, backup.lastExport.value)
    }

    @Test
    fun `what is no whole export is refused, and nothing changes`() = runBlocking {
        logADay()
        val before = everything()
        val zip = export()
        val database = file.readBytes()

        suspend fun look(bytes: ByteArray) = backup.look { ByteArrayInputStream(bytes) }
        assertEquals("no zip", Found.Unusable, look("hello".toByteArray()))
        assertEquals("cut short", Found.Unusable, look(zip.copyOf(zip.size / 2)))
        assertEquals("cut before the database", Found.Unusable, look(zipOf("photos/a.jpg" to byteArrayOf(1))))
        assertEquals("not opened", Found.Unusable, backup.look { null })
        assertEquals("not allowed", Found.Unusable, backup.look { throw SecurityException("Not yours") })
        assertEquals("empty database", Found.Unusable, look(zipOf("ripple.db" to byteArrayOf())))
        assertEquals("no database", Found.Unusable, look(zipOf("ripple.db" to ByteArray(9_000) { 7 })))
        assertEquals("other app's", Found.Unusable, look(zipOf("ripple.db" to otherDatabase(version = 1))))
        assertEquals("newer", Found.TooNew, look(zipOf("ripple.db" to otherDatabase(version = 99))))
        for (name in listOf("../escaped.txt", "photos/../../escaped.txt", "/escaped.txt", "photos/")) {
            assertEquals(name, Found.Unusable, look(zipOf(name to byteArrayOf(1), "ripple.db" to database)))
        }
        assertFalse(File(context.filesDir, "escaped.txt").exists() || File(context.dataDir, "escaped.txt").exists())
        assertFalse(File(context.filesDir, "restore-unpacked").exists())

        backup.forget((look(zip) as Found.Export).holds)
        assertFalse(File(context.filesDir, "restore-unpacked").exists())
        startAgain()
        assertEquals(before, everything())
    }

    /** One of everything a day can hold. */
    private suspend fun logADay() {
        val soup = entries.save(EntryKind.Free("lentil soup", listOf(photos.add { testPhoto() }!!)), now)
        val claude = FakeClaude()
        claude.answers(
            SOUP_REPLY.replace(
                "\"symptoms\":[]",
                """"symptoms":[{"name":"Tired","axis":"energy","severity":"mild","startedAt":null}]"""
            )
        )
        val reader = Reader(claude, Readings(database, clock), photos)
        reader.catchUp()
        entries.correct(soup, Change.SetPortion(Portion.Large))
        entries.correct(soup, Change.Time(now.minusHours(2)))
        entries.save(EntryKind.BowelMovement(BristolForm(4), urgent = false), now)
        entries.save(EntryKind.DayTap(Axis.Gut, Level.Bad), now)
        entries.delete(entries.save(EntryKind.Free("a mistake"), now))
        AiCalls(database, clock).log(CallPurpose.Reading, "model", TokenUse(1, 2, 3, 4), costMicroDollars = 5)
        val health = HealthEvents(database)
        health.keep(listOf(night("night", "2026-12-20T23:30+01:00", "2026-12-21T06:50+01:00")))
        health.synced(HealthSync("Sleep", "token", clock.now))
        Glucose(database).keep(listOf(GlucoseReading(now, mgdl = 99, sensor = "MADE-UP-1")))
        val messages = Messages(database, clock, wake = {})
        messages.say("How was it?")
        messages.answer(messages.last(1), "Fine.", Work(searches = listOf("soup"), logged = listOf(1)))
        val note = Notebook(database, clock).start("Onions", "Fine so far.", Message.By.Coach)!!
        Trials(database).start("Onions back", RippleDay.of(now), until = null, note)
        val days = Days(database)
        days.keep(buildDays(days.evidence.first()))
    }

    private suspend fun export() = ByteArrayOutputStream().also { out -> backup.export { out } }.toByteArray()

    /** What the app does when it is opened. */
    private fun startAgain() {
        database.close()
        Backup.finishRestore(context, file, photoFolder)
        openDatabase()
    }

    private fun openDatabase() {
        database = RippleDatabase.open(context)
        backup = backupOf(database)
    }

    /** Looks into the zip and agrees to what it holds, which is given back. */
    private suspend fun replaceWith(zip: ByteArray): RecordSummary {
        val holds = (backup.look { ByteArrayInputStream(zip) } as Found.Export).holds
        backup.replace(holds)
        return holds
    }

    /** Every row of every table, and every photo. */
    private suspend fun everything(): Map<String, List<Any?>> {
        // Has Room open the database, which it does only once it is asked for something.
        entries.usualBristolForm()
        val rows = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            fun rows(query: String) = raw.rawQuery(query, null).use { cursor ->
                generateSequence { if (cursor.moveToNext()) cursor else null }
                    .map { row -> List(row.columnCount) { if (row.isNull(it)) null else row.getString(it) } }
                    .toList()
            }
            rows("SELECT name FROM sqlite_master WHERE type IN ('table', 'view') ORDER BY name")
                .map { it.single()!! }.associateWith { rows("SELECT * FROM `$it`") }
        }
        assertEquals("a table this test puts nothing in", emptySet<String>(), rows.filterValues { it.isEmpty() }.keys)
        return rows + photoFolder.listFiles()!!.associate { it.name to it.readBytes().toList() }
    }

    private fun zipOf(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
            }
        }
    }.toByteArray()

    private fun otherDatabase(version: Int): ByteArray {
        val other = File(context.cacheDir, "other.db")
        SQLiteDatabase.openOrCreateDatabase(other, null).use {
            it.execSQL("CREATE TABLE IF NOT EXISTS thing (id INTEGER)")
            it.version = version
        }
        return other.readBytes()
    }
}
