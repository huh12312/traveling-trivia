package io.github.huh12312.travelingtrivia.tv

import io.github.huh12312.travelingtrivia.core.net.Net
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.tv.TvAudio
import io.github.huh12312.travelingtrivia.core.tv.TvClip
import io.github.huh12312.travelingtrivia.core.tv.anyTrue
import io.github.huh12312.travelingtrivia.game.HostInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The game this device is hosting. [browsers] is null when it runs on a room server, whose TVs cannot be sent sound yet. */
class Hosting(val session: GameSession, val browsers: TvAudio?)

/** Every TV that shows the game this device hosts, by Cast or in a browser. */
class TvShow(val radio: CastRadio, private val hosting: StateFlow<Hosting?>, scope: CoroutineScope) {
    private val cast = CastTv(radio, hosting.map { it?.session }, scope)

    /** For playing a clip on all of them at once. */
    val audio: TvAudio = object : TvAudio {
        @OptIn(ExperimentalCoroutinesApi::class)
        override val ready: StateFlow<Boolean> = combine(cast.ready, hosting.flatMapLatest { it?.browsers?.ready ?: flowOf(false) }) { a, b -> a || b }
            .stateIn(scope, SharingStarted.Eagerly, false)

        override suspend fun play(clip: TvClip): Boolean = coroutineScope {
            // Who has the clip keeps it, also when the waiting for it stops here.
            val waits = listOfNotNull(cast, hosting.value?.browsers).map { async { it.play(clip) } }
            waits.anyTrue().also { coroutineContext.cancelChildren() }
        }

        override fun stop() {
            cast.stop()
            hosting.value?.browsers?.stop()
        }
    }
}

/** A page that shows the game. The code is part of [link]; someone typing [typed] on a TV is asked for it. */
data class TvAddress(val link: String) {
    val typed: String get() = link.substringBefore('?')
}

/** Where a browser finds the TV view of a room, the likeliest address first. */
fun tvAddresses(info: HostInfo?, roomCode: String): List<TvAddress> {
    if (info == null) return emptyList()
    val servers = info.serverAddress?.let(::listOf) ?: info.addresses.map { "${it.address}:${info.port}" }
    return servers.mapNotNull { Net.tvUrl(it, roomCode) }.map(::TvAddress)
}
