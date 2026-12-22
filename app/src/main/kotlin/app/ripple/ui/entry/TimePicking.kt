package app.ripple.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.RippleDay
import app.ripple.ui.clock
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.QuietButton
import app.ripple.ui.spoken
import java.time.LocalTime
import java.time.OffsetDateTime

/**
 * Asks at what time something happened, starting from [start], on the day of [around]. It can't be in the future: a time
 * that has yet to come is taken to be the day before's. The dialog says which day it is, with arrows to another.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(
    start: OffsetDateTime,
    around: OffsetDateTime,
    now: OffsetDateTime,
    onPick: (OffsetDateTime) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberTimePickerState(start.hour, start.minute, is24Hour = true)
    var near by rememberSaveable { mutableStateOf(around) }
    val picked = RippleDay.timeNear(near, LocalTime.of(state.hour, state.minute), now.toInstant())
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { QuietButton(stringResource(R.string.set_time), onClick = { onPick(picked) }) },
        dismissButton = { QuietButton(stringResource(R.string.cancel), onClick = onDismiss) },
        title = { Text(stringResource(R.string.when_was_it), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                TimePicker(state)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconAction(
                        R.drawable.ic_back,
                        stringResource(R.string.day_before),
                        onClick = { near = picked.minusDays(1) }
                    )
                    Text(
                        stringResource(R.string.day_and_time, picked.dayFor(now), picked.clock()),
                        style = MaterialTheme.typography.labelLarge
                    )
                    IconAction(
                        R.drawable.ic_forward,
                        stringResource(R.string.day_after),
                        onClick = { near = picked.plusDays(1) },
                        enabled = !picked.plusDays(1).isAfter(now)
                    )
                }
            }
        }
    )
}

/** The calendar day in words, since the hours before 02:00 would be confusing under the name of the day before. */
@Composable
fun OffsetDateTime.dayFor(now: OffsetDateTime): String = RippleDay(toLocalDate()).spoken(RippleDay(now.toLocalDate()))
