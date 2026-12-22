package io.github.huh12312.travelingtrivia.llm

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import io.github.huh12312.travelingtrivia.llm.GenerationProgress.Stage
import io.github.huh12312.travelingtrivia.llm.internal.CallContext
import io.github.huh12312.travelingtrivia.llm.internal.PipelineQuestionGenerator
import io.github.huh12312.travelingtrivia.llm.internal.ProviderBackend
import io.github.huh12312.travelingtrivia.llm.internal.ProviderSession
import io.github.huh12312.travelingtrivia.llm.internal.failure
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The provider-independent pipeline, driven by a scripted backend (no HTTP). */
class PipelineTest {
    private val settings = LlmSettings(LlmProvider.OPENAI, TEST_KEY)
    private val context = CallContext(settings)

    /** Records what the pipeline asked for and replies from [onResearch] and [onWrite]. */
    private inner class Script(
        val onResearch: () -> String = { "[common] A fact." },
        val onWrite: (difficulty: String, call: Int) -> String = { difficulty, _ -> Fixtures.batch(difficulty, 3) },
        val onRead: (user: String, call: Int) -> String = { user, _ -> readerReply(user) },
    ) : ProviderBackend, ProviderSession {
        val researchPrompts = mutableListOf<Pair<String, String>>()
        val writePrompts = mutableListOf<Pair<String, String>>()
        val schemas = mutableListOf<JsonObject>()
        val readPrompts = mutableListOf<Pair<String, String>>()
        var opened = 0
        var closed = 0

        override suspend fun testKey(settings: LlmSettings) = Unit
        override suspend fun listModels(settings: LlmSettings) = emptyList<String>()
        override suspend fun open(settings: LlmSettings): ProviderSession = also { opened++ }

        override suspend fun research(system: String, user: String): String {
            researchPrompts += system to user
            return onResearch()
        }

        override suspend fun write(system: String, user: String, schema: JsonObject): String {
            if (isReaderPrompt(user)) {
                readPrompts += system to user
                return onRead(user, readPrompts.size)
            }
            writePrompts += system to user
            schemas += schema
            return onWrite(difficultyIn(user), writePrompts.size)
        }

        override fun close() {
            closed++
        }

        fun generate(request: GenerationRequest) = PipelineQuestionGenerator { this }.generate(settings, request).run()
    }

    @Test
    fun `happy path researches, writes each difficulty in turn and returns a valid new pack`() {
        val script = Script()
        val events = script.generate(GenerationRequest("Studio Ghibli films", notes = "films only", perDifficulty = 2))

        val done = events.done()
        assertEquals("studio-ghibli-films", done.pack.id)
        assertEquals("Studio Ghibli films", done.pack.name)
        assertEquals("A pack made by a test.", done.pack.description)
        assertEquals(1, done.pack.version)
        assertEquals(
            listOf("sgf-e-001", "sgf-e-002", "sgf-m-001", "sgf-m-002", "sgf-h-001", "sgf-h-002", "sgf-x-001", "sgf-x-002"),
            done.pack.questions.map { it.id },
        )
        assertEquals(Difficulty.entries.flatMap { listOf(it, it) }, done.pack.questions.map { it.difficulty })
        assertEquals(emptyList(), PackValidator.validate(done.pack))
        assertEquals(0, done.dropped)

        // One research call, then easy, medium, hard, expert, each asked for 25% extra.
        assertEquals(1, script.researchPrompts.size)
        assertContains(script.researchPrompts.single().second, "Studio Ghibli films")
        assertContains(script.researchPrompts.single().second, "films only")
        assertEquals(listOf("easy", "medium", "hard", "expert"), script.writePrompts.map { difficultyIn(it.second) })
        script.writePrompts.forEach { (system, user) ->
            assertContains(system, "exactly three wrong answers")
            assertContains(user, "Write 3 questions.")
            assertContains(user, "[common] A fact.")
            assertContains(user, "films only")
        }
        assertTrue(script.schemas.all { it == script.schemas.first() }, "the same schema should be sent for every batch")

        // Progress moves through the stages in order and the session is released.
        assertEquals(
            listOf(Stage.RESEARCHING, Stage.WRITING, Stage.CHECKING),
            events.filterIsInstance<GenerationProgress.Working>().map { it.stage }.distinct(),
        )
        assertEquals(1, script.opened)
        assertEquals(1, script.closed)
    }

