package app.ripple.data

import app.ripple.core.Axis
import app.ripple.core.DayLevel
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.GlucoseDay
import app.ripple.core.HealthEvent
import app.ripple.core.RippleDay
import app.ripple.core.buildDays
import app.ripple.core.usualSleep
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** The whole record from [RippleDay.FIRST] up to [today]. This is all that the coach is ever given of it. */
class Record(
    val today: RippleDay,
    /** Oldest first, without those that were deleted. */
    val entries: List<Entry>,
    /** Entries from old Ripple that were too old to be read. What was in them is not known. */
    val neverRead: Set<EntryId>,
    val levels: Map<RippleDay, Map<Axis, DayLevel>>,
    /** How long the user slept. */
    val nights: Map<RippleDay, Duration>,
    /** Sleep and workouts, oldest first. */
    val sessions: List<HealthEvent>,
    /** Null when the coach is not to see it. */
    val glucose: Map<RippleDay, GlucoseDay>?
) {
    /**
     * From the first day anything is known of up to today, with those in between that nothing is known of. Like the rest,
     * not from before [RippleDay.FIRST], though [levels] and [nights] may be.
     */
    val days: List<RippleDay> = run {
        val first = (entries.map { it.day } + sessions.map { it.day } + levels.keys + glucose?.keys.orEmpty())
            .minOrNull() ?: today
        generateSequence(maxOf(first, RippleDay.FIRST)) { it + 1 }.takeWhile { it <= today }.toList()
    }

    /** How long a night usually was at the time. */
    val usualNights: Map<RippleDay, Duration> = usualSleep(nights, days)
}

/** Takes the whole record out of the database. */
class Records(
    database: RippleDatabase,
    private val entries: Entries,
    private val days: Days,
    private val health: HealthEvents,
    private val glucose: Glucose
) {
    private val dao = database.lookUpDao()

    /** The levels are built anew, since the stored ones may be behind while the app is closed. */
    suspend fun take(today: RippleDay, withGlucose: Boolean): Record = withContext(Dispatchers.Default) {
        val nights = health.nights.first()
        Record(
            today = today,
            entries = entries.between(RippleDay.FIRST, today).first().reversed(),
            neverRead = dao.neverRead().map(::EntryId).toSet(),
            levels = buildDays(days.evidence.first(), nights),
            nights = nights,
            sessions = health.sessions(RippleDay.FIRST, today).first(),
            glucose = if (withGlucose) glucose.days(RippleDay.FIRST, today).first() else null
        )
    }
}
