package io.github.huh12312.travelingtrivia.core.engine

import io.github.huh12312.travelingtrivia.core.model.QuestionKind

/**
 * How long a timed question takes, in one place.
 *
 * A question opens with a **lead-in**: the prompt is on screen but the options are held back, answers are
 * not accepted and the clock stands still. Its length follows the prompt, from [MIN_LEAD_IN_MS] for one of
 * [SHORT_PROMPT] characters or fewer to [MAX_LEAD_IN_MS] at [LONG_PROMPT] (the longest a pack may hold).
 * Then the clock runs for the configured time, or 1.5 times that when the answer has to be typed.
 *
 * A host whose device reads questions aloud can ask for more, up to [MAX_SPOKEN_LEAD_IN_MS] in all, so that the clock
 * waits for the voice: see `GameSession.setLeadIn`.
 *
 * Untimed games have neither a lead-in nor a clock.
 */
object Pacing {
    const val MIN_LEAD_IN_MS = 1_200L
    const val MAX_LEAD_IN_MS = 3_500L
    /** The longest prompt, read slowly, and no more: whatever a host asks for, the game goes on after this. */
    const val MAX_SPOKEN_LEAD_IN_MS = 20_000L
    const val SHORT_PROMPT = 30
    const val LONG_PROMPT = 160
    const val FILL_IN_TIME_PERCENT = 150

    fun leadInMs(prompt: String): Long {
        val extra = (prompt.trim().length.coerceIn(SHORT_PROMPT, LONG_PROMPT) - SHORT_PROMPT).toLong()
        return MIN_LEAD_IN_MS + (MAX_LEAD_IN_MS - MIN_LEAD_IN_MS) * extra / (LONG_PROMPT - SHORT_PROMPT)
    }

    /** Time on the clock for one question; 0 = untimed. */
    fun durationMs(secondsPerQuestion: Int, kind: QuestionKind): Long {
        val base = secondsPerQuestion.coerceAtLeast(0) * 1000L
        return if (kind == QuestionKind.FILL_IN) base * FILL_IN_TIME_PERCENT / 100 else base
    }
}
