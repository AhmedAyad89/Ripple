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
import com.anthropic.errors.RateLimitException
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
import java.time.Duration
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** [Claude] over the network, straight from the phone with the user's own key. The only code that goes online. */
class ClaudeApi(private val keys: ApiKeys, private val calls: AiCalls, private val baseUrl: String? = null) : Claude {

    override suspend fun ask(request: ClaudeRequest): ClaudeReply = online { client ->
        val message = client.beta().messages().create(request.toParams())
        // The money is spent, so this is written down even if the job has just been stopped.
        withContext(NonCancellable) { log(request.purpose, message) }
        if (message.stopReason().orElse(null) == BetaStopReason.END_TURN) {
            ClaudeReply.Ok(message.text(), message.model().asString())
        } else {
            ClaudeReply.Unusable
        }
    }

    /** Asks whether the key works, for free. The answer shows up in [ApiKeys.state]. */
    suspend fun checkKey() {
        online { client ->
            client.models().retrieve(MODEL)
            ClaudeReply.Unusable
        }
    }

    private suspend fun online(call: suspend (AnthropicClient) -> ClaudeReply): ClaudeReply =
        withContext(Dispatchers.IO) {
            val key = keys.current() ?: return@withContext ClaudeReply.KeyTrouble
            if (key.any { it !in '!'..'~' }) return@withContext ClaudeReply.KeyTrouble
            val client = AnthropicOkHttpClient.builder()
                .apiKey(key)
                .timeout(Duration.ofMinutes(3))
                .apply { baseUrl?.let(::baseUrl) }
                .build()
            try {
                call(client).also { keys.report(key, KeyState.Working) }
            } catch (e: AnthropicException) {
                replyTo(e, key)
            } finally {
                client.close()
            }
        }

    private fun replyTo(e: AnthropicException, key: String): ClaudeReply = when {
        e is UnauthorizedException || e is PermissionDeniedException -> {
            keys.report(key, KeyState.Refused)
            ClaudeReply.KeyTrouble
        }

        e.meansNoCredit() -> {
            keys.report(key, KeyState.OutOfCredit)
            ClaudeReply.KeyTrouble
        }

        e is RateLimitException -> ClaudeReply.Busy

        e is AnthropicServiceException -> if (e.statusCode() in 400..499) ClaudeReply.Unusable else ClaudeReply.Busy

        e is AnthropicIoException -> ClaudeReply.Offline

        else -> ClaudeReply.Unusable
    }

    /** An empty balance comes back as a plain bad request, told apart only by its message. */
    private fun AnthropicException.meansNoCredit(): Boolean {
        if (this is PaymentRequiredException) return true
        return this is BadRequestException && message.orEmpty().contains("credit balance", ignoreCase = true)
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
    }

    companion object {
        /** Reads entries well at low effort, which is what the technical design chose. */
        const val MODEL = "claude-opus-5-5"

        private const val MAX_TOKENS = 16_000L

        private fun ClaudeRequest.toParams(): MessageCreateParams = MessageCreateParams.builder()
            .model(MODEL)
            .maxTokens(MAX_TOKENS)
            .systemOfBetaTextBlockParams(
                instructions.map {
                    BetaTextBlockParam.builder().text(it)
                        .cacheControl(BetaCacheControlEphemeral.builder().build())
                        .build()
                }
            )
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
