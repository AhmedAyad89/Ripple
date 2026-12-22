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
    /** This meal, as it is shown, after a [tap] on it. */
    fun with(tap: Change.MealTap): Meal = with(tap, sameName = ingredients, sameFood = emptyList())

    /**
     * This new reading of the meal after all the [taps] so far. A tap says how things are, so making it again is safe.
     * But a reading may word an ingredient differently, and then the tap is meant for one of the same food. What the
     * user saw in the meal as it was [shown], and left in, is never taken for something that was removed.
     */
    fun with(taps: List<Change.MealTap>, shown: Meal?): Meal {
        val seen = shown?.ingredients.orEmpty()
        val kept = seen.filterNot { it.removed }
        return taps.withoutOutdated().fold(this) { meal, tap ->
            val there = meal.ingredients.filterNot { it.removed }
            val new = there.filterNot { one -> kept.any { it.isCalled(one.name) && it.food == one.food } }
            when (tap) {
                is Change.HasIngredient -> {
                    // Shown under its own name, it is not one of the others. If it isn't, it goes by another name now.
                    val isShown = seen.any { it.isCalled(tap.name) && it.food == tap.food }
                    meal.with(tap, sameName = meal.ingredients, sameFood = if (isShown) new else there)
                }

                else -> meal.with(tap, sameName = new, sameFood = new)
            }
        }
    }

    /**
     * An ingredient's tap goes to the very one that was tapped, by its name and food; failing that, to those with its
     * name in [sameName], or else to those of its food in [sameFood].
     */
    private fun with(tap: Change.MealTap, sameName: List<Ingredient>, sameFood: List<Ingredient>): Meal {
        fun Change.IngredientTap.target() = ingredients.filter { it.isCalled(name) && it.food == food }
            .ifEmpty { sameName.filter { it.isCalled(name) } }
            .ifEmpty { sameFood.filter { it.food == food } }
        return when (tap) {
            is Change.Rename -> copy(name = tap.name)

            is Change.SetEatenOut -> copy(eatenOut = tap.eatenOut)

            is Change.SetPortion -> copy(portion = tap.portion)

            is Change.RemoveIngredient -> {
                val gone = tap.target()
                copy(ingredients = ingredients.map { if (it in gone) it.copy(removed = true) else it })
            }

            is Change.HasIngredient -> {
                val had = tap.target()
                copy(
                    ingredients = if (had.isEmpty()) {
                        ingredients + Ingredient(tap.name, tap.food, tags = null)
                    } else {
                        ingredients.map { if (it in had) it.copy(maybe = false, removed = false) else it }
                    },
                    leftOut = leftOut.filterNot { FoodName.of(it) == tap.food }
                )
            }
        }
    }

    /** Only the last tap on each ingredient counts: one that was removed and put back was never gone. */
    private fun List<Change.MealTap>.withoutOutdated() = filterIndexed { i, tap ->
        tap !is Change.IngredientTap || drop(i + 1).none {
            it is Change.IngredientTap && it.name.equals(tap.name, ignoreCase = true) && it.food == tap.food
        }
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
