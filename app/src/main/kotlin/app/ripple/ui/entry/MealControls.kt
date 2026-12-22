package app.ripple.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.EntryKind
import app.ripple.core.Meal
import app.ripple.core.Portion
import app.ripple.core.TimeFrom
import app.ripple.ui.label
import app.ripple.ui.parts.ActionChip
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.IngredientChip
import app.ripple.ui.parts.SegmentedControl

// The quick taps, shared by the check sheet and Entry detail.

/** When it was and, for a meal, whether it was eaten out. */
@Composable
fun TimeAndPlace(entry: Entry, model: EntryViewModel) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val meal = entry.reading?.meal
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // A day tap belongs to its day. It is cleared or set again on Today or on Overview's day instead.
        if (entry.kind !is EntryKind.DayTap) {
            ActionChip(
                stringResource(R.string.day_and_time, entry.occurredAt.dayFor(model.now()), entry.time()),
                onClick = { picking = true },
                icon = R.drawable.ic_time,
                guess = entry.timeFrom == TimeFrom.Words
            )
        }
        if (meal != null) {
            ActionChip(
                stringResource(R.string.eaten_out),
                onClick = { model.correct(entry.id, Change.SetEatenOut(!meal.eatenOut)) },
                icon = if (meal.eatenOut) R.drawable.ic_check else null,
                on = meal.eatenOut
            )
        }
    }
    if (picking) {
        TimeDialog(
            start = entry.occurredAt,
            around = entry.occurredAt,
            now = model.now(),
            onPick = {
                model.correct(entry.id, Change.Time(it))
                picking = false
            },
            onDismiss = { picking = false }
        )
    }
}

@Composable
fun RenameAction(meal: Meal, onChange: (Change) -> Unit) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    IconAction(R.drawable.ic_edit, stringResource(R.string.rename), onClick = { renaming = true })
    if (renaming) {
        NameDialog(
            stringResource(R.string.rename),
            start = meal.name,
            onDone = {
                onChange(Change.Rename(it))
                renaming = false
            },
            onDismiss = { renaming = false }
        )
    }
}

@Composable
fun Ingredients(meal: Meal, onChange: (Change) -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(stringResource(R.string.ingredients))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            meal.ingredients.forEach {
                IngredientChip(
                    it,
                    onHas = { onChange(Change.HasIngredient(it.name, it.food)) },
                    onRemove = { onChange(Change.RemoveIngredient(it.name, it.food)) }
                )
            }
            ActionChip(stringResource(R.string.add), onClick = { adding = true }, icon = R.drawable.ic_add)
        }
        if (meal.leftOut.isNotEmpty()) {
            Text(
                stringResource(R.string.left_out, meal.leftOut.joinToString()),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
    if (adding) {
        NameDialog(
            stringResource(R.string.add_ingredient),
            start = "",
            onDone = {
                onChange(Change.HasIngredient(it))
                adding = false
            },
            onDismiss = { adding = false }
        )
    }
}

/** Tapping the portion that is chosen takes it back. */
@Composable
fun PortionControl(meal: Meal, onChange: (Change) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(stringResource(R.string.portion))
        SegmentedControl(
            Portion.entries,
            meal.portion,
            onSelect = { portion -> onChange(Change.SetPortion(portion.takeIf { it != meal.portion })) },
            label = { stringResource(it.label) }
        )
    }
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.labelMedium
)
