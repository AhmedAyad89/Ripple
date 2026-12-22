package app.ripple.ui.lookup

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ripple.core.Axis
import app.ripple.core.DayLevel
import app.ripple.core.KnownTopic
import app.ripple.core.Occurrence
import app.ripple.core.RippleDay
import app.ripple.core.Topic
import app.ripple.core.matching
import app.ripple.data.Days
import app.ripple.data.LookUp
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.OffsetDateTime
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** All that a topic's page shows. */
data class TopicPage(
    val topic: Topic,
    /** Its tags for a food, or its foods for a tag. */
    val related: List<String>,
    val occurrences: List<Occurrence>,
    val levels: Map<RippleDay, Map<Axis, DayLevel>>,
    val today: RippleDay
)

@HiltViewModel
class LookUpViewModel @Inject constructor(
    private val lookUp: LookUp,
    private val days: Days,
    private val clock: Clock,
    saved: SavedStateHandle
) : ViewModel() {
    /** Kept while a page is open, so that going back leads to the same list. */
    val sought = TextFieldState(saved[SOUGHT] ?: "")

    init {
        viewModelScope.launch { snapshotFlow { sought.text.toString() }.collect { saved[SOUGHT] = it } }
    }

    /** What fits the words so far, the most usual first. Null until it has loaded. */
    val found: StateFlow<List<KnownTopic>?> =
        combine(lookUp.topics, snapshotFlow { sought.text.toString() }) { all, words -> all.matching(words) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun page(topic: Topic): Flow<TopicPage> {
        val today = RippleDay.of(OffsetDateTime.now(clock))
        // All of them, since it may have come up on any day.
        val levels = days.between(RippleDay.FIRST, today)
        return combine(lookUp.topics, lookUp.occurrences(topic), levels) { topics, occurrences, levels ->
            TopicPage(topic, topics.find { it.topic == topic }?.related.orEmpty(), occurrences, levels, today)
        }
    }

    private companion object {
        const val SOUGHT = "sought"
    }
}
