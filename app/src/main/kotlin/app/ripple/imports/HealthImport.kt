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

    /**
     * The kinds of record the user lets us read, in one word. Null when something is not allowed that Ripple can't do
     * without. The other questions take this word, and fail if it is no longer true by the time they are answered.
     */
    suspend fun readable(): String?

    /** Everything that lies in the time from [from] to [until], or overlaps it. */
    suspend fun read(types: String, from: Instant, until: Instant): List<HealthEvent>

    /** Where the changes after this moment begin. */
    suspend fun token(types: String): String

    /** What has changed since [token] was given out. Null when Health Connect doesn't know it, or no longer. */
    suspend fun changes(types: String, token: String): HealthChanges?
}

class HealthChanges(val changed: List<HealthEvent>, val deleted: List<String>, val next: String, val hasMore: Boolean)

/**
 * Brings over what a watch wrote into Health Connect. The first time it reads the last [FIRST_READ], and from then on
 * only what has changed. What is no longer in Health Connect stays here, unless Health Connect says it was deleted or
 * another record has taken its place.
 */
class HealthImport(private val source: HealthSource, private val events: HealthEvents, private val clock: Clock) {
    private val oneByOne = Mutex()

    /** False when Health Connect could not be read, or not to the end. The next time goes on from there. */
    suspend fun sync(): Boolean = oneByOne.withLock {
        try {
            val types = source.readable() ?: return true
            val last = events.sync.first()
            if (last?.types != types || !followChanges(last, types)) readAgain(last, types)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Health Connect is another app: it may be updating or busy, or the user may be changing what is allowed.
            Log.w("HealthImport", "Could not read Health Connect", e)
            false
        }
    }

    /** False when Health Connect has forgotten where we were, as it does after a month. */
    private suspend fun followChanges(last: HealthSync, types: String): Boolean {
        var token = last.token
        do {
            val page = changes(last, types, token) ?: return false
            events.keep(page.changed, page.deleted)
            token = page.next
            events.synced(last.copy(token = token, at = clock.instant()))
        } while (page.hasMore)
        return true
    }

    private suspend fun changes(last: HealthSync, types: String, token: String): HealthChanges? = try {
        source.changes(types, token)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val isForKindsNotAllowedNow = e is SecurityException && last.types != types
        // Before Android 14, a token that is too old fails like anything else.
        val hasFailedForLong = last.at < clock.instant() - PATIENCE
        if (!isForKindsNotAllowedNow && !hasFailedForLong) throw e
        Log.w("HealthImport", "Could not follow the changes, so reading again", e)
        null
    }

    private suspend fun readAgain(last: HealthSync?, types: String) {
        // Asked for first, so that nothing written meanwhile is missed.
        val token = source.token(types)
        // Only the token from before knows what was deleted before the kinds changed.
        if (last != null && last.types != types) followChanges(last, types)
        val end = clock.instant()
        val start = listOfNotNull(end - FIRST_READ, last?.let { it.at - OVERLAP }).min()
        generateSequence(start) { it + A_WEEK }.takeWhile { it < end }.forEach { week ->
            // From a day earlier, so that a night on the border lies wholly within one of them.
            val from = maxOf(week - A_DAY, start)
            val until = minOf(week + A_WEEK, end)
            events.replace(from, until, source.read(types, from, until))
        }
        events.synced(HealthSync(types, token, at = end))
    }

    private companion object {
        val FIRST_READ: Duration = Duration.ofDays(90)

        /** A watch may hand in a night days later. */
        val OVERLAP: Duration = Duration.ofDays(7)

        /** Heart rate alone is thousands of values a week, too many to hold for the whole time at once. */
        val A_WEEK: Duration = Duration.ofDays(7)

        val A_DAY: Duration = Duration.ofDays(1)

        /** How long to try the same token again before giving it up, with the deletions only it knows of. */
        val PATIENCE: Duration = Duration.ofDays(7)
    }
}
