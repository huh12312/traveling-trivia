package io.github.huh12312.travelingtrivia.llm

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertIs
import kotlin.test.fail

/** A key shaped like a real one, so tests can assert it never leaks. */
internal const val TEST_KEY = "sk-test-SECRET-0123456789abcdef"

internal fun quoted(text: String): String = JsonPrimitive(text).toString()

internal object Fixtures {
    /** One valid question as JSON. [seed] keeps prompts and options distinct across a run. */
    fun question(seed: String, index: Int): String = """
        {"prompt": "In the $seed set, what is the name of item number $index?",
         "answer": "Answer $seed $index",
         "aliases": ["Alt $seed $index"],
         "distractors": ["Wrong A $seed $index", "Wrong B $seed $index", "Wrong C $seed $index"],
         "fillIn": true,
         "explanation": "Item $index of the $seed set is called Answer $seed $index.",
         "tags": ["items"]}
    """.trimIndent()

    fun batch(seed: String, count: Int, description: String = "A pack made by a test."): String =
        """{"description": ${quoted(description)}, "questions": [${(1..count).joinToString(",") { question(seed, it) }}]}"""
}

/** Collects a generation to its end, failing the test if it hangs. */
internal fun Flow<GenerationProgress>.run(): List<GenerationProgress> = runBlocking {
    withTimeout(30_000) { toList() }
}

internal fun List<GenerationProgress>.done(): GenerationProgress.Done =
    assertIs<GenerationProgress.Done>(last(), "expected Done but the run ended with ${last()}")

internal fun List<GenerationProgress>.failed(): GenerationProgress.Failed =
    assertIs<GenerationProgress.Failed>(last(), "expected Failed but the run ended with ${last()}")

internal fun List<GenerationProgress>.messages(): List<String> =
    filterIsInstance<GenerationProgress.Working>().map { it.message }

/** Every string a player could be shown, for leak checks. */
internal fun List<GenerationProgress>.allText(): String = joinToString("\n") {
    when (it) {
        is GenerationProgress.Working -> it.message
        is GenerationProgress.Failed -> it.message
        is GenerationProgress.Done -> it.pack.toString()
    }
}

/** A request the fake server received, with its JSON body parsed. */
internal class Seen(val request: RecordedRequest) {
    val path: String get() = request.url.encodedPath
    val target: String get() = request.target
    val method: String get() = request.method
    val text: String = request.body?.utf8().orEmpty()
    val json: JsonObject by lazy { Json.parseToJsonElement(text).jsonObject }
    fun header(name: String): String? = request.headers[name]
}

/** A fake provider: [answer] picks the reply for each request, and every request is kept for assertions. */
internal class FakeServer(private val answer: (Seen) -> MockResponse) : AutoCloseable {
    val seen = CopyOnWriteArrayList<Seen>()
    private val server = MockWebServer()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val item = Seen(request)
                seen += item
                return try {
                    answer(item)
                } catch (e: Throwable) {
                    MockResponse.Builder().code(599).body("fake server script failed: $e").build()
                }
            }
        }
        server.start()
    }

    fun url(path: String = ""): String = server.url("/").toString().trimEnd('/') + path

    val posts: List<Seen> get() = seen.filter { it.method == "POST" }

    override fun close() = server.close()
}

internal fun jsonResponse(code: Int, body: String, vararg headers: Pair<String, String>): MockResponse =
    MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body)
        .apply { headers.forEach { addHeader(it.first, it.second) } }.build()

internal fun sseResponse(body: String): MockResponse =
    MockResponse.Builder().code(200).addHeader("Content-Type", "text/event-stream").body(body).build()

internal fun JsonElement?.at(vararg path: String): JsonElement? =
    path.fold(this) { node, key -> (node as? JsonObject)?.get(key) }

internal fun JsonElement?.text(vararg path: String): String? = (at(*path) as? JsonPrimitive)?.content

internal fun JsonElement?.list(vararg path: String): JsonArray =
    at(*path) as? JsonArray ?: fail("no array at ${path.joinToString(".")} in $this")

/** A second-reader request, told apart from research and writing by its question list. */
internal fun isReaderPrompt(prompt: String): Boolean = "<questions>" in prompt

/** A question as the second reader was shown it; [options] is letter to text. */
internal data class Shown(val id: String, val prompt: String, val options: Map<String, String>) {
    fun letterOf(prefix: String): String? = options.entries.firstOrNull { it.value.startsWith(prefix) }?.key
}

internal fun shownIn(prompt: String): List<Shown> =
    Json.parseToJsonElement(prompt.substringAfter("<questions>").substringBefore("</questions>").trim()).jsonArray.map { item ->
        Shown(
            item.text("id")!!,
            item.text("prompt")!!,
            (item.at("options") as JsonObject).mapValues { (it.value as JsonPrimitive).content },
        )
    }

internal fun verdict(
    id: String,
    choice: String,
    otherDefensible: Boolean = false,
    ambiguous: Boolean = false,
    givesAway: Boolean = false,
    outdated: Boolean = false,
): String = """{"id": "$id", "choice": "$choice", "otherDefensible": $otherDefensible, "ambiguous": $ambiguous, "givesAway": $givesAway, "outdated": $outdated}"""

/**
 * A reader that agrees with every [Fixtures] question (whose answer starts "Answer "). [judge] may
 * answer differently for a question, or return null to fall back to agreeing. Questions it cannot
 * solve get no entry.
 */
internal fun readerReply(prompt: String, judge: (Shown) -> String? = { null }): String {
    val results = shownIn(prompt).mapNotNull { q -> judge(q) ?: q.letterOf("Answer ")?.let { verdict(q.id, it) } }
    return """{"results": [${results.joinToString(",")}]}"""
}

/** Which difficulty a write request asked for, read from the user prompt. */
internal fun difficultyIn(prompt: String): String =
    Regex("Difficulty for this batch: (\\w+)").find(prompt)?.groupValues?.get(1) ?: fail("no difficulty in: $prompt")
