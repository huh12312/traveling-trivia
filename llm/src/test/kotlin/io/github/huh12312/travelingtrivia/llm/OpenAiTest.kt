package io.github.huh12312.travelingtrivia.llm

import io.github.huh12312.travelingtrivia.llm.internal.OpenAiBackend
import io.github.huh12312.travelingtrivia.llm.internal.PipelineQuestionGenerator
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import mockwebserver3.MockResponse
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** OpenAI over a local fake of the Responses API. */
class OpenAiTest {
    private val settings = LlmSettings(LlmProvider.OPENAI, TEST_KEY)
    private val request = GenerationRequest("Moomins", notes = "books only", perDifficulty = 2)

    private fun FakeServer.endpoints(maxRetries: Int = 0) = LlmEndpoints(openAiBaseUrl = url("/v1"), maxRetries = maxRetries)

    private fun FakeServer.generate(
        settings: LlmSettings = this@OpenAiTest.settings,
        request: GenerationRequest = this@OpenAiTest.request,
        maxRetries: Int = 0,
    ) = QuestionGenerators.create(endpoints(maxRetries)).generate(settings, request).run()

    /** A streamed Responses API reply whose final event carries the whole response, as the real API sends it. */
    private fun completed(text: String, searched: Boolean = false): MockResponse {
        val search = if (searched) {
            """{"type":"web_search_call","id":"ws_1","status":"completed","action":{"type":"search","query":"moomins"}},"""
        } else {
            ""
        }
        val response = """{"id":"resp_1","object":"response","status":"completed","error":null,"incomplete_details":null,
            "model":"gpt-6.3-astra","output":[{"type":"reasoning","id":"rs_1","summary":[]},$search
            {"id":"msg_1","type":"message","role":"assistant","status":"completed",
             "content":[{"type":"output_text","text":${quoted(text)},"annotations":[],"logprobs":[]}]}],
            "usage":{"input_tokens":10,"output_tokens":20,"total_tokens":30}}""".replace("\n", " ")
        return sseResponse(
            """
            |event: response.created
            |data: {"type":"response.created","response":{"id":"resp_1","object":"response","status":"in_progress","output":[]},"sequence_number":0}
            |
            |event: response.output_text.delta
            |data: {"type":"response.output_text.delta","item_id":"msg_1","output_index":1,"content_index":0,"delta":"partial","sequence_number":1}
            |
            |event: response.completed
            |data: {"type":"response.completed","response":$response,"sequence_number":2}
            |
            |
            """.trimMargin(),
        )
    }

    private fun isResearch(seen: Seen) = seen.json["tools"] != null

    private fun happy(seen: Seen): MockResponse = when {
        isResearch(seen) -> completed("[common] Moomintroll lives in Moominvalley.", searched = true)
        isReaderPrompt(seen.json.text("input")!!) -> completed(readerReply(seen.json.text("input")!!))
        else -> completed(Fixtures.batch(difficultyIn(seen.json.text("input")!!), 3))
    }

    private fun error(status: Int, code: String?, type: String, message: String = "provider says no"): MockResponse =
        jsonResponse(status, """{"error":{"message":${quoted(message)},"type":"$type","param":null,"code":${code?.let(::quoted) ?: "null"}}}""")

