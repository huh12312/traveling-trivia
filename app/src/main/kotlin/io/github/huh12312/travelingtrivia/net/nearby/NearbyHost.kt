package io.github.huh12312.travelingtrivia.net.nearby

import io.github.huh12312.travelingtrivia.core.net.MessageLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException

/** A room to let Bluetooth guests into. [attach] takes over each guest's link (`HostedGame.attach`). */
class HostRoom(val advert: NearbyAdvert, val attach: (MessageLink) -> Unit)

/**
 * The host's side: advertises a room, accepts whoever connects and hands them to the game server. The room
 * code and the game's own handshake decide who gets in, exactly as on Wi-Fi.
 *
 * @param maxGuests connections beyond this are turned down
 * @param lingerMs how long to keep going after the game is over, so that a guest who had just lost the
 * connection can come back and hear how it ended
 */
class NearbyHost(
    private val radio: NearbyRadio,
    private val scope: CoroutineScope,
    private val maxGuests: Int,
    private val lingerMs: Long = 6_000,
) {
    enum class Status { OFF, STARTING, ON, FAILED }

    private val _status = MutableStateFlow(Status.OFF)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _guests = MutableStateFlow(0)

    /** How many guests are connected this way right now. */
    val guests: StateFlow<Int> = _guests.asStateFlow()

    private class Guest(val link: NearbyLink) {
        var attached = false
        var patience: Job? = null
    }

    /** Guards everything below. Never held while calling out. */
    private val lock = Any()
    private var room: HostRoom? = null
    private var advertising: Job? = null
    private var lingering: Job? = null
    private val connections = LinkedHashMap<String, Guest>()

    /** Starts letting guests into [newRoom], and keeps trying if Nearby is not willing yet. */
    fun open(newRoom: HostRoom) {
        if (synchronized(lock) { room === newRoom }) return
        stop()
        synchronized(lock) {
            room = newRoom
            _status.value = Status.STARTING
            advertising = scope.launch { advertise(newRoom) }
        }
    }

    /** The game is over: stop, but only after a moment. */
    fun finish() {
        synchronized(lock) {
            if (room == null || lingering != null) return
            lingering = scope.launch {
                delay(lingerMs)
                stop()
            }
        }
    }

    /** Stops advertising and drops everyone connected this way. */
    fun stop() {
        val dropped = synchronized(lock) {
            if (room == null) return
            room = null
            advertising?.cancel()
            advertising = null
            lingering?.cancel()
            lingering = null
            connections.values.toList().also { connections.clear() }
        }
        radio.stopAdvertising()
        dropped.forEach {
            it.patience?.cancel()
            it.link.cut()
        }
        _guests.value = 0
        _status.value = Status.OFF
    }

    /** Returns once nothing is being advertised, lingering included. */
    suspend fun awaitIdle() {
        status.first { it == Status.OFF }
    }

    private suspend fun advertise(current: HostRoom) {
        var failures = 0
        while (true) {
            try {
                radio.startAdvertising(current.advert.encode(), Events(current))
                report(current, Status.ON)
                return
            } catch (_: IOException) {
                // It may be that an earlier game is still being wound up, so a first refusal means little.
                if (++failures >= QUIET_FAILURES) report(current, Status.FAILED)
                radio.stopAdvertising()
                delay(RETRY_MS)
            }
        }
    }

    private fun report(current: HostRoom, status: Status) = synchronized(lock) {
        if (room === current) _status.value = status
    }

    private inner class Events(private val current: HostRoom) : ConnectionEvents {
        override fun onInitiated(endpointId: String) {
            var replaced: Guest? = null
            val guest = synchronized(lock) {
                if (room !== current) return@synchronized null
                // The same device again: its old connection is dead, whether or not Nearby has said so.
                replaced = connections.remove(endpointId)
                if (connections.size >= maxGuests) return@synchronized null
                Guest(NearbyLink(endpointId, radio, onEnded = { forget(endpointId, it) })).also { connections[endpointId] = it }
            }
            replaced?.patience?.cancel()
            replaced?.link?.lost()
            count()
            if (guest == null) return radio.reject(endpointId)
            guest.patience = scope.launch {
                delay(SETUP_TIMEOUT_MS)
                guest.link.cut()
            }
            radio.accept(endpointId, guest.link)
        }

        override fun onResult(endpointId: String, outcome: ConnectOutcome) {
            val guest = synchronized(lock) { connections[endpointId]?.takeUnless { it.attached || room !== current } } ?: return
            guest.patience?.cancel()
            if (outcome != ConnectOutcome.CONNECTED) return guest.link.lost()
            synchronized(lock) { guest.attached = true }
            count()
            try {
                current.attach(guest.link)
            } catch (_: IllegalStateException) {
                guest.link.cut()
            }
        }

        override fun onDisconnected(endpointId: String) {
            synchronized(lock) { connections[endpointId].takeIf { room === current } }?.link?.lost()
        }
    }

    private fun forget(endpointId: String, link: NearbyLink) {
        synchronized(lock) {
            val guest = connections[endpointId]
            if (guest?.link !== link) return
            guest.patience?.cancel()
            connections.remove(endpointId)
        }
        count()
    }

    private fun count() = synchronized(lock) { _guests.value = connections.values.count { it.attached } }

    private companion object {
        const val RETRY_MS = 2_000L
        const val QUIET_FAILURES = 3

        /** A connection that has not come about by now never will, and must not take up a place. */
        const val SETUP_TIMEOUT_MS = 30_000L
    }
}
