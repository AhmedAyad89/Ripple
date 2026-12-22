package app.ripple.coach

import app.ripple.claude.TalkRequest.Tool
import app.ripple.claude.ToolCall
import app.ripple.claude.ToolResult
import app.ripple.core.RippleDay
import app.ripple.data.QueryResult
import app.ripple.data.Record
import app.ripple.data.RecordCopy
import app.ripple.data.Work
import java.time.DateTimeException
import java.time.LocalDate

/** Looks into a copy of the record. */
internal class RecordTools(private val record: Record, private val copy: RecordCopy) : ToolSet {
    private var looks = emptyList<Work.Look>()

    override fun addTo(work: Work) = work.copy(looks = looks)

    override val all: List<Tool> = listOf(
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
        )
    )

    /** The table of glucose is only named when it is there. */
    private fun tables() = RecordCopy.tablesFor(record).joinToString("\n\n") { "$it;" }

    override suspend fun use(call: ToolCall): ToolResult? = when (call.name) {
        "get_days" -> days(call.text("first"), call.text("last"))
        "run_query" -> query(call.text("sql"))
        else -> null
    }

    private fun days(first: String, last: String): ToolResult {
        val (from, to) = try {
            RippleDay(LocalDate.parse(first)) to RippleDay(LocalDate.parse(last))
        } catch (_: DateTimeException) {
            return problem("Write the days as 2026-12-21.")
        }
        val wanted = record.days.filter { it in from..to }
        looks = looks + Work.Look(first = first, last = last, rows = wanted.size)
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
        looks = looks + Work.Look(query = sql.trim(), rows = rows)
        return result.problem?.let(::problem) ?: ToolResult(result.asTable())
    }

    private fun QueryResult.asTable() = buildString {
        appendLine(columns.joinToString(" | "))
        rows.forEach { row -> appendLine(row.joinToString(" | ") { it?.oneLine() ?: "NULL" }) }
        append(if (rows.size == 1) "(1 row)" else "(${rows.size} rows)")
        if (more) append(" There was more, which is left out. A value that was cut ends with ….")
    }

    private companion object {
        const val MOST_DAYS = 31

        fun String.oneLine() = replace(SPACE, " ")

        val SPACE = Regex("\\s+")

        fun String.cut() = if (length > RecordCopy.MOST_TEXT) take(RecordCopy.MOST_TEXT) + "\n$REST_LEFT_OUT" else this

        const val REST_LEFT_OUT = "(The rest is left out. Ask for less at a time.)"
    }
}
