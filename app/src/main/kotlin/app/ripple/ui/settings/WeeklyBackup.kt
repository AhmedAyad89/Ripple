package app.ripple.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.backup.BackupFolder
import app.ripple.core.RippleDay
import app.ripple.ui.full
import app.ripple.ui.orSay
import app.ripple.ui.parts.PrimaryButton
import app.ripple.ui.parts.QuietButton
import app.ripple.ui.parts.RippleSheet

/** The weekly backup: whether it is on, how it goes, and the sheet to change it. */
@Composable
fun WeeklyBackupRow(model: SettingsViewModel) {
    val context = LocalContext.current
    val folder by model.backupFolder.collectAsStateWithLifecycle()
    val isRunning by model.isBackingUp.collectAsStateWithLifecycle()
    var changing by rememberSaveable { mutableStateOf(false) }
    val choose = rememberLauncherForActivityResult(OpenDocumentTree()) { chosen: Uri? ->
        if (chosen != null) model.backUpTo(chosen)
    }
    SettingRow(
        stringResource(R.string.backup),
        if (isRunning) stringResource(R.string.backing_up) else folder.detail(),
        stringResource(if (folder == null) R.string.backup_off else R.string.backup_on),
        onClick = { changing = true }
    )
    if (changing) {
        BackupSheet(
            isOn = folder != null,
            onChoose = {
                changing = false
                context.orSay(R.string.no_files) { choose.launch(null) }
            },
            onTurnOff = {
                changing = false
                model.dontBackUp()
            },
            onDismiss = { changing = false }
        )
    }
}

@Composable
private fun BackupFolder?.detail(): String {
    if (this == null) return stringResource(R.string.backup_off_detail)
    val state = last?.let { stringResource(R.string.backup_last, RippleDay(it).full()) }
        ?: stringResource(R.string.backup_none)
    val where = stringResource(R.string.backup_folder, name, state)
    return if (failed) "$where ${stringResource(R.string.backup_failed)}" else where
}

@Composable
private fun BackupSheet(isOn: Boolean, onChoose: () -> Unit, onTurnOff: () -> Unit, onDismiss: () -> Unit) {
    RippleSheet(onDismiss) {
        Text(stringResource(R.string.backup), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.backup_help),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        PrimaryButton(
            stringResource(if (isOn) R.string.backup_choose_other else R.string.backup_choose),
            onChoose,
            Modifier.fillMaxWidth()
        )
        if (isOn) {
            QuietButton(
                stringResource(R.string.backup_turn_off),
                onTurnOff,
                Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}
