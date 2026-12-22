package app.ripple.ui.overview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import app.ripple.R
import app.ripple.core.Axis
import app.ripple.core.DayLevel
import app.ripple.core.Level
import app.ripple.core.RippleDay
import app.ripple.data.Trial
import app.ripple.ui.LevelColors
import app.ripple.ui.LocalLevelColors
import app.ripple.ui.hoursAndMinutes
import app.ripple.ui.label
import app.ripple.ui.parts.Lane
import app.ripple.ui.parts.LaneNames
import app.ripple.ui.parts.LevelLegend
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.SectionTitle
import app.ripple.ui.parts.bar
import app.ripple.ui.parts.nameBeside
import app.ripple.ui.parts.rememberChartMeasurer
import app.ripple.ui.parts.words
import app.ripple.ui.shortMonth
import app.ripple.ui.spanOf
import java.time.Duration

/** Six months, with a column for each week. A tap on a column picks its week. */
@Composable
fun HalfYearCard(shown: Shown, picked: RippleDay?, onPick: (RippleDay) -> Unit) {
    // The rest of this week has nothing to show yet.
    val weeks = shown.days.chunked(7) { week -> week.filter { it.day <= shown.today } }.filter { it.isNotEmpty() }
    RippleCard(padding = PaddingValues(12.dp)) {
        Box {
            Column {
                Months(shown.days)
                TrialLanes(shown)
                HowWeeksWent(weeks)
                LevelLegend(Modifier.padding(top = 6.dp), Blocks) { level ->
                    val colors = LocalLevelColors.current
                    val unknown = MaterialTheme.colorScheme.outline
                    Canvas(Modifier.size(7.dp, 5.dp)) { levelBlock(level, Offset.Zero, size, colors, unknown) }
                }
                Sleep(shown)
                Training(weeks)
            }
            Columns(
                weeks.map { it.first().day },
                last = shown.today,
                picked,
                canMark = true,
                onPick,
                inWords = { weeks[it].inWords(shown.today, shown.trials) },
                Modifier.matchParentSize().padding(start = LaneNames)
            )
        }
    }
}

/** Every drawing has room for whole weeks. */
private fun DrawScope.middleOf(week: Int) = size.width * (week + 0.5f) / WEEKS

/** Names each month at the week it begins in. */
@Composable
private fun Months(days: List<DaySummary>) {
    val measurer = rememberChartMeasurer()
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.labelSmall
    Lane("", 16.dp) {
        days.forEachIndexed { index, (day) ->
            if (day.date.dayOfMonth != 1) return@forEachIndexed
            val name = measurer.measure(day.shortMonth(), small)
            // The first and the last may stand too close to the edge.
            val room = name.size.width / 2f
            words(name, middleOf(index / 7).coerceIn(room, size.width - room), 0f, color)
        }
    }
}

/** A week is a stack of its days, the fine ones at the bottom and those that are not known on top. */
@Composable
private fun HowWeeksWent(weeks: List<List<DaySummary>>) {
    SectionTitle(stringResource(R.string.how_weeks_went), stringResource(R.string.how_weeks_went_note))
    val colors = LocalLevelColors.current
    val unknown = MaterialTheme.colorScheme.outline
    Axis.entries.forEach { axis ->
        Lane(stringResource(axis.label), 48.dp) {
            val gap = 1.dp.toPx()
            val floor = size.height - 5.dp.toPx()
            val height = floor / 7 - gap
            val width = 7.dp.toPx()
            weeks.forEachIndexed { index, week ->
                week.map { it.levels[axis] }.sortedWith(BEST_FIRST).forEachIndexed { at, level ->
                    val corner = Offset(middleOf(index) - width / 2, floor - (at + 1) * (height + gap))
                    levelBlock(level, corner, Size(width, height), colors, unknown)
                }
            }
        }
    }
}

/** One day of a week. One that is not known is only an outline, so that it can't pass for a guess. */
fun DrawScope.levelBlock(level: DayLevel?, at: Offset, size: Size, colors: LevelColors, unknown: Color) {
    val corner = CornerRadius(1.dp.toPx())
    if (level != null) {
        val color = colors.of(level.level).copy(alpha = if (level.isTapped) 1f else GUESS)
        return drawRoundRect(color, at, size, corner)
    }
    val line = 0.8.dp.toPx()
    val dashes = PathEffect.dashPathEffect(floatArrayOf(1.5.dp.toPx(), 1.dp.toPx()))
    drawRoundRect(
        unknown,
        at + Offset(line / 2, line / 2),
        Size(size.width - line, size.height - line),
        corner,
        Stroke(line, pathEffect = dashes)
    )
}

