package app.ripple.imports

import android.content.Context
import android.os.RemoteException
import androidx.health.connect.client.HealthConnectClient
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
import java.io.IOException
import java.time.Instant
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException

/** Where Garmin Connect, and any other app, leaves what it recorded. */
class HealthConnect(private val context: Context) : HealthSource {
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    override val isThere: Boolean get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    override suspend fun readable(): String? =
        types().takeIf { it.containsAll(NEEDED) }?.map { it.simpleName.orEmpty() }?.sorted()?.joinToString(",")

    private suspend fun types(): Set<KClass<out Record>> {
        if (!isThere) return emptySet()
        val granted = client.permissionController.getGrantedPermissions()
        return TYPES.filterTo(mutableSetOf()) { HealthPermission.getReadPermission(it) in granted }
    }

    override suspend fun read(from: Instant, until: Instant): List<HealthEvent> =
        types().flatMap { readAll(it, TimeRangeFilter.between(from, until)) }.mapNotNull { it.toEvent() }

    private suspend fun <T : Record> readAll(type: KClass<T>, time: TimeRangeFilter): List<T> = buildList {
        var page: String? = null
        do {
            val response = client.readRecords(ReadRecordsRequest(type, time, pageToken = page))
            addAll(response.records)
            page = response.pageToken
        } while (page != null)
    }

    override suspend fun token(): String = client.getChangesToken(ChangesTokenRequest(types()))

    override suspend fun changes(token: String): HealthChanges? {
        val page = try {
            client.getChanges(token)
        } catch (e: Exception) {
            // One it never gave out, as after a restore on another phone, is refused rather than called expired.
            val isTrouble = e is CancellationException || e is SecurityException || e is IOException ||
                e is RemoteException
            if (isTrouble) throw e
            return null
        }
        if (page.changesTokenExpired) return null
        return HealthChanges(
            changed = page.changes.filterIsInstance<UpsertionChange>().mapNotNull { it.record.toEvent() },
            deleted = page.changes.filterIsInstance<DeletionChange>().map { it.recordId },
            next = page.nextChangesToken,
            hasMore = page.hasMore
        )
    }

    companion object {
        /** Without these there is nothing to show. */
        private val NEEDED = setOf(SleepSessionRecord::class, ExerciseSessionRecord::class)

        private val TYPES: Set<KClass<out Record>> = NEEDED + setOf(
            StepsRecord::class,
            HeartRateRecord::class,
            RestingHeartRateRecord::class,
            HeartRateVariabilityRmssdRecord::class
        )

        /** What the user is asked for. */
        val PERMISSIONS: Set<String> = TYPES.map { HealthPermission.getReadPermission(it) }.toSet() +
            HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY +
            HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
    }
}
