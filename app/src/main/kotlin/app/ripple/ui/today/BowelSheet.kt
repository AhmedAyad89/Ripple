package app.ripple.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.BristolForm
import app.ripple.ui.parts.ActionChip
import app.ripple.ui.parts.PrimaryButton
import app.ripple.ui.parts.RippleSheet
import java.time.OffsetDateTime

/** Logs a bowel movement in two taps: the usual form is picked already. */
@Composable
fun BowelSheet(model: TodayViewModel, onDismiss: () -> Unit) {
    var form by rememberSaveable { mutableStateOf<Int?>(null) }
    var urgent by rememberSaveable { mutableStateOf(false) }
    var time by rememberSaveable { mutableStateOf<OffsetDateTime?>(null) }
    LaunchedEffect(Unit) { if (form == null) form = model.usualForm()?.value }

    RippleSheet(onDismiss) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(stringResource(R.string.bowel_movement), style = MaterialTheme.typography.titleLarge)
            WhenChip(time, model::now, onPick = { time = it })
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(6.dp)) {
            (1..7).forEach { FormButton(it, selected = it == form, onClick = { form = it }, Modifier.weight(1f)) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            listOf(R.string.bristol_hard, R.string.bristol_smooth, R.string.bristol_loose).forEach {
                Text(
                    stringResource(it),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(
                form?.let { stringArrayResource(R.array.bristol_forms)[it - 1] }.orEmpty(),
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
            ActionChip(stringResource(R.string.urgent), onClick = { urgent = !urgent }, on = urgent)
        }
        PrimaryButton(
            stringResource(R.string.save),
            onClick = {
                form?.let { model.saveBowelMovement(BristolForm(it), urgent, time, onSaved = onDismiss) }
            },
            Modifier.fillMaxWidth(),
            enabled = form != null && !model.isBusy
        )
    }
}

@Composable
private fun FormButton(form: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected,
        onClick,
        modifier.height(48.dp).semantics { role = Role.RadioButton },
        shape = MaterialTheme.shapes.small,
        color = if (selected) colors.primary else colors.surfaceVariant,
        contentColor = if (selected) colors.onPrimary else colors.onSurface
    ) {
        Box(contentAlignment = Alignment.Center) { Text("$form", style = MaterialTheme.typography.labelLarge) }
    }
}
