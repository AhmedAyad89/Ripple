package app.ripple.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.claude.KeyState
import app.ripple.data.CallPurpose
import app.ripple.ui.Screen
import app.ripple.ui.parts.CardOfRows
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.PrimaryButton
import app.ripple.ui.parts.QuietButton
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.RippleSheet
import java.util.Locale

@Composable
fun SettingsScreen(model: SettingsViewModel, onBack: () -> Unit) {
    val key by model.key.collectAsStateWithLifecycle()
    val cost by remember(model) { model.costThisMonth() }.collectAsStateWithLifecycle(null)
    val coachLooks by model.coachLooks.collectAsStateWithLifecycle()
    val glucoseIsShared by model.glucoseIsShared.collectAsStateWithLifecycle()
    var editingKey by rememberSaveable { mutableStateOf(false) }

    Screen(
        stringResource(R.string.settings),
        action = { IconAction(R.drawable.ic_close, stringResource(R.string.close), onBack) }
    ) {
        RippleCard(padding = CardOfRows) {
            SettingRow(
                stringResource(R.string.api_key),
                stringResource(key.detail),
                stringResource(key.label),
                onClick = { editingKey = true }
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SettingRow(
                stringResource(R.string.cost_this_month),
                split(cost),
                cost?.let { dollars(it.values.sum()) }.orEmpty()
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SwitchRow(
                stringResource(R.string.share_glucose),
                stringResource(R.string.share_glucose_detail),
                glucoseIsShared,
                model::shareGlucose
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SwitchRow(
                stringResource(R.string.coach_looks),
                stringResource(R.string.coach_looks_detail),
                coachLooks,
                model::letCoachLook
            )
        }
        Connections(model)
        YourData(model)
        Text(
            stringResource(R.string.version, appVersion()),
            Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall
        )
    }
    if (editingKey) {
        KeySheet(
            hasKey = key != KeyState.Missing,
            onSave = model::setKey,
            onRemove = model::removeKey,
            onDismiss = { editingKey = false }
        )
    }
}

@Composable
internal fun SettingRow(title: String, detail: String, value: String = "", onClick: (() -> Unit)? = null) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(detail, color = muted, style = MaterialTheme.typography.bodySmall)
        }
        Text(value, color = muted, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun SwitchRow(title: String, detail: String, isOn: Boolean, onTurn: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(isOn, role = Role.Switch, onValueChange = onTurn)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(detail, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        // The whole row is the switch.
        Switch(isOn, onCheckedChange = null)
    }
}

@Composable
private fun KeySheet(hasKey: Boolean, onSave: (String) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    // Not saved with the screen's state, which would write the key down in the clear.
    val text = remember { TextFieldState() }
    RippleSheet(onDismiss) {
        Text(stringResource(R.string.api_key), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.api_key_help),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedSecureTextField(
            text,
            Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.api_key)) },
            shape = MaterialTheme.shapes.small
        )
        PrimaryButton(
            stringResource(R.string.save),
            onClick = {
                onSave(text.text.toString())
                onDismiss()
            },
            Modifier.fillMaxWidth(),
            enabled = text.text.isNotBlank()
        )
        if (hasKey) {
            QuietButton(
                stringResource(R.string.remove_key),
                onClick = {
                    onRemove()
                    onDismiss()
                },
                Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
}

/** As many lines while [cost] is not known yet, so that the switches below don't move from under a finger. */
@Composable
private fun split(cost: Map<CallPurpose, Long>?): String {
    fun of(vararg purposes: CallPurpose) = cost?.let { dollars(purposes.sumOf { cost[it] ?: 0 }) }.orEmpty()
    return stringResource(
        R.string.cost_this_month_detail,
        of(CallPurpose.Reading, CallPurpose.Tagging),
        of(CallPurpose.Conversation),
        of(CallPurpose.DailyLook, CallPurpose.WeeklyReview)
    )
}

private fun dollars(micros: Long): String =
    if (micros in 1..<10_000) "< $0.01" else "$%.2f".format(Locale.ROOT, micros / 1e6)

private val KeyState.label
    get() = when (this) {
        KeyState.Missing -> R.string.key_missing
        KeyState.Working -> R.string.key_set
        KeyState.Refused -> R.string.key_refused
        KeyState.OutOfCredit -> R.string.key_out_of_credit
    }

private val KeyState.detail
    get() = when (this) {
        KeyState.Missing -> R.string.key_missing_detail
        KeyState.Working -> R.string.key_set_detail
        KeyState.Refused -> R.string.key_refused_detail
        KeyState.OutOfCredit -> R.string.key_out_of_credit_detail
    }
