package app.ripple.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.ripple.R
import app.ripple.core.RippleDay
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// How dates and times are written. The app speaks English, whatever the phone does.

private val ClockTime = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val Weekday = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)
private val FullDay = DateTimeFormatter.ofPattern("EEEE d MMM", Locale.ENGLISH)

fun OffsetDateTime.clock(): String = ClockTime.format(this)

fun RippleDay.weekday(): String = Weekday.format(date)

fun RippleDay.full(): String = FullDay.format(date)

/** The day as someone would say it on [today]. */
@Composable
fun RippleDay.spoken(today: RippleDay): String = when (date) {
    today.date -> stringResource(R.string.tab_today)
    today.date.minusDays(1) -> stringResource(R.string.yesterday)
    else -> full()
}

/** Where an entry went that is not on [today]. */
@Composable
fun RippleDay.savedTo(today: RippleDay): String = if (date == today.date.minusDays(1)) {
    stringResource(R.string.saved_to_yesterday)
} else {
    stringResource(R.string.saved_to, full())
}
