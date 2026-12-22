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

    /** Whether both are the same night or workout: they share at least half of the longer one. */
    internal fun isSameAs(other: HealthEvent): Boolean {
        val shared = Duration.between(maxOf(start, other.start, BY_INSTANT), minOf(end, other.end, BY_INSTANT))
        return shared > Duration.ZERO && shared.multipliedBy(2) >= maxOf(duration, other.duration)
    }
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

private val BY_INSTANT = OffsetDateTime.timeLineOrder()

/**
 * How long the user slept, by day. Naps are added to the night they come after, and a day with only a nap has none, as
 * when the watch was off at night.
 */
fun List<HealthEvent>.nights(): Map<RippleDay, Duration> = filter { it.data is HealthData.Sleep }
    .groupBy { it.day }
    .filter { (_, sleep) -> sleep.any { it.isNight } }
    .mapValues { (_, sleep) -> sleep.map { it.asleep }.reduce(Duration::plus) }

/** It is long, or partly between midnight and six. */
private val HealthEvent.isNight: Boolean
    get() = asleep >= Duration.ofHours(3) ||
        (start.toLocalDateTime() < day.date.atTime(6, 0) && end.toLocalDateTime() > day.date.atStartOfDay())

/** Which of two that are the same counts: Garmin's, or else the longest. The rest only makes it always the same one. */
private val BEST_FIRST = compareByDescending<HealthEvent> { it.app == GARMIN }
    .thenByDescending { it.duration }
    .thenBy(BY_INSTANT) { it.start }
    .thenBy { it.externalId }

/** These events, all of one kind, with each night or workout only once, though two apps or one app twice recorded it. */
fun List<HealthEvent>.withoutDoubles(): List<HealthEvent> = sortedWith(BEST_FIRST)
    .fold(emptyList<HealthEvent>()) { kept, next -> if (kept.any(next::isSameAs)) kept else kept + next }
    .sortedBy { it.start }
