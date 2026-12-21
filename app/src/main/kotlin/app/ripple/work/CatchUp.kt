package app.ripple.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.ripple.reading.ReadOutcome
import app.ripple.reading.Reader
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What the catch-up job is doing. */
enum class CatchUpState { Idle, Reading, WaitingForConnection, WaitingToRetry }

/** Has the AI read whatever waits for it, as soon as there is a connection. */
class CatchUp(private val workManager: WorkManager, private val scope: CoroutineScope) {

    val state: Flow<CatchUpState> = workManager.getWorkInfosForUniqueWorkFlow(NAME).map { jobs ->
        val waiting = jobs.filter { it.state == WorkInfo.State.ENQUEUED }
        when {
            jobs.any { it.state == WorkInfo.State.RUNNING } -> CatchUpState.Reading
            waiting.any { it.runAttemptCount > 0 } -> CatchUpState.WaitingToRetry
            waiting.isNotEmpty() -> CatchUpState.WaitingForConnection
            else -> CatchUpState.Idle
        }
    }.distinctUntilChanged()

    /** Call when there is something new to read, and when the app opens. */
    fun wake() {
        scope.launch {
            val running = workManager.getWorkInfosForUniqueWorkFlow(NAME).first().any {
                it.state == WorkInfo.State.RUNNING
            }
            // A job that is reading is never cut off, since that would pay for the same reading twice; another follows it.
            // One that waits before trying again is replaced, so that a new entry doesn't wait with it.
            val policy = if (running) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE
            val request = OneTimeWorkRequestBuilder<CatchUpWorker>()
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .build()
            workManager.enqueueUniqueWork(NAME, policy, request)
        }
    }

    private companion object {
        const val NAME = "catch-up"
    }
}

@HiltWorker
class CatchUpWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val reader: Reader
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = when (reader.catchUp()) {
        // Trying again can't mend a key. A new one, or opening the app, wakes this job again.
        ReadOutcome.Done, ReadOutcome.KeyTrouble -> Result.success()

        ReadOutcome.Offline, ReadOutcome.Busy -> Result.retry()
    }
}
