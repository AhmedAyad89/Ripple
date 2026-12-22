package app.ripple.ui.overview

import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.HealthData
import app.ripple.core.Meal
import app.ripple.core.Reading
import app.ripple.core.ReadingStatus
import app.ripple.core.RippleDay
import app.ripple.core.Severity
import app.ripple.core.Symptom
import app.ripple.core.TimeFrom
import app.ripple.imports.night
import app.ripple.imports.workout
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DaySummaryTest {
    private val sunday = RippleDay(LocalDate.parse("2026-12-20"))
    private val monday = sunday + 1

    private fun entry(at: String, kind: EntryKind = EntryKind.Free("words"), reading: Reading? = null) =
        Entry(EntryId(1), OffsetDateTime.parse(at), TimeFrom.Saved, Instant.EPOCH, ReadingStatus.Ready, kind, reading)

    private val soup =
        Reading("Soup", Meal("Soup", eatenOut = false, portion = null, ingredients = emptyList()), listOf())

    private fun reading(vararg symptoms: Symptom) = Reading("Words", meal = null, symptoms.toList())

    @Test
    fun `a day without anything is a gap, and says nothing of itself`() {
        val (one, two) = summarize(sunday, monday, emptyList(), emptyList())
        assertEquals(listOf(sunday, monday), listOf(one.day, two.day))
        assertEquals(null, one.slept)
        assertEquals(emptyList<Any>(), one.meals + one.gut + one.otherSymptoms + one.movements + one.workouts)
    }

    @Test
    fun `everything lands on its own day, and past midnight goes on counting`() {
        val day = summarize(
            sunday,
            monday,
            listOf(
                entry("2026-12-21T01:30+01:00", reading = soup),
                entry("2026-12-20T13:00+01:00", reading = soup),
                entry("2026-12-20T14:00+01:00"),
                entry("2026-12-20T09:00+01:00", EntryKind.BowelMovement(BristolForm(6), urgent = false))
            ),
            listOf(
                night("night", "2026-12-19T23:00+01:00", "2026-12-20T07:00+01:00", HealthData.Sleep(awakeMinutes = 30)),
                night("nap", "2026-12-20T15:00+01:00", "2026-12-20T15:20+01:00"),
                workout("lift", "2026-12-20T18:00+01:00", 65, "Strength training")
            )
        ).first()
        assertEquals("not what is no meal", listOf(13f, 25.5f), day.meals.map { it.hour })
        assertEquals(listOf(Moment(9f, BristolForm(6))), day.movements)
        assertEquals("the nap counts too", Duration.ofMinutes(470), day.slept)
        assertEquals(-1f, day.sleep.first().start.hourOf(sunday))
        assertEquals(listOf("lift"), day.workouts.map { it.externalId })
    }

    @Test
    fun `a symptom stands where it began, and a good report is none`() {
        fun symptom(axis: Axis, severity: Severity, startedAt: String? = null) =
            Symptom("Something", axis, severity, startedAt?.let(OffsetDateTime::parse))

        val day = summarize(
            sunday,
            sunday,
            listOf(
                entry(
                    "2026-12-20T15:00+01:00",
                    reading = reading(
                        symptom(Axis.Gut, Severity.Mild, "2026-12-20T13:30+01:00"),
                        symptom(Axis.Gut, Severity.Severe, "2026-12-19T20:00+01:00"),
                        symptom(Axis.Energy, Severity.Good),
                        symptom(Axis.Overall, Severity.Moderate)
                    )
                )
            ),
            emptyList()
        ).single()
        assertEquals(listOf(Moment(13.5f, Severity.Mild), Moment(15f, Severity.Severe)), day.gut)
        assertEquals(listOf(Moment(15f, Severity.Moderate)), day.otherSymptoms)
    }

    @Test
    fun `usual sleep is the middle half, once there are enough nights`() {
        val nights = listOf(9L, 5, 6, 7, 7, 8, 7, 8).map(Duration::ofHours)
        assertEquals(null, usualSleep(nights.take(6)))
        assertEquals(Duration.ofHours(7)..Duration.ofHours(8), usualSleep(nights))
        assertEquals(Duration.ofHours(6)..Duration.ofHours(8), usualSleep(nights.take(7)))
    }
}
