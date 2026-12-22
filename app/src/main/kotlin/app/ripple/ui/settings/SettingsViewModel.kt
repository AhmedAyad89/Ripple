package app.ripple.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ripple.claude.ApiKeys
import app.ripple.claude.ClaudeApi
import app.ripple.claude.KeyState
import app.ripple.data.AiCalls
import app.ripple.work.CatchUp
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val keys: ApiKeys,
    private val claude: ClaudeApi,
    private val calls: AiCalls,
    private val clock: Clock,
    private val catchUp: CatchUp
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
}
