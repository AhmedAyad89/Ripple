package app.ripple.core

import java.time.Duration
import java.time.OffsetDateTime

/** Something in the record that says how a day went. */
sealed interface Evidence {
    val at: OffsetDateTime

    data class Tapped(override val at: OffsetDateTime, val tap: EntryKind.DayTap) : Evidence

    data class Moved(override val at: OffsetDateTime, val movement: EntryKind.BowelMovement) : Evidence

    /** A symptom or a feeling, as the AI read it in the user's words. */
    data class Felt(override val at: OffsetDateTime, val axis: Axis, val severity: Severity) : Evidence
}

/** How a day went on one axis: as the user tapped it, or else as the app guesses. */
data class DayLevel(val level: Level, val isTapped: Boolean)

/**
 * The levels of every day that [evidence] or the [nights] on the watch say something about. The same record always gives
 * the same days. An axis nothing is known of is left out, and so is a day without any: that is a gap, not a fine day.
 *
 * The rules are a first guess, to be tuned against days that were tapped by hand. A tap sets its axis, whatever else
 * there is; of two for the same axis the later in the list counts. Without one, the worst that is known of the day does.
 */
fun buildDays(
    evidence: List<Evidence>,
    nights: Map<RippleDay, Duration> = emptyMap()
): Map<RippleDay, Map<Axis, DayLevel>> {
    val evidenceOf = evidence.groupBy { it.day }
    val sleepOf = levelsOf(nights)
    return (evidenceOf.keys + sleepOf.keys).associateWith { buildDay(evidenceOf[it].orEmpty(), sleepOf[it]) }
}

private fun buildDay(evidence: List<Evidence>, sleep: Level?): Map<Axis, DayLevel> {
    val tapped = evidence.filterIsInstance<Evidence.Tapped>().associate { it.tap.axis to it.tap.level }
    val guesses = (evidence.mapNotNull { it.guess() } + listOfNotNull(sleep?.let { Axis.Sleep to it }))
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, levels) -> levels.max() }
    // A day that was fine all in all, with no word of the gut, was fine for the gut too.
    val gut = if (tapped[Axis.Overall] == Level.Fine) mapOf(Axis.Gut to Level.Fine) else emptyMap()
    return (gut + guesses).mapValues { DayLevel(it.value, isTapped = false) } +
        tapped.mapValues { DayLevel(it.value, isTapped = true) }
}

/** What it says when nothing was tapped. */
private fun Evidence.guess(): Pair<Axis, Level>? = when (this) {
    is Evidence.Tapped -> null

    is Evidence.Moved -> Axis.Gut to when {
        !movement.form.isOff -> Level.Fine
        movement.urgent -> Level.Bad
        else -> Level.Meh
    }

    is Evidence.Felt -> axis to when (severity) {
        Severity.Good -> Level.Fine
        Severity.Mild -> Level.Meh
        Severity.Moderate, Severity.Severe -> Level.Bad
    }
}

/**
 * How long a usual night is on each of [days]: the median of up to 28 recorded [nights] before it. The first few days
 * have none.
 */
fun usualSleep(nights: Map<RippleDay, Duration>, days: Iterable<RippleDay>): Map<RippleDay, Duration> {
    val inOrder = nights.toSortedMap()
    return days.mapNotNull { day ->
        val before = inOrder.headMap(day).values.toList().takeLast(NIGHTS).sorted()
        if (before.size < FEWEST_NIGHTS) return@mapNotNull null
        day to (before[(before.size - 1) / 2] + before[before.size / 2]).dividedBy(2)
    }.toMap()
}

/** How each night was against the usual one. The numbers were chosen before there were real nights to try them on. */
private fun levelsOf(nights: Map<RippleDay, Duration>): Map<RippleDay, Level> =
    usualSleep(nights, nights.keys).mapValues { (day, usual) ->
        val missing = usual - nights.getValue(day)
        when {
            missing >= FAR_SHORT_OF_USUAL -> Level.Bad
            missing >= SHORT_OF_USUAL -> Level.Meh
            else -> Level.Fine
        }
    }

/** A night that is this much shorter than usual is no longer fine. */
val SHORT_OF_USUAL: Duration = Duration.ofMinutes(45)

/** A night that is this much shorter than usual is bad. */
val FAR_SHORT_OF_USUAL: Duration = Duration.ofMinutes(90)

private const val NIGHTS = 28
private const val FEWEST_NIGHTS = 7

/** A note on sleep from after midnight is about the night that has begun, which belongs to the morning it ends on. */
private val Evidence.day: RippleDay
    get() = if (this is Evidence.Felt && axis == Axis.Sleep) RippleDay(at.toLocalDate()) else RippleDay.of(at)
