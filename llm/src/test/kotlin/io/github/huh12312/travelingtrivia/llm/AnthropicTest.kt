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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Claude through the real Anthropic SDK, pointed at a local fake that replays the Messages API's
 * streaming wire format.
 */
class AnthropicTest {
    private val settings = LlmSettings(LlmProvider.ANTHROPIC, TEST_KEY)
    private val request = GenerationRequest("Moomins", notes = "books only", perDifficulty = 2)

    private fun FakeServer.endpoints() = LlmEndpoints(anthropicBaseUrl = url(), maxRetries = 0)

    private fun FakeServer.generate(
        settings: LlmSettings = this@AnthropicTest.settings,
        request: GenerationRequest = this@AnthropicTest.request,
    ) = QuestionGenerators.create(endpoints()).generate(settings, request).run()

    // --- The Messages API streaming format -------------------------------------------------

    private sealed interface Block {
        data class Text(val text: String) : Block
        data object Thinking : Block
        data object Search : Block
        data object SearchResult : Block
        data class SearchError(val code: String) : Block
        data object Fallback : Block
    }

    private fun event(name: String, data: String) = "event: $name\ndata: $data\n\n"

    /** One streamed assistant message: start, each content block with its deltas, then the stop reason. */
    private fun message(
        blocks: List<Block>,
        stopReason: String = "end_turn",
        extraDelta: String = "",
        model: String = "claude-opus-5-6",
    ): MockResponse {
        val out = StringBuilder()
        out += event(
            "message_start",
            """{"type":"message_start","message":{"id":"msg_01","type":"message","role":"assistant","model":"$model","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":25,"output_tokens":1}}}""",
        )
        blocks.forEachIndexed { i, block ->
            fun start(json: String) = event("content_block_start", """{"type":"content_block_start","index":$i,"content_block":$json}""")
            fun delta(json: String) = event("content_block_delta", """{"type":"content_block_delta","index":$i,"delta":$json}""")
            when (block) {
                is Block.Text -> {
                    out += start("""{"type":"text","text":""}""")
                    out += event("ping", """{"type":"ping"}""")
                    val cut = block.text.length / 2
                    out += delta("""{"type":"text_delta","text":${quoted(block.text.substring(0, cut))}}""")
                    out += delta("""{"type":"text_delta","text":${quoted(block.text.substring(cut))}}""")
                }
                Block.Thinking -> {
                    out += start("""{"type":"thinking","thinking":"","signature":""}""")
                    out += delta("""{"type":"signature_delta","signature":"EqQBCgIYAhIM"}""")
                }
                Block.Search -> {
                    out += start("""{"type":"server_tool_use","id":"srvtoolu_01","name":"web_search","input":{}}""")
                    out += delta("""{"type":"input_json_delta","partial_json":"{\"query\": \"moomin"}""")
                    out += delta("""{"type":"input_json_delta","partial_json":" books\"}"}""")
                }
                Block.SearchResult -> out += start(
                    """{"type":"web_search_tool_result","tool_use_id":"srvtoolu_01","content":[{"type":"web_search_result","title":"Moomin","url":"https://example.com/moomin","encrypted_content":"EqgfCioIARgBIiQ3","page_age":"April 30, 2025"}]}""",
                )
                // A failed search is still HTTP 200: `content` is one error object instead of a list.
                is Block.SearchError -> out += start(
                    """{"type":"web_search_tool_result","tool_use_id":"srvtoolu_01","content":{"type":"web_search_tool_result_error","error_code":"${block.code}"}}""",
                )
                Block.Fallback -> out += start(
                    """{"type":"fallback","from":{"model":"claude-opus-5-6"},"to":{"model":"claude-opus-5-5"}}""",
                )
            }
            out += event("content_block_stop", """{"type":"content_block_stop","index":$i}""")
        }
        out += event(
            "message_delta",
            """{"type":"message_delta","delta":{"stop_reason":"$stopReason","stop_sequence":null$extraDelta},"usage":{"output_tokens":90}}""",
        )
        out += event("message_stop", """{"type":"message_stop"}""")
        return sseResponse(out.toString())
    }

    private operator fun StringBuilder.plusAssign(text: String) {
        append(text)
    }

    private fun apiError(status: Int, type: String, message: String = "nope"): MockResponse =
        jsonResponse(status, """{"type":"error","error":{"type":"$type","message":${quoted(message)}},"request_id":"req_011CSHoEeqs5C35K2UUqR7Fy"}""")

