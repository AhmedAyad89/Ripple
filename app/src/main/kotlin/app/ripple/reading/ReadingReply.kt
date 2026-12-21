package app.ripple.reading

import app.ripple.core.Axis
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.FoodName
import app.ripple.core.Ingredient
import app.ripple.core.Meal
import app.ripple.core.Portion
import app.ripple.core.Reading
import app.ripple.core.Severity
import app.ripple.core.Symptom
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Claude's replies as they arrive, and what they mean in the app's own types.

private val ReplyJson = Json { ignoreUnknownKeys = true }

/** Throws an [IllegalArgumentException] when the reply is not what was asked for. */
internal inline fun <reified T> parseReply(json: String): T = ReplyJson.decodeFromString(json)

@Serializable
internal data class ReadingReply(
    val title: String,
    val occurredAt: String?,
    val meal: MealReply?,
    val symptoms: List<SymptomReply>
) {
    fun toReading(entry: Entry) = Reading(
        title = title.trim(),
        meal = meal?.toMeal(),
        symptoms = symptoms.map {
            Symptom(
                it.name.trim(),
                wordFor<Axis>(it.axis),
                wordFor<Severity>(it.severity),
                entry.timeTold(it.startedAt)
            )
        }
    )

    /** When the words say the entry happened, if they do. */
    fun timeOf(entry: Entry): OffsetDateTime? = entry.timeTold(occurredAt)
}

@Serializable
internal data class MealReply(
    val name: String,
    val eatenOut: Boolean,
    val portion: String?,
    val ingredients: List<IngredientReply>,
    val leftOut: List<String>
) {
    fun toMeal() = Meal(
        name = name.trim(),
        eatenOut = eatenOut,
        portion = portion?.let { wordFor<Portion>(it) },
        ingredients = ingredients.map {
            Ingredient(it.name.trim(), FoodName.of(it.food), it.tags.map(String::trim).distinct(), it.maybe)
        },
        leftOut = leftOut.map(String::trim)
    )
}

@Serializable
internal data class IngredientReply(val name: String, val food: String, val tags: List<String>, val maybe: Boolean)

@Serializable
internal data class SymptomReply(val name: String, val axis: String, val severity: String, val startedAt: String?)

@Serializable
internal data class TaggingReply(val foods: List<TaggedFood>)

@Serializable
internal data class TaggedFood(val food: String, val tags: List<String>)

private inline fun <reified T : Enum<T>> wordFor(word: String): T =
    requireNotNull(enumValues<T>().find { it.name.equals(word, ignoreCase = true) }) { "Unknown word: $word" }

/**
 * A time from the reply, in the entry's own offset. Null when it can't be right: unreadable, or later than the last
 * words the user wrote, which can only tell of what had already happened.
 */
private fun Entry.timeTold(text: String?): OffsetDateTime? {
    if (text == null) return null
    val time = try {
        LocalDateTime.parse(text.take("2026-12-21T13:05".length)).atOffset(occurredAt.offset)
    } catch (_: DateTimeParseException) {
        return null
    }
    val lastWords = corrections.lastOrNull { it.change is Change.Words }?.at ?: createdAt
    return time.takeIf { it.toInstant() <= lastWords }
}
