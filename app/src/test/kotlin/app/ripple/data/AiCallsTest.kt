package app.ripple.data

import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AiCallsTest {
    private val database = inMemoryDatabase()
    private val monthStart = Instant.parse("2026-12-01T00:00:00Z")
    private val clock = TestClock(monthStart)
    private val calls = AiCalls(database, clock)

    @After
    fun close() = database.close()

    @Test
    fun `the cost counts every call from the given moment on`() = runBlocking {
        assertEquals(0L, calls.costSince(monthStart).first().values.sum())
        listOf(-1L to 100L, 0L to 20L, 1L to 3L).forEach { (millis, cost) ->
            clock.now = monthStart + Duration.ofMillis(millis)
            calls.log(CallPurpose.Reading, "model", TokenUse(1, 2, 3, 4), cost)
        }
        assertEquals(23L, calls.costSince(monthStart).first().values.sum())
    }
}
