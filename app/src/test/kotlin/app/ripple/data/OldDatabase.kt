package app.ripple.data

import android.database.sqlite.SQLiteDatabase
import java.io.File
import org.json.JSONObject

/** A day as version 1 of the app kept it. Made up. */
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

/** Writes the database that version 1 would have left in [file], from its schema file. */
fun writeVersion1(file: File) {
    val schema = JSONObject(File("schemas/app.ripple.data.RippleDatabase/1.json").readText()).getJSONObject("database")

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
        DAY_IN_VERSION_1.forEach(database::execSQL)
        database.version = 1
    }
}
