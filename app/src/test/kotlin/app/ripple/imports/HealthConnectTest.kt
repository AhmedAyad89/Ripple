package app.ripple.imports

import android.content.ContextWrapper
import android.os.RemoteException
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.changes.Change
import androidx.health.connect.client.changes.DeletionChange
import androidx.health.connect.client.changes.UpsertionChange
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.ChangesTokenRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.response.ChangesResponse
import androidx.health.connect.client.response.ReadRecordsResponse
import androidx.test.core.app.ApplicationProvider
import app.ripple.core.GARMIN
import java.io.IOException
import java.lang.reflect.Proxy
import java.time.Instant
import java.time.ZoneOffset
import kotlin.reflect.KClass
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Everything the library asks of Health Connect that Ripple never uses. */
private val NOTHING_ELSE = Proxy.newProxyInstance(
    HealthConnectClient::class.java.classLoader,
    arrayOf(HealthConnectClient::class.java)
) { _, method, _ -> throw UnsupportedOperationException(method.name) } as HealthConnectClient

/** Health Connect as its library shows it, with answers from the test. */
private class FakeClient :
    HealthConnectClient by NOTHING_ELSE,
    PermissionController,
    HealthConnectFeatures {
    var granted = HealthConnect.PERMISSIONS
    var missingFeature: Int? = null

    /** Page by page, each with the token for the next. */
    var pages = mapOf<KClass<out Record>, List<Pair<List<Record>, String?>>>()
    val pagesAskedFor = mutableListOf<String?>()
    var onChanges: (token: String) -> ChangesResponse = { throw UnsupportedOperationException(it) }

    /** What the user does before an answer comes. */
    var meanwhile: () -> Unit = {}

    override val permissionController get() = this
    override val features get() = this

    override fun getFeatureStatus(feature: Int) = if (feature == missingFeature) {
        HealthConnectFeatures.FEATURE_STATUS_UNAVAILABLE
    } else {
        HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    }

    override suspend fun getGrantedPermissions() = granted

    override suspend fun revokeAllPermissions() = throw UnsupportedOperationException()

    override suspend fun <T : Record> readRecords(request: ReadRecordsRequest<T>): ReadRecordsResponse<T> {
        val type = request.recordType
        val token = request.pageToken
        pagesAskedFor += token
        val all = pages[type] ?: listOf(emptyList<Record>() to null)
        val (records, next) = all[if (token == null) 0 else all.indexOfFirst { it.second == token } + 1]
        meanwhile()
        @Suppress("UNCHECKED_CAST")
        return ReadRecordsResponse(records as List<T>, next)
    }

    override suspend fun getChangesToken(request: ChangesTokenRequest) = "7".also { meanwhile() }

    override suspend fun getChanges(changesToken: String) = onChanges(changesToken).also { meanwhile() }
}

@RunWith(RobolectricTestRunner::class)
class HealthConnectTest {
    private val client = FakeClient()

    /** A phone with Health Connect on it. */
    private val phone = object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
        override fun getSystemService(name: String): Any? =
            if (name == HEALTHCONNECT_SERVICE) Any() else super.getSystemService(name)
    }
    private val health = HealthConnect(phone, lazyOf(client))
    private val start = Instant.parse("2026-12-20T22:30:00Z")
    private val end = Instant.parse("2026-12-21T05:50:00Z")

    private fun sleep(id: String) =
        SleepSessionRecord(start, ZoneOffset.UTC, end, ZoneOffset.UTC, TestMetadata.of(id, GARMIN))

    private suspend fun types() = health.readable()!!

    private suspend fun read() = health.read(types(), start, end).map { it.externalId }

    private fun changes(vararg changes: Change, expired: Boolean = false) =
        ChangesResponse(changes.toList(), "8", hasMore = false, changesTokenExpired = expired)

    private fun permission(type: KClass<out Record>) = HealthPermission.getReadPermission(type)

    @Test
    fun `every page is read, whichever way the last one says so`() = runBlocking {
        for (last in listOf(null, "")) {
            client.pagesAskedFor.clear()
            client.pages = mapOf(
                SleepSessionRecord::class to listOf(listOf(sleep("a")) to "2", listOf(sleep("b")) to last)
            )
            assertEquals(listOf("a", "b"), read())
            assertEquals("the first page of six kinds and one more", 7, client.pagesAskedFor.size)
        }
    }

    @Test
    fun `nothing can be read unless all that is needed is allowed`() = runBlocking {
        val optional = setOf(permission(StepsRecord::class), permission(HeartRateVariabilityRmssdRecord::class))
        assertTrue("StepsRecord" in types())
        client.granted = HealthConnect.PERMISSIONS - optional
        assertFalse("StepsRecord" in types())
        val needed = listOf(
            permission(SleepSessionRecord::class),
            HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY,
            HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
        )
        for (missing in needed) {
            client.granted = HealthConnect.PERMISSIONS - missing
            assertEquals(missing, null, health.readable())
        }
    }

    @Test
    fun `a Health Connect that can't allow all that is needed is as good as none`() = runBlocking {
        assertTrue(health.isThere)
        client.missingFeature = HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND
        assertFalse(health.isThere)
        assertEquals(null, health.readable())
        client.missingFeature = HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY
        assertFalse(health.isThere)
    }

    @Test
    fun `an answer is refused once something is no longer allowed`() = runBlocking {
        val types = types()
        val token = health.token(types)
        client.onChanges = { changes(expired = true) }
        val background = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
        client.meanwhile = { client.granted = HealthConnect.PERMISSIONS - background }
        for (
        ask in listOf<suspend () -> Any?>(
            { health.read(types, start, end) },
            { health.token(types) },
            { health.changes(types, token) }
        )
        ) {
            client.granted = HealthConnect.PERMISSIONS
            assertThrows(IllegalStateException::class.java) { runBlocking { ask() } }
        }
    }

    @Test
    fun `changes come with the token for the next`() = runBlocking {
        client.onChanges = {
            assertEquals("7", it)
            changes(UpsertionChange(sleep("a")), DeletionChange("b"))
        }
        val changes = health.changes(types(), health.token(types()))!!
        assertEquals(listOf("a") to listOf("b"), changes.changed.map { it.externalId } to changes.deleted)
        client.onChanges = {
            assertEquals("8", it)
            changes()
        }
        assertEquals(emptyList<String>(), health.changes(types(), changes.next)!!.deleted)
    }

    @Test
    fun `only a token that Health Connect doesn't know is given up`() = runBlocking {
        val token = health.token(types())
        client.onChanges = { changes(expired = true) }
        assertEquals(null, health.changes(types(), token))
        client.onChanges = { throw IllegalArgumentException("Not a token") }
        assertEquals(null, health.changes(types(), token))

        for (trouble in listOf(
            IllegalStateException("Rate limit exceeded"),
            SecurityException(),
            IOException(),
            RemoteException()
        )) {
            client.onChanges = { throw trouble }
            assertThrows(trouble.javaClass) { runBlocking { health.changes(types(), token) } }
        }
    }

    @Test
    fun `a token from another phone is not tried`() = runBlocking {
        val token = health.token(types())
        client.onChanges = { changes() }
        val sameAppLater = HealthConnect(phone, lazyOf(client))
        assertTrue(sameAppLater.changes(types(), token) != null)

        client.onChanges = { throw AssertionError("Asked with $it") }
        assertEquals(null, health.changes(types(), "00000000-0000-0000-0000-000000000000 7"))
    }
}