    private fun modelInfo(
        id: String = "claude-opus-5-6",
        adaptive: Boolean = true,
        effort: Boolean = true,
        maxTokens: Long = 128_000,
    ): MockResponse = jsonResponse(
        200,
        """{"type":"model","id":"$id","display_name":"Claude","created_at":"2026-10-01T00:00:00Z",
            "max_input_tokens":1000000,"max_tokens":$maxTokens,
            "capabilities":{"batch":{"supported":true},"citations":{"supported":true},"code_execution":{"supported":true},
              "image_input":{"supported":true},"pdf_input":{"supported":true},"structured_outputs":{"supported":true},
              "thinking":{"supported":true,"types":{"adaptive":{"supported":$adaptive},"enabled":{"supported":${!adaptive}},
                "disabled":{"supported":${!adaptive}},"between_tools":{"supported":false}}},
              "effort":{"supported":$effort,"low":{"supported":$effort},"medium":{"supported":$effort},"high":{"supported":$effort},"max":{"supported":$effort}},
              "server_tools":{"supported":true,"web_search":{"supported":true},"code_execution":{"supported":true}}}}""",
    )

    private fun isModels(seen: Seen) = seen.method == "GET" && seen.path.startsWith("/v1/models")

    private fun isResearch(seen: Seen) = seen.json["tools"] != null

    private fun userPrompt(seen: Seen): String = seen.json.list("messages").first().let { first ->
        (first.at("content") as? JsonPrimitive)?.content ?: first.list("content").first().text("text")!!
    }

    private val researchReply = listOf(
        Block.Thinking,
        Block.Text("I'll look that up."),
        Block.Search,
        Block.SearchResult,
        Block.Thinking,
        Block.Text("[common] Moomintroll lives in Moominvalley."),
    )

    private fun happy(seen: Seen): MockResponse = when {
        isModels(seen) -> modelInfo()
        isResearch(seen) -> message(researchReply)
        isReaderPrompt(userPrompt(seen)) -> message(listOf(Block.Thinking, Block.Text(readerReply(userPrompt(seen)))))
        else -> message(listOf(Block.Thinking, Block.Text(Fixtures.batch(difficultyIn(userPrompt(seen)), 3))))
    }

    // --- Tests ----------------------------------------------------------------------------

    @Test
    fun `happy path sends the documented request shape through the SDK`() = FakeServer(::happy).use { server ->
        val events = server.generate()

        val pack = events.done().pack
        assertEquals("moomins", pack.id)
        assertEquals(8, pack.questions.size)

        // The run starts by looking the model up, which checks the key and the model id for free.
        val lookup = server.seen.first()
        assertEquals("GET", lookup.method)
        assertEquals("/v1/models/claude-opus-5-6", lookup.path)

        // Research, four batches, then one second reading of each batch.
        assertEquals(9, server.posts.size)
        server.seen.forEach { seen ->
            val credential = seen.header("x-api-key") ?: seen.header("Authorization")?.removePrefix("Bearer ")
            assertEquals(TEST_KEY, credential, "the key goes in the SDK's auth header")
            assertNotNull(seen.header("anthropic-version"))
        }
        server.posts.forEach { post ->
            assertEquals("/v1/messages", post.path)
            assertEquals("claude-opus-5-6", post.json.text("model"))
            assertEquals(JsonPrimitive(true), post.json["stream"])
            assertEquals(JsonPrimitive(64_000), post.json["max_tokens"])
            assertEquals("adaptive", post.json.text("thinking", "type"))
            assertNull(post.json.at("thinking", "budget_tokens"))
            assertNull(post.json["temperature"])
            // Refusals opt into the server-side fallback.
            assertEquals(JsonPrimitive("default"), post.json["fallbacks"])
            assertContains(post.header("anthropic-beta").orEmpty(), "server-side-fallback-2026-07-01")
            // No prefill: the conversation ends with the user's turn.
            assertEquals(listOf("user"), post.json.list("messages").map { it.text("role") })
        }

        val research = server.posts.first()
        val tool = research.json.list("tools").single()
        assertEquals("web_search_20260318", tool.text("type"))
        assertEquals("web_search", tool.text("name"))
        assertEquals("medium", research.json.text("output_config", "effort"))
        assertNull(research.json.at("output_config", "format"))
        assertContains(research.json.text("system")!!, "fact sheet")
        assertContains(userPrompt(research), "books only")

        val writes = server.posts.drop(1).filterNot { isReaderPrompt(userPrompt(it)) }
        assertEquals(listOf("easy", "medium", "hard", "expert"), writes.map { difficultyIn(userPrompt(it)) })
        writes.forEach { write ->
            assertNull(write.json["tools"])
            assertEquals("high", write.json.text("output_config", "effort"))
            val format = write.json.at("output_config", "format") as JsonObject
            assertEquals("json_schema", format.text("type"))
            assertEquals("object", format.text("schema", "type"))
            assertEquals(JsonPrimitive(false), format.at("schema", "additionalProperties"))
            assertEquals("array", format.text("schema", "properties", "questions", "type"))
            assertEquals(JsonPrimitive(false), format.at("schema", "properties", "questions", "items", "additionalProperties"))
            // Only the text after the last search is the fact sheet; the narration before it is not.
            assertContains(userPrompt(write), "Moomintroll lives in Moominvalley")
            assertFalse("I'll look that up" in userPrompt(write))
        }
    }