    @Test
    fun `later batches are told what earlier batches already wrote`() {
        val script = Script()
        script.generate(GenerationRequest("Theme", perDifficulty = 2))

        val (_, mediumUser) = script.writePrompts[1]
        assertContains(mediumUser, "In the easy set, what is the name of item number 1? -> Answer easy 1")
        assertFalse(script.writePrompts[0].second.contains("Already covered"))
    }

    @Test
    fun `adding to an existing pack avoids repeats and continues its ids`() {
        val existing = Pack(
            id = "harry-potter",
            name = "Harry Potter",
            description = "Wizards.",
            version = 3,
            questions = listOf(
                existingQuestion("hp-e-001", Difficulty.EASY, "What is the name of Harry Potter's owl?", "Hedwig"),
                existingQuestion("hp-e-007", Difficulty.EASY, "Which house is Harry sorted into?", "Gryffindor"),
                existingQuestion("hp-m-004", Difficulty.MEDIUM, "Who teaches Potions in the first book?", "Severus Snape"),
            ),
        )
        // The model repeats an existing question (different punctuation and case) in its easy batch.
        val repeat = """{"prompt": "what is the name of harry potter's OWL", "answer": "Hedwig", "aliases": [],
            "distractors": ["Errol", "Pigwidgeon", "Crookshanks"], "fillIn": true, "explanation": "", "tags": ["creatures"]}"""
        val script = Script(onWrite = { difficulty, _ ->
            if (difficulty == "easy") {
                """{"description": "ignored", "questions": [$repeat, ${Fixtures.question("easy", 1)}, ${Fixtures.question("easy", 2)}]}"""
            } else {
                Fixtures.batch(difficulty, 3)
            }
        })

        val done = script.generate(GenerationRequest("Harry Potter", perDifficulty = 2, existing = existing)).done()

        // Only new questions come back, under the existing pack's identity.
        assertEquals("harry-potter", done.pack.id)
        assertEquals("Harry Potter", done.pack.name)
        assertEquals("Wizards.", done.pack.description)
        assertEquals(3, done.pack.version)
        assertEquals(1, done.dropped)
        assertTrue(done.pack.questions.none { it.answer == "Hedwig" })
        // Numbering picks up after the highest existing id for each difficulty, with the pack's own prefix.
        assertEquals(
            listOf("hp-e-008", "hp-e-009", "hp-m-005", "hp-m-006", "hp-h-001", "hp-h-002", "hp-x-001", "hp-x-002"),
            done.pack.questions.map { it.id },
        )
        // The merged pack is still valid.
        assertEquals(emptyList(), PackValidator.validate(existing.copy(questions = existing.questions + done.pack.questions)))

        // The first batch was already told about the existing questions.
        assertContains(script.writePrompts[0].second, "What is the name of Harry Potter's owl? -> Hedwig")
    }

    @Test
    fun `invalid questions are dropped and counted, and each level is trimmed to the requested size`() {
        val tooLong = "x".repeat(PackValidator.MAX_ANSWER + 1)
        val script = Script(onWrite = { difficulty, _ ->
            val bad = listOf(
                // answer too long
                """{"prompt": "A question about $difficulty with a long answer?", "answer": "$tooLong", "aliases": [],
                    "distractors": ["a", "b", "c"], "fillIn": false, "explanation": "", "tags": []}""",
                // only two distractors
                """{"prompt": "A question about $difficulty with two options?", "answer": "Yes", "aliases": [],
                    "distractors": ["a", "b"], "fillIn": true, "explanation": "", "tags": []}""",
                // not a question object at all
                """"just a string"""",
            )
            """{"description": "d", "questions": [${(bad + (1..4).map { Fixtures.question(difficulty, it) }).joinToString(",")}]}"""
        })

        val done = script.generate(GenerationRequest("Theme", perDifficulty = 3)).done()

        assertEquals(12, done.pack.questions.size)
        assertEquals(3 * 4, done.dropped)
        assertEquals(emptyList(), PackValidator.validate(done.pack))
    }

