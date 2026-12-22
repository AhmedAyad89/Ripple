package app.ripple.ui.today

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.core.Axis
import app.ripple.core.EntryId
import app.ripple.core.Level
import app.ripple.core.RippleDay
import app.ripple.ui.SayOnce
import app.ripple.ui.Screen
import app.ripple.ui.entry.EntryList
import app.ripple.ui.entry.EntryViewModel
import app.ripple.ui.entry.label
import app.ripple.ui.parts.ActionChip
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.LevelMark
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.SegmentedControl
import app.ripple.ui.savedTo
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
        HowWasToday(levels, onTap = { axis, level -> model.tapLevel(axis, level) })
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

@Composable
private fun HowWasToday(levels: Map<Axis, Level>, onTap: (Axis, Level) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val axes = if (expanded) Axis.entries else listOf(Axis.Overall)
    RippleCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.how_was_today), style = MaterialTheme.typography.labelLarge)
            axes.forEach { axis ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    if (expanded) {
                        Text(
                            stringResource(axis.label),
                            Modifier.width(56.dp),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    SegmentedControl(
                        Level.entries,
                        levels[axis],
                        onSelect = { onTap(axis, it) },
                        label = { stringResource(it.label) },
                        mark = { LevelMark(it) }
                    )
                }
            }
            ActionChip(
                stringResource(if (expanded) R.string.show_less else R.string.gut_sleep_energy),
                onClick = { expanded = !expanded },
                icon = if (expanded) R.drawable.ic_collapse else R.drawable.ic_expand
            )
        }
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
