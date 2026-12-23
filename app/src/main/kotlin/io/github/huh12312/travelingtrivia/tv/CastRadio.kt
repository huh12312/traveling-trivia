package io.github.huh12312.travelingtrivia.tv

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** What ties the app to the page that a Chromecast loads for it: `web/cast/`, published on GitHub Pages. */
object CastChannel {
    /** Our receiver as registered with Google. Until it is published there, it only opens on registered Chromecasts. */
    const val APP_ID = "6BB5AB5B"

    /** Same as in `web/cast/cast.js`. */
    const val NAMESPACE = "urn:x-cast:io.github.huh12312.travelingtrivia"
}

/** A TV on this network that can open our page. */
data class CastTarget(val id: String, val name: String)

sealed interface CastConnection {
    /** No (usable) Google Play services. */
    data object Unavailable : CastConnection

    /** [failed]: the last attempt came to nothing. */
    data class Idle(val failed: Boolean = false) : CastConnection
    data class Connecting(val name: String) : CastConnection

    /** Our page is open on the TV. [serial] is new each time, also when a lost connection has been restored. */
    data class Connected(val name: String, val serial: Int) : CastConnection

    /** The connection was lost, and Cast is trying to restore it by itself. */
    data class Reconnecting(val name: String) : CastConnection
}

/** Google Cast, as far as this app is concerned; the real one is [GmsCast]. Main thread only. */
interface CastRadio {
    val connection: StateFlow<CastConnection>

    /** Fills up while [search] is on. */
    val targets: StateFlow<List<CastTarget>>

    /** What our page on the TV says. */
    val heard: Flow<String>

    /** Starts looking for TVs or stops. Nothing of Cast is loaded before the first time. */
    fun search(on: Boolean)

    fun connect(target: CastTarget)

    /** Closes the page on the TV and disconnects, or gives up connecting. */
    fun disconnect()

    /** Hands one message to the TV. False if it did not get out, or not within a reasonable time. */
    suspend fun send(text: String): Boolean
}
