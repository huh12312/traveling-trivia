package io.github.huh12312.travelingtrivia.tv

import android.content.Context
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastStatusCodes
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.Executors

/** Named in the manifest; the Cast SDK creates it. We play no media, so none of the SDK's player controls are wanted. */
class CastSetup : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(CastChannel.APP_ID)
        .setStopReceiverApplicationWhenEndingSession(true)
        .setCastMediaOptions(CastMediaOptions.Builder().setNotificationOptions(null).setMediaSessionEnabled(false).build())
        .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

/**
 * The Cast SDK. The app draws its own list of TVs: selecting a route is all that the SDK's own dialog does as well, and
 * that dialog needs an AppCompat activity. From there on the SDK starts, restores and ends the session by itself.
 */
class GmsCast(private val context: Context) : CastRadio {
    private val _connection = MutableStateFlow<CastConnection>(CastConnection.Idle())
    override val connection: StateFlow<CastConnection> = _connection.asStateFlow()

    private val _targets = MutableStateFlow<List<CastTarget>>(emptyList())
    override val targets: StateFlow<List<CastTarget>> = _targets.asStateFlow()

    private val _heard = MutableSharedFlow<String>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val heard: SharedFlow<String> = _heard.asSharedFlow()

    private class Loaded(val cast: CastContext, val router: MediaRouter, val selector: MediaRouteSelector)

    private var loaded: Loaded? = null
    private var loading = false
    private var searching = false
    private var serial = 0

    private fun load() {
        if (loaded != null || loading) return
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) return unavailable()
        loading = true
        try {
            val executor = Executors.newSingleThreadExecutor()
            // Both listeners run on the main thread.
            CastContext.getSharedInstance(context, executor)
                .addOnSuccessListener { cast ->
                    executor.shutdown()
                    loading = false
                    runCatching { loaded(cast) }.onFailure { unavailable() }
                }
                .addOnFailureListener {
                    executor.shutdown()
                    unavailable()
                }
        } catch (_: RuntimeException) {
            unavailable()
        }
    }

    /** For now: the next [search] tries again, as Play services may have been updated by then. */
    private fun unavailable() {
        loading = false
        _connection.value = CastConnection.Unavailable
    }

    private fun loaded(cast: CastContext) {
        val selector = checkNotNull(cast.mergedSelector)
        val now = Loaded(cast, MediaRouter.getInstance(context), selector)
        loaded = now
        cast.sessionManager.addSessionManagerListener(sessions, CastSession::class.java)
        // There may be one that outlived the app's last run.
        val session = cast.sessionManager.currentCastSession
        if (session?.isConnected == true) connected(session) else _connection.value = CastConnection.Idle()
        if (searching) startSearch(now)
    }

    // ---- finding ----

    private val routes = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = list()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = list()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = list()
    }

    override fun search(on: Boolean) {
        searching = on
        val now = loaded
        when {
            now == null -> if (on) load()
            on -> startSearch(now)
            else -> now.router.removeCallback(routes)
        }
    }

    private fun startSearch(now: Loaded) {
        now.router.addCallback(now.selector, routes, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY or MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        list()
    }

    private fun usable(now: Loaded) = now.router.routes.filter { !it.isDefault && !it.isBluetooth && it.isEnabled && it.matchesSelector(now.selector) }

    private fun list() {
        val now = loaded ?: return
        _targets.value = usable(now).map { CastTarget(it.id, it.name) }.sortedBy { it.name.lowercase() }
    }

    // ---- connecting ----

    override fun connect(target: CastTarget) {
        val now = loaded ?: return
        val route = usable(now).firstOrNull { it.id == target.id }
        if (route == null) {
            _connection.value = CastConnection.Idle(failed = true)
            return list()
        }
        _connection.value = CastConnection.Connecting(target.name)
        route.select()
    }

    override fun disconnect() {
        val now = loaded ?: return
        now.cast.sessionManager.endCurrentSession(true)
        // Also when there was no session yet; the Cast route must not stay selected, or it could not be selected again.
        if (now.router.selectedRoute.matchesSelector(now.selector)) now.router.unselect(MediaRouter.UNSELECT_REASON_STOPPED)
        _connection.value = CastConnection.Idle()
    }

    private val CastSession.name: String get() = castDevice?.friendlyName.orEmpty().ifEmpty { "TV" }

    private fun connected(session: CastSession) {
        // It only tells us about sound, so the game can be shown without it.
        try {
            session.setMessageReceivedCallbacks(CastChannel.NAMESPACE) { _, _, text -> _heard.tryEmit(text) }
        } catch (_: IOException) {
        } catch (_: RuntimeException) {
        }
        _connection.value = CastConnection.Connected(session.name, ++serial)
    }

    private val sessions = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            _connection.value = CastConnection.Connecting(session.name)
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) = connected(session)

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            _connection.value = CastConnection.Idle(failed = error != CastStatusCodes.CANCELED)
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) {
            _connection.value = CastConnection.Reconnecting(session.name)
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {
            _connection.value = CastConnection.Reconnecting(session.name)
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = connected(session)

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            _connection.value = CastConnection.Idle(failed = true)
        }

        override fun onSessionEnding(session: CastSession) = Unit

        /** We stopped it, or somebody did on the TV or by casting something else to it. */
        override fun onSessionEnded(session: CastSession, error: Int) {
            _connection.value = CastConnection.Idle()
        }
    }

    // ---- talking ----

    override suspend fun send(text: String): Boolean {
        val session = loaded?.cast?.sessionManager?.currentCastSession ?: return false
        val sent = CompletableDeferred<Boolean>()
        try {
            // Success means that it is on its way, so the next one waits for that. It fails when not connected.
            session.sendMessage(CastChannel.NAMESPACE, text).setResultCallback { sent.complete(it.isSuccess) }
        } catch (_: RuntimeException) {
            return false
        }
        return withTimeoutOrNull(SEND_TIMEOUT_MS) { sent.await() } == true
    }

    private companion object {
        const val SEND_TIMEOUT_MS = 10_000L
    }
}
