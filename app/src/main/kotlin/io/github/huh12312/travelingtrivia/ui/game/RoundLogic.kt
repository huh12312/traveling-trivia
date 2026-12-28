package io.github.huh12312.travelingtrivia.ui.game

import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import io.github.huh12312.travelingtrivia.core.session.RoundState

// The decisions behind the play screen, kept free of Compose and Android so they can be unit-tested.

/** How one player came out of a round. */
enum class Verdict {
    CORRECT,
    WRONG,

    /** Took part, but the clock ran out. */
    NO_ANSWER,

    /** Took no part: sitting out a tie-break, or joined while the answer was already showing. */
    WATCHED,
}

fun verdictOf(result: RoundResult?): Verdict = when {
    result == null -> Verdict.WATCHED
    result.answer == null -> Verdict.NO_ANSWER
    result.correct -> Verdict.CORRECT
    else -> Verdict.WRONG
}

/** What the player sees as "where are we": a question number, or which tie-break this is. Never "11 of 10". */
sealed interface RoundCounter {
    data class Question(val number: Int, val total: Int) : RoundCounter
    data class TieBreak(val number: Int) : RoundCounter

    companion object {
        fun of(round: RoundState, game: GameSummary?): RoundCounter =
            if (round.tieBreak) {
                TieBreak(round.tieBreakNumber.coerceAtLeast(1))
            } else {
                Question(round.index + 1, maxOf(game?.totalQuestions ?: 0, round.index + 1))
            }

        /** How many regular questions the game has. While a tie-break is on, the summary's total counts it too. */
        fun regularTotal(round: RoundState, game: GameSummary?): Int =
            if (round.tieBreak) {
                (round.index + 1 - round.tieBreakNumber.coerceAtLeast(1)).coerceAtLeast(1)
            } else {
                maxOf(game?.totalQuestions ?: 0, round.index + 1)
            }
    }
}

/** What follows the reveal that is showing. */
enum class Upcoming { QUESTION, TIE_BREAK, RESULTS }

fun upcomingAfter(round: RoundState, game: GameSummary?): Upcoming = when {
    round.reveal?.tieBreakNext == true -> Upcoming.TIE_BREAK
    round.tieBreak || round.index + 1 >= (game?.totalQuestions ?: Int.MAX_VALUE) -> Upcoming.RESULTS
    else -> Upcoming.QUESTION
}

/**
 * Whether an answer sent now would count. False during the lead-in: the engine drops anything that arrives
 * before the snapshot with `leadInMs == 0`, so the UI must not let an answer be given until that one is here.
 */
fun acceptsAnswer(round: RoundState, youId: String): Boolean =
    round.leadInMs <= 0 && round.reveal == null && round.yourAnswer == null && round.canAnswer(youId)

/**
 * Whether [pending], the answer given on this device, is still waiting for the game to confirm it. Once the answer
 * is showing it never is: what did not arrive in time did not count, and must not be shown as if it had.
 */
fun isSending(round: RoundState, pending: String?): Boolean =
    pending != null && round.yourAnswer == null && round.reveal == null

/** One segment of the progress bar. Solo games colour (and shape) past questions by how they went. */
enum class ProgressSegment { RIGHT, WRONG, MISSED, DONE, CURRENT, UPCOMING }

/**
 * The segmented progress bar, one entry per regular question.
 *
 * @param current zero-based index of the question on screen; at or past [total] during a tie-break
 * @param outcomes how each finished question went (solo); null shows finished questions as plain [ProgressSegment.DONE]
 */
fun progressSegments(total: Int, current: Int, outcomes: Map<Int, Verdict>?): List<ProgressSegment> = List(total.coerceAtLeast(0)) { i ->
    val outcome = outcomes?.get(i)
    when {
        i > current -> ProgressSegment.UPCOMING
        outcome == Verdict.CORRECT -> ProgressSegment.RIGHT
        outcome == Verdict.WRONG -> ProgressSegment.WRONG
        outcome == Verdict.NO_ANSWER -> ProgressSegment.MISSED
        i == current -> ProgressSegment.CURRENT
        else -> ProgressSegment.DONE
    }
}

/** The one sound-and-vibration cue for a reveal. A streak replaces "correct" rather than playing on top of it. */
enum class RevealCue { CORRECT, STREAK, WRONG, TIME_UP, NONE }

