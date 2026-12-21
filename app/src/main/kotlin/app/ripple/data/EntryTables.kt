package app.ripple.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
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

@Entity(tableName = "entry", indices = [Index("occurred_at")])
internal data class EntryRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** free, bowel or day_tap. Says which of the columns from [text] on are filled. */
    val kind: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "utc_offset") val utcOffset: Int,
    /** pending, ready or failed. */
    val status: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    val text: String? = null,
    @ColumnInfo(name = "bristol_form") val bristolForm: Int? = null,
    val urgent: Boolean? = null,
    @ColumnInfo(name = "tap_axis") val tapAxis: String? = null,
    @ColumnInfo(name = "tap_level") val tapLevel: String? = null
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

/** One correction. Applied in order of id on top of the entry. The first [type]s come with the check sheet. */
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
    val payload: String
)

internal data class EntryWithPhotos(
    @Embedded val entry: EntryRow,
    @Relation(parentColumns = ["id"], entityColumns = ["entry_id"]) val photos: List<EntryPhotoRow>
)

@Dao
internal interface EntryDao {
    @Insert
    suspend fun insert(entry: EntryRow): Long

    @Insert
    suspend fun insert(photos: List<EntryPhotoRow>)

    @Transaction
    suspend fun insert(entry: EntryRow, photoPaths: List<String>): Long {
        val id = insert(entry)
        insert(photoPaths.map { EntryPhotoRow(entryId = id, path = it) })
        return id
    }

    @Transaction
    @Query(
        "SELECT * FROM entry WHERE occurred_at >= :from AND occurred_at < :until AND deleted_at IS NULL " +
            "ORDER BY occurred_at DESC, id DESC"
    )
    fun between(from: Long, until: Long): Flow<List<EntryWithPhotos>>
}
