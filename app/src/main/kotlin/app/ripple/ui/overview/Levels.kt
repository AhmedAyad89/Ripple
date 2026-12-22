package app.ripple.ui.overview

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.Axis
import app.ripple.core.DayLevel
import app.ripple.core.Level
import app.ripple.ui.entry.label
import app.ripple.ui.parts.LevelMark
import app.ripple.ui.parts.RippleCard

/** How one day went. */
@Composable
fun LevelsCard(levels: Map<Axis, DayLevel>) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    RippleCard {
        // In pairs, so that they stand two by two where four don't fit. A pair has room for "Unknown" twice, so that
        // every day looks the same.
        val pairWidth = 44.dp + 128.dp * LocalDensity.current.fontScale
        FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Axis.entries.chunked(2).forEach { pair ->
                Row(Modifier.weight(1f).widthIn(min = pairWidth)) {
                    pair.forEach { axis ->
                        val level = levels[axis]
                        val inWords = level.inWords(axis)
                        Column(
                            Modifier.weight(1f).padding(end = 6.dp)
                                .clearAndSetSemantics { contentDescription = inWords }
                        ) {
                            Text(stringResource(axis.label), color = colors.onSurfaceVariant, style = type.bodySmall)
                            Row(Modifier, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                                LevelMark(level, size = 11.dp)
                                Text(stringResource(level.label), style = type.labelLarge)
                            }
                        }
                    }
                }
            }
        }
        if (levels.values.any { !it.isTapped }) {
            Text(
                stringResource(R.string.dashed_is_a_guess),
                Modifier.padding(top = 6.dp),
                color = colors.onSurfaceVariant,
                style = type.bodySmall
            )
        }
    }
}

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
