package app.ripple.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Change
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
        assertEquals(5L, AiCalls(database, TestClock(Instant.EPOCH)).costSince(Instant.EPOCH).first())
        database.close()
    }
}
