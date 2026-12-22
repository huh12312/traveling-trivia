package io.github.huh12312.travelingtrivia.llm

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.llm.GenerationProgress.Stage
import io.github.huh12312.travelingtrivia.llm.internal.CallContext
import io.github.huh12312.travelingtrivia.llm.internal.PackAssembly
import io.github.huh12312.travelingtrivia.llm.internal.PipelineQuestionGenerator
import io.github.huh12312.travelingtrivia.llm.internal.Prompts
import io.github.huh12312.travelingtrivia.llm.internal.ProviderBackend
import io.github.huh12312.travelingtrivia.llm.internal.ProviderSession
import io.github.huh12312.travelingtrivia.llm.internal.failure
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The second-reader pass and the staleness filter, driven by a scripted backend. */
class SecondReaderTest {
    private val settings = LlmSettings(LlmProvider.OPENAI, TEST_KEY)
    private val context = CallContext(settings)
    private val request = GenerationRequest("Theme", perDifficulty = 3)

    private data class Call(val system: String, val user: String, val schema: JsonObject)

    private inner class Script(
        val onWrite: (difficulty: String) -> String = { Fixtures.batch(it, 4) },
        val onRead: (user: String, call: Int) -> String = { user, _ -> readerReply(user) },
    ) : ProviderBackend, ProviderSession {
        val writes = mutableListOf<Call>()
        val reads = mutableListOf<Call>()

        override suspend fun testKey(settings: LlmSettings) = Unit
        override suspend fun listModels(settings: LlmSettings) = emptyList<String>()
        override suspend fun open(settings: LlmSettings): ProviderSession = this
        override suspend fun research(system: String, user: String) = "[common] A researched fact."
        override suspend fun write(system: String, user: String, schema: JsonObject): String =
            if (isReaderPrompt(user)) {
                reads += Call(system, user, schema)
                onRead(user, reads.size)
            } else {
                writes += Call(system, user, schema)
                onWrite(difficultyIn(user))
            }

        override fun close() = Unit

        fun generate(request: GenerationRequest) =
            PipelineQuestionGenerator(random = Random(7)) { this }.generate(settings, request).run()
    }

    /** A reader that agrees except where [judge] says otherwise. */
    private fun reader(judge: (Shown) -> String?): (String, Int) -> String = { user, _ -> readerReply(user, judge) }


    private fun List<GenerationProgress>.answers() = done().pack.questions.map { it.answer }

    @Test
    fun `the reader is shown prompts and shuffled options and nothing that gives the key away`() {
        val script = Script()
        script.generate(request).done()

        assertEquals(4, script.reads.size)
        assertEquals(listOf("easy", "medium", "hard", "expert"), script.writes.map { difficultyIn(it.user) })
        val keyPositions = mutableSetOf<Int>()
        script.reads.zip(listOf("easy", "medium", "hard", "expert")).forEach { (read, level) ->
            assertEquals(Prompts.readerSystem, read.system)
            assertEquals(Prompts.readerSchema, read.schema)
            assertContains(read.user, "A researched fact.")
            val items = Json.parseToJsonElement(read.user.substringAfter("<questions>").substringBefore("</questions>").trim()).jsonArray
            assertEquals(4, items.size)
            items.forEach { assertEquals(setOf("id", "prompt", "options"), (it as JsonObject).keys) }
            shownIn(read.user).forEachIndexed { i, shown ->
                val n = i + 1
                assertEquals("q$n", shown.id)
                assertEquals("In the $level set, what is the name of item number $n?", shown.prompt)
                assertEquals(listOf("A", "B", "C", "D"), shown.options.keys.toList())
                assertEquals(
                    setOf("Answer $level $n", "Wrong A $level $n", "Wrong B $level $n", "Wrong C $level $n"),
                    shown.options.values.toSet(),
                )
                keyPositions += shown.options.values.indexOf("Answer $level $n")
            }
            // Explanations, aliases and tags all say or hint which option is keyed.
            listOf("is called", "Alt $level", "explanation", "aliases", "distractors", "fillIn", "\"items\"", "answer\"")
                .forEach { assertFalse(it in read.user, "the reader saw '$it'") }
        }
        assertTrue(keyPositions.size > 1, "the keyed option is always in the same place")
    }

    @Test
    fun `agreeing questions come through exactly as they would without the check`() {
        val checked = Script().generate(request).done()
        val unchecked = Script().generate(request.copy(verify = false)).done()

        assertEquals(unchecked.pack, checked.pack)
        assertEquals(0, checked.dropped)
        val first = checked.pack.questions.first()
        assertEquals(listOf("Wrong A easy 1", "Wrong B easy 1", "Wrong C easy 1"), first.distractors)
        assertEquals(listOf("Alt easy 1"), first.aliases)
    }

