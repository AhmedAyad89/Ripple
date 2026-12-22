package app.ripple.data

import androidx.room3.withWriteTransaction
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.FoodName
import app.ripple.core.Ingredient
import app.ripple.core.Level
import app.ripple.core.Meal
import app.ripple.core.Portion
import app.ripple.core.Reading
import app.ripple.core.ReadingStatus
import app.ripple.core.RippleDay
import app.ripple.core.Symptom
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * The entries: what was logged and what was corrected since. [save] is the only way in, whoever an entry comes from,
 * but for [saveOld], which the import from old Ripple uses.
 * [wake] is called when there is something new for the AI to read.
 */
class Entries(private val database: RippleDatabase, private val clock: Clock, private val wake: () -> Unit) {
    private val dao = database.entryDao()

    /** [timeTapped] when the user chose the time, rather than leaving it at now. */
    suspend fun save(kind: EntryKind, occurredAt: OffsetDateTime, timeTapped: Boolean = false): EntryId {
        val row = kind.toRow(createdAt = clock.millis(), occurredAt, timeTapped)
        val id = database.withWriteTransaction {
            if (kind is EntryKind.DayTap) {
                clearDayTap(kind.axis, RippleDay.of(occurredAt))
            }
            val id = dao.insert(row)
            val photos = (kind as? EntryKind.Free)?.photos.orEmpty()
            dao.insert(photos.map { EntryPhotoRow(entryId = id, path = it) })
            id
        }
        if (kind is EntryKind.Free) wake()
        return EntryId(id)
    }

    /**
     * Saves an entry the user logged in old Ripple, where it had the number [oldId]. [name] is what that called it, and
     * a meal's stands until the AI reads the entry, which it does only when [toRead]; one the user gave stays after that
     * too. Either all of it is saved or nothing. This wakes nothing, as many may come.
     */
    suspend fun saveOld(
        kind: EntryKind.Free,
        occurredAt: OffsetDateTime,
        oldId: String,
        name: String?,
        isMeal: Boolean,
        nameByHand: Boolean,
        toRead: Boolean
    ) = database.withWriteTransaction {
        val status = if (toRead) ReadingStatus.Pending else ReadingStatus.Ready
        val at = occurredAt.toInstant().toEpochMilli()
        val row = kind.toRow(createdAt = at, occurredAt, timeTapped = true)
        val id = dao.insert(row.copy(status = status.stored, oldId = oldId, oldName = name, oldIsMeal = isMeal))
        dao.insert(kind.photos.map { EntryPhotoRow(entryId = id, path = it) })
        if (name != null) {
            if (isMeal) {
                val meal = Meal(name, eatenOut = false, portion = null, ingredients = emptyList())
                database.readingDao().replaceMeal(id, meal)
            }
            if (nameByHand) dao.insert(Change.Rename(name).toRow(id, at))
        }
    }

    /** The numbers in old Ripple of the entries that came from there, also of those deleted since. */
    suspend fun oldIds(): Set<String> = dao.oldIds().toSet()

    /** A day has at most one live tap for each axis, so a new one replaces it, and clearing it leaves none. */
    suspend fun clearDayTap(axis: Axis, day: RippleDay) {
        dao.dayTaps(axis.stored, day.stored).forEach { dao.delete(it, clock.millis()) }
    }

    /**
     * Sets how [day] was on [axis], or clears it when [level] is the one already set. Of an earlier day's tap only the
     * day counts, so it is put at noon.
     */
    suspend fun tapLevel(day: RippleDay, axis: Axis, level: Level) {
        val tap = EntryKind.DayTap(axis, level)
        if (on(day).first().any { it.kind == tap }) return clearDayTap(axis, day)
        val now = OffsetDateTime.now(clock)
        val noon = day.date.atTime(LocalTime.NOON).atZone(clock.zone).toOffsetDateTime()
        save(tap, if (day == RippleDay.of(now)) now else noon, timeTapped = true)
    }

    /** Adds a correction to the record. Words are read by the AI in the background; the rest is in effect at once. */
    suspend fun correct(id: EntryId, change: Change) {
        val toRead = database.withWriteTransaction {
            val whole = dao.get(id.value) ?: return@withWriteTransaction false
            dao.insert(change.toRow(id.value, at = clock.millis()))
            when (change) {
                is Change.Words -> {
                    dao.setStatus(id.value, ReadingStatus.Pending.stored)
                    true
                }

                is Change.Time -> false

                is Change.MealTap -> {
                    val readings = database.readingDao()
                    whole.toEntry().reading?.meal?.let { meal ->
                        readings.replaceMeal(id.value, meal.with(change))
                    }
                    readings.untaggedFoods().isNotEmpty()
                }
            }
        }
        if (toRead) wake()
    }

