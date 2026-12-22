package io.github.huh12312.travelingtrivia.core.session

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import kotlinx.serialization.Serializable

@Serializable
enum class RoomPhase {
    /** Waiting for the host to start a game. */
    LOBBY,
    /** A question is open for answers. */
    QUESTION,
    /** The answer and this round's points are showing. */
    REVEAL,
    /** The game is over; final standings are showing. */
    FINISHED,
}

/**
 * Everything one player's screen needs, personalised for that player ([youId], [RoundState.yourAnswer]).
 * The engine sends a complete new snapshot on every change, so the UI is a pure function of the latest one.
 * Solo games use exactly the same shape with a single player.
 */
@Serializable
data class RoomSnapshot(
    /** Four-letter join code. Empty for solo games. */
    val roomCode: String,
    val phase: RoomPhase,
    val youId: String,
    val hostId: String,
    /** In join order. Sort by [PlayerState.score] for scoreboards. */
    val players: List<PlayerState>,
    /** Null in the lobby before the first game starts. */
    val game: GameSummary? = null,
    /** Present during QUESTION and REVEAL. */
    val round: RoundState? = null,
    val solo: Boolean = false,
) {
    val isHost: Boolean get() = youId == hostId
    val you: PlayerState? get() = players.firstOrNull { it.id == youId }
}

@Serializable
data class PlayerState(
    val id: String,
    val name: String,
    val connected: Boolean = true,
    val score: Int = 0,
    /** Consecutive correct answers. */
    val streak: Int = 0,
    val correctCount: Int = 0,
    /** Has locked in an answer for the current question. */
    val answered: Boolean = false,
    /** Result of the most recent round; set during REVEAL and FINISHED, null while a question is open. */
    val lastRound: RoundResult? = null,
)

@Serializable
data class RoundResult(
    val correct: Boolean,
    /** What the player submitted, or null if they ran out of time. */
    val answer: String? = null,
    /** Total points earned this round, including the bonuses below. */
    val points: Int = 0,
    val speedBonus: Int = 0,
    val streakBonus: Int = 0,
    /** Milliseconds the player took to answer, or null if they did not answer. */
    val answerMs: Long? = null,
)

@Serializable
data class GameSummary(
    val config: GameConfig,
    /** Display names of the themes in play. */
    val packNames: List<String>,
    /** May be lower than config.questionCount when the chosen themes had too few matching questions. */
    val totalQuestions: Int,
)

@Serializable
data class RoundState(
    /** Zero-based question number. */
    val index: Int,
    val prompt: String,
    val kind: QuestionKind,
    /** Four options for MULTIPLE_CHOICE (same order for every player); empty for FILL_IN. */
    val options: List<String>,
    val packId: String,
    val packName: String,
    val difficulty: Difficulty,
    /** Full time allowed for this question in ms; 0 = untimed. */
    val durationMs: Long,
    /**
     * Time left when this snapshot was produced, in ms. Clients should anchor their countdown to the moment
     * the snapshot arrives (local monotonic clock) rather than comparing wall clocks across devices.
     */
    val remainingMs: Long,
    /** What this player locked in, if anything. */
    val yourAnswer: String? = null,
    /** Present only in REVEAL. */
    val reveal: RevealState? = null,
)

@Serializable
data class RevealState(
    val correctAnswer: String,
    val explanation: String,
    /** Ms until the game moves on by itself; 0 = waiting for the host to call next(). */
    val autoAdvanceMs: Long = 0,
)