    @Test
    fun `happy path sends research with web search and each batch with a strict schema`() = FakeServer(::happy).use { server ->
        val events = server.generate()

        val pack = events.done().pack
        assertEquals("moomins", pack.id)
        assertEquals(8, pack.questions.size)
        assertEquals(listOf("moo-e-001", "moo-e-002", "moo-m-001"), pack.questions.take(3).map { it.id })

        assertEquals(9, server.seen.size)
        server.seen.forEach { seen ->
            assertEquals("POST", seen.method)
            assertEquals("/v1/responses", seen.path)
            assertEquals("Bearer $TEST_KEY", seen.header("Authorization"))
            assertContains(seen.header("Content-Type").orEmpty(), "application/json")
            assertEquals("gpt-6.3-astra", seen.json.text("model"))
            assertEquals(JsonPrimitive(true), seen.json["stream"])
            assertEquals(JsonPrimitive(false), seen.json["store"])
            // Left to the model's own defaults so any model id the player types stays valid.
            assertNull(seen.json["max_output_tokens"])
            assertNull(seen.json["temperature"])
        }

        val research = server.seen.first()
        assertEquals("web_search", research.json.list("tools").single().text("type"))
        assertNull(research.json["text"])
        assertContains(research.json.text("instructions")!!, "fact sheet")
        assertContains(research.json.text("input")!!, "Moomins")
        assertContains(research.json.text("input")!!, "books only")

        val writes = server.seen.drop(1).filterNot { isReaderPrompt(it.json.text("input")!!) }
        assertEquals(listOf("easy", "medium", "hard", "expert"), writes.map { difficultyIn(it.json.text("input")!!) })
        writes.forEach { write ->
            assertNull(write.json["tools"])
            val format = write.json.at("text", "format") as JsonObject
            assertEquals("json_schema", format.text("type"))
            assertEquals("trivia_questions", format.text("name"))
            assertEquals(JsonPrimitive(true), format["strict"])
            assertEquals("object", format.text("schema", "type"))
            assertEquals(JsonPrimitive(false), format.at("schema", "additionalProperties"))
            val item = format.at("schema", "properties", "questions", "items") as JsonObject
            assertEquals(
                setOf("prompt", "answer", "aliases", "distractors", "fillIn", "explanation", "tags"),
                (item["properties"] as JsonObject).keys,
            )
            // Strict mode needs every property listed as required.
            assertEquals((item["properties"] as JsonObject).keys, item.list("required").map { (it as JsonPrimitive).content }.toSet())
            assertContains(write.json.text("input")!!, "Moomintroll lives in Moominvalley")
        }
    }

    @Test
    fun `the second reader goes through structured output and its rejections count`() = FakeServer { seen ->
        val input = seen.json.text("input")!!
        if (isReaderPrompt(input)) {
            completed(readerReply(input) { q -> if (q.id == "q1") verdict(q.id, "none") else null })
        } else {
            happy(seen)
        }
    }.use { server ->
        val done = server.generate().done()

        assertEquals(4, done.dropped)
        val reads = server.seen.filter { isReaderPrompt(it.json.text("input")!!) }
        assertEquals(4, reads.size)
        reads.forEach { read ->
            assertNull(read.json["tools"])
            assertEquals("gpt-6.3-astra", read.json.text("model"))
            assertEquals("json_schema", read.json.text("text", "format", "type"))
            assertEquals("array", read.json.text("text", "format", "schema", "properties", "results", "type"))
        }
    }

    @Test
    fun `a rate-limited second reader keeps the questions already paid for`() = FakeServer { seen ->
        if (isReaderPrompt(seen.json.text("input")!!)) error(429, "rate_limit_exceeded", "rate_limit_error") else happy(seen)
    }.use { server ->
        val events = server.generate()

        assertEquals(8, events.done().pack.questions.size)
        assertEquals(4, events.messages().count { "Double-check skipped" in it })
    }

    @Test
    fun `the player's model id is used when set`() = FakeServer(::happy).use { server ->
        server.generate(settings = settings.copy(model = " gpt-6.2-sol "))

        assertTrue(server.seen.all { it.json.text("model") == "gpt-6.2-sol" })
    }

    @Test
    fun `a plain JSON reply is read as well as a stream`() = FakeServer { seen ->
        val text = if (isResearch(seen)) "[fan] A fact." else Fixtures.batch(difficultyIn(seen.json.text("input")!!), 3)
        jsonResponse(200, """{"id":"resp_1","status":"completed","output":[{"type":"message","role":"assistant","content":[{"type":"output_text","text":${quoted(text)}}]}]}""")
    }.use { server ->
        assertEquals(8, server.generate().done().pack.questions.size)
    }

    @Test
    fun `an invalid key is reported without leaking it`() = FakeServer {
        error(401, "invalid_api_key", "invalid_request_error", "Incorrect API key provided: $TEST_KEY. You can find your API key at https://platform.openai.com/account/api-keys.")
    }.use { server ->
        val events = server.generate()

        assertContains(events.failed().message, "OpenAI did not accept that API key")
        assertFalse(TEST_KEY in events.allText())
        assertEquals(1, server.seen.size, "an auth failure must stop the run at the first call")
    }