    @Test
    fun `a truncated reply is asked for again once`() {
        val script = Script(onWrite = { difficulty, call ->
            if (call == 1) Fixtures.batch(difficulty, 3).dropLast(40) else Fixtures.batch(difficulty, 3)
        })

        val events = script.generate(GenerationRequest("Theme", perDifficulty = 2))

        assertEquals(8, events.done().pack.questions.size)
        assertEquals(listOf("easy", "easy", "medium", "hard", "expert"), script.writePrompts.map { difficultyIn(it.second) })
        assertTrue(events.messages().any { "Asking again" in it })
    }

    @Test
    fun `replies that stay invalid fail with a helpful message`() {
        val script = Script(onWrite = { _, _ -> "Sorry, here are your questions: not json" })

        val failed = script.generate(GenerationRequest("Theme", perDifficulty = 2)).failed()

        assertContains(failed.message, "not in the expected format")
        assertEquals(2, script.writePrompts.size)
        assertEquals(1, script.closed)
    }

    @Test
    fun `a reply wrapped in a code fence is still read`() {
        val script = Script(onWrite = { difficulty, _ -> "```json\n${Fixtures.batch(difficulty, 3)}\n```" })

        assertEquals(8, script.generate(GenerationRequest("Theme", perDifficulty = 2)).done().pack.questions.size)
    }

    @Test
    fun `fewer than half the requested questions surviving is a failure`() {
        // Each batch has one usable question out of the four asked for per level.
        val script = Script(onWrite = { difficulty, _ -> Fixtures.batch(difficulty, 1) })

        val failed = script.generate(GenerationRequest("Theme", perDifficulty = 4)).failed()

        assertContains(failed.message, "Only 4 of 16")
        assertContains(failed.message, "quality checks")
    }

    @Test
    fun `exactly half surviving is accepted`() {
        val script = Script(onWrite = { difficulty, _ -> Fixtures.batch(difficulty, 2) })

        assertEquals(8, script.generate(GenerationRequest("Theme", perDifficulty = 4)).done().pack.questions.size)
    }

    @Test
    fun `research that fails for a non-auth reason falls back to the model's own knowledge`() {
        val script = Script(onResearch = { throw context.failure(LlmErrorKind.SERVER) })

        val events = script.generate(GenerationRequest("Theme", perDifficulty = 2))

        assertEquals(8, events.done().pack.questions.size)
        assertTrue(events.messages().any { "own knowledge" in it }, events.messages().toString())
        script.writePrompts.forEach { assertContains(it.second, "No fact sheet is available") }
    }

    @Test
    fun `a model that cannot search says so and carries on`() {
        val script = Script(onResearch = { throw context.failure(LlmErrorKind.NO_WEB_SEARCH) })

        val events = script.generate(GenerationRequest("Theme", perDifficulty = 2))

        events.done()
        assertTrue(events.messages().any { "cannot search the web" in it })
    }

    @Test
    fun `research that fails on the key stops the run`() {
        val script = Script(onResearch = { throw context.failure(LlmErrorKind.AUTH) })

        val failed = script.generate(GenerationRequest("Theme", perDifficulty = 2)).failed()

        assertContains(failed.message, "did not accept that API key")
        assertEquals(0, script.writePrompts.size)
        assertEquals(1, script.closed)
    }

    @Test
    fun `web research can be turned off`() {
        val script = Script()

        script.generate(GenerationRequest("Theme", perDifficulty = 2, webResearch = false)).done()

        assertEquals(0, script.researchPrompts.size)
        assertContains(script.writePrompts.first().second, "No fact sheet is available")
    }

    @Test
    fun `a later batch failing keeps the questions already written`() {
        val script = Script(onWrite = { difficulty, _ ->
            if (difficulty == "expert") throw context.failure(LlmErrorKind.REFUSAL) else Fixtures.batch(difficulty, 3)
        })

        val events = script.generate(GenerationRequest("Theme", perDifficulty = 2))

        assertEquals(6, events.done().pack.questions.size)
        assertTrue(events.messages().any { "Could not write the expert questions" in it })
    }

    @Test
    fun `the first batch failing reports the provider's error`() {
        val script = Script(onWrite = { _, _ -> throw context.failure(LlmErrorKind.RATE_LIMIT) })

        val failed = script.generate(GenerationRequest("Theme", perDifficulty = 2)).failed()

        assertContains(failed.message, "rate-limiting")
        assertEquals(1, script.writePrompts.size)
    }

