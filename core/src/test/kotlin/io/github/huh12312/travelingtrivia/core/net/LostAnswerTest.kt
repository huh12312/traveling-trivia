package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** An answer given in the moments before a dropped connection is noticed. */
class LostAnswerTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = RoomServer(requestedPort = 0, bindHost = "127.0.0.1").also { it.start() }
    private val timings = RemoteGameSession.Timings(reconnectWindowMs = 10_000, firstBackoffMs = 50, maxBackoffMs = 100)
    private val config = GameConfig(packIds = listOf("p"), questionCount = 2, secondsPerQuestion = 30)

    private fun asked(id: String) = multipleChoice(question(id, Difficulty.EASY, answer = "Hedwig", distractors = listOf("Errol", "Pig", "Scabbers")))

    @AfterTest
    fun tearDown() {
        scope.cancel()
        server.stop()
    }

    /** A connection that can go dead without either end hearing of it, and later break. */
    private inner class Line {
        @Volatile
        var inRange = true

        /** Messages from this device vanish. */
        @Volatile
        var losesOutgoing = false

        /** Messages to this device vanish. */
        @Volatile
        var losesIncoming = false
        val answersSent = CopyOnWriteArrayList<String>()

        @Volatile
        private var current: MessageLink? = null

        suspend fun connect(): MessageLink {
            if (!inRange) throw IOException("Nobody there")
            val (mine, theirs) = MessageLinks.pair()
            server.attach(theirs)
            current = mine
            return object : MessageLink by mine {
                override suspend fun send(text: String) {
                    if ("\"answer\"" in text) answersSent += text
                    if (!losesOutgoing) mine.send(text)
                }

                override suspend fun receive(): String? {
                    while (true) {
                        val text = mine.receive()
                        if (text == null || !losesIncoming) return text
                    }
                }
            }
        }

        fun breakNow() = runBlocking {
            inRange = false
            current?.close()
            losesOutgoing = false
            losesIncoming = false
        }
    }

    private fun awaitRoom(session: GameSession, what: String, predicate: (RoomSnapshot) -> Boolean): RoomSnapshot = runBlocking {
        withTimeout(10_000) {
            val state = session.state.first { it is SessionState.Closed || it is SessionState.Active && predicate(it.room) }
            assertIs<SessionState.Active>(state, "waiting for $what").room
        }
    }

    private fun awaitOpen(session: GameSession, id: String) =
        awaitRoom(session, "$id open") { it.phase == RoomPhase.QUESTION && it.round?.questionId == id && it.round.leadInMs == 0L }

    private fun awaitAnswersSent(line: Line, count: Int) = runBlocking { withTimeout(5_000) { while (line.answersSent.size < count) delay(5) } }

    private val line = Line()
    private val host = RemoteGameSession(scope, Line()::connect, null, "Host", "host-id", timings)
    private val ann = RemoteGameSession(scope, line::connect, awaitRoom(host, "room") { true }.roomCode, "Ann", "ann-id", timings)

    private fun start(vararg ids: String) {
        awaitRoom(ann, "Ann in") { it.players.size == 2 }
        awaitRoom(host, "Ann in") { it.players.size == 2 && it.phase == RoomPhase.LOBBY }
        host.startGame(config, ids.map(::asked))
        awaitOpen(host, ids[0])
        awaitOpen(ann, ids[0])
    }

    private fun loseAnswer(answer: String) {
        line.losesOutgoing = true
        ann.submitAnswer(answer)
        awaitAnswersSent(line, 1)
        line.breakNow()
        awaitRoom(ann, "Ann offline") { it.you?.connected == false }
        awaitRoom(host, "Ann gone") { !it.players.last().connected }
    }

    @Test
    fun `an answer lost with the connection is sent again while its question is open`() {
        start("q1", "q2")
        loseAnswer("Hedwig")
        ann.submitAnswer("Errol") // while offline: dropped, and it does not replace the first
        line.inRange = true
        val back = awaitRoom(ann, "answer confirmed") { it.you?.connected == true && it.round?.yourAnswer != null }
        assertEquals("Hedwig", back.round?.yourAnswer)
        host.submitAnswer("Errol")
        assertEquals(listOf(false, true), awaitRoom(host, "reveal") { it.phase == RoomPhase.REVEAL }.players.map { it.lastRound?.correct })
        assertEquals(2, line.answersSent.size)
    }

    @Test
    fun `an answer lost with the connection is dropped once its question has moved on`() {
        start("q1", "q2")
        loseAnswer("Hedwig")
        host.submitAnswer("Hedwig")
        awaitRoom(host, "reveal") { it.phase == RoomPhase.REVEAL }
        host.next()
        awaitOpen(host, "q2")
        line.inRange = true
        assertNull(awaitRoom(ann, "Ann back") { it.you?.connected == true }.round?.yourAnswer)
        awaitOpen(ann, "q2")
        ann.submitAnswer("Pig")
        assertEquals("Pig", awaitRoom(ann, "new answer") { it.round?.yourAnswer != null }.round?.yourAnswer)
        assertEquals(2, line.answersSent.size)
    }

    @Test
    fun `an answer lost with the connection does not land on the next game's question of the same number`() {
        start("q1", "q2")
        loseAnswer("Hedwig")
        host.backToLobby()
        awaitRoom(host, "lobby") { it.phase == RoomPhase.LOBBY }
        host.startGame(config, listOf(asked("r1"), asked("r2")))
        awaitOpen(host, "r1")
        line.inRange = true
        awaitOpen(ann, "r1")
        host.submitAnswer("Errol")
        // Ann has not answered, so the round stays open for her.
        val seen = awaitRoom(ann, "host answered") { it.players.first().answered }
        assertEquals(RoomPhase.QUESTION, seen.phase)
        assertNull(seen.round?.yourAnswer)
        assertEquals(1, line.answersSent.size)
    }

    @Test
    fun `an answer that did arrive is not sent again`() {
        start("q1", "q2")
        line.losesIncoming = true
        ann.submitAnswer("Hedwig")
        awaitRoom(host, "Ann answered") { it.players.last().answered }
        line.breakNow()
        awaitRoom(ann, "Ann offline") { it.you?.connected == false }
        line.inRange = true
        assertEquals("Hedwig", awaitRoom(ann, "Ann back") { it.you?.connected == true }.round?.yourAnswer)
        host.submitAnswer("Errol")
        awaitRoom(ann, "reveal") { it.phase == RoomPhase.REVEAL }
        assertEquals(1, line.answersSent.size)
    }
}
