package app.ripple.coach

import app.ripple.claude.TalkRequest.Tool
import app.ripple.claude.ToolCall
import app.ripple.claude.ToolResult
import app.ripple.core.RippleDay
import app.ripple.data.Message
import app.ripple.data.Note
import app.ripple.data.Notebook
import app.ripple.data.Pinned
import app.ripple.data.Work
import kotlinx.coroutines.flow.first

/** What the coach can do with its notebook. [notes] is how it read when the coach was asked, the pinned ones in full. */
internal class NoteTools(
    private val notebook: Notebook,
    notes: List<Note>,
    private val today: RippleDay,
    private val occasion: Occasion = Occasion.Conversation
) : ToolSet {
    /** How far the coach may go. How it counts and judges is only changed with the user there. */
    enum class Occasion {
        /** It can only add lines, and write in what an entry says about the user. */
        DailyLook,
        WeeklyReview,
        Conversation
    }

    /** What the coach saw of each note in full, so that it can't write over anything it doesn't know of. */
    private val seen = notes.filter { it.isPinned }.associate { it.id to it.body }.toMutableMap()

    private var written = emptyList<Work.WrittenNote>()

    override fun addTo(work: Work) = work.copy(notes = written)

    override val all: List<Tool> = listOf(
        Tool(
            READ,
            "Reads one note of your notebook in full.",
            mapOf("title" to text("Its title, as in the list."))
        ),
        Tool(
            ADD,
            "Adds one line under “$DAY_BY_DAY” at the end of a note, with today's date before it. For something you " +
                "saw or they told you that doesn't change how the note reads. Starts the note if there is none of " +
                "that title.",
            mapOf("title" to text("The note's title."), "line" to text("One or two sentences, without the date."))
        ),
        Tool(
            WRITE,
            (if (occasion == Occasion.DailyLook) "Only for “${Pinned.AboutMe.title}” this time. " else "") +
                "Writes a whole note in place of what it said, or starts one. The earlier version is kept, and the " +
                "user can bring it back. Read the note first, and keep the lines under “$DAY_BY_DAY” unless you " +
                "sum them up.",
            mapOf(
                "title" to text("A food or a subject, such as Onions."),
                "body" to text("The whole note, in Markdown.")
            )
        )
    )

    override suspend fun use(call: ToolCall): ToolResult? {
        val title = call.text("title").trim()
        return when (call.name) {
            READ -> read(title)
            ADD -> add(title, call.text("line").trim())
            WRITE -> write(title, call.text("body").trim())
            else -> null
        }
    }

    private suspend fun find(title: String) = notebook.all.first().find { it.title.equals(title, ignoreCase = true) }

    private suspend fun read(title: String): ToolResult {
        val note = find(title) ?: return problem("There is no note called “$title”.")
        seen[note.id] = note.body
        return ToolResult(note.body.ifEmpty { "(Nothing yet.)" })
    }

    /** Names a note in the answer that an earlier try at it wrote in. */
    suspend fun named(id: Note.Id) {
        notebook.all.first().find { it.id == id }?.let { written(id, it.title) }
    }

    suspend fun idOf(title: String): Note.Id? = find(title)?.id

    suspend fun add(title: String, line: String): ToolResult {
        if (line.isEmpty()) return problem("There is nothing to add.")
        val note = find(title)
        val body = note?.body.orEmpty()
        val dated = "- $today: ${line.replace(Regex("\\s+"), " ")}"
        // An answer that starts over after trouble with the connection says the same again.
        if (note != null && dated in body.lines()) {
            written(note.id, note.title)
            return ToolResult("It is there already.")
        }
        return save(note, title, body.withLine(dated), sawAll = note == null || seen[note.id] == body)
    }

    private suspend fun write(title: String, body: String): ToolResult {
        if (body.isEmpty()) return problem("A note can't be empty.")
        if (occasion == Occasion.DailyLook && !title.equals(Pinned.AboutMe.title, ignoreCase = true)) {
            return problem("Not in a daily look. Add a line to it instead.")
        }
        val note = find(title)
        return if (note != null && seen[note.id] != note.body) unseen(note) else save(note, title, body, sawAll = true)
    }

    private fun unseen(note: Note): ToolResult {
        seen[note.id] = note.body
        return problem("Nothing was written, since you haven't seen what this note says now:\n\n${note.body}")
    }

    private suspend fun save(note: Note?, title: String, body: String, sawAll: Boolean): ToolResult {
        if (title.equals(Notebook.WEEKLY_TITLE, ignoreCase = true)) return problem("The app writes that one.")
        if (note?.id == Pinned.Conventions.id && occasion != Occasion.Conversation) {
            return problem("That one only changes in a conversation, when the user agrees.")
        }
        if (title.isEmpty() || title.length > MOST_TITLE) return problem("Give it a title of a few words.")
        if (body.length > MOST_BODY) {
            return problem("That makes ${body.length} characters. A note has at most $MOST_BODY, so write it shorter.")
        }
        val id = if (note == null) {
            notebook.start(title, body, Message.By.Coach)
        } else {
            note.id.takeIf { notebook.write(it, body, was = note.body, Message.By.Coach) }
        } ?: return problem("The user wrote in this note just now. Read it and try again.")
        if (sawAll) seen[id] = body
        written(id, note?.title ?: title)
        return ToolResult("Written.")
    }

    private fun written(id: Note.Id, title: String) {
        written = (written + Work.WrittenNote(id.value, title)).distinct()
    }

    private companion object {
        const val READ = "read_note"
        const val ADD = "add_to_note"
        const val WRITE = "write_note"
        const val DAY_BY_DAY = "Day by day"
        const val DAY_BY_DAY_HEADING = "## $DAY_BY_DAY"
        const val MOST_TITLE = 60
        const val MOST_BODY = 10_000

        /** With [line] as the last one under "Day by day", which need not be the last part of the note. */
        fun String.withLine(line: String): String {
            val lines = trimEnd().lines()
            val heading = lines.indexOfFirst { it.trimEnd() == DAY_BY_DAY_HEADING }
            if (heading < 0) {
                return listOf(trimEnd(), "$DAY_BY_DAY_HEADING\n$line").filter { it.isNotEmpty() }.joinToString("\n\n")
            }
            val part = lines.drop(heading + 1).takeWhile { !it.startsWith("#") }.dropLastWhile { it.isBlank() }
            val end = heading + 1 + part.size
            return (lines.take(end) + line + lines.drop(end)).joinToString("\n")
        }
    }
}

/** The notebook as the coach has it before it at the start: the pinned notes in full, and of the others what they are about. */
internal fun notebookInWords(notes: List<Note>): String {
    val (pinned, others) = notes.partition { it.isPinned }
    return buildString {
        append("Your notebook. Two notes are pinned, and here in full:\n")
        pinned.forEach { append("\n<note title=\"${it.title}\">\n${it.body.ifBlank { "(Nothing yet.)" }}\n</note>\n") }
        if (others.isEmpty()) {
            append(
                "\nThere are no other notes yet."
            )
        } else {
            append("\nThe other notes, with how each begins:")
        }
        others.forEach { append("\n- ${it.title}: ${it.summary}") }
    }
}

/** The first words of a note that are not a heading, without their Markdown. */
val Note.summary: String
    get() = body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }.orEmpty()
        .removePrefix("- ").replace("**", "")
        .let { if (it.length > MOST_SUMMARY) it.take(MOST_SUMMARY).trimEnd() + "…" else it }

private const val MOST_SUMMARY = 160
