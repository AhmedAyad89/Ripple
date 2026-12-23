package app.ripple.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.ripple.backup.WeeklyBackup
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.Duration

/** Sees every day, and when the app opens, whether the weekly backup is due. When it isn't, that costs nothing. */
class BackupJob(private val workManager: WorkManager) {

    /** Call when the app opens, and when a folder was chosen. */
    fun wake() {
        // One that is running may have begun before that, so another follows it.
        workManager.enqueueUniqueWork(
            "backup-now",
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<BackupWorker>().build()
        )
        workManager.enqueueUniquePeriodicWork(
            "backup",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<BackupWorker>(Duration.ofDays(1)).build()
        )
    }
}

@HiltWorker
class BackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val weekly: WeeklyBackup
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        // One that failed is kept in mind there, and tried again the next day.
        weekly.keepUp()
        return Result.success()
    }
}
