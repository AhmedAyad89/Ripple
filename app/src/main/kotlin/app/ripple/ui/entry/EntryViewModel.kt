package app.ripple.ui.entry

import androidx.annotation.StringRes
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.insert
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ripple.R
import app.ripple.core.Axis
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.Level
import app.ripple.core.RippleDay
import app.ripple.data.Entries
import app.ripple.data.Photos
import app.ripple.ui.finish
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.time.Clock
import java.time.OffsetDateTime
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What can be done to an entry once it is saved, and to a day that is over: the same wherever it is shown. */
@HiltViewModel
class EntryViewModel @Inject constructor(
    private val entries: Entries,
    private val photos: Photos,
    private val clock: Clock,
    unread: Flow<@JvmSuppressWildcards Unread>,
    private val saved: SavedStateHandle
) : ViewModel() {
    val unread: StateFlow<Unread> = unread.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Unread.Soon)

    fun watch(id: EntryId): Flow<Entry?> = entries.watch(id)

    fun now(): OffsetDateTime = OffsetDateTime.now(clock)

    fun photo(name: String): File = photos.file(name)

    fun correct(id: EntryId, change: Change) = write { entries.correct(id, change) }

    fun tapLevel(day: RippleDay, axis: Axis, level: Level) = write { entries.tapLevel(day, axis, level) }

    /**
     * A detail that is being written. It is kept until it is added, also when the entry is closed meanwhile, and outside
     * this process too, since speaking opens another app, which can end it.
     */
    fun detail(id: EntryId): TextFieldState = details.getOrPut(id) {
        val key = "detail-${id.value}"
        TextFieldState(saved[key] ?: "").also { text ->
            viewModelScope.launch { snapshotFlow { text.text.toString() }.collect { saved[key] = it } }
        }
    }

    private val details = mutableMapOf<EntryId, TextFieldState>()

    /** Corrects the entry with the [detail], if there is any. When that can't be saved, the words come back. */
    fun addDetail(id: EntryId, onSaved: () -> Unit = {}) {
        val text = detail(id)
        val words = text.text.trim().toString()
        if (words.isEmpty()) return onSaved()
        // Cleared at once, so that a second tap can't send it twice.
        text.clearText()
        write(onFailed = { text.edit { insert(0, if (length > 0) "$words " else words) } }) {
            entries.correct(id, Change.Words(words))
            onSaved()
        }
    }

    fun retry(id: EntryId) = write { entries.retry(id) }

    fun delete(id: EntryId, onDeleted: () -> Unit) = write {
        entries.delete(id)
        onDeleted()
    }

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
}
