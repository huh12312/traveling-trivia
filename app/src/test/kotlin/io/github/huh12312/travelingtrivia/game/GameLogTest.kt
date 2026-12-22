package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.data.question
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** [GameLog] fed by the real engine, the way `GameHolder` feeds it: one log per device, cleared when the room changes. */
class GameLogTest {
    private class Device(val id: String) : RoomEngine.Sink {
        val log = GameLog()
        lateinit var room: RoomSnapshot

        /** False while this device's connection is down or its reader is behind: snapshots go by unseen. */
        var listening = true

        override fun snapshot(room: RoomSnapshot) {
            if (!listening) return
            this.room = room
            log.record(room)
        }

        override fun closed(message: String?) = Unit

        /** What `GameHolder.release` does whenever a session ends or another begins. */
        fun enter(engine: RoomEngine) {
            log.clear()
            engine.join(id, id, this)
        }

        val asked get() = log.entries.map { it.questionId }
        val awards get() = Awards.of(room.players, log.entries, room.game!!.totalQuestions).associate { a -> a.kind to a.winners.map { it.id } }
    }

    private fun ids(game: String, numbers: IntRange) = numbers.map { "$game$it" }

    private fun CoroutineScope.room(solo: Boolean = false) = RoomEngine(this, if (solo) "" else "ABCD", solo = solo, clock = { 0 }, leadIn = { 0 })

    private fun questions(game: String, count: Int) =
        (1..count).map { n -> question("$game$n").let { GameQuestion(it, "p", "P", QuestionKind.MULTIPLE_CHOICE, it.distractors + it.answer) } }

    private fun RoomEngine.start(host: Device, game: String, count: Int = 5) =
        startGame(host.id, GameConfig(listOf("p"), questionCount = count, secondsPerQuestion = if (host.room.solo) 0 else 20), questions(game, count))

    /** Everyone in [right] answers correctly, everyone in [wrong] does not. */
    private fun RoomEngine.play(right: List<Device>, wrong: List<Device> = emptyList()) {
        val id = right.plus(wrong).first().room.round!!.questionId
        right.forEach { submitAnswer(it.id, "Right $id") }
        wrong.forEach { submitAnswer(it.id, "Wrong one") }
    }

    @Test
    fun `an abandoned solo game does not leak into a game joined late, nor that one into the next`() = runTest {
        val host = Device("host")
        val tablet = Device("tablet")
        val solo = backgroundScope.room(solo = true)
        tablet.enter(solo)
        solo.start(tablet, "solo")
        solo.play(listOf(tablet))
        solo.next(tablet.id)
        solo.play(listOf(tablet))
        assertEquals(ids("solo", 1..2), tablet.asked)

        val room = backgroundScope.room()
        host.enter(room)
        room.start(host, "a")
        repeat(2) {
            room.play(listOf(host))
            room.next(host.id)
        }
        tablet.enter(room)
        assertEquals(emptyList(), tablet.asked)
        repeat(3) {
            room.play(listOf(host, tablet))
            room.next(host.id)
        }
        assertEquals(RoomPhase.FINISHED, tablet.room.phase)
        assertEquals(ids("a", 3..5), tablet.asked)
        assertEquals(mapOf(AwardKind.MOST_CORRECT to listOf("host")), tablet.awards)
        assertEquals(ids("a", 1..5), host.asked)
        assertEquals(listOf("host"), host.awards[AwardKind.LONGEST_STREAK])

        // The late joiner has no entries for questions 1 and 2, so nothing collides until question 3.
        room.backToLobby(host.id)
        room.start(host, "b")
        for (n in 1..5) {
            room.play(listOf(tablet), listOf(host))
            assertEquals(ids("b", 1..n), tablet.asked)
            assertEquals(ids("b", 1..n), host.asked)
            room.next(host.id)
        }
        assertEquals(listOf("tablet"), tablet.awards[AwardKind.LONGEST_STREAK])
        assertEquals(host.awards, tablet.awards)
    }

