package app.ripple.core

import java.time.Instant
import java.time.OffsetDateTime

@JvmInline
value class EntryId(val value: Long)

/** One thing logged, as it was first saved. A correction is stored beside it and never changes it. */
data class Entry(
    val id: EntryId,
    /** When it happened, with the offset in force where it was logged. */
    val occurredAt: OffsetDateTime,
    val createdAt: Instant,
    val status: ReadingStatus,
    val kind: EntryKind
) {
    val day: RippleDay get() = RippleDay.of(occurredAt.toInstant(), occurredAt.offset)
}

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
}
