package app.ripple.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MealTest {
    private val onion = Ingredient("Onion", FoodName.of("onion"), listOf("onion family"))
    private val carrot = Ingredient("Carrot", FoodName.of("carrot"), emptyList(), maybe = true)
    private val soup = Meal("Lentil soup", eatenOut = false, Portion.Small, listOf(onion, carrot), listOf("Garlic"))

    @Test
    fun `a removed ingredient is marked, not dropped, and can come back`() {
        val without = soup.with(Change.RemoveIngredient("Onion", FoodName.of("onion")))
        assertEquals(listOf(onion.copy(removed = true), carrot), without.ingredients)
        assertEquals(soup, without.with(Change.HasIngredient("onion")))
    }

    @Test
    fun `confirming a guess clears the maybe`() {
        val sure = soup.with(Change.HasIngredient("Carrot", FoodName.of("carrot")))
        assertEquals(listOf(onion, carrot.copy(maybe = false)), sure.ingredients)
    }

    @Test
    fun `a tap finds its ingredient by food when a new reading words it differently`() {
        val reworded = soup.copy(ingredients = listOf(onion.copy(name = "Fried onions")))
        val tap = Change.RemoveIngredient("Onion", FoodName.of("onion"))
        val without = reworded.with(listOf(tap), shown = soup.with(tap))
        assertEquals(listOf(true), without.ingredients.map { it.removed })
    }

    @Test
    fun `removing one of two ingredients made of the same food leaves the other`() {
        val milk = Ingredient("Milk", FoodName.of("milk"), listOf("lactose"))
        val coffee = soup.copy(ingredients = listOf(milk, milk.copy(name = "Milk foam")))
        val without = coffee.with(Change.RemoveIngredient("Milk foam", FoodName.of("milk")))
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
            coffee.with(Change.HasIngredient("Milk")).ingredients.map {
                it.name
            }
        )
        assertEquals("confirms it", coffee, coffee.with(Change.HasIngredient("milk foam")))
    }

    @Test
    fun `an added ingredient is certain, untagged and no longer left out`() {
        val more = soup.with(Change.HasIngredient("Garlic"))
        assertEquals(Ingredient("Garlic", FoodName.of("garlic"), tags = null), more.ingredients.last())
        assertEquals(emptyList<String>(), more.leftOut)
    }

    @Test
    fun `a tap holds through every later reading, however it is worded`() {
        val taps = listOf(Change.HasIngredient("Onion", FoodName.of("onion")))
        val fried = onion.copy(name = "Fried onions", maybe = true)
        val shown = soup.copy(ingredients = listOf(onion.copy(maybe = true))).with(taps.single())
        val once = soup.copy(ingredients = listOf(fried)).with(taps, shown)
        val twice = soup.copy(ingredients = listOf(fried)).with(taps, once)
        assertEquals(listOf(fried.copy(maybe = false)), once.ingredients)
        assertEquals(once, twice)
    }

    @Test
    fun `replacing an ingredient by one of the same food holds, on later readings too`() {
        val bread = FoodName.of("sourdough bread")
        val read = soup.copy(ingredients = listOf(Ingredient("Sourdough", bread, emptyList())))
        val taps = listOf(Change.RemoveIngredient("Sourdough", bread), Change.HasIngredient("Sourdough bread"))
        val expected = listOf("Sourdough" to true, "Sourdough bread" to false)
        fun Meal.names() = ingredients.map { it.name to it.removed }

        val shown = read.with(taps[0]).with(taps[1])
        assertEquals(expected, shown.names())
        val once = read.with(taps, shown)
        assertEquals(expected, once.names())
        assertEquals(expected, read.with(taps, once).names())
    }

    @Test
    fun `an ingredient that was removed and put back is still there when a reading words it differently`() {
        val taps = listOf(
            Change.RemoveIngredient("Onion", FoodName.of("onion")),
            Change.HasIngredient("Onion", FoodName.of("onion"))
        )
        val fried = onion.copy(name = "Fried onions")
        assertEquals(listOf(fried), soup.copy(ingredients = listOf(fried)).with(taps, shown = soup).ingredients)
    }

    @Test
    fun `an added ingredient stays beside another of its food, on later readings too`() {
        val foam = Ingredient("Milk foam", FoodName.of("milk"), emptyList())
        val coffee = soup.copy(ingredients = listOf(foam))
        val tap = Change.HasIngredient("Milk")
        val once = coffee.with(listOf(tap), shown = coffee.with(tap))
        val twice = coffee.with(listOf(tap), shown = once)
        assertEquals(listOf("Milk foam", "Milk"), twice.ingredients.map { it.name })
    }
}