    @Test
    fun `the second reader goes through structured output and its rejections count`() = FakeServer { seen ->
        if (!isModels(seen) && !isResearch(seen) && isReaderPrompt(userPrompt(seen))) {
            val reply = readerReply(userPrompt(seen)) { q -> if (q.id == "q1") verdict(q.id, "none") else null }
            message(listOf(Block.Text(reply)))
        } else {
            happy(seen)
        }
    }.use { server ->
        val done = server.generate().done()

        assertEquals(4, done.dropped)
        val reads = server.posts.drop(1).filter { isReaderPrompt(userPrompt(it)) }
        assertEquals(4, reads.size)
        reads.forEach { read ->
            assertNull(read.json["tools"])
            assertEquals("claude-opus-5-6", read.json.text("model"))
            assertEquals("json_schema", read.json.text("output_config", "format", "type"))
            assertEquals("array", read.json.text("output_config", "format", "schema", "properties", "results", "type"))
        }
    }

    @Test
    fun `an older model gets a request it supports`() = FakeServer { seen ->
        when {
            isModels(seen) -> modelInfo("claude-haiku-4-5", adaptive = false, effort = false, maxTokens = 32_000)
            else -> happy(seen)
        }
    }.use { server ->
        server.generate(settings = settings.copy(model = "claude-haiku-4-5")).done()

        server.posts.forEach { post ->
            assertEquals("claude-haiku-4-5", post.json.text("model"))
            assertEquals(JsonPrimitive(32_000), post.json["max_tokens"])
            assertNull(post.json["thinking"])
            assertNull(post.json.at("output_config", "effort"))
            assertNull(post.json["fallbacks"])
        }
        assertEquals("web_search_20250305", server.posts.first().json.list("tools").single().text("type"))
        assertEquals("json_schema", server.posts.last().json.text("output_config", "format", "type"))
    }

    @Test
    fun `a paused research turn is resumed by sending it back unchanged`() {
        var research = 0
        FakeServer { seen ->
            when {
                isModels(seen) -> modelInfo()
                isResearch(seen) -> if (research++ == 0) {
                    message(
                        listOf(Block.Text("Searching."), Block.Search, Block.SearchResult),
                        stopReason = "pause_turn",
                        extraDelta = ""","container":{"id":"container_011CSHo","expires_at":"2026-12-21T23:00:00Z"}""",
                    )
                } else {
                    message(listOf(Block.Text("[fan] Snufkin plays the harmonica.")))
                }
                else -> message(listOf(Block.Text(Fixtures.batch(difficultyIn(userPrompt(seen)), 3))))
            }
        }.use { server ->
            server.generate().done()

            val resumed = server.posts[1]
            // The paused assistant turn is appended as-is, with no extra user message after it.
            assertEquals(listOf("user", "assistant"), resumed.json.list("messages").map { it.text("role") })
            val replayed = resumed.json.list("messages").last().list("content").map { it.text("type") }
            assertEquals(listOf("text", "server_tool_use", "web_search_tool_result"), replayed)
            assertEquals("container_011CSHo", resumed.json.text("container"))
            assertContains(userPrompt(server.posts[2]), "Snufkin plays the harmonica")
        }
    }

