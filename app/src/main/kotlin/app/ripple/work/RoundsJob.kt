package app.ripple.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.ripple.coach.RoundOutcome
import app.ripple.coach.Rounds
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.Duration

/** Lets the coach see every few hours whether a look of its own is due. When none is, that costs nothing. */
class RoundsJob(private val workManager: WorkManager) {
    /** Call when the app opens. */
    fun keepGoing() {
        workManager.enqueueUniquePeriodicWork(
            "coach-rounds",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RoundsWorker>(Duration.ofHours(3))
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .build()
        )
    }
}

@HiltWorker
class RoundsWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val rounds: Rounds,
    private val notification: WeeklyNotification
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = when (rounds.run()) {
        RoundOutcome.Nothing -> Result.success()

        RoundOutcome.WeeklyNote -> {
            notification.show()
            Result.success()
        }

        RoundOutcome.TryAgain -> Result.retry()
    }
}
