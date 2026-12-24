package io.github.huh12312.travelingtrivia.core.session

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.share.OutgoingTheme
import io.github.huh12312.travelingtrivia.core.share.ThemeRefusal
import io.github.huh12312.travelingtrivia.core.share.ThemeReply
import io.github.huh12312.travelingtrivia.core.tv.TvMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * One player's connection to a game, solo or multiplayer. The UI observes [state] and calls the
 * methods below; it never needs to know whether the engine is in-process, on this device's embedded
 * server, or on another device.
 *
 * All methods return immediately and are safe to call from the main thread. Calls that are not valid
 * in the current phase (or that a non-host is not allowed to make) are ignored.
 */
interface GameSession {
    val state: StateFlow<SessionState>

    /**
     * Host only, in the LOBBY: show everyone the settings being lined up for the next game, as
     * [RoomSnapshot.planned]. Call it again whenever they change. [GameSummary.totalQuestions] is however many
     * questions the host expects to have. It is display only: [startGame] still decides what is played.
     */
    fun planGame(planned: GameSummary) {}

    /**
     * Host only, from LOBBY: start a game with questions the host device selected.
     *
     * The first [GameConfig.questionCount] of [questions] are the game. Any after that are tie-break reserves
     * (`QuestionSelector.select(..., reserve = GameConfig.MAX_TIE_BREAKS)` returns them in this shape): if the
     * game ends with two or more connected players sharing the highest score, only those players answer reserve
     * questions, one at a time, and whoever misses one that another tied player gets right is out. It ends when
     * one player is left, or when [GameConfig.MAX_TIE_BREAKS] questions or the reserves run out, in which case
     * the players still in share first place. Reserves are ignored in solo games and when
     * [GameConfig.tieBreak] is off; without any, a tie simply stands.
     */
    fun startGame(config: GameConfig, questions: List<GameQuestion>)

    /**
     * During QUESTION: lock in an answer (the option text for multiple choice, the typed text for fill-in). First answer wins.
     * Ignored during the lead-in ([RoundState.leadInMs] above 0) and from players sitting out a tie-break.
     */
    fun submitAnswer(answer: String)

    /**
     * Host only: makes the clock of a timed question wait [ms] instead of its usual lead-in, because the host's device
     * is reading the question aloud. For a question still to come (also in the LOBBY, for the next game) [ms] is the
     * whole lead-in, and 0 takes a request back. For one in its lead-in it is the time left as of now, so it can be
     * made longer or shorter, and 0 ends it. Ignored once the clock runs.
     *
     * The lead-in is never shorter than the usual one, nor longer than `Pacing.MAX_SPOKEN_LEAD_IN_MS` in all. Everyone
     * sees it as [RoundState.leadInMs]. Servers from before this existed ignore it and keep to the usual lead-in.
     * @param questionIndex as in [RoundState.index]; tie-break questions follow the last regular one
     */
    fun setLeadIn(questionIndex: Int, ms: Long) {}

    /** Host only, during REVEAL: move to the next question (or tie-break), or to FINISHED after the last one. */
    fun next()

    /** Host only, from FINISHED (or mid-game to abandon it): return everyone to the LOBBY, keeping the room and players. */
    fun backToLobby()

    /**
     * Host only, in any phase: take another player out of the room. They are told so, their session ends, and they
     * cannot come back to this room. Ignored for the host and for unknown ids; does nothing in solo games.
     * @param playerId the player's [PlayerState.id]
     */
    fun removePlayer(playerId: String) {}

    /**
     * Host only, in any phase: the complete list of themes that friends may keep; an empty one stops sharing. They
     * appear as [RoomSnapshot.sharedThemes]. Does nothing in solo games.
     */
    fun shareThemes(themes: List<OutgoingTheme>) {}

    /**
     * Fetches one of [RoomSnapshot.sharedThemes]. Suspends until it is here, was refused or did not come. Only
     * possible in the LOBBY and when FINISHED: during a game it would give the answers away. The content is from
     * another device, so check it with `ThemeSharing.problem` before keeping it.
     */
    suspend fun requestTheme(id: String): ThemeReply = ThemeReply.Refused(ThemeRefusal.NO_ANSWER)

    /**
     * Host only, in any phase: lets TVs watch this room (see `Net.tvUrl` and `HostedGame.tvUrls`), or sends them away.
     * Off in a new room. [RoomSnapshot.tvView] says how it stands; while that is null, the server cannot do it and this
     * has no effect. The setting outlasts a dropped connection. It has no bearing on [tvMessages].
     */
    fun setTvView(on: Boolean) {}

    /**
     * Host only, in any phase: lets people without the app join from a web browser (see `Net.playUrl`), or closes that
     * entrance again and disconnects those who came through it. Off in a new room. [RoomSnapshot.webPlay] says how it stands;
     * while that is null, the server cannot do it and this has no effect. The setting outlasts a dropped connection.
     */
    fun setWebPlay(on: Boolean) {}

    /**
     * What a TV should show of this room, for passing on to a screen by other means, such as Google Cast: send each
     * message on as `TvMessage.toJson()`. Contains nothing personal to this player, their own answer included.
     *
     * Every collector gets the whole picture at once and then a new one after each change, with times as of when it is
     * delivered. A slow one skips to the latest. Ends with a `TvMessage.Closed` when the session does. Works without
     * [setTvView] and whatever the age of the server. Empty for solo games.
     */
    fun tvMessages(): Flow<TvMessage> = emptyFlow()

    /** Leave the room and release all resources. If the host leaves, the room closes for everyone. */
    fun leave()
}

sealed interface SessionState {
    /** Not connected yet (joining a room, or the embedded server is starting). */
    data object Connecting : SessionState

    data class Active(val room: RoomSnapshot) : SessionState

    /** Terminal. [message] is a short human-readable reason suitable for showing to the player, or null for a normal leave. */
    data class Closed(val message: String? = null) : SessionState
}
