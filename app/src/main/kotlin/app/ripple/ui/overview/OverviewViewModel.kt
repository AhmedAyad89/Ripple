package app.ripple.ui.overview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ripple.core.Entry
import app.ripple.core.GlucoseReading
import app.ripple.core.HealthEvent
import app.ripple.core.RippleDay
import app.ripple.core.usualSleep
import app.ripple.data.Days
import app.ripple.data.Entries
import app.ripple.data.Glucose
import app.ripple.data.HealthEvents
import app.ripple.data.Trial
import app.ripple.data.Trials
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

enum class Zoom(val days: Int) { Day(1), Week(7), Month(30), HalfYear(26 * 7) }

/** What Overview shows: the days from [first] to [last]. */
data class Shown(
    val zoom: Zoom,
    val first: RippleDay,
    val last: RippleDay,
    val today: RippleDay,
    val days: List<DaySummary>,
    /** What the user logged, but for six months, and what a watch recorded. */
    val entries: List<Entry>,
    val recorded: List<HealthEvent>,
    /** A usual night, for each day that has one. Not for six months. */
    val usualSleep: Map<RippleDay, Duration>,
    /** Every reading, for a single day. For more, each day's [DaySummary.glucose] has to do. */
    val readings: List<GlucoseReading>,
    /** Those that ran on one of the days, the first to begin first. */
    val trials: List<Trial>,
    /** The day or week was picked in a longer span, which back returns to. */
    val canGoBack: Boolean
)

/** Starts with the week that yesterday was in, since today has its own screen. */
@HiltViewModel
class OverviewViewModel @Inject constructor(
    private val entries: Entries,
    private val health: HealthEvents,
    private val glucose: Glucose,
    private val levels: Days,
    private val trials: Trials,
    private val clock: Clock
) : ViewModel() {
    /** The [day] is in the week or month that is shown, wherever in it. */
    private data class Place(val zoom: Zoom, val day: RippleDay, val today: RippleDay, val cameFrom: Place? = null)

    private val place = MutableStateFlow(start())

    /** Null until it has loaded. The days change together with their entries; the usual sleep may follow a moment later. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val shown: StateFlow<Shown?> = place.flatMapLatest(::load)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun load(place: Place): Flow<Shown> {
        val (first, last) = place.span()
        val isHalfYear = place.zoom == Zoom.HalfYear
        // Only where it is drawn, since it takes all nights there are.
        val nights = if (isHalfYear || place.zoom == Zoom.Day) flowOf(emptyMap()) else health.nights
        val readings = if (place.zoom == Zoom.Day) glucose.on(first) else flowOf(emptyList())
        return combine(
            // Six months show no single entry and no glucose, and would be long to load.
            if (isHalfYear) flowOf(emptyList()) else entries.between(first, last),
            health.sessions(first, last),
            if (isHalfYear) flowOf(emptyMap()) else glucose.days(first, last),
            readings,
            levels.between(first, last)
        ) { entries, recorded, glucoseDays, readings, levels ->
            Shown(
                place.zoom,
                first,
                last,
                place.today,
                summarize(first, last, entries, recorded, glucoseDays, levels),
                entries,
                recorded,
                usualSleep = emptyMap(),
                readings,
                trials = emptyList(),
                canGoBack = place.cameFrom != null
            )
        }.combine(nights) { shown, nights ->
            shown.copy(usualSleep = usualSleep(nights, shown.days.map { it.day }))
        }.combine(trials.all) { shown, trials ->
            shown.copy(trials = trials.filter { it.isIn(first, last, place.today) }.reversed())
        }.flowOn(Dispatchers.Default)
    }

    /**
     * A week runs from Monday to Sunday. Months are the last 30 days, the 30 before those, and so on. So are six months,
     * in whole weeks up to this one.
     */
    private fun Place.span(): Pair<RippleDay, RippleDay> = when (zoom) {
        Zoom.Day -> day to day

        Zoom.Week -> {
            val monday = day.monday()
            monday to monday + (Zoom.Week.days - 1)
        }

        Zoom.Month -> {
            val back = ChronoUnit.DAYS.between(day.date, today.date).toInt()
            val last = today - back / Zoom.Month.days * Zoom.Month.days
            last - (Zoom.Month.days - 1) to last
        }

        Zoom.HalfYear -> {
            val sunday = today.monday() + 6
            val back = ChronoUnit.DAYS.between(day.date, sunday.date).toInt()
            val last = sunday - back / Zoom.HalfYear.days * Zoom.HalfYear.days
            last - (Zoom.HalfYear.days - 1) to last
        }
    }

    private fun RippleDay.monday() = RippleDay(date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))

    private fun start(): Place {
        val today = today()
        return Place(Zoom.Week, today - 1, today)
    }

    private fun today() = RippleDay.of(OffsetDateTime.now(clock))

    /** Call when the screen comes back. On a new day it starts afresh. */
    fun refresh() {
        if (place.value.today != today()) place.value = start()
    }

    /** Shows the day, week or longer that [marked] is in, or without one the day that was shown last. */
    fun show(zoom: Zoom, marked: RippleDay?) {
        place.value = place.value.copy(zoom = zoom, day = marked ?: place.value.day, cameFrom = null)
    }

    /** Goes to the week, month or day that [day] is in. */
    fun jumpTo(day: RippleDay) {
        place.value = place.value.copy(day = day, cameFrom = null)
    }

    /**
     * Opens a [day] that was picked in a week or month, or the week of one that was picked in six months. One tap too
     * many still comes [from] the zoom that was just left, and does nothing.
     */
    fun open(day: RippleDay, from: Zoom) {
        if (from != place.value.zoom) return
        val zoom = if (from == Zoom.HalfYear) Zoom.Week else Zoom.Day
        place.value = place.value.copy(zoom = zoom, day = day, cameFrom = place.value)
    }

    /** From an opened day or week to where it was picked. */
    fun back() {
        place.value = place.value.cameFrom ?: return
    }

    fun earlier() = move(-1)

    fun later() = move(1)

    private fun move(by: Int) {
        val now = place.value
        if (by > 0 && now.span().second >= now.today) return
        place.value = now.copy(day = minOf(now.day + by * now.zoom.days, now.today))
    }
}
