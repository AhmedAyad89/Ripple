package app.ripple.data

import androidx.room3.Dao
import androidx.room3.Query
import app.ripple.core.EntryId
import app.ripple.core.KnownTopic
import app.ripple.core.Occurrence
import app.ripple.core.RippleDay
import app.ripple.core.Severity
import app.ripple.core.Topic
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/** Finds foods, tags and symptoms in the whole record. An ingredient that was removed was never there. */
class LookUp(database: RippleDatabase) {
    private val dao = database.lookUpDao()

    /** Everything there is to look up, the most usual first. */
    val topics: Flow<List<KnownTopic>> = combine(dao.foods(), dao.symptoms()) { foods, symptoms ->
        (foods.toFoods() + foods.toTags() + symptoms.toSymptoms())
            .sortedWith(compareByDescending<KnownTopic> { it.times }.thenBy { it.topic.name })
    }.distinctUntilChanged()

    /** Every entry it came up in, the latest first. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun occurrences(topic: Topic): Flow<List<Occurrence>> = when (topic.kind) {
        Topic.Kind.Food -> dao.eaten(listOf(topic.name)).map { it.toMeals() }

        Topic.Kind.Tag -> dao.foods().map { foods ->
            foods.filter { topic.name in it.tagList }.map { it.food }.distinct()
        }
            .distinctUntilChanged()
            .flatMapLatest(dao::eaten)
            .map { it.toMeals() }

        Topic.Kind.Symptom -> dao.felt().map { rows ->
            rows.filter { sameName(it.name, topic.name) }.toSymptomEntries()
        }
    }
}

/** A food by one of the names that meals give it. */
internal data class FoodUseRow(val food: String, val tags: String?, val called: String, val times: Int) {
    val tagList: List<String> get() = tags?.let(::listFromJson).orEmpty()
}

internal data class SymptomUseRow(val name: String, val times: Int)

/** One ingredient of a meal. */
internal data class EatenRow(val id: Long, val day: String, val title: String, val called: String, val maybe: Boolean)

internal data class FeltRow(val id: Long, val day: String, val title: String, val name: String, val severity: String)

private fun List<FoodUseRow>.toFoods() = groupBy { it.food }.map { (food, uses) ->
    KnownTopic(
        Topic(Topic.Kind.Food, food),
        uses.sumOf { it.times },
        calledToo = uses.mapTo(mutableSetOf()) { it.called },
        related = uses.first().tagList
    )
}

private fun List<FoodUseRow>.toTags() = flatMap { use -> use.tagList.distinct().map { it to use } }
    .groupBy({ it.first }, { it.second })
    .map { (tag, uses) ->
        val foods = uses.sortedByDescending { it.times }.map { it.food }.distinct()
        KnownTopic(Topic(Topic.Kind.Tag, tag), uses.sumOf { it.times }, related = foods)
    }

/** Those that differ only in capitals are one. */
private fun List<SymptomUseRow>.toSymptoms() = groupBy { it.name.lowercase() }.map { (_, uses) ->
    KnownTopic(Topic(Topic.Kind.Symptom, uses.maxBy { it.times }.name), uses.sumOf { it.times })
}

private fun sameName(one: String, other: String) = one.lowercase() == other.lowercase()

private fun dayOf(stored: String) = RippleDay(LocalDate.parse(stored))

private fun List<EatenRow>.toMeals() = groupBy { it.id }.map { (id, rows) ->
    val first = rows.first()
    val names = rows.map { it.called }.distinct()
    Occurrence(EntryId(id), dayOf(first.day), first.title, ingredients = names, maybe = rows.all { it.maybe })
}

private fun List<FeltRow>.toSymptomEntries() = groupBy { it.id }.map { (id, rows) ->
    val first = rows.first()
    Occurrence(EntryId(id), dayOf(first.day), first.title, severity = rows.maxOf { fromStored<Severity>(it.severity) })
}

@Dao
internal interface LookUpDao {
    @Query(
        """SELECT f.name AS food, f.tags, i.name AS called, COUNT(DISTINCT i.entry_id) AS times
        FROM ingredient i JOIN food f ON f.id = i.food_id JOIN entry e ON e.id = i.entry_id
        WHERE i.removed = 0 AND e.deleted_at IS NULL
        GROUP BY f.id, i.name"""
    )
    fun foods(): Flow<List<FoodUseRow>>

    @Query(
        """SELECT s.name, COUNT(DISTINCT s.entry_id) AS times FROM symptom s JOIN entry e ON e.id = s.entry_id
        WHERE e.deleted_at IS NULL GROUP BY s.name"""
    )
    fun symptoms(): Flow<List<SymptomUseRow>>

    @Query(
        """SELECT e.id, e.day, m.name AS title, i.name AS called, i.maybe
        FROM ingredient i JOIN food f ON f.id = i.food_id JOIN entry_now e ON e.id = i.entry_id
        JOIN meal m ON m.entry_id = e.id
        WHERE i.removed = 0 AND f.name IN (:foods)
        ORDER BY e.occurred_at DESC, e.id DESC, i.id"""
    )
    fun eaten(foods: List<String>): Flow<List<EatenRow>>

    /** All of them, since SQLite tells only plain letters from their capitals. */
    @Query(
        """SELECT e.id, e.day, COALESCE(NULLIF(TRIM(e.text), ''), e.read_title, s.name) AS title, s.name, s.severity
        FROM symptom s JOIN entry_now e ON e.id = s.entry_id
        ORDER BY e.occurred_at DESC, e.id DESC, s.id"""
    )
    fun felt(): Flow<List<FeltRow>>
}
