package app.ripple.ui.overview

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.Axis
import app.ripple.core.DayLevel
import app.ripple.core.Level
import app.ripple.core.RippleDay
import app.ripple.ui.LocalLevelColors
import app.ripple.ui.entry.label
import app.ripple.ui.hoursAndMinutes
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.shortMonth
import app.ripple.ui.spanOf
import java.time.Duration

/** Six months, with a column for each week. A tap on a column, or sliding to it, opens the week. */
@Composable
fun HalfYearCard(shown: Shown, picked: RippleDay?, onPick: (RippleDay?) -> Unit, onOpen: (RippleDay) -> Unit) {
    // The rest of this week has nothing to show yet.
    val weeks = shown.days.chunked(7) { week -> week.filter { it.day <= shown.today } }.filter { it.isNotEmpty() }
    RippleCard(padding = PaddingValues(12.dp)) {
        Box {
            Column {
                Months(shown.days)
                HowWeeksWent(weeks)
                LevelLegend(Modifier.padding(top = 6.dp))
                Sleep(shown)
                Training(weeks)
            }
            Columns(
                weeks.map { it.first().day },
                last = shown.today,
                picked,
                onPick,
                onOpen,
                inWords = { weeks[it].inWords(shown.today) },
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
    val unknown = MaterialTheme.colorScheme.outlineVariant
    Axis.entries.forEach { axis ->
        Lane(stringResource(axis.label), 48.dp) {
            val gap = 1.dp.toPx()
            val floor = size.height - 5.dp.toPx()
            val height = floor / 7 - gap
            val width = 7.dp.toPx()
            weeks.forEachIndexed { index, week ->
                week.map { it.levels[axis] }.sortedWith(BEST_FIRST).forEachIndexed { at, level ->
                    drawRoundRect(
                        when (level) {
                            null -> unknown
                            else -> colors.of(level.level).copy(alpha = if (level.isTapped) 1f else GUESS)
                        },
                        Offset(middleOf(index) - width / 2, floor - (at + 1) * (height + gap)),
                        Size(width, height),
                        CornerRadius(1.dp.toPx())
                    )
                }
            }
        }
    }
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
        var before: Offset? = null
        shown.days.chunked(7).forEachIndexed { index, week ->
            val at = week.meanSleep()?.let { Offset(middleOf(index), y(it)) }
            before?.let { from -> if (at != null) drawLine(colors.tertiary, from, at, 2.dp.toPx()) }
            // Alone, it would have no line to be seen by.
            if (at != null) drawCircle(colors.tertiary, 1.5.dp.toPx(), at)
            before = at
        }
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
        weeks.forEachIndexed { index, week ->
            val sessions = week.sumOf { it.workouts.size }
            if (sessions == 0) return@forEachIndexed
            val top = size.height - (size.height - roof) * week.trained() / most
            bar(middleOf(index), top, size.height, 7.dp, colors.onSurfaceVariant)
            val count = measurer.measure(sessions.toString(), small)
            words(count, middleOf(index), top - count.size.height, colors.onSurface)
        }
    }
}

private fun List<DaySummary>.trained() = sumOf { it.trained }

/** For a screen reader: "Week of 14 – 20 Dec, gut 4 fine, 2 meh, 1 unknown, …". */
@Composable
private fun List<DaySummary>.inWords(today: RippleDay): String {
    val first = first().day
    val sessions = sumOf { it.workouts.size }
    return listOfNotNull(
        stringResource(R.string.week_of, spanOf(first, first + 6, today)),
        *Axis.entries.map { axis ->
            val counts = groupingBy { it.levels[axis]?.level }.eachCount()
            // Nothing is said of an axis that no day has a level for.
            if (counts.keys == setOf(null)) return@map null
            val parts = (Level.entries + null).filter { it in counts }.map {
                "${counts[it]} ${stringResource(it?.label ?: R.string.level_unknown).lowercase()}"
            }
            "${stringResource(axis.label).lowercase()} ${parts.joinToString()}"
        }.toTypedArray(),
        meanSleep()?.let { stringResource(R.string.slept_average, it.hoursAndMinutes()) },
        if (sessions == 0) null else pluralStringResource(R.plurals.workouts, sessions, sessions)
    ).joinToString()
}

private val WEEKS = Zoom.HalfYear.days / 7

/** Fine, meh, bad, not known; what was tapped before what is guessed. */
private val BEST_FIRST = compareBy<DayLevel?>({ it == null }, { it?.level }, { it?.isTapped != true })

/** A guess is paler here, where there is no room for dashes. */
private const val GUESS = 0.45f

/** Sleep is drawn at least from and to these. */
private val SHORT = Duration.ofHours(5)
private val LONG = Duration.ofHours(9)
private const val TWO_HOURS = 120L