    @Test
    fun `stop reasons other than a normal end are handled`() {
        fun writeEndingWith(stopReason: String, blocks: List<Block>, extraDelta: String = "") = FakeServer { seen ->
            when {
                isModels(seen) -> modelInfo()
                isResearch(seen) -> message(researchReply)
                else -> message(blocks, stopReason, extraDelta)
            }
        }

        writeEndingWith(
            "refusal",
            emptyList(),
            ""","stop_details":{"type":"refusal","category":"cyber","explanation":"This request was declined."}""",
        ).use { server ->
            val failed = server.generate().failed()
            assertContains(failed.message, "declined to write about this theme")
            assertContains(failed.message, "This request was declined.")
            assertEquals(2, server.posts.size, "a refusal is not retried")
        }
        writeEndingWith("max_tokens", listOf(Block.Text("""{"description": "x", "questions": [{"prompt": "Cut"""))).use { server ->
            assertContains(server.generate().failed().message, "cut off")
            assertEquals(3, server.posts.size, "a cut-off batch is asked for once more")
        }
        writeEndingWith("schema_enforcement_failed", emptyList()).use { server ->
            assertContains(server.generate().failed().message, "not in the expected format")
            assertEquals(3, server.posts.size, "a schema failure is discarded and asked for once more")
        }
    }

    @Test
    fun `a refused research turn falls back to the model's own knowledge`() = FakeServer { seen ->
        when {
            isModels(seen) -> modelInfo()
            isResearch(seen) -> message(emptyList(), "refusal", ""","stop_details":{"type":"refusal","category":null,"explanation":null}""")
            else -> message(listOf(Block.Text(Fixtures.batch(difficultyIn(userPrompt(seen)), 3))))
        }
    }.use { server ->
        val events = server.generate()
        assertEquals(8, events.done().pack.questions.size)
        assertTrue(events.messages().any { "own knowledge" in it })
    }

    @Test
    fun `error statuses map to friendly messages`() {
        fun failureFor(lookup: MockResponse, post: MockResponse? = null): Pair<List<GenerationProgress>, Int> =
            FakeServer { seen -> if (isModels(seen)) lookup else post ?: happy(seen) }.use { server ->
                val events = server.generate()
                assertFalse(TEST_KEY in events.allText())
                events to server.seen.size
            }

        failureFor(apiError(401, "authentication_error", "invalid x-api-key $TEST_KEY")).let { (events, calls) ->
            assertContains(events.failed().message, "Claude (Anthropic) did not accept that API key")
            assertEquals(1, calls, "a bad key is caught by the model lookup, before any tokens are spent")
        }
        failureFor(apiError(403, "permission_error")).let { (events, _) ->
            assertContains(events.failed().message, "did not accept that API key")
        }
        failureFor(apiError(404, "not_found_error", "model: claude-nope")).let { (events, calls) ->
            assertContains(events.failed().message, "does not have a model called \"claude-opus-5-6\"")
            assertEquals(1, calls)
        }
        failureFor(modelInfo(), apiError(402, "billing_error", "Your credit balance is too low")).let { (events, calls) ->
            assertContains(events.failed().message, "out of credit")
            assertEquals(2, calls, "billing problems stop the run at the first paid call")
        }
        failureFor(modelInfo(), apiError(429, "rate_limit_error")).let { (events, _) ->
            assertContains(events.failed().message, "rate-limiting")
        }
        failureFor(modelInfo(), apiError(529, "overloaded_error", "Overloaded")).let { (events, _) ->
            assertContains(events.failed().message, "having trouble")
        }
        failureFor(modelInfo(), apiError(400, "invalid_request_error", "max_tokens: too large for $TEST_KEY")).let { (events, _) ->
            assertContains(events.failed().message, "rejected the request: max_tokens: too large")
        }
    }

    @Test
    fun `an error event inside the stream is mapped`() = FakeServer { seen ->
        when {
            isModels(seen) -> modelInfo()
            isResearch(seen) -> message(researchReply)
            else -> sseResponse(
                event("message_start", """{"type":"message_start","message":{"id":"msg_01","type":"message","role":"assistant","model":"claude-opus-5-6","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":25,"output_tokens":1}}}""") +
                    event("error", """{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}"""),
            )
        }
    }.use { server ->
        assertContains(server.generate().failed().message, "having trouble")
    }

    @Test
    fun `a stream that stops early is a connection problem`() = FakeServer { seen ->
        when {
            isModels(seen) -> modelInfo()
            isResearch(seen) -> message(researchReply)
            else -> sseResponse(
                event("message_start", """{"type":"message_start","message":{"id":"msg_01","type":"message","role":"assistant","model":"claude-opus-5-6","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":25,"output_tokens":1}}}"""),
            )
        }
    }.use { server ->
        assertContains(server.generate().failed().message, "Could not reach Claude (Anthropic)")
    }

