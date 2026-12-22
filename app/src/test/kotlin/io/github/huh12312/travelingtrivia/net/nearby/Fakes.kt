package io.github.huh12312.travelingtrivia.net.nearby

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Records what it is asked to do and lets a test play the other side by hand. */
class ScriptedRadio : NearbyRadio {
    class Sent(val endpointId: String, val text: String, val onDone: (Boolean) -> Unit)

    val sent = mutableListOf<Sent>()
    val accepted = mutableMapOf<String, PayloadEvents>()
    val rejected = mutableListOf<String>()
    val disconnected = mutableListOf<String>()
    val requested = mutableListOf<String>()

    var advertised: ByteArray? = null
    var advertising: ConnectionEvents? = null
    var discovery: DiscoveryEvents? = null
    var connecting: ConnectionEvents? = null
    var advertiseFailures = 0
    var discoveryStarts = 0

    /** Transfers succeed at once unless a test wants to finish them itself. */
    var autoComplete = true

    override suspend fun startAdvertising(info: ByteArray, events: ConnectionEvents) {
        if (advertiseFailures > 0) {
            advertiseFailures--
            throw IOException("busy")
        }
        advertised = info
        advertising = events
    }

    override fun stopAdvertising() {
        advertised = null
    }

    override suspend fun startDiscovery(events: DiscoveryEvents) {
        discoveryStarts++
        discovery = events
    }

    override fun stopDiscovery() {
        discovery = null
    }

    override suspend fun requestConnection(endpointId: String, events: ConnectionEvents) {
        requested += endpointId
        connecting = events
    }

    override fun accept(endpointId: String, payloads: PayloadEvents) {
        accepted[endpointId] = payloads
    }

    override fun reject(endpointId: String) {
        rejected += endpointId
    }

    override fun send(endpointId: String, bytes: ByteArray, onDone: (Boolean) -> Unit) {
        sent += Sent(endpointId, bytes.decodeToString(), onDone)
        if (autoComplete) onDone(true)
    }

    override fun disconnect(endpointId: String) {
        disconnected += endpointId
    }
}

/** Several devices within reach of each other, each with its own radio. Everything arrives at once and in order. */
class FakeAir {
    private val devices = ConcurrentHashMap<String, Device>()

    fun device(id: String) = Device(id).also { devices[id] = it }

    inner class Device(val id: String) : NearbyRadio {
        private var info: ByteArray? = null
        private var hosting: ConnectionEvents? = null
        private val peers = ConcurrentHashMap<String, ConnectionEvents>()
        private val inboxes = ConcurrentHashMap<String, PayloadEvents>()

        override suspend fun startAdvertising(info: ByteArray, events: ConnectionEvents) {
            this.info = info
            hosting = events
        }

        override fun stopAdvertising() {
            info = null
        }

        override suspend fun startDiscovery(events: DiscoveryEvents) = devices.values.forEach { d -> d.info?.let { events.onFound(d.id, it) } }

        override fun stopDiscovery() = Unit

        override suspend fun requestConnection(endpointId: String, events: ConnectionEvents) {
            val host = devices[endpointId]?.takeIf { it.info != null } ?: throw IOException("unknown endpoint")
            peers[endpointId] = events
            host.peers[id] = host.hosting!!
            events.onInitiated(endpointId)
            host.hosting!!.onInitiated(id)
        }

        override fun accept(endpointId: String, payloads: PayloadEvents) {
            inboxes[endpointId] = payloads
            val other = devices.getValue(endpointId)
            if (other.inboxes.containsKey(id)) {
                peers[endpointId]?.onResult(endpointId, ConnectOutcome.CONNECTED)
                other.peers[id]?.onResult(id, ConnectOutcome.CONNECTED)
            }
        }

        override fun reject(endpointId: String) {
            devices.getValue(endpointId).peers.remove(id)?.onResult(id, ConnectOutcome.REFUSED)
            peers.remove(endpointId)
        }

        override fun send(endpointId: String, bytes: ByteArray, onDone: (Boolean) -> Unit) {
            val inbox = devices.getValue(endpointId).inboxes[id] ?: return onDone(false)
            inbox.onBytes(bytes)
            onDone(true)
        }

        override fun disconnect(endpointId: String) {
            peers.remove(endpointId)
            inboxes.remove(endpointId)
            val other = devices[endpointId] ?: return
            other.inboxes.remove(id)
            other.peers.remove(id)?.onDisconnected(id)
        }

        /** Out of range: both sides are told that the other is gone. */
        fun drop() = peers.keys.toList().forEach { peer ->
            val events = peers[peer]
            disconnect(peer)
            events?.onDisconnected(peer)
        }
    }
}
