package io.github.huh12312.travelingtrivia.voice

import io.github.huh12312.travelingtrivia.core.engine.Pacing
import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The narrator in games run by the real room engine, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class NarratorTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun question(n: Int, kind: QuestionKind = QuestionKind.MULTIPLE_CHOICE): GameQuestion {
        val q = Question("q$n", Difficulty.EASY, "What is the name of the owl in story number $n, which is a long one?", "Right $n", distractors = listOf("Wrong $n a", "Wrong $n b", "Wrong $n c"), explanation = "Because $n.")
        return GameQuestion(q, "p", "P", kind, if (kind == QuestionKind.FILL_IN) emptyList() else listOf("Wrong $n a", "Right $n", "Wrong $n b", "Wrong $n c"))
    }

    private inner class Game(val test: TestScope, private val options0: NarratorOptions, old: Boolean = false, vararg extra: FakeOutput) {
        val now = { test.testScheduler.currentTime }
        val engine = FakeEngine()
        val phone = FakeOutput(engine, now)
        val options = MutableStateFlow(options0)
        val tv = FakeOutput(engine, now, isReady = false)
        val narrator = Narrator(
            test.backgroundScope,
            ClipShelf(test.backgroundScope, listOf(engine), tmp.root, StandardTestDispatcher(test.testScheduler)),
            Script(testLines), listOf(tv, phone), options, now,
        )
        val room = RoomEngine(test.backgroundScope, "BCDF", clock = now)
        val session = HostSeat(room, old, narrator::onRoom)

        /** What a guest sees, with the time. */
        val guest = mutableListOf<Pair<Long, RoomSnapshot>>()
        var config = GameConfig(packIds = listOf("p"), questionCount = 2, secondsPerQuestion = 20, tieBreak = false)

        init {
            room.join("ann", "Ann", object : RoomEngine.Sink {
                override fun snapshot(room: RoomSnapshot) {
                    guest += now() to room
                }

                override fun closed(message: String?) = Unit
            })
            pass(1_000)
        }

        val round: RoundState get() = guest.last().second.round!!
        val phase get() = guest.last().second.phase

        fun start(vararg questions: GameQuestion) {
            narrator.gameStarting(session, questions.toList())
            session.startGame(config, questions.toList())
            test.runCurrent()
        }

        fun pass(ms: Long) {
            test.advanceTimeBy(ms)
            test.runCurrent()
        }

        /** Plays on until the clock of question [index] starts; returns when that was. */
        fun clockStart(index: Int): Long {
            repeat(3_000) {
                guest.firstOrNull { (_, r) -> r.round?.index == index && r.round?.leadInMs == 0L }?.let { return it.first }
                pass(10)
            }
            throw AssertionError("the clock of $index never started")
        }

        fun appeared(index: Int) = guest.first { (_, r) -> r.round?.index == index }.first
        fun heard(start: String) = phone.heard.last { it.text.startsWith(start) }
        fun answerAll(text: String = "nonsense") {
            room.submitAnswer("host", text)
            room.submitAnswer("ann", text)
            test.runCurrent()
        }
    }

    private val on = NarratorOptions(on = true)

    @Test
    fun `a whole game is read out in order, and the clocks wait`() = runTest {
        val g = Game(this, on)
        g.start(question(1), question(2, QuestionKind.FILL_IN))
        for (i in 0..1) {
            val started = g.clockStart(i)
            val prompt = g.heard("What is")
            assertTrue(prompt.whole)
            assertTrue(started - prompt.to in 0..SpeechTiming.AFTER_PROMPT + SpeechTiming.SLACK, "question $i: read by ${prompt.to}, clock at $started")
            assertTrue(prompt.from - g.appeared(i) in 0..SpeechTiming.BEFORE_PROMPT + 200)
            assertEquals(if (i == 0) 20_000 else 30_000, g.round.remainingMs)
            g.pass(8_000)
            if (i == 0) assertEquals("A: Wrong 1 a. B: Right 1. C: Wrong 1 b. D: Wrong 1 c.", g.phone.texts.last())
            assertEquals(RoomPhase.QUESTION, g.phase)
            g.room.submitAnswer("ann", if (i == 0) "Right 1" else "Right 2")
            g.room.submitAnswer("host", "Wrong")
            g.pass(5_000)
            assertEquals("The answer is Right ${i + 1}.", g.phone.texts.last())
            g.session.next()
        }
        g.pass(10_000)
        assertEquals("Ann wins!", g.phone.texts.last())
        assertEquals(6, g.phone.heard.size)
        assertEquals(g.phone.texts.filter { !it.startsWith("What") }, listOf("A: Wrong 1 a. B: Right 1. C: Wrong 1 b. D: Wrong 1 c.", "The answer is Right 1.", "The answer is Right 2.", "Ann wins!"))
        assertFalse(g.narrator.speaking.value)
    }

    @Test
    fun `nothing about the answer is said before the reveal`() = runTest {
        val g = Game(this, on.copy(explanations = true))
        g.start(question(1), question(2))
        g.clockStart(0)
        g.pass(19_900)
        assertEquals(RoomPhase.QUESTION, g.phase)
        val before = g.phone.texts
        assertTrue(before.none { "answer is" in it || "Because" in it || "story number 2" in it }, before.toString())
        assertTrue("The answer is Right 1." in g.engine.made, "but it is ready")
        g.pass(100 + SpeechTiming.BEFORE_ANSWER + 10_000)
        assertEquals(listOf("The answer is Right 1.", "Because 1."), g.phone.texts.takeLast(2))
        assertEquals(20_000 + SpeechTiming.BEFORE_ANSWER, g.heard("The answer").from - g.clockStart(0))
    }

    @Test
    fun `the next question is prepared during the reveal`() = runTest {
        val g = Game(this, on)
        g.engine.workMs = 1_500
        g.start(question(1), question(2))
        g.clockStart(0)
        g.answerAll()
        g.pass(8_000)
        g.session.next()
        runCurrent()
        val length = g.round.prompt.length * 50L
        assertEquals(SpeechTiming.leadIn(length, 0), g.round.leadInMs)
        g.clockStart(1)
        assertEquals(SpeechTiming.BEFORE_PROMPT, g.heard("What").from - g.appeared(1))
        assertEquals(1, g.guest.map { it.second }.filter { it.round?.index == 1 && it.round!!.leadInMs > 0 }.size, "the right length from the start")
    }

    @Test
    fun `a clip that comes late moves the clock along`() = runTest {
        val g = Game(this, on)
        g.engine.workMs = 3_000
        g.start(question(1), question(2))
        val started = g.clockStart(0)
        val prompt = g.heard("What")
        assertTrue(prompt.from >= 3_000)
        assertTrue(started - prompt.to in 0..600, "$prompt, clock at $started")
    }

    @Test
    fun `a wrong estimate is put right either way`() = runTest {
        for (pace in listOf(20L, 120L)) {
            val g = Game(this, on)
            g.engine.msPerCharacter = pace
            g.start(question(1), question(2))
            val started = g.clockStart(0)
            assertTrue(started - g.heard("What").to in 0..600, "at $pace ms per character")
        }
    }

    @Test
    fun `an endless clip does not hold the clock for more than the limit`() = runTest {
        val g = Game(this, on)
        g.engine.msPerCharacter = 1_000
        g.start(question(1), question(2))
        val started = g.clockStart(0)
        assertEquals(Pacing.MAX_SPOKEN_LEAD_IN_MS, started - g.appeared(0))
        g.answerAll()
        assertFalse(g.phone.heard.last().whole, "and the reveal cuts it off")
        assertEquals(null, g.phone.playing)
    }

    @Test
    fun `without a voice the game keeps its usual pace`() = runTest {
        for (problem in VoiceProblem.entries) {
            val g = Game(this, on)
            g.engine.broken = problem
            g.start(question(1), question(2))
            assertTrue(g.clockStart(0) - g.appeared(0) <= Pacing.MAX_LEAD_IN_MS)
            g.answerAll()
            g.pass(5_000)
            g.session.next()
            runCurrent()
            assertEquals(Pacing.leadInMs(g.round.prompt), g.round.leadInMs, "and this time from the start")
            assertEquals(emptyList(), g.phone.heard)

            // It comes back by itself.
            g.engine.broken = null
            g.clockStart(1)
            g.answerAll()
            g.pass(4_000)
            assertEquals("The answer is Right 2.", g.phone.texts.last())
        }
    }

    @Test
    fun `an engine that hangs holds nobody up`() = runTest {
        val g = Game(this, on)
        g.engine.stuck = true
        g.start(question(1), question(2))
        assertTrue(g.clockStart(0) - g.appeared(0) <= SpeechTiming.PATIENCE + 100)
        g.answerAll()
        g.pass(3_000)
        g.session.next()
        runCurrent()
        assertTrue(g.clockStart(1) - g.appeared(1) <= SpeechTiming.PATIENCE + 100)
    }

    @Test
    fun `a call in the middle does not leave the clock waiting`() = runTest {
        val g = Game(this, on)
        g.phone.refuses = true
        g.start(question(1), question(2))
        assertTrue(g.clockStart(0) - g.appeared(0) <= Pacing.MAX_LEAD_IN_MS)
        assertEquals(emptyList(), g.phone.heard)
    }

    @Test
    fun `without the clock waiting, the prompt runs on into the answering time and the options follow`() = runTest {
        val g = Game(this, on.copy(clockWaits = false))
        g.start(question(1), question(2))
        assertEquals(Pacing.leadInMs(g.round.prompt), g.clockStart(0) - g.appeared(0))
        assertEquals(emptyList(), g.session.asked)
        g.pass(10_000)
        assertEquals(listOf(true, true), g.phone.heard.map { it.whole })
        assertTrue(g.phone.texts[1].startsWith("A: "))
        assertTrue(g.phone.heard[1].from >= g.phone.heard[0].to)
    }

    @Test
    fun `an older room server keeps its own clock and the reading goes on regardless`() = runTest {
        val g = Game(this, on, old = true)
        g.start(question(1), question(2))
        assertEquals(Pacing.leadInMs(g.round.prompt), g.clockStart(0) - g.appeared(0))
        g.pass(10_000)
        assertEquals(2, g.phone.heard.size)
    }

    @Test
    fun `switching off stops the voice and starts the clock, switching on picks up where the game is`() = runTest {
        val g = Game(this, on)
        g.start(question(1), question(2))
        g.pass(1_600)
        assertTrue(g.phone.playing != null && g.round.leadInMs > 0)
        g.options.value = on.copy(on = false)
        g.pass(1_000)
        assertEquals(null, g.phone.playing)
        assertEquals(0, g.round.leadInMs)
        g.answerAll()
        g.pass(5_000)
        assertEquals(1, g.phone.heard.size)
        g.options.value = on
        g.pass(5_000)
        assertEquals("The answer is Right 1.", g.phone.texts.last())
        g.options.value = on.copy(on = false)
        runCurrent()
        g.session.next()
        runCurrent()
        assertEquals(Pacing.leadInMs(g.round.prompt), g.round.leadInMs, "the request for the next question was taken back")
    }

    @Test
    fun `leaving the app is silence, coming back finishes the sentence without repeating the last`() = runTest {
        val g = Game(this, on)
        g.start(question(1), question(2))
        g.clockStart(0)
        g.pass(1_000)
        assertTrue(g.phone.playing!!.startsWith("A: "))
        g.phone.ready.value = false
        runCurrent()
        assertEquals(null, g.phone.playing)
        g.phone.ready.value = true
        g.pass(8_000)
        assertEquals(listOf(true, false, true), g.phone.heard.map { it.whole })
        assertEquals(g.phone.texts[1], g.phone.texts[2])
    }

    @Test
    fun `a better output is used while it is there`() = runTest {
        val g = Game(this, on)
        g.tv.startDelayMs = 1_000
        g.tv.ready.value = true
        g.start(question(1), question(2))
        val started = g.clockStart(0)
        assertEquals(emptyList(), g.phone.heard)
        assertTrue(started - g.tv.heard.single().to in 0..600, "its delay counts too")
        g.pass(1_000)
        g.tv.ready.value = false
        g.pass(8_000)
        assertFalse(g.tv.heard.last().whole)
        assertEquals(g.tv.texts.last(), g.phone.texts.single())
    }

    @Test
    fun `tie-breaks are read, and a tie is called one`() = runTest {
        val g = Game(this, on)
        g.config = g.config.copy(questionCount = 1, tieBreak = true)
        g.start(question(1), question(2))
        g.clockStart(0)
        g.answerAll()
        g.pass(6_000)
        g.session.next()
        g.clockStart(1)
        assertTrue("number 2" in g.phone.texts.last())
        assertTrue(g.round.tieBreak)
        g.answerAll()
        g.pass(6_000)
        g.session.next()
        g.pass(6_000)
        assertEquals(RoomPhase.FINISHED, g.phase)
        assertEquals("It's a tie!", g.phone.texts.last())
    }

    @Test
    fun `play again, abandoning a game and leaving`() = runTest {
        val g = Game(this, on)
        repeat(2) {
            g.start(question(1), question(2))
            g.clockStart(0)
            g.pass(500)
            g.session.backToLobby()
            g.pass(5_000)
            assertEquals(null, g.phone.playing)
            g.guest.clear()
        }
        assertEquals(2, g.phone.texts.count { it.startsWith("What") }, "the same question is read again in a new game")
        g.start(question(1), question(2))
        g.pass(1_000)
        assertTrue(g.phone.playing != null)
        g.session.leave()
        g.narrator.closed()
        runCurrent()
        assertEquals(null, g.phone.playing)
        val said = g.phone.heard.size
        g.pass(60_000)
        assertEquals(said, g.phone.heard.size)
    }

    @Test
    fun `off, a guest or a solo game means silence and no requests`() = runTest {
        val g = Game(this, NarratorOptions())
        g.start(question(1), question(2))
        g.clockStart(0)
        g.pass(30_000)
        assertEquals(emptyList(), g.engine.made)
        assertEquals(emptyList(), g.session.asked)

        val h = Game(this, on)
        val asGuest = h.guest.last().second
        for (room in listOf(asGuest, asGuest.copy(youId = asGuest.hostId, solo = true))) {
            h.narrator.onRoom(h.session, room.copy(phase = RoomPhase.QUESTION, round = g.guest.first { it.second.round != null }.second.round))
            h.pass(10_000)
        }
        assertEquals(emptyList(), h.phone.heard)
    }
}
