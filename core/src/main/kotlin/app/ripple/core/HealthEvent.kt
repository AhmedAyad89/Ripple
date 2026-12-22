package app.ripple.core

import java.time.Duration
import java.time.OffsetDateTime

/** Something a watch or another app recorded, such as a night's sleep. The user never logs these. */
data class HealthEvent(
    /** The id of the record it came from. The same record read again takes the place of the earlier one. */
    val externalId: String,
    /** The package name of the app that recorded it. */
    val app: String,
    val start: OffsetDateTime,
    val end: OffsetDateTime,
    val data: HealthData
) {
    val duration: Duration get() = Duration.between(start, end)

    /** Sleep belongs to the morning it ends on, and anything else to the day it starts on. */
    val day: RippleDay get() = RippleDay.of(if (data is HealthData.Sleep) end else start)

    /** Time asleep, so without the time awake. For anything but sleep, all of it. */
    val asleep: Duration get() = duration - Duration.ofMinutes((data as? HealthData.Sleep)?.awakeMinutes?.toLong() ?: 0)

    internal fun overlaps(other: HealthEvent) = start < other.end && other.start < end
}

sealed interface HealthData {
    /** Minutes in each stage, or null when the watch recorded none. */
    data class Sleep(
        val awakeMinutes: Int? = null,
        val lightMinutes: Int? = null,
        val deepMinutes: Int? = null,
        val remMinutes: Int? = null
    ) : HealthData

    data class Workout(val name: String) : HealthData

    data class Steps(val count: Long) : HealthData

    /** Beats a minute, each with the seconds since the start. */
    data class HeartRate(val beats: List<Beat>) : HealthData {
        data class Beat(val second: Int, val bpm: Int)
    }

    data class RestingHeartRate(val bpm: Int) : HealthData

    /** RMSSD, in milliseconds. */
    data class HeartRateVariability(val millis: Double) : HealthData
}

const val GARMIN = "com.garmin.android.apps.connectmobile"

/**
 * These events, all of one kind, with each night or workout only once. Two that overlap are the same one, recorded by
 * two apps or twice by one: Garmin's counts, or else the longest.
 */
fun List<HealthEvent>.withoutDoubles(): List<HealthEvent> =
    sortedWith(compareByDescending<HealthEvent> { it.app == GARMIN }.thenByDescending { it.duration })
        .fold(emptyList<HealthEvent>()) { kept, next -> if (kept.any(next::overlaps)) kept else kept + next }
        .sortedBy { it.start }
