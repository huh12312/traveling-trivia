package io.github.huh12312.travelingtrivia.core.tv

import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.typed
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a TV is shown of a game, and above all what it is not. */
@OptIn(ExperimentalCoroutinesApi::class)
class TvFramesTest {
    private object Silent : RoomEngine.Sink {
        override fun snapshot(room: RoomSnapshot) = Unit
        override fun closed(message: String?) = Unit
    }

    /** Keeps the frame of every single change. */
    private class Tv(private val engine: RoomEngine) : RoomEngine.Spectator {
        val frames = mutableListOf<TvFrame>()
        var closed: Pair<TvClosed, String?>? = null
        val last: TvFrame get() = frames.last()

        override fun changed() {
            check(closed == null)
            frames += checkNotNull(engine.tvFrame())
        }

        override fun closed(reason: TvClosed, message: String?) {
            check(closed == null)
            closed = reason to message
        }
    }

    private val picked = multipleChoice(
        question("q1", Difficulty.EASY, answer = "Hedwig", aliases = listOf("Snowy one"), distractors = listOf("Errol", "Pig", "Scabbers")),
    )
    private val written = typed(question("q2", Difficulty.HARD, answer = "Quillfeather", aliases = listOf("Quilly"), distractors = listOf("X", "Y", "Z")))
    private val decider = typed(question("q3", Difficulty.HARD, answer = "Zanzibar", aliases = listOf("Unguja"), distractors = listOf("X", "Y", "Z")))
    private val config = GameConfig(packIds = listOf("p"), questionCount = 2, secondsPerQuestion = 20)

    private fun TestScope.room() = RoomEngine(backgroundScope, "BCDF", clock = { testScheduler.currentTime }, leadIn = { 2_000 })

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun RoomEngine.seat(vararg ids: String) =
        ids.forEach { assertIs<RoomEngine.JoinResult.Joined>(join(it, it.replaceFirstChar(Char::uppercase), Silent)) }

    private fun RoomEngine.tv(): Tv {
        setTvView("host", true)
        return Tv(this).also { assertNull(watch(it)) }
    }

    private fun TvFrame.player(id: String) = players.single { it.id == id }
    private fun TvFrame.json() = TvMessage.Frame(this).toJson()

    /** A game of a multiple-choice question, a typed one and a typed tie-break, with the given answers to each. */
    private fun TestScope.play(answers: List<Map<String, String>>, tieBreakAnswers: Map<String, String>): List<TvFrame> {
        val engine = room()
        engine.seat("host", "ann", "bob")
        val tv = engine.tv()
        engine.planGame("host", GameSummary(config, listOf("Pack p"), 2))
        engine.startGame("host", config, listOf(picked, written, decider))
        for ((index, round) in (answers + tieBreakAnswers).withIndex()) {
            pass(2_000)
            // All at once, so that whoever is right is level.
            pass(1_000)
            for ((who, answer) in round) engine.submitAnswer(who, answer, index)
            pass(30_000)
            engine.next("host")
        }
        return tv.frames
    }

    @Test
    fun `nothing about the answer is in a frame before the reveal`() = runTest {
        val frames = play(
            listOf(
                mapOf("host" to "Hedwig", "ann" to "Hedwig", "bob" to "Errol"),
                mapOf("host" to "my secret guess", "ann" to "Annes hunch"),
            ),
            mapOf("host" to "Zanzibar"),
        )
        val open = frames.filter { it.phase == RoomPhase.QUESTION }
        assertEquals(setOf(1, 2, 3), open.map { it.question!!.number }.toSet())
        assertTrue(open.any { it.question!!.leadInMs > 0 } && open.any { it.question!!.tieBreak == 1 })
        assertTrue(open.any { it.player("host").answered && !it.player("ann").answered }, "who has answered is shown")

        // The options of a multiple-choice question are on show, so its answer is among them. Nowhere else.
        val secrets = listOf(
            "Hedwig", "Errol", "Snowy", "Because", "Quillfeather", "Quilly", "Zanzibar", "Unguja", "secret", "hunch",
            "\"correct\"", "\"points\"", "\"option\"", "\"answer\"", "aliases", "explanation", "yourAnswer",
        )
        for (frame in frames.filter { it.phase == RoomPhase.LOBBY } + open) {
            assertNull(frame.reveal)
            assertNull(frame.results)
            assertTrue(frame.players.all { it.result == null })
            val json = frame.copy(question = frame.question?.copy(options = emptyList())).json()
            for (secret in secrets) assertFalse(json.contains(secret, ignoreCase = true), "$secret leaked: $json")
        }
        // While the prompt is only there to be read, not even the options are.
        assertTrue(open.filter { it.question!!.leadInMs > 0 }.all { it.question!!.options.isEmpty() })
        assertEquals(picked.options, open.first { it.question!!.leadInMs == 0L }.question!!.options)
    }

