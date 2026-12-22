package io.github.huh12312.travelingtrivia.net.nearby

/**
 * The little of Google's Nearby Connections that this app uses, so everything built on it can be tested
 * without a radio. [GmsNearbyRadio] is the real one.
 *
 * Functions may be called from any thread. Events arrive one at a time, in order. The suspending functions
 * throw [java.io.IOException] when Nearby refuses.
 */
interface NearbyRadio {
    /** Makes this device findable with [info], and sends every connection made to it to [events]. */
    suspend fun startAdvertising(info: ByteArray, events: ConnectionEvents)

    /** Connections that exist already carry on. */
    fun stopAdvertising()

    suspend fun startDiscovery(events: DiscoveryEvents)

    /** Endpoints that were found can still be connected to. */
    fun stopDiscovery()

    /** Asks for a connection. Returning only means that the request went out; [events] says what became of it. */
    suspend fun requestConnection(endpointId: String, events: ConnectionEvents)

    /** Agrees to a connection both sides have been told about. If that fails, [payloads] hears [PayloadEvents.onFailed]. */
    fun accept(endpointId: String, payloads: PayloadEvents)

    fun reject(endpointId: String)

    /**
     * Sends one payload. [onDone] is called at most once: true when it has been transferred, false if it could
     * not be. It may never be called if the connection ends first.
     */
    fun send(endpointId: String, bytes: ByteArray, onDone: (Boolean) -> Unit)

    /** Ends a connection, or an attempt at one, at once: unfinished transfers are lost. Not reported to our own [ConnectionEvents]. */
    fun disconnect(endpointId: String)

    companion object {
        /** `ConnectionsClient.MAX_BYTES_DATA_SIZE`. */
        const val MAX_PAYLOAD_BYTES = 1_047_552
    }
}

enum class ConnectOutcome { CONNECTED, REFUSED, FAILED }

interface ConnectionEvents {
    /** A connection is being set up; it comes about once both sides accept. */
    fun onInitiated(endpointId: String)
    fun onResult(endpointId: String, outcome: ConnectOutcome)
    fun onDisconnected(endpointId: String)
}

interface DiscoveryEvents {
    fun onFound(endpointId: String, info: ByteArray)
    fun onLost(endpointId: String)
}

interface PayloadEvents {
    fun onBytes(bytes: ByteArray)

    /** Something the other side sent did not get here whole. */
    fun onFailed()
}
