package app.ripple.coach

import app.ripple.core.Axis
import app.ripple.core.Change
import app.ripple.core.DayLevel
import app.ripple.core.Entry
import app.ripple.core.EntryKind
import app.ripple.core.HealthData
import app.ripple.core.Level
import app.ripple.core.Reading
import app.ripple.core.RippleDay
import app.ripple.data.Message
import app.ripple.data.Record
import app.ripple.data.statusOf
import java.time.Duration
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// The record in words, for the coach.

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

/** With when it was written, which only the user's need: "this morning" says little without. */
internal fun Message.asSent(): String =
    if (by == Message.By.User) "(${at.format(DAY)}, ${at.format(CLOCK)})\n$text" else text

/** What the coach has to know before it looks at anything. */
internal fun stateOf(record: Record, now: OffsetDateTime): String {
    val entries = record.entries.filter { it.kind !is EntryKind.DayTap }
    val logged = entries.map { it.day }.toSet()
    val lately = record.days.takeLast(LATELY)
    return listOfNotNull(
        "It is ${now.format(DAY)}, ${now.format(CLOCK)}. The day in the record is ${record.today}.",
        if (entries.isEmpty()) {
            "Nothing has been logged yet."
        } else {
            val levels = lately.count { !record.levels[it].isNullOrEmpty() }
            "The first entry is from ${logged.min()}. In the last ${lately.size} days something was logged on " +
                "${lately.count { it in logged }}, and $levels have a level on at least one axis."
        },
        entries.filter { it.id in record.neverRead }.takeIf { it.isNotEmpty() }?.let { old ->
            "${old.size} entries up to ${old.maxOf { it.day }} come from the user's old app and were never read, " +
                "so what was eaten or felt then is only in their words. It is missing from every count of foods, " +
                "tags and symptoms, which is not the same as not having been eaten."
        },
        entries.count { it.id !in record.neverRead && record.statusOf(it) != "read" }.takeIf { it > 0 }?.let {
            "$it other entries have not been read yet, or could not be."
        },
        if (record.glucose == null) "The user keeps glucose from you. Don't ask for it." else null
    ).joinToString("\n")
}

private const val LATELY = 28

/** Everything that is known of these [days]. */
internal fun Record.describe(days: List<RippleDay>): String {
    val entriesOf = entries.filter { it.kind !is EntryKind.DayTap }.groupBy { it.day }
    val sessionsOf = sessions.groupBy { it.day }
    return days.joinToString("\n\n") { day ->
        buildList {
            add("${day.date.format(DAY)} ($day)")
            add("Levels: " + levels[day].orEmpty().inWords())
            nights[day]?.let { night ->
                add("Slept ${night.inWords()}" + usualNights[day]?.let { ", usually ${it.inWords()}" }.orEmpty())
            }
            sessionsOf[day].orEmpty().forEach {
                val workout = it.data as? HealthData.Workout ?: return@forEach
                add("Workout at ${it.start.format(CLOCK)}: ${workout.name}, ${it.duration.inWords()}")
            }
            glucose?.get(day)?.let {
                val numbers = "lowest %.1f, highest %.1f, mean %.1f".format(Locale.ROOT, it.lowest, it.highest, it.mean)
                add("Glucose in mmol/L: $numbers")
            }
            val entries = entriesOf[day].orEmpty()
            if (entries.isEmpty()) add("Nothing logged.") else entries.forEach { add(describe(it)) }
        }.joinToString("\n")
    }
}

private fun Map<Axis, DayLevel>.inWords() = Axis.entries.joinToString { axis ->
    val name = axis.name.lowercase()
    val level = get(axis)
    when {
        level == null -> "$name unknown"
        level.isTapped -> "$name ${level.level.name.lowercase()} (tapped)"
        else -> "$name ${level.level.name.lowercase()} (guess)"
    }
}

private fun Duration.inWords() = if (toHours() == 0L) "${toMinutes()} min" else "${toHours()} h ${toMinutes() % 60} min"

private fun Record.describe(entry: Entry): String {
    val parts = when (val kind = entry.kind) {
        is EntryKind.BowelMovement ->
            listOf("Bowel movement, Bristol ${kind.form.value}" + if (kind.urgent) ", urgent" else "")

        is EntryKind.Free -> buildList {
            if (kind.text.isNotBlank()) add("“${kind.text.trim()}”")
            if (kind.photos.isNotEmpty()) add("${kind.photos.size} photo(s), which you can't see")
            entry.corrections.map { it.change }.filterIsInstance<Change.Words>().forEach {
                add("added later: “${it.text}”")
            }
            entry.reading?.let { addAll(it.inWords()) }
            statusOf(entry).takeIf { it != "read" }?.let { add("($it, so its foods and symptoms may be missing)") }
        }

        is EntryKind.DayTap -> emptyList()
    }
    return "- ${entry.occurredAt.format(CLOCK)} [entry ${entry.id.value}] ${parts.joinToString("; ")}"
}

private fun Reading.inWords(): List<String> = listOfNotNull(
    meal?.let { meal ->
        val foods = meal.ingredients.filterNot { it.removed }
            .joinToString { if (it.maybe) "${it.name} (maybe)" else it.name }
        listOfNotNull(
            "meal: ${meal.name}",
            "made of $foods".takeIf { foods.isNotEmpty() },
            "without ${meal.leftOut.joinToString()}".takeIf { meal.leftOut.isNotEmpty() },
            meal.portion?.let { "${it.name.lowercase()} portion" },
            "eaten out".takeIf { meal.eatenOut }
        ).joinToString(", ")
    },
    symptoms.takeIf { it.isNotEmpty() }?.joinToString(prefix = "felt: ") {
        val since = it.startedAt?.let { start -> ", since ${start.format(CLOCK)}" }.orEmpty()
        "${it.name} (${it.axis.name.lowercase()}, ${it.severity.name.lowercase()}$since)"
    }
)

/** A week in numbers: how much was logged, how the days went on each axis, and how long the nights were. */
internal fun Record.countWeek(monday: RippleDay): String {
    val week = (0..6).map { monday + it }
    val logged = entries.map { it.day }.toSet().count { it in week }
    val axes = Axis.entries.joinToString("; ") { axis ->
        val known = week.mapNotNull { levels[it]?.get(axis) }
        val counts = Level.entries.map { level -> "${known.count { it.level == level }} ${level.name.lowercase()}" }
        "${axis.name.lowercase()} ${counts.joinToString()}, ${7 - known.size} unknown, " +
            "${known.count { !it.isTapped }} guessed"
    }
    val slept = week.mapNotNull { nights[it] }
    val sleep = if (slept.isEmpty()) {
        "no nights recorded"
    } else {
        "slept ${slept.reduce(
            Duration::plus
        ).dividedBy(slept.size.toLong()).inWords()} on average of ${slept.size} nights"
    }
    val workouts = sessions.count { it.day in week && it.data is HealthData.Workout }
    return "- Week of $monday: logged on $logged of 7 days; $axes; $sleep; $workouts workouts"
}
