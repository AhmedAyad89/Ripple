package app.ripple.days

import android.util.Log
import app.ripple.core.buildDays
import app.ripple.data.Days
import app.ripple.data.HealthEvents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retry

/**
 * Keeps the levels of the days in step with the record. All days are built anew each time something changes, which is
 * quick, and so none can be forgotten: not the day an entry was moved away from, nor any after the rules change.
 */
class DayBuild(private val days: Days, private val health: HealthEvents) {

    /** Builds the days now, and again after every change, until it is cancelled. */
    suspend fun keepUp() = combine(days.evidence, health.nights, ::Pair)
        // What changes during a build is all taken in by the next one.
        .conflate()
        .onEach { (evidence, nights) -> days.keep(buildDays(evidence, nights)) }
        .retry {
            Log.w("DayBuild", "Could not build the days, as when the phone is full", it)
            delay(60_000)
            true
        }
        .flowOn(Dispatchers.Default)
        .collect()
}