    @Test
    fun `what people pick makes no difference to any frame before the reveal`() = runTest {
        fun firstRound(frames: List<TvFrame>) = frames.takeWhile { it.phase != RoomPhase.REVEAL }.map { it.json() }
        val right = firstRound(play(listOf(mapOf("host" to "Hedwig", "ann" to "Hedwig")), emptyMap()))
        val start = testScheduler.currentTime
        val wrong = firstRound(play(listOf(mapOf("host" to "Pig", "ann" to "Errol")), emptyMap()))
        assertTrue(start > 0 && right.size > 5)
        assertEquals(right, wrong)
    }

    @Test
    fun `the reveal shows the answer and who had it, but not what was typed`() = runTest {
        val engine = room()
        engine.seat("host", "ann", "bob")
        val tv = engine.tv()
        engine.startGame("host", config, listOf(picked, written))
        pass(2_000)
        engine.submitAnswer("host", "Hedwig")
        engine.submitAnswer("ann", "Errol")
        assertEquals(RoomPhase.QUESTION, tv.last.phase)
        pass(20_000)

        with(tv.last) {
            assertEquals(RoomPhase.REVEAL, phase)
            assertEquals("Hedwig", reveal?.answer)
            assertEquals("Because q1.", reveal?.explanation)
            assertEquals(picked.options.indexOf("Hedwig"), reveal?.option)
            assertEquals(TvResult(correct = true, answered = true, points = 150, speedBonus = 50, option = picked.options.indexOf("Hedwig")), player("host").result)
            assertEquals(TvResult(correct = false, answered = true, points = 0, option = picked.options.indexOf("Errol")), player("ann").result)
            assertEquals(TvResult(correct = false, answered = false, points = 0), player("bob").result)
            assertEquals(listOf(1, 2, 2), players.map { it.rank })
            assertEquals(listOf(1, 1, 1), players.map { it.previousRank })
        }

        engine.next("host")
        pass(2_000)
        engine.submitAnswer("host", "an embarrassing guess")
        engine.submitAnswer("ann", "quilfeather")
        engine.submitAnswer("bob", "Quilly")
        with(tv.last) {
            assertEquals("Quillfeather", reveal?.answer)
            assertNull(reveal?.option)
            assertEquals(listOf(false, true, true), players.map { it.result?.correct })
            assertTrue(players.all { it.result!!.answered && it.result!!.option == null })
            for (typed in listOf("embarrassing", "quilfeather", "Quilly")) assertFalse(typed in json(), typed)
        }
    }

    @Test
    fun `a frame is complete, and its clocks are right whenever it is asked for`() = runTest {
        val engine = room()
        engine.seat("host", "ann")
        val early = engine.tv()
        engine.startGame("host", config.copy(autoAdvanceSeconds = 10), listOf(picked, written))

        pass(500)
        with(engine.tvFrame()!!.question!!) {
            assertEquals(1_500, leadInMs)
            assertEquals(20_000, remainingMs)
        }
        pass(1_500 + 7_000)
        val late = Tv(engine).also { assertNull(engine.watch(it)) }
        assertEquals(13_000, late.last.question?.remainingMs)
        assertEquals(20_000, late.last.question?.durationMs)
        assertEquals(20_000, early.last.question?.remainingMs, "sent when the clock started, and not again until something happens")
        assertEquals(early.last.aged(7_000), late.last)

        pass(13_000)
        assertEquals(0, late.last.reveal?.shownMs)
        pass(4_000)
        with(engine.tvFrame()!!.reveal!!) {
            assertEquals(4_000, shownMs)
            assertEquals(6_000, autoAdvanceMs)
        }
        // Someone dropping out sends another frame, which must not start the reveal over.
        engine.disconnect("ann", Silent)
        assertEquals(4_000, late.last.reveal?.shownMs)
        assertFalse(late.last.player("ann").connected)
    }

