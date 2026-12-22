package app.ripple.coach

import app.ripple.claude.Said
import app.ripple.claude.TalkRequest.Tool
import app.ripple.claude.ToolCall
import app.ripple.claude.ToolResult
import app.ripple.data.Note
import app.ripple.data.Record
import app.ripple.data.Trial
import app.ripple.data.Work
import java.time.OffsetDateTime

/** A few of the coach's tools that belong together, and what was done with them. */
internal interface ToolSet {
    val all: List<Tool>

    /** Null when [call] is for a tool of another set. */
    suspend fun use(call: ToolCall): ToolResult?

    /** Adds what was done to [work]. */
    fun addTo(work: Work): Work
}

/** What the coach has before it at the start of any turn. */
internal fun surroundings(record: Record, now: OffsetDateTime, trials: List<Trial>, notes: List<Note>): String = listOf(
    stateOf(record, now),
    trialsInWords(trials, notes.associate { it.id.value to it.title }, record.today),
    notebookInWords(notes)
).joinToString("\n\n")

/** With what was searched for on the way to [said]. */
internal fun Work.with(said: Said) =
    copy(searches = said.searches, sources = said.sources.map { Work.Source(it.title, it.url) })

/** The tools for one turn. What isn't among [sets], the coach can't do in it. */
internal class Tools(private vararg val sets: ToolSet) {
    val all: List<Tool> = sets.flatMap { it.all }

    /** What was done so far. */
    val work: Work get() = sets.fold(Work()) { work, set -> set.addTo(work) }

    suspend fun use(call: ToolCall): ToolResult =
        sets.firstNotNullOfOrNull { it.use(call) } ?: problem("There is no tool called ${call.name}.")
}

internal fun text(description: String) = mapOf("type" to "string", "description" to description)

internal fun ToolCall.text(name: String) = input[name]?.toString().orEmpty()

internal fun problem(text: String) = ToolResult(text, isError = true)
