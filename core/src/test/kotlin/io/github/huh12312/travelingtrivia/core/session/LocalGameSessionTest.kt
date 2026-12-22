package io.github.huh12312.travelingtrivia.core.session

import io.github.huh12312.travelingtrivia.core.engine.Pacing
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.typed
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalGameSessionTest {
    private val q1 = multipleChoice(question("q1", Difficulty.EASY, answer = "Hedwig", distractors = listOf("Errol", "Pig", "Scabbers")))
    private val q2 = typed(question("q2", Difficulty.EXPERT, answer = "Tom Bombadil", distractors = listOf("Goldberry", "Radagast", "Beorn")))

    private val GameSession.room: RoomSnapshot get() = assertIs<SessionState.Active>(state.value).room

    @Test
    fun `a solo untimed game from start to finish and back to the lobby`() = runTest {
        val session = Sessions.solo(backgroundScope, "  Frodo  ")
        with(session.room) {
            assertEquals(RoomPhase.LOBBY, phase)
            assertTrue(solo)
            assertTrue(isHost)
            assertEquals("", roomCode)
            assertEquals(listOf("Frodo"), players.map { it.name })
        }

        session.next() // ignored in the lobby
        session.submitAnswer("x")
        session.startGame(GameConfig(listOf("p"), questionCount = 2, secondsPerQuestion = 0), listOf(q1, q2))
        assertEquals(RoomPhase.QUESTION, session.room.phase)
        assertEquals(0, session.room.round?.durationMs)
        assertNull(session.room.round?.reveal)

        session.submitAnswer("Hedwig")
        assertEquals(RoomPhase.REVEAL, session.room.phase)
        assertEquals("Hedwig", session.room.round?.reveal?.correctAnswer)
        assertEquals(100, session.room.you?.score)

        session.next()
        assertEquals(1, session.room.round?.index)
        session.submitAnswer("tom bombadill")
        assertEquals(true, session.room.you?.lastRound?.correct)
        assertEquals(100 + 300 + 30, session.room.you?.score)

        session.next()
        assertEquals(RoomPhase.FINISHED, session.room.phase)
        assertEquals(2, session.room.you?.correctCount)

        session.backToLobby()
        assertEquals(RoomPhase.LOBBY, session.room.phase)
        session.startGame(GameConfig(listOf("p"), secondsPerQuestion = 0), listOf(q1))
        assertEquals(0, session.room.you?.score)

        session.leave()
        assertEquals(SessionState.Closed(null), session.state.value)
        session.submitAnswer("Hedwig")
        session.leave()
        assertEquals(SessionState.Closed(null), session.state.value)
    }

    @Test
    fun `a timed solo game runs out the clock`() = runTest {
        val session = LocalGameSession(backgroundScope, "Sam", clock = { testScheduler.currentTime })
        session.startGame(GameConfig(listOf("p"), secondsPerQuestion = 15), listOf(q1, q2))
        assertEquals(15_000, session.room.round?.remainingMs)
        advanceTimeBy(Pacing.leadInMs(q1.question.prompt) + 14_999)
        runCurrent()
        assertEquals(RoomPhase.QUESTION, session.room.phase)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(RoomPhase.REVEAL, session.room.phase)
        assertEquals(false, session.room.you?.lastRound?.correct)
        assertNull(session.room.you?.lastRound?.answer)

        session.next()
        assertEquals(22_500, session.room.round?.durationMs)
        advanceTimeBy(Pacing.leadInMs(q2.question.prompt) + 4_500)
        session.submitAnswer("Tom Bombadil")
        // 300 + speed 150 * 18/22.5 = 120
        assertEquals(420, session.room.you?.score)
    }

    @Test
    fun `removing a player does nothing in a solo game`() = runTest {
        val session = LocalGameSession(backgroundScope, "Sam", clock = { testScheduler.currentTime })
        val before = session.state.value
        session.removePlayer(session.room.youId)
        assertEquals(before, session.state.value)
    }
}