    @Test
    fun `aging never turns a clock into something it is not`() {
        val q = TvQuestion(1, 5, theme = "T", difficulty = Difficulty.EASY, prompt = "?", kind = QuestionKind.FILL_IN, leadInMs = 1_000, durationMs = 9_000, remainingMs = 9_000)
        val frame = TvFrame(RoomPhase.REVEAL, "BCDF", question = q, reveal = TvReveal("a", autoAdvanceMs = 500))
        with(frame.aged(3_000)) {
            assertEquals(1, question?.leadInMs, "0 would mean that answers are open")
            assertEquals(7_000, question?.remainingMs)
            assertEquals(1, reveal?.autoAdvanceMs, "0 would mean waiting for the host")
        }
        assertEquals(0, frame.aged(60_000).question?.remainingMs)
        assertEquals(0, frame.copy(reveal = TvReveal("a")).aged(500).reveal?.autoAdvanceMs)
        assertEquals(frame, frame.aged(0))
        assertEquals(frame, frame.aged(-5))
    }

    @Test
    fun `the final frame has places and awards, however late the TV came`() = runTest {
        val engine = room()
        engine.seat("host", "ann", "bob")
        engine.startGame("host", config, listOf(picked, written))
        for ((host, ann, bob) in listOf(Triple("Hedwig", "Pig", "Hedwig"), Triple("Quilly", "Quilly", "no"))) {
            pass(2_000)
            pass(1_000)
            engine.submitAnswer("ann", ann)
            pass(1_000)
            engine.submitAnswer("host", host)
            pass(1_000)
            engine.submitAnswer("bob", bob)
            engine.next("host")
        }
        pass(5_000)
        val tv = engine.tv()
        with(tv.last) {
            assertEquals(RoomPhase.FINISHED, phase)
            assertNull(question)
            assertNull(reveal)
            assertTrue(players.all { it.result == null })
            assertEquals(1, player("host").rank)
            assertEquals(5_000, results?.shownMs)
            assertEquals(
                listOf(
                    TvAward(TvAwardKind.MOST_CORRECT, listOf("host"), 2),
                    TvAward(TvAwardKind.FASTEST, listOf("ann"), 10),
                    TvAward(TvAwardKind.LONGEST_STREAK, listOf("host"), 2),
                ),
                results?.awards,
            )
        }

        // The next game starts with a clean slate.
        engine.backToLobby("host")
        with(tv.last) {
            assertNull(results)
            assertNull(game, "the settings of the last game are not what is coming up")
            assertTrue(players.all { it.score == 0 && it.rank == 1 })
        }
        engine.startGame("host", config.copy(questionCount = 1), listOf(picked))
        pass(2_000)
        pass(20_000)
        engine.next("host")
        assertEquals(emptyList(), tv.last.results?.awards)
    }

    @Test
    fun `a tie-break says who is playing and keeps its own count`() = runTest {
        val engine = room()
        engine.seat("host", "ann", "bob")
        val tv = engine.tv()
        engine.startGame("host", config.copy(questionCount = 1), listOf(picked, decider))
        pass(2_000)
        engine.submitAnswer("host", "Hedwig")
        engine.submitAnswer("ann", "Hedwig")
        engine.submitAnswer("bob", "Pig")
        assertTrue(assertNotNull(tv.last.reveal).tieBreakNext)
        engine.next("host")
        pass(2_000)
        with(tv.last) {
            assertEquals(1, question?.tieBreak)
            assertEquals(1, game?.questionCount)
            assertEquals(listOf(true, true, false), players.map { it.playing })
        }
        engine.submitAnswer("host", "Zanzibar")
        engine.submitAnswer("ann", "no")
        assertNull(tv.last.player("bob").result)
        assertEquals(10, tv.last.player("host").result?.points)
    }

