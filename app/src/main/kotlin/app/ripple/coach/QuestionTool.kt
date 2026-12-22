package app.ripple.coach

import app.ripple.claude.TalkRequest.Tool
import app.ripple.claude.ToolCall
import app.ripple.claude.ToolResult
import app.ripple.data.Work

/** Lets the coach leave one question in the conversation, but not while an earlier one [isOpen]. */
internal class QuestionTool(private val isOpen: Boolean) : ToolSet {
    var question: String? = null
        private set

    override fun addTo(work: Work) = work

    override val all: List<Tool> = listOf(
        Tool(
            NAME,
            "Leaves one short question for the user in the conversation. They see it when they next open it.",
            mapOf("question" to text("The question, with what it is about, in one to three sentences."))
        )
    )

    override suspend fun use(call: ToolCall): ToolResult? {
        if (call.name != NAME) return null
        if (isOpen) return problem("They have not answered your last question yet. Don't add another.")
        if (question != null) return problem("One question is enough.")
        question = call.text("question").trim().ifEmpty { return problem("There is no question.") }
        return ToolResult("It will be there.")
    }

    private companion object {
        const val NAME = "leave_question"
    }
}
