package app.ripple.ui.overview

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.RippleDay
import app.ripple.data.Trial
import app.ripple.ui.parts.Lane
import app.ripple.ui.parts.SectionTitle
import app.ripple.ui.parts.rememberChartMeasurer

/** A line for each trial over the days it ran, with its name above. One that goes on beyond the edge has no round end. */
@Composable
fun TrialLanes(shown: Shown, isFirst: Boolean = false) {
    if (shown.trials.isEmpty()) return
    SectionTitle(stringResource(R.string.trials), isFirst = isFirst)
    val measurer = rememberChartMeasurer()
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelSmall
    shown.trials.forEach { trial ->
        Lane("", 24.dp) {
            fun edge(day: RippleDay) = size.width * (trial.dayNumber(day) - 1 - offset(trial, shown)) / shown.days.size
            val left = edge(trial.first)
            val right = edge((trial.last ?: shown.today) + 1)
            val height = 5.dp.toPx()
            clipRect {
                drawRoundRect(
                    colors.primary,
                    Offset(left, size.height - height - 2.dp.toPx()),
                    Size(right - left, height),
                    CornerRadius(height / 2)
                )
            }
            val name = measurer.measure(
                trial.what,
                small,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                constraints = Constraints(maxWidth = size.width.toInt())
            )
            // Beside a short line near the right edge there is no room for a long name, so that it moves in.
            drawText(name, colors.onSurface, Offset(minOf(maxOf(left, 0f), size.width - name.size.width), 0f))
        }
    }
}

/** How many days the span begins after the [trial], or less than 0 before it. */
private fun offset(trial: Trial, shown: Shown) = trial.dayNumber(shown.first) - 1

/** For a screen reader: the trials that ran from [first] to [last]. */
@Composable
fun List<Trial>.namesOn(first: RippleDay, last: RippleDay, today: RippleDay): Array<String> =
    filter { it.isIn(first, last, today) }.map { stringResource(R.string.trial_named, it.what) }.toTypedArray()
