package app.ripple.ui.overview

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.GlucoseReading
import app.ripple.ui.hoursAndMinutes
import app.ripple.ui.parts.Lane
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.SectionTitle
import app.ripple.ui.parts.rememberChartMeasurer
import app.ripple.ui.parts.words

/** Where in the day everything happened. The list under it says what it was. */
@Composable
fun DayChart(day: DaySummary, readings: List<GlucoseReading>) {
    val measurer = rememberChartMeasurer()
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelSmall

    fun DrawScope.x(hour: Float) = size.width * hour.coerceIn(HOURS_OF_DAY) / HOURS_OF_DAY.endInclusive
    fun DrawScope.hours() = (0..24 step 6).forEach {
        drawLine(colors.outlineVariant, Offset(x(it * 1f), 0f), Offset(x(it * 1f), size.height))
    }

    RippleCard(padding = PaddingValues(12.dp)) {
        SectionTitle(stringResource(R.string.through_the_day), isFirst = true)
        Lane("", 16.dp) {
            (0..24 step 6).forEach { hour ->
                words(measurer.measure("%02d".format(hour % 24), small), x(hour * 1f), 0f, colors.onSurfaceVariant)
            }
        }
        if (day.sleep.isNotEmpty()) {
            val slept = day.sleep.map { it.asleep.hoursAndMinutes() }
            Lane(stringResource(R.string.sleep), 26.dp) {
                hours()
                day.sleep.forEachIndexed { index, night ->
                    val from = x(night.start.hourOf(day.day))
                    val to = x(night.end.hourOf(day.day))
                    val height = 14.dp.toPx()
                    drawRoundRect(
                        colors.tertiary,
                        Offset(from, center.y - height / 2),
                        Size(maxOf(to - from, 2.dp.toPx()), height),
                        CornerRadius(3.dp.toPx())
                    )
                    val label = measurer.measure(slept[index], small)
                    if (label.size.width + 10.dp.toPx() < to - from) {
                        val at = Offset(from + 5.dp.toPx(), center.y - label.size.height / 2f)
                        drawText(label, colors.onTertiary, at)
                    }
                }
            }
        }
        Lane(stringResource(R.string.food), 26.dp) {
            hours()
            day.meals.forEach {
                val at = Offset(x(it.hour), center.y)
                // On the card's own colour, so that two close ones stay apart.
                drawCircle(colors.surface, 6.dp.toPx(), at)
                drawCircle(colors.onSurface, 4.5.dp.toPx(), at, style = Stroke(1.4.dp.toPx()))
                drawCircle(colors.onSurface, 2.dp.toPx(), at)
            }
        }
        Lane(stringResource(R.string.gut), 26.dp) {
            hours()
            day.gut.forEach { tick(x(it.hour), it.what, colors.onSurface) }
            day.movements.forEach {
                movement(Offset(x(it.hour), center.y), it.what, 3.5.dp, colors.onSurfaceVariant)
            }
        }
        if (day.otherSymptoms.isNotEmpty()) {
            Lane(stringResource(R.string.other), 26.dp) {
                hours()
                day.otherSymptoms.forEach { tick(x(it.hour), it.what, colors.onSurface) }
            }
        }
        if (day.workouts.isNotEmpty()) {
            val lengths = day.workouts.map { stringResource(R.string.minutes, it.duration.toMinutes()) }
            Lane(stringResource(R.string.training), 26.dp) {
                hours()
                day.workouts.forEachIndexed { index, workout ->
                    val from = x(workout.start.hourOf(day.day))
                    val to = maxOf(x(workout.end.hourOf(day.day)), from + 3.dp.toPx())
                    val height = 14.dp.toPx()
                    drawRoundRect(
                        colors.onSurfaceVariant,
                        Offset(from, center.y - height / 2),
                        Size(to - from, height),
                        CornerRadius(3.dp.toPx())
                    )
                    // Only when alone, since two could run into each other. The list has them all.
                    if (lengths.size == 1) {
                        val label = measurer.measure(lengths[index], small)
                        val top = center.y - label.size.height / 2f
                        val left = from - label.size.width - 4.dp.toPx()
                        val at = if (left > 0) left else to + 4.dp.toPx()
                        drawText(label, colors.onSurfaceVariant, Offset(at, top))
                    }
                }
            }
        }
        if (readings.isNotEmpty()) {
            SectionTitle(stringResource(R.string.glucose), stringResource(R.string.mmol))
            val scale = glucoseScale(readings.map { it.mmol })
            val lines = stretches(readings)
            val inWords = day.glucose?.inWords().orEmpty()
            Box(Modifier.semantics { contentDescription = inWords }) {
                Lane("", 84.dp) {
                    hours()
                    glucoseTarget(scale, measurer, small, colors.primary.copy(alpha = 0.08f), colors.onSurfaceVariant)
                    lines.forEach { stretch ->
                        val points = stretch.map {
                            Offset(x(it.at.hourOf(day.day)), heightOf(it.mmol, scale))
                        }
                        val first = points.first()
                        if (points.size == 1) {
                            drawCircle(colors.primary, 1.5.dp.toPx(), first)
                        } else {
                            val line = Path()
                            line.moveTo(first.x, first.y)
                            points.drop(1).forEach { line.lineTo(it.x, it.y) }
                            drawPath(line, colors.primary, style = Stroke(1.7.dp.toPx(), join = StrokeJoin.Round))
                        }
                    }
                }
            }
        }
    }
}
