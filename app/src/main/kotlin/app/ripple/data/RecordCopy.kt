package app.ripple.data

import android.database.Cursor
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import android.os.OperationCanceledException
import androidx.core.database.sqlite.transaction
import app.ripple.core.Axis
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.EntryKind
import app.ripple.core.HealthData
import app.ripple.core.ReadingStatus
import java.io.Closeable
import java.time.Duration
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.Timer
import kotlin.concurrent.schedule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a query found, or in [problem] why it didn't run, for the coach to read. */
data class QueryResult(
    val columns: List<String>,
    val rows: List<List<String?>>,
    /** There was more than is given here: rows, or the end of a long text, which then stops with "…". */
    val more: Boolean,
    val problem: String?
)

/**
 * Runs the coach's queries over a copy of a [Record], in a database of its own that is only in memory. The real one is
 * not even open here, so no query can reach it, whatever it says: it can only read, and only what is in [tablesFor].
 */
class RecordCopy private constructor(private val database: SQLiteDatabase) : Closeable {

    /** Runs one SELECT. */
    suspend fun query(sql: String): QueryResult = withContext(Dispatchers.IO) {
        val cancel = CancellationSignal()
        val timer = Timer(true)
        timer.schedule(MOST_TIME.toMillis()) { cancel.cancel() }
        try {
            // Nothing but a SELECT can stand in here, and Android drops whatever follows a first statement.
            val one = "SELECT * FROM (\n${sql.trim().trimEnd(';')}\n) LIMIT ${MOST_ROWS + 1}"
            database.rawQuery(one, null, cancel).use { it.toResult() }
        } catch (e: SQLException) {
            failed(e.message ?: "The query failed.")
        } catch (_: OperationCanceledException) {
            failed("Stopped, since it took longer than ${MOST_TIME.seconds} seconds.")
        } catch (e: IllegalStateException) {
            // A row that is too long for Android to hand over.
            failed(e.message ?: "The query failed.")
        } finally {
            timer.cancel()
        }
    }

    override fun close() = database.close()

    private fun failed(problem: String) = QueryResult(emptyList(), emptyList(), more = false, problem)

    private fun Cursor.toResult(): QueryResult {
        val rows = mutableListOf<List<String?>>()
        var length = 0
        var more = false
        while (moveToNext()) {
            val row = List(columnCount) { if (isNull(it)) null else textAt(it) }
            length += row.sumOf { minOf(it.orEmpty().length, MOST_CELL) }
            if (rows.size == MOST_ROWS || length > MOST_TEXT) {
                more = true
                break
            }
            if (row.any { it.orEmpty().length > MOST_CELL }) more = true
            rows += row.map { if (it != null && it.length > MOST_CELL) it.take(MOST_CELL) + "…" else it }
        }
        return QueryResult(columnNames.toList(), rows, more, problem = null)
    }

    private fun Cursor.textAt(column: Int) =
        if (getType(column) == Cursor.FIELD_TYPE_BLOB) "(blob)" else getString(column)

