package app.ripple.imports

import app.ripple.core.GARMIN
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import java.time.Instant
import java.time.OffsetDateTime

/** Health Connect with what a test puts in. [write] and [delete] are the only ways that changes come about. */
class FakeHealth : HealthSource {
    override var isThere = true
    var allowed: String? = null
    var records = emptyList<HealthEvent>()
        private set
    private val log = mutableListOf<HealthChanges>()

    /** From then on, tokens given out before are no longer known. */
    var forgotten = 0

    /** Thrown at the next read or question for changes, once. */
    var trouble: Exception? = null
    val reads = mutableListOf<Pair<Instant, Instant>>()

    /** What happens while the last of [reads] goes on. */
    var duringRead: () -> Unit = {}

    fun write(event: HealthEvent) {
        records = records.filter { it.externalId != event.externalId } + event
        log += HealthChanges(listOf(event), emptyList(), "", hasMore = false)
    }

    fun delete(id: String) {
        records = records.filter { it.externalId != id }
        log += HealthChanges(emptyList(), listOf(id), "", hasMore = false)
    }

    /** As when Health Connect itself drops what is old, and says nothing. */
    fun lose(id: String) {
        records = records.filter { it.externalId != id }
    }

    fun forget() {
        forgotten = log.size + 1
        log += HealthChanges(emptyList(), emptyList(), "", hasMore = false)
    }

    override suspend fun readable() = allowed

    override suspend fun read(types: String, from: Instant, until: Instant): List<HealthEvent> {
        throwTrouble()
        reads += from to until
        return records.filter { it.kind in types && it.start.toInstant() < until && it.end.toInstant() > from }
            .also { duringRead() }
    }

    override suspend fun token(types: String) = log.size.toString()

    /** One change a page. */
    override suspend fun changes(types: String, token: String): HealthChanges? {
        throwTrouble()
        val at = token.toInt()
        if (at < forgotten) return null
        val change = log.getOrNull(at) ?: return HealthChanges(emptyList(), emptyList(), token, hasMore = false)
        return HealthChanges(change.changed, change.deleted, "${at + 1}", hasMore = at + 1 < log.size)
    }

    private fun throwTrouble() = trouble?.let {
        trouble = null
        throw it
    }

    /** Sleep and workouts are always allowed, or nothing is. */
    private val HealthEvent.kind get() = if (data is HealthData.Steps) "Steps" else "Sleep"
}

/** A night's sleep, made up. */
fun night(id: String, start: String, end: String, data: HealthData.Sleep = HealthData.Sleep(), app: String = GARMIN) =
    HealthEvent(id, app, OffsetDateTime.parse(start), OffsetDateTime.parse(end), data)

fun workout(id: String, start: String, minutes: Long, name: String, app: String = GARMIN): HealthEvent {
    val from = OffsetDateTime.parse(start)
    return HealthEvent(id, app, from, from.plusMinutes(minutes), HealthData.Workout(name))
}

fun steps(id: String, start: String, minutes: Long, count: Long): HealthEvent {
    val from = OffsetDateTime.parse(start)
    return HealthEvent(id, GARMIN, from, from.plusMinutes(minutes), HealthData.Steps(count))
}