    @Test
    fun `the log of a finished game stays until the next one's first question`() = runTest {
        val host = Device("host")
        val guest = Device("guest")
        val room = backgroundScope.room()
        listOf(host, guest).forEach { it.enter(room) }
        room.start(host, "a", 1)
        room.play(listOf(host), listOf(guest))
        room.next(host.id)
        room.backToLobby(host.id)
        assertEquals(ids("a", 1..1), guest.asked)
        room.start(host, "b", 2)
        assertEquals(emptyList(), guest.asked)
        assertEquals(emptyList(), host.asked)
    }

    @Test
    fun `a game abandoned halfway through leaves nothing behind`() = runTest {
        val host = Device("host")
        val guest = Device("guest")
        val room = backgroundScope.room()
        listOf(host, guest).forEach { it.enter(room) }
        room.start(host, "a")
        repeat(3) {
            room.play(listOf(host, guest))
            room.next(host.id)
        }
        room.backToLobby(host.id)
        room.start(host, "b", 1)
        room.play(listOf(host, guest))
        assertEquals(ids("b", 1..1), host.asked)
        assertEquals(ids("b", 1..1), guest.asked)
    }

    @Test
    fun `playing the same questions again solo starts a new log`() = runTest {
        val me = Device("solo")
        val room = backgroundScope.room(solo = true)
        me.enter(room)
        repeat(2) {
            room.start(me, "a", 2)
            assertEquals(emptyList(), me.asked)
            repeat(2) {
                room.play(listOf(me))
                room.next(me.id)
            }
            assertEquals(ids("a", 1..2), me.asked)
            room.backToLobby(me.id)
        }
    }

    @Test
    fun `a new game is noticed even when the end of the last one was missed`() = runTest {
        // How far each game got on this device: the next round it sees may have a higher, equal or lower number.
        for ((before, after) in listOf(2 to 1, 2 to 2, 1 to 3)) {
            val host = Device("host")
            val guest = Device("guest")
            val room = backgroundScope.room()
            listOf(host, guest).forEach { it.enter(room) }
            room.start(host, "a")
            repeat(before) { n ->
                if (n > 0) room.next(host.id)
                room.play(listOf(host, guest))
            }
            guest.listening = false
            room.backToLobby(host.id)
            room.start(host, "b")
            repeat(after - 1) {
                room.play(listOf(guest), listOf(host))
                room.next(host.id)
            }
            guest.listening = true
            room.play(listOf(host, guest))
            assertEquals(ids("b", after..after), guest.asked, "$before then $after")
        }
    }

    @Test
    fun `a missed reveal means the awards that need every round are left out`() = runTest {
        val host = Device("host")
        val guest = Device("guest")
        val room = backgroundScope.room()
        listOf(host, guest).forEach { it.enter(room) }
        room.start(host, "a", 3)
        for (n in 1..3) {
            guest.listening = n != 2
            room.play(listOf(host), listOf(guest))
            room.next(host.id)
        }
        assertEquals(listOf("a1", "a3"), guest.asked)
        assertEquals(setOf(AwardKind.MOST_CORRECT), guest.awards.keys)
        assertEquals(3, host.awards.size)
    }

    @Test
    fun `tie-breaks belong to the same game and each question is reported once`() = runTest {
        val host = Device("host")
        val guest = Device("guest")
        val room = backgroundScope.room()
        listOf(host, guest).forEach { it.enter(room) }
        room.startGame(host.id, GameConfig(listOf("p"), questionCount = 1, tieBreak = true), questions("a", 3))
        room.play(listOf(host, guest))
        room.next(host.id)
        assertEquals(1, guest.room.round!!.tieBreakNumber)
        val question = guest.room
        room.play(listOf(host), listOf(guest))
        assertNull(guest.log.record(guest.room), "the same reveal again")
        assertNull(GameLog().record(question), "no answer to keep yet")
        assertNotNull(GameLog().record(guest.room))
        room.next(host.id)
        assertEquals(listOf(0, 1), guest.log.entries.map { it.tieBreakNumber })
        assertEquals(setOf(AwardKind.MOST_CORRECT, AwardKind.FASTEST), guest.awards.keys)
    }
}
