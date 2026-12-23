package app.ripple.ui.today

import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.backup.BackupFolder
import app.ripple.core.EntryId
import app.ripple.core.RippleDay
import app.ripple.ui.SayOnce
import app.ripple.ui.Screen
import app.ripple.ui.entry.EntryList
import app.ripple.ui.entry.EntryViewModel
import app.ripple.ui.entry.LevelTaps
import app.ripple.ui.full
import app.ripple.ui.parts.CardOfRows
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.savedTo
import app.ripple.ui.settings.SettingRow
import app.ripple.ui.weekday

@Composable
fun TodayScreen(model: TodayViewModel, entry: EntryViewModel, onOpen: (EntryId) -> Unit, onOpenSettings: () -> Unit) {
    LifecycleResumeEffect(model) {
        model.refresh()
        onPauseOrDispose { model.stopWaiting() }
    }
    val day by model.day.collectAsStateWithLifecycle()
    SayOnce(model.problem, model::problemShown)
    SayWhereTheyWent(model)
    val entries by model.list.collectAsStateWithLifecycle(null)
    val levels by model.levels.collectAsStateWithLifecycle(emptyMap())
    val unread by entry.unread.collectAsStateWithLifecycle()
    val lateBackup by model.lateBackup.collectAsStateWithLifecycle(null)
    var addingBowelMovement by rememberSaveable { mutableStateOf(false) }

    Screen(
        title = stringResource(R.string.tab_today),
        subtitle = day.weekday(),
        action = {
            IconAction(
                R.drawable.ic_profile,
                stringResource(R.string.settings),
                onOpenSettings,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    ) {
        Composer(model, onBowelMovement = {
            model.stopWaiting()
            addingBowelMovement = true
        })
        LevelTaps(levels, onTap = model::tapLevel)
        lateBackup?.let { LateBackup(it, onOpenSettings) }
        entries?.let {
            if (it.isEmpty()) NothingYet() else EntryList(it, unread, onOpen, onRetry = entry::retry)
        }
    }
    if (addingBowelMovement) BowelSheet(model, onDismiss = { addingBowelMovement = false })
    model.checking?.let { CheckSheet(entry, it, onDismiss = model::doneChecking) }
}

@Composable
private fun SayWhereTheyWent(model: TodayViewModel) {
    val context = LocalContext.current
    val gone = model.gone
    LaunchedEffect(gone) {
        if (gone.isEmpty()) return@LaunchedEffect
        val today = RippleDay.of(model.now())
        model.otherDaysOf(gone).forEach {
            Toast.makeText(context, context.savedTo(it, today), Toast.LENGTH_LONG).show()
        }
        model.goneSaid(gone)
    }
}

/** Says it here because Settings is seldom open, and calmly, because nothing is lost yet. */
@Composable
private fun LateBackup(folder: BackupFolder, onOpenSettings: () -> Unit) {
    RippleCard(padding = CardOfRows) {
        SettingRow(
            folder.last?.let { stringResource(R.string.backup_late, RippleDay(it).full()) }
                ?: stringResource(R.string.backup_late_never),
            stringResource(R.string.backup_late_detail),
            onClick = onOpenSettings
        )
    }
}

@Composable
private fun NothingYet() {
    RippleCard {
        Text(stringResource(R.string.nothing_today), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.nothing_today_detail),
            Modifier.padding(top = 4.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
