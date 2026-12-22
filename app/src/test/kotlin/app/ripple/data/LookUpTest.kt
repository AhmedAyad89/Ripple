package app.ripple.data

import app.ripple.core.Axis
import app.ripple.core.Change
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.FoodName
import app.ripple.core.Ingredient
import app.ripple.core.KnownTopic
import app.ripple.core.Level
import app.ripple.core.Meal
import app.ripple.core.Occurrence
import app.ripple.core.Reading
import app.ripple.core.RippleDay
import app.ripple.core.Severity
import app.ripple.core.Symptom
import app.ripple.core.Topic
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LookUpTest {
    private val database = inMemoryDatabase()
    private val clock = TestClock(Instant.parse("2026-12-21T14:42:00Z"))
    private val now = OffsetDateTime.now(clock)
    private val today = RippleDay.of(now)
    private val entries = Entries(database, clock, wake = {})
    private val readings = Readings(database, clock)
    private val lookUp = LookUp(database)

    private val redOnion = Ingredient("Red onion", FoodName.of("onion"), listOf("Onion family"))
    private val garlic = Ingredient("Garlic", FoodName.of("garlic"), listOf("Onion family"), maybe = true)
    private val milk = Ingredient("Milk", FoodName.of("milk"), listOf("Lactose"))

    private suspend fun log(text: String, daysAgo: Long, reading: Reading): EntryId {
        val id = entries.save(EntryKind.Free(text), now.minusDays(daysAgo), timeTapped = true)
        readings.store(readings.pending().single(), reading, null, "{}", "model", promptVersion = 1)
        return id
    }

    private fun meal(name: String, vararg ingredients: Ingredient) =
        Reading(name, Meal(name, eatenOut = false, portion = null, ingredients.toList()), emptyList())

    private fun felt(name: String, severity: Severity) =
        Reading(name, null, listOf(Symptom(name, Axis.Gut, severity, startedAt = null)))

    @Test
    fun `foods, tags and symptoms are found with the entries they came up in`() = runBlocking {
        val soup = log("soup", 3, meal("Soup", redOnion, garlic))
        val salad = log("salad", 1, meal("Salad", redOnion.copy(name = "Onion")))
        val pizza = log("pizza", 0, meal("Pizza", garlic, milk))
        val bloated = log("bloated after lunch", 2, felt("Bloating", Severity.Mild))
        val again = log("so bloated", 0, felt("bloating", Severity.Severe))

        assertEquals(
            listOf(
                KnownTopic(Topic(Topic.Kind.Tag, "Onion family"), 4, related = listOf("garlic", "onion")),
                KnownTopic(Topic(Topic.Kind.Symptom, "Bloating"), 2),
                KnownTopic(Topic(Topic.Kind.Food, "garlic"), 2, setOf("Garlic"), listOf("Onion family")),
                KnownTopic(Topic(Topic.Kind.Food, "onion"), 2, setOf("Onion", "Red onion"), listOf("Onion family")),
                KnownTopic(Topic(Topic.Kind.Tag, "Lactose"), 1, related = listOf("milk")),
                KnownTopic(Topic(Topic.Kind.Food, "milk"), 1, setOf("Milk"), listOf("Lactose"))
            ),
            lookUp.topics.first()
        )
        assertEquals(
            listOf(
                Occurrence(salad, today - 1, "Salad", listOf("Onion")),
                Occurrence(soup, today - 3, "Soup", listOf("Red onion"))
            ),
            lookUp.occurrences(Topic(Topic.Kind.Food, "onion")).first()
        )
        assertEquals(
            listOf(
                Occurrence(pizza, today, "Pizza", listOf("Garlic"), maybe = true),
                Occurrence(salad, today - 1, "Salad", listOf("Onion")),
                Occurrence(soup, today - 3, "Soup", listOf("Red onion"))
            ),
            lookUp.occurrences(Topic(Topic.Kind.Tag, "Onion family")).first()
        )
        assertEquals(
            listOf(
                Occurrence(again, today, "so bloated", severity = Severity.Severe, axis = Axis.Gut),
                Occurrence(bloated, today - 2, "bloated after lunch", severity = Severity.Mild, axis = Axis.Gut)
            ),
            lookUp.occurrences(Topic(Topic.Kind.Symptom, "Bloating")).first()
        )
    }

    @Test
    fun `tags that differ only in capitals are one`() = runBlocking {
        val soup = log("soup", 1, meal("Soup", redOnion))
        val again = log("soup", 0, meal("Soup", redOnion))
        val leek = Ingredient("Leek", FoodName.of("leek"), listOf("onion family"))
        val pie = log("leek pie", 2, meal("Leek pie", leek))
        val tag = Topic(Topic.Kind.Tag, "Onion family")
        assertEquals(
            listOf(KnownTopic(tag, 3, related = listOf("onion", "leek"))),
            lookUp.topics.first().filter { it.topic.kind == Topic.Kind.Tag }
        )
        assertEquals(listOf(again, soup, pie), lookUp.occurrences(tag).first().map { it.entry })
    }

    @Test
    fun `a symptom's entry goes by its meal, or else by the words on one line`() = runBlocking {
        val bloating = felt("Bloating", Severity.Mild)
        log("lentil soup\nbloated after", 0, bloating.copy(meal = meal("Lentil soup", redOnion).meal))
        log("bloated\n\nsince noon\n", 1, bloating)
        assertEquals(
            listOf("Lentil soup", "bloated since noon"),
            lookUp.occurrences(Topic(Topic.Kind.Symptom, "Bloating")).first().map { it.title }
        )
    }

    @Test
    fun `old entries count as unread up to the last one that nobody has read`() = runBlocking {
        suspend fun old(id: String, daysAgo: Long, toRead: Boolean) = entries.saveOld(
            EntryKind.Free("soup"),
            now.minusDays(daysAgo),
            id,
            "Soup",
            isMeal = true,
            nameByHand = false,
            toRead
        )
        log("soup", 0, meal("Soup", redOnion))
        // Ready without having been read, but not from old Ripple.
        entries.save(EntryKind.DayTap(Axis.Gut, Level.Fine), now)
        assertEquals("none came from old Ripple", null, lookUp.unreadUpTo.first())
        old("1", 90, toRead = false)
        old("2", 70, toRead = false)
        old("3", 50, toRead = true)
        assertEquals("one still waits for its turn", today - 70, lookUp.unreadUpTo.first())
        readings.store(readings.pending().single(), meal("Soup", redOnion), null, "{}", "model", promptVersion = 1)
        assertEquals(today - 70, lookUp.unreadUpTo.first())
    }

    @Test
    fun `what was removed or deleted is not found, and a corrected time counts`() = runBlocking {
        val soup = log("soup", 0, meal("Soup", redOnion, milk))
        val salad = log("salad", 0, meal("Salad", garlic))
        entries.correct(soup, Change.RemoveIngredient("Red onion", FoodName.of("onion")))
        entries.correct(soup, Change.Time(now.minusDays(4)))
        entries.delete(salad)
        assertEquals(
            listOf(Topic(Topic.Kind.Tag, "Lactose"), Topic(Topic.Kind.Food, "milk")),
            lookUp.topics.first().map { it.topic }
        )
        assertEquals(emptyList<Occurrence>(), lookUp.occurrences(Topic(Topic.Kind.Food, "onion")).first())
        assertEquals(today - 4, lookUp.occurrences(Topic(Topic.Kind.Food, "milk")).first().single().day)
    }
}
