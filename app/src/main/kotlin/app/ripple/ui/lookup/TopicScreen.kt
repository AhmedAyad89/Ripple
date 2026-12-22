package app.ripple.ui.lookup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.core.Axis
import app.ripple.core.EntryId
import app.ripple.core.Occurrence
import app.ripple.core.RippleDay
import app.ripple.core.Topic
import app.ripple.ui.Screen
import app.ripple.ui.entry.label
import app.ripple.ui.overview.LevelLegend
import app.ripple.ui.overview.bar
import app.ripple.ui.overview.inWords
import app.ripple.ui.overview.rememberChartMeasurer
import app.ripple.ui.overview.words
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.LevelMark
import app.ripple.ui.parts.QuietButton
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.SegmentedControl
import app.ripple.ui.shortMonth
import app.ripple.ui.spoken
import app.ripple.ui.withYear

/**
 * When a food, a tag or a symptom came up, and how the days around it went. It only describes: every day is shown
 * alike, the uneventful ones too, and nothing is said of causes.
 */
@Composable
fun TopicScreen(model: LookUpViewModel, topic: Topic, onOpen: (EntryId) -> Unit, onBack: () -> Unit) {
    LifecycleResumeEffect(model) {
        model.refresh()
        onPauseOrDispose {}
    }
    val latest by remember(topic) { model.page(topic) }.collectAsStateWithLifecycle(null)
    val page = latest ?: return
    val kind = stringResource(topic.kind.label)
    Screen(
        topic.title,
        subtitle = if (page.related.isEmpty()) kind else "$kind · ${page.related.firstFew()}",
        titleStyle = MaterialTheme.typography.headlineMedium,
        action = { IconAction(R.drawable.ic_close, stringResource(R.string.close), onBack) }
    ) {
        RippleCard {
            Text(page.summary(), style = MaterialTheme.typography.titleLarge)
            Timeline(page)
            page.unreadUpTo?.let {
                Text(
                    stringResource(R.string.never_read, it.withYear()),
                    Modifier.padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        if (page.occurrences.isNotEmpty()) Around(page, onOpen)
    }
}

private val Topic.Kind.label: Int
    get() = when (this) {
        Topic.Kind.Food -> R.string.food
        Topic.Kind.Tag -> R.string.tag
        Topic.Kind.Symptom -> R.string.symptom
    }

/** A tag can have a hundred foods, the most usual first. */
@Composable
private fun List<String>.firstFew(): String {
    val first = take(FEW_RELATED).joinToString()
    return if (size <= FEW_RELATED) first else stringResource(R.string.and_more, first, size - FEW_RELATED)
}

private val TopicPage.firstDrawn get() = today - (DAYS_DRAWN - 1)

@Composable
private fun TopicPage.summary(): String {
    val lately = days.count { (day) -> day in firstDrawn..today }
    return pluralStringResource(R.plurals.days_lately, lately, lately) +
        if (days.size == lately) "" else " " + stringResource(R.string.days_in_all, days.size)
}

/** The last six months, with a line for each day it came up. */
@Composable
private fun Timeline(page: TopicPage) {
    val measurer = rememberChartMeasurer()
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.labelSmall
    val days = page.days.map { (day) -> day }.toSet()
    Canvas(Modifier.padding(top = 12.dp).fillMaxWidth().height(40.dp)) {
        val floor = 22.dp.toPx()
        drawLine(colors.outlineVariant, Offset(0f, floor), Offset(size.width, floor))
        for (index in 0 until DAYS_DRAWN) {
            val day = page.firstDrawn + index
            val x = size.width * (index + 0.5f) / DAYS_DRAWN
            if (day in days) bar(x, 4.dp.toPx(), floor, 1.5.dp, colors.onSurface)
            if (day.date.dayOfMonth == 1) {
                val name = measurer.measure(day.shortMonth(), small)
                val room = name.size.width / 2f
                words(name, x.coerceIn(room, size.width - room), floor + 4.dp.toPx(), colors.onSurfaceVariant)
            }
        }
    }
}

/** Each day it came up on, with the level of the day before, of the day itself and of the day after. */
@Composable
private fun Around(page: TopicPage, onOpen: (EntryId) -> Unit) {
    // A symptom's own, as it was read the last time.
    var axis by rememberSaveable { mutableStateOf(page.occurrences.first().axis ?: Axis.Gut) }
    var most by rememberSaveable { mutableIntStateOf(FEW) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    RippleCard(padding = PaddingValues(vertical = 12.dp)) {
        SegmentedControl(
            Axis.entries,
            axis,
            onSelect = { axis = it },
            label = { stringResource(it.label) },
            Modifier.padding(horizontal = 12.dp)
        )
        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.dashed_is_a_guess),
                Modifier.weight(1f),
                color = colors.onSurfaceVariant,
                style = type.bodySmall
            )
            for (name in listOf(R.string.before, R.string.that_day, R.string.after)) {
                Text(
                    stringResource(name),
                    Modifier.width(MarkWidth),
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    // A large font has to stay above its marks.
                    autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = type.labelSmall.fontSize),
                    softWrap = false,
                    maxLines = 1,
                    style = type.labelSmall
                )
            }
        }
        val shown = page.days.take(most)
        shown.forEachIndexed { index, (day, occurrences) ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
            DayRows(day, occurrences, page, axis, onOpen)
        }
        val left = page.days.size - shown.size
        if (left > 0) {
            QuietButton(
                pluralStringResource(R.plurals.show_more_days, minOf(left, MORE), minOf(left, MORE)),
                onClick = { most += MORE },
                Modifier.padding(horizontal = 4.dp)
            )
        }
        LevelLegend(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
    }
}

/** The levels once, however often it came up that day, and under them each entry it came up in. */
@Composable
private fun DayRows(
    day: RippleDay,
    occurrences: List<Occurrence>,
    page: TopicPage,
    axis: Axis,
    onOpen: (EntryId) -> Unit
) {
    val type = MaterialTheme.typography
    Column(Modifier.padding(vertical = 4.dp)) {
        // The marks go below a day that a large font leaves no room beside.
        FlowRow(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp)
                .semantics(mergeDescendants = true) {},
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(day.spoken(page.today), Modifier.padding(end = 8.dp), style = type.labelLarge)
            Row(Modifier.weight(1f), Arrangement.End) {
                Mark(R.string.before, day - 1, page, axis)
                Mark(R.string.that_day, day, page, axis)
                Mark(R.string.after, day + 1, page, axis)
            }
        }
        occurrences.forEach { occurrence ->
            Box(
                Modifier.fillMaxWidth().clickable { onOpen(occurrence.entry) }.heightIn(min = 44.dp)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                Alignment.CenterStart
            ) {
                Text(
                    occurrence.detail(page.topic),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                    style = type.bodySmall
                )
            }
        }
    }
}

/** A day that is still to come has none. */
@Composable
private fun Mark(name: Int, day: RippleDay, page: TopicPage, axis: Axis) {
    val level = page.levels[day]?.get(axis)
    val inWords = "${stringResource(name)}: ${level.inWords(axis)}"
    Box(Modifier.width(MarkWidth), Alignment.Center) {
        if (day <= page.today) LevelMark(level, Modifier.semantics { contentDescription = inWords }, size = 12.dp)
    }
}

/** For a tag, what carried it too, since the food's own page has that in its title. */
@Composable
private fun Occurrence.detail(topic: Topic): String = listOfNotNull(
    title,
    ingredients.joinToString().takeIf { topic.kind == Topic.Kind.Tag },
    severity?.let { stringResource(it.label).lowercase() },
    if (maybe) stringResource(R.string.maybe) else null
).joinToString(" · ")

/** As six months in Overview. */
private const val DAYS_DRAWN = 26 * 7
private const val FEW = 10
private const val MORE = 50
private const val FEW_RELATED = 5
private val MarkWidth = 48.dp
