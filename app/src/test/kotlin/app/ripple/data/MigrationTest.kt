package app.ripple.data

import android.content.Context
import androidx.room3.useReaderConnection
import androidx.test.core.app.ApplicationProvider
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Change
import app.ripple.core.DayLevel
import app.ripple.core.EntryKind
import app.ripple.core.FoodName
import app.ripple.core.Ingredient
import app.ripple.core.Level
import app.ripple.core.Meal
import app.ripple.core.Portion
import app.ripple.core.Reading
import app.ripple.core.RippleDay
import app.ripple.core.Severity
import app.ripple.core.Symptom
import app.ripple.core.buildDays
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `a record from version 1 comes through whole`() = runBlocking {
        val file = File(context.cacheDir, "old.db").also(::writeVersion1)
        // Room compares every table and view with what this version expects, and fails if one differs.
        val database = RippleDatabase.open(context, file)
        val entries = Entries(database, TestClock(Instant.parse("2026-12-21T14:00:00Z")), wake = {})

        val soup = entries.on(RippleDay(LocalDate.parse("2026-12-20"))).first().single()
        val lentils = Ingredient("Red lentils", FoodName.of("red lentil"), listOf("Pulses (GOS)"))
        val meal = Meal("Lentil soup", eatenOut = false, Portion.Large, listOf(lentils), leftOut = listOf("Garlic"))
        val symptom = Symptom("Bloating", Axis.Gut, Severity.Mild, startedAt = null)
        assertEquals(EntryKind.Free("lentil soup last night", listOf("soup.jpg")), soup.kind)
        assertEquals(Reading("Lentil soup", meal, listOf(symptom)), soup.reading)
        assertEquals(listOf(Change.SetPortion(Portion.Large)), soup.corrections.map { it.change })

        val others = entries.on(RippleDay(LocalDate.parse("2026-12-21"))).first()
        assertEquals(
            listOf(EntryKind.DayTap(Axis.Gut, Level.Meh), EntryKind.BowelMovement(BristolForm(4), urgent = true)),
            others.map { it.kind }
        )
        assertEquals("the deleted one is kept too", 4, database.count("entry"))
        assertEquals(5L, AiCalls(database, TestClock(Instant.EPOCH)).costSince(Instant.EPOCH).first().values.sum())
        database.close()
    }

    @Test
    fun `from every earlier version the levels of the days can be built`() = runBlocking {
        val first = RippleDay(LocalDate.parse("2026-12-20"))
        for (version in 1 until RippleDatabase.VERSION) {
            val file = File(context.cacheDir, "version$version.db").also { writeADay(it, version) }
            val database = RippleDatabase.open(context, file)
            val days = Days(database)
            days.keep(buildDays(days.evidence.first()))
            assertEquals(
                "from version $version",
                mapOf(
                    first to DayLevel(Level.Meh, isTapped = false),
                    first + 1 to DayLevel(Level.Meh, isTapped = true)
                ),
                days.between(first, first + 1).first().mapValues { it.value.getValue(Axis.Gut) }
            )
            database.close()
        }
    }

    @Test
    fun `what old Ripple called an entry moves to the entry`() = runBlocking {
        val file = File(context.cacheDir, "imported.db").also(::writeVersion4)
        val database = RippleDatabase.open(context, file)
        val entries = Entries(database, TestClock(Instant.parse("2026-12-21T14:00:00Z")), wake = {})

        val day = entries.on(RippleDay(LocalDate.parse("2026-12-21"))).first().associateBy { it.id.value }
        assertEquals(
            mapOf(
                1L to ("Rice bowl" to "Rice bowl"),
                2L to ("Pasta with pesto" to "Pasta with pesto"),
                3L to ("Late toast" to "Toast"),
                5L to ("Toast" to null)
            ),
            day.mapValues { (_, entry) -> entry.reading?.title to entry.reading?.meal?.name }
        )
        assertEquals(listOf(Change.Rename("Rice bowl")), day.getValue(1).corrections.map { it.change })
        assertEquals(
            listOf("1|1|Rice bowl|1", "2|2|Pasta|1", "3|it's \"x\"|null|0", "4|4|A cat|0", "5|null|null|null"),
            database.useReaderConnection { connection ->
                connection.usePrepared("SELECT id, old_id, old_name, old_is_meal FROM entry ORDER BY id") {
                    buildList {
                        while (it.step()) {
                            add((0..3).joinToString("|") { at -> if (it.isNull(at)) "null" else it.getText(at) })
                        }
                    }
                }
            }
        )
        assertEquals("only the AI's own", 3, database.count("reading"))
        database.close()
    }
}
