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
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A conversation through the real client, with a server on this computer that answers the way the API does. */
@RunWith(RobolectricTestRunner::class)
class TalkTest {
    private val server = MockWebServer()
    private val database = inMemoryDatabase()
    private val calls = AiCalls(database, TestClock(Instant.parse("2026-12-21T14:00:00Z")))
    private val keys = testKeys().apply { set("made-up-key") }
    private val claude = ClaudeApi(keys, calls, server.url("/").toString().removeSuffix("/"))
    private val used = mutableListOf<ToolCall>()

    @After
    fun close() {
        server.shutdown()
        database.close()
    }

    @Test
    fun `sends what was said, then what the app has to say, and the tools`() = runBlocking {
        answer("""{"type":"text","text":"Fine."}""")

        assertEquals(ClaudeReply.Ok(Said("Fine."), "claude-opus-5-5"), talk())

        val body = sent()
        assertEquals(listOf("user", "assistant", "user", "system"), body["messages"].map { it["role"].text })
        assertEquals("It is Monday.", body["messages"].last()["content"].text)
        assertEquals(listOf("count", "web_search"), body["tools"].map { it["name"].text })
        val count = body["tools"][0]["input_schema"]
        assertEquals("string", count["properties"]["what"]["type"].text)
        assertEquals(listOf("what"), count["required"].map { it.text })
        assertEquals("2", body["tools"][1]["max_uses"].text)
        assertEquals("ephemeral", body["cache_control"]["type"].text)
        assertEquals("default", body["fallbacks"].text)
    }

    @Test
    fun `uses the tools it is asked to, and sends everything back unchanged`() = runBlocking {
        val thinking = """{"type":"thinking","thinking":"","signature":"abc"}"""
        answer("$thinking,${use("1", "days")},${use("2", "nights")}", stop = "tool_use")
        answer("""{"type":"text","text":"Seven days, no nights."}""")

        val reply = talk {
            if (it.input["what"] == "days") ToolResult("7") else ToolResult("No such thing", isError = true)
        }

        assertEquals("Seven days, no nights.", (reply as ClaudeReply.Ok).answer.text)
        assertEquals(listOf("days", "nights"), used.map { it.input["what"] })
        val first = sent()
        val second = sent()
        assertEquals(first["messages"].toList(), second["messages"].take(4))
        assertEquals(first["tools"], second["tools"])
        assertEquals(first["system"], second["system"])
        val asked = second["messages"][4]["content"]
        assertEquals(listOf("thinking", "tool_use", "tool_use"), asked.map { it["type"].text })
        assertEquals("abc", asked[0]["signature"].text)
        val results = second["messages"][5]["content"]
        assertEquals(listOf("1", "2"), results.map { it["tool_use_id"].text })
        assertEquals(listOf("7", "No such thing"), results.map { it["content"].text })
        assertEquals(listOf("false", "true"), results.map { it["is_error"].text })
    }

    @Test
    fun `goes on after a pause, and says what it searched for and where it is from`() = runBlocking {
        val search = """{"type":"server_tool_use","id":"s1","name":"web_search","input":{"query":"lactose"}}"""
        val found = """{"type":"web_search_tool_result","tool_use_id":"s1","content":[]}"""
        answer("""{"type":"text","text":"One moment."},$search,$found""", stop = "pause_turn", searches = 1)
        val from = """{"type":"web_search_result_location","url":"https://example.org/a","title":"A review",
            "encrypted_index":"x","cited_text":"y"}"""
        answer("""{"type":"text","text":"It takes "},{"type":"text","text":"hours","citations":[$from,$from]}""")

        assertEquals(
            Said(
                "One moment.\n\nIt takes hours",
                listOf("lactose"),
                listOf(Said.Source("A review", "https://example.org/a"))
            ),
            (talk() as ClaudeReply.Ok).answer
        )
        sent()
        assertEquals("the pause goes back as it was", "assistant", sent()["messages"].last()["role"].text)
        // Two requests at 0.84 cents, and one search.
        assertEquals(2 * 8_400L + 10_000, calls.costSince(Instant.EPOCH).first().values.sum())
    }

    @Test
    fun `after enough searches it is told so, and later has no tools left`() = runBlocking {
        answer(use("1", "days"), stop = "tool_use", searches = 2)
        answer(use("2", "days"), stop = "tool_use", searches = 2)
        answer("""{"type":"text","text":"Enough."}""")
        talk()

        sent()
        val second = sent()
        assertEquals("system", second["messages"].last()["role"].text)
        assertFalse("tool_choice" in second.jsonObject)
        val third = sent()
        assertEquals(second["messages"].toList(), third["messages"].take(second["messages"].toList().size))
        assertEquals("said once", "user", third["messages"].last()["role"].text)
        assertEquals("none", third["tool_choice"]["type"].text)
    }

