package io.github.huh12312.travelingtrivia.llm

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

/** OpenRouter over a local fake of its chat completions API. */
class OpenRouterTest {
    private val settings = LlmSettings(LlmProvider.OPENROUTER, TEST_KEY)
    private val request = GenerationRequest("Moomins", perDifficulty = 2)

    private fun FakeServer.endpoints() = LlmEndpoints(openRouterBaseUrl = url("/api/v1"), maxRetries = 0)

    private fun FakeServer.generate(settings: LlmSettings = this@OpenRouterTest.settings) =
        QuestionGenerators.create(endpoints()).generate(settings, request).run()

    /** A streamed completion split over several chunks, with the keep-alive comment OpenRouter sends. */
    private fun streamed(text: String, finish: String = "stop"): MockResponse {
        val cut = text.length / 2
        fun chunk(content: String, finishReason: String?) =
            """data: {"id":"gen-1","object":"chat.completion.chunk","created":1,"model":"anthropic/claude-opus-5.6","choices":[{"index":0,"delta":{"role":"assistant","content":${quoted(content)}},"finish_reason":${finishReason?.let(::quoted) ?: "null"}}]}"""
        return sseResponse(
            listOf(
                ": OPENROUTER PROCESSING",
                chunk(text.substring(0, cut), null),
                chunk(text.substring(cut), null),
                chunk("", finish),
                """data: {"id":"gen-1","object":"chat.completion.chunk","choices":[],"usage":{"prompt_tokens":1,"completion_tokens":2,"total_tokens":3}}""",
                "data: [DONE]",
            ).joinToString("\n\n", postfix = "\n\n"),
        )
    }

    private fun isResearch(seen: Seen) = seen.json["tools"] != null

    private fun userPrompt(seen: Seen) = seen.json.list("messages").last().text("content")!!

    private fun happy(seen: Seen): MockResponse =
        when {
            isResearch(seen) -> streamed("[common] Moomintroll lives in Moominvalley.")
            isReaderPrompt(userPrompt(seen)) -> streamed(readerReply(userPrompt(seen)))
            else -> streamed(Fixtures.batch(difficultyIn(userPrompt(seen)), 3))
        }

    private fun error(status: Int, message: String, metadata: String = "{}"): MockResponse =
        jsonResponse(status, """{"error":{"code":$status,"message":${quoted(message)},"metadata":$metadata}}""")

    @Test
    fun `happy path uses the web search server tool and a JSON schema response format`() = FakeServer(::happy).use { server ->
        val pack = server.generate().done().pack

        assertEquals(8, pack.questions.size)
        assertEquals(9, server.seen.size)
        server.seen.forEach { seen ->
            assertEquals("POST", seen.method)
            assertEquals("/api/v1/chat/completions", seen.path)
            assertEquals("Bearer $TEST_KEY", seen.header("Authorization"))
            assertEquals("anthropic/claude-opus-5.6", seen.json.text("model"))
            assertEquals(JsonPrimitive(true), seen.json["stream"])
            assertEquals(JsonPrimitive(32_000), seen.json["max_completion_tokens"])
            val messages = seen.json.list("messages")
            assertEquals(listOf("system", "user"), messages.map { it.text("role") })
            // The deprecated ways of turning search on must not be used.
            assertNull(seen.json["plugins"])
            assertFalse(seen.json.text("model")!!.endsWith(":online"))
        }

        val research = server.seen.first()
        assertEquals("openrouter:web_search", research.json.list("tools").single().text("type"))
        assertNull(research.json["response_format"])
        assertContains(research.json.list("messages").first().text("content")!!, "fact sheet")

        val writes = server.seen.drop(1).filterNot { isReaderPrompt(userPrompt(it)) }
        assertEquals(listOf("easy", "medium", "hard", "expert"), writes.map { difficultyIn(userPrompt(it)) })
        writes.forEach { write ->
            assertNull(write.json["tools"])
            assertEquals("json_schema", write.json.text("response_format", "type"))
            val schema = write.json.at("response_format", "json_schema") as JsonObject
            assertEquals("trivia_questions", schema.text("name"))
            assertEquals(JsonPrimitive(true), schema["strict"])
            assertEquals("array", schema.text("schema", "properties", "questions", "type"))
            assertContains(userPrompt(write), "Moomintroll lives in Moominvalley")
        }
    }

