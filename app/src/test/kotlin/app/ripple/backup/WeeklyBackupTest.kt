package app.ripple.backup

import android.content.Context
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import app.ripple.core.EntryKind
import app.ripple.data.Entries
import app.ripple.data.Photos
import app.ripple.data.RecordSummary
import app.ripple.data.RippleDatabase
import app.ripple.data.TestClock
import app.ripple.work.BackupWorker
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WeeklyBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = TestClock(Instant.parse("2026-12-21T14:00:00Z"))
    private val database = RippleDatabase.open(context)
    private val preferences = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
    private val photos = Photos(File(context.filesDir, "photos"))
    private val backup = Backup(context, database, photos, clock, preferences, restart = {})
    private val weekly = anotherStart()
    private val folder = FakeFolder.setUp()

    /** What is remembered has to be enough after the app was closed. */
    private fun anotherStart() = WeeklyBackup(context, backup, clock, preferences)

    private fun days(days: Long) {
        clock.now += Duration.ofDays(days)
    }

    @After
    fun close() = database.close()

    @Test
    fun `a backup is made at once, then every week, and can be restored from`() = runBlocking {
        log("soup")
        val logged = clock.now
        assertEquals(Result.success(), run())
        assertEquals("no folder yet", emptyList<String>(), folder.names())

        weekly.use(folder.tree)
        assertEquals(BackupFolder("Ripple", LocalDate.now(clock), last = null, failed = false), weekly.folder.value)
        run()
        assertEquals(listOf("ripple-weekly-2026-12-21.zip"), folder.names())
        assertEquals(LocalDate.parse("2026-12-21"), weekly.folder.value?.last)
        assertNull("it is not the user's own export", backup.lastExport.value)
        val zip = folder.file("ripple-weekly-2026-12-21.zip")
        assertEquals(Found.Export(RecordSummary(1, logged)), backup.look { zip.inputStream() })

        days(6)
        run()
        assertEquals("not due", 1, folder.names().size)
        days(1)
        run()
        assertEquals(listOf("ripple-weekly-2026-12-21.zip", "ripple-weekly-2026-12-28.zip"), folder.names())
    }

    @Test
    fun `the last two are kept, and what others put in the folder`() = runBlocking {
        folder.file("ripple-2026-01-01.zip").writeText("the user's own export")
        weekly.use(folder.tree)
        repeat(4) {
            anotherStart().keepUp()
            days(7)
        }
        assertEquals(
            listOf("ripple-2026-01-01.zip", "ripple-weekly-2027-01-04.zip", "ripple-weekly-2027-01-11.zip"),
            folder.names()
        )
    }

    @Test
    fun `one that fails is cleared away, costs no older one, and is tried again the next day`() = runBlocking {
        weekly.use(folder.tree)
        weekly.keepUp()
        days(7)
        folder.isFull = true
        weekly.keepUp()
        assertEquals(listOf("ripple-weekly-2026-12-21.zip"), folder.names())
        assertTrue(weekly.folder.value!!.failed)
        assertEquals(LocalDate.parse("2026-12-21"), weekly.folder.value?.last)

        folder.isFull = false
        weekly.keepUp()
        assertEquals("not twice on one day", 1, folder.names().size)
        days(1)
        weekly.keepUp()
        assertEquals(listOf("ripple-weekly-2026-12-21.zip", "ripple-weekly-2026-12-29.zip"), folder.names())
        assertFalse(weekly.folder.value!!.failed)
    }

    @Test
    fun `choosing the folder again tries at once`() = runBlocking {
        weekly.use(folder.tree)
        folder.isGone = true
        weekly.keepUp()
        assertTrue(weekly.folder.value!!.failed)
        folder.isGone = false
        weekly.use(folder.tree)
        weekly.keepUp()
        assertEquals(listOf("ripple-weekly-2026-12-21.zip"), folder.names())
    }

    @Test
    fun `a clock that was wrong doesn't stop the backups`() = runBlocking {
        weekly.use(folder.tree)
        days(400)
        weekly.keepUp()
        days(-400)
        weekly.keepUp()
        assertEquals(LocalDate.parse("2026-12-21"), weekly.folder.value?.last)
    }

    @Test
    fun `a damaged record is not backed up, and costs no good backup`() = runBlocking {
        log("soup")
        weekly.use(folder.tree)
        weekly.keepUp()
        val file = RippleDatabase.file(context)
        val whole = file.readBytes()
        file.writeBytes(whole.copyOf().also { it.fill(7, whole.size / 2, whole.size / 2 + 12_000) })
        repeat(3) {
            days(7)
            weekly.keepUp()
        }
        assertEquals(listOf("ripple-weekly-2026-12-21.zip"), folder.names())
        assertTrue(weekly.folder.value!!.failed)
        file.writeBytes(whole)
    }

    @Test
    fun `the backup that holds more entries is kept when the record has lost some`() = runBlocking {
        val soup = log("soup")
        log("rice")
        weekly.use(folder.tree)
        weekly.keepUp()
        Entries(database, clock, wake = {}).delete(soup)
        repeat(4) {
            days(7)
            weekly.keepUp()
        }
        val lastTwo = listOf("ripple-weekly-2027-01-11.zip", "ripple-weekly-2027-01-18.zip")
        assertEquals(listOf("ripple-weekly-2026-12-21.zip") + lastTwo, folder.names())
        log("tea")
        days(7)
        weekly.keepUp()
        assertEquals("as many again", listOf(lastTwo[1], "ripple-weekly-2027-01-25.zip"), folder.names())
    }

    @Test
    fun `one made again after the user deleted it is kept`() = runBlocking {
        repeat(4) {
            weekly.use(folder.tree)
            weekly.keepUp()
            assertEquals(listOf("ripple-weekly-2026-12-21.zip"), folder.names())
            folder.file("ripple-weekly-2026-12-21.zip").delete()
        }
    }

    @Test
    fun `one the user deleted doesn't count as one of the two`() = runBlocking {
        weekly.use(folder.tree)
        weekly.keepUp()
        days(7)
        weekly.keepUp()
        folder.file("ripple-weekly-2026-12-28.zip").delete()
        days(7)
        weekly.keepUp()
        assertEquals(listOf("ripple-weekly-2026-12-21.zip", "ripple-weekly-2027-01-04.zip"), folder.names())
    }

    @Test
    fun `several on one day push out no earlier one`() = runBlocking {
        weekly.use(folder.tree)
        weekly.keepUp()
        days(7)
        repeat(3) {
            weekly.use(folder.tree)
            weekly.keepUp()
        }
        assertEquals(2, folder.names().size)
        assertTrue("ripple-weekly-2026-12-21.zip" in folder.names())
    }

    @Test
    fun `one that Android stops is still finished and counted`() = runBlocking {
        weekly.use(folder.tree)
        val job = launch(Dispatchers.Default) { weekly.keepUp() }
        weekly.isRunning.first { it }
        job.cancelAndJoin()
        assertEquals(LocalDate.parse("2026-12-21"), weekly.folder.value?.last)
        assertFalse(weekly.folder.value!!.failed)
        assertEquals(1, folder.names().size)
    }

    @Test
    fun `one that ends with the app is said, and tried again the next day`() = runBlocking {
        weekly.use(folder.tree)
        weekly.keepUp()
        leaveHalf()
        val next = anotherStart()
        assertTrue(next.folder.value!!.failed)
        days(1)
        next.keepUp()
        assertFalse(next.folder.value!!.failed)
        assertEquals(listOf("ripple-weekly-2026-12-21.zip", "ripple-weekly-2026-12-22.zip"), folder.names())
    }

    @Test
    fun `another folder leaves the backups in the first, but not half a one`() = runBlocking {
        weekly.use(folder.tree)
        weekly.keepUp()
        leaveHalf()
        val other = DocumentsContract.buildTreeDocumentUri(folder.tree.authority, "other")
        weekly.use(other)
        assertEquals(listOf("ripple-weekly-2026-12-21.zip"), folder.names())
        assertEquals(listOf(other), context.contentResolver.persistedUriPermissions.map { it.uri })
        assertNull(weekly.folder.value?.last)
        assertFalse(weekly.folder.value!!.failed)
    }

    /** As it is when the app is ended in the middle of writing. */
    private fun leaveHalf() {
        folder.file("half.zip").writeText("half")
        val half = DocumentsContract.buildDocumentUriUsingTree(folder.tree, "half.zip")
        preferences.edit {
            putString("weekly_unfinished", "$half")
            putString("weekly_tried", "${LocalDate.now(clock)}")
            putBoolean("weekly_failed", true)
        }
    }

    private suspend fun log(words: String) =
        Entries(database, clock, wake = {}).save(EntryKind.Free(words), OffsetDateTime.now(clock))

    @Test
    fun `turned off it stops, and leaves the backups`() = runBlocking {
        weekly.use(folder.tree)
        weekly.keepUp()
        weekly.turnOff()
        assertNull(weekly.folder.value)
        assertEquals(emptyList<Any>(), context.contentResolver.persistedUriPermissions)
        days(30)
        anotherStart().keepUp()
        assertEquals(listOf("ripple-weekly-2026-12-21.zip"), folder.names())
    }

    @Test
    fun `it is late after two weeks without one, also when there never was one`() {
        val chosen = LocalDate.parse("2026-12-01")
        val never = BackupFolder("Ripple", chosen, last = null, failed = false)
        assertFalse(never.isLate(LocalDate.parse("2026-12-14")))
        assertTrue(never.isLate(LocalDate.parse("2026-12-15")))
        assertFalse(never.copy(last = LocalDate.parse("2026-12-02")).isLate(LocalDate.parse("2026-12-15")))
    }

    private suspend fun run(): Result {
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ) = BackupWorker(appContext, workerParameters, weekly)
        }
        return TestListenableWorkerBuilder<BackupWorker>(context).setWorkerFactory(factory).build().doWork()
    }
}
