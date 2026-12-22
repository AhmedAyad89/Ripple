package app.ripple.work

import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlin.reflect.KClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What a job is doing. */
enum class JobState { Idle, Running, WaitingForConnection, WaitingToRetry }

/** Has [worker] do whatever waits for it, as soon as there is a connection. Only one of that [name] runs at a time. */
abstract class WakingJob(
    private val workManager: WorkManager,
    private val scope: CoroutineScope,
    private val name: String,
    private val worker: KClass<out CoroutineWorker>
) {
    val state: Flow<JobState> = workManager.getWorkInfosForUniqueWorkFlow(name).map { jobs ->
        val waiting = jobs.filter { it.state == WorkInfo.State.ENQUEUED }
        when {
            jobs.any { it.state == WorkInfo.State.RUNNING } -> JobState.Running
            waiting.any { it.runAttemptCount > 0 } -> JobState.WaitingToRetry
            waiting.isNotEmpty() -> JobState.WaitingForConnection
            else -> JobState.Idle
        }
    }.distinctUntilChanged()

    /** Call when there is something new for it, and when the app opens. */
    fun wake() {
        scope.launch {
            val running = workManager.getWorkInfosForUniqueWorkFlow(name).first().any {
                it.state == WorkInfo.State.RUNNING
            }
            // One that runs is never cut off, since that would pay Claude for the same twice; another follows it.
            // One that waits before trying again is replaced, so that what is new doesn't wait with it.
            val policy = if (running) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE
            val request = OneTimeWorkRequest.Builder(worker)
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .build()
            workManager.enqueueUniqueWork(name, policy, request)
        }
    }
}
