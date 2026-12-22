package app.ripple.coach

import app.ripple.claude.TalkRequest.Tool
import app.ripple.claude.ToolCall
import app.ripple.claude.ToolResult
import app.ripple.core.RippleDay
import app.ripple.data.Note
import app.ripple.data.Trial
import app.ripple.data.Trials
import app.ripple.data.Work
import java.time.DateTimeException
import java.time.LocalDate
import kotlinx.coroutines.flow.first

/** What the coach can do about trials. What comes of one is written in its note, through [notes]. */
internal class TrialTools(private val trials: Trials, private val notes: NoteTools, private val today: RippleDay) {
    /** The trials it started or changed so far. */
    var changed = emptyList<Work.ChangedTrial>()
        private set

    val all: List<Tool> = listOf(
        Tool(
            START,
            "Starts a trial: one change the user makes for a while. Only once they said yes to it, or said " +
                "themselves that they are doing it. It is drawn in Overview, and gets a line in its note.",
            mapOf(
                "what" to text("The change, in two to four words, such as Onions back or No coffee after noon."),
                "first" to text("Its first day, as 2026-12-21. It may be in the past or to come."),
                "until" to text("When to look how it went, as 2027-01-04. Leave it out if that is open."),
                "note" to text("The title of the note it belongs to. One is started if there is none.")
            ),
            optional = setOf("until")
        ),
        Tool(
            CHANGE,
            "Changes a trial, or ends it. Only when the user says so. Give only what changes.",
            mapOf(
                "trial" to text("Its number, as in the list."),
                "what" to text("Other words for it."),
                "first" to text("Another first day."),
                "until" to text("Another day to look how it went."),
                "last" to text("Ends it: its last day."),
                "never_began" to mapOf(
                    "type" to "boolean",
                    "description" to "True when they never did it at all. The trial is then taken out for good."
                )
            ),
            optional = setOf("what", "first", "until", "last", "never_began")
        )
    )

    /** Null when [call] is for another tool. */
    suspend fun use(call: ToolCall): ToolResult? = try {
        when (call.name) {
            START -> {
                val first = call.day("first") ?: return problem("Give its first day.")
                start(call.text("what").trim(), first, call.day("until"), call.text("note"))
            }

            CHANGE -> change(call)

            else -> null
        }
    } catch (_: DateTimeException) {
        problem("Write days as 2026-12-21.")
    }

    private suspend fun start(what: String, first: RippleDay, until: RippleDay?, note: String): ToolResult {
        val title = note.trim()
        val trial = Trial(id = 0, what, first, until, last = null, note = Note.Id(0))
        whatIsWrong(trial)?.let { return problem(it) }
        val before = trials.all.first().find { it.last == null && it.what.equals(what, ignoreCase = true) }
        if (before != null) {
            if (before.first != first) return problem("There is one called “$what” already, number ${before.id}.")
            // An answer that starts over after trouble with the connection says the same again.
            notes.named(before.note)
            name(before, isNew = true)
            return ToolResult("It is there already.")
        }
        val noted = notes.add(title, "Trial “$what” from $first" + until?.let { ", until about $it" }.orEmpty() + ".")
        val id = notes.idOf(title)
        if (noted.isError || id == null) return problem("Not started, since it can't be noted. ${noted.text}")
        trials.start(what, first, until, id)
        name(trial.copy(note = id), isNew = true)
        return ToolResult("Started, and noted in “$title”.")
    }

    private suspend fun change(call: ToolCall): ToolResult {
        val before = trials.all.first().find { it.id.toString() == call.text("trial").trim() }
            ?: return problem("There is no trial of that number.")
        if (call.text("never_began").toBoolean()) {
            trials.drop(before)
            name(before, isNew = false)
            return ToolResult("Taken out. If its note speaks of it, say there that it never began.")
        }
        val last = call.day("last")
        val after = before.copy(
            what = call.text("what").trim().ifEmpty { before.what },
            first = call.day("first") ?: before.first,
            until = call.day("until") ?: before.until,
            last = last ?: before.last
        )
        whatIsWrong(after)?.let { return problem(it) }
        trials.change(after)
        name(after, isNew = false)
        return ToolResult(if (last == null) "Changed." else "Ended. Write in its note how it went.")
    }

    /** Null when everything about [trial] fits together. */
    private fun whatIsWrong(trial: Trial): String? {
        val (first, until, last) = Triple(trial.first, trial.until, trial.last)
        return when {
            trial.what.isEmpty() || trial.what.length > MOST_WHAT -> "Say in two to four words what is tried."
            first < RippleDay.FIRST -> "That is before the record begins."
            until != null && until < first -> "The day to look how it went would be before its first day, $first."
            last != null && last < first -> "Its last day would be before its first day, $first."
            last != null && last > today -> "The last day is still to come. Set “until” instead."
            else -> null
        }
    }

    private fun name(trial: Trial, isNew: Boolean) {
        val named = Work.ChangedTrial(trial.what, trial.note.value, isNew)
        if (named !in changed) changed = changed + named
    }

    private companion object {
        const val START = "start_trial"
        const val CHANGE = "change_trial"
        const val MOST_WHAT = 40

        /** Null when it isn't given. */
        fun ToolCall.day(name: String): RippleDay? =
            text(name).trim().ifEmpty { null }?.let { RippleDay(LocalDate.parse(it)) }
    }
}

/** The trials as the coach has them before it at the start. [titles] are those of the notes. */
internal fun trialsInWords(trials: List<Trial>, titles: Map<Long, String>, today: RippleDay): String {
    if (trials.isEmpty()) return "There are no trials yet."
    return trials.joinToString("\n", prefix = "Trials:\n") { trial ->
        val last = trial.last
        val state = when {
            last != null -> "from ${trial.first} to $last, ended"
            !trial.isRunning(today) -> "starts on ${trial.first}"
            else -> "running since ${trial.first}, today is day ${trial.dayNumber(today)}"
        }
        val until = trial.until?.takeIf { last == null }?.let { ", look how it went around $it" }.orEmpty()
        "- number ${trial.id}, “${trial.what}”: $state$until; its note is “${titles[trial.note.value]}”"
    }
}
