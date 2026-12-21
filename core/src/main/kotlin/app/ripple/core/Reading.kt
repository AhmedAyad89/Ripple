package app.ripple.core

import java.time.OffsetDateTime

/** What an entry means, as the AI read it and the user's taps corrected it. */
data class Reading(
    /** A few neutral words, for an entry that has none of its own. */
    val title: String,
    val meal: Meal?,
    val symptoms: List<Symptom>
)

/** A meal or a drink. An entry holds at most one. */
data class Meal(
    val name: String,
    val eatenOut: Boolean,
    /** Null when neither the words nor a photo say. */
    val portion: Portion?,
    val ingredients: List<Ingredient>,
    /** What the user said was not in it. */
    val leftOut: List<String> = emptyList()
) {
    /** This meal, just read, after all the user's [taps] so far. [shown] is the meal as last shown, if there was one. */
    fun with(taps: List<Change.MealTap>, shown: Meal?): Meal {
        val kept = shown?.ingredients.orEmpty().filterNot { it.removed }
        return taps.fold(this) { meal, tap -> meal.with(tap, kept) }
    }

    /**
     * This meal after one [tap]. A tap says how things are, so making it again on a new reading is safe. Then [kept]
     * holds what the user saw and left in, which is never taken for something removed.
     */
    fun with(tap: Change.MealTap, kept: List<Ingredient> = emptyList()): Meal = when (tap) {
        is Change.Rename -> copy(name = tap.name)

        is Change.SetEatenOut -> copy(eatenOut = tap.eatenOut)

        is Change.SetPortion -> copy(portion = tap.portion)

        is Change.RemoveIngredient -> {
            val gone = find(tap.name, tap.food, except = kept)
            copy(ingredients = ingredients.map { if (it in gone) it.copy(removed = true) else it })
        }

        is Change.HasIngredient -> {
            val there = find(tap.name, tap.food)
            copy(
                ingredients = if (there.isEmpty()) {
                    ingredients + Ingredient(tap.name, tap.food, tags = null)
                } else {
                    ingredients.map { if (it in there) it.copy(maybe = false, removed = false) else it }
                },
                leftOut = leftOut.filterNot { FoodName.of(it) == tap.food }
            )
        }
    }

    /** The one on the chip, or else, since a newer reading may word it differently, one with its name or its food. */
    private fun find(name: String, food: FoodName, except: List<Ingredient> = emptyList()): List<Ingredient> {
        val same = ingredients.filter { it.isCalled(name) && it.food == food }
        if (same.isNotEmpty()) return same
        val others = ingredients.filterNot { other -> except.any { it.isCalled(other.name) && it.food == other.food } }
        return others.filter { it.isCalled(name) }.ifEmpty { others.filter { it.food == food } }
    }

    private fun Ingredient.isCalled(name: String) = this.name.equals(name, ignoreCase = true)
}

enum class Portion { Small, Medium, Large }

data class Ingredient(
    /** As it reads in this meal: "Sourdough". */
    val name: String,
    /** The food it is, whatever the meal calls it: "sourdough bread". */
    val food: FoodName,
    /** Plain labels, such as "lactose". Null until the food has been tagged. */
    val tags: List<String>?,
    /** The AI is guessing, and the user has not confirmed it. */
    val maybe: Boolean = false,
    val removed: Boolean = false
)

/** A food's one name, in lower case, so that "Onion" and "onion" are the same food. */
@JvmInline
value class FoodName private constructor(val value: String) {
    companion object {
        fun of(name: String) = FoodName(name.trim().lowercase())
    }
}

/** A symptom or a feeling. A good report ("lots of energy") counts too. */
data class Symptom(
    val name: String,
    val axis: Axis,
    val severity: Severity,
    /** When the words say it began, if they do. */
    val startedAt: OffsetDateTime?
)

enum class Severity { Good, Mild, Moderate, Severe }
