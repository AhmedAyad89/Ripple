package app.ripple.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.core.Change
import app.ripple.core.EntryId
import app.ripple.core.ReadingStatus
import app.ripple.ui.entry.DetailField
import app.ripple.ui.entry.EntryViewModel
import app.ripple.ui.entry.Ingredients
import app.ripple.ui.entry.PortionControl
import app.ripple.ui.entry.RenameAction
import app.ripple.ui.entry.TimeAndPlace
import app.ripple.ui.entry.Unread
import app.ripple.ui.entry.title
import app.ripple.ui.parts.PrimaryButton
import app.ripple.ui.parts.RippleSheet

/** A meal that was just read, to look over and correct. It is saved already, so closing this loses nothing. */
@Composable
fun CheckSheet(model: EntryViewModel, id: EntryId, onDismiss: () -> Unit) {
    val entry by remember(id) { model.watch(id) }.collectAsStateWithLifecycle(null)
    val unread by model.unread.collectAsStateWithLifecycle(Unread.Soon)
    val detail = model.detail(id)
    val shown = entry ?: return
    val meal = shown.reading?.meal
    if (meal == null && detail.text.isEmpty()) {
        // A correction in words may turn out to leave no meal. Then there is nothing left to check here.
        LaunchedEffect(id) { onDismiss() }
        return
    }
    val onChange = { change: Change -> model.correct(id, change) }

    RippleSheet(onDismiss) {
        Text(
            stringResource(if (shown.status == ReadingStatus.Pending) unread.text else R.string.check_while_fresh),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelMedium
        )
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(meal?.name ?: shown.title(), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
            if (meal != null) RenameAction(meal, onChange)
        }
        TimeAndPlace(shown, model)
        if (meal != null) {
            Ingredients(meal, onChange)
            PortionControl(meal, onChange)
        }
        DetailField(detail, onAdd = { model.addDetail(id) })
        PrimaryButton(
            stringResource(if (detail.text.isBlank()) R.string.looks_right else R.string.save),
            onClick = { model.addDetail(id, onSaved = onDismiss) },
            Modifier.fillMaxWidth()
        )
        Text(
            stringResource(R.string.already_saved),
            Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
