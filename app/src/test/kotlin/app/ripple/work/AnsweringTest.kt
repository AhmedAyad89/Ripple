package app.ripple.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import app.ripple.claude.ClaudeReply
import app.ripple.claude.Said
import app.ripple.claude.ToolCall
import app.ripple.claude.ToolResult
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
    fun `it goes on trying without a connection, but only a few times once an answer had begun`() = runBlocking {
        app.messages.say("Hello?")
        repeat(9) { assertEquals(Result.retry(), attempt { ClaudeReply.Offline }) }
        assertEquals("a key is not mended by trying", Result.success(), attempt { ClaudeReply.KeyTrouble })
        assertEquals(0, message().tries)

        assertEquals(Result.retry(), attempt { ClaudeReply.Busy })
        repeat(3) {
            val result = attempt { use ->
                use(ToolCall("run_query", mapOf("sql" to "SELECT 1")))
                ClaudeReply.Offline
            }
            assertEquals(Result.retry(), result)
        }
        assertEquals(Message.State.Waiting, message().state)
        assertEquals("not asked again", Result.success(), attempt(null))
        assertEquals(Message.State.Failed, message().state)
    }

    private suspend fun message() = app.messages.all.first().single()

    private suspend fun attempt(says: (suspend (suspend (ToolCall) -> ToolResult) -> ClaudeReply<Said>)?): Result {
        if (says != null) app.claude.says(says)
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker = AnsweringWorker(appContext, workerParameters, app.coach)
        }
        return TestListenableWorkerBuilder<AnsweringWorker>(ApplicationProvider.getApplicationContext())
            .setWorkerFactory(factory)
            .build()
            .doWork()
    }
}
