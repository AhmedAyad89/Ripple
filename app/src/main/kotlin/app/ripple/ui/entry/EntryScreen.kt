package app.ripple.ui.entry

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.core.Change
import app.ripple.core.Correction
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.Meal
import app.ripple.core.Reading
import app.ripple.core.ReadingStatus
import app.ripple.ui.Screen
import app.ripple.ui.clock
import app.ripple.ui.parts.ActionChip
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.PhotoThumb
import app.ripple.ui.parts.QuietButton
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.TagChip
import java.time.OffsetDateTime

/** Entry detail: everything about one entry, and every way to correct it. */
@Composable
fun EntryScreen(model: EntryViewModel, id: EntryId, onBack: () -> Unit) {
    val watched by remember(id) { model.watch(id) }.collectAsStateWithLifecycle(null)
    val unread by model.unread.collectAsStateWithLifecycle(Unread.Soon)
    var deleting by rememberSaveable { mutableStateOf(false) }
    val entry = watched ?: return
    val meal = entry.reading?.meal

    Screen(
        // Its own words have a card below, so here the reading's shorter title will do.
        title = meal?.name ?: entry.reading?.title ?: entry.title(),
        titleStyle = MaterialTheme.typography.headlineMedium,
        action = {
            if (meal != null) RenameAction(meal, onChange = { model.correct(id, it) })
            IconAction(R.drawable.ic_close, stringResource(R.string.close), onBack)
        }
    ) {
        TimeAndPlace(entry, model)
        when (val kind = entry.kind) {
            is EntryKind.Free -> FreeEntry(entry, kind, unread, model)
            else -> RippleCard { Text(entry.detail(unread).orEmpty(), style = MaterialTheme.typography.bodyMedium) }
        }
        QuietButton(
            stringResource(R.string.delete_entry),
            onClick = { deleting = true },
            Modifier.align(Alignment.CenterHorizontally)
        )
    }
    if (deleting) {
        DeleteDialog(
            onDelete = {
                deleting = false
                model.delete(id, onDeleted = onBack)
            },
            onDismiss = { deleting = false }
        )
    }
}

@Composable
private fun FreeEntry(entry: Entry, kind: EntryKind.Free, unread: Unread, model: EntryViewModel) {
    val onChange = { change: Change -> model.correct(entry.id, change) }
    if (kind.photos.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            kind.photos.forEach { PhotoThumb(model.photo(it), stringResource(R.string.photo), Modifier.size(200.dp)) }
        }
    }
    if (kind.text.isNotBlank()) {
        RippleCard {
            Label(stringResource(R.string.your_words), Modifier.padding(bottom = 4.dp))
            Text(kind.text.trim(), style = MaterialTheme.typography.titleMedium)
        }
    }
    if (entry.status != ReadingStatus.Ready) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(
                entry.detail(unread).orEmpty(),
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
            if (entry.status == ReadingStatus.Failed) {
                ActionChip(stringResource(R.string.try_again), onClick = { model.retry(entry.id) })
            }
        }
    }
    entry.reading?.let { Understood(entry, it, onChange) }
    val details = entry.corrections.filter { it.change is Change.Words }
    if (details.isNotEmpty()) AddedLater(details, model.now())
    val detail = rememberTextFieldState()
    DetailField(detail, onAdd = { model.addDetail(entry.id, detail) })
}

@Composable
private fun Understood(entry: Entry, reading: Reading, onChange: (Change) -> Unit) {
    RippleCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.understood), style = MaterialTheme.typography.titleLarge)
            reading.meal?.let {
                Ingredients(it, onChange)
                PortionControl(it, onChange)
                Tags(it)
            }
            if (reading.symptoms.isNotEmpty()) {
                Label(stringResource(R.string.symptoms))
                reading.symptoms.forEach {
                    Column {
                        Text(it.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            it.detail(entry.occurredAt),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (reading.meal == null && reading.symptoms.isEmpty()) {
                Text(
                    stringResource(R.string.understood_nothing),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** The tags of what was in it. They follow from the ingredients, so there is nothing to change here. */
@Composable
private fun Tags(meal: Meal) {
    val tags = meal.ingredients.filterNot { it.removed }.flatMap { it.tags.orEmpty() }.distinct()
    if (tags.isEmpty()) return
    var all by rememberSaveable { mutableStateOf(false) }
    val shown = if (all || tags.size <= FEW_TAGS + 1) tags else tags.take(FEW_TAGS)
    Label(stringResource(R.string.tags))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        shown.forEach { TagChip(it) }
        if (shown.size < tags.size) {
            ActionChip(stringResource(R.string.more_tags, tags.size - shown.size), onClick = { all = true })
        }
    }
}

private const val FEW_TAGS = 4

@Composable
private fun AddedLater(details: List<Correction>, now: OffsetDateTime) {
    RippleCard {
        Label(stringResource(R.string.added_later), Modifier.padding(bottom = 4.dp))
        details.forEach {
            val at = it.at.atOffset(now.offset)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(
                    (it.change as Change.Words).text,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    stringResource(R.string.day_and_time, at.dayFor(now), at.clock()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun DeleteDialog(onDelete: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { QuietButton(stringResource(R.string.delete), onDelete) },
        dismissButton = { QuietButton(stringResource(R.string.cancel), onDismiss) },
        title = { Text(stringResource(R.string.delete_entry_question), style = MaterialTheme.typography.titleLarge) },
        text = { Text(stringResource(R.string.delete_entry_detail), style = MaterialTheme.typography.bodyMedium) }
    )
}
