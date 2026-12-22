package app.ripple.claude

import app.ripple.data.CallPurpose

/** The one way to reach Claude. Tests swap it for one that plays recorded replies. */
interface Claude {
    /** Asks once, for a JSON answer. */
    suspend fun ask(request: ClaudeRequest): ClaudeReply<String>

    /** Has it say the next thing in a conversation. It may look things up first, each time with [use]. */
    suspend fun talk(request: TalkRequest, use: suspend (ToolCall) -> ToolResult): ClaudeReply<Said>
}

class ClaudeRequest(
    val purpose: CallPurpose,
    /** The same from one request to the next, or nearly, so that it is cached. The part that changes least goes first. */
    val instructions: List<String>,
    val content: List<Part>,
    /** The JSON schema that the reply is held to. */
    val schema: Map<String, Any>
) {
    sealed interface Part

    class Text(val text: String) : Part

    class Photo(val jpeg: ByteArray) : Part
}

class TalkRequest(
    val purpose: CallPurpose,
    /** As in [ClaudeRequest]. */
    val instructions: List<String>,
    /** What was said so far, oldest first. The last is what needs an answer. */
    val turns: List<Turn>,
    /** What the app itself has to say at this point, such as the time. */
    val note: String,
    val tools: List<Tool>,
    /** How many times it may search the web. */
    val searches: Int,
    /** How many times it may use its tools, some of them together, before it has to answer. */
    val steps: Int,
    /** Whether what it says on the way, between its look-ups, belongs to the answer. */
    val keepsAll: Boolean = true
) {
    class Turn(val byUser: Boolean, val text: String)

    /** [input] has a JSON schema for each thing it takes, by name. All but the [optional] must be given. */
    class Tool(
        val name: String,
        val description: String,
        val input: Map<String, Map<String, Any>>,
        val optional: Set<String> = emptySet()
    )
}

/** Claude wants the tool [name] used. Nothing has checked the [input] yet. */
data class ToolCall(val name: String, val input: Map<String, Any?>)

data class ToolResult(val text: String, val isError: Boolean = false)

/** What Claude answered in a conversation, what it searched the web for on the way, and the pages it took from. */
data class Said(val text: String, val searches: List<String> = emptyList(), val sources: List<Source> = emptyList()) {
    data class Source(val title: String, val url: String)
}

sealed interface ClaudeReply<out T> {
    data class Ok<T>(val answer: T, val model: String) : ClaudeReply<T>

    /** Claude declined, or its reply was no good. Asking the same again is unlikely to help. */
    data object Unusable : ClaudeReply<Nothing>

    /** The API would not take the request, and gave this [reason]. Asking the same again is unlikely to help. */
    data class Refused(val reason: String) : ClaudeReply<Nothing>

    /** There was no connection, and nothing was paid for. */
    data object Offline : ClaudeReply<Nothing>

    /** Claude can't answer now: too many requests, or trouble at its end, or midway through a conversation. */
    data object Busy : ClaudeReply<Nothing>

    /** No key, or one that does not work. [ApiKeys.state] says which. */
    data object KeyTrouble : ClaudeReply<Nothing>
}