    @Test
    fun `has to answer after so many steps`() = runBlocking {
        repeat(3) { answer(use("$it", "days"), stop = "tool_use") }
        answer("""{"type":"text","text":"This is what I have."}""")

        assertEquals("This is what I have.", (talk() as ClaudeReply.Ok).answer.text)

        val requests = List(4) { sent() }
        assertFalse("tool_choice" in requests[2].jsonObject)
        assertEquals("none", requests[3]["tool_choice"]["type"].text)
    }

    @Test
    fun `an answer that was declined, cut off or empty is none`() = runBlocking {
        answer("", stop = "refusal")
        assertEquals(ClaudeReply.Unusable, talk())
        answer("""{"type":"text","text":"It was"}""", stop = "max_tokens")
        assertEquals(ClaudeReply.Unusable, talk())
        answer("")
        assertEquals(ClaudeReply.Unusable, talk())
    }

    @Test
    fun `what is said between look-ups is left out when only the end counts`() = runBlocking {
        answer("""{"type":"text","text":"Let me look."},${use("1", "count")}""", stop = "tool_use")
        answer("""{"type":"text","text":"A quiet week."}""")
        assertEquals("A quiet week.", (talk(keepsAll = false) as ClaudeReply.Ok).answer.text)
    }

    @Test
    fun `after a model that declined midway, only its text goes back and none of its tools are used`() = runBlocking {
        val mark = """{"type":"fallback","from":{"model":"claude-opus-5-5"},"to":{"model":"claude-opus-4-8"}}"""
        answer("""{"type":"text","text":"So"},${use("1", "days")},$mark,${use("2", "nights")}""", stop = "tool_use")
        answer("""{"type":"text","text":"None."}""")

        talk()

        assertEquals(listOf("nights"), used.map { it.input["what"] })
        sent()
        val messages = sent()["messages"]
        assertEquals(listOf("text", "fallback", "tool_use"), messages[4]["content"].map { it["type"].text })
        assertEquals(listOf("2"), messages[5]["content"].map { it["tool_use_id"].text })
    }

    @Test
    fun `trouble on the way is told as for any request`() = runBlocking {
        answer(use("1", "days"), stop = "tool_use")
        server.enqueue(
            MockResponse().setResponseCode(529).setHeader("content-type", "application/json")
                .setBody("""{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}""")
        )
        assertEquals(ClaudeReply.Busy, talk())
        answer(use("1", "days"), stop = "tool_use")
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertEquals("offline, but a part was paid for", ClaudeReply.Busy, talk())
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertEquals(ClaudeReply.Offline, talk())
        assertTrue("the first request is still written down", calls.costSince(Instant.EPOCH).first().values.sum() > 0)
    }

    private suspend fun talk(
        keepsAll: Boolean = true,
        use: (ToolCall) -> ToolResult = {
            ToolResult("7")
        }
    ) = claude.talk(
        TalkRequest(
            CallPurpose.Conversation,
            instructions = listOf("You are a coach."),
            turns = listOf(
                TalkRequest.Turn(byUser = true, "Hello"),
                TalkRequest.Turn(byUser = false, "Hello to you"),
                TalkRequest.Turn(byUser = true, "How many days?")
            ),
            note = "It is Monday.",
            tools = listOf(
                TalkRequest.Tool("count", "Counts.", mapOf("what" to mapOf("type" to "string")))
            ),
            searches = 2,
            steps = 3,
            keepsAll = keepsAll
        )
    ) {
        used += it
        use(it)
    }

    private fun sent(): JsonElement = Json.parseToJsonElement(server.takeRequest().body.readUtf8())

    private fun use(id: String, what: String) =
        """{"type":"tool_use","id":"$id","name":"count","input":{"what":"$what"}}"""

    private fun answer(content: String, stop: String = "end_turn", searches: Int = 0) = server.enqueue(
        MockResponse().setHeader("content-type", "application/json").setBody(
            """
            {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5","content":[$content],
             "stop_reason":"$stop","stop_sequence":null,
             "usage":{"input_tokens":1000,"cache_read_input_tokens":2000,"cache_creation_input_tokens":400,
                      "output_tokens":100,"iterations":null,
                      "server_tool_use":{"web_search_requests":$searches,"web_fetch_requests":0}}}
            """
        )
    )

    private operator fun JsonElement.get(key: String): JsonElement = jsonObject.getValue(key)

    private operator fun JsonElement.get(index: Int): JsonElement = list.elementAt(index)

    private fun <T> JsonElement.map(change: (JsonElement) -> T): List<T> = list.map(change)

    private fun JsonElement.toList(): List<JsonElement> = list.toList()

    private fun JsonElement.take(count: Int): List<JsonElement> = list.take(count)

    private fun JsonElement.last(): JsonElement = list.last()

    /** As a plain list, or the functions above would call themselves. */
    private val JsonElement.list: List<JsonElement> get() = jsonArray

    private val JsonElement.text: String get() = jsonPrimitive.content
}
