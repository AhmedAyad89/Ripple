package app.ripple.ui.today

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.Level
import app.ripple.core.RippleDay
import app.ripple.data.Entries
import app.ripple.data.Photos
import app.ripple.ui.entry.Unread
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.io.InputStream
import java.time.Clock
import java.time.OffsetDateTime
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class TodayViewModel @Inject constructor(
    private val entries: Entries,
    private val photos: Photos,
    private val clock: Clock,
    unread: Flow<@JvmSuppressWildcards Unread>,
    private val saved: SavedStateHandle
) : ViewModel() {
    private val _day = MutableStateFlow(RippleDay.of(now()))
    val day: StateFlow<RippleDay> = _day.asStateFlow()

    /** Null until the first time they are loaded. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val all: StateFlow<List<Entry>?> = _day.flatMapLatest(entries::on)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The day's entries without the taps, which have their own place on this screen. */
    val list: Flow<List<Entry>?> = all.map { all -> all?.filterNot { it.kind is EntryKind.DayTap } }

    val levels: Flow<Map<Axis, Level>> = all.map { all ->
        all.orEmpty().map { it.kind }.filterIsInstance<EntryKind.DayTap>().associate { it.axis to it.level }
    }

    val unread: StateFlow<Unread> = unread.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Unread.Soon)

    // What is being written. It is kept outside this process too, since opening the camera can end it.

    val text = TextFieldState(saved[TEXT] ?: "")
    var photoNames by mutableStateOf<List<String>>(saved.get<ArrayList<String>>(PHOTOS).orEmpty())
        private set

    init {
        viewModelScope.launch { snapshotFlow { text.text.toString() }.collect { saved[TEXT] = it } }
    }

    /** Null means now. */
    var time by mutableStateOf(saved.get<String>(TIME)?.let(OffsetDateTime::parse))
        private set

    /** Photos that are still being copied, or an entry that is still being saved. */
    private var busy by mutableIntStateOf(0)

    val canSave get() = busy == 0 && (text.text.isNotBlank() || photoNames.isNotEmpty())

    val isEmpty get() = busy == 0 && text.text.isEmpty() && photoNames.isEmpty() && time == null

    fun now(): OffsetDateTime = OffsetDateTime.now(clock)

    /** Call when the screen comes back: it may be another day by now. */
    fun refresh() {
        _day.value = RippleDay.of(now())
    }

    /** Adds words that were spoken to the ones already there. */
    fun addWords(words: String) {
        val before = text.text.trimEnd()
        text.setTextAndPlaceCursorAtEnd(if (before.isEmpty()) words else "$before $words")
    }

    fun pickTime(time: OffsetDateTime?) {
        this.time = time
        saved[TIME] = time?.toString()
    }

    fun addPhotos(sources: List<() -> InputStream?>) = whileBusy {
        for (open in sources) {
            val name = withContext(Dispatchers.IO) { open() }?.let { photos.add(it) } ?: continue
            setPhotos(photoNames + name)
        }
    }

    fun removePhoto(name: String) {
        setPhotos(photoNames - name)
        photos.delete(name)
    }

    fun photo(name: String): File = photos.file(name)

    fun save() {
        if (!canSave) return
        whileBusy {
            entries.save(
                EntryKind.Free(text.text.trim().toString(), photoNames),
                time ?: now(),
                timeTapped =
                    time != null
            )
            text.clearText()
            setPhotos(emptyList())
            pickTime(null)
            refresh()
        }
    }

    /** The form to start the sheet with. */
    suspend fun usualForm(): BristolForm? = entries.usualBristolForm()

    fun saveBowelMovement(form: BristolForm, urgent: Boolean, time: OffsetDateTime?) = whileBusy {
        entries.save(EntryKind.BowelMovement(form, urgent), time ?: now(), timeTapped = time != null)
        refresh()
    }

    /** Sets a level for today, or clears it when it is the one already [chosen]. */
    fun tapLevel(axis: Axis, level: Level, chosen: Level?) = whileBusy {
        refresh()
        if (level == chosen) {
            entries.clearDayTap(axis, _day.value)
        } else {
            entries.save(EntryKind.DayTap(axis, level), now(), timeTapped = true)
        }
    }

    fun retry(id: EntryId) = whileBusy { entries.retry(id) }

    private fun setPhotos(names: List<String>) {
        photoNames = names
        saved[PHOTOS] = ArrayList(names)
    }

    /** Once begun, [job] is finished even if the screen is closed. */
    private fun whileBusy(job: suspend () -> Unit) {
        viewModelScope.launch {
            busy++
            withContext(NonCancellable) { job() }
            busy--
        }
    }

    private companion object {
        const val TEXT = "text"
        const val PHOTOS = "photos"
        const val TIME = "time"
    }
}