    @Test
    fun `only the host opens the room to TVs, and closing it sends them away`() = runTest {
        val engine = room()
        engine.seat("host", "ann")
        assertEquals(TvClosed.OFF, engine.watch(Tv(engine)))
        engine.setTvView("ann", true)
        assertEquals(TvClosed.OFF, engine.watch(Tv(engine)))

        engine.setTvView("host", true)
        val tvs = List(RoomEngine.MAX_SPECTATORS) { Tv(engine).also { assertNull(engine.watch(it)) } }
        assertEquals(TvClosed.FULL, engine.watch(Tv(engine)))
        assertEquals(2, engine.playerCount)
        engine.unwatch(tvs[0])
        val another = engine.tv()
        engine.setTvView("ann", false)
        assertNull(another.closed)
        val seen = tvs[0].frames.size
        engine.setTvView("host", false)
        assertEquals(seen, tvs[0].frames.size)
        assertNull(tvs[0].closed)
        for (tv in tvs.drop(1) + another) assertEquals(TvClosed.OFF to null, tv.closed)

        val last = engine.tv()
        engine.leave("host")
        assertEquals(TvClosed.ENDED to RoomEngine.HOST_LEFT, last.closed)
        assertEquals(TvClosed.ENDED, engine.watch(Tv(engine)))
    }

    @Test
    fun `TVs take no seats`() = runTest {
        val engine = room()
        engine.seat("host")
        engine.setTvView("host", true)
        repeat(RoomEngine.MAX_SPECTATORS) { assertNull(engine.watch(Tv(engine))) }
        engine.seat(*Array(GameConfig.MAX_PLAYERS - 1) { "p$it" })
        assertEquals(GameConfig.MAX_PLAYERS, engine.playerCount)
        val frame = engine.tvFrame()!!
        assertEquals(GameConfig.MAX_PLAYERS, frame.players.map { it.color }.toSet().size, "everyone has their own colour")
    }

    @Test
    fun `no question is too long for a Cast message`() = runTest {
        val emoji = "\uD83C\uDF89".repeat(5_000)
        fun huge(id: String, kind: QuestionKind) = GameQuestion(
            question(id, answer = "right $emoji", distractors = List(3) { "$it $emoji" }).copy(prompt = emoji, explanation = emoji),
            "p$id", "$id $emoji", kind, if (kind == QuestionKind.FILL_IN) emptyList() else List(40) { "$it $emoji" } + "right $emoji",
        )
        val engine = room()
        engine.seat("host", *Array(7) { "player-with-a-long-id-$it" })
        val tv = engine.tv()
        engine.planGame("host", GameSummary(config, List(100) { "$it $emoji" }, 2))
        engine.startGame("host", config, listOf(huge("a", QuestionKind.MULTIPLE_CHOICE), huge("b", QuestionKind.FILL_IN)))
        repeat(2) {
            pass(2_000)
            pass(30_000)
            engine.next("host")
        }
        assertEquals(RoomPhase.FINISHED, tv.last.phase)
        val largest = tv.frames.maxOf { it.json().encodeToByteArray().size }
        assertTrue(largest < TvMessage.MAX_BYTES / 4, "$largest bytes")
        assertEquals(100, tv.frames.first { it.game != null }.game?.themeCount)
        assertTrue(tv.frames.none { f -> f.question?.prompt?.let { it[it.length - 2].isHighSurrogate() } == true }, "no emoji is cut in half")
    }

    @Test
    fun `messages survive a round trip and name their type`() = runTest {
        val engine = room()
        engine.seat("host")
        val message = TvMessage.Frame(engine.tvFrame(listOf("192.168.1.20"))!!)
        assertTrue(message.toJson().startsWith("""{"type":"frame","frame":{"phase":"LOBBY","roomCode":"BCDF","joinAddresses":["192.168.1.20"]"""))
        assertEquals(message, TvMessage.parse(message.toJson()))
        assertEquals("""{"type":"closed","reason":"OFF","message":null}""", TvMessage.Closed(TvClosed.OFF).toJson())
        assertNull(TvMessage.parse("""{"type":"from-the-future"}"""))
    }

    @Test
    fun `avatars follow the app's rules`() {
        val looks = TvLooks.assign(listOf("a" to "Plucky Seal", "b" to "Plucky Wren", "c" to "Dee", "d" to "dan", "i" to "\uD83C\uDF89 Zoë", "x" to " "))
        assertEquals(listOf("PS", "PW", "De", "Da", "\uD83C\uDF89", "?"), looks.values.map { it.letters })
        // "a" and "i" hash to the same colour; whoever came later moves on to the next free one.
        assertEquals("a".hashCode() % 8, "i".hashCode() % 8)
        assertEquals("#A9612D", looks.getValue("a").color)
        assertEquals(6, looks.values.map { it.color }.toSet().size)
    }
}
