package io.github.huh12312.travelingtrivia.core.engine

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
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

@OptIn(ExperimentalCoroutinesApi::class)
class RoomEngineTest {

    private class Seat : RoomEngine.Sink {
        val snapshots = mutableListOf<RoomSnapshot>()
        var closed = false
        var closedMessage: String? = null
        val last: RoomSnapshot get() = snapshots.last()

        override fun snapshot(room: RoomSnapshot) {
            check(!closed) { "snapshot after closed" }
            snapshots += room
        }

        override fun closed(message: String?) {
            check(!closed) { "closed twice" }
            closed = true
            closedMessage = message
        }
    }

    private val q1 = multipleChoice(question("q1", Difficulty.EASY, answer = "Hedwig", distractors = listOf("Errol", "Pig", "Scabbers")))
    private val q2 = multipleChoice(question("q2", Difficulty.MEDIUM, answer = "Gimli", distractors = listOf("Legolas", "Boromir", "Gloin")))
    private val q3 = typed(question("q3", Difficulty.HARD, answer = "Pikachu", distractors = listOf("Raichu", "Pichu", "Eevee")))
    private val three = listOf(q1, q2, q3)
    private val timed = GameConfig(packIds = listOf("p"), questionCount = 3, secondsPerQuestion = 20)

    /** No lead-in: these tests are about everything else. See [RoundRulesTest] for that. */
    private fun TestScope.room(solo: Boolean = false, code: String = "BCDF") =
        RoomEngine(backgroundScope, code, solo = solo, clock = { testScheduler.currentTime }, leadIn = { 0 })

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun RoomEngine.seat(id: String, name: String = id): Seat =
        Seat().also { assertIs<RoomEngine.JoinResult.Joined>(join(id, name, it)) }

    private fun RoomSnapshot.player(id: String) = players.single { it.id == id }

