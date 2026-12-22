package app.ripple.coach

import app.ripple.claude.TalkRequest.Tool
import app.ripple.claude.ToolCall
import app.ripple.claude.ToolResult
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.RippleDay
import app.ripple.data.Entries
import app.ripple.data.Message
import app.ripple.data.QueryResult
import app.ripple.data.Record
import app.ripple.data.RecordCopy
import app.ripple.data.Work
import java.time.DateTimeException
import java.time.LocalDate

/**
 * What the coach can do while it answers. It looks at a copy of the record, and the one thing it can add there is an
 * entry in the user's own words, found in what they [said]. The [notes] and [trials] are its own.
 */
internal class Tools(
    private val record: Record,
    private val copy: RecordCopy,
    private val entries: Entries,
    private val said: List<Message>,
    private val notes: NoteTools,
    private val trials: TrialTools
) {
    /** What was done so far. */
    val work: Work get() = done.copy(notes = notes.written, trials = trials.changed)

    private var done = Work()

    val all: List<Tool> = listOf(
        Tool(
            "get_days",
            "Shows whole days, oldest first: how each went, sleep and workouts, and every entry with what was read " +
                "in it. Good for looking at a few days closely. At most $MOST_DAYS days at a time; to count over a " +
                "longer time, use run_query.",
            mapOf(
                "first" to text("The first day, as 2026-12-21."),
                "last" to text("The last day, included.")
            )
        ),
        Tool(
            "run_query",
            "Runs one SELECT of SQLite over a copy of the record, and returns at most ${RecordCopy.MOST_ROWS} rows. " +
                "Every number you give comes from here or from get_days, so have it count, compare and average for " +
                "you. These are the tables:\n\n" + tables(),
            mapOf("sql" to text("One SELECT, which may begin with WITH."))
        ),
        Tool(
            "log_entry",
            "Saves something the user told you as an entry in their record, as if they had logged it themselves. " +
                "Only for something that happened to them (food, a symptom, sleep, how they felt), and only when " +
                "they ask for it or say yes to it. The app reads the time and the foods from the words afterwards.",
            mapOf(
                "words" to text(
                    "The user's own words, copied exactly from one message. A part of it is fine if it means the " +
                        "same on its own: \"not\" and \"no\" belong to it."
                )
            )
        )
    ) + notes.all + trials.all

    /** The table of glucose is only named when it is there. */
    private fun tables() = RecordCopy.tablesFor(record).joinToString("\n\n") { "$it;" }

    suspend fun use(call: ToolCall): ToolResult = when (call.name) {
        "get_days" -> days(call.text("first"), call.text("last"))
        "run_query" -> query(call.text("sql"))
        "log_entry" -> log(call.text("words"))
        else -> notes.use(call) ?: trials.use(call) ?: problem("There is no tool called ${call.name}.")
    }

    private fun days(first: String, last: String): ToolResult {
        val (from, to) = try {
            RippleDay(LocalDate.parse(first)) to RippleDay(LocalDate.parse(last))
        } catch (_: DateTimeException) {
            return problem("Write the days as 2026-12-21.")
        }
        val wanted = record.days.filter { it in from..to }
        done = done.copy(looks = done.looks + Work.Look(first = first, last = last, rows = wanted.size))
        return when {
            from > to -> problem("The first day is after the last.")

            wanted.isEmpty() ->
                ToolResult("Nothing is known of these days. The record runs from ${record.days.first()} on.")

            wanted.size > MOST_DAYS -> problem("That is ${wanted.size} days. At most $MOST_DAYS fit at a time.")

            else -> ToolResult(record.describe(wanted).cut())
        }
    }

    private suspend fun query(sql: String): ToolResult {
        val result = copy.query(sql)
        val rows = result.rows.size.takeIf { result.problem == null }
        done = done.copy(looks = done.looks + Work.Look(query = sql.trim(), rows = rows))
        return result.problem?.let(::problem) ?: ToolResult(result.asTable())
    }

    private suspend fun log(words: String): ToolResult {
        val (message, theirs) = said.asReversed().firstNotNullOfOrNull { message ->
            words.findIn(message.text)?.let { message to it }
        }
            ?: return problem("Those are not the user's words. Copy them exactly from what they wrote to you.")
        val kind = EntryKind.Free(theirs)
        // After trouble with the connection an answer starts over. What was saved before that is not saved again.
        val before = record.entries.find { it.kind == kind && it.createdAt >= message.at.toInstant() }?.id
        val id = before ?: saved.getOrPut(kind) { entries.save(kind, message.at) }
        done = done.copy(logged = (done.logged + id.value).distinct())
        return ToolResult("Saved. The app reads it now, so it isn't in your copy of the record yet.")
    }

    private val saved = mutableMapOf<EntryKind.Free, EntryId>()

    private fun QueryResult.asTable() = buildString {
        appendLine(columns.joinToString(" | "))
        rows.forEach { row -> appendLine(row.joinToString(" | ") { it?.oneLine() ?: "NULL" }) }
        append(if (rows.size == 1) "(1 row)" else "(${rows.size} rows)")
        if (more) append(" There was more, which is left out. A value that was cut ends with ….")
    }

    private companion object {
        const val MOST_DAYS = 31

        fun String.oneLine() = replace(SPACE, " ")

        /**
         * The same words as they stand in [text], where a line break, a capital or another kind of quote may differ.
         * Null when they are not there as whole words.
         */
        fun String.findIn(text: String): String? {
            val words = trim().split(SPACE).filter { it.isNotEmpty() }.ifEmpty { return null }
            val pattern = words.joinToString("\\s+") { word ->
                word.split(QUOTE).joinToString("['’‘]") { if (it.isEmpty()) "" else Regex.escape(it) }
            }
            return Regex("(?<![\\p{L}\\p{N}])$pattern(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).find(text)?.value
        }

        val SPACE = Regex("\\s+")
        val QUOTE = Regex("['’‘]")

        fun String.cut() = if (length > RecordCopy.MOST_TEXT) take(RecordCopy.MOST_TEXT) + "\n$REST_LEFT_OUT" else this

        const val REST_LEFT_OUT = "(The rest is left out. Ask for less at a time.)"
    }
}

internal fun text(description: String) = mapOf("type" to "string", "description" to description)

internal fun ToolCall.text(name: String) = input[name]?.toString().orEmpty()

internal fun problem(text: String) = ToolResult(text, isError = true)
