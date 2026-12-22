package app.ripple.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.ripple.coach.AnswerOutcome
import app.ripple.coach.Coach
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope

/** Has the coach answer whatever the user said to it, also when they have left the app by then. */
class Answering(workManager: WorkManager, scope: CoroutineScope) :
    WakingJob(workManager, scope, "coach-answer", AnsweringWorker::class)

@HiltWorker
class AnsweringWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val coach: Coach
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = when (coach.answer()) {
        AnswerOutcome.Done, AnswerOutcome.KeyTrouble -> Result.success()

        // The coach counts its tries, and leaves a message without an answer after a few.
        AnswerOutcome.Offline, AnswerOutcome.Busy -> Result.retry()
    }
}
