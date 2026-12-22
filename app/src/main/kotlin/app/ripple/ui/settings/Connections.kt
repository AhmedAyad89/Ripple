package app.ripple.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.core.RippleDay
import app.ripple.imports.HealthConnect
import app.ripple.ui.clock
import app.ripple.ui.orSay
import app.ripple.ui.parts.CardOfRows
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.spoken
import java.time.OffsetDateTime

/** What Ripple reads from other apps. */
@Composable
fun Connections(model: SettingsViewModel) {
    val context = LocalContext.current
    val garmin by model.garmin.collectAsStateWithLifecycle()
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        model.garminAsked()
    }
    // The user may have changed it in Health Connect meanwhile.
    LifecycleResumeEffect(model) {
        model.lookForGarmin()
        onPauseOrDispose {}
    }
    val now = garmin
    val glucoseIsOn by model.glucoseIsOn.collectAsStateWithLifecycle()
    RippleCard(padding = CardOfRows) {
        SettingRow(
            stringResource(R.string.garmin),
            when (now) {
                null -> stringResource(R.string.garmin_detail)

                Garmin.NotThere -> stringResource(R.string.garmin_not_there_detail)

                Garmin.NotConnected -> stringResource(R.string.garmin_needs)

                is Garmin.Connected -> now.lastRead?.let {
                    stringResource(R.string.garmin_read, it.spoken(model.now()))
                }
                    ?: stringResource(R.string.garmin_not_read)
            },
            when (now) {
                null -> ""
                Garmin.NotThere -> stringResource(R.string.garmin_not_there)
                Garmin.NotConnected -> stringResource(R.string.garmin_connect)
                is Garmin.Connected -> stringResource(R.string.garmin_connected)
            },
            onClick = when (now) {
                null, Garmin.NotThere -> null

                Garmin.NotConnected -> {
                    { context.orSay(R.string.garmin_not_there_detail) { ask.launch(HealthConnect.PERMISSIONS) } }
                }

                is Garmin.Connected -> {
                    {
                        context.orSay(R.string.garmin_not_there_detail) {
                            context.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
                        }
                    }
                }
            }
        )
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow(
            stringResource(R.string.glucose_sensor),
            stringResource(if (glucoseIsOn) R.string.glucose_sensor_on else R.string.glucose_sensor_off),
            glucoseIsOn,
            model::turnGlucose
        )
    }
}

@Composable
private fun OffsetDateTime.spoken(now: OffsetDateTime): String {
    val day = RippleDay.of(this)
    val today = RippleDay.of(now)
    return if (day == today) clock() else stringResource(R.string.day_and_time, day.spoken(today), clock())
}