    companion object {
        const val MOST_ROWS = 500

        /** In characters, for a whole answer and for one value in it. Four are about a token, and each is paid for. */
        const val MOST_TEXT = 40_000
        const val MOST_CELL = 2_000
        private val MOST_TIME = Duration.ofSeconds(2)

        suspend fun of(record: Record): RecordCopy = withContext(Dispatchers.Default) {
            val database = SQLiteDatabase.create(null)
            try {
                tablesFor(record).forEach(database::execSQL)
                database.transaction { fill(record) }
                database.execSQL("PRAGMA query_only = 1")
                RecordCopy(database)
            } catch (e: Exception) {
                database.close()
                throw e
            }
        }

        /** The tables that a copy of [record] has, as the coach is told of them. */
        fun tablesFor(record: Record): List<String> = TABLES + listOfNotNull(GLUCOSE.takeIf { record.glucose != null })

        /** A change here is a change to the coach's instructions. */
        private val TABLES = listOf(
            """CREATE TABLE days ( -- One row for every day from the first to today, also when nothing is known of it.
  day TEXT PRIMARY KEY, -- 2026-12-21. A day runs from 02:00 to 02:00.
  weekday TEXT, -- Mon, Tue, ...
  overall TEXT, gut TEXT, sleep TEXT, energy TEXT, -- How it went: fine, meh or bad. NULL is unknown, never fine.
  overall_from TEXT, gut_from TEXT, sleep_from TEXT, energy_from TEXT, -- tapped by the user, or guess by the app's rules.
  entries INTEGER, -- How many things were logged. With 0 it is a gap: nothing is known of what was eaten or felt.
  unread INTEGER, -- How many of those were never read, or not yet, so that their foods and symptoms are missing.
  slept_minutes INTEGER, -- The night that ended this morning, naps included, without the time awake.
  usual_sleep_minutes INTEGER, -- The median of the 28 recorded nights before it.
  workouts INTEGER, workout_minutes INTEGER
)""",
            """CREATE TABLE entries ( -- What the user logged. The taps on how a day went are only in days.
  id INTEGER PRIMARY KEY,
  day TEXT, at TEXT, -- When it happened, local: 2026-12-21 13:05.
  kind TEXT, -- words, or bowel for a bowel movement.
  title TEXT, -- What it goes by.
  words TEXT, -- As the user wrote them.
  added_later TEXT, -- What the user added or corrected in words afterwards. It holds against the first words.
  photos INTEGER,
  status TEXT, -- read, waiting, failed, or never read. After a correction it waits again, with its earlier reading.
  -- Never read means from the user's old app and too old, so what was in it is not known.
  bristol INTEGER, urgent INTEGER -- For a bowel movement. Bristol forms 3 to 5 are ordinary.
)""",
            """CREATE TABLE meals (
  entry_id INTEGER, day TEXT, at TEXT, name TEXT,
  eaten_out INTEGER, portion TEXT, -- small, medium, large, or NULL when not known.
  left_out TEXT -- What the user said was not in it.
)""",
            """CREATE TABLE ingredients ( -- What the meals were made of.
  -- A meal that was not read has none here, which doesn't mean that a food was not in it: see entries.status.
  entry_id INTEGER, day TEXT, at TEXT,
  food TEXT, -- The plain food, in lower case. Count by this one.
  name TEXT, -- As the meal words it.
  maybe INTEGER -- 1 when the app only guesses that it was in there.
)""",
            "CREATE TABLE food_tags (food TEXT, tag TEXT) -- Such as lactose. A food can have several.",
            """CREATE TABLE symptoms ( -- Symptoms and feelings, good ones too.
  entry_id INTEGER, day TEXT, at TEXT, name TEXT,
  axis TEXT, -- overall, gut, sleep or energy.
  severity TEXT, -- good, mild, moderate or severe.
  started_at TEXT -- If the words told.
)""",
            """CREATE TABLE sleep ( -- Every night and nap the watch recorded. The day is the one it ended on.
  day TEXT, start TEXT, end TEXT, asleep_minutes INTEGER,
  awake_minutes INTEGER, light_minutes INTEGER, deep_minutes INTEGER, rem_minutes INTEGER
)""",
            "CREATE TABLE workouts (day TEXT, start TEXT, minutes INTEGER, name TEXT)"
        )

        /** Only there when the coach may see it. */
        private const val GLUCOSE =
            "CREATE TABLE glucose (day TEXT PRIMARY KEY, lowest REAL, highest REAL, mean REAL) " +
                "-- mmol/L, on days a sensor was worn."

        private fun SQLiteDatabase.fill(record: Record) {
            days(record)
            entries(record)
            insert("INSERT INTO sleep VALUES (?, ?, ?, ?, ?, ?, ?, ?)") { add ->
                record.sessions.forEach {
                    val stages = it.data as? HealthData.Sleep ?: return@forEach
                    add(
                        listOf(
                            it.day,
                            it.start.local(),
                            it.end.local(),
                            it.asleep.toMinutes(),
                            stages.awakeMinutes,
                            stages.lightMinutes,
                            stages.deepMinutes,
                            stages.remMinutes
                        )
                    )
                }
            }
            insert("INSERT INTO workouts VALUES (?, ?, ?, ?)") { add ->
                record.sessions.forEach {
                    val workout = it.data as? HealthData.Workout ?: return@forEach
                    add(listOf(it.day, it.start.local(), it.duration.toMinutes(), workout.name))
                }
            }
            val glucose = record.glucose ?: return
            insert("INSERT INTO glucose VALUES (?, ?, ?, ?)") { add ->
                glucose.forEach { (day, it) -> add(listOf(day, it.lowest, it.highest, it.mean)) }
            }
        }

        private fun SQLiteDatabase.days(record: Record) {
            val entries = record.entries.filter { it.kind !is EntryKind.DayTap }.groupBy { it.day }
            val workouts = record.sessions.filter { it.data is HealthData.Workout }.groupBy { it.day }
            insert("INSERT INTO days VALUES (${List(16) { "?" }.joinToString()})") { add ->
                record.days.forEach { day ->
                    val levels = record.levels[day].orEmpty()
                    val trained = workouts[day].orEmpty()
                    add(
                        listOf(day, day.date.format(WEEKDAY)) +
                            Axis.entries.map { levels[it]?.level?.stored } +
                            Axis.entries.map { axis -> levels[axis]?.let { if (it.isTapped) "tapped" else "guess" } } +
                            listOf(
                                entries[day].orEmpty().size,
                                entries[day].orEmpty().count(record::isMissing),
                                record.nights[day]?.toMinutes(),
                                record.usualNights[day]?.toMinutes(),
                                trained.size,
                                trained.sumOf { it.duration.toMinutes() }
                            )
                    )
                }
            }
        }

        private fun SQLiteDatabase.entries(record: Record) {
            val tagsOf = mutableMapOf<String, List<String>>()
            val meals = mutableListOf<List<Any?>>()
            val ingredients = mutableListOf<List<Any?>>()
            val symptoms = mutableListOf<List<Any?>>()
            insert("INSERT INTO entries VALUES (${List(11) { "?" }.joinToString()})") { add ->
                for (entry in record.entries) {
                    if (entry.kind is EntryKind.DayTap) continue
                    val where = listOf(entry.id.value, entry.day, entry.occurredAt.local())
                    val free = entry.kind as? EntryKind.Free
                    val bowel = entry.kind as? EntryKind.BowelMovement
                    add(
                        where + listOf(
                            if (free != null) "words" else "bowel",
                            entry.reading?.meal?.name ?: entry.reading?.title,
                            free?.text,
                            entry.corrections.map { it.change }.filterIsInstance<Change.Words>()
                                .joinToString("\n") { it.text }.ifEmpty { null },
                            free?.photos?.size ?: 0,
                            record.statusOf(entry),
                            bowel?.form?.value,
                            bowel?.urgent
                        )
                    )
                    val reading = entry.reading ?: continue
                    reading.meal?.let { meal ->
                        val leftOut = meal.leftOut.joinToString().ifEmpty { null }
                        meals += where + listOf(meal.name, meal.eatenOut, meal.portion?.stored, leftOut)
                        meal.ingredients.filterNot { it.removed }.forEach {
                            ingredients += where + listOf(it.food.value, it.name, it.maybe)
                            tagsOf[it.food.value] = it.tags.orEmpty()
                        }
                    }
                    reading.symptoms.forEach {
                        symptoms += where + listOf(it.name, it.axis.stored, it.severity.stored, it.startedAt?.local())
                    }
                }
            }
            insert("INSERT INTO meals VALUES (?, ?, ?, ?, ?, ?, ?)", meals::forEach)
            insert("INSERT INTO ingredients VALUES (?, ?, ?, ?, ?, ?)", ingredients::forEach)
            insert("INSERT INTO symptoms VALUES (?, ?, ?, ?, ?, ?, ?)", symptoms::forEach)
            insert("INSERT INTO food_tags VALUES (?, ?)") { add ->
                tagsOf.forEach { (food, tags) -> tags.forEach { add(listOf(food, it)) } }
            }
        }

        private fun SQLiteDatabase.insert(sql: String, rows: ((List<Any?>) -> Unit) -> Unit) =
            compileStatement(sql).use { statement ->
                rows { row ->
                    statement.clearBindings()
                    row.forEachIndexed { index, value ->
                        val at = index + 1
                        when (value) {
                            null -> Unit
                            is Boolean -> statement.bindLong(at, if (value) 1 else 0)
                            is Int -> statement.bindLong(at, value.toLong())
                            is Long -> statement.bindLong(at, value)
                            is Float -> statement.bindDouble(at, Math.round(value * 10) / 10.0)
                            else -> statement.bindString(at, value.toString())
                        }
                    }
                    statement.executeInsert()
                }
            }

        private val WEEKDAY = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
        private val LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)

        private fun OffsetDateTime.local() = format(LOCAL)
    }
}

private const val READ = "read"

/** Where the reading of an entry stands, in the words that the coach is told. */
fun Record.statusOf(entry: Entry): String = when {
    entry.id in neverRead -> "never read"
    entry.status == ReadingStatus.Pending -> "waiting"
    entry.status == ReadingStatus.Failed -> "failed"
    else -> READ
}

/** Nothing is known of what was in it. One that was corrected still has its earlier reading, though it waits again. */
private fun Record.isMissing(entry: Entry): Boolean {
    val isKnown = entry.reading?.let { it.symptoms.isNotEmpty() || !it.meal?.ingredients.isNullOrEmpty() } == true
    return entry.id in neverRead || (statusOf(entry) != READ && !isKnown)
}
