package app.ripple.core

import java.time.Instant
import java.time.OffsetDateTime

@JvmInline
value class EntryId(val value: Long)

/** One thing logged, as it stands now: what was first saved, what the AI read in it, and every correction since. */
data class Entry(
    val id: EntryId,
    /** The time in effect, with the offset in force where it was logged. */
    val occurredAt: OffsetDateTime,
    val timeFrom: TimeFrom,
    val createdAt: Instant,
    val status: ReadingStatus,
    val kind: EntryKind,
    /** Null until the AI has read it. While a correction waits to be read, this is still the earlier reading. */
    val reading: Reading? = null,
    /** In the order they were made. */
    val corrections: List<Correction> = emptyList()
) {
    val day: RippleDay get() = RippleDay.of(occurredAt)
}

/** How the user said the day was, from the entries of one day. */
fun List<Entry>.tappedLevels(): Map<Axis, Level> =
    map { it.kind }.filterIsInstance<EntryKind.DayTap>().associate { it.axis to it.level }

/**
 * What an entry of the user's own words goes by: the name of its [meal], or else its [words], or else what the AI
 * called it. Null for a photo that nothing is known of.
 */
fun titleOf(meal: String?, words: String, read: String?): String? = meal ?: words.trim().ifEmpty { null } ?: read

/** Where an entry's time comes from, strongest first: a tap beats words, and words beat the moment it was saved. */
enum class TimeFrom { Tapped, Words, Saved }

/** Where an entry stands with the AI reading. Kinds that need no reading are [Ready] at once. */
enum class ReadingStatus { Pending, Ready, Failed }

sealed interface EntryKind {
    /** Words, photos or both. [photos] are file names in the app's private photo folder, in order. */
    data class Free(val text: String, val photos: List<String> = emptyList()) : EntryKind {
        init {
            require(text.isNotBlank() || photos.isNotEmpty()) { "An entry needs words or a photo" }
        }
    }

    data class BowelMovement(val form: BristolForm, val urgent: Boolean) : EntryKind

    /** The user's own answer to "how was today". */
    data class DayTap(val axis: Axis, val level: Level) : EntryKind
}

/** The Bristol stool scale: 1 is hardest, 7 is loosest. */
@JvmInline
value class BristolForm(val value: Int) {
    init {
        require(value in 1..7) { "Bristol forms run from 1 to 7, not $value" }
    }

    /** Harder or looser than the [ORDINARY] forms. */
    val isOff: Boolean get() = value !in ORDINARY

    companion object {
        val ORDINARY = 3..5
    }
}
