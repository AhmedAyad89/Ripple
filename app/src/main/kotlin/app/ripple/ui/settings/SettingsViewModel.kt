package app.ripple.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ripple.R
import app.ripple.backup.Backup
import app.ripple.backup.Found
import app.ripple.claude.ApiKeys
import app.ripple.claude.ClaudeApi
import app.ripple.claude.KeyState
import app.ripple.data.AiCalls
import app.ripple.data.RecordSummary
import app.ripple.ui.finish
import app.ripple.work.CatchUp
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Moving { Out, In }

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val keys: ApiKeys,
    private val claude: ClaudeApi,
    private val calls: AiCalls,
    private val clock: Clock,
    private val catchUp: CatchUp,
    private val backup: Backup
) : ViewModel() {
    val key: StateFlow<KeyState> = keys.state

    /** What Claude has cost since the first of the month, in millionths of a dollar. */
    fun costThisMonth(): Flow<Long> =
        calls.costSince(LocalDate.now(clock).withDayOfMonth(1).atStartOfDay(clock.zone).toInstant())

    /** Keeps the key, asks Claude whether it works, and has whatever waited for it read. */
    fun setKey(key: String) {
        keys.set(key)
        viewModelScope.launch {
            claude.checkKey()
            if (keys.state.value == KeyState.Working) catchUp.wake()
        }
    }

    fun removeKey() = keys.set("")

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
        found = null
        move(Moving.In) {
            if (!finish { withContext(Dispatchers.IO) { backup.replace() } }) message = R.string.not_restored
        }
    }

    fun dontRestore() {
        found = null
        move(Moving.In) { withContext(Dispatchers.IO) { backup.forget() } }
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
