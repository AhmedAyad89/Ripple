package app.ripple.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import app.ripple.claude.ClaudeReply
import app.ripple.data.Message
import app.ripple.ui.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AnsweringTest {
    private val app = TestApp()

    @Test
    fun `it tries again for as long as there is no connection, but only a few times when Claude is busy`() =
        runBlocking {
            app.messages.say("Hello?")
            assertEquals(Result.retry(), run(ClaudeReply.Offline, tries = 9))
            assertEquals(Result.retry(), run(ClaudeReply.Busy, tries = 0))
            assertEquals("a key is not mended by trying", Result.success(), run(ClaudeReply.KeyTrouble, tries = 0))
            assertEquals(Message.State.Waiting, state())

            assertEquals(Result.success(), run(ClaudeReply.Busy, tries = 3))
            assertEquals(Message.State.Failed, state())
        }

    private suspend fun state() = app.messages.all.first().single().state

    private suspend fun run(reply: ClaudeReply<Nothing>, tries: Int): Result {
        app.claude.says { reply }
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker = AnsweringWorker(appContext, workerParameters, app.coach)
        }
        return TestListenableWorkerBuilder<AnsweringWorker>(ApplicationProvider.getApplicationContext())
            .setWorkerFactory(factory)
            .setRunAttemptCount(tries)
            .build()
            .doWork()
    }
}
