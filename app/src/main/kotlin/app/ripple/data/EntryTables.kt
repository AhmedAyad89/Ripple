package app.ripple.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.DatabaseView
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Relation
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

// The raw record. What was logged is never updated: once a row is in, only status and deleted_at may change.
// Times are milliseconds since 1970, offsets are seconds east of UTC.

@Entity(tableName = "entry", indices = [Index("occurred_at"), Index("status")])
internal data class EntryRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** free, bowel or day_tap. Says which of the columns from [text] on are filled. */
    val kind: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    /** As first saved. For the time in effect, read [EntryNow]. */
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "utc_offset") val utcOffset: Int,
    /** The user set the time while composing, so nothing the AI reads may change it. */
    @ColumnInfo(name = "time_tapped") val timeTapped: Boolean,
    /** pending, ready or failed. */
    val status: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val text: String? = null,
    @ColumnInfo(name = "bristol_form") val bristolForm: Int? = null,
    val urgent: Boolean? = null,
    @ColumnInfo(name = "tap_axis") val tapAxis: String? = null,
    @ColumnInfo(name = "tap_level") val tapLevel: String? = null,
    /** Its number in old Ripple, for an entry from there. A second import knows it by this. */
    @ColumnInfo(name = "old_id") val oldId: String? = null,
    /** What old Ripple called it, if anything. Its title until the AI reads it. */
    @ColumnInfo(name = "old_name") val oldName: String? = null,
    /** Whether it was a meal there. */
    @ColumnInfo(name = "old_is_meal") val oldIsMeal: Boolean? = null
)

@Entity(
    tableName = "entry_photo",
    foreignKeys = [ForeignKey(entity = EntryRow::class, parentColumns = ["id"], childColumns = ["entry_id"])],
    indices = [Index("entry_id")]
)
internal data class EntryPhotoRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "entry_id") val entryId: Long,
    /** Relative to the app's photo folder, so the database can move to another phone. */
    val path: String
)

/** One correction. Applied in order of id on top of the entry. `Changes.kt` has the types and their payloads. */
@Entity(
    tableName = "entry_edit",
    foreignKeys = [ForeignKey(entity = EntryRow::class, parentColumns = ["id"], childColumns = ["entry_id"])],
    indices = [Index("entry_id")]
)
internal data class EntryEditRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "entry_id") val entryId: Long,
    val at: Long,
    val type: String,
    /** JSON. */
    val payload: String,
    /** With [utcOffset], filled only for a corrected time. Columns rather than payload, so that SQL can use them. */
    @ColumnInfo(name = "occurred_at") val occurredAt: Long? = null,
    @ColumnInfo(name = "utc_offset") val utcOffset: Int? = null
)

/**
 * Every entry that is not deleted, with its time in effect: the last time tapped as a correction, else the entry's own
 * if it was tapped while composing, else the time the AI read from the words, else the entry's own.
 * Whatever needs an entry's time or its day reads it here.
 */
@DatabaseView(
    viewName = "entry_now",
    value = """
        SELECT *, date(occurred_at / 1000 + utc_offset - 7200, 'unixepoch') AS day FROM (
        SELECT e.id, e.kind, e.created_at, e.status, e.text, e.bristol_form, e.urgent, e.tap_axis, e.tap_level,
            CASE WHEN t.id IS NOT NULL THEN t.occurred_at
                WHEN e.time_tapped = 0 AND r.occurred_at IS NOT NULL THEN r.occurred_at
                ELSE e.occurred_at END AS occurred_at,
            CASE WHEN t.id IS NOT NULL THEN t.utc_offset
                WHEN e.time_tapped = 0 AND r.occurred_at IS NOT NULL THEN r.utc_offset
                ELSE e.utc_offset END AS utc_offset,
            CASE WHEN t.id IS NOT NULL OR e.time_tapped = 1 THEN 'tapped'
                WHEN r.occurred_at IS NOT NULL THEN 'words'
                ELSE 'saved' END AS time_from,
            COALESCE(r.title, e.old_name) AS read_title
        FROM entry e
        LEFT JOIN entry_edit t ON t.id =
            (SELECT MAX(id) FROM entry_edit WHERE entry_id = e.id AND occurred_at IS NOT NULL)
        LEFT JOIN reading r ON r.entry_id = e.id AND r.current = 1
        WHERE e.deleted_at IS NULL)"""
)
internal data class EntryNow(
    val id: Long,
    val kind: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    val status: String,
    val text: String?,
    @ColumnInfo(name = "bristol_form") val bristolForm: Int?,
    val urgent: Boolean?,
    @ColumnInfo(name = "tap_axis") val tapAxis: String?,
    @ColumnInfo(name = "tap_level") val tapLevel: String?,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "utc_offset") val utcOffset: Int,
    /** tapped, words or saved. */
    @ColumnInfo(name = "time_from") val timeFrom: String,
    /** What the AI called it, or until then what old Ripple did. Null when neither has. */
    @ColumnInfo(name = "read_title") val readTitle: String?,
    /** The `RippleDay` it belongs to, such as 2026-12-21. `EntriesTest` checks that both count alike. */
    val day: String
)

