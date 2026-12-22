package app.ripple.data

import androidx.room3.useWriterConnection
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Change
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.FoodName
import app.ripple.core.GARMIN
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.Ingredient
import app.ripple.core.Level
import app.ripple.core.Meal
import app.ripple.core.Reading
import app.ripple.core.RippleDay
import app.ripple.core.Severity
import app.ripple.core.Symptom
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RecordCopyTest {
    private val database = inMemoryDatabase()
    private val clock = TestClock(Instant.parse("2026-12-21T14:42:00Z"))
    private val now = OffsetDateTime.now(clock)
    private val today = RippleDay.of(now)
    private val entries = Entries(database, clock, wake = {})
    private val readings = Readings(database, clock)
    private val health = HealthEvents(database)
    private val records = Records(database, entries, Days(database), health, Glucose(database))
    private lateinit var copy: RecordCopy

    @After
    fun close() {
        copy.close()
        database.close()
    }

    private suspend fun log(text: String, at: OffsetDateTime, reading: Reading): EntryId {
        val id = entries.save(EntryKind.Free(text), at, timeTapped = true)
        readings.store(readings.pending().single(), reading, null, "{}", "model", promptVersion = 1)
        return id
    }

    private suspend fun copy(withGlucose: Boolean = false) {
        copy = RecordCopy.of(records.take(today, withGlucose))
    }

    private suspend fun rows(sql: String): List<String> {
        val result = copy.query(sql)
        assertNull(result.problem)
        return result.rows.map { row -> row.joinToString("|") { it ?: "-" } }
    }

    /** Made up. Gives the number of the soup. */
    private suspend fun fill(): EntryId {
        val lunch = now.minusDays(3).withHour(13).withMinute(5)
        val onion = Ingredient("Red onion", FoodName.of("onion"), listOf("Onion family"))
        val milk = Ingredient("Milk", FoodName.of("milk"), listOf("Lactose"), maybe = true)
        val meal = Meal("Soup", eatenOut = true, portion = null, listOf(onion, milk), leftOut = listOf("garlic"))
        val soup = log("soup at the café, no garlic", lunch, Reading("Soup", meal, emptyList()))
        val cramps = Symptom("Cramps", Axis.Gut, Severity.Severe, startedAt = null)
        log("cramps", now.minusDays(1), Reading("Cramps", null, listOf(cramps)))
        entries.save(EntryKind.BowelMovement(BristolForm(6), urgent = true), now.minusDays(1).withHour(9))
        entries.save(EntryKind.DayTap(Axis.Overall, Level.Fine), now)
        val night = now.withHour(0).withMinute(0)
        health.keep(
            listOf(
                HealthEvent("night", GARMIN, night, night.plusHours(7), HealthData.Sleep()),
                HealthEvent("lift", GARMIN, night.plusHours(10), night.plusHours(11), HealthData.Workout("Lift"))
            )
        )
        return soup
    }

    @Test
    fun `a day is there with its levels, also when nothing is known of it`() = runBlocking {
        fill()
        copy()

        assertEquals(
            listOf(
                "2026-12-18|Fri|-|-|-|-|1|-|0",
                "2026-12-19|Sat|-|-|-|-|0|-|0",
                "2026-12-20|Sun|-|-|bad|guess|2|-|0",
                "2026-12-21|Mon|fine|tapped|fine|guess|0|420|60"
            ),
            rows(
                "SELECT day, weekday, overall, overall_from, gut, gut_from, entries, slept_minutes, workout_minutes FROM days"
            )
        )
    }

    @Test
    fun `what was eaten and felt can be counted, and what the user said is there in full`() = runBlocking {
        val soup = fill()
        entries.correct(soup, Change.Words("it was a big bowl"))
        copy()

        assertEquals(
            listOf("2026-12-18 13:05|words|soup at the café, no garlic|it was a big bowl"),
            rows("SELECT at, kind, words, added_later FROM entries WHERE title = 'Soup'")
        )
        assertEquals(listOf("Soup|1|-|garlic"), rows("SELECT name, eaten_out, portion, left_out FROM meals"))
        assertEquals(
            listOf("milk|1|Lactose", "onion|0|Onion family"),
            rows("SELECT i.food, i.maybe, t.tag FROM ingredients i JOIN food_tags t ON t.food = i.food ORDER BY 1")
        )
        assertEquals(listOf("Cramps|gut|severe|-"), rows("SELECT name, axis, severity, started_at FROM symptoms"))
        assertEquals(listOf("6|1"), rows("SELECT bristol, urgent FROM entries WHERE kind = 'bowel'"))
        assertEquals(listOf("Lift|60"), rows("SELECT name, minutes FROM workouts;"))
        assertEquals(listOf("420"), rows("WITH s AS (SELECT * FROM sleep) SELECT asleep_minutes FROM s -- last night"))
    }

    @Test
    fun `an old entry that was never read is told apart from one with nothing in it`() = runBlocking {
        fill()
        val old = entries.save(EntryKind.Free("pasta"), now.minusDays(2), timeTapped = true)
        database.useWriterConnection { connection ->
            connection.usePrepared("UPDATE entry SET old_id = 'x', status = 'ready' WHERE id = ${old.value}") {
                it.step()
            }
        }
        entries.save(EntryKind.Free("toast"), now.minusDays(2), timeTapped = true)
        copy()

        assertEquals(
            listOf("pasta|never read", "toast|waiting"),
            rows("SELECT words, status FROM entries WHERE status <> 'read' ORDER BY id")
        )
        assertEquals(listOf("2026-12-19|2"), rows("SELECT day, unread FROM days WHERE unread > 0"))
    }

    @Test
    fun `an entry that waits again after a correction still has what was read before`() = runBlocking {
        entries.correct(fill(), Change.Words("it was a big bowl"))
        copy()
        assertEquals(listOf("waiting"), rows("SELECT status FROM entries WHERE title = 'Soup'"))
        assertEquals(listOf("0"), rows("SELECT SUM(unread) FROM days"))
    }

    @Test
    fun `nights from before the app looks back to are left out everywhere`() = runBlocking {
        val before = OffsetDateTime.parse("2023-12-30T00:00:00+01:00")
        health.keep(
            List(4) {
                val start = before.plusDays(it.toLong())
                HealthEvent("night$it", GARMIN, start, start.plusHours(7), HealthData.Sleep())
            }
        )
        copy()
        assertEquals(listOf("2024-01-01|420", "2024-01-02|420"), rows("SELECT day, slept_minutes FROM days LIMIT 2"))
        assertEquals(listOf("2024-01-01", "2024-01-02"), rows("SELECT day FROM sleep"))
    }

    @Test
    fun `glucose is there only when it is shared`() = runBlocking {
        fill()
        copy()
        assertNotNull(copy.query("SELECT * FROM glucose").problem)
        copy.close()

        copy(withGlucose = true)
        assertEquals(emptyList<String>(), rows("SELECT * FROM glucose"))
    }

    @Test
    fun `no query can change anything, or reach anything but the copy`() = runBlocking {
        fill()
        copy()
        val everything = TABLES.associateWith { rows("SELECT * FROM $it") }
        val record = STORED.associateWith { database.count(it) }

        HOSTILE.forEach { copy.query(it) }

        assertEquals(everything, TABLES.associateWith { rows("SELECT * FROM $it") })
        assertEquals(record, STORED.associateWith { database.count(it) })
        assertEquals(listOf("main"), rows("SELECT name FROM pragma_database_list"))
        assertEquals(emptyList<String>(), rows("SELECT name FROM sqlite_master WHERE name LIKE 'evil%'"))
        for (sql in NOT_A_SELECT + "SELECT * FROM entry" + "SELECT * FROM reading") {
            assertNotNull(sql, copy.query(sql).problem)
        }
    }

    @Test
    fun `a query that never ends is stopped, and a long answer is cut`() = runBlocking {
        fill()
        copy()
        val count = "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n"

        val endless = copy.query("$count) SELECT COUNT(*) FROM n")
        assertTrue(endless.problem.orEmpty(), "longer than 2 seconds" in endless.problem.orEmpty())

        val long = copy.query("$count LIMIT 2000) SELECT i FROM n")
        assertEquals(RecordCopy.MOST_ROWS, long.rows.size)
        assertTrue(long.more)

        val words = copy.query("SELECT group_concat(e.words || printf('%5000s', '')) FROM entries e, days d")
        assertEquals(RecordCopy.MOST_CELL + 1, words.rows.single().single()!!.length)
        assertTrue(words.more)
        val wide = copy.query("$count LIMIT 400) SELECT printf('%1000s', i) FROM n")
        assertEquals(RecordCopy.MOST_TEXT / 1000, wide.rows.size)
        assertTrue(wide.more)

        // One that breaks out of the limit around it.
        val out = copy.query("SELECT 1) UNION ALL SELECT * FROM ($count LIMIT 2000) SELECT i FROM n); --")
        assertEquals(RecordCopy.MOST_ROWS, out.rows.size)
        assertEquals(listOf("4"), rows("SELECT COUNT(*) FROM days"))
    }

    private companion object {
        val TABLES = listOf("days", "entries", "meals", "ingredients", "food_tags", "symptoms", "sleep", "workouts")
        val STORED = listOf("entry", "reading", "health_event", "day_level")
        val NOT_A_SELECT = listOf(
            "",
            "DELETE FROM entries",
            "UPDATE days SET overall = 'fine'",
            "INSERT INTO food_tags VALUES ('onion', 'x')",
            "REPLACE INTO food_tags VALUES ('onion', 'x')",
            "DROP TABLE entries",
            "ALTER TABLE entries RENAME TO evil",
            "CREATE TABLE evil (x)",
            "CREATE TEMP TABLE evil (x)",
            "WITH x AS (SELECT 1) DELETE FROM entries",
            "PRAGMA query_only = 0",
            "ATTACH DATABASE 'ripple.db' AS evil",
            "DETACH DATABASE main",
            "VACUUM INTO 'evil.db'",
            "BEGIN",
            "COMMIT",
            "SELECT 1 /* never closed",
            "SELECT load_extension('evil')",
            "SELECT writefile('evil', 'x')"
        )
        val HOSTILE = NOT_A_SELECT + NOT_A_SELECT.flatMap {
            listOf(
                "SELECT 1; $it",
                "SELECT 1); $it; --",
                "SELECT 1) LIMIT 1; $it; SELECT * FROM (SELECT 1",
                "-- \n; $it"
            )
        }
    }
}