const val STREAK_FROM = 3

/** @param streak correct answers in a row including this one */
fun revealCue(result: RoundResult?, streak: Int): RevealCue = when (verdictOf(result)) {
    Verdict.CORRECT -> if (streak >= STREAK_FROM) RevealCue.STREAK else RevealCue.CORRECT
    Verdict.WRONG -> RevealCue.WRONG
    Verdict.NO_ANSWER -> RevealCue.TIME_UP
    Verdict.WATCHED -> RevealCue.NONE
}

/** The last-seconds countdown: one tick per whole second, only ever counting down. */
object Urgency {
    const val SECONDS = 5

    /**
     * The next tick due.
     * @param remainingMs time left now
     * @param lastTicked the second last ticked for this question, or null
     * @return the second to tick and how long to wait for it, or null when there are none left
     */
    fun nextTick(remainingMs: Long, lastTicked: Int?): Pair<Int, Long>? {
        val top = (lastTicked?.minus(1) ?: SECONDS).coerceAtMost(SECONDS)
        // A second that has already gone by (a late joiner, a slow frame) is skipped rather than caught up on.
        val second = (top downTo 1).firstOrNull { remainingMs > (it - 1) * 1000L } ?: return null
        return second to (remainingMs - second * 1000L).coerceAtLeast(0)
    }
}

/** How long a phone shows the answer before turning to the scores by itself. */
object RevealPacing {
    const val MIN_MS = 3_500L
    const val MAX_MS = 7_000L

    /** Text up to this long gets the minimum... */
    const val SHORT_TEXT = 40

    /** ...and text this long or longer the maximum. */
    const val LONG_TEXT = 240

    /** After the player lets go of the screen they get at least this much longer. */
    const val AFTER_TOUCH_MS = 2_000L

    /** What the scores should get at the end when the game moves on by itself. */
    const val SCORES_MS = 2_000L

    /**
     * @param textLength characters there are to read: the explanation plus anything else shown with it
     * @param autoAdvanceMs when the round moves on by itself, or 0 when it waits for the host
     */
    fun holdMs(textLength: Int, autoAdvanceMs: Long = 0): Long {
        val extra = (textLength.coerceIn(SHORT_TEXT, LONG_TEXT) - SHORT_TEXT).toLong()
        val wanted = MIN_MS + (MAX_MS - MIN_MS) * extra / (LONG_TEXT - SHORT_TEXT)
        if (autoAdvanceMs <= 0) return wanted
        return minOf(wanted, maxOf(autoAdvanceMs - SCORES_MS, SCORES_MS))
    }
}

/** At most [max] avatars fit on a tile; the rest become "+3". */
data class Overflow<T>(val shown: List<T>, val more: Int) {
    companion object {
        fun <T> of(items: List<T>, max: Int): Overflow<T> = Overflow(items.take(max), (items.size - max).coerceAtLeast(0))
    }
}

/** True when a typed answer was accepted although it differs from the canonical one (a close spelling or an alias). */
fun acceptedAsOther(kind: QuestionKind, result: RoundResult?, correctAnswer: String): Boolean =
    kind == QuestionKind.FILL_IN && result?.correct == true &&
        result.answer?.trim()?.equals(correctAnswer.trim(), ignoreCase = true) == false

/** Where the answers have to scroll to once the reveal panel has taken its room, all in the scrolled content's own pixels. */
object RevealScroll {
    /**
     * As little as possible, so that nothing moves that can stay: the right answer has to be in view, and the player's own pick
     * with it if both fit.
     *
     * @param current where it is scrolled to now
     * @param viewport how much will be visible once the panel is up
     * @param correct top and bottom of the right answer
     * @param pick top and bottom of the player's own, if that is another one
     */
    fun target(current: Int, viewport: Int, correct: IntRange, pick: IntRange?): Int {
        val both = pick?.let { minOf(it.first, correct.first)..maxOf(it.last, correct.last) }
        val wanted = if (both != null && both.last - both.first <= viewport) both else correct
        return when {
            wanted.first < current -> wanted.first
            wanted.last > current + viewport -> wanted.last - viewport
            else -> current
        }.coerceAtLeast(0)
    }
}
