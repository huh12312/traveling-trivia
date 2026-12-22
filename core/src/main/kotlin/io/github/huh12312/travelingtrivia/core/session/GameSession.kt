package io.github.huh12312.travelingtrivia.core.session

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import kotlinx.coroutines.flow.StateFlow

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

    /** Host only, from LOBBY: start a game with questions the host device selected. */
    fun startGame(config: GameConfig, questions: List<GameQuestion>)

    /** During QUESTION: lock in an answer (the option text for multiple choice, the typed text for fill-in). First answer wins. */
    fun submitAnswer(answer: String)

    /** Host only, during REVEAL: move to the next question, or to FINISHED after the last one. */
    fun next()

    /** Host only, from FINISHED (or mid-game to abandon it): return everyone to the LOBBY, keeping the room and players. */
    fun backToLobby()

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
