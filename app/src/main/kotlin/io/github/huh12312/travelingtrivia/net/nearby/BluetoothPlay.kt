package io.github.huh12312.travelingtrivia.net.nearby

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.net.RemoteGameSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Multiplayer without any network, as the rest of the app sees it. Bluetooth guests join the very same room as
 * Wi-Fi ones. Lives as long as the app, so nothing hangs on a screen or a rotation, and does nothing until
 * a room is opened or a screen looks for games.
 *
 * @param enabled the host's switch, as stored
 */
class BluetoothPlay(
    radio: NearbyRadio,
    val readiness: StateFlow<NearbyReadiness>,
    /** Look again at permissions, which change without notice. */
    val refresh: () -> Unit,
    enabled: Flow<Boolean>,
    /** Stores the host's switch. */
    val setEnabled: (Boolean) -> Unit,
    scope: CoroutineScope,
) {
    val enabled: StateFlow<Boolean> = enabled.stateIn(scope, SharingStarted.Eagerly, false)
    val host = NearbyHost(radio, scope, maxGuests = GameConfig.MAX_PLAYERS - 1)
    val guest = NearbyGuest(radio, scope, clearToSearch = host::awaitIdle)

    private val room = MutableStateFlow<HostRoom?>(null)

    init {
        scope.launch {
            @OptIn(ExperimentalCoroutinesApi::class)
            room.collectLatest { open ->
                if (open == null) return@collectLatest host.finish()
                combine(this@BluetoothPlay.enabled, readiness) { on, ready -> on && ready == NearbyReadiness.READY }
                    .collect { if (it) host.open(open) else host.stop() }
            }
        }
    }

    /** This device is hosting. Guests are let in for as long as the switch is on and Bluetooth can be used. */
    fun roomOpened(newRoom: HostRoom) {
        room.value = newRoom
    }

    fun roomClosed() {
        room.value = null
    }

    companion object {
        /** Finding a host and connecting to it takes far longer over Bluetooth than on Wi-Fi. */
        val TIMINGS = RemoteGameSession.Timings(connectTimeoutMs = 25_000, reconnectWindowMs = 60_000)
    }
}
