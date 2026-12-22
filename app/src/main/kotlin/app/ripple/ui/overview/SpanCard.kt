package app.ripple.ui.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.Axis
import app.ripple.core.RippleDay
import app.ripple.core.Severity
import app.ripple.ui.LocalLevelColors
import app.ripple.ui.entry.label
import app.ripple.ui.full
import app.ripple.ui.hoursAndMinutes
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.levelMark
import app.ripple.ui.shortWeekday
import java.time.DayOfWeek
import java.time.Duration

/**
 * A week or a month, with a column for each day, so that what happened on a day stands under one another. A tap on a
 * column opens the day. So does sliding across them, which says through [onPick] which day the finger is on: it is then
 * [picked].
 */
@Composable
fun SpanCard(shown: Shown, picked: RippleDay?, onPick: (RippleDay?) -> Unit, onOpen: (RippleDay) -> Unit) {
    RippleCard(padding = PaddingValues(12.dp)) {
        Box {
            Column {
                Header(shown)
                Logged(shown.days)
                HowDaysWent(shown)
                Sleep(shown)
                Meals(shown.days)
                Gut(shown)
                if (shown.days.any { it.otherSymptoms.isNotEmpty() }) {
                    SectionTitle(stringResource(R.string.other_symptoms))
                    Ticks("", shown) { it.otherSymptoms }
                }
                Training(shown)
                if (shown.days.any { it.glucose != null }) Glucose(shown)
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                LevelLegend()
            }
            Days(shown, picked, onPick, onOpen, Modifier.matchParentSize().padding(start = LaneNames))
        }
    }
}

private val Shown.isWeek get() = zoom == Zoom.Week

/** The middle of the column of day [index]. */
private fun DrawScope.middle(index: Int, of: Int) = size.width * (index + 0.5f) / of

private inline fun DrawScope.eachDay(days: List<DaySummary>, draw: (x: Float, day: DaySummary) -> Unit) =
    days.forEachIndexed { index, day -> draw(middle(index, days.size), day) }

@Composable
private fun Header(shown: Shown) {
    val measurer = rememberChartMeasurer(cacheSize = 32)
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelSmall
    Lane("", if (shown.isWeek) 32.dp else 16.dp) {
        eachDay(shown.days) { x, (day) ->
            val number = measurer.measure(day.date.dayOfMonth.toString(), small)
            val color = if (day > shown.today) colors.onSurfaceVariant else colors.onSurface
            if (shown.isWeek) {
                words(measurer.measure(day.shortWeekday(), small), x, 0f, colors.onSurfaceVariant)
                words(number, x, 15.dp.toPx(), color)
            } else if (day.date.dayOfWeek == DayOfWeek.MONDAY) {
                words(number, x, 0f, color)
            }
        }
    }
}

/** Days to come have no marks at all. */
@Composable
private fun HowDaysWent(shown: Shown) {
    SectionTitle(stringResource(R.string.how_days_went), stringResource(R.string.dashed_is_a_guess))
    val levels = LocalLevelColors.current
    val unknown = MaterialTheme.colorScheme.outline
    Axis.entries.forEach { axis ->
        Lane(stringResource(axis.label), 22.dp) {
            // Narrower than a column, so that neighbours don't touch.
            val mark = minOf(if (shown.isWeek) 11.dp else 7.5.dp, (size.width / shown.days.size).toDp() - 1.dp)
            eachDay(shown.days) { x, day ->
                if (day.day <= shown.today) levelMark(day.levels[axis], Offset(x, center.y), mark, levels, unknown)
            }
        }
    }
}

/** Tells a day with only an unread entry or a note, or without symptoms, from one that nothing is known of. */
@Composable
private fun Logged(days: List<DaySummary>) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Lane(stringResource(R.string.logged), 16.dp) {
        eachDay(days) { x, day -> if (day.logged > 0) drawCircle(color, 2.dp.toPx(), Offset(x, center.y)) }
    }
}

@Composable
private fun Sleep(shown: Shown) {
    val nights = shown.days.mapNotNull { it.slept }
    val average = if (nights.isEmpty()) {
        null
    } else {
        val mean = nights.reduce(Duration::plus).dividedBy(nights.size.toLong())
        stringResource(R.string.sleep_average, mean.hoursAndMinutes())
    }
    SectionTitle(stringResource(R.string.sleep), average)
    val measurer = rememberChartMeasurer(cacheSize = 16)
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelSmall
    val usual = shown.usualSleep
    val usually = stringResource(R.string.sleep_usual)
    Lane("", 72.dp) {
        val room = if (shown.isWeek) 16.dp.toPx() else 0f
        val longest = maxOf(nights.maxOrNull() ?: Duration.ZERO, usual?.endInclusive ?: Duration.ZERO, FULL_NIGHT)
        fun y(slept: Duration) = size.height - (size.height - room) * slept.seconds / longest.seconds
        if (usual != null) {
            val top = y(usual.endInclusive)
            // At least a line, when all nights were the same.
            val height = maxOf(y(usual.start) - top, 2.dp.toPx())
            drawRect(colors.onSurface.copy(alpha = 0.1f), Offset(0f, top), Size(size.width, height))
            nameBeside(measurer.measure(usually, small), top + height / 2, colors.onSurfaceVariant)
        }
        eachDay(shown.days) { x, day ->
            val slept = day.slept ?: return@eachDay
            bar(x, y(slept), size.height, if (shown.isWeek) 16.dp else 5.dp, colors.tertiary)
            if (shown.isWeek) {
                val label = measurer.measure("%d:%02d".format(slept.toHours(), slept.toMinutes() % 60), small)
                words(label, x, y(slept) - label.size.height - 1.dp.toPx(), colors.onSurface)
            }
        }
    }
}

