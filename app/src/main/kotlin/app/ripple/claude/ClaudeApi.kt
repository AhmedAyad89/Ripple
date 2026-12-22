package app.ripple.claude

import app.ripple.data.AiCalls
import app.ripple.data.CallPurpose
import app.ripple.data.TokenUse
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.BadRequestException
import com.anthropic.errors.PaymentRequiredException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaImageBlockParam
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTextBlockParam
import com.anthropic.models.beta.messages.MessageCreateParams
import java.io.InterruptedIOException
import java.time.Duration
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** [Claude] over the network, straight from the phone with the user's own key. The only code that goes online. */
class ClaudeApi(private val keys: ApiKeys, private val calls: AiCalls, private val baseUrl: String? = null) : Claude {

    override suspend fun ask(request: ClaudeRequest): ClaudeReply<String> = answer(READING_TIME) { client, key ->
        val message = client.send(request.toParams(), request.purpose, key)
        if (message.stopReason().orElse(null) == BetaStopReason.END_TURN) {
            ClaudeReply.Ok(message.text(), message.model().asString())
        } else {
            ClaudeReply.Unusable
        }
    }

    override suspend fun talk(request: TalkRequest, use: suspend (ToolCall) -> ToolResult): ClaudeReply<Said> {
        var model: String? = null
        val reply = answer(TALKING_TIME) { client, key ->
            val said = converse(request, use) { params ->
                client.send(params, request.purpose, key).also { model = it.model().asString() }
            }
            if (said == null) ClaudeReply.Unusable else ClaudeReply.Ok(said, model ?: MODEL)
        }
        // Once a part was paid for, losing the connection is no longer something to try again without end.
        return if (reply == ClaudeReply.Offline && model != null) ClaudeReply.Busy else reply
    }

    private suspend fun <T> answer(
        time: Duration,
        call: suspend (AnthropicClient, String) -> ClaudeReply<T>
    ): ClaudeReply<T> = online(time) { client, key ->
        // With a refused key every entry would look faulty. It is asked about again, for free, in case that has changed.
        if (keys.state.value == KeyState.Refused) {
            if (!accepts(client, key)) return@online ClaudeReply.KeyTrouble
            keys.report(key, KeyState.Working)
        }
        call(client, key)
    }

    private suspend fun AnthropicClient.send(
        params: MessageCreateParams,
        purpose: CallPurpose,
        key: String
    ): BetaMessage {
        val message = beta().messages().create(params)
        keys.report(key, KeyState.Working)
        // The money is spent, so this is written down even if the job has just been stopped.
        withContext(NonCancellable) { log(purpose, message) }
        return message
    }

    /**
     * Asks whether the key is accepted, for free. If it isn't, that shows up in [ApiKeys.state]. Whether there is credit
     * only shows once something is read.
     */
    suspend fun checkKey() {
        online<Nothing>(READING_TIME) { client, key ->
            accepts(client, key)
            ClaudeReply.Unusable
        }
    }

    private fun accepts(client: AnthropicClient, key: String): Boolean = try {
        client.models().retrieve(MODEL)
        true
    } catch (e: BadRequestException) {
        if (e.meansNoCredit()) throw e
        // Nothing else in this request can be wrong. A key for a whole organization may end up here.
        keys.report(key, KeyState.Refused)
        false
    }

    /** [time] is the longest that one request may take. */
    private suspend fun <T> online(
        time: Duration,
        call: suspend (AnthropicClient, String) -> ClaudeReply<T>
    ): ClaudeReply<T> = withContext(Dispatchers.IO) {
        val key = keys.current() ?: return@withContext ClaudeReply.KeyTrouble
        if (key.any { it !in '!'..'~' }) return@withContext ClaudeReply.KeyTrouble
        val client = AnthropicOkHttpClient.builder()
            .apiKey(key)
            .timeout(time)
            // The job tries again by itself. A second go here would be paid for without being written down.
            .maxRetries(0)
            .apply { baseUrl?.let(::baseUrl) }
            .build()
        try {
            call(client, key)
        } catch (e: AnthropicException) {
            replyTo(e, key)
        } finally {
            client.close()
        }
    }

    private fun replyTo(e: AnthropicException, key: String): ClaudeReply<Nothing> = when {
        e is UnauthorizedException || e is PermissionDeniedException -> {
            keys.report(key, KeyState.Refused)
            ClaudeReply.KeyTrouble
        }

        e.meansNoCredit() -> {
            keys.report(key, KeyState.OutOfCredit)
            ClaudeReply.KeyTrouble
        }

        // Only these are about what was sent. Any other refusal is worth another go later.
        e is AnthropicServiceException ->
            if (e.statusCode() in REQUEST_FAULTS) ClaudeReply.Refused(e.reason()) else ClaudeReply.Busy

        // A reply that took too long says nothing about the connection, so it must not hold up the other entries.
        e is AnthropicIoException -> if (e.cause is InterruptedIOException) ClaudeReply.Busy else ClaudeReply.Offline

        else -> ClaudeReply.Unusable
    }

