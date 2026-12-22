package app.ripple.ui.coach

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ripple.R
import app.ripple.core.RippleDay
import app.ripple.data.Message
import app.ripple.data.Note
import app.ripple.data.Notebook
import app.ripple.data.Version
import app.ripple.ui.finish
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.OffsetDateTime
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class NotebookViewModel @Inject constructor(private val notebook: Notebook, private val clock: Clock) : ViewModel() {
    /** Null until they are loaded. */
    val notes: StateFlow<List<Note>?> =
        notebook.all.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun history(id: Note.Id): Flow<List<Version>> = notebook.history(id)

    fun today(): RippleDay = RippleDay.of(OffsetDateTime.now(clock))

    /**
     * Writes what the user made of the note when it said [was]. [onDone] is only called when that worked, and not when
     * the coach has written there since.
     */
    fun write(id: Note.Id, body: String, was: String, onDone: () -> Unit) {
        viewModelScope.launch {
            var isWritten = false
            val worked = finish { isWritten = notebook.write(id, body.trim(), was, Message.By.User) }
            if (isWritten) {
                onDone()
            } else if (!worked) {
                problem = R.string.not_saved
            }
        }
    }

    /** What went wrong just now, to be said once. */
    @get:StringRes
    var problem by mutableStateOf<Int?>(null)
        private set

    fun problemShown() {
        problem = null
    }
}
