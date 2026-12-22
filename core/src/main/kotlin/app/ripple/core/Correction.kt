package app.ripple.core

import java.time.Instant
import java.time.OffsetDateTime

/** Something the user changed about an entry after saving it. */
data class Correction(val at: Instant, val change: Change)

sealed interface Change {
    /** A detail in the user's own words. The AI reads the whole entry again with it. */
    data class Words(val text: String) : Change {
        init {
            require(text.isNotBlank()) { "A correction in words needs words" }
        }
    }

    /** A time the user tapped. It beats any words, even later ones. */
    data class Time(val occurredAt: OffsetDateTime) : Change

    /** A quick tap on a meal. It needs no AI call, and holds through every later reading: see [Meal.with]. */
    sealed interface MealTap : Change

    data class Rename(val name: String) : MealTap

    data class SetEatenOut(val eatenOut: Boolean) : MealTap

    /** Null takes a portion back: it is not known. */
    data class SetPortion(val portion: Portion?) : MealTap

    sealed interface IngredientTap : MealTap {
        val name: String
        val food: FoodName
    }

    data class RemoveIngredient(override val name: String, override val food: FoodName) : IngredientTap

    /** The user added an ingredient, or confirmed one the AI was guessing at. */
    data class HasIngredient(override val name: String, override val food: FoodName = FoodName.of(name)) : IngredientTap
}
