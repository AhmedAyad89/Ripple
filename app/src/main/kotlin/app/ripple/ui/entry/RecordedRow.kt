package app.ripple.ui.entry

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.ripple.R
import app.ripple.core.GARMIN
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.ui.clock
import app.ripple.ui.hoursAndMinutes
import app.ripple.ui.parts.EntryRow

/** A night's sleep or a workout in a day's list. There is nothing to correct, so it opens nothing. */
@Composable
fun RecordedRow(event: HealthEvent) {
    when (val data = event.data) {
        is HealthData.Sleep -> EntryRow(
            R.drawable.ic_sleep,
            title = stringResource(R.string.slept, event.asleep.hoursAndMinutes()),
            detail = stringResource(R.string.slept_detail, event.start.clock(), event.end.clock(), event.appName),
            time = event.end.clock(),
            onClick = null
        )

        is HealthData.Workout -> EntryRow(
            R.drawable.ic_workout,
            title = data.name,
            detail = stringResource(R.string.workout_detail, event.duration.toMinutes(), event.appName),
            time = event.start.clock(),
            onClick = null
        )

        // Too many in a day to list.
        is HealthData.Steps, is HealthData.HeartRate, is HealthData.RestingHeartRate,
        is HealthData.HeartRateVariability -> Unit
    }
}

/** Another app than Garmin goes by the last part of its package name, which is mostly close enough. */
private val HealthEvent.appName
    get() = if (app == GARMIN) "Garmin" else app.substringAfterLast('.').replaceFirstChar { it.uppercase() }
