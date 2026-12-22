package app.ripple.days

import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Change
import app.ripple.core.DayLevel
import app.ripple.core.EntryKind
import app.ripple.core.GARMIN
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.Level
import app.ripple.core.RippleDay
import app.ripple.data.Days
import app.ripple.data.Entries
import app.ripple.data.HealthEvents
import app.ripple.data.Photos
import app.ripple.data.Readings
import app.ripple.data.TestClock
import app.ripple.data.inMemoryDatabase
import app.ripple.reading.FakeClaude
import app.ripple.reading.Reader
import java.io.File
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** From what is logged to the stored levels, through the real database. The rules themselves are tested in `core`. */
@RunWith(RobolectricTestRunner::class)
class DayBuildTest {
    private val database = inMemoryDatabase()
    private val clock = TestClock(Instant.parse("2026-12-21T14:42:00Z"))
    private val now = OffsetDateTime.now(clock)
    private val today = RippleDay.of(now)
    private val entries = Entries(database, clock, wake = {})
    private val claude = FakeClaude()
    private val photos = Photos(File(RuntimeEnvironment.getApplication().filesDir, "photos"))
    private val reader = Reader(claude, Readings(database, clock), photos)
    private val days = Days(database)
    private val health = HealthEvents(database)
    private val scope = CoroutineScope(Dispatchers.Default)

    @After
    fun stop() = scope.cancel()

    private fun keepUp() = scope.launch { DayBuild(days, health).keepUp() }

    /** Waits until these are all the levels there are, by day and axis. */
    private suspend fun expect(vararg levels: Pair<RippleDay, Map<Axis, DayLevel>>) {
        withTimeout(5_000) { days.between(today - 1000, today + 1000).first { it == levels.toMap() } }
    }

    private fun guess(level: Level) = DayLevel(level, isTapped = false)

    private fun reads(severity: String) = claude.answers(
        """{"title":"Bloating","occurredAt":null,"meal":null,"symptoms":[
            {"name":"Bloating","axis":"gut","severity":"$severity","startedAt":null}]}"""
    )

    @Test
    fun `a corrected time moves the level to the other day`() = runBlocking {
        val id = entries.save(EntryKind.BowelMovement(BristolForm(6), urgent = false), now)
        entries.save(EntryKind.BowelMovement(BristolForm(4), urgent = false), now)
        keepUp()
        expect(today to mapOf(Axis.Gut to guess(Level.Meh)))

        entries.correct(id, Change.Time(now.minusDays(1)))
        expect(
            today to mapOf(Axis.Gut to guess(Level.Fine)),
            today - 1 to mapOf(Axis.Gut to guess(Level.Meh))
        )
        entries.delete(id)
        expect(today to mapOf(Axis.Gut to guess(Level.Fine)))
    }

    @Test
    fun `an urgent movement off form is bad`() = runBlocking {
        entries.save(EntryKind.BowelMovement(BristolForm(6), urgent = true), now)
        keepUp()
        expect(today to mapOf(Axis.Gut to guess(Level.Bad)))
    }

    @Test
    fun `a reading and a second one after a correction both count`() = runBlocking {
        keepUp()
        val id = entries.save(EntryKind.Free("bloated"), now)
        reads("mild")
        reader.catchUp()
        expect(today to mapOf(Axis.Gut to guess(Level.Meh)))

        entries.correct(id, Change.Words("it hurt a lot"))
        reads("severe")
        reader.catchUp()
        expect(today to mapOf(Axis.Gut to guess(Level.Bad)))
    }

    @Test
    fun `a tap wins, and once it is cleared the guess is back`() = runBlocking {
        keepUp()
        entries.save(EntryKind.BowelMovement(BristolForm(6), urgent = false), now)
        entries.save(EntryKind.DayTap(Axis.Gut, Level.Fine), now)
        expect(today to mapOf(Axis.Gut to DayLevel(Level.Fine, isTapped = true)))
        entries.clearDayTap(Axis.Gut, today)
        expect(today to mapOf(Axis.Gut to guess(Level.Meh)))
    }

    @Test
    fun `what changed while nothing kept up is made up for`() = runBlocking {
        val id = entries.save(EntryKind.BowelMovement(BristolForm(6), urgent = false), now)
        val job = keepUp()
        expect(today to mapOf(Axis.Gut to guess(Level.Meh)))
        job.cancel()
        job.join()

        entries.delete(id)
        entries.save(EntryKind.DayTap(Axis.Overall, Level.Bad), now.minusDays(400))
        keepUp()
        expect(today - 400 to mapOf(Axis.Overall to DayLevel(Level.Bad, isTapped = true)))
    }

    @Test
    fun `a night that comes from the watch gives a level, and words on it can only make it worse`() = runBlocking {
        fun night(daysAgo: Long, hours: Long): HealthEvent {
            val end = now.minusDays(daysAgo).withHour(7)
            return HealthEvent("night$daysAgo", GARMIN, end.minusHours(hours), end, HealthData.Sleep())
        }
        health.keep((1L..7L).map { night(it, hours = 8) })
        keepUp()
        // Another app has the same night, which counts once.
        val short = night(0, hours = 7)
        health.keep(listOf(short, short.copy(externalId = "copy", app = "com.example.sleep")))
        expect(today to mapOf(Axis.Sleep to guess(Level.Meh)))

        // The watch app corrects it.
        health.keep(listOf(night(0, hours = 8)))
        expect(today to mapOf(Axis.Sleep to guess(Level.Fine)))
        entries.save(EntryKind.Free("slept terribly"), now)
        claude.answers(
            """{"title":"Bad night","occurredAt":null,"meal":null,"symptoms":[
                {"name":"Poor sleep","axis":"sleep","severity":"severe","startedAt":null}]}"""
        )
        reader.catchUp()
        expect(today to mapOf(Axis.Sleep to guess(Level.Bad)))
    }
}
