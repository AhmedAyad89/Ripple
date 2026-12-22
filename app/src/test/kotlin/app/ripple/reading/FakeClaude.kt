package app.ripple.reading

import app.ripple.claude.Claude
import app.ripple.claude.ClaudeReply
import app.ripple.claude.ClaudeRequest
import app.ripple.claude.Said
import app.ripple.claude.TalkRequest
import app.ripple.claude.ToolCall
import app.ripple.claude.ToolResult

/** Plays made-up replies in order, and keeps what it was asked. */
class FakeClaude : Claude {
    val asked = mutableListOf<ClaudeRequest>()
    private val replies = ArrayDeque<suspend () -> ClaudeReply<String>>()

    val talks = mutableListOf<TalkRequest>()
    private val talk = ArrayDeque<suspend (suspend (ToolCall) -> ToolResult) -> ClaudeReply<Said>>()

    override suspend fun ask(request: ClaudeRequest): ClaudeReply<String> {
        asked += request
        return checkNotNull(replies.removeFirstOrNull()) { "Nobody told what to answer" }()
    }

    override suspend fun talk(request: TalkRequest, use: suspend (ToolCall) -> ToolResult): ClaudeReply<Said> {
        talks += request
        return checkNotNull(talk.removeFirstOrNull()) { "Nobody told what to say" }(use)
    }

    fun answers(vararg replies: ClaudeReply<String>) = replies.forEach { reply -> this.replies += { reply } }

    /** Answers with [json], after [meanwhile] has happened. */
    fun answers(json: String, meanwhile: suspend () -> Unit = {}) {
        replies += {
            meanwhile()
            ClaudeReply.Ok(json, "claude-opus-5-5")
        }
    }

    /** Says what comes out of [turn], which can use the tools it is given. */
    fun says(turn: suspend (use: suspend (ToolCall) -> ToolResult) -> ClaudeReply<Said>) {
        talk += turn
    }

    fun says(text: String) = says { ClaudeReply.Ok(Said(text), "claude-opus-5-5") }
}

val ClaudeRequest.words: String get() = content.filterIsInstance<ClaudeRequest.Text>().joinToString("\n") { it.text }
