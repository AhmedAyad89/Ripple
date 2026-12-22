package app.ripple.coach

import app.ripple.claude.TalkRequest.Tool
import app.ripple.claude.ToolCall
import app.ripple.claude.ToolResult
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.data.Entries
import app.ripple.data.Message
import app.ripple.data.Record
import app.ripple.data.Work

/** The one thing the coach can add to the record: an entry in the user's own words, found in what they [said]. */
internal class LogTool(private val record: Record, private val entries: Entries, private val said: List<Message>) :
    ToolSet {
    private var logged = emptyList<Long>()

    override fun addTo(work: Work) = work.copy(logged = logged)

    override val all: List<Tool> = listOf(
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
    )

    override suspend fun use(call: ToolCall): ToolResult? =
        if (call.name == "log_entry") log(call.text("words")) else null

    private suspend fun log(words: String): ToolResult {
        val (message, theirs) = said.asReversed().firstNotNullOfOrNull { message ->
            words.findIn(message.text)?.let { message to it }
        }
            ?: return problem("Those are not the user's words. Copy them exactly from what they wrote to you.")
        val kind = EntryKind.Free(theirs)
        // After trouble with the connection an answer starts over. What was saved before that is not saved again.
        val before = record.entries.find { it.kind == kind && it.createdAt >= message.at.toInstant() }?.id
        val id = before ?: saved.getOrPut(kind) { entries.save(kind, message.at) }
        logged = (logged + id.value).distinct()
        return ToolResult("Saved. The app reads it now, so it isn't in your copy of the record yet.")
    }

    private val saved = mutableMapOf<EntryKind.Free, EntryId>()

    private companion object {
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
    }
}
