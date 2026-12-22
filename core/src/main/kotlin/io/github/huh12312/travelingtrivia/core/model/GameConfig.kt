package io.github.huh12312.travelingtrivia.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AnswerMode { MULTIPLE_CHOICE, FILL_IN, MIXED }

/** How one question is actually presented in a game. */
@Serializable
enum class QuestionKind { MULTIPLE_CHOICE, FILL_IN }

/** The options a player picks on the game-setup screen. */
@Serializable
data class GameConfig(
    /** One or more pack ids; questions are drawn evenly across them. */
    val packIds: List<String>,
    /** [MIN_QUESTIONS]..[MAX_QUESTIONS]. */
    val questionCount: Int = 10,
    /** One or more levels; more than one means a mixed-difficulty game. */
    val difficulties: Set<Difficulty> = setOf(Difficulty.MEDIUM),
    val answerMode: AnswerMode = AnswerMode.MULTIPLE_CHOICE,
    /**
     * Seconds allowed per question. 0 = untimed (solo only; multiplayer is always timed). Typed questions
     * get 1.5 times this; the time a particular question allows is `RoundState.durationMs`.
     */
    val secondsPerQuestion: Int = DEFAULT_SECONDS,
    /** Multiplayer: seconds the answer reveal stays up before moving on. 0 = wait for the host to tap Next. */
    val autoAdvanceSeconds: Int = 0,
    /**
     * Multiplayer: settle a tie for first place with up to [MAX_TIE_BREAKS] sudden-death questions. They come
     * from the reserves passed to `GameSession.startGame`; without reserves a tie simply stands. Ignored in solo.
     */
    val tieBreak: Boolean = true,
) {
    companion object {
        const val MIN_QUESTIONS = 5
        const val MAX_QUESTIONS = 30
        const val DEFAULT_SECONDS = 20
        const val MAX_PLAYERS = 8

        /** Most tie-break questions one game will play, and so how many reserves are worth selecting. */
        const val MAX_TIE_BREAKS = 3
    }
}

/**
 * A question prepared for one game: presentation decided and options shuffled.
 * Holds the answer, so it only ever lives on the host/engine side, never in a player snapshot.
 */
@Serializable
data class GameQuestion(
    val question: Question,
    val packId: String,
    val packName: String,
    val kind: QuestionKind,
    /** The four shuffled options for MULTIPLE_CHOICE; empty for FILL_IN. */
    val options: List<String> = emptyList(),
)