    @Test
    fun `the second reader goes through structured output and its rejections count`() = FakeServer { seen ->
        if (!isResearch(seen) && isReaderPrompt(userPrompt(seen))) {
            streamed(readerReply(userPrompt(seen)) { q -> if (q.id == "q1") verdict(q.id, "none") else null })
        } else {
            happy(seen)
        }
    }.use { server ->
        val done = server.generate().done()

        assertEquals(4, done.dropped)
        val reads = server.seen.drop(1).filter { isReaderPrompt(userPrompt(it)) }
        assertEquals(4, reads.size)
        reads.forEach { read ->
            assertNull(read.json["tools"])
            assertEquals("anthropic/claude-opus-5.6", read.json.text("model"))
            assertEquals("json_schema", read.json.text("response_format", "type"))
            assertEquals("array", read.json.text("response_format", "json_schema", "schema", "properties", "results", "type"))
        }
    }

    @Test
    fun `a non-streamed reply is read too, including content given as parts`() = FakeServer { seen ->
        val text = if (isResearch(seen)) "[fan] A fact." else Fixtures.batch(difficultyIn(userPrompt(seen)), 3)
        jsonResponse(200, """{"id":"gen-1","object":"chat.completion","choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":[{"type":"text","text":${quoted(text)}}]}}]}""")
    }.use { server ->
        assertEquals(8, server.generate().done().pack.questions.size)
    }

    @Test
    fun `error statuses map to friendly messages`() {
        fun failureFor(response: MockResponse): Pair<String, Int> = FakeServer { response }.use { server ->
            val events = server.generate()
            assertFalse(TEST_KEY in events.allText())
            events.failed().message to server.seen.size
        }

        failureFor(error(401, "No auth credentials found")).let { (message, calls) ->
            assertContains(message, "OpenRouter did not accept that API key")
            assertEquals(1, calls)
        }
        failureFor(error(402, "Insufficient credits")).let { (message, calls) ->
            assertContains(message, "out of credit")
            assertEquals(1, calls)
        }
        failureFor(error(404, "No endpoints found for nope/model")).let { (message, _) ->
            assertContains(message, "does not have a model called")
            assertContains(message, "No endpoints found for nope/model")
        }
        assertContains(failureFor(error(429, "Rate limit exceeded")).first, "rate-limiting")
        assertContains(failureFor(error(502, "Provider returned error")).first, "having trouble")
        assertContains(
            failureFor(error(403, "Input flagged", """{"reasons":["violence"],"flagged_input":"...","provider_name":"x"}""")).first,
            "declined to write about this theme",
        )
        assertContains(failureFor(error(403, "Key lacks permission")).first, "did not accept that API key")
    }

    @Test
    fun `an error delivered mid-stream is mapped`() = FakeServer { seen ->
        if (isResearch(seen)) {
            streamed("[common] A fact.")
        } else {
            sseResponse(
                """
                |data: {"id":"gen-1","choices":[{"index":0,"delta":{"content":"{\"descr"},"finish_reason":null}]}
                |
                |data: {"id":"gen-1","error":{"code":429,"message":"Rate limit exceeded for $TEST_KEY","metadata":{"error_type":"rate_limit_exceeded"}},"choices":[{"index":0,"delta":{"content":""},"finish_reason":"error"}]}
                |
                |
                """.trimMargin(),
            )
        }
    }.use { server ->
        val events = server.generate()
        assertContains(events.failed().message, "rate-limiting")
        assertFalse(TEST_KEY in events.allText())
    }

    @Test
    fun `a reply that hits the length limit is retried once and then reported`() = FakeServer { seen ->
        if (isResearch(seen)) streamed("[common] A fact.") else streamed("""{"description": "x", "questions": [""", finish = "length")
    }.use { server ->
        assertContains(server.generate().failed().message, "cut off")
        assertEquals(3, server.seen.size)
    }

