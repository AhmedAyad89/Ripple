package app.ripple.coach

import android.content.SharedPreferences
import androidx.core.content.edit
import app.ripple.core.RippleDay
import app.ripple.data.CallPurpose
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

    /** How often a [purpose] was begun for [day], which for a review is the Monday of its week. */
    fun tries(purpose: CallPurpose, day: RippleDay): Int = count("$purpose", day)

    fun setTries(purpose: CallPurpose, day: RippleDay, tries: Int) = setCount("$purpose", day, tries)

    /** How often on [day] a look was put off for entries that had yet to be read. */
    fun waits(day: RippleDay): Int = count(WAITING, day)

    fun setWaits(day: RippleDay, waits: Int) = setCount(WAITING, day, waits)

    private fun count(what: String, day: RippleDay): Int =
        if (preferences.getString("$what day", null) == "$day") preferences.getInt("$what tries", 0) else 0

    /** Written at once, since Android may stop the job at any time. Only the last day of each is kept. */
    private fun setCount(what: String, day: RippleDay, count: Int) = preferences.edit(commit = true) {
        putString("$what day", "$day")
        putInt("$what tries", count)
    }

    private inner class Day(private val key: String) {
        operator fun getValue(from: Any?, property: Any?): RippleDay? =
            preferences.getString(key, null)?.let { RippleDay(LocalDate.parse(it)) }

        operator fun setValue(from: Any?, property: Any?, day: RippleDay?) =
            preferences.edit(commit = true) { putString(key, day?.toString()) }
    }

    private companion object {
        const val ON = "looks_by_itself"
        const val WAITING = "waiting"
    }
}