/** A dot for each night, and a line through the means of the weeks, which breaks where a week has none. */
@Composable
private fun Sleep(shown: Shown) {
    val nights = shown.days.mapNotNull { it.slept }
    SectionTitle(stringResource(R.string.sleep), stringResource(R.string.sleep_half_year_note))
    val measurer = rememberChartMeasurer()
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelSmall
    val hours = listOf(5, 7, 9).associateWith { stringResource(R.string.hours, it) }
    Lane("", 84.dp) {
        val shortest = minOf(nights.minOrNull() ?: SHORT, SHORT).seconds.toFloat()
        val longest = maxOf(nights.maxOrNull() ?: LONG, LONG).seconds.toFloat()
        // Room for a dot at either end.
        val margin = 3.dp.toPx()
        fun y(slept: Duration) = margin + (size.height - 2 * margin) * (longest - slept.seconds) / (longest - shortest)
        hours.forEach { (hour, name) ->
            val at = y(Duration.ofHours(hour.toLong()))
            drawLine(colors.outlineVariant, Offset(0f, at), Offset(size.width, at))
            nameBeside(measurer.measure(name, small), at, colors.onSurfaceVariant)
        }
        shown.days.forEachIndexed { index, day ->
            val x = size.width * (index + 0.5f) / shown.days.size
            day.slept?.let { drawCircle(colors.tertiary.copy(alpha = 0.45f), 1.5.dp.toPx(), Offset(x, y(it))) }
        }
        val means = shown.days.chunked(7).mapIndexed { index, week ->
            week.meanSleep()?.let { Offset(middleOf(index), y(it)) }
        }
        means.joined().forEach { (from, to) -> drawLine(colors.tertiary, from, to, 2.dp.toPx()) }
        // Alone, one would have no line to be seen by.
        means.filterNotNull().forEach { drawCircle(colors.tertiary, 1.5.dp.toPx(), it) }
    }
}

@Composable
private fun Training(weeks: List<List<DaySummary>>) {
    SectionTitle(stringResource(R.string.training), stringResource(R.string.training_half_year_note))
    val measurer = rememberChartMeasurer(cacheSize = 16)
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelSmall
    val most = maxOf(weeks.maxOf { it.trained() }, TWO_HOURS)
    val mostInWords = stringResource(R.string.minutes, most)
    Lane("", 64.dp) {
        val roof = 16.dp.toPx()
        nameBeside(measurer.measure(mostInWords, small), roof, colors.onSurfaceVariant)
        drawLine(colors.outlineVariant, Offset(0f, roof), Offset(size.width, roof))
        var before = Rect.Zero
        weeks.forEachIndexed { index, week ->
            val sessions = week.sumOf { it.workouts.size }
            if (sessions == 0) return@forEachIndexed
            val top = size.height - (size.height - roof) * week.trained() / most
            bar(middleOf(index), top, size.height, 7.dp, colors.onSurfaceVariant)
            val count = measurer.measure(sessions.toString(), small)
            val place = Rect(
                Offset(middleOf(index) - count.size.width / 2f, top - count.size.height),
                count.size.toSize()
            )
            // Two digits are wider than a week. A number that would touch the one before it is left out. Digits have a
            // little room around them, which may overlap.
            if (place.deflate(0.5.dp.toPx()).overlaps(before)) return@forEachIndexed
            drawText(count, colors.onSurface, place.topLeft)
            before = place
        }
    }
}

private fun List<DaySummary>.trained() = sumOf { it.trained }

/** For a screen reader: "Week of 14 – 20 Dec, gut 4 fine, 2 meh, 1 unknown, 3 of them guesses, …". */
@Composable
private fun List<DaySummary>.inWords(today: RippleDay, trials: List<Trial>): String {
    val first = first().day
    val sessions = sumOf { it.workouts.size }
    val known = listOfNotNull(
        *Axis.entries.map { axis ->
            val counts = groupingBy { it.levels[axis]?.level }.eachCount()
            // Nothing is said of an axis that no day has a level for.
            if (counts.keys == setOf(null)) return@map null
            val parts = (Level.entries + null).filter { it in counts }.map {
                "${counts[it]} ${stringResource(it?.label ?: R.string.level_unknown).lowercase()}"
            }
            val guesses = count { it.levels[axis]?.isTapped == false }
            val guessed = if (guesses == 0) null else pluralStringResource(R.plurals.guesses, guesses, guesses)
            "${stringResource(axis.label).lowercase()} ${(parts + listOfNotNull(guessed)).joinToString()}"
        }.toTypedArray(),
        meanSleep()?.let { stringResource(R.string.slept_average, it.hoursAndMinutes()) },
        if (sessions == 0) null else pluralStringResource(R.plurals.workouts, sessions, sessions),
        *trials.namesOn(first, last().day, today)
    ).ifEmpty { listOf(stringResource(R.string.nothing_known)) }
    return (listOf(stringResource(R.string.week_of, spanOf(first, first + 6, today))) + known).joinToString()
}

private val WEEKS = Zoom.HalfYear.days / 7

/** What the legend explains: each level, a guess, and a day that is not known. */
private val Blocks = Level.entries.map { DayLevel(it, isTapped = true) } + DayLevel(Level.Fine, isTapped = false) + null

/** Fine, meh, bad, not known; what was tapped before what is guessed. */
private val BEST_FIRST = compareBy<DayLevel?>({ it == null }, { it?.level }, { it?.isTapped != true })

/** A guess is paler here, where there is no room for dashes. */
private const val GUESS = 0.45f

/** Sleep is drawn at least from and to these. */
private val SHORT = Duration.ofHours(5)
private val LONG = Duration.ofHours(9)
private const val TWO_HOURS = 120L
