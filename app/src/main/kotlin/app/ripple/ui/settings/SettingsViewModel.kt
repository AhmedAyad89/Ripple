package app.ripple.ui.settings

import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ripple.R
import app.ripple.backup.Backup
import app.ripple.backup.BackupFolder
import app.ripple.backup.Found
import app.ripple.backup.WeeklyBackup
import app.ripple.claude.ApiKeys
import app.ripple.claude.ClaudeApi
import app.ripple.claude.KeyState
import app.ripple.coach.GlucoseSharing
import app.ripple.coach.RoundsState
import app.ripple.data.AiCalls
import app.ripple.data.CallPurpose
import app.ripple.data.HealthEvents
import app.ripple.data.RecordSummary
import app.ripple.imports.GlucoseSwitch
import app.ripple.imports.HealthSource
import app.ripple.imports.OldRecord
import app.ripple.imports.OldRipple
import app.ripple.ui.finish
import app.ripple.work.Answering
import app.ripple.work.BackupJob
import app.ripple.work.CatchUp
import app.ripple.work.ImportJobs
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Moving { Out, In, FromOldRipple }

/** Where the import from Garmin stands, which goes through Health Connect. */
sealed interface Garmin {
    /** This phone has no Health Connect, or none that Ripple can use. */
    data object NotThere : Garmin

    /** Something Ripple needs to read is not allowed. */
    data object NotConnected : Garmin

