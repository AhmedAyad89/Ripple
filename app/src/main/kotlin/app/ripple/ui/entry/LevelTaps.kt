package app.ripple.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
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
import app.ripple.core.Axis
import app.ripple.core.Level
import app.ripple.ui.parts.ActionChip
import app.ripple.ui.parts.LevelMark
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.SegmentedControl

/** Asks how a day was, with the [levels] that were tapped so far. Tapping one again clears it. */
@Composable
fun LevelTaps(title: String, levels: Map<Axis, Level>, onTap: (Axis, Level) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val axes = if (expanded) Axis.entries else listOf(Axis.Overall)
    RippleCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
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
