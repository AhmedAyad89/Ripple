package app.ripple.imports

import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.units.Percentage
import app.ripple.core.GARMIN
import app.ripple.core.HealthData
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HealthRecordsTest {
    private val start = Instant.parse("2026-12-20T22:30:00Z")
    private val end = Instant.parse("2026-12-21T05:50:00Z")
    private val offset = ZoneOffset.ofHours(1)
    private val metadata = TestMetadata.of("id", GARMIN)

    private fun stage(from: Long, to: Long, kind: Int) =
        SleepSessionRecord.Stage(start.plusSeconds(from * 60), start.plusSeconds(to * 60), kind)

    private fun sleep(vararg stages: SleepSessionRecord.Stage) =
        SleepSessionRecord(start, offset, end, offset, metadata, stages = stages.toList()).toEvent()!!

    private fun workout(type: Int, title: String?) =
        ExerciseSessionRecord(start, offset, end, offset, metadata, exerciseType = type, title = title).toEvent()!!.data

    @Test
    fun `a night keeps its minutes in each stage`() {
        val night = sleep(
            stage(0, 10, SleepSessionRecord.STAGE_TYPE_AWAKE),
            stage(10, 200, SleepSessionRecord.STAGE_TYPE_LIGHT),
            stage(200, 290, SleepSessionRecord.STAGE_TYPE_DEEP),
            stage(290, 295, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED),
            stage(295, 440, SleepSessionRecord.STAGE_TYPE_REM)
        )
        assertEquals(
            HealthData.Sleep(awakeMinutes = 15, lightMinutes = 190, deepMinutes = 90, remMinutes = 145),
            night.data
        )
        assertEquals("id" to GARMIN, night.externalId to night.app)
        assertEquals(OffsetDateTime.parse("2026-12-20T23:30+01:00"), night.start)
    }

    @Test
    fun `a night without stages doesn't claim there were none`() = assertEquals(HealthData.Sleep(), sleep().data)

    @Test
    fun `a night only told apart as asleep or awake keeps its time awake`() {
        val night = sleep(
            stage(0, 200, SleepSessionRecord.STAGE_TYPE_SLEEPING),
            stage(200, 225, SleepSessionRecord.STAGE_TYPE_AWAKE),
            stage(225, 440, SleepSessionRecord.STAGE_TYPE_SLEEPING)
        )
        assertEquals(HealthData.Sleep(awakeMinutes = 25), night.data)
        assertEquals("only in bed", HealthData.Sleep(), sleep(stage(0, 9, SleepSessionRecord.STAGE_TYPE_AWAKE)).data)
    }

    @Test
    fun `a workout goes by its title, or else its kind`() {
        val strength = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
        assertEquals(HealthData.Workout("Push day"), workout(strength, " Push day "))
        assertEquals(HealthData.Workout("Strength training"), workout(strength, " "))
        assertEquals(HealthData.Workout("Strength training"), workout(strength, null))
        assertEquals(HealthData.Workout("Workout"), workout(ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT, null))
    }

    @Test
    fun `the rest comes through as it is`() {
        val beats = listOf(HeartRateRecord.Sample(start, 58), HeartRateRecord.Sample(start.plusSeconds(120), 61))
        assertEquals(
            HealthData.HeartRate(listOf(HealthData.HeartRate.Beat(0, 58), HealthData.HeartRate.Beat(120, 61))),
            HeartRateRecord(start, offset, end, offset, beats, metadata).toEvent()!!.data
        )
        assertEquals(HealthData.Steps(812), StepsRecord(start, offset, end, offset, 812, metadata).toEvent()!!.data)
        assertEquals(
            HealthData.RestingHeartRate(52),
            RestingHeartRateRecord(end, offset, 52, metadata).toEvent()!!.data
        )
        val hrv = HeartRateVariabilityRmssdRecord(end, offset, 48.5, metadata).toEvent()!!
        assertEquals(HealthData.HeartRateVariability(48.5), hrv.data)
        assertEquals(null, BodyFatRecord(end, offset, Percentage(20.0), metadata).toEvent())
    }
}