    /** [lastRead] is null until everything has been read once. */
    data class Connected(val lastRead: OffsetDateTime?) : Garmin
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val keys: ApiKeys,
    private val claude: ClaudeApi,
    private val calls: AiCalls,
    private val clock: Clock,
    private val catchUp: CatchUp,
    private val answering: Answering,
    private val backup: Backup,
    private val weekly: WeeklyBackup,
    private val backups: BackupJob,
    private val health: HealthSource,
    private val imports: ImportJobs,
    healthEvents: HealthEvents,
    private val glucose: GlucoseSwitch,
    private val sharing: GlucoseSharing,
    private val rounds: RoundsState,
    private val oldRipple: OldRipple
) : ViewModel() {
    val key: StateFlow<KeyState> = keys.state

    /** What Claude has cost since the first of the month, in millionths of a dollar. */
    fun costThisMonth(): Flow<Map<CallPurpose, Long>> =
        calls.costSince(LocalDate.now(clock).withDayOfMonth(1).atStartOfDay(clock.zone).toInstant())

    /** Keeps the key, asks Claude whether it works, and has whatever waited for it done. */
    fun setKey(key: String) {
        keys.set(key)
        viewModelScope.launch {
            claude.checkKey()
            if (keys.state.value == KeyState.Working) {
                catchUp.wake()
                answering.wake()
            }
        }
    }

    fun removeKey() = keys.set("")

    val glucoseIsOn: StateFlow<Boolean> = glucose.isOn

    fun turnGlucose(on: Boolean) = glucose.turn(on)

    val glucoseIsShared: StateFlow<Boolean> = sharing.isOn

    fun shareGlucose(on: Boolean) = sharing.turn(on)

    val coachLooks: StateFlow<Boolean> = rounds.isOn

    fun letCoachLook(on: Boolean) = rounds.turn(on)

    private val allowed = MutableStateFlow<Garmin?>(null)

    /** Null until it is known. */
    val garmin: StateFlow<Garmin?> = combine(allowed, healthEvents.sync) { allowed, sync ->
        if (allowed is Garmin.Connected) {
            Garmin.Connected(sync?.at?.atZone(clock.zone)?.toOffsetDateTime())
        } else {
            allowed
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun now(): OffsetDateTime = OffsetDateTime.now(clock)

    val zone: ZoneId get() = clock.zone

    fun lookForGarmin() {
        viewModelScope.launch { allowed.value = look() }
    }

    /** Call when the user has answered what Ripple may read. */
    fun garminAsked() {
        viewModelScope.launch {
            val now = look()
            allowed.value = now
            if (now is Garmin.Connected) imports.wake() else message = R.string.garmin_not_allowed
        }
    }

    private suspend fun look(): Garmin = try {
        when {
            !health.isThere -> Garmin.NotThere
            health.readable() == null -> Garmin.NotConnected
            else -> Garmin.Connected(lastRead = null)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Health Connect is another app, which can fail in any way it likes.
        Log.w("Settings", "Could not ask Health Connect", e)
        Garmin.NotConnected
    }

    /** Null while there is no weekly backup. */
    val backupFolder: StateFlow<BackupFolder?> = weekly.folder

    val isBackingUp: StateFlow<Boolean> = weekly.isRunning

    /** Makes a backup in [folder] at once, and then every week. */
    fun backUpTo(folder: Uri) {
        viewModelScope.launch {
            if (finish { weekly.use(folder) }) backups.wake() else message = R.string.backup_folder_refused
        }
    }

    fun dontBackUp() {
        viewModelScope.launch { finish { weekly.turnOff() } }
    }

    val lastExport: StateFlow<LocalDate?> = backup.lastExport

    fun today(): LocalDate = LocalDate.now(clock)

    /** An export or a restore that is under way. Another one waits its turn, so that none is dropped. */
    var moving by mutableStateOf<Moving?>(null)
        private set

    /** An export that was looked into, for the user to say whether it may replace everything. */
    var found by mutableStateOf<RecordSummary?>(null)
        private set

    /** What came of it, to be said once. */
    @get:StringRes
    var message by mutableStateOf<Int?>(null)
        private set

    fun messageShown() {
        message = null
    }

    /** [onFailed] is for clearing away what was half written. A file that was not even opened is left as it was. */
    fun export(open: () -> OutputStream?, onFailed: () -> Unit) = move(Moving.Out) {
        var opened = false
        if (finish { backup.export { open().also { opened = it != null } } }) {
            message = R.string.exported
        } else {
            message = R.string.not_exported
            if (opened) withContext(Dispatchers.IO) { onFailed() }
        }
    }

    fun lookInto(open: () -> InputStream?) {
        // At once, so that what is confirmed is always what was shown.
        found = null
        move(Moving.In) {
            when (val result = backup.look(open)) {
                is Found.Export -> found = result.holds
                Found.TooNew -> message = R.string.restore_too_new
                Found.Unusable -> message = R.string.restore_unusable
            }
        }
    }

    fun restore() {
        val shown = found ?: return
        found = null
        move(Moving.In) {
            if (!finish { backup.replace(shown) }) message = R.string.not_restored
        }
    }

    fun dontRestore() {
        val shown = found ?: return
        found = null
        move(Moving.In) { backup.forget(shown) }
    }

    /** An export of old Ripple that was looked into, for the user to say whether to bring it over. */
    var oldRecord by mutableStateOf<OldRecord?>(null)
        private set

    fun lookIntoOld(open: () -> InputStream?) {
        oldRecord = null
        move(Moving.FromOldRipple) {
            oldRecord = oldRipple.look(open)
            if (oldRecord == null) message = R.string.old_unusable
        }
    }

    fun bringOldOver() {
        // Confirmed twice, and the first time is enough.
        val shown = oldRecord ?: return
        oldRecord = null
        move(Moving.FromOldRipple) {
            val done = finish {
                try {
                    oldRipple.bringOver(shown)
                } finally {
                    // Also when it broke off, for what did come over.
                    catchUp.wake()
                }
            }
            message = if (done) R.string.old_imported else R.string.old_not_imported
        }
    }

    fun leaveOld() {
        val shown = oldRecord ?: return
        oldRecord = null
        move(Moving.FromOldRipple) { oldRipple.forget(shown) }
    }

    private val oneByOne = Mutex()

    private fun move(what: Moving, job: suspend () -> Unit) {
        viewModelScope.launch {
            oneByOne.withLock {
                moving = what
                job()
                moving = null
            }
        }
    }
}
