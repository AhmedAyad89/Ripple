package app.ripple.ui.coach

import androidx.annotation.StringRes
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ripple.R
import app.ripple.coach.Coach
import app.ripple.coach.Doing
import app.ripple.core.RippleDay
import app.ripple.data.Message
import app.ripple.data.Messages
import app.ripple.ui.entry.Unread
import app.ripple.ui.finish
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.OffsetDateTime
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class CoachViewModel @Inject constructor(
    private val messages: Messages,
    coach: Coach,
    private val clock: Clock,
    @Named("coach") whyWaiting: Flow<@JvmSuppressWildcards Unread>,
    private val saved: SavedStateHandle
) : ViewModel() {
    /** Oldest first. Null until they are loaded. */
    val all: StateFlow<List<Message>?> = messages.all.stateIn(viewModelScope, whileShown, null)

    /** What is going on with a message that waits for an answer. */
    val progress: StateFlow<Int> = combine(coach.doing, whyWaiting) { doing, why ->
        when (doing) {
            Doing.Thinking -> R.string.coach_thinking
            Doing.LookingAtRecord -> R.string.coach_looking
            null -> why.whyUnanswered
        }
    }.stateIn(viewModelScope, whileShown, R.string.coach_sending)

    /** What is being written. Kept outside this process too, since speaking opens another app, which can end it. */
    val text = TextFieldState(saved[TEXT] ?: "")

    /** Shows the notebook in place of the conversation. */
    var showsNotebook by mutableStateOf(saved[NOTEBOOK] ?: false)
        private set

    fun show(notebook: Boolean) {
        showsNotebook = notebook
        saved[NOTEBOOK] = notebook
    }

    /** Goes to the conversation with a [start] to write on from, unless something is written there already. */
    fun startWith(start: String) {
        show(notebook = false)
        if (text.text.isBlank()) text.setTextAndPlaceCursorAtEnd("$start ")
    }

    init {
        viewModelScope.launch { snapshotFlow { text.text.toString() }.collect { saved[TEXT] = it } }
    }

    fun today(): RippleDay = RippleDay.of(OffsetDateTime.now(clock))

    fun send() {
        val words = text.text.trim().toString()
        if (words.isEmpty()) return
        // Cleared at once, so that a second tap can't send it twice.
        text.clearText()
        write(onFailed = { text.edit { insert(0, if (length > 0) "$words " else words) } }) { messages.say(words) }
    }

    fun retry(message: Message) = write { messages.retry(message) }

    /** What went wrong just now, to be said once. */
    @get:StringRes
    var problem by mutableStateOf<Int?>(null)
        private set

    fun problemShown() {
        problem = null
    }

    private fun write(onFailed: () -> Unit = {}, job: suspend () -> Unit) {
        viewModelScope.launch {
            if (!finish(job)) {
                problem = R.string.not_saved
                onFailed()
            }
        }
    }

    private companion object {
        const val TEXT = "to-coach"
        const val NOTEBOOK = "notebook"
        val whileShown = SharingStarted.WhileSubscribed(5_000)
    }
}

@get:StringRes
private val Unread.whyUnanswered
    get() = when (this) {
        Unread.Soon -> R.string.coach_sending
        Unread.Reading -> R.string.coach_thinking
        Unread.Offline -> R.string.coach_offline
        Unread.WillRetry -> R.string.coach_will_retry
        Unread.NoKey -> R.string.coach_no_key
        Unread.KeyRefused -> R.string.coach_key_refused
        Unread.OutOfCredit -> R.string.coach_out_of_credit
    }
