package app.ripple.data

import androidx.room3.withWriteTransaction
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.FoodName
import app.ripple.core.Meal
import app.ripple.core.Reading
import app.ripple.core.ReadingStatus
import java.time.Clock
import java.time.OffsetDateTime

/** What the AI read: what waits for it, and where its replies go. */
class Readings(private val database: RippleDatabase, private val clock: Clock) {
    private val entries = database.entryDao()
    private val dao = database.readingDao()

    /** The entries that wait to be read, the one logged last first. */
    suspend fun pending(): List<Entry> = entries.pending().map { it.toEntry() }

    /**
     * Keeps a reply about [entry], as it was when it was sent. The user's taps are made again on top, so they hold
     * whatever the reply says. If words were added meanwhile the entry stays pending, and is read once more. A reply
     * that comes when the entry no longer waits is too late, and is dropped.
     *
     * [occurredAt] is the time the words gave, if they did.
     */
    suspend fun store(
        entry: Entry,
        reading: Reading,
        occurredAt: OffsetDateTime?,
        json: String,
        model: String,
        promptVersion: Int
    ) = database.withWriteTransaction {
        val id = entry.id.value
        val now = waiting(entry) ?: return@withWriteTransaction
        dao.retireReadings(id)
        dao.insert(
            ReadingRow(
                entryId = id,
                at = clock.millis(),
                json = json,
                model = model,
                promptVersion = promptVersion,
                current = true,
                title = reading.title,
                occurredAt = occurredAt?.toInstant()?.toEpochMilli(),
                utcOffset = occurredAt?.offset?.totalSeconds
            )
        )
        val taps = now.corrections.map { it.change }.filterIsInstance<Change.MealTap>()
        dao.replaceMeal(id, reading.meal?.with(taps, shown = now.reading?.meal))
        dao.deleteSymptoms(id)
        dao.insertSymptoms(
            reading.symptoms.map {
                val startedAt = it.startedAt?.toInstant()?.toEpochMilli()
                SymptomRow(
                    entryId = id,
                    name = it.name,
                    axis = it.axis.stored,
                    severity = it.severity.stored,
                    startedAt = startedAt
                )
            }
        )
        if (now.words == entry.words) entries.setStatus(id, ReadingStatus.Ready.stored)
    }

    /** Marks [entry] as one the AI could not read. Its words, photos and any earlier reading stay. */
    suspend fun fail(entry: Entry) = database.withWriteTransaction {
        val now = waiting(entry)
        if (now?.words == entry.words) entries.setStatus(entry.id.value, ReadingStatus.Failed.stored)
    }

    /** Every food seen so far, oldest first. */
    suspend fun foods(): List<FoodName> = dao.foodNames().map(FoodName::of)

    /** Foods the user added by tap, which the AI has not seen yet. */
    suspend fun untaggedFoods(): List<FoodName> = dao.untaggedFoods().map(FoodName::of)

    suspend fun tag(food: FoodName, tags: List<String>) = dao.tag(food.value, tags.toJson())

    /** [entry] as it is now, if it still waits to be read. */
    private suspend fun waiting(entry: Entry): Entry? =
        entries.get(entry.id.value)?.toEntry()?.takeIf { it.status == ReadingStatus.Pending }

    private val Entry.words get() = corrections.map { it.change }.filterIsInstance<Change.Words>()
}

/** Writes [meal] over the one the entry had. A food keeps the tags it was first given. */
internal suspend fun ReadingDao.replaceMeal(entryId: Long, meal: Meal?) {
    deleteIngredients(entryId)
    deleteMeal(entryId)
    if (meal == null) return
    insert(MealRow(entryId, meal.name, meal.eatenOut, meal.portion?.stored, meal.leftOut.toJson()))
    insertIngredients(
        meal.ingredients.map {
            val foodId = idOf(it.food, it.tags)
            IngredientRow(entryId = entryId, foodId = foodId, name = it.name, maybe = it.maybe, removed = it.removed)
        }
    )
}

private suspend fun ReadingDao.idOf(food: FoodName, tags: List<String>?): Long {
    val known = food(food.value) ?: return insert(FoodRow(name = food.value, tags = tags?.toJson()))
    if (tags != null) tag(food.value, tags.toJson())
    return known.id
}
