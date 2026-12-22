package app.ripple.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import app.ripple.core.RippleDay
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** One change the user tries for a while. What comes of it is in its [note]. */
data class Trial(
    val id: Long,
    val what: String,
    val first: RippleDay,
    /** When the coach asks how it went. The trial goes on until the user says otherwise. */
    val until: RippleDay?,
    /** Its last day, or null while it runs. */
    val last: RippleDay?,
    val note: Note.Id
) {
    fun isRunning(today: RippleDay) = last == null && first <= today

    /** Whether it has begun by [today] and has a day from [from] to [to]. */
    fun isIn(from: RippleDay, to: RippleDay, today: RippleDay) = first <= minOf(to, today) && (last ?: today) >= from

    /** 1 on its first day. */
    fun dayNumber(day: RippleDay): Int = ChronoUnit.DAYS.between(first.date, day.date).toInt() + 1
}

/** What the user has tried and is trying. */
class Trials(database: RippleDatabase) {
    private val dao = database.trialDao()

    /** The one that began last comes first. */
    val all: Flow<List<Trial>> = dao.all().map { rows -> rows.map { it.toTrial() } }

    suspend fun start(what: String, first: RippleDay, until: RippleDay?, note: Note.Id) {
        dao.insert(Trial(id = 0, what, first, until, last = null, note).toRow())
    }

    suspend fun change(trial: Trial) = dao.update(trial.toRow())

    /** Ends it with [last]. One that had not begun by then never was. */
    suspend fun end(trial: Trial, last: RippleDay) =
        if (last < trial.first) dao.delete(trial.id) else change(trial.copy(last = last))
}

@Entity(tableName = "trial")
internal data class TrialRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val what: String,
    /** This and the two below are days, as 2026-12-21. */
    @ColumnInfo(name = "started_on") val startedOn: String,
    @ColumnInfo(name = "planned_end") val plannedEnd: String?,
    @ColumnInfo(name = "ended_on") val endedOn: String?,
    @ColumnInfo(name = "note_id") val noteId: Long
)

private fun Trial.toRow() = TrialRow(id, what, first.stored, until?.stored, last?.stored, note.value)

private fun TrialRow.toTrial() =
    Trial(id, what, dayOf(startedOn), plannedEnd?.let(::dayOf), endedOn?.let(::dayOf), Note.Id(noteId))

private fun dayOf(stored: String) = RippleDay(LocalDate.parse(stored))

@Dao
internal interface TrialDao {
    @Insert
    suspend fun insert(trial: TrialRow)

    @Update
    suspend fun update(trial: TrialRow)

    @Query("DELETE FROM trial WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM trial ORDER BY started_on DESC, id DESC")
    fun all(): Flow<List<TrialRow>>
}