    @Test
    fun `unexpected exceptions become a scrubbed failure instead of escaping the flow`() {
        val script = Script(onWrite = { _, _ -> error("boom with $TEST_KEY inside") })

        val events = script.generate(GenerationRequest("Theme", perDifficulty = 2))

        assertContains(events.failed().message, "Something went wrong")
        assertFalse(TEST_KEY in events.allText())
    }

    @Test
    fun `bad input is rejected before any provider call`() {
        val script = Script()
        fun failure(settings: LlmSettings, request: GenerationRequest) =
            PipelineQuestionGenerator { script }.generate(settings, request).run().failed().message

        assertContains(failure(settings.copy(apiKey = "  "), GenerationRequest("Theme")), "API key")
        assertContains(failure(settings.copy(apiKey = "sk-abc\ndef"), GenerationRequest("Theme")), "Paste it again")
        assertContains(failure(settings, GenerationRequest("   ")), "Enter a theme")
        assertContains(failure(settings, GenerationRequest("Theme", perDifficulty = 0)), "between 1 and")
        assertEquals(0, script.opened)
    }

    @Test
    fun `a theme name without latin letters still gets a valid pack id`() {
        val done = Script().generate(GenerationRequest("美少女戦士セーラームーン", perDifficulty = 2)).done()

        assertTrue(PackValidator.isValidPackId(done.pack.id), done.pack.id)
        assertEquals("美少女戦士セーラームーン", done.pack.name)
        assertEquals(emptyList(), PackValidator.validate(done.pack))
    }

    @Test
    fun `long answers are never offered as type-in questions`() {
        val long = """{"prompt": "What does the sign above the door say in full?", "answer": "Abandon all hope, ye who enter",
            "aliases": [], "distractors": ["Welcome home, weary travellers", "Mind the gap between the worlds", "No entry except on business"],
            "fillIn": true, "explanation": "It is a famous line.", "tags": ["Quotes", "Places", "Extra"]}"""
        val script = Script(onWrite = { difficulty, _ ->
            """{"description": "d", "questions": [$long, ${Fixtures.question(difficulty, 1)}, ${Fixtures.question(difficulty, 2)}]}"""
        })

        val easy = script.generate(GenerationRequest("Theme", perDifficulty = 3)).done().pack.questions.first()

        assertFalse(easy.fillIn)
        assertEquals(listOf("quotes", "places"), easy.tags)
    }

    @Test
    fun `research is told what the pack already asks`() {
        val existing = Pack("harry-potter", "Harry Potter", questions = listOf(
            existingQuestion("hp-e-001", Difficulty.EASY, "What is the name of Harry Potter's owl?", "Hedwig"),
        ))
        val script = Script()
        script.generate(GenerationRequest("Harry Potter", perDifficulty = 2, existing = existing)).done()

        assertContains(script.researchPrompts.single().second, "Harry Potter's owl? -> Hedwig")
    }

    @Test
    fun `a dropped connection during research is retried once`() {
        var calls = 0
        val script = Script(onResearch = { if (calls++ == 0) throw context.failure(LlmErrorKind.NETWORK) else "[fan] A late fact." })
        val events = PipelineQuestionGenerator(retryDelayMillis = 1) { script }
            .generate(settings, GenerationRequest("Theme", perDifficulty = 2)).run()

        events.done()
        assertEquals(2, calls)
        assertContains(script.writePrompts.first().second, "A late fact.")
    }

    @Test
    fun `settings checks do their network work off the calling thread`() {
        val caller = Thread.currentThread()
        val threads = mutableListOf<Thread>()
        val backend = object : ProviderBackend by Script() {
            override suspend fun testKey(settings: LlmSettings) { threads += Thread.currentThread() }
            override suspend fun listModels(settings: LlmSettings): List<String> { threads += Thread.currentThread(); return emptyList() }
        }
        kotlinx.coroutines.runBlocking {
            QuestionGenerators.DispatchingClient { backend }.apply { testKey(settings); listModels(settings) }
        }
        assertEquals(2, threads.size)
        assertTrue(threads.none { it === caller })
    }

    private fun existingQuestion(id: String, difficulty: Difficulty, prompt: String, answer: String) =
        Question(id, difficulty, prompt, answer, distractors = listOf("One", "Two", "Three"))
}