    @Test
    fun `network failure is reported as a connection problem`() {
        val server = FakeServer(::happy)
        val endpoints = server.endpoints()
        server.close()

        val failed = QuestionGenerators.create(endpoints).generate(settings, request).run().failed()

        assertContains(failed.message, "Could not reach Claude (Anthropic)")
    }

    @Test
    fun `testKey and listModels page through the models endpoint`() = FakeServer { seen ->
        val item = { id: String -> """{"type":"model","id":"$id","display_name":"$id","created_at":"2026-10-01T00:00:00Z"}""" }
        if (seen.request.url.queryParameter("after_id") == null) {
            jsonResponse(200, """{"data":[${item("claude-opus-5-6")},${item("claude-haiku-5-5")}],"has_more":true,"first_id":"claude-opus-5-6","last_id":"claude-haiku-5-5"}""")
        } else {
            jsonResponse(200, """{"data":[${item("claude-fable-5-2")}],"has_more":false,"first_id":"claude-fable-5-2","last_id":"claude-fable-5-2"}""")
        }
    }.use { server ->
        val client = QuestionGenerators.client(server.endpoints())
        runBlocking {
            assertEquals(
                listOf("claude-fable-5-2", "claude-haiku-5-5", "claude-opus-5-6"),
                client.listModels(settings).getOrThrow(),
            )
            assertTrue(client.testKey(settings).isSuccess)
        }
        assertTrue(server.seen.all { it.method == "GET" && it.path == "/v1/models" })
        assertEquals("claude-haiku-5-5", server.seen[1].request.url.queryParameter("after_id"))
    }

    @Test
    fun `testKey fails for a rejected key without leaking it`() = FakeServer {
        apiError(401, "authentication_error", "invalid x-api-key: $TEST_KEY")
    }.use { server ->
        val result = runBlocking { QuestionGenerators.client(server.endpoints()).testKey(settings) }

        val failure = assertIs<LlmException>(result.exceptionOrNull())
        assertEquals(LlmErrorKind.AUTH, failure.kind)
        assertFalse(TEST_KEY in failure.message.orEmpty())
        assertFalse(TEST_KEY in failure.stackTraceToString())
    }

    @Test
    fun `research whose every search failed is not passed off as researched`() = FakeServer { seen ->
        if (!isModels(seen) && isResearch(seen)) {
            message(listOf(Block.Search, Block.SearchError("unavailable"), Block.Text("[common] Something half remembered.")))
        } else {
            happy(seen)
        }
    }.use { server ->
        val events = server.generate()

        assertEquals(8, events.done().pack.questions.size)
        assertTrue(events.messages().any { "own knowledge" in it }, events.messages().toString())
        server.posts.drop(1).forEach { assertFalse("half remembered" in userPrompt(it)) }
    }

    @Test
    fun `running out of searches after some worked keeps the fact sheet`() = FakeServer { seen ->
        if (!isModels(seen) && isResearch(seen)) {
            message(listOf(Block.Search, Block.SearchResult, Block.Search, Block.SearchError("max_uses_exceeded"), Block.Text("[fan] A checked fact.")))
        } else {
            happy(seen)
        }
    }.use { server ->
        server.generate().done()
        assertContains(userPrompt(server.posts[1]), "A checked fact.")
    }

    @Test
    fun `a fact sheet finished by the fallback model keeps both halves`() = FakeServer { seen ->
        if (!isModels(seen) && isResearch(seen)) {
            message(listOf(Block.Search, Block.SearchResult, Block.Text("[fan] First half."), Block.Fallback, Block.Text("[fan] Second half.")))
        } else {
            happy(seen)
        }
    }.use { server ->
        server.generate().done()
        val prompt = userPrompt(server.posts[1])
        assertContains(prompt, "First half.")
        assertContains(prompt, "Second half.")
    }

    @Test
    fun `a stream that breaks once does not throw away the research`() {
        var writes = 0
        FakeServer { seen ->
            when {
                isModels(seen) || isResearch(seen) -> happy(seen)
                writes++ == 0 -> sseResponse(
                    event("message_start", """{"type":"message_start","message":{"id":"msg_01","type":"message","role":"assistant","model":"claude-opus-5-6","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":25,"output_tokens":1}}}""") +
                        event("error", """{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}"""),
                )
                else -> happy(seen)
            }
        }.use { server ->
            val endpoints = server.endpoints().copy(maxRetries = 1)
            val events = QuestionGenerators.create(endpoints).generate(settings, request).run()

            assertEquals(8, events.done().pack.questions.size)
            assertEquals(1, server.posts.count { isResearch(it) }, "the research is paid for once")
        }
    }
}