/** From morning at the top to night at the bottom, so that a late dinner hangs low. */
@Composable
private fun Meals(days: List<DaySummary>) {
    SectionTitle(stringResource(R.string.meals), stringResource(R.string.meals_note))
    val measurer = rememberChartMeasurer()
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelSmall
    Lane("", 64.dp) {
        fun y(hour: Float) = size.height * (hour - MEALS_FROM) / (HOURS_OF_DAY.endInclusive - MEALS_FROM)
        for (hour in listOf(6, 12, 18, 24)) {
            drawLine(colors.outlineVariant, Offset(0f, y(hour * 1f)), Offset(size.width, y(hour * 1f)))
            val label = measurer.measure("%02d".format(hour % 24), small)
            nameBeside(label, y(hour * 1f), colors.onSurfaceVariant)
        }
        val radius = minOf(3.dp.toPx(), size.width / days.size / 3)
        eachDay(days) { x, day ->
            day.meals.forEach { drawCircle(colors.onSurface, radius, Offset(x, y(maxOf(it.hour, MEALS_FROM)))) }
        }
    }
}

@Composable
private fun Gut(shown: Shown) {
    SectionTitle(stringResource(R.string.gut), stringResource(R.string.gut_note))
    Ticks(stringResource(R.string.symptoms_short), shown) { it.gut }
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    // One below the other in a month's narrow columns. The lane grows with the fullest day, so that none is left out.
    val perRow = if (shown.isWeek) 3 else 1
    val radius = if (shown.isWeek) 3.dp else 2.5.dp
    val step = radius * 2 + 2.dp
    val rows = shown.days.maxOf { (it.movements.size + perRow - 1) / perRow }
    Lane(stringResource(R.string.movements), maxOf(24.dp, step * rows + 2.dp)) {
        eachDay(shown.days) { x, day ->
            day.movements.zip(placesAround(day.movements.size, perRow)) { movement, place ->
                movement(Offset(x, center.y) + place * step.toPx(), movement.what, radius, color)
            }
        }
    }
}

/** In a week a day's five strongest fit, and in a month only the strongest. */
private val Shown.ticksThatFit get() = if (isWeek) 5 else 1

/** Whether a day has more symptoms than are drawn, which the line under the card then says. */
val Shown.leavesSymptomsOut: Boolean
    get() = days.any { maxOf(it.gut.size, it.otherSymptoms.size) > ticksThatFit }

@Composable
private fun Ticks(name: String, shown: Shown, of: (DaySummary) -> List<Moment<Severity>>) {
    val color = MaterialTheme.colorScheme.onSurface
    Lane(name, 20.dp) {
        eachDay(shown.days) { x, day ->
            val all = of(day).map { it.what }
            val fitting = all.sortedByDescending { it.strength }.take(shown.ticksThatFit).toMutableList()
            // Those that fit, in the order they came.
            val drawn = all.filter { fitting.remove(it) }
            drawn.forEachIndexed { index, severity ->
                tick(x + (index - (drawn.size - 1) / 2f) * 6.dp.toPx(), severity, color)
            }
        }
    }
}

@Composable
private fun Training(shown: Shown) {
    val sessions = shown.days.sumOf { it.workouts.size }
    val note = if (sessions == 0) {
        null
    } else {
        pluralStringResource(R.plurals.workouts, sessions, sessions) + ", " + stringResource(R.string.training_note)
    }
    SectionTitle(stringResource(R.string.training), note)
    val measurer = rememberChartMeasurer(cacheSize = 16)
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelSmall
    Lane(stringResource(R.string.workouts), 48.dp) {
        val floor = if (shown.isWeek) size.height - 16.dp.toPx() else size.height
        val roof = 8.dp.toPx()
        val longest = maxOf(shown.days.maxOf { it.trained }, AN_HOUR)
        eachDay(shown.days) { x, day ->
            if (day.workouts.isEmpty()) return@eachDay
            val top = floor - (floor - roof) * day.trained / longest
            bar(x, top, floor, if (shown.isWeek) 16.dp else 5.dp, colors.onSurfaceVariant)
            if (shown.isWeek) {
                words(measurer.measure(day.trained.toString(), small), x, floor + 2.dp.toPx(), colors.onSurface)
            }
            if (day.workouts.any { it.start.hourOf(day.day) >= LATE }) {
                drawCircle(colors.onSurface, 2.dp.toPx(), Offset(x, top - 5.dp.toPx()))
            }
        }
    }
}

