package io.github.huh12312.travelingtrivia.ui.game

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.RevealState
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import io.github.huh12312.travelingtrivia.core.session.RoundState
import io.github.huh12312.travelingtrivia.data.Hint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoundLogicTest {
    private fun round(index: Int = 0, tieBreakNumber: Int = 0, leadInMs: Long = 0, eligible: List<String> = emptyList(), reveal: RevealState? = null) = RoundState(
        index = index, prompt = "p", kind = QuestionKind.FILL_IN, options = emptyList(), packId = "a", packName = "A",
        difficulty = Difficulty.EASY, durationMs = 20_000, remainingMs = 20_000, leadInMs = leadInMs, reveal = reveal,
        tieBreak = tieBreakNumber > 0, tieBreakNumber = tieBreakNumber, eligiblePlayerIds = eligible,
    )

    private fun game(total: Int) = GameSummary(GameConfig(packIds = listOf("a")), listOf("A"), total)
    private val right = RoundResult(correct = true, answer = "x", points = 100)
    private val wrong = RoundResult(correct = false, answer = "x")
    private val timedOut = RoundResult(correct = false)

    @Test
    fun `the counter never runs past the total`() {
        assertEquals(RoundCounter.Question(4, 10), RoundCounter.of(round(index = 3), game(10)))
        // During a tie-break the engine reports a total of index + 1.
        assertEquals(RoundCounter.TieBreak(1), RoundCounter.of(round(index = 10, tieBreakNumber = 1), game(11)))
        assertEquals(RoundCounter.TieBreak(3), RoundCounter.of(round(index = 12, tieBreakNumber = 3), game(13)))
        assertEquals(10, RoundCounter.regularTotal(round(index = 10, tieBreakNumber = 1), game(11)))
        assertEquals(10, RoundCounter.regularTotal(round(index = 12, tieBreakNumber = 3), game(13)))
        assertEquals(10, RoundCounter.regularTotal(round(index = 3), game(10)))
        assertEquals(RoundCounter.Question(1, 1), RoundCounter.of(round(), null))
    }

    @Test
    fun `what comes after a reveal`() {
        fun reveal(tie: Boolean = false) = RevealState("x", "", tieBreakNext = tie)
        assertEquals(Upcoming.QUESTION, upcomingAfter(round(index = 3, reveal = reveal()), game(10)))
        assertEquals(Upcoming.RESULTS, upcomingAfter(round(index = 9, reveal = reveal()), game(10)))
        assertEquals(Upcoming.TIE_BREAK, upcomingAfter(round(index = 9, reveal = reveal(tie = true)), game(10)))
        assertEquals(Upcoming.TIE_BREAK, upcomingAfter(round(index = 10, tieBreakNumber = 1, reveal = reveal(tie = true)), game(11)))
        assertEquals(Upcoming.RESULTS, upcomingAfter(round(index = 10, tieBreakNumber = 1, reveal = reveal()), game(11)))
    }

    @Test
    fun `answers are only taken once the clock has started, from players in the round`() {
        assertTrue(acceptsAnswer(round(), "me"))
        assertFalse(acceptsAnswer(round(leadInMs = 1), "me"))
        assertFalse(acceptsAnswer(round(reveal = RevealState("x", "")), "me"))
        assertFalse(acceptsAnswer(round().copy(yourAnswer = "done"), "me"))
        assertFalse(acceptsAnswer(round(tieBreakNumber = 1, eligible = listOf("a", "b")), "me"))
        assertTrue(acceptsAnswer(round(tieBreakNumber = 1, eligible = listOf("a", "me")), "me"))
    }

    @Test
    fun `running out of time, getting it wrong and sitting out are three different things`() {
        assertEquals(listOf(Verdict.CORRECT, Verdict.WRONG, Verdict.NO_ANSWER, Verdict.WATCHED), listOf(right, wrong, timedOut, null).map(::verdictOf))
        assertEquals(listOf(RevealCue.CORRECT, RevealCue.WRONG, RevealCue.TIME_UP, RevealCue.NONE), listOf(right, wrong, timedOut, null).map { revealCue(it, 1) })
    }

    @Test
    fun `a streak replaces the correct cue from three in a row`() {
        assertEquals(RevealCue.CORRECT, revealCue(right, 2))
        assertEquals(RevealCue.STREAK, revealCue(right, 3))
        assertEquals(RevealCue.WRONG, revealCue(wrong, 3))
        // A tie-break leaves the streak count alone, so a watcher may still carry one.
        assertEquals(RevealCue.NONE, revealCue(null, 5))
    }

    @Test
    fun `solo progress shows how each finished question went`() {
        val outcomes = mapOf(0 to Verdict.CORRECT, 1 to Verdict.WRONG, 2 to Verdict.NO_ANSWER)
        assertEquals(
            listOf(ProgressSegment.RIGHT, ProgressSegment.WRONG, ProgressSegment.MISSED, ProgressSegment.CURRENT, ProgressSegment.UPCOMING),
            progressSegments(5, 3, outcomes),
        )
        // The current question takes its colour once its answer is out.
        assertEquals(ProgressSegment.RIGHT, progressSegments(5, 3, outcomes + (3 to Verdict.CORRECT))[3])
    }

    @Test
    fun `multiplayer progress is plain and stays full in a tie-break`() {
        assertEquals(listOf(ProgressSegment.DONE, ProgressSegment.CURRENT, ProgressSegment.UPCOMING), progressSegments(3, 1, null))
        assertEquals(List(3) { ProgressSegment.DONE }, progressSegments(3, 3, null))
        assertEquals(30, progressSegments(30, 0, null).size)
        assertEquals(emptyList(), progressSegments(0, 0, null))
    }

    @Test
    fun `the reveal hold grows with the text and stays within bounds`() {
        assertEquals(RevealPacing.MIN_MS, RevealPacing.holdMs(0))
        assertEquals(RevealPacing.MIN_MS, RevealPacing.holdMs(RevealPacing.SHORT_TEXT))
        assertEquals(RevealPacing.MAX_MS, RevealPacing.holdMs(RevealPacing.LONG_TEXT))
        assertEquals(RevealPacing.MAX_MS, RevealPacing.holdMs(5_000))
        val holds = (0..300 step 10).map { RevealPacing.holdMs(it) }
        assertEquals(holds.sorted(), holds)
        assertEquals(5_250L, RevealPacing.holdMs((RevealPacing.SHORT_TEXT + RevealPacing.LONG_TEXT) / 2))
    }

    @Test
    fun `a game that moves on by itself still leaves time for the scores`() {
        assertEquals(3_000L, RevealPacing.holdMs(300, autoAdvanceMs = 5_000))
        assertEquals(6_000L, RevealPacing.holdMs(300, autoAdvanceMs = 8_000))
        assertEquals(RevealPacing.MIN_MS, RevealPacing.holdMs(0, autoAdvanceMs = 12_000))
        assertEquals(RevealPacing.SCORES_MS, RevealPacing.holdMs(300, autoAdvanceMs = 1_000))
    }

    @Test
    fun `the last five seconds tick once each`() {
        assertEquals(5 to 15_000L, Urgency.nextTick(20_000, null))
        assertEquals(5 to 0L, Urgency.nextTick(5_000, null))
        assertEquals(4 to 990L, Urgency.nextTick(4_990, 5))
        // Re-anchoring the clock after a tick must not repeat it.
        assertEquals(4 to 1_020L, Urgency.nextTick(5_020, 5))
        // Coming in late skips the seconds that have gone.
        assertEquals(2 to 0L, Urgency.nextTick(1_500, null))
        assertNull(Urgency.nextTick(500, 1))
        assertNull(Urgency.nextTick(0, null))
    }

    @Test
    fun `picking up after a rotation never repeats a tick`() {
        val ticked = mutableListOf<Int>()
        var last: Int? = null
        var remaining = 6_000L
        while (true) {
            val (second, wait) = Urgency.nextTick(remaining, last) ?: break
            // The screen is rebuilt halfway through each wait and 100 ms after each tick; only the last tick survives.
            assertEquals(second, Urgency.nextTick(remaining - wait / 2, last)?.first)
            remaining -= wait + 100
            last = second
            ticked += second
        }
        assertEquals(listOf(5, 4, 3, 2, 1), ticked)
    }

    @Test
    fun `an answer is being sent until the game confirms it or the reveal comes without it`() {
        assertFalse(isSending(round(), null))
        assertTrue(isSending(round(), "x"))
        assertFalse(isSending(round().copy(yourAnswer = "x"), "x"))
        assertFalse(isSending(round(reveal = RevealState("y", "")), "x"))
    }

    @Test
    fun `more pickers than fit become a count`() {
        assertEquals(Overflow(listOf(1, 2, 3), 0), Overflow.of(listOf(1, 2, 3), 5))
        assertEquals(Overflow(listOf(1, 2, 3, 4, 5), 3), Overflow.of((1..8).toList(), 5))
    }

    @Test
    fun `accepted under another spelling`() {
        val typed = right.copy(answer = "hermione granjer")
        assertTrue(acceptedAsOther(QuestionKind.FILL_IN, typed, "Hermione Granger"))
        assertFalse(acceptedAsOther(QuestionKind.FILL_IN, right.copy(answer = " hermione granger "), "Hermione Granger"))
        assertFalse(acceptedAsOther(QuestionKind.FILL_IN, typed.copy(correct = false), "Hermione Granger"))
        assertFalse(acceptedAsOther(QuestionKind.MULTIPLE_CHOICE, typed, "Hermione Granger"))
        assertFalse(acceptedAsOther(QuestionKind.FILL_IN, null, "Hermione Granger"))
    }

    @Test
    fun `each reveal hint comes up once, one at a time, when its bonus was earned`() {
        val both = right.copy(speedBonus = 5, streakBonus = 10)
        assertEquals(Hint.SPEED_BONUS, revealHint(both, emptySet()))
        assertEquals(Hint.STREAK_BONUS, revealHint(both, setOf(Hint.SPEED_BONUS.name)))
        assertNull(revealHint(both, setOf(Hint.SPEED_BONUS.name, Hint.STREAK_BONUS.name)))
        assertNull(revealHint(right, emptySet()))
        assertNull(revealHint(null, emptySet()))
    }
}