    @Test
    fun `quota errors are told apart from rate limits`() {
        FakeServer { error(429, "insufficient_quota", "insufficient_quota", "You exceeded your current quota") }.use { server ->
            assertContains(server.generate().failed().message, "out of credit")
            assertEquals(1, server.seen.size)
        }
        FakeServer { error(429, "credit_balance_exhausted", "insufficient_quota") }.use { server ->
            assertContains(server.generate().failed().message, "out of credit")
        }
        FakeServer { error(429, "rate_limit_exceeded", "rate_limit_error") }.use { server ->
            assertContains(server.generate().failed().message, "rate-limiting")
            // Research fell back to the model's own knowledge, then the first batch hit the limit too.
            assertEquals(2, server.seen.size)
        }
    }

    @Test
    fun `an unknown model is reported by name`() = FakeServer {
        error(404, "model_not_found", "invalid_request_error", "The model `gpt-nope` does not exist or you do not have access to it.")
    }.use { server ->
        val failed = server.generate(settings = settings.copy(model = "gpt-nope")).failed()

        assertContains(failed.message, "does not have a model called \"gpt-nope\"")
        assertEquals(1, server.seen.size)
    }

    @Test
    fun `a refusal is reported as one`() = FakeServer { seen ->
        if (isResearch(seen)) {
            completed("[common] A fact.")
        } else {
            sseResponse(
                """
                |event: response.completed
                |data: {"type":"response.completed","response":{"id":"resp_1","status":"completed","output":[{"type":"message","role":"assistant","content":[{"type":"refusal","refusal":"I can't help with that."}]}]}}
                |
                |
                """.trimMargin(),
            )
        }
    }.use { server ->
        assertContains(server.generate().failed().message, "declined to write about this theme")
    }

    @Test
    fun `a reply cut off at the token limit is retried once and then reported`() = FakeServer { seen ->
        if (isResearch(seen)) {
            completed("[common] A fact.")
        } else {
            sseResponse(
                """
                |event: response.incomplete
                |data: {"type":"response.incomplete","response":{"id":"resp_1","status":"incomplete","incomplete_details":{"reason":"max_output_tokens"},"output":[]}}
                |
                |
                """.trimMargin(),
            )
        }
    }.use { server ->
        assertContains(server.generate().failed().message, "cut off")
        assertEquals(3, server.seen.size, "research, the easy batch, and one retry of it")
    }

    @Test
    fun `invalid JSON in a reply is retried and then reported`() = FakeServer { seen ->
        if (isResearch(seen)) completed("[common] A fact.") else completed("""{"description": "x", "questions": [{"prompt": "Unterminated""")
    }.use { server ->
        assertContains(server.generate().failed().message, "not in the expected format")
        assertEquals(3, server.seen.size)
    }

    @Test
    fun `a failure reported inside the stream is mapped`() = FakeServer { seen ->
        if (isResearch(seen)) {
            completed("[common] A fact.")
        } else {
            sseResponse(
                """
                |event: response.failed
                |data: {"type":"response.failed","response":{"id":"resp_1","status":"failed","error":{"code":"server_error","message":"The model failed. key=$TEST_KEY"},"output":[]}}
                |
                |
                """.trimMargin(),
            )
        }
    }.use { server ->
        val events = server.generate()
        assertContains(events.failed().message, "having trouble")
        assertFalse(TEST_KEY in events.allText())
    }

    @Test
    fun `a model without web search falls back to its own knowledge`() = FakeServer { seen ->
        if (isResearch(seen)) {
            error(400, null, "invalid_request_error", "Hosted tool 'web_search' is not supported with this model.")
        } else {
            completed(Fixtures.batch(difficultyIn(seen.json.text("input")!!), 3))
        }
    }.use { server ->
        val events = server.generate()

        assertEquals(8, events.done().pack.questions.size)
        assertTrue(events.messages().any { "own knowledge" in it })
        assertContains(server.seen[1].json.text("input")!!, "No fact sheet is available")
    }

