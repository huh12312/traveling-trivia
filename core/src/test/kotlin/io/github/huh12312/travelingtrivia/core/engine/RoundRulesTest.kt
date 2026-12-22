package io.github.huh12312.travelingtrivia.core.engine

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.score.Scoring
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The lead-in, time for typed answers, tie-breaks and the lobby's preview of the next game, all in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class RoundRulesTest {
    private class Seat : RoomEngine.Sink {
        val snapshots = mutableListOf<RoomSnapshot>()
        val last: RoomSnapshot get() = snapshots.last()
        val round get() = assertNotNull(last.round)
        override fun snapshot(room: RoomSnapshot) {
            snapshots += room
        }

        override fun closed(message: String?) = Unit
    }

    private val mc = multipleChoice(question("q1", Difficulty.EASY, answer = "Hedwig", distractors = listOf("Errol", "Pig", "Scabbers")))
    private val fillIn = typed(question("q2", Difficulty.HARD, answer = "Pikachu", distractors = listOf("Raichu", "Pichu", "Eevee")))
    private val lead = Pacing.leadInMs(mc.question.prompt)
    private val config = GameConfig(packIds = listOf("p"), questionCount = 1, secondsPerQuestion = 20)

    private fun TestScope.room(solo: Boolean = false, leadIn: (String) -> Long = Pacing::leadInMs) =
        RoomEngine(backgroundScope, "BCDF", solo = solo, clock = { testScheduler.currentTime }, leadIn = leadIn)

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun RoomEngine.seat(id: String) = Seat().also { join(id, id, it) }

    // ---- lead-in and clock ----

    @Test
    fun `the lead-in grows with the prompt between its bounds`() {
        assertEquals(1_200, Pacing.leadInMs("Who?"))
        assertEquals(1_200, Pacing.leadInMs("x".repeat(Pacing.SHORT_PROMPT)))
        assertEquals(3_500, Pacing.leadInMs("x".repeat(160)))
        assertEquals(3_500, Pacing.leadInMs("x".repeat(900)))
        val all = (0..200).map { Pacing.leadInMs("x".repeat(it)) }
        assertEquals(all.sorted(), all)
        assertTrue(Pacing.leadInMs("x".repeat(95)) in 2_300..2_400)
    }

    @Test
    fun `a question is read first and answered second`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.startGame("h", config, listOf(mc))
        with(ann.round) {
            assertEquals(mc.question.prompt, prompt)
            assertEquals("q1", questionId)
            assertEquals(emptyList(), options)
            assertEquals(lead, leadInMs)
            assertEquals(20_000, durationMs)
            assertEquals(20_000, remainingMs)
        }
        // Neither an answer nor time passing on the clock counts yet.
        pass(500)
        engine.submitAnswer("a", "Hedwig")
        assertFalse(host.last.players.any { it.answered })
        assertNull(ann.round.yourAnswer)

        // Reconnecting shows what is left of the lead-in.
        engine.disconnect("a", ann)
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        val back = engine.seat("a")
        assertEquals(lead - 500, back.round.leadInMs)
        assertEquals(20_000, back.round.remainingMs)
        assertEquals(emptyList(), back.round.options)

        pass(lead - 501)
        val before = back.snapshots.size
        engine.submitAnswer("a", "Hedwig")
        assertEquals(before, back.snapshots.size)
        pass(1)
        assertEquals(before + 1, back.snapshots.size, "a fresh snapshot announces the clock")
        with(back.round) {
            assertEquals(0, leadInMs)
            assertEquals(mc.options, options)
            assertEquals(20_000, remainingMs)
        }

        // The bonus and the time taken run from the start of the clock: 50 * 16/20 = 40.
        pass(4_000)
        engine.submitAnswer("a", "Hedwig")
        engine.submitAnswer("h", "Errol")
        with(host.last.players.single { it.id == "a" }) {
            assertEquals(140, score)
            assertEquals(4_000, lastRound?.answerMs)
        }
        assertEquals(mc.options, host.round.options, "the reveal has the options too")
        assertEquals(0, host.round.leadInMs)
    }

    @Test
    fun `time runs out after the lead-in plus the question's own duration`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        engine.startGame("h", config.copy(questionCount = 2), listOf(mc, fillIn))
        pass(lead + 19_999)
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        pass(1)
        assertEquals(RoomPhase.REVEAL, host.last.phase)

        engine.next("h")
        assertEquals(lead, host.round.leadInMs)
        assertEquals(30_000, host.round.durationMs, "typed answers get half as long again")
        pass(lead + 29_999)
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        assertEquals(20_000, Pacing.durationMs(20, QuestionKind.MULTIPLE_CHOICE))
        // At the last moment the bonus is all but gone, measured against 30 s and not 20.
        engine.submitAnswer("h", "Pikachu")
        assertEquals(200, host.last.you?.score)
    }

    @Test
    fun `a typed answer's speed bonus is measured against its own duration`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        engine.startGame("h", config, listOf(fillIn))
        pass(lead + 15_000)
        engine.submitAnswer("h", "Pikachu")
        assertEquals(50, host.last.you?.lastRound?.speedBonus) // 100 * 15/30
    }

    @Test
    fun `leaving during the lead-in leaves no timer behind and untimed solo has none`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        engine.startGame("h", config, listOf(mc))
        engine.backToLobby("h")
        val count = host.snapshots.size
        pass(60_000)
        assertEquals(count, host.snapshots.size)

        val solo = room(solo = true)
        val me = solo.seat("me")
        solo.startGame("me", config.copy(secondsPerQuestion = 0), listOf(fillIn))
        assertEquals(0, me.round.leadInMs)
        assertEquals(0, me.round.durationMs)
        solo.submitAnswer("me", "Pikachu")
        assertEquals(200, me.last.you?.score)
    }

    // ---- tie-breaks ----

    private fun extra(n: Int): GameQuestion = multipleChoice(question("t$n", Difficulty.EXPERT))
    private fun right(n: Int) = "Right t$n"
    private fun wrong(n: Int) = "Wrong A t$n"

    /** Plays one regular question that [winners] tie on and everyone else misses, up to its reveal. */
    private fun TestScope.tied(winners: List<String>, others: List<String>, reserves: Int, config: GameConfig = this@RoundRulesTest.config): Pair<RoomEngine, Map<String, Seat>> {
        val engine = room(leadIn = { 0 })
        val seats = (winners + others).associateWith { engine.seat(it) }
        engine.startGame(winners.first(), config, listOf(mc) + (1..reserves).map(::extra))
        assertEquals(1, seats.values.first().last.game?.totalQuestions)
        winners.forEach { engine.submitAnswer(it, "Hedwig") }
        others.forEach { engine.submitAnswer(it, "Errol") }
        assertEquals(RoomPhase.REVEAL, seats.values.first().last.phase)
        return engine to seats
    }

    private fun Seat.scores() = last.players.associate { it.id to it.score }

    @Test
    fun `no tie means no tie-break`() = runTest {
        val (engine, seats) = tied(listOf("h"), listOf("a", "b"), reserves = 3)
        val host = seats.getValue("h")
        assertEquals(false, host.round.reveal?.tieBreakNext)
        engine.next("h")
        assertEquals(RoomPhase.FINISHED, host.last.phase)
        assertEquals(mapOf("h" to 150, "a" to 0, "b" to 0), host.scores())
    }

    @Test
    fun `a two-way tie is settled by sudden death between those two`() = runTest {
        val (engine, seats) = tied(listOf("h", "a"), listOf("b"), reserves = 3)
        val host = seats.getValue("h")
        val bob = seats.getValue("b")
        assertEquals(true, host.round.reveal?.tieBreakNext)
        engine.next("h")
        with(bob.last) {
            assertEquals(RoomPhase.QUESTION, phase)
            val round = assertNotNull(round)
            assertTrue(round.tieBreak)
            assertEquals(1, round.tieBreakNumber)
            assertEquals(listOf("h", "a"), round.eligiblePlayerIds)
            assertFalse(round.canAnswer("b"))
            assertEquals(1, round.index)
            assertEquals(2, game?.totalQuestions, "reads as 2 of 2, not 2 of 1")
            assertEquals(extra(1).options, round.options, "spectators see the question")
        }
        engine.submitAnswer("b", right(1))
        assertFalse(bob.last.players.single { it.id == "b" }.answered)

        // Both wrong: nothing changes and the next reserve comes up.
        engine.submitAnswer("h", wrong(1))
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        engine.submitAnswer("a", wrong(1))
        assertEquals(RoomPhase.REVEAL, host.last.phase, "nobody waits for a spectator")
        assertEquals(true, host.round.reveal?.tieBreakNext)
        engine.next("h")
        // Both right: still tied, however fast either was.
        pass(1_000)
        engine.submitAnswer("a", right(2))
        pass(5_000)
        engine.submitAnswer("h", right(2))
        assertEquals(mapOf("h" to 150, "a" to 150, "b" to 0), host.scores())
        engine.next("h")
        assertEquals(3, host.round.tieBreakNumber)
        engine.submitAnswer("a", right(3))
        engine.submitAnswer("h", wrong(3))
        assertEquals(false, host.round.reveal?.tieBreakNext)
        with(host.last.players.single { it.id == "a" }) {
            assertEquals(Scoring.TIE_BREAK_POINTS, lastRound?.points)
            assertEquals(1, correctCount)
            assertEquals(1, streak)
        }
        assertNull(host.last.players.single { it.id == "b" }.lastRound)
        engine.next("h")
        assertEquals(RoomPhase.FINISHED, host.last.phase)
        assertEquals(mapOf("h" to 150, "a" to 160, "b" to 0), host.scores())
        assertEquals(1, host.last.game?.totalQuestions)
    }

    @Test
    fun `a three-way tie narrows down and those knocked out rank below`() = runTest {
        val (engine, seats) = tied(listOf("h", "a", "b"), listOf("c"), reserves = 3)
        val host = seats.getValue("h")
        engine.next("h")
        engine.submitAnswer("h", wrong(1))
        engine.submitAnswer("a", right(1))
        engine.submitAnswer("b", right(1))
        assertEquals(listOf("h", "a", "b"), host.round.eligiblePlayerIds, "the reveal still shows who played it")
        engine.next("h")
        assertEquals(listOf("a", "b"), host.round.eligiblePlayerIds)
        engine.submitAnswer("a", right(2))
        pass(20_000) // b runs out of time
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        engine.next("h")
        assertEquals(RoomPhase.FINISHED, host.last.phase)
        assertEquals(mapOf("h" to 150, "a" to 170, "b" to 160, "c" to 0), host.scores())
    }

    @Test
    fun `first place is shared when the reserves or the three tie-breaks run out`() = runTest {
        for (reserves in listOf(1, 2, 3, 6)) {
            val (engine, seats) = tied(listOf("h", "a"), emptyList(), reserves)
            val host = seats.getValue("h")
            for (n in 1..minOf(reserves, GameConfig.MAX_TIE_BREAKS)) {
                engine.next("h")
                assertEquals(n, host.round.tieBreakNumber)
                engine.submitAnswer("h", right(n))
                engine.submitAnswer("a", right(n))
            }
            assertEquals(false, host.round.reveal?.tieBreakNext)
            engine.next("h")
            assertEquals(RoomPhase.FINISHED, host.last.phase)
            assertEquals(mapOf("h" to 150, "a" to 150), host.scores())
        }
    }

    @Test
    fun `without reserves, with the option off, or against someone who left, a tie stands`() = runTest {
        val (none, noneSeats) = tied(listOf("h", "a"), emptyList(), reserves = 0)
        none.next("h")
        assertEquals(RoomPhase.FINISHED, noneSeats.getValue("h").last.phase)
        val (off, offSeats) = tied(listOf("h", "a"), emptyList(), reserves = 3, config = config.copy(tieBreak = false))
        off.next("h")
        assertEquals(RoomPhase.FINISHED, offSeats.getValue("h").last.phase)

        val (gone, goneSeats) = tied(listOf("h", "a"), emptyList(), reserves = 3)
        val host = goneSeats.getValue("h")
        gone.disconnect("a", goneSeats.getValue("a"))
        assertEquals(false, host.round.reveal?.tieBreakNext)
        gone.next("h")
        assertEquals(RoomPhase.FINISHED, host.last.phase)
        assertEquals(mapOf("h" to 150, "a" to 150), host.scores())
    }

    @Test
    fun `a tied player who drops is not waited for and forfeits unless they return in time`() = runTest {
        for (returns in listOf(false, true)) {
            val (engine, seats) = tied(listOf("h", "a"), listOf("b"), reserves = 3)
            val host = seats.getValue("h")
            engine.next("h")
            engine.submitAnswer("h", wrong(1))
            engine.disconnect("a", seats.getValue("a"))
            assertEquals(RoomPhase.REVEAL, host.last.phase)
            assertEquals(false, host.round.reveal?.tieBreakNext)
            if (returns) {
                val back = engine.seat("a")
                assertEquals(true, back.round.reveal?.tieBreakNext)
                engine.next("h")
                assertEquals(2, back.round.tieBreakNumber)
                engine.submitAnswer("a", right(2))
                engine.submitAnswer("h", wrong(2))
                engine.next("h")
                assertEquals(mapOf("h" to 150, "a" to 160, "b" to 0), host.scores())
            } else {
                engine.next("h")
                assertEquals(mapOf("h" to 160, "a" to 150, "b" to 0), host.scores())
            }
            assertEquals(RoomPhase.FINISHED, host.last.phase)
        }
    }

    @Test
    fun `when all tied players drop the timer still ends the round and first place is shared`() = runTest {
        val (engine, seats) = tied(listOf("h", "a", "b"), listOf("c"), reserves = 3, config = config.copy(autoAdvanceSeconds = 5))
        pass(5_000)
        for (id in listOf("h", "a", "b")) engine.disconnect(id, seats.getValue(id))
        val watcher = seats.getValue("c")
        assertEquals(RoomPhase.QUESTION, watcher.last.phase)
        pass(20_000)
        assertEquals(RoomPhase.REVEAL, watcher.last.phase)
        pass(5_000)
        assertEquals(RoomPhase.FINISHED, watcher.last.phase)
        assertEquals(mapOf("h" to 150, "a" to 150, "b" to 150, "c" to 0), watcher.scores())
    }

    @Test
    fun `tie-breaks have a lead-in and advance by themselves when the game does`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        engine.seat("a")
        engine.startGame("h", config.copy(autoAdvanceSeconds = 5), listOf(mc, extra(1), extra(2)))
        pass(lead)
        engine.submitAnswer("h", "Hedwig")
        engine.submitAnswer("a", "Hedwig")
        pass(5_000)
        assertTrue(host.round.tieBreak && host.round.leadInMs > 0 && host.round.options.isEmpty())
        engine.submitAnswer("a", right(1))
        pass(host.round.leadInMs)
        engine.submitAnswer("h", right(1))
        pass(20_000)
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        pass(5_000)
        assertEquals(RoomPhase.FINISHED, host.last.phase)
        assertEquals(mapOf("h" to 160, "a" to 150), host.scores())
    }

    @Test
    fun `a solo game never tie-breaks and ignores reserves`() = runTest {
        val engine = room(solo = true)
        val me = engine.seat("me")
        engine.startGame("me", config.copy(secondsPerQuestion = 0), listOf(mc, extra(1)))
        assertEquals(1, me.last.game?.totalQuestions)
        assertEquals(false, me.last.game?.config?.tieBreak)
        engine.submitAnswer("me", "Errol")
        engine.next("me")
        assertEquals(RoomPhase.FINISHED, me.last.phase)
    }

    // ---- lobby preview ----

    @Test
    fun `only the host's plan shows, only in the lobby, and as it would be played`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        assertNull(ann.last.planned)
        val plan = GameSummary(config.copy(secondsPerQuestion = 0), listOf("Disney"), 7)
        engine.planGame("a", plan)
        assertNull(ann.last.planned)
        engine.planGame("h", plan)
        assertEquals(listOf("Disney"), ann.last.planned?.packNames)
        assertEquals(7, ann.last.planned?.totalQuestions)
        assertEquals(GameConfig.DEFAULT_SECONDS, ann.last.planned?.config?.secondsPerQuestion)
        val count = ann.snapshots.size
        engine.planGame("h", plan)
        assertEquals(count, ann.snapshots.size, "nothing new, nothing sent")
        assertEquals(ann.last.planned, engine.seat("z").last.planned, "newcomers see it at once")

        engine.startGame("h", config, listOf(mc))
        assertNull(host.last.planned)
        engine.planGame("h", plan.copy(totalQuestions = 9))
        engine.backToLobby("h")
        assertEquals(7, ann.last.planned?.totalQuestions)
    }

    @Test
    fun `removing a tie-break contestant leaves the win to the other`() = runTest {
        val (engine, seats) = tied(listOf("h", "a"), listOf("b"), reserves = 3)
        val host = seats.getValue("h")
        engine.next("h")
        engine.submitAnswer("h", wrong(1))
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        engine.removePlayer("h", "a")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertEquals(false, host.round.reveal?.tieBreakNext)
        engine.next("h")
        assertEquals(RoomPhase.FINISHED, host.last.phase)
        assertEquals(listOf("h", "b"), host.last.players.map { it.id })
        assertTrue(host.scores().getValue("h") > host.scores().getValue("b"))
    }

    @Test
    fun `removing every tie-break contestant ends the question without opening it to the rest`() = runTest {
        // The host misses the regular question, so it is not in the tie.
        val engine = room(leadIn = { 0 })
        val host = engine.seat("h")
        for (id in listOf("a", "b")) engine.seat(id)
        engine.startGame("h", config, listOf(mc) + (1..3).map(::extra))
        engine.submitAnswer("h", "Errol")
        for (id in listOf("a", "b")) engine.submitAnswer(id, "Hedwig")
        engine.next("h")
        assertTrue(host.round.tieBreak)
        engine.removePlayer("h", "a")
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        engine.removePlayer("h", "b")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertFalse(host.round.canAnswer("h"))
        engine.next("h")
        assertEquals(RoomPhase.FINISHED, host.last.phase)
        assertEquals(mapOf("h" to 0), host.scores())
    }

    @Test
    fun `removing a tied player before the tie-break calls it off`() = runTest {
        val (engine, seats) = tied(listOf("h", "a"), listOf("b"), reserves = 3)
        val host = seats.getValue("h")
        assertEquals(true, host.round.reveal?.tieBreakNext)
        engine.removePlayer("h", "a")
        assertEquals(false, host.round.reveal?.tieBreakNext)
        engine.next("h")
        assertEquals(RoomPhase.FINISHED, host.last.phase)
    }
}
