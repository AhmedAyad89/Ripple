package app.ripple.core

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
 * The levels of every day that [evidence] says something about. The same evidence always gives the same days. An axis
 * nothing is known of is left out, and so is a day without any: that is a gap, not a fine day.
 *
 * The rules are a first guess, to be tuned against days that were tapped by hand. A tap sets its axis, whatever else
 * there is; of two for the same axis the later in the list counts. Without one, the worst that is known of the day does.
 */
fun buildDays(evidence: List<Evidence>): Map<RippleDay, Map<Axis, DayLevel>> =
    evidence.groupBy { it.day }.mapValues { (_, all) -> buildDay(all) }

private fun buildDay(evidence: List<Evidence>): Map<Axis, DayLevel> {
    val tapped = evidence.filterIsInstance<Evidence.Tapped>().associate { it.tap.axis to it.tap.level }
    val guesses = evidence.mapNotNull { it.guess() }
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

/** A note on sleep from after midnight is about the night that has begun, which belongs to the morning it ends on. */
private val Evidence.day: RippleDay
    get() = if (this is Evidence.Felt && axis == Axis.Sleep) RippleDay(at.toLocalDate()) else RippleDay.of(at)
