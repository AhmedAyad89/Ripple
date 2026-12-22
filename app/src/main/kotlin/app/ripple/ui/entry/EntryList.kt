package app.ripple.ui.entry

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.Axis
import app.ripple.core.DayLevel
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.Level
import app.ripple.core.Meal
import app.ripple.core.Portion
import app.ripple.core.ReadingStatus
import app.ripple.core.RippleDay
import app.ripple.core.Severity
import app.ripple.core.Symptom
import app.ripple.core.TimeFrom
import app.ripple.core.titleOf
import app.ripple.ui.clock
import app.ripple.ui.parts.ActionChip
import app.ripple.ui.parts.CardOfRows
import app.ripple.ui.parts.EntryRow
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.weekday
import java.time.OffsetDateTime

/** A card with a day's entries, and what a watch [recorded] in between, the latest first. */
@Composable
fun EntryList(
    entries: List<Entry>,
    unread: Unread,
    onOpen: (EntryId) -> Unit,
    onRetry: (EntryId) -> Unit,
    recorded: List<HealthEvent> = emptyList()
) {
    val rows = (entries.map(Row::Logged) + recorded.map(Row::Recorded)).sortedByDescending { it.time.toInstant() }
    RippleCard(padding = CardOfRows) {
        rows.forEachIndexed { index, row ->
            key(row.key) {
                if (index > 0) {
                    HorizontalDivider(
                        Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
                when (row) {
                    is Row.Logged -> LoggedRow(row.entry, unread, onOpen, onRetry)
                    is Row.Recorded -> RecordedRow(row.event)
                }
            }
        }
    }
}

private sealed interface Row {
    val key: Any
    val time: OffsetDateTime

    class Logged(val entry: Entry) : Row {
        override val key get() = entry.id
        override val time get() = entry.occurredAt
    }

    class Recorded(val event: HealthEvent) : Row {
        override val key get() = event.externalId

        /** A night is listed when it ends, which is the part of it that lies in the day. */
        override val time get() = if (event.data is HealthData.Sleep) event.end else event.start
    }
}

@Composable
private fun LoggedRow(entry: Entry, unread: Unread, onOpen: (EntryId) -> Unit, onRetry: (EntryId) -> Unit) = EntryRow(
    icon = entry.icon,
    title = entry.title(),
    detail = entry.detail(unread),
    time = entry.time(),
    onClick = { onOpen(entry.id) },
    waiting = entry.status == ReadingStatus.Pending,
    action = if (entry.status == ReadingStatus.Failed) {
        { ActionChip(stringResource(R.string.try_again), onClick = { onRetry(entry.id) }) }
    } else {
        null
    }
)

private val Entry.icon: Int
    @DrawableRes get() = when (kind) {
        is EntryKind.BowelMovement -> R.drawable.ic_bowel

        is EntryKind.DayTap -> R.drawable.ic_today

        is EntryKind.Free -> when {
            reading?.meal != null -> R.drawable.ic_meal
            reading?.symptoms?.isNotEmpty() == true -> R.drawable.ic_symptom
            status == ReadingStatus.Pending -> R.drawable.ic_pending
            else -> R.drawable.ic_today
        }
    }

/** A meal goes by its name and anything else by the user's own words. */
@Composable
fun Entry.title(): String = when (val kind = kind) {
    is EntryKind.BowelMovement -> stringResource(R.string.bowel_movement)

    is EntryKind.DayTap -> stringResource(
        R.string.day_tap,
        stringResource(kind.axis.label),
        stringResource(kind.level.label).lowercase()
    )

    is EntryKind.Free ->
        titleOf(reading?.meal?.name, kind.text, reading?.title) ?: stringResource(R.string.photo)
}

@Composable
fun Entry.detail(unread: Unread): String? = when (val kind = kind) {
    is EntryKind.BowelMovement -> listOfNotNull(
        stringResource(R.string.bristol, kind.form.value),
        if (kind.urgent) stringResource(R.string.urgent).lowercase() else null
    ).joinToString(SEPARATOR)

    is EntryKind.DayTap -> stringResource(R.string.your_tap)

    is EntryKind.Free -> when (status) {
        ReadingStatus.Pending -> stringResource(unread.text)

        ReadingStatus.Failed -> stringResource(R.string.unread_failed)

        ReadingStatus.Ready -> (
            reading?.meal?.detail().orEmpty() +
                reading?.symptoms.orEmpty().detail(alone = reading?.meal == null, occurredAt)
            )
            .joinToString(SEPARATOR)
            .ifEmpty { null }
    }
}

/** What was in it for sure, so not the guesses. */
@Composable
private fun Meal.detail(): List<String> = listOfNotNull(
    ingredients.filterNot { it.removed || it.maybe }.joinToString { it.name }.ifEmpty { null },
    portion?.let { stringResource(R.string.portion_detail, stringResource(it.label).lowercase()) },
    if (eatenOut) stringResource(R.string.eaten_out).lowercase() else null
)

@Composable
private fun List<Symptom>.detail(alone: Boolean, entryTime: OffsetDateTime): List<String> {
    val symptom = singleOrNull() ?: return map { it.name }
    return if (alone) listOf(symptom.detail(entryTime)) else listOf(symptom.name)
}

/** [entryTime] is when the entry it was logged in happened. */
@Composable
fun Symptom.detail(entryTime: OffsetDateTime): String = listOfNotNull(
    stringResource(axis.label),
    stringResource(severity.label).lowercase(),
    startedAt?.let { stringResource(R.string.since, it.seenFrom(entryTime)) }
).joinToString(SEPARATOR)

/** With the weekday when it is not the entry's own, since "since 19:00" on an afternoon would look wrong. */
private fun OffsetDateTime.seenFrom(entryTime: OffsetDateTime) =
    if (toLocalDate() == entryTime.toLocalDate()) clock() else "${RippleDay(toLocalDate()).weekday()} ${clock()}"

/** A time only the AI made out is marked as a guess. */
@Composable
fun Entry.time(): String = if (timeFrom == TimeFrom.Words) {
    stringResource(R.string.about_time, occurredAt.clock())
} else {
    occurredAt.clock()
}

private const val SEPARATOR = " · "

val Axis.label: Int
    @StringRes get() = when (this) {
        Axis.Overall -> R.string.axis_overall
        Axis.Gut -> R.string.axis_gut
        Axis.Sleep -> R.string.axis_sleep
        Axis.Energy -> R.string.axis_energy
    }

val Level.label: Int
    @StringRes get() = when (this) {
        Level.Fine -> R.string.level_fine
        Level.Meh -> R.string.level_meh
        Level.Bad -> R.string.level_bad
    }

val DayLevel?.label: Int
    @StringRes get() = this?.level?.label ?: R.string.level_unknown

/** For a screen reader, which can't see whether it is a guess. */
@Composable
fun DayLevel?.inWords(axis: Axis): String = stringResource(
    if (this?.isTapped == false) R.string.level_guessed else R.string.level_tapped,
    stringResource(axis.label).lowercase(),
    stringResource(label).lowercase()
)

val Portion.label: Int
    @StringRes get() = when (this) {
        Portion.Small -> R.string.portion_small
        Portion.Medium -> R.string.portion_medium
        Portion.Large -> R.string.portion_large
    }

val Severity.label: Int
    @StringRes get() = when (this) {
        Severity.Good -> R.string.severity_good
        Severity.Mild -> R.string.severity_mild
        Severity.Moderate -> R.string.severity_moderate
        Severity.Severe -> R.string.severity_severe
    }
