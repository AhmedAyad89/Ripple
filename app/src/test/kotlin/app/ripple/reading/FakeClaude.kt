package app.ripple.reading

import app.ripple.claude.Claude
import app.ripple.claude.ClaudeReply
import app.ripple.claude.ClaudeRequest

/** Plays made-up replies in order, and keeps what it was asked. */
class FakeClaude : Claude {
    val asked = mutableListOf<ClaudeRequest>()
    private val replies = ArrayDeque<suspend () -> ClaudeReply>()

    override suspend fun ask(request: ClaudeRequest): ClaudeReply {
        asked += request
        return checkNotNull(replies.removeFirstOrNull()) { "Nobody told what to answer" }()
    }

    fun answers(vararg replies: ClaudeReply) = replies.forEach { reply -> this.replies += { reply } }

    /** Answers with [json], after [meanwhile] has happened. */
    fun answers(json: String, meanwhile: suspend () -> Unit = {}) {
        replies += {
            meanwhile()
            ClaudeReply.Ok(json, "claude-opus-5-5")
        }
    }
}

val ClaudeRequest.words: String get() = content.filterIsInstance<ClaudeRequest.Text>().joinToString("\n") { it.text }
