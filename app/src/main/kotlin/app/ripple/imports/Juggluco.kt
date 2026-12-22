package app.ripple.imports

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import app.ripple.core.GlucoseReading
import app.ripple.data.Glucose
import dagger.hilt.android.AndroidEntryPoint
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Whether Ripple takes glucose from Juggluco, the app that reads the sensor. While it is off, the receiver is too, so
 * Juggluco doesn't even list Ripple. Android remembers which it is.
 */
class GlucoseSwitch(private val context: Context) {
    private val receiver = ComponentName(context, JugglucoReceiver::class.java)
    private val _isOn = MutableStateFlow(
        context.packageManager.getComponentEnabledSetting(receiver) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    )
    val isOn: StateFlow<Boolean> = _isOn.asStateFlow()

    fun turn(on: Boolean) {
        val state = if (on) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        context.packageManager.setComponentEnabledSetting(receiver, state, PackageManager.DONT_KILL_APP)
        _isOn.value = on
    }
}

/**
 * Juggluco sends every new reading to the apps that are ticked in its settings, under Exchange data, Glucodata
 * broadcast. It wakes Ripple when that is closed.
 */
@AndroidEntryPoint
class JugglucoReceiver : BroadcastReceiver() {
    @Inject lateinit var glucose: Glucose

    @Inject lateinit var clock: Clock

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != JUGGLUCO_ACTION) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                readingIn(intent.extras, clock)?.let { glucose.keep(listOf(it)) }
            } catch (e: Exception) {
                // One reading of many. It is not worth the app ending over, as when the phone is full, or when another
                // app sent something that can't be read here.
                Log.w("JugglucoReceiver", "Could not keep a reading", e)
            } finally {
                pending.finish()
            }
        }
    }
}

internal const val JUGGLUCO_ACTION = "glucodata.Minute"

/**
 * Any app can send this, and Android doesn't say which did. So a value no sensor gives is dropped, and so is one that
 * wasn't measured just now or in the last day.
 */
internal fun readingIn(extras: Bundle?, clock: Clock): GlucoseReading? {
    // Always mg/dL, whatever Juggluco itself shows.
    val mgdl = extras?.getInt("$JUGGLUCO_ACTION.mgdl") ?: return null
    val at = Instant.ofEpochMilli(extras.getLong("$JUGGLUCO_ACTION.Time"))
    val now = clock.instant()
    if (mgdl !in 20..600 || at < now - Duration.ofDays(1) || at > now + Duration.ofMinutes(2)) return null
    val sensor = extras.getString("$JUGGLUCO_ACTION.SerialNumber").orEmpty().trim().take(64)
    return GlucoseReading(at.atZone(clock.zone).toOffsetDateTime(), mgdl, sensor)
}
