package app.ripple.claude

import app.ripple.data.CallPurpose

/** The one way to reach Claude. Tests swap it for one that plays recorded replies. */
interface Claude {
    suspend fun ask(request: ClaudeRequest): ClaudeReply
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

sealed interface ClaudeReply {
    data class Ok(val json: String, val model: String) : ClaudeReply

    /** Claude declined, or the request or its reply was no good. Asking the same again is unlikely to help. */
    data object Unusable : ClaudeReply

    data object Offline : ClaudeReply

    /** Claude can't answer now: too many requests, or trouble at its end. */
    data object Busy : ClaudeReply

    /** No key, or one that does not work. [ApiKeys.state] says which. */
    data object KeyTrouble : ClaudeReply
}
