package app.ripple.ui.overview

import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.DayLevel
import app.ripple.core.Entry
import app.ripple.core.EntryKind
import app.ripple.core.GlucoseDay
import app.ripple.core.GlucoseReading
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.RippleDay
import app.ripple.core.Severity
import java.time.Duration
import java.time.OffsetDateTime

/** What Overview draws of a day. One without anything is only a gap. */
data class DaySummary(
    val day: RippleDay,
    /** How many entries the user logged, read or not. */
    val logged: Int,
    /** All of a day's sleep, naps too. Null when no night was recorded, which doesn't mean there was none. */
    val slept: Duration?,
    val meals: List<Moment<Unit>>,
    val gut: List<Moment<Severity>>,
    val otherSymptoms: List<Moment<Severity>>,
    val movements: List<Moment<BristolForm>>,
    val sleep: List<HealthEvent>,
    val workouts: List<HealthEvent>,
    val glucose: GlucoseDay? = null,
    /** Only those that are known. */
    val levels: Map<Axis, DayLevel> = emptyMap()
)

/** How many minutes. */
val DaySummary.trained: Long get() = workouts.sumOf { it.duration.toMinutes() }

/** Of the nights that were recorded. Null when none was. */
fun List<DaySummary>.meanSleep(): Duration? = mapNotNull {
    it.slept
}.ifEmpty { null }?.let { nights -> nights.reduce(Duration::plus).dividedBy(nights.size.toLong()) }

/** Each two that follow one another, for a line to join. It breaks where one is missing. */
fun <T : Any> List<T?>.joined(): List<Pair<T, T>> =
    zipWithNext { from, to -> if (from != null && to != null) from to to else null }.filterNotNull()

/** Something at an [hour] of its day, counted from midnight, so that 01:30 the night after is 25.5. */
data class Moment<out T>(val hour: Float, val what: T)

/** The first and last hour a day is drawn from and to. A day ends at 02:00. */
val HOURS_OF_DAY = 0f..26f

/** From 1 for the mildest to 3, as tall as it is drawn. */
val Severity.strength: Int
    get() = when (this) {
        Severity.Good -> 0
        Severity.Mild -> 1
        Severity.Moderate -> 2
        Severity.Severe -> 3
    }

fun OffsetDateTime.hourOf(day: RippleDay): Float =
    Duration.between(day.date.atStartOfDay(), toLocalDateTime()).seconds / 3600f

/** One for each day from [first] to [last]. */
fun summarize(
    first: RippleDay,
    last: RippleDay,
    entries: List<Entry>,
    recorded: List<HealthEvent>,
    glucose: Map<RippleDay, GlucoseDay> = emptyMap(),
    levels: Map<RippleDay, Map<Axis, DayLevel>> = emptyMap()
): List<DaySummary> {
    val entriesOf = entries.groupBy { it.day }
    val recordedOf = recorded.groupBy { it.day }
    return generateSequence(first) { it + 1 }.takeWhile { it <= last }.map { day ->
        summarize(day, entriesOf[day].orEmpty(), recordedOf[day].orEmpty())
            .copy(glucose = glucose[day], levels = levels[day].orEmpty())
    }.toList()
}

private fun summarize(day: RippleDay, entries: List<Entry>, recorded: List<HealthEvent>): DaySummary {
    val byTime = entries.sortedBy { it.occurredAt.toInstant() }
    // A good report is worth reading in the list, but it is no symptom.
    val symptoms = byTime.flatMap { entry ->
        entry.reading?.symptoms.orEmpty().filter { it.severity != Severity.Good }.map { symptom ->
            // One that began the evening before is drawn where it was logged.
            val at = symptom.startedAt?.takeIf { RippleDay.of(it) == day } ?: entry.occurredAt
            symptom.axis to Moment(at.hourOf(day), symptom.severity)
        }
    }
    val sleep = recorded.filter { it.data is HealthData.Sleep }
    return DaySummary(
        day = day,
        logged = entries.size,
        slept = sleep.takeIf { all -> all.any { it.isNight(day) } }?.map { it.asleep }?.reduce(Duration::plus),
        meals = byTime.filter { it.reading?.meal != null }.map { Moment(it.occurredAt.hourOf(day), Unit) },
        gut = symptoms.filter { it.first == Axis.Gut }.map { it.second },
        otherSymptoms = symptoms.filter { it.first != Axis.Gut }.map { it.second },
        movements = byTime.mapNotNull { entry ->
            (entry.kind as? EntryKind.BowelMovement)?.let { Moment(entry.occurredAt.hourOf(day), it.form) }
        },
        sleep = sleep,
        workouts = recorded.filter { it.data is HealthData.Workout }
    )
}

/** Anything shorter by day is a nap, as when the watch was off at night. */
private fun HealthEvent.isNight(day: RippleDay) =
    asleep >= Duration.ofHours(3) || (start.hourOf(day) < 6 && end.hourOf(day) > 0)

/**
 * Runs of readings that a line may join: from one sensor, without a silence, and by one clock. A run of another name
 * goes on where one ends, since old Ripple filled gaps with readings that don't say which sensor they are from.
 */
fun stretches(readings: List<GlucoseReading>): List<List<GlucoseReading>> {
    val ofOneSensor = readings.groupBy { it.sensor }.values.flatMap { ofOne ->
        ofOne.map { listOf(it) }.joinedWhereOneGoesOn()
    }
    return ofOneSensor.sortedBy { it.first().at.toInstant() }.joinedWhereOneGoesOn()
}

/** Each run is put behind the one that ended last before it, if that is not too long ago. */
private fun List<List<GlucoseReading>>.joinedWhereOneGoesOn(): List<List<GlucoseReading>> {
    val joined = mutableListOf<MutableList<GlucoseReading>>()
    for (run in this) {
        val next = run.first().at
        val before = joined
            .filter { it.last().at.offset == next.offset && it.last().at < next }
            .maxByOrNull { it.last().at }
            ?.takeIf { Duration.between(it.last().at, next) < A_SILENCE }
        if (before != null) before += run else joined += run.toMutableList()
    }
    return joined
}

/** Sensors send every 1 to 5 minutes. After a longer silence nobody knows what it did meanwhile. */
private val A_SILENCE = Duration.ofMinutes(20)

/** The middle half of these nights, or null when there are too few to call anything usual. */
fun usualSleep(nights: List<Duration>): ClosedRange<Duration>? {
    if (nights.size < 7) return null
    val sorted = nights.sorted()
    return sorted[sorted.size / 4]..sorted[(sorted.size - 1) - sorted.size / 4]
}
