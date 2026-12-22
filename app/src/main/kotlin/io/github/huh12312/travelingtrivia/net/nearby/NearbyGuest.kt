package io.github.huh12312.travelingtrivia.net.nearby

import io.github.huh12312.travelingtrivia.core.net.MessageLink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * The guest's side: looks for rooms around, and connects to the one that was picked.
 *
 * Searching goes on only while a screen wants it ([startBrowsing]) or [connect] needs it, and never while
 * connecting or connected, because it takes the radio's time away from the connection.
 *
 * @param clearToSearch suspends for as long as this device is still busy as a host
 */
class NearbyGuest(
    private val radio: NearbyRadio,
    scope: CoroutineScope,
    private val clearToSearch: suspend () -> Unit = {},
) {
    private data class Found(val endpointId: String, val advert: NearbyAdvert)

    /** By room code: a host that comes back under another endpoint id is still the same game. */
    private val found = MutableStateFlow<Map<String, Found>>(emptyMap())

    private val _games = MutableStateFlow<List<NearbyAdvert>>(emptyList())

    /** The rooms around. Empty unless a screen is browsing. */
    val games: StateFlow<List<NearbyAdvert>> = _games.asStateFlow()

    private val _searching = MutableStateFlow(false)

    /** True while a search is actually running. */
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    private val lock = Any()
    private var browsers = 0
    private var seeking = false
    private var connecting = false
    private var link: NearbyLink? = null

    private val wanted = MutableStateFlow(false)

    /** True from before Nearby is asked to search until after it is told to stop. */
    private val radioBusy = MutableStateFlow(false)
    private val oneAtATime = Mutex()

    init {
        scope.launch { wanted.collectLatest { if (it) search() } }
        scope.launch { found.collect { publish() } }
    }

    fun startBrowsing() = change { browsers++ }

    fun stopBrowsing() = change { if (browsers > 0) browsers-- }

    private inline fun change(block: () -> Unit) {
        synchronized(lock) {
            block()
            wanted.value = !connecting && link == null && (seeking || browsers > 0)
        }
        publish()
    }

    private fun publish() = synchronized(lock) {
        _games.value = if (browsers > 0) found.value.values.map { it.advert } else emptyList()
    }

    private suspend fun search() {
        found.value = emptyMap()
        clearToSearch()
        radioBusy.value = true
        try {
            while (true) {
                try {
                    radio.startDiscovery(Discovery())
                    break
                } catch (_: IOException) {
                    radio.stopDiscovery()
                    delay(RETRY_MS)
                }
            }
            _searching.value = true
            awaitCancellation()
        } finally {
            radio.stopDiscovery()
            _searching.value = false
            radioBusy.value = false
        }
    }

    private inner class Discovery : DiscoveryEvents {
        override fun onFound(endpointId: String, info: ByteArray) {
            val advert = NearbyAdvert.decode(info) ?: return
            found.update { it + (advert.roomCode to Found(endpointId, advert)) }
        }

        override fun onLost(endpointId: String) = found.update { all -> all.filterValues { it.endpointId != endpointId } }
    }

    /**
     * Connects to the host of [roomCode], looking for it first unless it has just been found. Every later call
     * looks again, since a host that was lost may be back under another id. Keeps trying until it works or is
     * cancelled, which leaves nothing behind; the caller sets the time limit.
     *
     * @throws IOException if the host turned the connection down
     */
    suspend fun connect(roomCode: String): MessageLink = oneAtATime.withLock {
        try {
            var opened: NearbyLink? = null
            while (opened == null) {
                val endpointId = take(roomCode) ?: seek(roomCode)
                change { connecting = true }
                radioBusy.first { !it }
                opened = open(endpointId)
                if (opened == null) {
                    change { connecting = false }
                    delay(RETRY_MS)
                }
            }
            opened
        } finally {
            change {
                seeking = false
                connecting = false
            }
        }
    }

    private suspend fun seek(roomCode: String): String {
        change { seeking = true }
        while (true) {
            found.first { roomCode in it }
            take(roomCode)?.let { return it }
        }
    }

    /** Each find is good for one attempt. */
    private fun take(roomCode: String): String? {
        val hit = found.value[roomCode] ?: return null
        found.update { it - roomCode }
        return hit.endpointId
    }

    /** Null if it did not work out. */
    private suspend fun open(endpointId: String): NearbyLink? {
        val result = CompletableDeferred<ConnectOutcome>()
        val candidate = NearbyLink(endpointId, radio, onEnded = { ended ->
            result.complete(ConnectOutcome.FAILED)
            change { if (link === ended) link = null }
        })
        val events = object : ConnectionEvents {
            override fun onInitiated(endpointId: String) = radio.accept(endpointId, candidate)

            override fun onResult(endpointId: String, outcome: ConnectOutcome) {
                result.complete(outcome)
            }

            override fun onDisconnected(endpointId: String) = candidate.lost()
        }
        // Before anything can end it, so that the end is not missed.
        change { link = candidate }
        var connected = false
        try {
            val outcome = withTimeoutOrNull(ATTEMPT_TIMEOUT_MS) {
                radio.requestConnection(endpointId, events)
                result.await()
            }
            if (outcome == ConnectOutcome.REFUSED) throw Refused()
            connected = outcome == ConnectOutcome.CONNECTED
        } catch (e: Refused) {
            throw e
        } catch (_: IOException) {
            // Not there any more, or the radio is not up to it: look again.
        } finally {
            // Also when cancelled at the very moment it connected.
            if (!connected) candidate.cut()
        }
        return candidate.takeIf { connected }
    }

    private class Refused : IOException("The host turned the connection down")

    private companion object {
        const val RETRY_MS = 1_000L

        /** One try at a host that may have gone. Long enough for a slow Bluetooth connection. */
        const val ATTEMPT_TIMEOUT_MS = 12_000L
    }
}
