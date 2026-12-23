package io.github.huh12312.travelingtrivia.core.engine

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The lead-in a host may ask for while its device reads the question aloud, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpokenLeadInTest {
    private class Seat : RoomEngine.Sink {
        val snapshots = mutableListOf<RoomSnapshot>()
        val last: RoomSnapshot get() = snapshots.last()
        val round get() = assertNotNull(last.round)
        override fun snapshot(room: RoomSnapshot) {
            snapshots += room
        }

        override fun closed(message: String?) = Unit
    }

    private val questions = List(4) { multipleChoice(question("q$it")) }
    private val usual = Pacing.leadInMs(questions[0].question.prompt)
    private val config = GameConfig(packIds = listOf("p"), questionCount = 3, secondsPerQuestion = 20)

    private fun TestScope.room(solo: Boolean = false) = RoomEngine(backgroundScope, "BCDF", solo = solo, clock = { testScheduler.currentTime })

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun RoomEngine.seat(id: String) = Seat().also { join(id, id, it) }

    @Test
    fun `the clock waits for as long as the host asked, and the speed bonus is measured from there`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.setLeadIn("h", 0, 7_000)
        engine.startGame("h", config, questions)
        assertEquals(7_000, ann.round.leadInMs)
        assertEquals(20_000, ann.round.remainingMs)
        assertEquals(emptyList(), ann.round.options)
        pass(6_999)
        engine.submitAnswer("a", questions[0].question.answer)
        assertEquals(0, ann.last.players.count { it.answered })
        pass(1)
        assertEquals(0, ann.round.leadInMs)
        assertEquals(20_000, ann.round.remainingMs)
        engine.submitAnswer("a", questions[0].question.answer)
        engine.submitAnswer("h", questions[0].question.answer)
        assertEquals(0, host.last.players.first { it.id == "a" }.lastRound?.answerMs)

        // Asked during the reveal, for the next question only.
        engine.setLeadIn("h", 1, 9_000)
        engine.next("h")
        assertEquals(9_000, ann.round.leadInMs)
        pass(9_000 + 20_000)
        engine.next("h")
        assertEquals(usual, ann.round.leadInMs)
    }

    @Test
    fun `a lead-in under way can be made longer or shorter, within limits`() = runTest {
        val engine = room()
        engine.seat("h")
        val ann = engine.seat("a")
        engine.startGame("h", config, questions)
        pass(1_000)
        engine.setLeadIn("h", 0, 5_000)
        assertEquals(5_000, ann.round.leadInMs)
        pass(2_000)
        engine.setLeadIn("h", 0, 500)
        assertEquals(500, ann.round.leadInMs)
        pass(499)
        assertTrue(ann.round.leadInMs > 0)
        pass(1)
        assertEquals(0, ann.round.leadInMs)
        val before = ann.snapshots.size
        engine.setLeadIn("h", 0, 5_000)
        assertEquals(before, ann.snapshots.size, "too late: the clock runs")
        pass(20_000)
        assertEquals(RoomPhase.REVEAL, ann.last.phase)

        engine.next("h")
        engine.setLeadIn("h", 1, Long.MAX_VALUE)
        assertEquals(Pacing.MAX_SPOKEN_LEAD_IN_MS, ann.round.leadInMs)
        pass(15_000)
        engine.setLeadIn("h", 1, 2_000)
        engine.setLeadIn("h", 1, 15_000)
        assertEquals(Pacing.MAX_SPOKEN_LEAD_IN_MS - 15_000, ann.round.leadInMs, "the limit is for the whole lead-in")
        engine.setLeadIn("h", 1, 0)
        assertEquals(0, ann.round.leadInMs, "the voice gave up")
        assertEquals(20_000, ann.round.remainingMs)
        pass(20_000)

        engine.next("h")
        pass(100)
        engine.setLeadIn("h", 2, 8_000)
        engine.setLeadIn("h", 2, 0)
        assertEquals(usual - 100, ann.round.leadInMs, "never shorter than it takes to read")
        pass(usual - 100)
        assertEquals(0, ann.round.leadInMs)
    }

    @Test
    fun `requests are bounded, can be taken back and do not outlive their game`() = runTest {
        val engine = room()
        engine.seat("h")
        val ann = engine.seat("a")
        engine.setLeadIn("a", 0, 9_000)
        engine.setLeadIn("h", 0, 9_000)
        engine.setLeadIn("h", 0, 0)
        engine.setLeadIn("h", 1, 500)
        engine.setLeadIn("h", 2, 9_000)
        engine.setLeadIn("h", -1, 9_000)
        engine.setLeadIn("h", 1_000_000, 9_000)
        engine.startGame("h", config, questions)
        assertEquals(usual, ann.round.leadInMs, "neither a guest's request nor one taken back")
        engine.setLeadIn("a", 0, 9_000)
        assertEquals(usual, ann.round.leadInMs)
        pass(usual + 20_000)
        engine.next("h")
        assertEquals(usual, ann.round.leadInMs, "a request below the usual changes nothing")

        engine.backToLobby("h")
        engine.startGame("h", config, questions)
        repeat(2) {
            pass(usual + 20_000)
            engine.next("h")
        }
        assertEquals(2, ann.round.index)
        assertEquals(usual, ann.round.leadInMs)
    }

    @Test
    fun `solo games take no notice`() = runTest {
        val engine = room(solo = true)
        val me = engine.seat("h")
        engine.setLeadIn("h", 0, 9_000)
        engine.startGame("h", config.copy(secondsPerQuestion = 0), questions)
        assertEquals(0, me.round.leadInMs)
        engine.setLeadIn("h", 0, 9_000)
        assertEquals(0, me.round.leadInMs)
    }
}
