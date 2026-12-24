package io.github.huh12312.travelingtrivia.core.session

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.share.SharedTheme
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
    /** Only in the LOBBY: the settings the host is lining up, once it has published any with `GameSession.planGame`. */
    val planned: GameSummary? = null,
    /** The host's own themes that friends may keep. Null in solo games and from a server too old to pass themes on. */
    val sharedThemes: List<SharedTheme>? = null,
    /**
     * Whether TVs may watch this room; see `GameSession.setTvView`. Null in solo games and from a server too old to
     * serve a TV.
     */
    val tvView: Boolean? = null,
    /**
     * Whether people may join from a web browser; see `GameSession.setWebPlay`. Null in solo games and from a server too old
     * to let them.
     */
    val webPlay: Boolean? = null,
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
    /**
     * Result of the most recent round; set during REVEAL and FINISHED, null while a question is open.
     * Also null for a player who took no part in that round, such as one sitting out a tie-break.
     */
    val lastRound: RoundResult? = null,
    /** Plays in a web browser rather than the app. */
    val web: Boolean = false,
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
    /**
     * May be lower than config.questionCount when the chosen themes had too few matching questions.
     * Tie-break questions are not part of it, except that while one is on screen this is `RoundState.index + 1`,
     * so "x of y" never reads as "11 of 10". In FINISHED it is the regular count again, to match
     * [PlayerState.correctCount], which ignores tie-breaks.
     */
    val totalQuestions: Int,
)

@Serializable
data class RoundState(
    /** Zero-based question number, different for every question of a game: tie-breaks carry on from the last regular one. */
    val index: Int,
    val prompt: String,
    val kind: QuestionKind,
    /** Four options for MULTIPLE_CHOICE (same order for every player); empty for FILL_IN, and during the lead-in. */
    val options: List<String>,
    val packId: String,
    val packName: String,
    val difficulty: Difficulty,
    /** Full time allowed for this question in ms; 0 = untimed. Differs between questions: typed ones get longer. */
    val durationMs: Long,
    /**
     * Time left when this snapshot was produced, in ms. Clients should anchor their countdown to the moment
     * the snapshot arrives (local monotonic clock) rather than comparing wall clocks across devices.
     * During the lead-in the clock has not started, so this stays at [durationMs].
     */
    val remainingMs: Long,
    /** What this player locked in, if anything. */
    val yourAnswer: String? = null,
    /** Present only in REVEAL. */
    val reveal: RevealState? = null,
    /** The question's id within pack [packId]. */
    val questionId: String = "",
    /**
     * Above 0 while the question is only there to be read: ms until answers open, as of this snapshot (anchor it
     * like [remainingMs]). Until then [options] is empty and answers are ignored. A new snapshot with 0 here, the
     * options and the full [remainingMs] arrives when the clock starts; wait for that one before accepting
     * input rather than for a local countdown to run out. Always 0 in untimed games.
     */
    val leadInMs: Long = 0,
    /** This is a sudden-death question to settle first place, not one of the regular questions. */
    val tieBreak: Boolean = false,
    /** Which tie-break question this is, from 1; 0 for a regular question. */
    val tieBreakNumber: Int = 0,
    /** Ids of the only players who may answer this question; empty = everyone. The rest just watch. */
    val eligiblePlayerIds: List<String> = emptyList(),
) {
    /** Whether [playerId] takes part in this question. */
    fun canAnswer(playerId: String): Boolean = eligiblePlayerIds.isEmpty() || playerId in eligiblePlayerIds
}

@Serializable
data class RevealState(
    val correctAnswer: String,
    val explanation: String,
    /** Ms until the game moves on by itself; 0 = waiting for the host to call next(). */
    val autoAdvanceMs: Long = 0,
    /** First place is still tied, so what follows is a tie-break question rather than the results. */
    val tieBreakNext: Boolean = false,
)
