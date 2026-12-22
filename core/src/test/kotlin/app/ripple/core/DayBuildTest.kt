package app.ripple.core

import app.ripple.core.Axis.Energy
import app.ripple.core.Axis.Gut
import app.ripple.core.Axis.Overall
import app.ripple.core.Axis.Sleep
import app.ripple.core.Level.Bad
import app.ripple.core.Level.Fine
import app.ripple.core.Level.Meh
import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayBuildTest {
    private fun tapped(at: String, axis: Axis, level: Level) =
        Evidence.Tapped(OffsetDateTime.parse(at), EntryKind.DayTap(axis, level))

    private fun moved(at: String, form: Int, urgent: Boolean = false) =
        Evidence.Moved(OffsetDateTime.parse(at), EntryKind.BowelMovement(BristolForm(form), urgent))

    private fun felt(at: String, axis: Axis, severity: Severity) =
        Evidence.Felt(OffsetDateTime.parse(at), axis, severity)

    private fun day(date: String) = RippleDay(LocalDate.parse(date))

    private fun tap(level: Level) = DayLevel(level, isTapped = true)

    private fun guess(level: Level) = DayLevel(level, isTapped = false)

    @Test
    fun `a week with known answers`() {
        val days = buildDays(
            listOf(
                // Monday: all ordinary.
                moved("2026-12-14T08:00+01:00", form = 4),
                felt("2026-12-14T15:00+01:00", Energy, Severity.Good),
                // Tuesday: a loose one, and a night that was read as mildly bad.
                moved("2026-12-15T08:00+01:00", form = 4),
                moved("2026-12-15T12:00+01:00", form = 6),
                felt("2026-12-15T07:30+01:00", Sleep, Severity.Mild),
                // Wednesday: a hard one in a hurry, and words on the whole day.
                moved("2026-12-16T09:00+01:00", form = 1, urgent = true),
                felt("2026-12-16T21:00+01:00", Overall, Severity.Mild),
                // Thursday: urgent, but of an ordinary form.
                moved("2026-12-17T09:00+01:00", form = 3, urgent = true),
                // Friday: tapped fine, with no word of the gut.
                tapped("2026-12-18T20:00+01:00", Overall, Fine),
                // Saturday: tapped fine, though the gut was not.
                tapped("2026-12-19T20:00+01:00", Overall, Fine),
                felt("2026-12-19T14:00+01:00", Gut, Severity.Moderate)
                // Sunday: nothing.
            )
        )
        assertEquals(
            mapOf(
                day("2026-12-14") to mapOf(Gut to guess(Fine), Energy to guess(Fine)),
                day("2026-12-15") to mapOf(Gut to guess(Meh), Sleep to guess(Meh)),
                day("2026-12-16") to mapOf(Gut to guess(Bad), Overall to guess(Meh)),
                day("2026-12-17") to mapOf(Gut to guess(Fine)),
                day("2026-12-18") to mapOf(Gut to guess(Fine), Overall to tap(Fine)),
                day("2026-12-19") to mapOf(Gut to guess(Bad), Overall to tap(Fine))
            ),
            days
        )
    }

    @Test
    fun `forms 3 to 5 are ordinary`() {
        assertEquals(listOf(1, 2, 6, 7), (1..7).filter { BristolForm(it).isOff })
    }

    @Test
    fun `only a tap of fine says anything about the gut`() {
        val at = "2026-12-14T20:00+01:00"
        assertEquals(setOf(Overall), buildDays(listOf(tapped(at, Overall, Meh))).values.single().keys)
        assertEquals(setOf(Overall), buildDays(listOf(felt(at, Overall, Severity.Good))).values.single().keys)
    }

    @Test
    fun `how strong a symptom is sets the level`() {
        val levels = Severity.entries.associateWith {
            buildDays(listOf(felt("2026-12-14T12:00+01:00", Gut, it))).values.single().getValue(Gut).level
        }
        assertEquals(
            mapOf(Severity.Good to Fine, Severity.Mild to Meh, Severity.Moderate to Bad, Severity.Severe to Bad),
            levels
        )
    }

    @Test
    fun `a day ends at two at night, by the clock where it was logged`() {
        val days = buildDays(
            listOf(
                felt("2026-12-15T01:59+01:00", Gut, Severity.Mild),
                felt("2026-12-15T02:00+01:00", Gut, Severity.Severe),
                // The same moment as 03:30 in Berlin.
                felt("2026-12-19T21:30-05:00", Gut, Severity.Mild)
            )
        )
        assertEquals(
            mapOf(
                day("2026-12-14") to mapOf(Gut to guess(Meh)),
                day("2026-12-15") to mapOf(Gut to guess(Bad)),
                day("2026-12-19") to mapOf(Gut to guess(Meh))
            ),
            days
        )
    }

    @Test
    fun `a word on sleep after midnight is about the coming morning, but a tap is about the day that is ending`() {
        val days = buildDays(
            listOf(
                felt("2026-12-15T01:30+01:00", Sleep, Severity.Moderate),
                tapped("2026-12-15T01:30+01:00", Sleep, Fine)
            )
        )
        assertEquals(
            mapOf(day("2026-12-15") to mapOf(Sleep to guess(Bad)), day("2026-12-14") to mapOf(Sleep to tap(Fine))),
            days
        )
    }

    @Test
    fun `of two taps for the same axis the later counts`() {
        val days = buildDays(
            listOf(tapped("2026-12-14T20:00+01:00", Gut, Bad), tapped("2026-12-14T09:00+01:00", Gut, Meh))
        )
        assertEquals(mapOf(Gut to tap(Meh)), days.values.single())
    }

    private val monday = day("2026-12-14")

    /** Nights of so many minutes, one a day from Monday on. */
    private fun nights(vararg minutes: Long) =
        minutes.withIndex().associate { (index, it) -> monday + index to Duration.ofMinutes(it) }

    private fun sleepOf(nights: Map<RippleDay, Duration>) = buildDays(emptyList(), nights).mapValues { (_, levels) ->
        assertEquals(setOf(Sleep), levels.keys)
        assertEquals(false, levels.getValue(Sleep).isTapped)
        levels.getValue(Sleep).level
    }

    @Test
    fun `a night is held against the usual one, once seven are known`() {
        val week = longArrayOf(480, 470, 490, 480, 300, 600, 480)
        assertEquals(emptyMap<RippleDay, Level>(), sleepOf(nights(*week)))
        val levels = listOf(700L to Fine, 480L to Fine, 436L to Fine, 435L to Meh, 391L to Meh, 390L to Bad)
        for ((minutes, level) in levels) {
            assertEquals("$minutes", mapOf(monday + 7 to level), sleepOf(nights(*week, minutes)))
        }
    }

    @Test
    fun `a day without a night of its own has a usual one too`() {
        val nights = nights(480, 470, 490, 480, 300, 600, 480)
        val usual = Duration.ofMinutes(480)
        assertEquals(
            mapOf(monday + 7 to usual, monday + 20 to usual),
            usualSleep(nights, listOf(monday, monday + 6, monday + 7, monday + 20))
        )
    }

    @Test
    fun `the usual night is the median of the last 28, and gaps don't count`() {
        // Long ago it was nine hours, and since then seven.
        val changed = nights(*LongArray(30) { 540 }, *LongArray(28) { 420 }, 420)
        assertEquals(Fine, sleepOf(changed).getValue(monday + 58))
        assertEquals(Bad, sleepOf(changed).getValue(monday + 30))
        val withGaps = changed.mapKeys { (day, _) ->
            monday +
                3 * (day.date.toEpochDay() - monday.date.toEpochDay()).toInt()
        }
        assertEquals(sleepOf(changed).values.toList(), sleepOf(withGaps).values.toList())
        // Of the last 28, half are nine hours and half are seven, so it is eight. One night more or less would tip it.
        val tipping = nights(*LongArray(15) { 540 }, *LongArray(14) { 420 }, 435)
        assertEquals(Meh, sleepOf(tipping).getValue(monday + 29))
        // Of an even number, the middle between both: 450, so 400 is 50 short.
        val even = nights(420, 420, 420, 420, 480, 480, 480, 480, 400)
        assertEquals(Meh, sleepOf(even).getValue(monday + 8))
    }

    @Test
    fun `of the watch and words the worse counts, and a tap goes before both`() {
        val nights = nights(480, 480, 480, 480, 480, 480, 480, 420)
        val good = felt("2026-12-21T08:00+01:00", Sleep, Severity.Good)
        val poor = felt("2026-12-21T08:00+01:00", Sleep, Severity.Severe)
        val tap = tapped("2026-12-21T09:00+01:00", Sleep, Fine)
        assertEquals(mapOf(Sleep to guess(Meh)), buildDays(listOf(good), nights)[monday + 7])
        assertEquals(mapOf(Sleep to guess(Bad)), buildDays(listOf(poor), nights)[monday + 7])
        assertEquals(mapOf(Sleep to tap(Fine)), buildDays(listOf(poor, tap), nights)[monday + 7])
    }

    // What must hold for any days at all, tried on many that are made up by chance, always the same ones.

    private val manyWeeks = (0 until 300).map { seed ->
        val random = Random(seed)
        val monday = OffsetDateTime.parse("2026-12-14T00:00+01:00")
        List(random.nextInt(25)) {
            val at = monday.plusMinutes(random.nextLong(7 * 24 * 60))
            when (random.nextInt(3)) {
                0 -> Evidence.Tapped(at, EntryKind.DayTap(Axis.entries.random(random), Level.entries.random(random)))

                1 -> Evidence.Moved(
                    at,
                    EntryKind.BowelMovement(BristolForm(random.nextInt(1, 8)), random.nextBoolean())
                )

                else -> Evidence.Felt(at, Axis.entries.random(random), Severity.entries.random(random))
            }
        }
    }

    @Test
    fun `a tap always wins`() = manyWeeks.forEach { week ->
        val taps = week.filterIsInstance<Evidence.Tapped>()
            .associate { (RippleDay.of(it.at) to it.tap.axis) to it.tap.level }
        val tapped = buildDays(week).flatMap { (day, levels) ->
            levels.filterValues { it.isTapped }.map { (axis, it) -> (day to axis) to it.level }
        }.toMap()
        assertEquals(taps, tapped)
    }

    @Test
    fun `without a tap, one more bad thing never makes a day better`() = manyWeeks.forEach { week ->
        val at = OffsetDateTime.parse("2026-12-16T12:00+01:00")
        for (axis in Axis.entries) {
            val before = buildDays(week)[RippleDay.of(at)]?.get(axis)
            val after = buildDays(week + Evidence.Felt(at, axis, Severity.Mild)).getValue(RippleDay.of(at))
            val now = after.getValue(axis)
            assertTrue("$axis went from $before to $now", now.isTapped || now.level >= (before?.level ?: Meh))
        }
    }

    @Test
    fun `days don't touch each other, and one without evidence is left out`() = manyWeeks.forEach { week ->
        val days = buildDays(week)
        assertTrue(days.values.none { it.isEmpty() })
        for ((day, levels) in days) {
            // A word on sleep counts for the calendar day, so this keeps the hours that both ways of counting share.
            val ofThatDay = week.filter { it.at.toLocalDate() == day.date || RippleDay.of(it.at) == day }
            assertEquals(levels, buildDays(ofThatDay)[day])
        }
    }
}
