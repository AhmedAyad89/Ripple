package app.ripple.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.ripple.R
import app.ripple.core.RippleDay
import java.time.Duration
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// How dates and times are written. The app speaks English, whatever the phone does.

private val ClockTime = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val Weekday = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)
private val ShortDay = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val DayWithYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val ShortWeekday = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val ShortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val FullDay = DateTimeFormatter.ofPattern("EEEE d MMM", Locale.ENGLISH)

/** Follows a date that is not of this year. */
private fun RippleDay.year(today: RippleDay) = if (date.year == today.date.year) "" else " ${date.year}"

/** "7 h 20", as on Overview's charts. */
@Composable
fun Duration.hoursAndMinutes(): String = stringResource(R.string.hours_and_minutes, toHours(), toMinutes() % 60)

fun OffsetDateTime.clock(): String = ClockTime.format(this)

fun RippleDay.weekday(): String = Weekday.format(date)

fun RippleDay.full(): String = FullDay.format(date)

/** "21 Sep 2026", inside a sentence. */
fun RippleDay.withYear(): String = DayWithYear.format(date)

/** "Mon", over a column. */
fun RippleDay.shortWeekday(): String = ShortWeekday.format(date)

/** "Dec", over the week it begins in. */
fun RippleDay.shortMonth(): String = ShortMonth.format(date)

/** "30 Nov – 6 Dec", or "7 – 13 Dec" within a month. In another year than [today]'s, "1 – 7 Jan 2024". */
fun spanOf(first: RippleDay, last: RippleDay, today: RippleDay): String {
    val isOneMonth = first.date.month == last.date.month && first.date.year == last.date.year
    val from = if (isOneMonth) first.date.dayOfMonth.toString() else ShortDay.format(first.date)
    return "$from – ${ShortDay.format(last.date)}${last.year(today)}"
}

/** The day as someone would say it on [today]. */
@Composable
fun RippleDay.spoken(today: RippleDay): String = when (date) {
    today.date -> stringResource(R.string.tab_today)
    today.date.minusDays(1) -> stringResource(R.string.yesterday)
    else -> full() + year(today)
}

/** Says that an entry is on [day], and so not on [today]. */
fun Context.savedTo(day: RippleDay, today: RippleDay): String = if (day.date == today.date.minusDays(1)) {
    getString(R.string.saved_to_yesterday)
} else {
    getString(R.string.saved_to, day.full())
}
