package io.github.huh12312.travelingtrivia.tv

import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.tv.TvAudio
import io.github.huh12312.travelingtrivia.core.tv.TvClip
import io.github.huh12312.travelingtrivia.core.tv.TvClosed
import io.github.huh12312.travelingtrivia.core.tv.TvFeed
import io.github.huh12312.travelingtrivia.core.tv.TvMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Keeps the Chromecast showing the game this device hosts. Whenever there is both a game and a connection it sends
 * the whole picture and then every change, starting afresh with each connection; when the game is over it says so on the
 * TV and, a moment later, closes the page there. Lives as long as the app, so nothing hangs on a screen.
 *
 * @param hosted the game this device hosts; null when there is none
 * @param lingerMs how long the TV gets to show that the game is over. A new game within that time takes over the screen
 */
class CastTv(
    private val radio: CastRadio,
    hosted: Flow<GameSession?>,
    scope: CoroutineScope,
    private val lingerMs: Long = 4_000,
    private val retryMs: Long = 1_000,
) : TvAudio {
    private val feed = MutableStateFlow<TvFeed?>(null)

    /** A Chromecast plays without being asked, so this holds until our page there says otherwise. */
    private val sound = MutableStateFlow(true)

    /** The TV has been told that the game is over. */
    private var saidGoodbye = true

    override val ready: StateFlow<Boolean> =
        combine(feed, sound) { feed, on -> feed != null && on }.stateIn(scope, SharingStarted.Eagerly, false)

    init {
        scope.launch {
            combine(hosted.distinctUntilChanged(), radio.connection, ::Pair).collectLatest { (game, connection) ->
                val connected = connection is CastConnection.Connected
                when {
                    game != null -> if (connected) show(game)
                    connected || connection is CastConnection.Connecting || connection is CastConnection.Reconnecting -> {
                        if (connected && !saidGoodbye) {
                            radio.send(TvMessage.Closed(TvClosed.ENDED).toJson())
                            saidGoodbye = true
                        }
                        delay(lingerMs)
                        radio.disconnect()
                    }
                }
            }
        }
        scope.launch { radio.heard.collect { text -> TvMessage.soundReport(text)?.let { sound.value = it } } }
    }

    private suspend fun show(game: GameSession) {
        sound.value = true
        saidGoodbye = false
        while (true) {
            // Asked for anew each time it is sent, so its clocks are right however long the last message took.
            val current = TvFeed { game.tvMessages().firstOrNull() }
            val ended = coroutineScope {
                val changes = launch { game.tvMessages().collect { current.changed() } }
                feed.value = current
                try {
                    current.run { radio.send(it.toJson()) }
                } finally {
                    feed.value = null
                    changes.cancel()
                }
            }
            if (ended) break
            // Cast would not take it, but has not called the connection lost either.
            delay(retryMs)
        }
        saidGoodbye = true
    }

    override suspend fun play(clip: TvClip): Boolean = ready.value && feed.value?.offer(clip)?.await() == true

    override fun stop() {
        feed.value?.silence()
    }
}
