package app.ripple.ui.overview

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.core.DayLevel
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.RippleDay
import app.ripple.core.tappedLevels
import app.ripple.ui.Screen
import app.ripple.ui.entry.AllLevels
import app.ripple.ui.entry.EntryList
import app.ripple.ui.entry.EntryViewModel
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.QuietButton
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.SegmentedControl
import app.ripple.ui.spanOf
import app.ripple.ui.spoken
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun OverviewScreen(model: OverviewViewModel, entry: EntryViewModel, onOpen: (EntryId) -> Unit, onLookUp: () -> Unit) {
    LifecycleResumeEffect(model) {
        model.refresh()
        onPauseOrDispose {}
    }
    val latest by model.shown.collectAsStateWithLifecycle()
    var isJumping by rememberSaveable { mutableStateOf(false) }

    /** The day that is marked, or the first of the week, until a second tap opens it. A new span forgets it. */
    var picked by remember(latest?.first, latest?.last) { mutableStateOf<RippleDay?>(null) }
    val swipe = rememberSwipe(
        content = latest?.let { it.zoom to it.first },
        canGoLater = latest?.canGoLater == true,
        onEarlier = model::earlier,
        onLater = model::later
    )
    BackHandler(enabled = latest?.canGoBack == true, onBack = model::back)

    Screen(
        stringResource(R.string.tab_overview),
        Modifier.takesSwipes(swipe),
        action = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val round = MaterialTheme.colorScheme.surfaceVariant
                IconAction(
                    R.drawable.ic_search,
                    stringResource(R.string.look_up),
                    onLookUp,
                    shape = CircleShape,
                    color = round
                )
                IconAction(
                    R.drawable.ic_calendar,
                    stringResource(R.string.jump),
                    onClick = { isJumping = true },
                    shape = CircleShape,
                    color = round
                )
            }
        }
    ) {
        val shown = latest ?: return@Screen
        Column {
            SegmentedControl(Zoom.entries, shown.zoom, { model.show(it, picked) }, label = { stringResource(it.label) })
            // As high as the button that comes with a mark, so that marking moves nothing.
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                IconAction(R.drawable.ic_back, stringResource(R.string.earlier), model::earlier)
                // In large text the button goes below the date.
                FlowRow(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.Center,
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        picked?.let { shown.titleOf(it) } ?: shown.title(),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleLarge
                    )
                    picked?.let {
                        QuietButton(stringResource(R.string.open_picked), onClick = { model.open(it, shown.zoom) })
                    }
                }
                IconAction(
                    R.drawable.ic_forward,
                    stringResource(R.string.later),
                    model::later,
                    enabled = shown.canGoLater
                )
            }
        }
        Column(Modifier.movesWith(swipe), Arrangement.spacedBy(12.dp)) {
            if (shown.zoom == Zoom.Day) {
                OneDay(shown, entry, onOpen)
            } else {
                // The columns of a week are wide enough to hit, so that one tap will do.
                val onPick = { day: RippleDay ->
                    if (shown.zoom == Zoom.Week || day == picked) model.open(day, shown.zoom) else picked = day
                }
                if (shown.zoom == Zoom.HalfYear) {
                    HalfYearCard(shown, picked, onPick)
                } else {
                    SpanCard(shown, picked, onPick)
                }
                val hint = stringResource(
                    when (shown.zoom) {
                        Zoom.HalfYear -> R.string.pick_week
                        Zoom.Month -> R.string.pick_day
                        else -> R.string.open_day
                    }
                )
                val leftOut = if (shown.leavesSymptomsOut) " " + stringResource(R.string.strongest_drawn) else ""
                Text(
                    hint + leftOut,
                    Modifier.padding(horizontal = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        if (isJumping) {
            JumpDialog(shown, onClose = { isJumping = false }, onPick = model::jumpTo)
        }
    }
}

private val Shown.canGoLater get() = last < today

@Composable
private fun Shown.titleOf(picked: RippleDay) =
    if (zoom == Zoom.HalfYear) spanOf(picked, picked + 6, today) else picked.spoken(today)

@Composable
private fun Shown.title() = if (zoom == Zoom.Day) first.spoken(today) else spanOf(first, last, today)

private val Zoom.label: Int
    @StringRes get() = when (this) {
        Zoom.Day -> R.string.zoom_day
        Zoom.Week -> R.string.zoom_week
        Zoom.Month -> R.string.zoom_month
        Zoom.HalfYear -> R.string.zoom_half_year
    }

@Composable
private fun OneDay(shown: Shown, entry: EntryViewModel, onOpen: (EntryId) -> Unit) {
    val unread by entry.unread.collectAsStateWithLifecycle()
    val day = shown.days.single()
    // The taps have their own place here, as on Today.
    val logged = shown.entries.filterNot { it.kind is EntryKind.DayTap }
    // Garmin alone doesn't make it a logged day.
    if (shown.entries.isEmpty()) NothingLogged(isUnknown = day.levels.isEmpty())
    AllLevels(
        stringResource(if (day.day == shown.today) R.string.how_was_today else R.string.how_was_this_day),
        // The taps straight from the record, since the levels take a moment to follow.
        day.levels.filterValues { !it.isTapped } +
            shown.entries.tappedLevels().mapValues { DayLevel(it.value, isTapped = true) },
        onTap = { axis, level -> entry.tapLevel(day.day, axis, level) }
    )
    if (logged.isNotEmpty() || shown.recorded.isNotEmpty() || shown.readings.isNotEmpty()) {
        DayChart(day, shown.readings)
    }
    if (logged.isNotEmpty() || shown.recorded.isNotEmpty()) {
        EntryList(logged, unread, onOpen, onRetry = entry::retry, shown.recorded)
    }
}

/** A day can be known without an entry of its own: a note on sleep after midnight tells of the next one. */
@Composable
private fun NothingLogged(isUnknown: Boolean) {
    RippleCard {
        Text(stringResource(R.string.nothing_that_day), style = MaterialTheme.typography.titleLarge)
        if (isUnknown) {
            Text(
                stringResource(R.string.nothing_that_day_detail),
                Modifier.padding(top = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JumpDialog(shown: Shown, onClose: () -> Unit, onPick: (RippleDay) -> Unit) {
    // The picker counts in milliseconds of UTC, whatever the time zone.
    val today = shown.today.date
    val state = rememberDatePickerState(
        initialDisplayedMonthMillis = minOf(shown.last, shown.today).date.toMillis(),
        yearRange = RippleDay.FIRST.date.year..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today.toMillis()
        }
    )
    DatePickerDialog(
        onClose,
        confirmButton = {
            QuietButton(stringResource(R.string.jump_go), enabled = state.selectedDateMillis != null, onClick = {
                state.selectedDateMillis?.let { onPick(RippleDay(it.toDate())) }
                onClose()
            })
        },
        dismissButton = { QuietButton(stringResource(R.string.cancel), onClose) }
    ) {
        DatePicker(state, title = null, headline = null, showModeToggle = false)
    }
}

private fun LocalDate.toMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toDate() = Instant.ofEpochMilli(this).atOffset(ZoneOffset.UTC).toLocalDate()