    @Test
    fun `a full three player game from lobby to final scores`() = runTest {
        val engine = room()
        val host = engine.seat("h", "Hermione")
        val ann = engine.seat("a", "Ann")
        val bob = engine.seat("b", "Bob")

        with(bob.last) {
            assertEquals(RoomPhase.LOBBY, phase)
            assertEquals("BCDF", roomCode)
            assertEquals("h", hostId)
            assertEquals("b", youId)
            assertFalse(isHost)
            assertFalse(solo)
            assertEquals(listOf("Hermione", "Ann", "Bob"), players.map { it.name })
            assertNull(game)
            assertNull(round)
        }
        assertTrue(host.last.isHost)

        engine.startGame("h", timed, three)
        for (seat in listOf(host, ann, bob)) {
            val s = seat.last
            assertEquals(RoomPhase.QUESTION, s.phase)
            assertEquals(3, s.game?.totalQuestions)
            assertEquals(listOf("Pack p"), s.game?.packNames)
            val round = assertNotNull(s.round)
            assertEquals(0, round.index)
            assertEquals(q1.question.prompt, round.prompt)
            assertEquals(QuestionKind.MULTIPLE_CHOICE, round.kind)
            assertEquals(q1.options, round.options)
            assertEquals(Difficulty.EASY, round.difficulty)
            assertEquals(20_000, round.durationMs)
            assertEquals(20_000, round.remainingMs)
            assertNull(round.reveal, "the answer must not be sent while the question is open")
            assertNull(round.yourAnswer)
            assertTrue(s.players.none { it.answered || it.lastRound != null })
        }

        // Q1 (easy, 100): host right after 4 s, Ann wrong after 10 s, Bob right after 15 s.
        pass(4_000)
        engine.submitAnswer("h", "Hedwig")
        assertEquals(RoomPhase.QUESTION, ann.last.phase)
        assertTrue(ann.last.player("h").answered)
        assertFalse(ann.last.player("a").answered)
        assertEquals(16_000, ann.last.round?.remainingMs, "every snapshot carries a fresh remaining time")
        assertEquals("Hedwig", host.last.round?.yourAnswer)
        assertNull(ann.last.round?.yourAnswer, "one player's answer is not shown to another")
        assertNull(ann.last.round?.reveal)

        pass(6_000)
        engine.submitAnswer("a", "Errol")
        pass(5_000)
        engine.submitAnswer("b", "Hedwig")

        for (seat in listOf(host, ann, bob)) {
            val s = seat.last
            assertEquals(RoomPhase.REVEAL, s.phase, "the round ends as soon as everyone has answered")
            assertEquals("Hedwig", s.round?.reveal?.correctAnswer)
            assertEquals("Because q1.", s.round?.reveal?.explanation)
            assertEquals(0, s.round?.reveal?.autoAdvanceMs)
            // 100 base + speed 50 * 16/20 = 40
            with(s.player("h")) {
                assertEquals(140, score)
                assertEquals(1, streak)
                assertEquals(1, correctCount)
                val r = assertNotNull(lastRound)
                assertTrue(r.correct)
                assertEquals(140, r.points)
                assertEquals(40, r.speedBonus)
                assertEquals(0, r.streakBonus)
                assertEquals(4_000, r.answerMs)
                assertEquals("Hedwig", r.answer)
            }
            with(s.player("a")) {
                assertEquals(0, score)
                assertEquals(0, streak)
                assertEquals(false, lastRound?.correct)
                assertEquals("Errol", lastRound?.answer)
                assertEquals(10_000, lastRound?.answerMs)
            }
            // 100 base + speed 50 * 5/20 = 12
            assertEquals(112, s.player("b").score)
        }
        assertEquals("Errol", ann.last.round?.yourAnswer)

        // Nothing moves until the host says so.
        pass(60_000)
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        engine.next("h")

        // Q2 (medium, 150): everyone right at once after 10 s. Host is on a streak of 1.
        assertEquals(1, host.last.round?.index)
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        assertTrue(host.last.players.none { it.answered || it.lastRound != null })
        pass(10_000)
        engine.submitAnswer("a", "Gimli")
        engine.submitAnswer("b", "Gimli")
        engine.submitAnswer("h", "Gimli")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        // 150 + speed 75 * 10/20 = 37 (+ streak 15 for the two who were right last time)
        assertEquals(140 + 150 + 37 + 15, host.last.player("h").score)
        assertEquals(15, host.last.player("h").lastRound?.streakBonus)
        assertEquals(150 + 37, host.last.player("a").score)
        assertEquals(112 + 150 + 37 + 15, host.last.player("b").score)
        engine.next("h")

        // Q3 (hard, 200, typed): host makes a typo that is forgiven, Ann types a wrong option, Bob says nothing.
        assertEquals(QuestionKind.FILL_IN, bob.last.round?.kind)
        assertEquals(emptyList(), bob.last.round?.options)
        engine.submitAnswer("h", "  pikacu ")
        engine.submitAnswer("a", "Raichu")
        assertEquals(RoomPhase.QUESTION, host.last.phase, "Bob is connected and has not answered")
        pass(29_999) // typed questions get half as long again
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        pass(1)
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertEquals("Pikachu", host.last.round?.reveal?.correctAnswer)
        // 200 + speed 100 (instant) + streak 2 * 20
        assertEquals(342 + 340, host.last.player("h").score)
        assertEquals(3, host.last.player("h").streak)
        assertEquals(0, host.last.player("a").streak)
        with(host.last.player("b")) {
            assertEquals(314, score)
            assertEquals(0, streak)
            val r = assertNotNull(lastRound)
            assertFalse(r.correct)
            assertNull(r.answer)
            assertNull(r.answerMs)
            assertFalse(answered)
        }

        engine.next("h")
        val finals = listOf(host, ann, bob).map { it.last }
        for (s in finals) {
            assertEquals(RoomPhase.FINISHED, s.phase)
            assertNull(s.round)
            assertEquals(listOf(682, 187, 314), s.players.map { it.score })
            assertEquals(listOf(3, 1, 2), s.players.map { it.correctCount })
            assertNotNull(s.player("h").lastRound)
        }
        assertEquals(finals[0].players, finals[1].players)
        assertEquals(finals[0].players, finals[2].players)

        engine.next("h")
        assertEquals(RoomPhase.FINISHED, host.last.phase)
    }