/** An entry with everything that hangs off it. */
internal data class WholeEntry(
    @Embedded val entry: EntryNow,
    @Relation(parentColumns = ["id"], entityColumns = ["entry_id"]) val photos: List<EntryPhotoRow>,
    @Relation(parentColumns = ["id"], entityColumns = ["entry_id"]) val edits: List<EntryEditRow>,
    @Relation(parentColumns = ["id"], entityColumns = ["entry_id"]) val meal: MealRow?,
    @Relation(parentColumns = ["id"], entityColumns = ["entry_id"], entity = IngredientRow::class)
    val ingredients: List<IngredientWithFood>,
    @Relation(parentColumns = ["id"], entityColumns = ["entry_id"]) val symptoms: List<SymptomRow>
)

internal data class SummaryRow(val entries: Int, val latest: Long?)

@Dao
internal interface EntryDao {
    @Insert
    suspend fun insert(entry: EntryRow): Long

    @Insert
    suspend fun insert(photos: List<EntryPhotoRow>)

    @Insert
    suspend fun insert(edit: EntryEditRow)

    @Query("UPDATE entry SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: String)

    @Query("UPDATE entry SET deleted_at = :at WHERE id = :id AND deleted_at IS NULL")
    suspend fun delete(id: Long, at: Long)

    @Transaction
    @Query(
        "SELECT * FROM entry_now WHERE day BETWEEN :first AND :last ORDER BY occurred_at DESC, id DESC"
    )
    fun between(first: String, last: String): Flow<List<WholeEntry>>

    @Transaction
    @Query("SELECT * FROM entry_now WHERE id = :id")
    fun watch(id: Long): Flow<WholeEntry?>

    @Transaction
    @Query("SELECT * FROM entry_now WHERE id = :id")
    suspend fun get(id: Long): WholeEntry?

    @Transaction
    @Query("SELECT * FROM entry_now WHERE status = 'pending' ORDER BY id DESC")
    suspend fun pending(): List<WholeEntry>

    @Query("SELECT id FROM entry_now WHERE kind = 'day_tap' AND tap_axis = :axis AND day = :day")
    suspend fun dayTaps(axis: String, day: String): List<Long>

    @Query("SELECT bristol_form FROM entry_now WHERE kind = 'bowel' ORDER BY occurred_at DESC LIMIT :count")
    suspend fun lastBristolForms(count: Int): List<Int>

    /** Those of deleted entries too, since the record keeps them. */
    @Query("SELECT DISTINCT path FROM entry_photo")
    suspend fun photoNames(): List<String>

    /** In deleted entries too. */
    @Query("SELECT COUNT(*) FROM entry_photo WHERE path = :name")
    suspend fun countPhoto(name: String): Int

    /** In deleted entries too. */
    @Query("SELECT old_id FROM entry WHERE old_id IS NOT NULL")
    suspend fun oldIds(): List<String>

    @Query("SELECT COUNT(*) AS entries, MAX(created_at) AS latest FROM entry_now")
    suspend fun summary(): SummaryRow
}
