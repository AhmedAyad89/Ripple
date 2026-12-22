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
import app.ripple.imports.HealthImport
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.Duration

/** Brings over what other apps recorded: when Ripple opens, and every few hours if the user allowed that. */
class ImportJobs(private val workManager: WorkManager) {

    /** Call when the app opens, and when there is something new to read from. */
    fun wake() {
        // One that is running may have begun before that, so another follows it.
        workManager.enqueueUniqueWork(
            NOW,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<ImportWorker>().build()
        )
        // Does nothing as long as there is nothing it may read, so it needn't be switched off.
        workManager.enqueueUniquePeriodicWork(
            NOW_AND_THEN,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ImportWorker>(Duration.ofHours(4)).build()
        )
    }

    private companion object {
        const val NOW = "import-now"
        const val NOW_AND_THEN = "import"
    }
}

@HiltWorker
class ImportWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val health: HealthImport
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        // When it fails, the next time the app opens or the next few hours are soon enough.
        health.sync()
        return Result.success()
    }
}