    /** What the API itself says is wrong. */
    private fun AnthropicServiceException.reason(): String {
        // Something on the way may have answered in place of the API, in any form.
        val error = runCatching { body().convert(Map::class.java)?.get("error") as? Map<*, *> }.getOrNull()
        return error?.get("message")?.toString() ?: "HTTP ${statusCode()}"
    }

    /** An empty balance or a spending limit comes back as a plain bad request, told apart only by its message. */
    private fun AnthropicException.meansNoCredit(): Boolean {
        if (this is PaymentRequiredException) return true
        return this is BadRequestException && NO_CREDIT.any { message.orEmpty().contains(it, ignoreCase = true) }
    }

    private suspend fun log(purpose: CallPurpose, message: BetaMessage) {
        val usage = message.usage()
        // When a request was declined and passed on to another model, each try is listed with its own model and tokens.
        val tries = usage.iterations().orElse(emptyList()).map {
            val model = it.model().map { model -> model.asString() }.orElse(message.model().asString())
            model to
                TokenUse(it.inputTokens(), it.cacheReadInputTokens(), it.cacheCreationInputTokens(), it.outputTokens())
        }.ifEmpty {
            val tokens = TokenUse(
                usage.inputTokens(),
                usage.cacheReadInputTokens().orElse(0),
                usage.cacheCreationInputTokens().orElse(0),
                usage.outputTokens()
            )
            listOf(message.model().asString() to tokens)
        }
        tries.forEach { (model, tokens) -> calls.log(purpose, model, tokens, costMicroDollars(model, tokens)) }
        val searches = usage.serverToolUse().map { it.webSearchRequests() }.orElse(0)
        if (searches > 0) calls.log(purpose, "web search", TokenUse(0, 0, 0, 0), searches * SEARCH_MICRO_DOLLARS)
    }

    companion object {
        /** Reads entries well at low effort, which is what the technical design chose. */
        const val MODEL = "claude-opus-5-5"

        /** Thinking included. A long reading takes about a thousand, and this many still fit in the time allowed. */
        private const val MAX_TOKENS = 6_000L

        private val READING_TIME = Duration.ofMinutes(3)

        /** A request that takes longer may still be paid for, and is then missing in the log of what it cost. */
        private val TALKING_TIME = Duration.ofMinutes(4)

        /** Bad request, too large, unprocessable. */
        private val REQUEST_FAULTS = setOf(400, 413, 422)

        private val NO_CREDIT = listOf("credit balance", "API usage limits")

        private fun ClaudeRequest.toParams(): MessageCreateParams = MessageCreateParams.builder()
            .model(MODEL)
            .maxTokens(MAX_TOKENS)
            .systemOfBetaTextBlockParams(cached(instructions))
            .addUserMessageOfContentBlockParams(content.map { it.toBlock() })
            .outputConfig(
                BetaOutputConfig.builder()
                    .effort(BetaOutputConfig.Effort.LOW)
                    .format(BetaJsonOutputFormat.builder().schema(schemaOf(schema)).build())
                    .build()
            )
            // Its safety check sometimes declines an innocent photo. The API then asks another model by itself.
            .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
            .fallbacksDefault()
            .build()

        private fun ClaudeRequest.Part.toBlock(): BetaContentBlockParam = when (this) {
            is ClaudeRequest.Text -> BetaContentBlockParam.ofText(BetaTextBlockParam.builder().text(text).build())

            is ClaudeRequest.Photo -> BetaContentBlockParam.ofImage(
                BetaImageBlockParam.builder().source(
                    BetaBase64ImageSource.builder()
                        .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
                        .data(Base64.getEncoder().encodeToString(jpeg))
                        .build()
                ).build()
            )
        }

        private fun schemaOf(schema: Map<String, Any>) = BetaJsonOutputFormat.Schema.builder()
            .putAllAdditionalProperties(schema.mapValues { JsonValue.from(it.value) })
            .build()

        /** What the model that answered wrote. Text before a fallback block is what a declined try left behind. */
        private fun BetaMessage.text() = content()
            .takeLastWhile { !it.isFallback() }
            .mapNotNull { it.text().orElse(null)?.text() }
            .joinToString("")
    }
}

internal fun cached(instructions: List<String>): List<BetaTextBlockParam> = instructions.map {
    BetaTextBlockParam.builder().text(it).cacheControl(BetaCacheControlEphemeral.builder().build()).build()
}
