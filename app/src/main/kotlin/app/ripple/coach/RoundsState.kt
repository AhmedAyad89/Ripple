package app.ripple.coach

import android.content.SharedPreferences
import androidx.core.content.edit
import app.ripple.core.RippleDay
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the coach looks by itself, which it does until the user says no, and how far it has come with that. */
class RoundsState(private val preferences: SharedPreferences) {
    private val _isOn = MutableStateFlow(preferences.getBoolean(ON, true))
    val isOn: StateFlow<Boolean> = _isOn.asStateFlow()

    fun turn(on: Boolean) {
        preferences.edit { putBoolean(ON, on) }
        _isOn.value = on
    }

    /** The day of the last daily look. It has seen what was before that day. */
    var looked: RippleDay? by Day("looked")

    /** The Monday of the last week it looked back on. */
    var reviewed: RippleDay? by Day("reviewed")

    /** How often [round] was begun. Only the last one that was tried is remembered. */
    fun tries(round: String): Int = if (preferences.getString(ROUND, null) == round) preferences.getInt(TRIES, 0) else 0

    /** Written at once, since Android may stop the job at any time. */
    fun setTries(round: String, tries: Int) = preferences.edit(commit = true) {
        putString(ROUND, round)
        putInt(TRIES, tries)
    }

    private inner class Day(private val key: String) {
        operator fun getValue(from: Any?, property: Any?): RippleDay? =
            preferences.getString(key, null)?.let { RippleDay(LocalDate.parse(it)) }

        operator fun setValue(from: Any?, property: Any?, day: RippleDay?) =
            preferences.edit(commit = true) { putString(key, day?.toString()) }
    }

    private companion object {
        const val ON = "looks_by_itself"
        const val ROUND = "round"
        const val TRIES = "round_tries"
    }
}
