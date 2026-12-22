package app.ripple.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.withWriteTransaction
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.DayLevel
import app.ripple.core.EntryKind
import app.ripple.core.Evidence
import app.ripple.core.RippleDay
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** How the days went: what the record says about it, and the levels that were made of that. */
class Days(private val database: RippleDatabase) {
    private val dao = database.dayDao()

    /** From the whole record, in the order it was logged, again whenever it changes. */
    val evidence: Flow<List<Evidence>> =
        dao.evidence().distinctUntilChanged().map { rows -> rows.map { it.toEvidence() } }

    /** Puts [built] in the place of all levels there were. Writes only what is different. */
    suspend fun keep(built: Map<RippleDay, Map<Axis, DayLevel>>) = database.withWriteTransaction {
        val rows = built.flatMap { (day, levels) ->
            levels.map { (axis, it) -> DayLevelRow(day.stored, axis.stored, it.level.stored, it.isTapped) }
        }
        val before = dao.all()
        dao.delete(before - rows.toSet())
        dao.insert(rows - before.toSet())
    }

    /**
     * Only the days and axes that have a level. They can be behind the record: while the app is closed, just after it
     * opens, and for a minute after a build that failed. What was built since comes as the next value.
     */
    fun between(first: RippleDay, last: RippleDay): Flow<Map<RippleDay, Map<Axis, DayLevel>>> =
        dao.between(first.stored, last.stored).map { rows ->
            rows.groupBy { RippleDay(LocalDate.parse(it.day)) }.mapValues { (_, levels) ->
                levels.associate { fromStored<Axis>(it.axis) to DayLevel(fromStored(it.level), it.tapped) }
            }
        }
}

/** Can be built again from the record at any time. No row means that nothing is known. */
@Entity(tableName = "day_level", primaryKeys = ["day", "axis"])
internal data class DayLevelRow(
    /** A `RippleDay`. */
    val day: String,
    /** overall, gut, sleep or energy. */
    val axis: String,
    /** fine, meh or bad. */
    val level: String,
    /** By the user. Otherwise it is a guess. */
    val tapped: Boolean
)

/** A bowel movement, a day tap or a symptom. */
internal data class EvidenceRow(
    val id: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "utc_offset") val utcOffset: Int,
    @ColumnInfo(name = "bristol_form") val bristolForm: Int?,
    val urgent: Boolean?,
    val axis: String?,
    @ColumnInfo(name = "tap_level") val tapLevel: String?,
    val severity: String?
)

private fun EvidenceRow.toEvidence(): Evidence {
    val at = timeOf(occurredAt, utcOffset)
    return when {
        bristolForm != null ->
            Evidence.Moved(at, EntryKind.BowelMovement(BristolForm(bristolForm), checkNotNull(urgent)))

        tapLevel != null -> Evidence.Tapped(at, EntryKind.DayTap(fromStored(checkNotNull(axis)), fromStored(tapLevel)))

        else -> Evidence.Felt(at, fromStored(checkNotNull(axis)), fromStored(checkNotNull(severity)))
    }
}

@Dao
internal interface DayDao {
    @Query(
        """SELECT id, occurred_at, utc_offset, bristol_form, urgent, tap_axis AS axis, tap_level, NULL AS severity
        FROM entry_now WHERE kind IN ('bowel', 'day_tap')
        UNION ALL
        SELECT e.id, e.occurred_at, e.utc_offset, NULL, NULL, s.axis, NULL, s.severity
        FROM symptom s JOIN entry_now e ON e.id = s.entry_id
        ORDER BY id"""
    )
    fun evidence(): Flow<List<EvidenceRow>>

    @Query("SELECT * FROM day_level")
    suspend fun all(): List<DayLevelRow>

    @Query("SELECT * FROM day_level WHERE day BETWEEN :first AND :last")
    fun between(first: String, last: String): Flow<List<DayLevelRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(levels: List<DayLevelRow>)

    @Delete
    suspend fun delete(levels: List<DayLevelRow>)
}
