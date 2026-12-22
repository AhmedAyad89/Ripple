package app.ripple.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ripple.R
import app.ripple.core.Axis
import app.ripple.core.DayLevel
import app.ripple.core.Level
import app.ripple.ui.inWords
import app.ripple.ui.label
import app.ripple.ui.parts.ActionChip
import app.ripple.ui.parts.LevelMark
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.SegmentedControl

/** Asks how today was, with the levels that were [tapped] so far. Tapping one again clears it. */
@Composable
fun LevelTaps(tapped: Map<Axis, Level>, onTap: (Axis, Level) -> Unit) {
    val levels = tapped.mapValues { DayLevel(it.value, isTapped = true) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    LevelsCard(stringResource(R.string.how_was_today)) {
        if (expanded) {
            Axis.entries.forEach { axis ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    AxisName(axis, Modifier.width(56.dp))
                    LevelChoice(levels[axis], onTap = { onTap(axis, it) })
                }
            }
        } else {
            LevelChoice(levels[Axis.Overall], onTap = { onTap(Axis.Overall, it) })
        }
        ActionChip(
            stringResource(if (expanded) R.string.show_less else R.string.gut_sleep_energy),
            onClick = { expanded = !expanded },
            icon = if (expanded) R.drawable.ic_collapse else R.drawable.ic_expand
        )
    }
}

/** How a day went on every axis, with the app's guesses. A tap beats a guess, and tapping again brings it back. */
@Composable
fun AllLevels(title: String, levels: Map<Axis, DayLevel>, onTap: (Axis, Level) -> Unit) = LevelsCard(title) {
    Axis.entries.forEach { axis ->
        val level = levels[axis]
        val inWords = level.inWords(axis)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.width(64.dp).clearAndSetSemantics { contentDescription = inWords }) {
                AxisName(axis)
                val from = when (level?.isTapped) {
                    true -> R.string.your_tap
                    false -> R.string.guess
                    null -> R.string.level_unknown
                }
                OneLine(
                    stringResource(from),
                    MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LevelChoice(level, onTap = { onTap(axis, it) })
        }
    }
}

@Composable
private fun LevelsCard(title: String, content: @Composable ColumnScope.() -> Unit) = RippleCard {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        content()
    }
}

@Composable
private fun AxisName(axis: Axis, modifier: Modifier = Modifier) =
    OneLine(stringResource(axis.label), MaterialTheme.typography.labelLarge, modifier)

/** A large font shrinks to stay beside the choices, rather than break inside a word. */
@Composable
private fun OneLine(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) =
    Text(
        text,
        modifier,
        color,
        autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = style.fontSize),
        softWrap = false,
        maxLines = 1,
        style = style
    )

@Composable
private fun LevelChoice(level: DayLevel?, onTap: (Level) -> Unit) {
    val guess = level?.takeIf { !it.isTapped }
    SegmentedControl(
        Level.entries,
        level?.takeIf { it.isTapped }?.level,
        onSelect = onTap,
        label = { stringResource(it.label) },
        guess = guess?.level,
        mark = { LevelMark(if (it == guess?.level) guess else DayLevel(it, isTapped = true)) }
    )
}
