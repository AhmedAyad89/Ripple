package app.ripple.imports

import android.content.Context
import androidx.core.content.edit
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.changes.DeletionChange
import androidx.health.connect.client.changes.UpsertionChange
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.ChangesTokenRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.ripple.core.HealthEvent
import java.time.Instant
import java.util.UUID
import kotlin.reflect.KClass

/** Where Garmin Connect, and any other app, leaves what it recorded. */
class HealthConnect(
    private val context: Context,
    client: Lazy<HealthConnectClient> = lazy { HealthConnectClient.getOrCreate(context) }
) : HealthSource {
    private val client by client

    /** Goes with every token. A record restored on another phone brings a token that means nothing there. */
    private val installation: String by lazy {
        val kept = context.getSharedPreferences("health_connect", Context.MODE_PRIVATE)
        kept.getString("installation", null)
            ?: UUID.randomUUID().toString().also { kept.edit { putString("installation", it) } }
    }

    override val isThere: Boolean
        get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE &&
            FEATURES.all { client.features.getFeatureStatus(it) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE }

    override suspend fun readable(): String? {
        if (!isThere) return null
        val granted = client.permissionController.getGrantedPermissions()
        if (!granted.containsAll(NEEDED)) return null
        return TYPES.filterValues { HealthPermission.getReadPermission(it) in granted }.keys.sorted().joinToString(",")
    }

    override suspend fun read(types: String, from: Instant, until: Instant): List<HealthEvent> {
        val time = TimeRangeFilter.between(from, until)
        return answer(types) { recordTypes(types).flatMap { readAll(it, time) } }.mapNotNull { it.toEvent() }
    }

    private suspend fun <T : Record> readAll(type: KClass<T>, time: TimeRangeFilter): List<T> = buildList {
        var page: String? = null
        do {
            val response = client.readRecords(ReadRecordsRequest(type, time, pageToken = page))
            addAll(response.records)
            page = response.pageToken
            // Before Android 14 the last page has an empty one.
        } while (!page.isNullOrEmpty())
    }

    override suspend fun token(types: String): String =
        answer(types) { client.getChangesToken(ChangesTokenRequest(recordTypes(types))) }.fromHere()

    override suspend fun changes(types: String, token: String): HealthChanges? {
        if (!token.startsWith("".fromHere())) return null
        val page = answer(types) {
            try {
                client.getChanges(token.removePrefix("".fromHere()))
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        if (page == null || page.changesTokenExpired) return null
        return HealthChanges(
            changed = page.changes.filterIsInstance<UpsertionChange>().mapNotNull { it.record.toEvent() },
            deleted = page.changes.filterIsInstance<DeletionChange>().map { it.recordId },
            next = page.nextChangesToken.fromHere(),
            hasMore = page.hasMore
        )
    }

    private fun String.fromHere() = "$installation $this"

    /**
     * What Health Connect says to [ask], which is only to be trusted if [types] could be read all along: once something
     * is no longer allowed, it leaves records out without saying so.
     */
    private suspend fun <T> answer(types: String, ask: suspend () -> T): T {
        val answer = ask()
        check(readable() == types) { "What may be read has changed" }
        return answer
    }

    private fun recordTypes(types: String): Set<KClass<out Record>> =
        types.split(",").mapTo(mutableSetOf()) { TYPES.getValue(it) }

    companion object {
        private val TYPES: Map<String, KClass<out Record>> = listOf(
            SleepSessionRecord::class,
            ExerciseSessionRecord::class,
            StepsRecord::class,
            HeartRateRecord::class,
            RestingHeartRateRecord::class,
            HeartRateVariabilityRmssdRecord::class
        ).associateBy { it.simpleName.orEmpty() }

        /** What the user is asked for. */
        val PERMISSIONS: Set<String> = TYPES.values.map { HealthPermission.getReadPermission(it) }.toSet() +
            HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY +
            HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

        /** Without the last two, Health Connect leaves records out of its answers and doesn't say so. */
        private val NEEDED = setOf(
            HealthPermission.getReadPermission(SleepSessionRecord::class),
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY,
            HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
        )

        /** What an older Health Connect may not have, so that those two can't be allowed. */
        private val FEATURES = listOf(
            HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY,
            HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND
        )
    }
}