    @Test
    fun `a stream that stops without finishing is a connection problem`() = FakeServer { seen ->
        if (isResearch(seen)) {
            streamed("[common] A fact.")
        } else {
            sseResponse("""data: {"id":"gen-1","choices":[{"index":0,"delta":{"content":"{"},"finish_reason":null}]}""" + "\n\n")
        }
    }.use { server ->
        assertContains(server.generate().failed().message, "Could not reach OpenRouter")
    }

    @Test
    fun `a rejected token cap is retried with the provider default`() = FakeServer { seen ->
        if (seen.json["max_completion_tokens"] != null) error(400, "max_tokens is too large for this model") else happy(seen)
    }.use { server ->
        assertEquals(8, server.generate().done().pack.questions.size)
        assertEquals(18, server.seen.size)
        assertNull(server.seen[1].json["max_completion_tokens"])
        // Everything else is unchanged on the second try.
        assertEquals(server.seen[0].json - "max_completion_tokens", server.seen[1].json)
    }

    @Test
    fun `testKey asks about the key itself and listModels returns ids sorted`() = FakeServer { seen ->
        when (seen.path) {
            "/api/v1/key" -> jsonResponse(200, """{"data":{"label":"sk-or-...","usage":1.5,"limit":null,"is_free_tier":false}}""")
            "/api/v1/models" -> jsonResponse(200, """{"data":[{"id":"openai/gpt-6.3-astra"},{"id":"anthropic/claude-opus-5.6"},{"id":"google/gemini-3.8-flash"}]}""")
            else -> jsonResponse(404, "{}")
        }
    }.use { server ->
        val client = QuestionGenerators.client(server.endpoints())
        runBlocking {
            assertTrue(client.testKey(settings).isSuccess)
            assertEquals(
                listOf("anthropic/claude-opus-5.6", "google/gemini-3.8-flash", "openai/gpt-6.3-astra"),
                client.listModels(settings).getOrThrow(),
            )
        }
        assertEquals(listOf("/api/v1/key", "/api/v1/models"), server.seen.map { it.path })
        assertTrue(server.seen.all { it.method == "GET" && it.header("Authorization") == "Bearer $TEST_KEY" })
    }

    @Test
    fun `testKey fails for a rejected key`() = FakeServer { error(401, "Invalid API key $TEST_KEY") }.use { server ->
        val result = runBlocking { QuestionGenerators.client(server.endpoints()).testKey(settings) }

        val failure = assertIs<LlmException>(result.exceptionOrNull())
        assertEquals(LlmErrorKind.AUTH, failure.kind)
        assertFalse(TEST_KEY in failure.message.orEmpty())
    }

    @Test
    fun `a refusal sent as a 403 is not mistaken for a bad key`() = FakeServer { seen ->
        if (isResearch(seen)) error(403, "The provider declined.", """{"error_type":"refusal","provider_name":"Anthropic"}""") else happy(seen)
    }.use { server ->
        val events = server.generate()
        assertEquals(8, events.done().pack.questions.size)
        assertTrue(events.messages().any { "own knowledge" in it })
    }

    @Test
    fun `a model with no tool-capable endpoint still writes questions`() = FakeServer { seen ->
        if (isResearch(seen)) error(404, "No endpoints found that support tool use.") else happy(seen)
    }.use { server ->
        val events = server.generate()
        assertEquals(8, events.done().pack.questions.size)
        assertTrue(events.messages().any { "cannot search the web" in it })
    }

    @Test
    fun `a token cap no endpoint can meet is dropped`() = FakeServer { seen ->
        // OpenRouter only routes to endpoints that support the requested length.
        if (seen.json["max_completion_tokens"] != null) error(404, "No endpoints found that can handle the requested parameters.") else happy(seen)
    }.use { server ->
        assertEquals(8, server.generate().done().pack.questions.size)
    }

    @Test
    fun `searches are capped in the way native Claude search honours`() = FakeServer(::happy).use { server ->
        server.generate().done()
        val tool = server.seen.first().json.list("tools").single()
        assertEquals(JsonPrimitive(10), tool.at("parameters", "max_uses"))
    }
}
