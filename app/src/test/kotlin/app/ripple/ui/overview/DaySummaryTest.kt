package app.ripple.ui.overview

import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.GlucoseReading
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.Level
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

    private fun entry(
        at: String,
        kind: EntryKind = EntryKind.Free("words"),
        reading: Reading? = null,
        status: ReadingStatus = ReadingStatus.Ready
    ) = Entry(EntryId(1), OffsetDateTime.parse(at), TimeFrom.Saved, Instant.EPOCH, status, kind, reading)

    private val soup =
        Reading("Soup", Meal("Soup", eatenOut = false, portion = null, ingredients = emptyList()), listOf())

    private fun reading(vararg symptoms: Symptom) = Reading("Words", meal = null, symptoms.toList())

    @Test
    fun `a day without anything is a gap, and says nothing of itself`() {
        val (one, two) = summarize(sunday, monday, emptyList(), emptyList())
        assertEquals(listOf(sunday, monday), listOf(one.day, two.day))
        assertEquals(null, one.slept)
        assertEquals(0, one.logged)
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
    fun `whatever was logged counts, read or not, and Garmin's own doesn't`() {
        val good = Symptom("Fresh", Axis.Energy, Severity.Good, startedAt = null)
        val (one, two) = summarize(
            sunday,
            monday,
            listOf(
                entry("2026-12-20T09:00+01:00", status = ReadingStatus.Pending),
                entry("2026-12-20T10:00+01:00", status = ReadingStatus.Failed),
                entry("2026-12-20T11:00+01:00", EntryKind.DayTap(Axis.Gut, Level.Fine)),
                entry("2026-12-20T12:00+01:00", reading = reading(good)),
                entry("2026-12-20T13:00+01:00", reading = reading())
            ),
            listOf(night("night", "2026-12-20T23:00+01:00", "2026-12-21T07:00+01:00"))
        )
        assertEquals(5 to 0, one.logged to two.logged)
    }

    @Test
    fun `the line through the weeks breaks where one has no night`() {
        // A week later each, and an hour longer.
        fun night(week: Long): HealthEvent {
            val asleep = OffsetDateTime.parse("2026-12-20T23:00+01:00").plusWeeks(week)
            return night("night$week", "$asleep", "${asleep.plusHours(7 + week)}")
        }
        val means = summarize(monday, monday + 34, emptyList(), listOf(night(0), night(1), night(3), night(4)))
            .chunked(7).map { it.meanSleep()?.toHours() }
        assertEquals(listOf(7L to 8L, 10L to 11L), means.joined())
    }

    @Test
    fun `a nap alone is no night, but a short night and a long sleep by day are`() {
        fun day(from: String, to: String) = summarize(
            sunday,
            sunday,
            emptyList(),
            listOf(night("sleep", "2026-12-20T$from+01:00", "2026-12-20T$to+01:00"))
        ).single()
        assertEquals(null, day("15:00", "15:20").slept)
        assertEquals("the day still shows it", 1, day("15:00", "15:20").sleep.size)
        assertEquals(Duration.ofHours(2), day("03:30", "05:30").slept)
        assertEquals(Duration.ofHours(4), day("09:00", "13:00").slept)
    }

    @Test
    fun `every movement has a place of its own`() {
        for (count in listOf(1, 3, 4, 8)) {
            for (perRow in listOf(1, 3)) {
                val places = placesAround(count, perRow)
                assertEquals(count, places.toSet().size)
                assertEquals(minOf(count, perRow), places.groupBy { it.y }.maxOf { it.value.size })
                assertEquals("around the middle", 0f, places.map { it.y }.let { it.first() + it.last() })
            }
        }
    }

    private fun glucose(time: String, sensor: String = "MADE-UP-1") =
        GlucoseReading(OffsetDateTime.parse("2026-12-20T$time"), mgdl = 90, sensor)

    @Test
    fun `a glucose line breaks at a silence of 20 minutes, and a lone reading is kept`() {
        assertEquals(emptyList<Any>(), stretches(emptyList()))
        val alone = listOf(glucose("08:00+01:00"))
        assertEquals(listOf(alone), stretches(alone))

        val joined = listOf(glucose("09:00+01:00"), glucose("09:19+01:00"))
        val between = listOf(glucose("09:39+01:00"))
        val after = listOf(glucose("09:59+01:00"), glucose("10:00+01:00"))
        assertEquals(listOf(joined, between, after), stretches(joined + between + after))
    }

    @Test
    fun `a glucose line breaks where the clock changes, either way`() {
        val before = listOf(glucose("11:55+01:00"), glucose("12:00+01:00"))
        val east = listOf(glucose("18:05+07:00"), glucose("18:10+07:00"))
        val west = listOf(glucose("11:05Z"), glucose("11:10Z"))
        assertEquals(listOf(before, east), stretches(before + east))
        assertEquals(listOf(before, west), stretches(before + west))
    }

    @Test
    fun `each glucose sensor has its own line`() {
        val old = listOf(glucose("09:00+01:00"), glucose("09:05+01:00"))
        val new = listOf(glucose("09:01+01:00", "MADE-UP-2"), glucose("09:06+01:00", "MADE-UP-2"))
        assertEquals(listOf(old, new), stretches(listOf(old[0], new[0], old[1], new[1])))
    }

    @Test
    fun `a gap that old Ripple filled is no gap, also while another sensor goes on`() {
        val first = listOf(glucose("09:00+01:00"), glucose("09:05+01:00"))
        val filled = listOf(glucose("09:10+01:00", "Juggluco"), glucose("09:40+01:00", "Juggluco"))
        val last = listOf(glucose("09:45+01:00"), glucose("09:50+01:00"))
        val other = listOf("08:58", "09:07", "09:17", "09:27", "09:37", "09:47", "09:57").map {
            glucose("$it+01:00", "MADE-UP-2")
        }
        val day = (first + filled + last).sortedBy { it.at }
        assertEquals(listOf(first + filled[0], listOf(filled[1]) + last), stretches(day))
        assertEquals(
            listOf(other, first + filled[0], listOf(filled[1]) + last),
            stretches((day + other).sortedBy { it.at })
        )
    }

    @Test
    fun `the glucose drawing reaches as far as the values, both ways`() {
        assertEquals(3f..10f, glucoseScale(emptyList()))
        assertEquals(3f..10f, glucoseScale(listOf(4.5f, 8f)))
        assertEquals(2.2f..10f, glucoseScale(listOf(5f, 2.2f)))
        assertEquals(3f..14f, glucoseScale(listOf(14f, 5f)))
    }

    @Test
    fun `usual sleep is the middle half, once there are enough nights`() {
        val nights = listOf(9L, 5, 6, 7, 7, 8, 7, 8).map(Duration::ofHours)
        assertEquals(null, usualSleep(nights.take(6)))
        assertEquals(Duration.ofHours(7)..Duration.ofHours(8), usualSleep(nights))
        assertEquals(Duration.ofHours(6)..Duration.ofHours(8), usualSleep(nights.take(7)))
    }
}
