package app.ripple.ui.settings

import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.core.RippleDay
import app.ripple.data.RecordSummary
import app.ripple.imports.OldRecord
import app.ripple.ui.SayOnce
import app.ripple.ui.full
import app.ripple.ui.orSay
import app.ripple.ui.parts.CardOfRows
import app.ripple.ui.parts.QuietButton
import app.ripple.ui.parts.RippleCard
import java.time.ZoneId

/** Export and restore. */
@Composable
fun YourData(model: SettingsViewModel) {
    val context = LocalContext.current
    val files = context.contentResolver
    val lastExport by model.lastExport.collectAsStateWithLifecycle()
    val exportTo = rememberLauncherForActivityResult(CreateDocument(ZIP)) { to: Uri? ->
        if (to != null) {
            model.export(open = { files.openOutputStream(to, "wt") }, onFailed = {
                try {
                    DocumentsContract.deleteDocument(files, to)
                } catch (e: Exception) {
                    // Not every app that keeps files allows it. What is left can't be mistaken for a whole export.
                    Log.w("Export", "Could not delete a half-written export", e)
                }
            })
        }
    }
    val restoreFrom = rememberLauncherForActivityResult(OpenDocument()) { from: Uri? ->
        if (from != null) model.lookInto { files.openInputStream(from) }
    }
    val importFrom = rememberLauncherForActivityResult(OpenDocument()) { from: Uri? ->
        if (from != null) model.lookIntoOld { files.openInputStream(from) }
    }
    val busy = model.moving != null
    SayOnce(model.message, model::messageShown)

    RippleCard(padding = CardOfRows) {
        WeeklyBackupRow(model)
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        val last = lastExport?.let { stringResource(R.string.last_export, RippleDay(it).full()) }
        SettingRow(
            stringResource(R.string.export_all),
            if (model.moving == Moving.Out) {
                stringResource(R.string.exporting)
            } else {
                stringResource(R.string.export_all_detail, last ?: stringResource(R.string.never_exported))
            },
            onClick = { context.orSay(R.string.no_files) { exportTo.launch("ripple-${model.today()}.zip") } }
                .takeUnless { busy }
        )
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        SettingRow(
            stringResource(R.string.restore),
            stringResource(if (model.moving == Moving.In) R.string.restoring else R.string.restore_detail),
            // Some apps that keep files don't know a zip for what it is.
            onClick = { context.orSay(R.string.no_files) { restoreFrom.launch(arrayOf("*/*")) } }
                .takeUnless { busy }
        )
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        SettingRow(
            stringResource(R.string.old_import),
            stringResource(
                if (model.moving == Moving.FromOldRipple) R.string.old_importing else R.string.old_import_detail
            ),
            onClick = { context.orSay(R.string.no_files) { importFrom.launch(arrayOf("*/*")) } }
                .takeUnless { busy }
        )
    }
    model.oldRecord?.let { OldRecordDialog(it, onConfirm = model::bringOldOver, onDismiss = model::leaveOld) }
    model.found?.let { RestoreDialog(it, model.zone, onConfirm = model::restore, onDismiss = model::dontRestore) }
}

@Composable
private fun RestoreDialog(found: RecordSummary, zone: ZoneId, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val latest = found.latest?.atZone(zone)?.let { RippleDay.of(it.toOffsetDateTime()).full() }
    val holds = if (latest == null) {
        stringResource(R.string.restore_empty)
    } else {
        pluralStringResource(R.plurals.restore_holds, found.entries, found.entries, latest)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { QuietButton(stringResource(R.string.restore_confirm), onConfirm) },
        dismissButton = { QuietButton(stringResource(R.string.cancel), onDismiss) },
        title = { Text(stringResource(R.string.restore_question), style = MaterialTheme.typography.titleLarge) },
        text = { ScrollingText("$holds ${stringResource(R.string.restore_warning)}") }
    )
}

@Composable
private fun OldRecordDialog(old: OldRecord, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { QuietButton(stringResource(R.string.old_confirm), onConfirm) },
        dismissButton = { QuietButton(stringResource(R.string.cancel), onDismiss) },
        title = { Text(stringResource(R.string.old_question), style = MaterialTheme.typography.titleLarge) },
        text = {
            val holds = stringResource(R.string.old_holds, old.entries, old.sessions, old.readings)
            val toRead = if (old.toRead > 0) "\n\n" + stringResource(R.string.old_to_read, old.toRead) else ""
            ScrollingText(holds + toRead)
        }
    )
}

/** In a large font these texts are taller than a small phone. */
@Composable
private fun ScrollingText(text: String) =
    Text(text, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodyMedium)

private const val ZIP = "application/zip"
