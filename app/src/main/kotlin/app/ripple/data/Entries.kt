package app.ripple.data

import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.Level
import app.ripple.core.ReadingStatus
import app.ripple.core.RippleDay
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The entries in the raw record. [save] is the only way in, whoever the entry comes from. */
class Entries(database: RippleDatabase, private val clock: Clock) {
    private val dao = database.entryDao()

    suspend fun save(kind: EntryKind, occurredAt: OffsetDateTime): EntryId {
        val row = kind.toRow(createdAt = clock.millis(), occurredAt = occurredAt)
        val photos = (kind as? EntryKind.Free)?.photos.orEmpty()
        return EntryId(dao.insert(row, photos))
    }

    /**
     * The day's entries, newest first, again whenever they change. Goes by the time first saved: corrected times
     * come with the check sheet.
     */
    fun on(day: RippleDay): Flow<List<Entry>> {
        // Which day an entry belongs to depends on its own offset, so ask for every moment that is this
        // calendar date or the next one somewhere, and let RippleDay decide.
        val from = day.date.atStartOfDay().toInstant(ZoneOffset.MAX)
        val until = day.date.plusDays(2).atStartOfDay().toInstant(ZoneOffset.MIN)
        return dao.between(from.toEpochMilli(), until.toEpochMilli())
            .map { rows -> rows.map { it.toEntry() }.filter { it.day == day } }
    }
}

private fun EntryKind.toRow(createdAt: Long, occurredAt: OffsetDateTime): EntryRow {
    val row = EntryRow(
        kind = when (this) {
            is EntryKind.Free -> FREE
            is EntryKind.BowelMovement -> BOWEL
            is EntryKind.DayTap -> DAY_TAP
        },
        createdAt = createdAt,
        occurredAt = occurredAt.toInstant().toEpochMilli(),
        utcOffset = occurredAt.offset.totalSeconds,
        status = (if (this is EntryKind.Free) ReadingStatus.Pending else ReadingStatus.Ready).stored
    )
    return when (this) {
        is EntryKind.Free -> row.copy(text = text)
        is EntryKind.BowelMovement -> row.copy(bristolForm = form.value, urgent = urgent)
        is EntryKind.DayTap -> row.copy(tapAxis = axis.stored, tapLevel = level.stored)
    }
}

private fun EntryWithPhotos.toEntry() = Entry(
    id = EntryId(entry.id),
    occurredAt = Instant.ofEpochMilli(entry.occurredAt).atOffset(ZoneOffset.ofTotalSeconds(entry.utcOffset)),
    createdAt = Instant.ofEpochMilli(entry.createdAt),
    status = fromStored<ReadingStatus>(entry.status),
    kind = when (entry.kind) {
        FREE -> EntryKind.Free(entry.text.orEmpty(), photos.sortedBy { it.id }.map { it.path })

        BOWEL -> EntryKind.BowelMovement(BristolForm(checkNotNull(entry.bristolForm)), checkNotNull(entry.urgent))

        DAY_TAP -> EntryKind.DayTap(
            fromStored<Axis>(checkNotNull(entry.tapAxis)),
            fromStored<Level>(checkNotNull(entry.tapLevel))
        )

        else -> error("Unknown kind of entry: ${entry.kind}")
    }
)

private const val FREE = "free"
private const val BOWEL = "bowel"
private const val DAY_TAP = "day_tap"

/** Enums are stored as their name in lower case, so renaming one needs a migration. `EntriesTest` pins the words. */
private val Enum<*>.stored: String get() = name.lowercase()

private inline fun <reified T : Enum<T>> fromStored(word: String): T = enumValues<T>().first { it.stored == word }