    @Test
    fun `a question the reader answers differently is dropped`() {
        val events = Script(onRead = reader { q ->
            if (q.isItem(2)) verdict(q.id, q.letterOf("Wrong B")!!) else null
        }).generate(request)

        assertEquals(1, events.answers().count { it == "Answer easy 1" })
        assertTrue(events.answers().none { it.endsWith(" 2") })
        assertEquals(4, events.done().dropped)
        assertContains(events.messages(), "The double-check removed 4 questions.")
    }

    @Test
    fun `every defect the reader reports drops the question, even when it picks the key`() {
        val defects: List<(String, String) -> String> = listOf(
            { id, key -> verdict(id, key, otherDefensible = true) },
            { id, key -> verdict(id, key, ambiguous = true) },
            { id, key -> verdict(id, key, givesAway = true) },
            { id, key -> verdict(id, key, outdated = true) },
            { id, _ -> verdict(id, "none") },
        )
        defects.forEach { defect ->
            val events = Script(onRead = reader { q ->
                if (q.isItem(1)) defect(q.id, q.letterOf("Answer ")!!) else null
            }).generate(request)

            assertTrue(events.answers().none { it.endsWith(" 1") })
            assertEquals(12, events.answers().size)
            assertEquals(4, events.done().dropped)
        }
    }

    @Test
    fun `questions a partial or muddled reply does not cover are kept`() {
        val events = Script(onRead = { user, _ ->
            val q = shownIn(user)
            val entries = listOf(
                verdict(q[0].id, q[0].letterOf("Wrong")!!), // a clear rejection still counts
                """{"id": "${q[1].id}"}""", // no verdict
                verdict(q[2].id, "the second one"), // unreadable choice
                verdict("q99", "A", ambiguous = true), // not a question we asked about
                "\"noise\"",
            )
            """{"results": [${entries.joinToString(",")}]}"""
        }).generate(request.copy(perDifficulty = 4))

        assertEquals(12, events.answers().size)
        assertEquals(4, events.done().dropped)
        assertContains(events.messages(), "The double-check did not cover 3 easy questions, so they were kept as written.")
    }

    @Test
    fun `an unreadable reply is asked for again, then the batch is kept`() {
        listOf("I cannot help with that", """{"verdicts": []}""", """{"results": [{"id": "q1", """).forEach { garbage ->
            val script = Script(onRead = { _, _ -> garbage })
            val events = script.generate(request)

            assertEquals(12, events.answers().size)
            assertEquals(0, events.done().dropped)
            assertEquals(8, script.reads.size)
            assertTrue(events.messages().any { "Double-check skipped for 4 easy questions" in it })
        }
    }

    @Test
    fun `a failed reader call keeps the batch and says it was skipped`() {
        listOf(LlmErrorKind.RATE_LIMIT, LlmErrorKind.REFUSAL, LlmErrorKind.TIMEOUT, LlmErrorKind.SERVER).forEach { kind ->
            val script = Script(onRead = { user, call ->
                if (call == 1) throw context.failure(kind)
                readerReply(user) { q -> if (q.isItem(1)) verdict(q.id, "none") else null }
            })
            val events = script.generate(request)

            // The easy batch was not checked; the other three still were.
            assertContains(events.answers(), "Answer easy 1")
            assertFalse("Answer medium 1" in events.answers())
            assertEquals(3, events.done().dropped)
            assertEquals(4, script.reads.size)
            assertContains(events.messages(), "Double-check skipped for 4 easy questions, which were kept as written.")
        }
    }

    @Test
    fun `a key or credit failure stops the checking but keeps what was written`() {
        listOf(LlmErrorKind.AUTH, LlmErrorKind.BILLING).forEach { kind ->
            val script = Script(onRead = { _, _ -> throw context.failure(kind, TEST_KEY) })
            val events = script.generate(request)

            assertEquals(12, events.answers().size)
            assertEquals(1, script.reads.size)
            assertEquals(4, events.messages().count { "Double-check skipped" in it })
            assertFalse(TEST_KEY in events.allText())
        }
    }

    @Test
    fun `no reader calls are made after writing stopped on a billing error`() {
        val script = Script(onWrite = { if (it == "expert") throw context.failure(LlmErrorKind.BILLING) else Fixtures.batch(it, 4) })

        val events = script.generate(request)

        assertEquals(9, events.answers().size)
        assertEquals(0, script.reads.size)
        assertTrue(events.messages().any { "Double-check skipped" in it && "out of credit" in it })
    }