    /** Has a failed entry read again. */
    suspend fun retry(id: EntryId) {
        dao.setStatus(id.value, ReadingStatus.Pending.stored)
        wake()
    }

    suspend fun delete(id: EntryId) = dao.delete(id.value, clock.millis())

    /** Whether the record holds this photo, also in a deleted entry. */
    suspend fun hasPhoto(name: String): Boolean = dao.countPhoto(name) > 0

    /** The entry as it stands, again whenever it changes. Null once it is deleted. */
    fun watch(id: EntryId): Flow<Entry?> = dao.watch(id.value).map { it?.toEntry() }

    /** The day's entries, newest first, again whenever they change. */
    fun on(day: RippleDay): Flow<List<Entry>> = between(day, day)

    /** The same from [first] to [last]. */
    fun between(first: RippleDay, last: RippleDay): Flow<List<Entry>> =
        dao.between(first.stored, last.stored).map { rows -> rows.map { it.toEntry() } }

    /** The form logged most often lately, or null before the first. */
    suspend fun usualBristolForm(): BristolForm? = dao.lastBristolForms(count = 20)
        .groupingBy { it }.eachCount()
        .maxByOrNull { it.value }
        ?.let { BristolForm(it.key) }
}

private fun EntryKind.toRow(createdAt: Long, occurredAt: OffsetDateTime, timeTapped: Boolean): EntryRow {
    val row = EntryRow(
        kind = when (this) {
            is EntryKind.Free -> FREE
            is EntryKind.BowelMovement -> BOWEL
            is EntryKind.DayTap -> DAY_TAP
        },
        createdAt = createdAt,
        occurredAt = occurredAt.toInstant().toEpochMilli(),
        utcOffset = occurredAt.offset.totalSeconds,
        timeTapped = timeTapped,
        status = (if (this is EntryKind.Free) ReadingStatus.Pending else ReadingStatus.Ready).stored
    )
    return when (this) {
        is EntryKind.Free -> row.copy(text = text)
        is EntryKind.BowelMovement -> row.copy(bristolForm = form.value, urgent = urgent)
        is EntryKind.DayTap -> row.copy(tapAxis = axis.stored, tapLevel = level.stored)
    }
}

internal fun WholeEntry.toEntry() = Entry(
    id = EntryId(entry.id),
    occurredAt = timeOf(entry.occurredAt, entry.utcOffset),
    timeFrom = fromStored(entry.timeFrom),
    createdAt = Instant.ofEpochMilli(entry.createdAt),
    status = fromStored(entry.status),
    kind = when (entry.kind) {
        FREE -> EntryKind.Free(entry.text.orEmpty(), photos.sortedBy { it.id }.map { it.path })

        BOWEL -> EntryKind.BowelMovement(BristolForm(checkNotNull(entry.bristolForm)), checkNotNull(entry.urgent))

        DAY_TAP -> EntryKind.DayTap(
            fromStored<Axis>(checkNotNull(entry.tapAxis)),
            fromStored<Level>(checkNotNull(entry.tapLevel))
        )

        else -> error("Unknown kind of entry: ${entry.kind}")
    },
    reading = entry.readTitle?.let { title -> Reading(title, meal?.let { toMeal(it) }, toSymptoms()) },
    corrections = edits.sortedBy { it.id }.map { it.toCorrection() }
)

private fun WholeEntry.toMeal(meal: MealRow) = Meal(
    name = meal.name,
    eatenOut = meal.eatenOut,
    portion = meal.portion?.let { fromStored<Portion>(it) },
    ingredients = ingredients.sortedBy { it.ingredient.id }.map { (row, food) ->
        Ingredient(row.name, FoodName.of(food.name), food.tags?.let(::listFromJson), row.maybe, row.removed)
    },
    leftOut = listFromJson(meal.leftOut)
)

private fun WholeEntry.toSymptoms() = symptoms.sortedBy { it.id }.map { row ->
    Symptom(
        row.name,
        fromStored(row.axis),
        fromStored(row.severity),
        row.startedAt?.let { timeOf(it, entry.utcOffset) }
    )
}

private const val FREE = "free"
private const val BOWEL = "bowel"
private const val DAY_TAP = "day_tap"
