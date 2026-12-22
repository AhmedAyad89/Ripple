package app.ripple.imports

import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** What a Health Connect record says, in the app's own types. Null for a kind the app has no use for. */
internal fun Record.toEvent(): HealthEvent? = when (this) {
    is SleepSessionRecord -> event(startTime, startZoneOffset, endTime, endZoneOffset, sleep())

    is ExerciseSessionRecord -> {
        val name = title?.trim()?.ifEmpty { null } ?: exerciseName(exerciseType)
        event(startTime, startZoneOffset, endTime, endZoneOffset, HealthData.Workout(name))
    }

    is StepsRecord -> event(startTime, startZoneOffset, endTime, endZoneOffset, HealthData.Steps(count))

    is HeartRateRecord -> {
        val beats = samples.map {
            HealthData.HeartRate.Beat(Duration.between(startTime, it.time).seconds.toInt(), it.beatsPerMinute.toInt())
        }
        event(startTime, startZoneOffset, endTime, endZoneOffset, HealthData.HeartRate(beats))
    }

    is RestingHeartRateRecord ->
        event(time, zoneOffset, time, zoneOffset, HealthData.RestingHeartRate(beatsPerMinute.toInt()))

    is HeartRateVariabilityRmssdRecord ->
        event(time, zoneOffset, time, zoneOffset, HealthData.HeartRateVariability(heartRateVariabilityMillis))

    else -> null
}

private fun Record.event(
    start: Instant,
    startOffset: ZoneOffset?,
    end: Instant,
    endOffset: ZoneOffset?,
    data: HealthData
) = HealthEvent(metadata.id, metadata.dataOrigin.packageName, start.at(startOffset), end.at(endOffset), data)

/** An app may leave the offset out. Then it is the phone's. */
private fun Instant.at(offset: ZoneOffset?) = atOffset(offset ?: ZoneId.systemDefault().rules.getOffset(this))

private fun SleepSessionRecord.sleep(): HealthData.Sleep {
    val kinds = stages.map { it.stage }
    val hasDepth = kinds.any { it in DEPTHS }
    // Without any of these the watch only knew that someone was in bed, so no time awake is not the same as none.
    if (!hasDepth && SleepSessionRecord.STAGE_TYPE_SLEEPING !in kinds) return HealthData.Sleep()
    fun minutes(vararg kinds: Int): Int {
        val time = stages.filter { it.stage in kinds }.map { Duration.between(it.startTime, it.endTime) }
        return time.fold(Duration.ZERO, Duration::plus).plusSeconds(30).toMinutes().toInt()
    }
    return HealthData.Sleep(
        awakeMinutes = minutes(
            SleepSessionRecord.STAGE_TYPE_AWAKE,
            SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED
        ),
        lightMinutes = if (hasDepth) minutes(SleepSessionRecord.STAGE_TYPE_LIGHT) else null,
        deepMinutes = if (hasDepth) minutes(SleepSessionRecord.STAGE_TYPE_DEEP) else null,
        remMinutes = if (hasDepth) minutes(SleepSessionRecord.STAGE_TYPE_REM) else null
    )
}

private val DEPTHS = setOf(
    SleepSessionRecord.STAGE_TYPE_LIGHT,
    SleepSessionRecord.STAGE_TYPE_DEEP,
    SleepSessionRecord.STAGE_TYPE_REM
)

/** For a workout without a title of its own. */
private fun exerciseName(type: Int): String = when (type) {
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Running"

    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Treadmill run"

    ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walking"

    ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hiking"

    ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Cycling"

    ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Indoor cycling"

    ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "Pool swim"

    ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "Open-water swim"

    ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "Strength training"

    ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Weightlifting"

    ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS -> "Calisthenics"

    ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"

    ExerciseSessionRecord.EXERCISE_TYPE_BOOT_CAMP -> "Boot camp"

    ExerciseSessionRecord.EXERCISE_TYPE_EXERCISE_CLASS -> "Exercise class"

    ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> "Elliptical"

    ExerciseSessionRecord.EXERCISE_TYPE_ROWING -> "Rowing"

    ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> "Indoor rowing"

    ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING,
    ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING_MACHINE -> "Stair climbing"

    ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"

    ExerciseSessionRecord.EXERCISE_TYPE_PILATES -> "Pilates"

    ExerciseSessionRecord.EXERCISE_TYPE_STRETCHING -> "Stretching"

    ExerciseSessionRecord.EXERCISE_TYPE_GUIDED_BREATHING -> "Breathwork"

    ExerciseSessionRecord.EXERCISE_TYPE_DANCING -> "Dancing"

    ExerciseSessionRecord.EXERCISE_TYPE_BOXING -> "Boxing"

    ExerciseSessionRecord.EXERCISE_TYPE_MARTIAL_ARTS -> "Martial arts"

    ExerciseSessionRecord.EXERCISE_TYPE_ROCK_CLIMBING -> "Climbing"

    ExerciseSessionRecord.EXERCISE_TYPE_TENNIS -> "Tennis"

    ExerciseSessionRecord.EXERCISE_TYPE_TABLE_TENNIS -> "Table tennis"

    ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON -> "Badminton"

    ExerciseSessionRecord.EXERCISE_TYPE_SQUASH -> "Squash"

    ExerciseSessionRecord.EXERCISE_TYPE_SOCCER -> "Football"

    ExerciseSessionRecord.EXERCISE_TYPE_BASKETBALL -> "Basketball"

    ExerciseSessionRecord.EXERCISE_TYPE_VOLLEYBALL -> "Volleyball"

    ExerciseSessionRecord.EXERCISE_TYPE_GOLF -> "Golf"

    ExerciseSessionRecord.EXERCISE_TYPE_SKIING -> "Skiing"

    ExerciseSessionRecord.EXERCISE_TYPE_SNOWBOARDING -> "Snowboarding"

    ExerciseSessionRecord.EXERCISE_TYPE_SKATING,
    ExerciseSessionRecord.EXERCISE_TYPE_ICE_SKATING -> "Skating"

    ExerciseSessionRecord.EXERCISE_TYPE_PADDLING -> "Paddling"

    ExerciseSessionRecord.EXERCISE_TYPE_SURFING -> "Surfing"

    else -> "Workout"
}
