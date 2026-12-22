package app.ripple.imports

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import app.ripple.core.EntryKind
import app.ripple.core.GlucoseReading
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.data.Entries
import app.ripple.data.Glucose
import app.ripple.data.HealthEvents
import app.ripple.data.Photos
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What an export of old Ripple holds. */
data class OldRecord(
    val entries: Int,
    /** Of those, the ones young enough for the AI to read again. */
    val toRead: Int,
    val sessions: Int,
    val readings: Int
)

/**
 * Brings over the record of old Ripple, the app before this one, from the zip its last version exports: `old-ripple.db`
 * and the photos under `meals/`.
 *
 * What the user said and photographed becomes entries. Those of the last two months are read again; an older one keeps
 * only the name old Ripple gave the meal. It can be done again: what is already here is left alone, so nothing doubles.
 */
class OldRipple(
    context: Context,
    private val entries: Entries,
    private val photos: Photos,
    private val health: HealthEvents,
    private val glucose: Glucose,
    private val clock: Clock
) {
    private val folder = File(context.cacheDir, "old-ripple")
    private val file = File(folder, DATABASE)

    /** Unpacks what [open] opens and counts what is in it. Null when it is no export of old Ripple, or not a whole one. */
    suspend fun look(open: () -> InputStream?): OldRecord? = withContext(Dispatchers.IO) {
        try {
            forget()
            (open() ?: throw IOException("Could not open the file")).use(::unpack)
            read { old ->
                // An export that failed halfway can still be a proper zip, with an empty or broken database in it.
                if (old.version != VERSION || !old.isDatabaseIntegrityOk) throw IOException("Not a whole record")
                val logged = old.logged().toList()
                OldRecord(
                    entries = logged.size,
                    toRead = logged.count(::isRecent),
                    sessions = old.sessions().count(),
                    readings = old.count("SELECT COUNT(*) FROM readings")
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The file may come from another app and hold anything at all.
            Log.w("OldRipple", "Could not use a file to import from", e)
            forget()
            null
        }
    }

    /** Brings over what [look] unpacked. False when that broke off, and then it can simply be done again. */
    suspend fun bringOver(): Boolean = withContext(Dispatchers.IO) {
        try {
            read { old ->
                old.logged().forEach { bringOver(it) }
                old.sessions().chunked(BATCH).forEach { health.addMissing(it) }
                old.samples().chunked(BATCH).forEach { health.addMissing(it) }
                old.glucose().chunked(BATCH).forEach { glucose.keep(it) }
            }
            forget()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("OldRipple", "Could not bring everything over", e)
            false
        }
    }

    fun forget() {
        folder.deleteRecursively()
    }

    private suspend fun bringOver(old: Logged) {
        if (entries.hasOld(old.loggedAt)) return
        val kept = old.photos.map { File(folder, it) }.filter { it.exists() }.mapNotNull { photos.add(it::inputStream) }
        // Without words or a photo, what old Ripple made of it is all there is.
        val words = old.words.ifEmpty { if (kept.isEmpty()) old.meal.orEmpty() else "" }
        if (words.isEmpty() && kept.isEmpty()) return
        entries.saveOld(EntryKind.Free(words, kept), old.at, old.loggedAt, old.meal, toRead = isRecent(old))
    }

    private fun isRecent(old: Logged) = old.at >= OffsetDateTime.now(clock).minusMonths(2)

    private fun unpack(from: InputStream) {
        File(folder, "meals").mkdirs()
        ZipInputStream(from.buffered()).use { zip ->
            generateSequence { zip.nextEntry }.forEach {
                // Nothing may be written outside the folder, whatever the zip says.
                if (!ExportedName.matches(it.name)) throw IOException("Not from old Ripple: ${it.name}")
                File(folder, it.name).outputStream().use(zip::copyTo)
            }
        }
        // It comes last in the zip, so without it the zip was cut short.
        if (!file.exists()) throw IOException("No database in it")
    }

    /** Not read-only, as old Ripple leaves it in write-ahead-log mode, which writes files of its own beside it. */
    private inline fun <T> read(use: (SQLiteDatabase) -> T): T =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use(use)

    /** Something the user logged. */
    private class Logged(
        /** Made from its second and its number, so that every one has its own, and the same one each time. */
        val loggedAt: Instant,
        val at: OffsetDateTime,
        val words: String,
        val photos: List<String>,
        /** What the meal was called, or null when it was none. */
        val meal: String?
    )

    /** Meals, notes, activities typed in by hand, and what was noted on a recorded one. Oldest first. */
    private fun SQLiteDatabase.logged(): Sequence<Logged> = rows(
        "SELECT id, timestamp, type, text, durationMinutes, source, photoPath, details FROM events ORDER BY timestamp"
    ) {
        val id = getLong(0)
        val at = getLong(1)
        val type = getString(2)
        val text = getString(3).trim()
        val isRecorded = getInt(5) == FROM_HEALTH_CONNECT || getInt(5) == FROM_STEPS
        val details = getString(7)?.let(::detailsIn) ?: OldDetails()
        val shots = details.photos.ifEmpty { listOfNotNull(getString(6)).map { OldPhoto(it) } }
        // The text is the name, which the user may have changed since.
        val meal = if (type == "MEAL") text.ifBlank { details.summary }.ifBlank { null } else null
        val words = when {
            isRecorded -> details.note.orEmpty()

            // From a photo or a voice note, so the text is old Ripple's and not the user's.
            type == "MEAL" && getInt(5) == FROM_AI -> {
                val said = (listOf(details.transcript) + details.added).filterNotNull()
                (said + shots.mapNotNull { it.note }.filter { note -> said.none { note in it } }).inLines()
            }

            isNull(4) -> text

            else -> listOf(text, "${getInt(4)} min").filter { it.isNotEmpty() }.joinToString()
        }
        Logged(
            Instant.ofEpochMilli(at / 1000 * 1000 + id % 1000),
            time(at),
            words.trim(),
            shots.map {
                it.path
            },
            meal
        )
    }.filter { it.words.isNotEmpty() || it.photos.isNotEmpty() || it.meal != null }

    /** Nights and workouts, which came from Health Connect too and keep their ids, so this app's own import knows them. */
    private fun SQLiteDatabase.sessions(): Sequence<HealthEvent> = rows(
        """SELECT externalId, timestamp, type, text, durationMinutes, details FROM events
            WHERE source = $FROM_HEALTH_CONNECT AND externalId IS NOT NULL AND durationMinutes IS NOT NULL
            AND type IN ('SLEEP', 'ACTIVITY') ORDER BY timestamp"""
    ) {
        val details = getString(5)?.let(::detailsIn) ?: OldDetails()
        val start = getLong(1)
        HealthEvent(
            externalId = getString(0),
            app = details.origin,
            start = time(start),
            end = time(start + getLong(4) * 60_000),
            data = if (getString(2) == "SLEEP") {
                HealthData.Sleep(details.awakeMin, details.lightMin, details.deepMin, details.remMin)
            } else {
                HealthData.Workout(getString(3).ifBlank { "Workout" })
            }
        )
    }

    /** Steps, heart rate and resting heart rate. A record of heart rate was kept as a row for each beat. */
    private fun SQLiteDatabase.samples(): Sequence<HealthEvent> = sequence {
        val rows = rows(
            """SELECT recordId, origin, kind, startMs, endMs, value FROM health_samples
                WHERE kind IN ($STEPS, $HEART_RATE, $RESTING_HEART_RATE) ORDER BY recordId, startMs"""
        ) { Sample(getString(0), getString(1), getInt(2), getLong(3), getLong(4), getDouble(5)) }
        var record = mutableListOf<Sample>()
        for (row in rows) {
            if (record.isNotEmpty() && record.first().record != row.record) {
                yield(eventOf(record))
                record = mutableListOf()
            }
            record += row
        }
        if (record.isNotEmpty()) yield(eventOf(record))
    }

    private class Sample(
        val record: String,
        val app: String,
        val kind: Int,
        val start: Long,
        val end: Long,
        val value: Double
    )

    private fun eventOf(record: List<Sample>): HealthEvent {
        val first = record.first()
        val data = when (first.kind) {
            STEPS -> HealthData.Steps(record.sumOf { it.value }.toLong())

            HEART_RATE -> HealthData.HeartRate(
                record.map { HealthData.HeartRate.Beat(((it.start - first.start) / 1000).toInt(), it.value.toInt()) }
            )

            else -> HealthData.RestingHeartRate(first.value.toInt())
        }
        return HealthEvent(first.record, first.app, time(first.start), time(record.maxOf { it.end }), data)
    }

    private fun SQLiteDatabase.glucose(): Sequence<GlucoseReading> =
        rows("SELECT timestamp, mgdl, serial FROM readings ORDER BY timestamp") {
            // Trimmed as in [readingIn], so that a reading that comes both ways is one.
            GlucoseReading(time(getLong(0)), getInt(1), sensor = getString(2).trim())
        }

    /** Old Ripple kept no offsets, so it is the one this phone's zone had then. */
    private fun time(millis: Long) = Instant.ofEpochMilli(millis).atZone(clock.zone).toOffsetDateTime()

    private fun <T : Any> SQLiteDatabase.rows(query: String, read: Cursor.() -> T): Sequence<T> = sequence {
        rawQuery(query, null).use { while (it.moveToNext()) yield(it.read()) }
    }

    private fun SQLiteDatabase.count(query: String) = rows(query) { getInt(0) }.first()

    private companion object {
        const val DATABASE = "old-ripple.db"

        /** Of the database in old Ripple's last release, the only one that exports. */
        const val VERSION = 3
        val ExportedName = Regex("""old-ripple\.db|meals/\w[\w.-]*""")
        const val BATCH = 1000

        // The numbers old Ripple wrote down for where an event came from, and for what a sample measures.
        const val FROM_HEALTH_CONNECT = 1
        const val FROM_AI = 2
        const val FROM_STEPS = 3
        const val STEPS = 0
        const val HEART_RATE = 1
        const val RESTING_HEART_RATE = 3
    }
}

/** The fields worth keeping from the JSON that old Ripple kept with meals, nights and workouts. */
@Serializable
private data class OldDetails(
    val summary: String = "",
    val transcript: String? = null,
    val added: List<String> = emptyList(),
    val photos: List<OldPhoto> = emptyList(),
    val note: String? = null,
    val origin: String = "",
    val awakeMin: Int? = null,
    val lightMin: Int? = null,
    val deepMin: Int? = null,
    val remMin: Int? = null
)

@Serializable
private data class OldPhoto(val path: String, val note: String? = null)

private val OldJson = Json { ignoreUnknownKeys = true }

private fun detailsIn(json: String): OldDetails? = try {
    OldJson.decodeFromString<OldDetails>(json)
} catch (e: IllegalArgumentException) {
    // The event is still worth having without them.
    Log.w("OldRipple", "Could not read the details of an event", e)
    null
}

private fun List<String>.inLines() = map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