/** A bar from the lowest to the highest reading, and a line through the means, which breaks where a day is missing. */
@Composable
private fun Glucose(shown: Shown) {
    SectionTitle(stringResource(R.string.glucose), stringResource(R.string.glucose_note))
    val measurer = rememberChartMeasurer()
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelSmall
    val scale = glucoseScale(shown.days.mapNotNull { it.glucose }.flatMap { listOf(it.lowest, it.highest) })
    Lane("", 60.dp) {
        glucoseTarget(scale, measurer, small, colors.primary.copy(alpha = 0.08f), colors.onSurfaceVariant)
        val width = if (shown.isWeek) 8.dp else 5.dp
        eachDay(shown.days) { x, day ->
            val glucose = day.glucose ?: return@eachDay
            val top = heightOf(glucose.highest, scale)
            bar(x, top, maxOf(heightOf(glucose.lowest, scale), top + 1), width, colors.primary.copy(alpha = 0.25f))
        }
        var before: Offset? = null
        shown.days.forEachIndexed { index, day ->
            val at = day.glucose?.let { Offset(middle(index, shown.days.size), heightOf(it.mean, scale)) }
            before?.let { from -> if (at != null) drawLine(colors.primary, from, at, 1.6.dp.toPx()) }
            if (at != null) drawCircle(colors.primary, if (shown.isWeek) 2.5.dp.toPx() else 1.5.dp.toPx(), at)
            before = at
        }
    }
}

private val DaySummary.trained get() = workouts.sumOf { it.duration.toMinutes() }

/** Lies over the whole card and takes the taps. Days to come can't be opened. */
@Composable
private fun Days(
    shown: Shown,
    picked: RippleDay?,
    onPick: (RippleDay?) -> Unit,
    onOpen: (RippleDay) -> Unit,
    modifier: Modifier
) {
    val open by rememberUpdatedState(onOpen)
    val pick by rememberUpdatedState(onPick)
    val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    Row(
        modifier.pointerInput(shown.first, shown.last, shown.today) {
            fun dayAt(x: Float): RippleDay {
                val index = (x / size.width * shown.days.size).toInt().coerceIn(shown.days.indices)
                return minOf(shown.days[index].day, shown.today)
            }
            // Kept here too, since the finger can lift before [picked] has come round.
            var under = shown.today
            fun slideTo(x: Float) {
                under = dayAt(x)
                pick(under)
            }
            detectHorizontalDragGestures(
                onDragStart = { slideTo(it.x) },
                onDragCancel = { pick(null) },
                onDragEnd = {
                    pick(null)
                    open(under)
                },
                onHorizontalDrag = { change, _ ->
                    change.consume()
                    slideTo(change.position.x)
                }
            )
        }
    ) {
        shown.days.forEach { day ->
            val inWords = day.inWords(shown.today)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(ColumnShape)
                    .then(if (day.day == picked) Modifier.background(highlight) else Modifier)
                    .clickable(enabled = day.day <= shown.today) { onOpen(day.day) }
                    .semantics { contentDescription = inWords }
            )
        }
    }
}

/** For a screen reader, which sees nothing of the drawing. */
@Composable
private fun DaySummary.inWords(today: RippleDay): String {
    @Composable
    fun count(plural: Int, count: Int) = if (count == 0) null else pluralStringResource(plural, count, count)
    return listOfNotNull(
        day.full(),
        // Of a day to come they aren't drawn either.
        *Axis.entries.map { axis -> levels[axis]?.takeIf { day <= today }?.inWords(axis) }.toTypedArray(),
        count(R.plurals.entries, logged) ?: stringResource(R.string.none_logged).takeIf { day <= today },
        slept?.let { stringResource(R.string.slept, it.hoursAndMinutes()) },
        count(R.plurals.meals, meals.size),
        count(R.plurals.symptoms, gut.size + otherSymptoms.size),
        count(R.plurals.movements, movements.size),
        count(R.plurals.workouts, workouts.size),
        glucose?.inWords()
    ).joinToString()
}

private val ColumnShape = RoundedCornerShape(6.dp)

/** The bars reach at least this far up, so that a week of short nights looks short. */
private val FULL_NIGHT = Duration.ofHours(8)
private const val AN_HOUR = 60L

/** Hours from midnight. */
private const val LATE = 20f

/** Hardly anyone eats earlier. What was is drawn at the top. */
private const val MEALS_FROM = 4f
