package app.ripple.data

import android.database.sqlite.SQLiteDatabase
import java.io.File
import org.json.JSONObject

/** A day as version 1 of the app kept it. Later ones, until now, would keep it in the same columns. Made up. */
private val DAY_IN_VERSION_1 = listOf(
    """INSERT INTO entry (id, kind, created_at, occurred_at, utc_offset, time_tapped, status, text)
        VALUES (1, 'free', 1797861600000, 1797861600000, 3600, 0, 'ready', 'lentil soup last night')""",
    "INSERT INTO entry_photo (entry_id, path) VALUES (1, 'soup.jpg')",
    """INSERT INTO reading (entry_id, at, json, model, prompt_version, current, title, occurred_at, utc_offset)
        VALUES (1, 1797861660000, '{}', 'model', 1, 1, 'Lentil soup', 1797793200000, 3600)""",
    "INSERT INTO meal VALUES (1, 'Lentil soup', 0, 'large', '[\"Garlic\"]')",
    "INSERT INTO food VALUES (1, 'red lentil', '[\"Pulses (GOS)\"]')",
    "INSERT INTO ingredient (entry_id, food_id, name, maybe, removed) VALUES (1, 1, 'Red lentils', 0, 0)",
    "INSERT INTO symptom (entry_id, name, axis, severity) VALUES (1, 'Bloating', 'gut', 'mild')",
    "INSERT INTO entry_edit (entry_id, at, type, payload) VALUES (1, 1797861720000, 'portion', '{\"portion\":\"large\"}')",
    """INSERT INTO entry (id, kind, created_at, occurred_at, utc_offset, time_tapped, status, bristol_form, urgent)
        VALUES (2, 'bowel', 1797861600000, 1797861600000, 3600, 0, 'ready', 4, 1)""",
    """INSERT INTO entry (id, kind, created_at, occurred_at, utc_offset, time_tapped, status, tap_axis, tap_level)
        VALUES (3, 'day_tap', 1797861600000, 1797861600000, 3600, 0, 'ready', 'gut', 'meh')""",
    """INSERT INTO entry (id, kind, created_at, occurred_at, utc_offset, time_tapped, status, deleted_at, text)
        VALUES (4, 'free', 1797861600000, 1797861600000, 3600, 0, 'pending', 1797861600001, 'a mistake')""",
    "INSERT INTO ai_call VALUES (1, 1797861660000, 'reading', 'model', 1, 2, 3, 4, 5)"
)

/** What an import from old Ripple left in version 4, whose old names and numbers are in `reading`. Made up. */
private val IMPORTED_IN_VERSION_4 = listOf(
    // A meal that waits to be read, renamed by the user.
    importedEntry(1, "pending", "rice for lunch"),
    importedReading(1, """{"oldId":"1"}""", current = true, "Rice bowl"),
    "INSERT INTO meal VALUES (1, 'Rice bowl', 0, NULL, '[]')",
    "INSERT INTO entry_edit (entry_id, at, type, payload) VALUES (1, 1797861600000, 'rename', '{\"name\":\"Rice bowl\"}')",
    // A meal the AI has read since.
    importedEntry(2, "ready", "pasta"),
    importedReading(2, """{"oldId":"2"}""", current = false, "Pasta"),
    """INSERT INTO reading (entry_id, at, json, model, prompt_version, current, title)
        VALUES (2, 1797861660000, '{}', 'model', 1, 1, 'Pasta with pesto')""",
    "INSERT INTO meal VALUES (2, 'Pasta with pesto', 0, NULL, '[]')",
    // A note, which had no name there, and in which the AI has found a meal since.
    importedEntry(3, "ready", "slept badly after late toast"),
    importedReading(3, """{"oldId":"it''s \"x\""}""", current = false, ""),
    """INSERT INTO reading (entry_id, at, json, model, prompt_version, current, title)
        VALUES (3, 1797861660000, '{}', 'model', 1, 1, 'Late toast')""",
    "INSERT INTO meal VALUES (3, 'Toast', 0, NULL, '[]')",
    // No food, and deleted here since.
    importedEntry(4, "ready", "", deletedAt = 1797861600001),
    importedReading(4, """{"oldId":"4"}""", current = true, "A cat"),
    // Logged here.
    importedEntry(5, "ready", "toast"),
    """INSERT INTO reading (entry_id, at, json, model, prompt_version, current, title)
        VALUES (5, 1797861660000, '{}', 'model', 1, 1, 'Toast')"""
)

private fun importedEntry(id: Int, status: String, text: String, deletedAt: Long? = null) =
    """INSERT INTO entry (id, kind, created_at, occurred_at, utc_offset, time_tapped, status, deleted_at, text)
        VALUES ($id, 'free', 1797861600000, 1797861600000, 3600, 1, '$status', $deletedAt, '$text')"""

private fun importedReading(entryId: Int, json: String, current: Boolean, title: String) =
    """INSERT INTO reading (entry_id, at, json, model, prompt_version, current, title)
        VALUES ($entryId, 1797861600000, '$json', 'old-ripple', 0, ${if (current) 1 else 0}, '$title')"""

fun writeVersion1(file: File) = writeADay(file, version = 1)

fun writeADay(file: File, version: Int) = write(file, version, DAY_IN_VERSION_1)

fun writeVersion4(file: File) = write(file, 4, IMPORTED_IN_VERSION_4)

/** Writes the database that this version would have left in [file], from its schema file. */
private fun write(file: File, version: Int, rows: List<String>) {
    val schema = JSONObject(
        File("schemas/app.ripple.data.RippleDatabase/$version.json").readText()
    ).getJSONObject("database")

    // A table without indices has no list of them.
    fun list(from: JSONObject, name: String) =
        from.optJSONArray(name)?.let { all -> List(all.length()) { all.get(it) } }.orEmpty()
    file.parentFile!!.mkdirs()
    SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
        for (table in list(schema, "entities").map { it as JSONObject }) {
            val creates = listOf(table) + list(table, "indices").map { it as JSONObject }
            creates.forEach {
                database.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName")))
            }
        }
        for (view in list(schema, "views").map { it as JSONObject }) {
            database.execSQL(view.getString("createSql").replace("\${VIEW_NAME}", view.getString("viewName")))
        }
        list(schema, "setupQueries").forEach { database.execSQL(it as String) }
        rows.forEach(database::execSQL)
        database.version = version
    }
}