    @Test
    fun `progress reports the checking after all the writing`() {
        val events = Script(onWrite = { Fixtures.batch(it, 12) }).generate(request.copy(perDifficulty = 10))

        val working = events.filterIsInstance<GenerationProgress.Working>()
        assertEquals(working.map { it.stage }, working.map { it.stage }.sorted())
        assertTrue(working.any { it.stage == Stage.CHECKING && it.message == "Double-checking 12 hard questions…" })
    }

    @Test
    fun `verify off makes no reader call and asks for the usual margin`() {
        val script = Script()
        script.generate(request.copy(perDifficulty = 10, verify = false))
        assertEquals(0, script.reads.size)
        assertContains(script.writes.first().user, "Write 13 questions.")
        assertTrue(GenerationRequest("Theme").verify, "the check is on unless turned off")
    }

    @Test
    fun `the larger margin still fills every level when the reader rejects several`() {
        val script = Script(
            onWrite = { Fixtures.batch(it, 14) },
            onRead = reader { q -> if ((1..4).any { q.isItem(it) }) verdict(q.id, "none") else null },
        )

        val done = script.generate(request.copy(perDifficulty = 10)).done()

        assertContains(script.writes.first().user, "Write 14 questions.")
        assertEquals(Difficulty.entries.associateWith { 10 }, done.pack.questions.groupingBy { it.difficulty }.eachCount())
        assertEquals(16, done.dropped)
    }

    @Test
    fun `dropped adds up malformed, structural, stale and reader rejections`() {
        val extra = listOf(
            "\"not a question\"",
            Fixtures.question("x", 1).replace("In the x set, what is the name of item number 1?", "What is the newest thing in the set?"),
            """{"prompt": "Which question has only two wrong answers?", "answer": "This", "distractors": ["a", "b"]}""",
        )
        val script = Script(
            onWrite = { """{"description": "d", "questions": [${(extra + (1..4).map { n -> Fixtures.question(it, n) }).joinToString(",")}]}""" },
            onRead = reader { q -> if (q.isItem(4)) verdict(q.id, "none") else null },
        )

        val done = script.generate(request).done()

        assertEquals(12, done.pack.questions.size)
        assertEquals(4 * 4, done.dropped)
        // What could never be used is not sent to the reader.
        assertEquals(4, shownIn(script.reads.first().user).size)
    }

    @Test
    fun `fewer than half surviving the reader is still a failure`() {
        val failed = Script(onRead = reader { verdict(it.id, "none") }).generate(request).failed()

        assertContains(failed.message, "Only 0 of 12")
    }

    @Test
    fun `stale prompts are dropped and pinned or fixed ones kept`() {
        val stale = listOf(
            "What is the latest Pokemon game?",
            "Which film is Pixar's most recent release?",
            "Who was most recently added to the roster?",
            "What is the NEWEST ride in the park?",
            "Who currently voices Mickey Mouse?",
            "As of today, how many films are there?",
            "As of today, which 2020 film is the longest?",
        )
        val fine = listOf(
            "Who is Harry Potter's owl?",
            "As of 2020, what was the newest ride in the park?",
            "What was the latest Pokemon game released in 1999?",
            "As of Sword and Shield, what is the newest evolution of Eevee?",
            "Who currently holds the wand at the end of the seventh book?",
            "Which villain is the newest arrival in season 3?",
            "When the first film was released, what was the studio's latest short?",
            "By what hour must Cinderella be home at the latest?",
        )
        stale.forEach { assertTrue(PackAssembly.isStale(it), it) }
        fine.forEach { assertFalse(PackAssembly.isStale(it), it) }

        val drafts = (stale + fine).map {
            Question("", Difficulty.EASY, it, "Answer", distractors = listOf("One", "Two", "Three"))
        }
        val assembled = PackAssembly.assemble(Pack("theme", "Theme", questions = emptyList()), drafts, null, perDifficulty = 50)
        assertEquals(fine, assembled.pack.questions.map { it.prompt })
        assertEquals(stale.size, assembled.dropped)
    }

    @Test
    fun `the author is told about staleness and versions`() {
        listOf("go out of date", "As of 2020", "name the version", "anime and manga", "game generations")
            .forEach { assertContains(Prompts.writeSystem, it) }
    }
}

private fun Shown.isItem(n: Int) = prompt.endsWith("item number $n?")
