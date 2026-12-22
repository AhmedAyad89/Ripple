package app.ripple.ui

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.ripple.claude.ClaudeReply
import app.ripple.core.Axis
import app.ripple.core.BristolForm
import app.ripple.core.EntryKind
import app.ripple.core.GARMIN
import app.ripple.core.HealthData
import app.ripple.core.HealthEvent
import app.ripple.core.Level
import app.ripple.ui.entry.Unread

/** Made up. */
suspend fun TestApp.fillTheDay() {
    val morning = now.withHour(8).withMinute(10)
    entries.save(EntryKind.Free("flat white and a pastry"), morning)
    claude.answers(ClaudeReply.Unusable)
    reader.catchUp()
    entries.save(EntryKind.BowelMovement(BristolForm(4), urgent = true), morning.withHour(10))
    entries.save(EntryKind.Free("lentil soup and sourdough at the café, no garlic"), now.withHour(13))
    claude.answers(SOUP_REPLY)
    reader.catchUp()
    entries.save(EntryKind.Free("Bloated since lunch"), now.withHour(15).withMinute(20))
    claude.answers(
        """{"title":"Bloating","occurredAt":null,"meal":null,"symptoms":[
            {"name":"Bloating","axis":"gut","severity":"mild","startedAt":"2026-12-21T13:30"}]}"""
    )
    reader.catchUp()
    entries.save(EntryKind.Free("onions back tomorrow"), now)
    unread.value = Unread.Offline
    entries.save(EntryKind.DayTap(Axis.Overall, Level.Meh), now)
}

/** Thirty days up to today, all made up by counting. */
suspend fun TestApp.fillTheMonth() {
    val watch = mutableListOf<HealthEvent>()
    val replies = mutableListOf<String>()
    for (ago in 0..29) {
        val day = now.minusDays(ago.toLong()).withHour(0).withMinute(0)
        if (ago % 11 != 4) {
            val asleep = day.minusMinutes(30L + ago * 37 % 90)
            watch +=
                HealthEvent("night$ago", GARMIN, asleep, day.plusMinutes(360L + ago * 53 % 100), HealthData.Sleep())
        }
        if (ago % 3 == 1) {
            val start = day.plusHours(if (ago % 2 == 0) 20 else 17)
            watch +=
                HealthEvent(
                    "lift$ago",
                    GARMIN,
                    start,
                    start.plusMinutes(30L + ago * 7 % 50),
                    HealthData.Workout("Lift")
                )
        }
        // No logging on these, as on a trip.
        if (ago in 12..14 || ago == 0) continue
        for (hour in listOf(8, 13, 19 + ago % 3)) {
            entries.save(
                EntryKind.Free("soup"),
                day.plusHours(hour.toLong()).plusMinutes(ago * 11L % 60),
                timeTapped = true
            )
            replies += SOUP_REPLY
        }
        if (ago % 3 !=
            2
        ) {
            entries.save(EntryKind.DayTap(Axis.Overall, Level.entries[ago * 7 % 5 / 2]), day.plusHours(21))
        }
        if (ago % 4 == 1) {
            entries.save(EntryKind.Free("bloated"), day.plusHours(15), timeTapped = true)
            val severity = listOf("mild", "moderate", "severe")[ago % 3]
            replies +=
                """{"title":"Bloating","occurredAt":null,"meal":null,"symptoms":[
                    {"name":"Bloating","axis":"gut","severity":"$severity","startedAt":null},
                    {"name":"Tired","axis":"energy","severity":"mild","startedAt":null}]}"""
        }
        // One day has more than fit in a row, or in a lane of the usual height.
        val movements = if (ago == 2) 8 else 1 + ago % 2
        repeat(movements) {
            val form = BristolForm(if (ago % 5 == 1) 6 else 4)
            val hour = 9L + it * (if (movements > 2) 1 else 8)
            entries.save(EntryKind.BowelMovement(form, urgent = false), day.plusHours(hour))
        }
    }
    health.keep(watch)
    // What was logged last is read first.
    replies.asReversed().forEach { claude.answers(it) }
    reader.catchUp()
}

/** Half a year without meals, also made up by counting. Logging began five months ago, and there was a trip in between. */
suspend fun TestApp.fillHalfAYear() {
    val watch = mutableListOf<HealthEvent>()
    for (ago in 0..181) {
        val day = now.minusDays(ago.toLong()).withHour(0).withMinute(0)
        if (ago !in 60..70) {
            val end = day.plusMinutes(330L + ago * 53 % 170)
            watch += HealthEvent("night$ago", GARMIN, day.minusMinutes(30), end, HealthData.Sleep())
        }
        if (ago % 7 in listOf(1, 3, 6).take(ago / 7 % 4)) {
            val start = day.plusHours(18)
            watch += HealthEvent("run$ago", GARMIN, start, start.plusMinutes(40L + ago % 30), HealthData.Workout("Run"))
        }
        if (ago > 150 || ago in 60..67) continue
        if (ago % 3 !=
            2
        ) {
            entries.save(EntryKind.DayTap(Axis.Overall, Level.entries[ago * 7 % 5 / 2]), day.plusHours(21))
        }
        if (ago % 5 != 2) {
            val form = BristolForm(if (ago % 4 == 1) 6 else 4)
            entries.save(EntryKind.BowelMovement(form, urgent = ago % 8 == 1), day.plusHours(9))
        }
        if (ago % 6 == 0) entries.save(EntryKind.DayTap(Axis.Gut, Level.Fine), day.plusHours(21))
    }
    health.keep(watch)
}

fun ComposeContentTestRule.openOverview(zoom: String) {
    onNode(hasText("Overview") and isSelectable()).performClick()
    waitFor(zoom)
    onNodeWithText(zoom).performScrollTo().performClick()
    waitForIdle()
}
