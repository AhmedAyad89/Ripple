package app.ripple.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import app.ripple.core.GlucoseDay
import app.ripple.core.GlucoseReading
import app.ripple.core.RippleDay
import app.ripple.core.mmolOf
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The readings of glucose sensors. */
class Glucose(database: RippleDatabase) {
    private val dao = database.glucoseDao()

    /** One that is already there, by its sensor and second, stays as it is. */
    suspend fun keep(readings: List<GlucoseReading>) = dao.insert(
        readings.map {
            GlucoseRow(
                sensor = it.sensor,
                at = it.at.toInstant().epochSecond * 1000,
                mgdl = it.mgdl,
                utcOffset = it.at.offset.totalSeconds,
                day = RippleDay.of(it.at).stored
            )
        }
    )

    /** Oldest first. */
    fun on(day: RippleDay): Flow<List<GlucoseReading>> =
        dao.on(day.stored).map { rows -> rows.map { GlucoseReading(timeOf(it.at, it.utcOffset), it.mgdl, it.sensor) } }

    /**
     * Of all sensors together. Only the days that have readings, which may come every minute, so the database does the
     * counting.
     */
    fun days(first: RippleDay, last: RippleDay): Flow<Map<RippleDay, GlucoseDay>> =
        dao.days(first.stored, last.stored).map { rows ->
            rows.associate {
                RippleDay(LocalDate.parse(it.day)) to
                    GlucoseDay(mmolOf(it.lowest.toDouble()), mmolOf(it.highest.toDouble()), mmolOf(it.mean))
            }
        }
}

@Entity(tableName = "glucose_reading", primaryKeys = ["sensor", "at"], indices = [Index("day")])
internal data class GlucoseRow(
    /** Empty when it is not known. Not null, since SQLite would then keep the same reading twice. */
    val sensor: String,
    /** To the second, so that the same reading from two places is one. */
    val at: Long,
    val mgdl: Int,
    @ColumnInfo(name = "utc_offset") val utcOffset: Int,
    /** The `RippleDay` it belongs to. */
    val day: String
)

internal data class GlucoseDayRow(val day: String, val lowest: Int, val highest: Int, val mean: Double)

@Dao
internal interface GlucoseDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(readings: List<GlucoseRow>)

    @Query("SELECT * FROM glucose_reading WHERE day = :day ORDER BY at")
    fun on(day: String): Flow<List<GlucoseRow>>

    @Query(
        """SELECT day, MIN(mgdl) AS lowest, MAX(mgdl) AS highest, AVG(mgdl) AS mean
        FROM glucose_reading WHERE day BETWEEN :first AND :last GROUP BY day"""
    )
    fun days(first: String, last: String): Flow<List<GlucoseDayRow>>
}