    @Test
    fun `server errors are retried before giving up`() {
        var calls = 0
        FakeServer { seen ->
            calls++
            if (calls <= 2) error(503, "server_is_overloaded", "service_unavailable_error") else happy(seen)
        }.use { server ->
            // Built directly so the test can shrink the wait between retries.
            val backend = OpenAiBackend(server.url("/v1"), maxRetries = 2, retryBaseMillis = 1)
            val events = PipelineQuestionGenerator { backend }.generate(settings, request.copy(webResearch = false)).run()
            assertEquals(8, events.done().pack.questions.size)
            assertEquals(10, server.seen.size)
        }
    }

    @Test
    fun `network failure is reported as a connection problem`() {
        val server = FakeServer(::happy)
        val endpoints = server.endpoints()
        server.close()

        val failed = QuestionGenerators.create(endpoints).generate(settings, request).run().failed()

        assertContains(failed.message, "Could not reach OpenAI")
    }

    @Test
    fun `testKey and listModels use the models endpoint`() = FakeServer { seen ->
        assertEquals("GET", seen.method)
        jsonResponse(200, """{"object":"list","data":[{"id":"gpt-6.3-astra","object":"model","created":1,"owned_by":"openai"},
            {"id":"text-embedding-4","object":"model"},{"id":"gpt-6-luna","object":"model"},{"id":"gpt-6-realtime","object":"model"}]}""")
    }.use { server ->
        val client = QuestionGenerators.client(server.endpoints())
        runBlocking {
            assertTrue(client.testKey(settings).isSuccess)
            assertEquals(listOf("gpt-6-luna", "gpt-6.3-astra"), client.listModels(settings).getOrThrow())
        }
        assertEquals("/v1/models", server.seen.first().path)
        assertEquals("Bearer $TEST_KEY", server.seen.first().header("Authorization"))
    }

    @Test
    fun `testKey reports a bad key as a failure that is safe to show`() = FakeServer {
        error(401, "invalid_api_key", "invalid_request_error", "Incorrect API key provided: $TEST_KEY")
    }.use { server ->
        val result = runBlocking { QuestionGenerators.client(server.endpoints()).testKey(settings) }

        val failure = assertIs<LlmException>(result.exceptionOrNull())
        assertEquals(LlmErrorKind.AUTH, failure.kind)
        assertFalse(TEST_KEY in failure.message.orEmpty())
        assertFalse(TEST_KEY in failure.stackTraceToString())
    }

    @Test
    fun `a missing key is caught before any request`() = FakeServer(::happy).use { server ->
        val result = runBlocking { QuestionGenerators.client(server.endpoints()).testKey(settings.copy(apiKey = "")) }

        assertEquals(LlmErrorKind.AUTH, assertIs<LlmException>(result.exceptionOrNull()).kind)
        assertEquals(0, server.seen.size)
    }

    @Test
    fun `web searches are capped`() = FakeServer(::happy).use { server ->
        server.generate().done()
        assertEquals(JsonPrimitive(20), server.seen.first().json["max_tool_calls"])
        assertTrue(server.seen.drop(1).none { "max_tool_calls" in it.json })
    }

    @Test
    fun `a redirect to another host does not carry the key`() = FakeServer(::happy).use { elsewhere ->
        // Read values one by one: Headers.toString() masks Authorization.
        fun carriesKey(seen: Seen) = seen.request.headers.any { (_, value) -> TEST_KEY in value }
        // 127.0.0.1 and localhost are different hosts to the HTTP client.
        fun redirecting() = FakeServer { seen ->
            jsonResponse(307, "", "Location" to elsewhere.url(seen.target).replace("localhost", "127.0.0.1"))
        }
        LlmProvider.entries.forEach { provider ->
            redirecting().use { server ->
                val endpoints = LlmEndpoints(server.url(), server.url("/v1"), server.url("/api/v1"), maxRetries = 0)
                runBlocking { QuestionGenerators.client(endpoints).testKey(LlmSettings(provider, TEST_KEY)) }
                assertTrue(carriesKey(server.seen.first()), "the provider itself does get the key")
            }
        }
        assertTrue(elsewhere.seen.isNotEmpty(), "the redirect was never followed, so this proves nothing")
        elsewhere.seen.forEach { assertFalse(carriesKey(it) || TEST_KEY in it.target) }
    }
}
