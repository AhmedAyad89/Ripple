package app.ripple.claude

import com.anthropic.core.JsonValue
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral
import com.anthropic.models.beta.messages.BetaContentBlock
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaMessageParam
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTool
import com.anthropic.models.beta.messages.BetaToolChoiceNone
import com.anthropic.models.beta.messages.BetaToolResultBlockParam
import com.anthropic.models.beta.messages.BetaWebSearchTool20260318
import com.anthropic.models.beta.messages.MessageCreateParams

/** Thinking included. An answer is a few hundred, and a long look through the record a few thousand. */
private const val MAX_TOKENS = 12_000L

private const val NO_MORE_SEARCHES = "You have searched the web enough for this answer. Don't search again."

/**
 * Has Claude answer [request], using tools as often as it asks to. Each step sends everything before it again, so what
 * has been sent is never changed: Claude's thinking only counts in the conversation it was made in.
 * [send] makes one request. Null when what came back is no answer.
 */
internal suspend fun converse(
    request: TalkRequest,
    use: suspend (ToolCall) -> ToolResult,
    send: suspend (MessageCreateParams) -> BetaMessage
): Said? {
    val messages = request.turns.map {
        if (it.byUser) BetaMessageParam.ofUser(it.text) else BetaMessageParam.ofAssistant(it.text)
    }.toMutableList()
    messages += BetaMessageParam.ofSystem(request.note)

    val said = mutableListOf<BetaContentBlock>()
    var searches = 0L
    for (step in 0..request.steps) {
        // Its searches are only limited within one request, so that it could make as many again in the next one.
        val mayUseTools = step < request.steps && (request.searches == 0 || searches < 2 * request.searches)
        val message = send(request.toParams(messages, mayUseTools))
        val content = message.content().withoutDeclined()
        said += content
        val before = searches
        searches += message.usage().serverToolUse().map { it.webSearchRequests() }.orElse(0)
        when (message.stopReason().orElse(null)) {
            BetaStopReason.END_TURN -> return said.toSaid(request.keepsAll).takeIf { it.text.isNotBlank() }

            // It has searched for long, and goes on when it is sent the same again.
            BetaStopReason.PAUSE_TURN -> messages += content.toMessage()

            BetaStopReason.TOOL_USE -> {
                messages += content.toMessage()
                messages += BetaMessageParam.ofUserOfContentBlockParams(
                    content.mapNotNull { it.toolUse().orElse(null) }.map { call ->
                        val input = call._input().convert(Map::class.java).orEmpty()
                        val result = use(ToolCall(call.name(), input.mapKeys { it.key.toString() }))
                        BetaContentBlockParam.ofToolResult(
                            BetaToolResultBlockParam.builder()
                                .toolUseId(call.id())
                                .content(result.text)
                                .isError(result.isError)
                                .build()
                        )
                    }
                )
                if (request.searches in before + 1..searches) messages += BetaMessageParam.ofSystem(NO_MORE_SEARCHES)
            }

            else -> return null
        }
    }
    return null
}

private fun TalkRequest.toParams(messages: List<BetaMessageParam>, mayUseTools: Boolean): MessageCreateParams =
    MessageCreateParams.builder()
        .model(ClaudeApi.MODEL)
        .maxTokens(MAX_TOKENS)
        .systemOfBetaTextBlockParams(cached(instructions))
        .messages(messages)
        // The conversation too, so that the next step doesn't pay for all of it again.
        .cacheControl(BetaCacheControlEphemeral.builder().build())
        .apply { tools.forEach { addTool(it.toParam()) } }
        .apply { if (searches > 0) addTool(webSearch(searches)) }
        .apply { if (!mayUseTools) toolChoice(BetaToolChoiceNone.builder().build()) }
        .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).build())
        .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
        .fallbacksDefault()
        .build()

private fun webSearch(most: Int) = BetaWebSearchTool20260318.builder()
    .maxUses(most.toLong())
    // Otherwise it would sift the results with code, in a container that every later step has to name.
    .allowedCallers(listOf(BetaWebSearchTool20260318.AllowedCaller.DIRECT))
    .build()

private fun TalkRequest.Tool.toParam(): BetaTool = BetaTool.builder()
    .name(name)
    .description(description)
    .inputSchema(
        BetaTool.InputSchema.builder()
            .properties(
                BetaTool.InputSchema.Properties.builder()
                    .putAllAdditionalProperties(input.mapValues { JsonValue.from(it.value) })
                    .build()
            )
            .required(input.keys.filter { it !in optional })
            .build()
    )
    .build()

private fun List<BetaContentBlock>.toMessage() = BetaMessageParam.ofAssistantOfContentBlockParams(map { it.toParam() })

/**
 * When Claude declined midway and another model went on, only the text of the first may be sent back, and the tools it
 * asked for are not to be used. The mark between the two stays where it was.
 */
private fun List<BetaContentBlock>.withoutDeclined(): List<BetaContentBlock> {
    val mark = indexOfLast { it.isFallback() }
    return filterIndexed { index, block -> index >= mark || block.isText() || block.isFallback() }
}

private fun List<BetaContentBlock>.toSaid(keepsAll: Boolean): Said {
    val lastLook = indexOfLast { it.isToolUse() || it.isServerToolUse() || it.isWebSearchToolResult() }
    val text = StringBuilder()
    val sources = mutableListOf<Said.Source>()
    forEachIndexed { index, block ->
        val part = block.text().orElse(null)?.takeIf { keepsAll || index > lastLook } ?: return@forEachIndexed
        // Text that names its sources comes in pieces that belong together. After anything else a new paragraph starts.
        if (text.isNotEmpty() && !get(index - 1).isText()) text.append("\n\n")
        text.append(part.text())
        part.citations().orElse(emptyList()).mapNotNull { it.webSearchResultLocation().orElse(null) }.forEach {
            sources += Said.Source(it.title().orElse(it.url()), it.url())
        }
    }
    val searches = mapNotNull { it.serverToolUse().orElse(null) }.mapNotNull {
        it._input().convert(Map::class.java)?.get("query")?.toString()
    }
    return Said(text.toString().trim(), searches, sources.distinctBy { it.url })
}
