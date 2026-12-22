package app.ripple.data

import androidx.room3.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Until version 4, what old Ripple called an entry and its number there were in a row of `reading` that was no reply.
 * They belong to the entry. Without a name it was no meal there. With one, its `meal` row tells. Once the AI has read
 * the entry that row is the AI's, which is as near as it gets.
 */
internal class OldRippleToEntry : AutoMigrationSpec {
    override suspend fun onPostMigrate(connection: SQLiteConnection) {
        // Read here and not in SQL, as Android's SQLite has functions for JSON only since Android 14.
        val numbers = connection.prepare("SELECT entry_id, json FROM reading WHERE model = 'old-ripple'").use { rows ->
            buildMap {
                while (rows.step()) {
                    val json = Json.parseToJsonElement(rows.getText(1)).jsonObject
                    put(rows.getLong(0), json.getValue("oldId").jsonPrimitive.content)
                }
            }
        }
        connection.prepare(
            """UPDATE entry SET old_id = ?,
                old_name = (SELECT NULLIF(title, '') FROM reading WHERE entry_id = entry.id AND model = 'old-ripple'),
                old_is_meal = EXISTS (SELECT 1 FROM meal WHERE entry_id = entry.id) AND EXISTS
                    (SELECT 1 FROM reading WHERE entry_id = entry.id AND model = 'old-ripple' AND title <> '')
                WHERE id = ?"""
        ).use { update ->
            for ((entryId, oldId) in numbers) {
                update.bindText(1, oldId)
                update.bindLong(2, entryId)
                update.step()
                update.reset()
            }
        }
        connection.prepare("DELETE FROM reading WHERE model = 'old-ripple'").use { it.step() }
    }
}
