package app.ripple.ui.overview

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.Axis
import app.ripple.core.DayLevel
import app.ripple.core.Level
import app.ripple.ui.entry.label
import app.ripple.ui.parts.LevelMark

/** What the marks mean. */
@Composable
fun LevelLegend(
    modifier: Modifier = Modifier,
    levels: List<DayLevel?> = Level.entries.map { DayLevel(it, isTapped = true) } + null,
    mark: @Composable (DayLevel?) -> Unit = { LevelMark(it) }
) = FlowRow(
    modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    Arrangement.spacedBy(12.dp)
) {
    levels.forEach { level ->
        Row(Modifier, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            mark(level)
            Text(
                stringResource(if (level?.isTapped == false) R.string.guess else level.label),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** For a screen reader, which can't see whether it is a guess. */
@Composable
fun DayLevel?.inWords(axis: Axis): String = stringResource(
    if (this?.isTapped == false) R.string.level_guessed else R.string.level_tapped,
    stringResource(axis.label).lowercase(),
    stringResource(label).lowercase()
)

private val DayLevel?.label: Int
    @StringRes get() = this?.level?.label ?: R.string.level_unknown
