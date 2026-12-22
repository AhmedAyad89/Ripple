package app.ripple.claude

import app.ripple.data.AiCalls
import app.ripple.data.CallPurpose
import app.ripple.data.TestClock
import app.ripple.data.inMemoryDatabase
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The real client against a server on this computer, which answers the way the API does. */
@RunWith(RobolectricTestRunner::class)
class ClaudeApiTest {
    private val server = MockWebServer()
    private val database = inMemoryDatabase()
    private val calls = AiCalls(database, TestClock(Instant.parse("2026-12-21T14:00:00Z")))
    private val keys = testKeys().apply { set("made-up-key") }
    private val claude = ClaudeApi(keys, calls, server.url("/").toString().removeSuffix("/"))

    @After
    fun close() {
        server.shutdown()
        database.close()
    }

    @Test
    fun `asks with the photo first and the unchanging parts cached`() = runBlocking {
        answer(200, message("""{"type":"text","text":"{\"a\":1}"}"""))

        assertEquals(ClaudeReply.Ok("""{"a":1}""", "claude-opus-5-5"), ask())

        val sent = server.takeRequest()
        assertEquals("Bearer made-up-key", sent.getHeader("Authorization"))
        val body = Json.parseToJsonElement(sent.body.readUtf8())
        assertEquals("claude-opus-5-5", body["model"].jsonPrimitive.content)
        assertEquals("low", body["output_config"]["effort"].jsonPrimitive.content)
        assertEquals("object", body["output_config"]["format"]["schema"]["type"].jsonPrimitive.content)
        assertEquals("default", body["fallbacks"].jsonPrimitive.content)
        assertEquals(
            listOf("Read this.", "Known foods"),
            body["system"].jsonArray.map {
                it["text"].jsonPrimitive.content
            }
        )
        assertTrue(body["system"].jsonArray.all { it["cache_control"]["type"].jsonPrimitive.content == "ephemeral" })
        val content = body["messages"].jsonArray.single()["content"].jsonArray
        assertEquals(listOf("image", "text"), content.map { it["type"].jsonPrimitive.content })
        assertEquals("AQID", content[0]["source"]["data"].jsonPrimitive.content)
    }

    @Test
    fun `writes down what a request cost`() = runBlocking {
        answer(200, message("""{"type":"text","text":"{}"}"""))
        ask()
        // 1000 in, 2000 from the cache, 400 into it, 100 out, at 4, 0.20, 5 and 20 dollars a million.
        assertEquals(4_000L + 400 + 2_000 + 2_000, cost())
    }

    @Test
    fun `a request passed on to another model counts both tries and keeps the second answer`() = runBlocking {
        val content = """
            {"type":"text","text":"I can't"},
            {"type":"fallback","from":{"model":"claude-opus-5-5"},"to":{"model":"claude-opus-4-8"}},
            {"type":"text","text":"{}"}
        """
        val tries = """
            {"type":"message","model":"claude-opus-5-5","input_tokens":1000,"output_tokens":10,
             "cache_read_input_tokens":0,"cache_creation_input_tokens":0,"cache_creation":null},
            {"type":"fallback_message","model":"claude-opus-4-8","input_tokens":1000,"output_tokens":100,
             "cache_read_input_tokens":0,"cache_creation_input_tokens":0,"cache_creation":null}
        """
        answer(200, message(content, model = "claude-opus-4-8", tries = "[$tries]"))

        assertEquals(ClaudeReply.Ok("{}", "claude-opus-4-8"), ask())
        assertEquals(4_000L + 200 + 5_000 + 2_500, cost())
    }

    @Test
    fun `a declined or cut off reply is unusable but still paid for`() = runBlocking {
        answer(200, message("", stop = "refusal"))
        assertEquals(ClaudeReply.Unusable, ask())
        answer(200, message("""{"type":"text","text":"{\"a"}""", stop = "max_tokens"))
        assertEquals(ClaudeReply.Unusable, ask())
        assertEquals(2 * 8_400L, cost())
    }

