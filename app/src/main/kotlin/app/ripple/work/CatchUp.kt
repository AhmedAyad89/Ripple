package app.ripple.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.ripple.reading.ReadOutcome
import app.ripple.reading.Reader
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope

/** Has the AI read whatever waits for it. */
class CatchUp(workManager: WorkManager, scope: CoroutineScope) :
    WakingJob(workManager, scope, "catch-up", CatchUpWorker::class)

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
