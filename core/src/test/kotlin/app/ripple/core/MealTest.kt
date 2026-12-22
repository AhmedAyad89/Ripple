package app.ripple.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MealTest {
    private val onion = Ingredient("Onion", FoodName.of("onion"), listOf("onion family"))
    private val carrot = Ingredient("Carrot", FoodName.of("carrot"), emptyList(), maybe = true)
    private val soup = Meal("Lentil soup", eatenOut = false, Portion.Small, listOf(onion, carrot), listOf("Garlic"))

    @Test
    fun `a removed ingredient is marked, not dropped, and can come back`() {
        val without = soup.tapped(Change.RemoveIngredient("Onion", FoodName.of("onion")))
        assertEquals(listOf(onion.copy(removed = true), carrot), without.ingredients)
        assertEquals(soup, without.tapped(Change.HasIngredient("onion")))
    }

    @Test
    fun `confirming a guess clears the maybe`() {
        val sure = soup.tapped(Change.HasIngredient("Carrot", FoodName.of("carrot")))
        assertEquals(listOf(onion, carrot.copy(maybe = false)), sure.ingredients)
    }

    @Test
    fun `a tap finds its ingredient by food when a new reading words it differently`() {
        val reworded = soup.copy(ingredients = listOf(onion.copy(name = "Fried onions")))
        val tap = Change.RemoveIngredient("Onion", FoodName.of("onion"))
        val without = reworded.with(listOf(tap), shown = soup.tapped(tap))
        assertEquals(listOf(true), without.ingredients.map { it.removed })
    }

    @Test
    fun `removing one of two ingredients made of the same food leaves the other`() {
        val milk = Ingredient("Milk", FoodName.of("milk"), listOf("lactose"))
        val coffee = soup.copy(ingredients = listOf(milk, milk.copy(name = "Milk foam")))
        val without = coffee.tapped(Change.RemoveIngredient("Milk foam", FoodName.of("milk")))
        assertEquals(listOf(false, true), without.ingredients.map { it.removed })
    }

    @Test
    fun `on a new reading, a removal leaves alone what the user saw and kept`() {
        val milk = Ingredient("Milk", FoodName.of("milk"), listOf("lactose"))
        val foam = milk.copy(name = "Milk foam")
        val oatMilk = Ingredient("Milk", FoodName.of("oat milk"), emptyList())
        val taps = listOf(Change.RemoveIngredient("Milk", FoodName.of("milk")))
        fun removed(read: List<Ingredient>, shown: List<Ingredient>) =
            soup.copy(ingredients = read).with(taps, soup.copy(ingredients = shown)).ingredients.map { it.removed }

        val gone = milk.copy(removed = true)
        assertEquals(listOf(false), removed(read = listOf(foam), shown = listOf(gone, foam)))
        assertEquals(listOf(false), removed(read = listOf(oatMilk), shown = listOf(gone, oatMilk)))
        assertEquals("reworded, not kept", listOf(true), removed(read = listOf(foam), shown = listOf(gone)))
    }

    @Test
    fun `adding something made of a food that is already there adds it`() {
        val foam = Ingredient("Milk foam", FoodName.of("milk"), emptyList())
        val coffee = soup.copy(ingredients = listOf(foam))
        assertEquals(
            listOf("Milk foam", "Milk"),
            coffee.tapped(Change.HasIngredient("Milk")).ingredients.map {
                it.name
            }
        )
        assertEquals("confirms it", coffee, coffee.tapped(Change.HasIngredient("milk foam")))
    }

    @Test
    fun `an added ingredient is certain, untagged and no longer left out`() {
        val more = soup.tapped(Change.HasIngredient("Garlic"))
        assertEquals(Ingredient("Garlic", FoodName.of("garlic"), tags = null), more.ingredients.last())
        assertEquals(emptyList<String>(), more.leftOut)
    }

    /** A tap on the meal as it is shown. */
    private fun Meal.tapped(tap: Change.MealTap) = with(listOf(tap), shown = this)
}