    @Test
    fun `the round times out when someone never answers`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.startGame("h", timed, three)
        pass(2_000)
        engine.submitAnswer("a", "Hedwig")
        pass(17_999)
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        pass(1)
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertEquals(0, host.last.round?.remainingMs)
        assertEquals(false, host.last.player("h").lastRound?.correct)
        assertNull(host.last.player("h").lastRound?.answer)
        assertEquals(145, ann.last.player("a").score)

        // A late answer changes nothing.
        engine.submitAnswer("h", "Hedwig")
        assertEquals(0, host.last.player("h").score)
        // The old timer must not fire into the next question.
        engine.next("h")
        pass(19_000)
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        assertEquals(1, host.last.round?.index)
        pass(1_000)
        assertEquals(RoomPhase.REVEAL, host.last.phase)
    }

    @Test
    fun `first answer wins and blanks or stale answers are ignored`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        engine.seat("a")
        engine.startGame("h", timed, three)
        val before = host.snapshots.size
        engine.submitAnswer("h", "   ")
        engine.submitAnswer("h", "Hedwig", questionIndex = 1)
        engine.submitAnswer("nobody", "Hedwig")
        assertEquals(before, host.snapshots.size)
        assertFalse(host.last.player("h").answered)

        engine.submitAnswer("h", "Errol", questionIndex = 0)
        engine.submitAnswer("h", "Hedwig")
        assertEquals("Errol", host.last.round?.yourAnswer)
        engine.submitAnswer("a", "Hedwig")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertEquals(false, host.last.player("h").lastRound?.correct)
        assertEquals("Errol", host.last.player("h").lastRound?.answer)
    }

    @Test
    fun `multiple choice is judged by exact option text and fill-in by the matcher`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.startGame("h", timed, listOf(q1, q3))
        engine.submitAnswer("h", "hedwig") // not the option text
        engine.submitAnswer("a", "Hedwig")
        assertEquals(false, host.last.player("h").lastRound?.correct)
        assertEquals(true, host.last.player("a").lastRound?.correct)
        engine.next("h")
        engine.submitAnswer("h", "the PIKACHU!")
        engine.submitAnswer("a", "Pikchu") // one typo from the answer, but just as close to the wrong option "Pichu"
        assertEquals(true, ann.last.player("h").lastRound?.correct)
        assertEquals(false, ann.last.player("a").lastRound?.correct)
    }

    @Test
    fun `a disconnected player is not waited for and can come back to their score`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        val bob = engine.seat("b")
        engine.startGame("h", timed, three)
        engine.submitAnswer("a", "Hedwig")
        engine.submitAnswer("h", "Hedwig")
        engine.submitAnswer("b", "Hedwig")
        engine.next("h")

        // Q2: Ann answers, Bob drops, then the host's answer completes the round without Bob.
        engine.submitAnswer("a", "Gimli")
        engine.disconnect("b", bob)
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        assertFalse(host.last.player("b").connected)
        assertEquals(150, host.last.player("b").score)
        val bobSnapshots = bob.snapshots.size
        engine.submitAnswer("h", "Gimli")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertEquals(bobSnapshots, bob.snapshots.size, "nothing is sent to a dead connection")
        assertEquals(0, host.last.player("b").streak)

        // Bob returns on a new connection with the same id.
        val bobAgain = Seat()
        assertEquals(RoomEngine.JoinResult.Joined("b", "b"), engine.join("b", "Bobby", bobAgain))
        assertEquals(3, host.last.players.size)
        assertTrue(host.last.player("b").connected)
        assertEquals(150, bobAgain.last.player("b").score)
        assertEquals(RoomPhase.REVEAL, bobAgain.last.phase)
        assertEquals("b", bobAgain.last.youId)
        assertFalse(bob.closed, "the old connection was already gone")

        // A stale disconnect for the old connection must not knock out the new one.
        engine.disconnect("b", bob)
        assertTrue(host.last.player("b").connected)

        engine.next("h")
        engine.submitAnswer("h", "Pikachu")
        engine.submitAnswer("a", "Pikachu")
        assertEquals(RoomPhase.QUESTION, host.last.phase, "Bob is back, so the round waits for him again")
        engine.submitAnswer("b", "Pikachu")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertEquals(150 + 300, host.last.player("b").score)
    }

    @Test
    fun `the last connected player dropping ends the wait for everyone else`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.startGame("h", timed, three)
        engine.submitAnswer("h", "Hedwig")
        engine.disconnect("a", ann)
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertNull(host.last.player("a").lastRound?.answer)
    }

    @Test
    fun `joining twice with one id replaces the older connection`() = runTest {
        val engine = room()
        engine.seat("h")
        val first = engine.seat("a", "Ann")
        val second = Seat()
        engine.join("a", "Ann", second)
        assertTrue(first.closed)
        assertNotNull(first.closedMessage)
        assertFalse(second.closed)
        assertEquals(2, second.last.players.size)
    }

    @Test
    fun `the ninth player is turned away`() = runTest {
        val engine = room()
        val seats = (1..8).map { engine.seat("p$it", "Player $it") }
        assertEquals(8, seats.last().last.players.size)
        val ninth = Seat()
        val result = engine.join("p9", "Nine", ninth)
        assertIs<RoomEngine.JoinResult.Rejected>(result)
        assertTrue("full" in result.message)
        assertTrue(ninth.snapshots.isEmpty())
        assertEquals(8, seats.first().last.players.size)

        // Someone already in the room can still reconnect while it is full.
        engine.startGame("p1", timed, three)
        engine.disconnect("p8", seats[7])
        assertIs<RoomEngine.JoinResult.Joined>(engine.join("p8", "Player 8", Seat()))
        assertIs<RoomEngine.JoinResult.Rejected>(engine.join("p9", "Nine", Seat()))
    }

    @Test
    fun `names are trimmed, limited and made unique`() = runTest {
        val engine = room()
        val names = listOf(
            "  Sam  " to "Sam",
            "sam" to "sam 2",
            "SAM" to "SAM 3",
            "" to "Player",
            "   " to "Player 2",
            "Gandalf the Grey Wizard" to "Gandalf the Grey",
            "Gandalf the Grey" to "Gandalf the Gr 2",
            "Tab\tand\nnewline" to "Tabandnewline",
        )
        names.forEachIndexed { i, (requested, expected) ->
            assertEquals(RoomEngine.JoinResult.Joined("id$i", expected), engine.join("id$i", requested, Seat()), "name '$requested'")
        }
        assertIs<RoomEngine.JoinResult.Rejected>(RoomEngine(backgroundScope, "XXXX").join("", "No id", Seat()))
    }

    @Test
    fun `names survive emoji and invisible characters`() = runTest {
        val engine = room()
        val host = engine.seat("h", "abcdefghijklmno\uD83D\uDE00") // the 16th char is half an emoji
        assertEquals("abcdefghijklmno", host.last.player("h").name)
        engine.seat("b", "\u200B\u202E\u2066")
        assertEquals("Player", host.last.player("b").name)
        engine.seat("c", "Bob\uD83D\uDE00")
        assertEquals("Bob\uD83D\uDE00", host.last.player("c").name)
    }

    @Test
    fun `a name that looks blank or breaks the layout is put right`() = runTest {
        val engine = room()
        val host = engine.seat("h", "a\u2028b\u2029c")
        assertEquals("a b c", host.last.player("h").name)
        // Combining marks, Hangul filler and tag characters, from the security test.
        val cases = listOf(
            "Z\u0300\u0301\u0302\u0303\u0304\u0305\u0306\u0307\u0308\u0309" to "Z\u0300\u0301\u0302", "\u3164" to "Player",
            "\uDB40\uDC41\uDB40\uDC42" to "Player 2", "\u061C\u061C" to "Player 3",
        )
        cases.forEachIndexed { i, (typed, shown) ->
            engine.seat("p$i", typed)
            assertEquals(shown, host.last.player("p$i").name)
        }
    }

    @Test
    fun `auto advance is a multiplayer setting and never moves a solo player on`() = runTest {
        val engine = room(solo = true, code = "")
        val me = engine.seat("me")
        engine.startGame("me", timed.copy(autoAdvanceSeconds = 5), three)
        engine.submitAnswer("me", "Hedwig")
        assertEquals(0, me.last.round?.reveal?.autoAdvanceMs)
        pass(60_000)
        assertEquals(RoomPhase.REVEAL, me.last.phase)
        assertEquals(0, me.last.round?.index)
    }

    @Test
    fun `an answer that beats the deadline by a millisecond counts and one after it does not`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.startGame("h", timed, three)
        pass(19_999)
        engine.submitAnswer("h", "Hedwig")
        pass(1)
        engine.submitAnswer("a", "Hedwig")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertEquals(100, host.last.player("h").score)
        assertEquals(0, host.last.player("a").score)
        assertNull(ann.last.round?.yourAnswer)
        // Two taps on Next (or a tap just as the timer fires) advance only once.
        engine.next("h")
        engine.next("h")
        assertEquals(1, host.last.round?.index)
    }

    @Test
    fun `rejoining restores the right view in every phase`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        fun rejoin(old: Seat): Seat {
            engine.disconnect("a", old)
            return engine.seat("a")
        }
        engine.startGame("h", timed, listOf(q1))
        engine.submitAnswer("a", "Hedwig")
        pass(4_000)
        var back = rejoin(ann)
        assertEquals("Hedwig", back.last.round?.yourAnswer)
        assertEquals(16_000, back.last.round?.remainingMs)
        assertNull(back.last.round?.reveal)
        engine.submitAnswer("a", "Errol")
        engine.submitAnswer("h", "Errol")
        val score = host.last.player("a").score
        assertTrue(score > 100)
        back = rejoin(back)
        assertEquals("Hedwig", back.last.round?.reveal?.correctAnswer)
        assertEquals(1, back.last.player("a").streak)
        engine.next("h")
        back = rejoin(back)
        assertEquals(RoomPhase.FINISHED, back.last.phase)
        assertEquals(score, back.last.player("a").score)
        assertTrue(back.last.player("a").lastRound!!.correct)
        engine.submitAnswer("a", "Hedwig")
        engine.next("h")
        assertEquals(RoomPhase.FINISHED, back.last.phase)
        assertEquals(score, back.last.player("a").score)
    }

    @Test
    fun `only the host can start, advance or return to the lobby`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.startGame("a", timed, three)
        assertEquals(RoomPhase.LOBBY, ann.last.phase)
        engine.startGame("h", timed, emptyList())
        assertEquals(RoomPhase.LOBBY, ann.last.phase)
        engine.next("h")
        engine.backToLobby("h")
        assertEquals(RoomPhase.LOBBY, ann.last.phase)

        engine.startGame("h", timed, three)
        engine.startGame("h", timed, listOf(q3)) // already running
        assertEquals(3, host.last.game?.totalQuestions)
        engine.next("h") // not in REVEAL yet
        assertEquals(0, host.last.round?.index)
        engine.submitAnswer("h", "Hedwig")
        engine.submitAnswer("a", "Hedwig")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        engine.next("a")
        engine.backToLobby("a")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertEquals(0, host.last.round?.index)
        engine.next("h")
        assertEquals(1, host.last.round?.index)
    }

    @Test
    fun `a late joiner starts at zero and plays the current question`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        engine.seat("a")
        engine.startGame("h", timed, three)
        engine.submitAnswer("h", "Hedwig")
        engine.submitAnswer("a", "Hedwig")
        engine.next("h")
        pass(5_000)
        engine.submitAnswer("h", "Gimli")

        val late = engine.seat("z", "Zed")
        with(late.last) {
            assertEquals(RoomPhase.QUESTION, phase)
            assertEquals(1, round?.index)
            assertEquals(15_000, round?.remainingMs)
            assertEquals(0, player("z").score)
            assertNull(round?.reveal)
            assertNull(round?.yourAnswer)
        }
        engine.submitAnswer("a", "Gimli")
        assertEquals(RoomPhase.QUESTION, host.last.phase, "the newcomer has not answered yet")
        pass(5_000)
        engine.submitAnswer("z", "Gimli")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        // 150 + speed 75 * 10/20 = 37, no streak
        assertEquals(187, host.last.player("z").score)

        // Joining during a reveal or after the end is fine too.
        val later = engine.seat("y", "Why")
        assertEquals(RoomPhase.REVEAL, later.last.phase)
        assertNull(later.last.player("y").lastRound)
        assertEquals("Gimli", later.last.round?.reveal?.correctAnswer)
    }

    @Test
    fun `auto advance moves on by itself and counts down in snapshots`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.startGame("h", timed.copy(autoAdvanceSeconds = 5), listOf(q1, q2))
        engine.submitAnswer("h", "Hedwig")
        engine.submitAnswer("a", "Hedwig")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertEquals(5_000, host.last.round?.reveal?.autoAdvanceMs)
        pass(2_000)
        engine.disconnect("a", ann) // any change re-sends with the time left
        assertEquals(3_000, host.last.round?.reveal?.autoAdvanceMs)
        pass(2_999)
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        pass(1)
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        assertEquals(1, host.last.round?.index)

        // The host can still skip ahead; the pending timer then does nothing.
        engine.submitAnswer("h", "Gimli")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        engine.next("h")
        assertEquals(RoomPhase.FINISHED, host.last.phase)
        pass(30_000)
        assertEquals(RoomPhase.FINISHED, host.last.phase)
    }

    @Test
    fun `back to lobby keeps the room and a new game starts from zero`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        val bob = engine.seat("b")
        engine.startGame("h", timed, listOf(q1))
        engine.submitAnswer("h", "Hedwig")
        engine.submitAnswer("a", "Hedwig")
        engine.disconnect("b", bob)
        engine.next("h")
        assertEquals(RoomPhase.FINISHED, host.last.phase)

        engine.backToLobby("h")
        with(ann.last) {
            assertEquals(RoomPhase.LOBBY, phase)
            assertEquals("BCDF", roomCode)
            assertNull(round)
            assertEquals(listOf("h", "a"), players.map { it.id }, "players who dropped out are cleared from the lobby")
            assertTrue(players.none { it.answered || it.lastRound != null })
        }

        engine.startGame("h", timed, listOf(q2, q3))
        with(ann.last) {
            assertEquals(RoomPhase.QUESTION, phase)
            assertEquals(0, round?.index)
            assertEquals(2, game?.totalQuestions)
            assertTrue(players.all { it.score == 0 && it.streak == 0 && it.correctCount == 0 })
        }

        // Abandoning mid-question works and cancels the clock.
        engine.backToLobby("h")
        assertEquals(RoomPhase.LOBBY, host.last.phase)
        val count = host.snapshots.size
        pass(60_000)
        assertEquals(count, host.snapshots.size)
    }

    @Test
    fun `a player who leaves the lobby is removed and one who leaves mid-game keeps their place`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        val bob = engine.seat("b")
        engine.leave("a")
        assertTrue(ann.closed)
        assertNull(ann.closedMessage)
        assertEquals(listOf("h", "b"), host.last.players.map { it.id })

        engine.startGame("h", timed, three)
        engine.leave("b")
        assertTrue(bob.closed)
        assertEquals(listOf(true, false), host.last.players.map { it.connected })
        assertFalse(host.closed)
    }

    @Test
    fun `the room closes for everyone when the host leaves`() = runTest {
        var closedRooms = 0
        val engine = RoomEngine(backgroundScope, "BCDF", clock = { testScheduler.currentTime }, onClosed = { closedRooms++ })
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.startGame("h", timed, three)
        engine.leave("h")
        assertTrue(host.closed)
        assertNull(host.closedMessage)
        assertTrue(ann.closed)
        assertEquals(RoomEngine.HOST_LEFT, ann.closedMessage)
        assertTrue(engine.isClosed)
        assertEquals(1, closedRooms)
        assertIs<RoomEngine.JoinResult.Rejected>(engine.join("z", "Zed", Seat()))
        pass(60_000) // no timers left to misfire
        engine.close("again")
        assertEquals(1, closedRooms)
    }

    @Test
    fun `a host who drops has a grace period to return`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.startGame("h", timed.copy(autoAdvanceSeconds = 3), three)

        engine.disconnect("h", host)
        assertFalse(ann.last.player("h").connected)
        engine.submitAnswer("a", "Hedwig")
        assertEquals(RoomPhase.REVEAL, ann.last.phase, "the game carries on without the host")
        pass(RoomEngine.HOST_GRACE_MS - 1)
        assertFalse(ann.closed)

        val hostAgain = Seat()
        assertIs<RoomEngine.JoinResult.Joined>(engine.join("h", "h", hostAgain))
        assertTrue(hostAgain.last.isHost)
        assertEquals("h", ann.last.hostId)
        pass(RoomEngine.HOST_GRACE_MS * 2)
        assertFalse(ann.closed, "returning cancels the countdown")

        engine.disconnect("h", hostAgain)
        pass(RoomEngine.HOST_GRACE_MS - 1)
        assertFalse(ann.closed)
        pass(1)
        assertTrue(ann.closed)
        assertEquals(RoomEngine.HOST_GONE, ann.closedMessage)
        assertTrue(engine.isClosed)
    }

    @Test
    fun `a host who drops in the lobby keeps the room during the grace period`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.disconnect("h", host)
        assertEquals(listOf("h", "a"), ann.last.players.map { it.id })
        engine.disconnect("a", ann)
        assertEquals(1, engine.playerCount, "a guest who drops in the lobby is simply removed")
        pass(RoomEngine.HOST_GRACE_MS)
        assertTrue(engine.isClosed)
    }

    @Test
    fun `multiplayer is always timed and limits are enforced on what the host sends`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val many = (1..40).map { multipleChoice(question("m$it")) }
        engine.startGame("h", timed.copy(questionCount = 40, secondsPerQuestion = 0, autoAdvanceSeconds = -4), many)
        assertEquals(GameConfig.DEFAULT_SECONDS * 1000L, host.last.round?.durationMs)
        assertEquals(GameConfig.DEFAULT_SECONDS, host.last.game?.config?.secondsPerQuestion)
        assertEquals(0, host.last.game?.config?.autoAdvanceSeconds)
        assertEquals(GameConfig.MAX_QUESTIONS, host.last.game?.totalQuestions)
    }

    @Test
    fun `a multiple choice question that arrives without options is repaired`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val broken = GameQuestion(q1.question, "p", "Pack p", QuestionKind.MULTIPLE_CHOICE, emptyList())
        engine.startGame("h", timed, listOf(broken))
        assertEquals((q1.question.distractors + q1.question.answer).toSet(), host.last.round?.options?.toSet())
    }

    @Test
    fun `solo untimed waits forever and reveals on the answer`() = runTest {
        val engine = room(solo = true, code = "")
        val me = engine.seat("me", "Solo")
        assertTrue(me.last.solo)
        assertEquals("", me.last.roomCode)
        assertIs<RoomEngine.JoinResult.Rejected>(engine.join("other", "Other", Seat()))

        engine.startGame("me", timed.copy(secondsPerQuestion = 0), listOf(q1, q2))
        assertEquals(0, me.last.round?.durationMs)
        assertEquals(0, me.last.round?.remainingMs)
        pass(3_600_000)
        assertEquals(RoomPhase.QUESTION, me.last.phase)
        engine.submitAnswer("me", "Hedwig")
        assertEquals(RoomPhase.REVEAL, me.last.phase)
        with(me.last.player("me")) {
            assertEquals(100, score)
            assertEquals(0, lastRound?.speedBonus)
            assertEquals(3_600_000, lastRound?.answerMs)
        }
        engine.next("me")
        engine.submitAnswer("me", "Gimli")
        assertEquals(150 + 15, me.last.player("me").lastRound?.points)
        engine.next("me")
        assertEquals(RoomPhase.FINISHED, me.last.phase)
        assertEquals(265, me.last.player("me").score)

        engine.disconnect("me", me)
        assertTrue(engine.isClosed, "a solo room has no one to wait for")
    }

    @Test
    fun `idle time is measured from the last thing a player did`() = runTest {
        val engine = room()
        engine.seat("h")
        pass(5_000)
        assertEquals(5_000, engine.idleMs())
        engine.startGame("h", timed, three)
        assertEquals(0, engine.idleMs())
    }

    // ---- the host removes a player ----

    private fun assertRemoved(engine: RoomEngine, id: String, seat: Seat, host: Seat) {
        assertEquals(RoomEngine.REMOVED, seat.closedMessage)
        assertTrue(host.last.players.none { it.id == id })
        assertEquals(RoomEngine.JoinResult.Rejected(RoomEngine.REMOVED), engine.join(id, "Back", Seat()))
    }

    @Test
    fun `the host can remove a player in every phase`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ids = listOf("lobby", "question", "reveal", "finished")
        val seats = ids.associateWith { engine.seat(it) }
        val stays = engine.seat("stays")
        fun remove(id: String, phase: RoomPhase) {
            assertEquals(phase, host.last.phase)
            engine.removePlayer("h", id)
            assertEquals(phase, host.last.phase)
            assertRemoved(engine, id, seats.getValue(id), host)
            assertEquals(host.last.players, stays.last.players)
        }

        remove("lobby", RoomPhase.LOBBY)
        engine.startGame("h", timed.copy(questionCount = 1), listOf(q1))
        remove("question", RoomPhase.QUESTION)
        for (id in listOf("h", "stays", "reveal", "finished")) engine.submitAnswer(id, "Hedwig")
        remove("reveal", RoomPhase.REVEAL)
        engine.next("h")
        remove("finished", RoomPhase.FINISHED)
        assertEquals(listOf("h", "stays"), host.last.players.map { it.id })

        engine.backToLobby("h")
        engine.seat("new")
        assertEquals(RoomEngine.JoinResult.Rejected(RoomEngine.REMOVED), engine.join("lobby", "Back", Seat()), "still refused in the next game")
        assertEquals(3, host.last.players.size)
    }

    @Test
    fun `only the host can remove and never themselves or a stranger`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        val bob = engine.seat("b")
        val before = host.snapshots.size
        engine.removePlayer("a", "b")
        engine.removePlayer("a", "a")
        engine.removePlayer("a", "h")
        engine.removePlayer("nobody", "a")
        engine.removePlayer("h", "h")
        engine.removePlayer("h", "nobody")
        assertEquals(before, host.snapshots.size)
        assertFalse(host.closed || ann.closed || bob.closed || engine.isClosed)
        engine.seat("nobody") // a failed removal bars no one
    }

    @Test
    fun `removing the last player still thinking ends the round`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        engine.seat("a")
        val slow = engine.seat("b")
        engine.startGame("h", timed, three)
        engine.submitAnswer("h", "Hedwig")
        engine.submitAnswer("a", "Errol")
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        engine.removePlayer("h", "b")
        assertEquals(RoomPhase.REVEAL, host.last.phase)
        assertEquals(listOf("h" to true, "a" to false), host.last.players.map { it.id to it.lastRound?.correct })
        assertRemoved(engine, "b", slow, host)
    }

    @Test
    fun `a disconnected player can be removed and is not waited for when the room closes`() = runTest {
        val engine = room()
        val host = engine.seat("h")
        val ann = engine.seat("a")
        engine.startGame("h", timed, three)
        engine.disconnect("a", ann)
        assertFalse(host.last.player("a").connected)
        engine.removePlayer("h", "a")
        assertEquals(RoomPhase.QUESTION, host.last.phase)
        assertFalse(ann.closed)
        assertTrue(host.last.players.none { it.id == "a" })
        assertEquals(RoomEngine.JoinResult.Rejected(RoomEngine.REMOVED), engine.join("a", "a", Seat()))
        engine.leave("h")
        assertEquals(emptySet(), engine.unaware)
    }

    @Test
    fun `only the latest removals are remembered`() = runTest {
        val engine = room()
        engine.seat("h")
        for (n in 0..RoomEngine.MAX_REMOVED) {
            engine.seat("p$n")
            engine.removePlayer("h", "p$n")
        }
        engine.seat("p0")
        for (n in 1..RoomEngine.MAX_REMOVED) assertIs<RoomEngine.JoinResult.Rejected>(engine.join("p$n", "x", Seat()))
    }
}
