package app.ripple.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.WorkManagerTestInitHelper
import app.ripple.claude.ClaudeReply
import app.ripple.core.EntryKind
import app.ripple.data.Entries
import app.ripple.data.Photos
import app.ripple.data.Readings
import app.ripple.data.TestClock
import app.ripple.data.inMemoryDatabase
import app.ripple.reading.FakeClaude
import app.ripple.reading.Reader
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CatchUpTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = inMemoryDatabase()
    private val clock = TestClock(Instant.parse("2026-12-21T14:00:00Z"))
    private val claude = FakeClaude()
    private val readings = Readings(database, clock)
    private val reader = Reader(claude, readings, Photos(context.filesDir))
    private val catchUp by lazy { CatchUp(workManager, CoroutineScope(Dispatchers.Unconfined)) }
    private val entries by lazy { Entries(database, clock, wake = catchUp::wake) }
    private val workManager by lazy { WorkManager.getInstance(context) }
    private val receipt = """{"title":"Receipt","occurredAt":null,"meal":null,"symptoms":[]}"""

    @Before
    fun startWorkManager() {
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker = CatchUpWorker(appContext, workerParameters, reader)
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setWorkerFactory(factory).build()
        )
    }

    @After
    fun close() = database.close()

    @Test
    fun `saving wakes the job, which waits for a connection`() = runBlocking {
        claude.answers(receipt)
        save("first")
        val job = job { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(0, claude.asked.size)

        connect(job)
        job { it.state == WorkInfo.State.SUCCEEDED }
        assertEquals(0, readings.pending().size)
    }

    @Test
    fun `after trouble it tries again, and a new entry doesn't wait for that`() = runBlocking {
        claude.answers(ClaudeReply.Offline)
        save("first")
        connect(job { it.state == WorkInfo.State.ENQUEUED })
        val waiting = job { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount == 1 }

        claude.answers(receipt)
        claude.answers(receipt)
        save("second")
        val fresh = job { it.id != waiting.id && it.state == WorkInfo.State.ENQUEUED }
        connect(fresh)
        job { it.id == fresh.id && it.state == WorkInfo.State.SUCCEEDED }
        assertEquals(0, readings.pending().size)
    }

    private suspend fun save(text: String) =
        entries.save(EntryKind.Free(text), OffsetDateTime.parse("2026-12-21T15:00:00+01:00"))

    private fun connect(job: WorkInfo) = WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(job.id)

    /** Waits for the job to be as told. */
    private suspend fun job(isSo: (WorkInfo) -> Boolean): WorkInfo = withTimeout(10_000) {
        workManager.getWorkInfosForUniqueWorkFlow("catch-up").first { it.any(isSo) }.first(isSo)
    }
}
