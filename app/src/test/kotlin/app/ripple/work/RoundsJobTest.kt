package app.ripple.work

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import app.ripple.claude.ClaudeReply
import app.ripple.core.EntryKind
import app.ripple.ui.TestApp
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class RoundsJobTest {
    private val app = TestApp()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val notifications = context.getSystemService(NotificationManager::class.java)

    @Test
    fun `a new weekly note is told of once, if the user lets it`() = runBlocking {
        app.messages.say("Hi")
        app.claude.says("Hello")
        app.coach.answer()
        app.entries.save(EntryKind.Free("soup"), app.now.minusDays(3))
        app.claude.answers(ClaudeReply.Unusable)
        app.reader.catchUp()
        app.claude.says("A quiet week.")
        assertEquals(Result.success(), run())
        assertEquals("not allowed yet", 0, notifications.activeNotifications.size)

        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.clock.now += Duration.ofDays(7)
        app.entries.save(EntryKind.Free("rice"), app.now.minusDays(3))
        app.claude.answers(ClaudeReply.Unusable)
        app.reader.catchUp()
        app.claude.says("A quiet week.")
        run()
        val shown = notifications.activeNotifications.single().notification
        assertEquals("Your weekly note is ready", shown.extras.getString("android.title"))
        assertEquals(
            WeeklyNotification.OPEN_COACH,
            shadowOf(shown.contentIntent).savedIntent.action
        )

        notifications.cancelAll()
        assertEquals("nothing is due", Result.success(), run())
        assertEquals(0, notifications.activeNotifications.size)
    }

    private suspend fun run(): Result {
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ) = RoundsWorker(appContext, workerParameters, app.rounds, WeeklyNotification(appContext))
        }
        return TestListenableWorkerBuilder<RoundsWorker>(context).setWorkerFactory(factory).build().doWork()
    }
}
