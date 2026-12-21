package app.ripple.data

import app.ripple.core.Axis
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.FoodName
import app.ripple.core.Ingredient
import app.ripple.core.Meal
import app.ripple.core.Portion
import app.ripple.core.Reading
import app.ripple.core.ReadingStatus
import app.ripple.core.Severity
import app.ripple.core.Symptom
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReadingsTest {
    private val database = inMemoryDatabase()
    private val clock = TestClock(Instant.parse("2026-12-21T14:00:00Z"))
    private val entries = Entries(database, clock, wake = {})
    private val readings = Readings(database, clock)
    private val lunch = OffsetDateTime.parse("2026-12-21T13:05:00+01:00")

    private val onion = Ingredient("Onion", FoodName.of("onion"), listOf("onion family"))
    private val carrot = Ingredient("Carrot", FoodName.of("carrot"), emptyList(), maybe = true)
    private val soup = Reading(
        "Lentil soup",
        Meal("Lentil soup", eatenOut = true, Portion.Small, listOf(onion, carrot), leftOut = listOf("Garlic")),
        listOf(Symptom("Bloating", Axis.Gut, Severity.Mild, startedAt = lunch.plusMinutes(25)))
    )

    @After
    fun close() = database.close()

    @Test
    fun `a reading comes back as it was stored`() = runBlocking {
        val id = save("lentil soup, no garlic, bloated since")
        assertNull(entry(id).reading)

        store(entry(id), soup)

        assertEquals(soup, entry(id).reading)
        assertEquals(ReadingStatus.Ready, entry(id).status)
    }

    @Test
    fun `taps hold through every later reading, whatever it says`() = runBlocking {
        val id = save("lentil soup")
        store(entry(id), soup)
        entries.correct(id, Change.RemoveIngredient("Onion", onion.food))
        entries.correct(id, Change.HasIngredient("Carrot", carrot.food))
        entries.correct(id, Change.HasIngredient("Cumin"))
        entries.correct(id, Change.SetPortion(Portion.Large))
        entries.correct(id, Change.SetEatenOut(false))
        entries.correct(id, Change.Rename("Grandma's soup"))
        val corrected = Meal(
            "Grandma's soup",
            eatenOut = false,
            Portion.Large,
            listOf(
                onion.copy(removed = true),
                carrot.copy(maybe = false),
                Ingredient("Cumin", FoodName.of("cumin"), tags = null)
            ),
            leftOut = listOf("Garlic")
        )
        assertEquals(corrected, entry(id).reading?.meal)

        entries.correct(id, Change.Words("with a swirl of cream"))
        store(entry(id), soup)
        assertEquals(corrected, entry(id).reading?.meal)
        assertEquals("both replies are kept", 2, database.count("reading"))
    }

    @Test
    fun `words added while Claude was reading leave the entry waiting for another go`() = runBlocking {
        val id = save("lentil soup")
        val sent = entry(id)
        entries.correct(id, Change.Words("and a coffee"))

        store(sent, soup)
        assertEquals(ReadingStatus.Pending, entry(id).status)
        assertEquals("already shown meanwhile", soup, entry(id).reading)
        readings.fail(sent)
        assertEquals(ReadingStatus.Pending, entry(id).status)

        readings.fail(entry(id))
        assertEquals(ReadingStatus.Failed, entry(id).status)
        assertEquals("the earlier reading stays", soup, entry(id).reading)
        entries.retry(id)
        assertEquals(listOf(id), readings.pending().map { it.id })
    }

    @Test
    fun `removing one ingredient never takes another that was kept, in any later reading`() = runBlocking {
        fun coffee(vararg ingredients: Ingredient) =
            Reading("Coffee", Meal("Coffee", eatenOut = false, null, ingredients.toList()), emptyList())
        val milk = Ingredient("Milk", FoodName.of("milk"), emptyList())
        val foam = milk.copy(name = "Milk foam")
        val oatMilk = Ingredient("Milk", FoodName.of("oat milk"), emptyList())
        val id = save("coffee")
        store(entry(id), coffee(milk, foam, oatMilk.copy(maybe = true)))
        entries.correct(id, Change.HasIngredient("Milk", oatMilk.food))
        entries.correct(id, Change.RemoveIngredient("Milk", milk.food))
        entries.correct(id, Change.Words("a big one"))
        store(entry(id), coffee(foam, oatMilk))
        assertEquals(listOf(foam, oatMilk), entry(id).reading?.meal?.ingredients)
    }

    @Test
    fun `a reply that comes after a newer one is dropped`() = runBlocking {
        val id = save("lentil soup")
        val first = entry(id)
        entries.correct(id, Change.Words("and a coffee"))
        store(entry(id), soup)

        store(first, soup.copy(title = "Late"))
        readings.fail(first)
        assertEquals(soup, entry(id).reading)
        assertEquals(ReadingStatus.Ready, entry(id).status)
        assertEquals(1, database.count("reading"))
    }

    @Test
    fun `an entry deleted while Claude was reading stays deleted and unread`() = runBlocking {
        val id = save("lentil soup")
        val sent = entry(id)
        entries.delete(id)
        store(sent, soup)
        assertNull(entries.watch(id).first())
        assertEquals(0, database.count("reading"))
    }

    @Test
    fun `a food keeps its first tags, and one added by tap waits for some`() = runBlocking {
        val id = save("lentil soup")
        store(entry(id), soup)
        entries.correct(id, Change.HasIngredient("Oat milk"))
        assertEquals(listOf(FoodName.of("oat milk")), readings.untaggedFoods())
        readings.tag(FoodName.of("oat milk"), listOf("oat"))
        readings.tag(FoodName.of("onion"), listOf("something else"))

        assertEquals(emptyList<FoodName>(), readings.untaggedFoods())
        assertEquals(
            listOf(listOf("onion family"), emptyList(), listOf("oat")),
            entry(id).reading?.meal?.ingredients?.map { it.tags }
        )
        assertEquals(listOf("onion", "carrot", "oat milk"), readings.foods().map { it.value })
    }

    @Test
    fun `the last entry logged is read first`() = runBlocking {
        val first = save("soup")
        val second = save("coffee")
        assertEquals(listOf(second, first), readings.pending().map { it.id })
    }

    private suspend fun save(text: String) = entries.save(EntryKind.Free(text), lunch)

    private suspend fun entry(id: EntryId) = entries.watch(id).first()!!

    private suspend fun store(sent: Entry, reading: Reading) =
        readings.store(sent, reading, occurredAt = null, json = "{}", model = "model", promptVersion = 1)
}