    @Test
    fun `tells a bad key from an empty balance, and notices when it works again`() = runBlocking {
        answer(401, error("authentication_error", "invalid x-api-key"))
        assertEquals(ClaudeReply.KeyTrouble, ask())
        assertEquals(KeyState.Refused, keys.state.value)

        answer(400, error("invalid_request_error", "Your credit balance is too low to access the Anthropic API."))
        assertEquals(ClaudeReply.KeyTrouble, ask())
        assertEquals(KeyState.OutOfCredit, keys.state.value)

        answer(
            200,
            """{"type":"model","id":"claude-opus-5-5","display_name":"Opus","created_at":"2026-01-01T00:00:00Z"}"""
        )
        claude.checkKey()
        assertEquals("a key that is accepted may still have no credit", KeyState.OutOfCredit, keys.state.value)

        answer(200, message("""{"type":"text","text":"{}"}"""))
        ask()
        assertEquals(KeyState.Working, keys.state.value)
    }

    @Test
    fun `trouble that passes is told from trouble that doesn't`() = runBlocking {
        answer(529, error("overloaded_error", "Overloaded"))
        assertEquals(ClaudeReply.Busy, ask())
        listOf(429, 404, 408, 409, 500).forEach {
            answer(it, error("some_error", "Not now"))
            assertEquals(ClaudeReply.Busy, ask())
        }
        answer(400, error("invalid_request_error", "Could not process image"))
        assertEquals("its reason is passed on", ClaudeReply.Refused("Could not process image"), ask())
        answer(413, "<html>Too large</html>")
        assertEquals(ClaudeReply.Refused("HTTP 413"), ask())
        assertEquals(KeyState.Working, keys.state.value)

        server.shutdown()
        assertEquals(ClaudeReply.Offline, ask())
    }

    @Test
    fun `a spending limit counts as no credit, not as a bad entry`() = runBlocking {
        listOf("API usage limits", "workspace API usage limits").forEach {
            keys.set("made-up-key")
            answer(400, error("invalid_request_error", "You have reached your specified $it."))
            assertEquals(ClaudeReply.KeyTrouble, ask())
            assertEquals(KeyState.OutOfCredit, keys.state.value)
        }
    }

    @Test
    fun `without a key nothing is sent`() = runBlocking {
        keys.set("")
        assertEquals(ClaudeReply.KeyTrouble, ask())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `checking a key costs nothing`() = runBlocking {
        answer(401, error("authentication_error", "invalid x-api-key"))
        claude.checkKey()
        assertEquals("/v1/models/claude-opus-5-5", server.takeRequest().path?.substringBefore("?"))
        assertEquals(KeyState.Refused, keys.state.value)
        assertEquals(0L, cost())

        keys.set("another-made-up-key")
        answer(400, error("invalid_request_error", "This key needs a workspace"))
        claude.checkKey()
        assertEquals(KeyState.Refused, keys.state.value)
        assertEquals("not the entry's fault", ClaudeReply.KeyTrouble, ask())
    }

    private suspend fun ask() = claude.ask(
        ClaudeRequest(
            CallPurpose.Reading,
            instructions = listOf("Read this.", "Known foods"),
            content = listOf(ClaudeRequest.Photo(byteArrayOf(1, 2, 3)), ClaudeRequest.Text("lentil soup")),
            schema = mapOf("type" to "object")
        )
    )

    private suspend fun cost() = calls.costSince(Instant.EPOCH).first().values.sum()

    /** The same answer to every request from here on. */
    private fun answer(status: Int, body: String) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse()
                .setResponseCode(status)
                .setHeader("content-type", "application/json")
                .setBody(body)
        }
    }

    private fun error(type: String, message: String) =
        """{"type":"error","error":{"type":"$type","message":"$message"},"request_id":"req_1"}"""

    private fun message(
        content: String,
        stop: String = "end_turn",
        model: String = "claude-opus-5-5",
        tries: String = "null"
    ) = """
        {"id":"msg_1","type":"message","role":"assistant","model":"$model","content":[$content],
         "stop_reason":"$stop","stop_sequence":null,
         "usage":{"input_tokens":1000,"cache_read_input_tokens":2000,"cache_creation_input_tokens":400,
                  "output_tokens":100,"iterations":$tries}}
    """

    private operator fun JsonElement?.get(key: String): JsonElement = this!!.jsonObject.getValue(key)
}
