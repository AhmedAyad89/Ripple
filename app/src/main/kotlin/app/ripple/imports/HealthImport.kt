package app.ripple.imports

import android.util.Log
import app.ripple.core.HealthEvent
import app.ripple.data.HealthEvents
import app.ripple.data.HealthSync
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What can be read from Health Connect. Tests swap it for one with made-up records. */
interface HealthSource {
    /** False on a phone without Health Connect, or with one that is too old. */
    val isThere: Boolean

    /** The kinds of record the user lets us read, in one word. Null unless sleep and workouts are among them. */
    suspend fun readable(): String?

    /** Everything that lies in the time from [from] to [until], or overlaps it. */
    suspend fun read(from: Instant, until: Instant): List<HealthEvent>

    /** Where the changes after this moment begin. */
    suspend fun token(): String

    /** What has changed since [token] was given out. Null when Health Connect no longer knows it. */
    suspend fun changes(token: String): HealthChanges?
}

class HealthChanges(val changed: List<HealthEvent>, val deleted: List<String>, val next: String, val hasMore: Boolean)

/**
 * Brings over what a watch wrote into Health Connect. The first time it reads the last [FIRST_READ], and from then on
 * only what has changed. What is no longer in Health Connect stays here, unless Health Connect says it was deleted.
 */
class HealthImport(private val source: HealthSource, private val events: HealthEvents, private val clock: Clock) {
    private val oneByOne = Mutex()

    /** False when Health Connect could not be read, or not to the end. The next time goes on from there. */
    suspend fun sync(): Boolean = oneByOne.withLock {
        try {
            val types = source.readable() ?: return true
            val last = events.sync.first()
            when {
                // Once more kinds can be read, their past is wanted too.
                last == null || last.types != types -> readFrom(clock.instant() - FIRST_READ, types)

                !followChanges(last) -> {
                    val from = maxOf(last.at - OVERLAP, clock.instant() - FIRST_READ)
                    readFrom(from, types)
                }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Health Connect is another app: it may be updating, busy, or not allow this while Ripple is closed.
            Log.w("HealthImport", "Could not read Health Connect", e)
            false
        }
    }

    /** False when Health Connect has forgotten where we were, as it does after a month. */
    private suspend fun followChanges(last: HealthSync): Boolean {
        var token = last.token
        do {
            val page = source.changes(token) ?: return false
            events.keep(page.changed, page.deleted)
            token = page.next
            events.synced(last.copy(token = token, at = clock.instant()))
        } while (page.hasMore)
        return true
    }

    private suspend fun readFrom(start: Instant, types: String) {
        // Asked for first, so that nothing written meanwhile is missed.
        val token = source.token()
        val end = clock.instant()
        generateSequence(start) { it + A_WEEK }.takeWhile { it < end }.forEach { from ->
            events.keep(source.read(from, minOf(from + A_WEEK, end)))
        }
        events.synced(HealthSync(types, token, at = end))
    }

    private companion object {
        val FIRST_READ: Duration = Duration.ofDays(90)

        /** A watch may hand in a night days later. */
        val OVERLAP: Duration = Duration.ofDays(7)

        /** Heart rate alone is thousands of values a week, too many to hold for the whole time at once. */
        val A_WEEK: Duration = Duration.ofDays(7)
    }
}
