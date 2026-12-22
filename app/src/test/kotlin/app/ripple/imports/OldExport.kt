package app.ripple.imports

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import app.ripple.ui.testPhoto
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.OffsetDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private fun at(time: String) = OffsetDateTime.parse(time).toInstant().toEpochMilli()

/** The tables of old Ripple's last version, with a few made-up days in them. */
private val OLD_RECORD = listOf(
    """CREATE TABLE readings (timestamp INTEGER NOT NULL, mgdl INTEGER NOT NULL, rate REAL, serial TEXT NOT NULL,
        source INTEGER NOT NULL, PRIMARY KEY(timestamp))""",
    """CREATE TABLE events (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, timestamp INTEGER NOT NULL,
        type TEXT NOT NULL, text TEXT NOT NULL, durationMinutes INTEGER, source INTEGER NOT NULL DEFAULT 0,
        externalId TEXT, status INTEGER NOT NULL DEFAULT 0, photoPath TEXT, details TEXT)""",
    """CREATE TABLE health_samples (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, kind INTEGER NOT NULL,
        startMs INTEGER NOT NULL, endMs INTEGER NOT NULL, value REAL NOT NULL, recordId TEXT NOT NULL,
        origin TEXT NOT NULL)""",
    // From a photo and a voice note, with a detail added later, and named by the user.
    """INSERT INTO events VALUES (1, ${at("2026-12-10T13:00+01:00")}, 'MEAL', 'Rice bowl', NULL, 2, NULL, 0,
        'meals/1.jpg', '{"summary":"Chicken rice bowl","nameByHand":true,"transcript":"rice bowl for lunch","added":["no onion"],
        "items":[{"name":"Rice","carbsG":50}],"photos":[{"path":"meals/1.jpg","note":"half of it"}]}')""",
    // Only a photo, long ago.
    """INSERT INTO events VALUES (2, ${at("2026-08-10T19:00+02:00")}, 'MEAL', 'Pasta', NULL, 2, NULL, 0,
        'meals/2.jpg', '{"summary":"Pasta"}')""",
    // The same minute, typed in, and its photo is gone.
    """INSERT INTO events VALUES (3, ${at("2026-08-10T19:00+02:00")}, 'MEAL', 'Yoghurt', NULL, 0, NULL, 0,
        'meals/gone.jpg', NULL)""",
    "INSERT INTO events VALUES (4, ${at(
        "2026-12-11T10:00+01:00"
    )}, 'NOTE', 'Slept badly', NULL, 0, NULL, 0, NULL, NULL)",
    "INSERT INTO events VALUES (5, ${at(
        "2026-12-11T18:00+01:00"
    )}, 'ACTIVITY', 'Climbing', 90, 0, NULL, 0, NULL, NULL)",
    """INSERT INTO events VALUES (6, ${at("2026-12-10T23:00+01:00")}, 'SLEEP', 'Sleep', 480, 1, 'night', 0, NULL,
        '{"origin":"com.garmin.android.apps.connectmobile","awakeMin":20,"lightMin":300,"deepMin":80,"remMin":80}')""",
    """INSERT INTO events VALUES (7, ${at("2026-12-11T07:00+01:00")}, 'ACTIVITY', 'Running', 40, 1, 'run', 0, NULL,
        '{"exerciseType":56,"origin":"com.garmin.android.apps.connectmobile","note":"new shoes"}')""",
    // Found in the steps, so not something anyone recorded.
    """INSERT INTO events VALUES (8, ${at("2026-12-11T12:00+01:00")}, 'ACTIVITY', 'Walk', 20, 3, 'walk', 0, NULL,
        '{"steps":2000,"origin":"phone","cadence":100}')""",
    "INSERT INTO health_samples VALUES (1, 1, 1000, 1000, 60, 'beats', 'watch')",
    "INSERT INTO health_samples VALUES (2, 0, 1000, 61000, 90, 'steps', 'watch')",
    "INSERT INTO health_samples VALUES (3, 1, 61000, 61000, 65, 'beats', 'watch')",
    "INSERT INTO health_samples VALUES (4, 3, 1000, 1000, 52, 'resting', 'watch')",
    "INSERT INTO health_samples VALUES (5, 2, 1000, 61000, 3, 'calories', 'watch')",
    "INSERT INTO readings VALUES (${at("2026-12-10T14:00+01:00")}, 120, NULL, 'MADE-UP-1 ', 0)"
)

/** What an event of old Ripple says about where it came from. */
const val BY_HAND = 0
const val FROM_HEALTH = 1
const val BY_AI = 2
const val FROM_WALKING = 3

/** The SQL that adds an event to old Ripple's record. */
fun oldEvent(
    id: Int,
    time: String,
    type: String,
    text: String,
    source: Int = BY_HAND,
    details: String? = null,
    photo: String? = null,
    minutes: Int? = null,
    externalId: String? = null
): String {
    fun quoted(value: String?) = value?.let { "'$it'" } ?: "NULL"
    return "INSERT INTO events VALUES ($id, ${at(
        time
    )}, '$type', '$text', $minutes, $source, ${quoted(externalId)}, 0, " +
        "${quoted(photo)}, ${quoted(details)})"
}

private val PHOTOS = listOf("meals/1.jpg", "meals/2.jpg").associateWith { testPhoto().readBytes() }

/** What old Ripple exports, after the SQL in [changes]. Its database is in write-ahead-log mode, as Room leaves it. */
fun oldExport(context: Context, vararg changes: String, photos: Map<String, ByteArray> = PHOTOS): ByteArray {
    val file = File(context.cacheDir, "old.db").also { it.delete() }
    SQLiteDatabase.openOrCreateDatabase(file, null).use {
        it.enableWriteAheadLogging()
        (OLD_RECORD + changes).forEach(it::execSQL)
        it.version = 3
    }
    return oldExport(file.readBytes(), photos)
}

/** An export with [database] in it, whatever that is. */
fun oldExport(database: ByteArray, photos: Map<String, ByteArray> = PHOTOS): ByteArray =
    ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in photos + ("old-ripple.db" to database)) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
            }
        }
    }.toByteArray()
