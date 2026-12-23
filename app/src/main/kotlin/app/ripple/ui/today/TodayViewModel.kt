package app.ripple.ui.today

import androidx.annotation.StringRes
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ripple.R
import app.ripple.backup.BackupFolder
import app.ripple.backup.WeeklyBackup
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.Level
import app.ripple.core.ReadingStatus
import app.ripple.core.RippleDay
import app.ripple.core.tappedLevels
import app.ripple.data.Entries
import app.ripple.data.Photos
import app.ripple.ui.finish
import app.ripple.ui.parts.addWords
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class TodayViewModel @Inject constructor(
    private val entries: Entries,
    private val photos: Photos,
    weekly: WeeklyBackup,
    private val clock: Clock,
    private val saved: SavedStateHandle
) : ViewModel() {
    private val _day = MutableStateFlow(RippleDay.of(now()))
    val day: StateFlow<RippleDay> = _day.asStateFlow()

    /** Null until the first time they are loaded. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val all: StateFlow<List<Entry>?> = _day
        .flatMapLatest { day -> entries.on(day).onEach { noticeGone(day, it.map(Entry::id)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The day's entries without the taps, which have their own place on this screen. */
    val list: Flow<List<Entry>?> = all.map { all -> all?.filterNot { it.kind is EntryKind.DayTap } }

    val levels: Flow<Map<Axis, Level>> = all.map { it.orEmpty().tappedLevels() }

    /** The weekly backup, if it is late. */
    val lateBackup: Flow<BackupFolder?> =
        combine(weekly.folder, _day) { folder, _ -> folder?.takeIf { it.isLate(LocalDate.now(clock)) } }

    /**
     * Entries that were saved to another day, or have left the list since. The screen says where they went, or they
     * would look lost.
     */
    var gone by mutableStateOf<List<EntryId>>(emptyList())
        private set
    private var lastOn: Pair<RippleDay, List<EntryId>>? = null

    private fun noticeGone(day: RippleDay, ids: List<EntryId>) {
        val before = lastOn?.takeIf { it.first == day }?.second.orEmpty()
        lastOn = day to ids
        gone = gone + (before - ids.toSet())
    }

    /** The other days [ids] are on by now. One that was deleted is on none, and one may have come back to today. */
    suspend fun otherDaysOf(ids: List<EntryId>): List<RippleDay> {
        val today = RippleDay.of(now())
        return ids.mapNotNull { entries.watch(it).first()?.day }.filter { it != today }.distinct()
    }

    fun goneSaid(ids: List<EntryId>) {
        gone = gone - ids.toSet()
    }

    /** A meal that was just saved and read, to be looked over while it is fresh. */
    var checking by mutableStateOf<EntryId?>(null)
        private set
    private var waiting: Job? = null

    /** The cursor is in the input. */
    var writing by mutableStateOf(false)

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
    val isBusy get() = busy > 0

    private var saving = false

    /** What went wrong just now, to be said once. */
    @get:StringRes
    var problem by mutableStateOf<Int?>(null)
        private set

    val canSave get() = !isBusy && (text.text.isNotBlank() || photoNames.isNotEmpty())

    val isEmpty get() = !isBusy && text.text.isEmpty() && photoNames.isEmpty() && time == null

    fun now(): OffsetDateTime = OffsetDateTime.now(clock)

    /** Call when the screen comes back: it may be another day by now. */
    fun refresh() {
        _day.value = RippleDay.of(now())
    }

    /** Adds words that were spoken to the ones already there. */
    fun addWords(words: String) = text.addWords(words)

    fun pickTime(time: OffsetDateTime?) {
        this.time = time
        saved[TIME] = time?.toString()
    }

    fun addPhotos(sources: List<PhotoSource>) = whileBusy {
        for (source in sources) {
            val name = photos.add(source.open)
            if (name == null) {
                problem = R.string.photo_not_added
            } else {
                setPhotos(photoNames + name)
                source.onKept()
            }
        }
    }

    fun removePhoto(name: String) {
        // While an entry is being saved, its photos are no longer the draft's.
        if (saving) return
        setPhotos(photoNames - name)
        // Nor are they after it: a tap can come too late, and Android can bring back a draft from before the save.
        viewModelScope.launch { finish { if (!entries.hasPhoto(name)) photos.delete(name) } }
    }

    fun photo(name: String): File = photos.file(name)

    /** Saves the draft and clears it. What was added while it was being saved stays, for a next one. */
    fun save() {
        if (!canSave) return
        val words = text.text.toString()
        val names = photoNames
        val at = time
        val id = CompletableDeferred<EntryId>()
        saving = true
        checkWhenRead(id)
        whileBusy(onEnd = {
            saving = false
            // Nothing to wait for if it was not saved.
            id.cancel()
        }) {
            val occurredAt = at ?: now()
            val saved = entries.save(EntryKind.Free(words.trim(), names), occurredAt, timeTapped = at != null)
            id.complete(saved)
            val more = text.text.toString().removePrefix(words).trimStart()
            text.clearText()
            text.addWords(more)
            setPhotos(photoNames - names.toSet())
            if (time == at) pickTime(null)
            refresh()
            if (RippleDay.of(occurredAt) != _day.value) gone = gone + saved
        }
    }

    /** Waits from the moment of saving, so that [stopWaiting] works before the entry has its [saved] id too. */
    private fun checkWhenRead(saved: Deferred<EntryId>) {
        waiting?.cancel()
        waiting = viewModelScope.launch {
            val id = saved.await()
            val entry = entries.watch(id).first { it?.status != ReadingStatus.Pending }
            val isMeal = entry?.status == ReadingStatus.Ready && entry.reading?.meal != null
            if (isMeal && isEmpty && !writing) checking = id
        }
    }

    /** The user moved on, so the last entry's reading should not interrupt. */
    fun stopWaiting() {
        waiting?.cancel()
    }

    fun doneChecking() {
        checking = null
    }

    /** The form to start the sheet with. */
    suspend fun usualForm(): BristolForm? = entries.usualBristolForm()

    /** [onSaved] is not called when it could not be saved, so that nothing has to be entered again. */
    fun saveBowelMovement(form: BristolForm, urgent: Boolean, time: OffsetDateTime?, onSaved: () -> Unit) = whileBusy {
        val occurredAt = time ?: now()
        val saved = entries.save(EntryKind.BowelMovement(form, urgent), occurredAt, timeTapped = time != null)
        refresh()
        if (RippleDay.of(occurredAt) != _day.value) gone = gone + saved
        onSaved()
    }

    /** Sets a level for today, or clears it when it is the one already chosen. */
    fun tapLevel(axis: Axis, level: Level) = whileBusy {
        refresh()
        // Asked for the day it is now, since the levels on the screen may still be yesterday's.
        entries.tapLevel(_day.value, axis, level)
    }

    fun problemShown() {
        problem = null
    }

    private fun setPhotos(names: List<String>) {
        photoNames = names
        saved[PHOTOS] = ArrayList(names)
    }

    private fun whileBusy(onEnd: () -> Unit = {}, job: suspend () -> Unit) {
        viewModelScope.launch {
            busy++
            if (!finish(job)) problem = R.string.not_saved
            busy--
            onEnd()
        }
    }

    private companion object {
        const val TEXT = "text"
        const val PHOTOS = "photos"
        const val TIME = "time"
    }
}
