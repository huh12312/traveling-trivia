package io.github.huh12312.travelingtrivia.core.session

import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * A solo game: the same [RoomEngine] as multiplayer, run in-process with one player and no sockets.
 * It is [SessionState.Active] (in the LOBBY) from the moment it is created. Snapshots have
 * `solo = true` and an empty room code. `secondsPerQuestion = 0` plays untimed: the answer is
 * revealed as soon as the player submits.
 *
 * @param scope runs the question timer; it must outlive the game
 * @param clock monotonic milliseconds, replaceable in tests
 */
class LocalGameSession(
    scope: CoroutineScope,
    playerName: String,
    clock: () -> Long = { System.nanoTime() / 1_000_000 },
) : GameSession {
    private val _state = MutableStateFlow<SessionState>(SessionState.Connecting)
    override val state: StateFlow<SessionState> = _state.asStateFlow()

    private val engine = RoomEngine(scope = scope, roomCode = "", solo = true, clock = clock)

    init {
        val joined = engine.join(
            PLAYER_ID,
            playerName,
            object : RoomEngine.Sink {
                override fun snapshot(room: RoomSnapshot) =
                    _state.update { if (it is SessionState.Closed) it else SessionState.Active(room) }

                override fun closed(message: String?) = close(message)
            },
        )
        if (joined is RoomEngine.JoinResult.Rejected) close(joined.message)
    }

    override fun planGame(planned: GameSummary) = engine.planGame(PLAYER_ID, planned)

    override fun startGame(config: GameConfig, questions: List<GameQuestion>) = engine.startGame(PLAYER_ID, config, questions)

    override fun submitAnswer(answer: String) = engine.submitAnswer(PLAYER_ID, answer)

    override fun next() = engine.next(PLAYER_ID)

    override fun backToLobby() = engine.backToLobby(PLAYER_ID)

    override fun leave() {
        close(null)
        engine.close(null)
    }

    private fun close(message: String?) = _state.update { if (it is SessionState.Closed) it else SessionState.Closed(message) }

    private companion object {
        const val PLAYER_ID = "solo"
    }
}
