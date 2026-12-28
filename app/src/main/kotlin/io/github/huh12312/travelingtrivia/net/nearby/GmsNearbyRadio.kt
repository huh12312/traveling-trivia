package io.github.huh12312.travelingtrivia.net.nearby

import android.content.Context
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.google.android.gms.tasks.Task
import io.github.huh12312.travelingtrivia.core.net.Net
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * [NearbyRadio] over Google Play services. The strategy is a star, the shape of a game: every guest talks to
 * the host only. Nearby picks the radios, and may move a connection to Wi-Fi by itself.
 */
class GmsNearbyRadio(context: Context) : NearbyRadio {
    private val appContext = context.applicationContext
    private val client by lazy { Nearby.getConnectionsClient(appContext) }

    /** The same in every edition of the app, whatever its package name. */
    private val serviceId = Net.NEARBY_SERVICE_ID

    /** What to call when an outgoing payload is through, by endpoint and payload id. */
    private val transfers = ConcurrentHashMap<String, ConcurrentHashMap<Long, (Boolean) -> Unit>>()

    override suspend fun startAdvertising(info: ByteArray, events: ConnectionEvents) = done {
        client.startAdvertising(info, serviceId, lifecycle(events), AdvertisingOptions.Builder().setStrategy(Strategy.P2P_STAR).build())
    }

    override fun stopAdvertising() = quietly { client.stopAdvertising() }

    override suspend fun startDiscovery(events: DiscoveryEvents) = done {
        val callback = object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                if (info.serviceId == serviceId) events.onFound(endpointId, info.endpointInfo)
            }

            override fun onEndpointLost(endpointId: String) = events.onLost(endpointId)
        }
        client.startDiscovery(serviceId, callback, DiscoveryOptions.Builder().setStrategy(Strategy.P2P_STAR).build())
    }

    override fun stopDiscovery() = quietly { client.stopDiscovery() }

    override suspend fun requestConnection(endpointId: String, events: ConnectionEvents) = done {
        // The host learns who this is from the game's own handshake, so nothing is given away here.
        client.requestConnection(byteArrayOf(NearbyAdvert.VERSION), endpointId, lifecycle(events))
    }

    override fun accept(endpointId: String, payloads: PayloadEvents) {
        val sent = ConcurrentHashMap<Long, (Boolean) -> Unit>()
        transfers[endpointId] = sent
        val callback = object : PayloadCallback() {
            override fun onPayloadReceived(from: String, payload: Payload) {
                val bytes = if (payload.type == Payload.Type.BYTES) payload.asBytes() else null
                if (bytes != null) {
                    payloads.onBytes(bytes)
                } else {
                    // The app never sends files or streams, so whoever did is not playing by the rules.
                    quietly { client.cancelPayload(payload.id) }
                    payloads.onFailed()
                }
            }

            override fun onPayloadTransferUpdate(from: String, update: PayloadTransferUpdate) {
                val status = update.status
                if (status == PayloadTransferUpdate.Status.IN_PROGRESS) return
                val ok = status == PayloadTransferUpdate.Status.SUCCESS
                val onDone = sent.remove(update.payloadId)
                if (onDone != null) onDone(ok) else if (!ok) payloads.onFailed()
            }
        }
        try {
            client.acceptConnection(endpointId, callback).addOnFailureListener { payloads.onFailed() }
        } catch (_: RuntimeException) {
            payloads.onFailed()
        }
    }

    override fun reject(endpointId: String) = quietly { client.rejectConnection(endpointId) }

    override fun send(endpointId: String, bytes: ByteArray, onDone: (Boolean) -> Unit) {
        val sent = transfers[endpointId] ?: return onDone(false)
        val payload = Payload.fromBytes(bytes)
        // Before sending, so that no update can come too early.
        sent[payload.id] = onDone
        val failed = { sent.remove(payload.id)?.invoke(false) }
        try {
            client.sendPayload(endpointId, payload).addOnFailureListener { failed() }
        } catch (_: RuntimeException) {
            failed()
        }
    }

    override fun disconnect(endpointId: String) {
        transfers.remove(endpointId)
        quietly { client.disconnectFromEndpoint(endpointId) }
    }

    private fun lifecycle(events: ConnectionEvents) = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) = events.onInitiated(endpointId)

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) = events.onResult(
            endpointId,
            when (result.status.statusCode) {
                ConnectionsStatusCodes.STATUS_OK -> ConnectOutcome.CONNECTED
                ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED -> ConnectOutcome.REFUSED
                else -> ConnectOutcome.FAILED
            },
        )

        override fun onDisconnected(endpointId: String) {
            transfers.remove(endpointId)
            events.onDisconnected(endpointId)
        }
    }

    /** Runs a Play services call and waits for it. Whatever goes wrong comes out as an [IOException]. */
    private suspend fun done(call: () -> Task<Void>) {
        suspendCancellableCoroutine { waiting ->
            try {
                call().addOnCompleteListener { task ->
                    if (task.isSuccessful) waiting.resume(Unit) else waiting.resumeWithException(IOException("Nearby refused", task.exception))
                }
            } catch (e: RuntimeException) {
                waiting.resumeWithException(IOException("Nearby is not available", e))
            }
        }
    }

    /** For calls with no result to report: a missing permission, say, leaves nothing to stop either. */
    private inline fun quietly(call: () -> Unit) {
        try {
            call()
        } catch (_: RuntimeException) {
        }
    }
}
