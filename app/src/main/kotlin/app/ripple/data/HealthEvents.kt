package app.ripple.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.withWriteTransaction
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.RippleDay
import app.ripple.core.withoutDoubles
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** How far the import from Health Connect has come. */
data class HealthSync(
    /** The kinds of record that could be read. */
    val types: String,
    /** Where Health Connect goes on telling what has changed. */
    val token: String,
    val at: Instant
)

/** Sleep, workouts and the rest that a watch recorded, just as it came. */
class HealthEvents(private val database: RippleDatabase) {
    private val dao = database.healthDao()

    /** Adds [events], or replaces those that came before, and drops the records in [gone]. */
    suspend fun keep(events: List<HealthEvent>, gone: List<String> = emptyList()) = database.withWriteTransaction {
        gone.forEach { dao.delete(it) }
        dao.insert(events.map { it.toRow() })
    }

    /** Sleep and workouts from [first] to [last], oldest first, each only once whoever recorded it. */
    fun sessions(first: RippleDay, last: RippleDay): Flow<List<HealthEvent>> =
        dao.between(first.stored, last.stored, listOf(SLEEP, WORKOUT)).map { rows ->
            rows.groupBy { it.type }.values.flatMap { of -> of.map { it.toEvent() }.withoutDoubles() }
                .sortedBy { it.start }
        }

    /**
     * Kept with the events, so that going back to an older export also goes back to where the import was then, and what
     * came since is read again.
     */
    val sync: Flow<HealthSync?> =
        dao.sync().map { row -> row?.let { HealthSync(it.types, it.token, Instant.ofEpochMilli(it.at)) } }

    suspend fun synced(sync: HealthSync) =
        dao.insert(HealthSyncRow(types = sync.types, token = sync.token, at = sync.at.toEpochMilli()))
}

@Entity(tableName = "health_event", indices = [Index("type", "day")])
internal data class HealthEventRow(
    @PrimaryKey @ColumnInfo(name = "external_id") val externalId: String,
    /** sleep, workout, steps, heart_rate, resting_heart_rate or hrv. */
    val type: String,
    val start: Long,
    val end: Long,
    /** At the end of a night, and at the start of anything else. */
    @ColumnInfo(name = "utc_offset") val utcOffset: Int,
    /** The `RippleDay` it belongs to. */
    val day: String,
    @ColumnInfo(name = "origin_app") val originApp: String,
    /** JSON. */
    val details: String
)

/** The one row says how far the import has come. */
@Entity(tableName = "health_sync")
internal data class HealthSyncRow(@PrimaryKey val id: Int = 1, val types: String, val token: String, val at: Long)

@Dao
internal interface HealthDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(events: List<HealthEventRow>)

    @Query("DELETE FROM health_event WHERE external_id = :externalId")
    suspend fun delete(externalId: String)

    @Query("SELECT * FROM health_event WHERE type IN (:types) AND day BETWEEN :first AND :last")
    fun between(first: String, last: String, types: List<String>): Flow<List<HealthEventRow>>

    @Query("SELECT * FROM health_sync")
    fun sync(): Flow<HealthSyncRow?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(sync: HealthSyncRow)
}

// These words stay in saved rows for good; `HealthEventsTest` pins them.
private const val SLEEP = "sleep"
private const val WORKOUT = "workout"
private const val STEPS = "steps"
private const val HEART_RATE = "heart_rate"
private const val RESTING_HEART_RATE = "resting_heart_rate"
private const val HRV = "hrv"

/** The fields any [HealthData] may need. Each type fills its own and leaves the rest out. */
@Serializable
private data class Details(
    val awakeMin: Int? = null,
    val lightMin: Int? = null,
    val deepMin: Int? = null,
    val remMin: Int? = null,
    val name: String? = null,
    val count: Long? = null,
    val bpm: Int? = null,
    /** Pairs of seconds since the start and beats a minute. */
    val beats: List<List<Int>>? = null,
    val rmssd: Double? = null
)

private fun HealthEvent.toRow(): HealthEventRow {
    val (type, details) = when (val data = data) {
        is HealthData.Sleep ->
            SLEEP to Details(data.awakeMinutes, data.lightMinutes, data.deepMinutes, data.remMinutes)

        is HealthData.Workout -> WORKOUT to Details(name = data.name)

        is HealthData.Steps -> STEPS to Details(count = data.count)

        is HealthData.HeartRate -> HEART_RATE to Details(beats = data.beats.map { listOf(it.second, it.bpm) })

        is HealthData.RestingHeartRate -> RESTING_HEART_RATE to Details(bpm = data.bpm)

        is HealthData.HeartRateVariability -> HRV to Details(rmssd = data.millis)
    }
    return HealthEventRow(
        externalId = externalId,
        type = type,
        start = start.toInstant().toEpochMilli(),
        end = end.toInstant().toEpochMilli(),
        utcOffset = (if (data is HealthData.Sleep) end else start).offset.totalSeconds,
        day = day.stored,
        originApp = app,
        details = Json.encodeToString(details)
    )
}

private fun HealthEventRow.toEvent(): HealthEvent {
    val details = Json.decodeFromString<Details>(details)
    return HealthEvent(
        externalId = externalId,
        app = originApp,
        start = timeOf(start, utcOffset),
        end = timeOf(end, utcOffset),
        data = when (type) {
            SLEEP -> HealthData.Sleep(details.awakeMin, details.lightMin, details.deepMin, details.remMin)

            WORKOUT -> HealthData.Workout(checkNotNull(details.name))

            STEPS -> HealthData.Steps(checkNotNull(details.count))

            HEART_RATE -> HealthData.HeartRate(
                checkNotNull(details.beats).map { (second, bpm) -> HealthData.HeartRate.Beat(second, bpm) }
            )

            RESTING_HEART_RATE -> HealthData.RestingHeartRate(checkNotNull(details.bpm))

            HRV -> HealthData.HeartRateVariability(checkNotNull(details.rmssd))

            else -> error("Unknown type of health event: $type")
        }
    )
}
