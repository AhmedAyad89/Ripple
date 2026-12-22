package app.ripple.ui.overview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ripple.core.Entry
import app.ripple.core.HealthEvent
import app.ripple.core.RippleDay
import app.ripple.data.Entries
import app.ripple.data.HealthEvents
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.OffsetDateTime
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

/** What the user logged on a day, and the sleep and workouts a watch recorded. */
data class DayList(val entries: List<Entry>, val recorded: List<HealthEvent>)

/** One day at a time, starting with yesterday, since today has its own screen. */
@HiltViewModel
class OverviewViewModel @Inject constructor(
    private val entries: Entries,
    private val health: HealthEvents,
    private val clock: Clock
) : ViewModel() {
    private var openedOn = today()
    private val _day = MutableStateFlow(openedOn.plus(days = -1))
    val day: StateFlow<RippleDay> = _day.asStateFlow()

    /** Null while a day is loading. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val list: StateFlow<DayList?> = _day
        .flatMapLatest { day -> combine(entries.on(day), health.sessions(day, day), ::DayList) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun today(): RippleDay = RippleDay.of(OffsetDateTime.now(clock))

    /** Call when the screen comes back. On a new day it starts with yesterday again. */
    fun refresh() {
        if (openedOn == today()) return
        openedOn = today()
        _day.value = openedOn.plus(days = -1)
    }

    fun earlier() {
        _day.value = _day.value.plus(days = -1)
    }

    fun later() {
        if (_day.value < today()) _day.value = _day.value.plus(days = 1)
    }

    private fun RippleDay.plus(days: Long) = RippleDay(date.plusDays(days))
}
