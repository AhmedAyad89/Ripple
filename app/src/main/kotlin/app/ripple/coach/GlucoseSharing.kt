package app.ripple.coach

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the coach is given glucose, and then only each day's lowest, highest and mean. On until the user says no. */
class GlucoseSharing(private val preferences: SharedPreferences) {
    private val _isOn = MutableStateFlow(preferences.getBoolean(KEY, true))
    val isOn: StateFlow<Boolean> = _isOn.asStateFlow()

    fun turn(on: Boolean) {
        preferences.edit { putBoolean(KEY, on) }
        _isOn.value = on
    }

    private companion object {
        const val KEY = "share_glucose"
    }
}
