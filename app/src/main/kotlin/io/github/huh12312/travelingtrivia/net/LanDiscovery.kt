package io.github.huh12312.travelingtrivia.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import io.github.huh12312.travelingtrivia.core.net.JoinRoute
import io.github.huh12312.travelingtrivia.core.net.LocalAddress
import io.github.huh12312.travelingtrivia.core.net.MessageLink
import io.github.huh12312.travelingtrivia.core.net.Net
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executor

/** A game another device close by is hosting right now. */
data class NearbyGame(
    val serviceName: String,
    val hostName: String,
    val roomCode: String,
    /** `host:port`, ready to hand to `Sessions.join`. Empty if the game was only found over Bluetooth. */
    val address: String,
    val players: Int,
    val themes: String,
    val inGame: Boolean,
    /** Found over Bluetooth, perhaps as well as on Wi-Fi. */
    val bluetooth: Boolean = false,
    /** More places to try if [address] does not answer, best first, in the same form. */
    val otherAddresses: List<String> = emptyList(),
) {
    /** There is no [address], and [players] and [themes] are not known. */
    val bluetoothOnly: Boolean get() = address.isEmpty()

    /** Every known way in, in the order to try them. [connect] opens a Bluetooth link to the host. */
    fun routes(bluetoothTimeoutMs: Long, connect: suspend () -> MessageLink): List<JoinRoute> = buildList {
        (listOf(address) + otherAddresses).filter { it.isNotEmpty() }.distinct().mapTo(this) { JoinRoute.Address(it) }
        if (bluetooth) add(JoinRoute.Link(bluetoothTimeoutMs, connect))
    }
}

/** What the host tells the network about its room. */
data class HostAdvert(
    val port: Int,
    val roomCode: String,
    val hostName: String,
    val players: Int,
    val themes: String,
    val inGame: Boolean,
    /** Where this device can be reached, as shown in the lobby. */
    val addresses: List<LocalAddress> = emptyList(),
)

/**
 * Same-Wi-Fi discovery over Android NSD (mDNS / DNS-SD).
 *
 * The host [advertise]s its room; joiners [startBrowsing] and read [nearby]. All public methods must be
 * called on the main thread; NSD callbacks are marshalled back to it.
 */
class LanDiscovery(context: Context) {
    private val appContext = context.applicationContext
    private val nsd: NsdManager? = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifi: WifiManager? = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val main = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { main.post(it) }

    private val _nearby = MutableStateFlow<List<NearbyGame>>(emptyList())
    val nearby: StateFlow<List<NearbyGame>> = _nearby.asStateFlow()

    private val _browsing = MutableStateFlow(false)

    /** True while a search is actually running (false when Wi-Fi discovery is unavailable). */
    val browsing: StateFlow<Boolean> = _browsing.asStateFlow()

    // ---- advertising (host) ----

    private var desired: HostAdvert? = null
    private var registered: HostAdvert? = null
    private var failed: HostAdvert? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var registrationBusy = false

    /** Publishes (or updates) this device's room. Cheap to call repeatedly with the same value. */
    fun advertise(advert: HostAdvert) {
        if (desired == advert) return
        desired = advert
        failed = null
        syncRegistration()
    }

    fun stopAdvertising() {
        desired = null
        failed = null
        syncRegistration()
    }

    /** NSD has no "update": changing the TXT record means unregistering and registering again, one step at a time. */
    private fun syncRegistration() {
        val manager = nsd ?: return
        if (registrationBusy) return
        val want = desired
        val current = registration
        if (current != null) {
            if (want == registered) return
            registrationBusy = true
            runCatching { manager.unregisterService(current) }.onFailure {
                registration = null
                registered = null
                registrationBusy = false
            }
            return
        }
        if (want == null || want == failed) return
        val info = NsdServiceInfo().apply {
            serviceName = SERVICE_PREFIX + want.roomCode
            serviceType = Net.NSD_SERVICE_TYPE
            port = want.port
            setAttribute(ATTR_CODE, want.roomCode)
            setAttribute(ATTR_HOST, want.hostName.take(24))
            setAttribute(ATTR_PLAYERS, want.players.toString())
            setAttribute(ATTR_THEMES, want.themes.truncateUtf8(120))
            setAttribute(ATTR_STATE, if (want.inGame) STATE_PLAYING else STATE_LOBBY)
            encodeAddresses(want.addresses).takeIf { it.isNotEmpty() }?.let { setAttribute(ATTR_ADDRESSES, it) }
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = onMain {
                registrationBusy = false
                syncRegistration()
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = onMain {
                if (registration === this) {
                    registration = null
                    registered = null
                    failed = want
                }
                registrationBusy = false
                syncRegistration()
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) = onMain {
                if (registration === this) {
                    registration = null
                    registered = null
                }
                registrationBusy = false
                syncRegistration()
            }

            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = onMain {
                if (registration === this) {
                    registration = null
                    registered = null
                }
                registrationBusy = false
                syncRegistration()
            }
        }
        registration = listener
        registered = want
        registrationBusy = true
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure {
            registration = null
            registered = null
            failed = want
            registrationBusy = false
        }
    }

    // ---- browsing (joiners) ----

    private var browseRequests = 0
    private var discovery: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val found = LinkedHashMap<String, NearbyGame>()

    /** API 34+: live callbacks per service, which also deliver TXT updates. */
    private val watchers = HashMap<String, Any>()

    /** Before API 34 only one resolve may run at a time. */
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    /** Screens call this when they appear and [stopBrowsing] when they go; the search runs while anyone wants it. */
    fun startBrowsing() {
        browseRequests++
        if (browseRequests > 1 || discovery != null) return
        val manager = nsd ?: return
        multicastLock = runCatching {
            wifi?.createMulticastLock("traveling-trivia-nsd")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = onMain {
                if (discovery === this) _browsing.value = true
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = onMain {
                if (discovery === this) {
                    discovery = null
                    _browsing.value = false
                    releaseLock()
                }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

            override fun onServiceFound(info: NsdServiceInfo) = onMain {
                if (discovery === this && info.serviceName.orEmpty().startsWith(SERVICE_PREFIX)) resolve(info)
            }

            override fun onServiceLost(info: NsdServiceInfo) = onMain {
                if (discovery === this) forget(info.serviceName.orEmpty())
            }
        }
        discovery = listener
        runCatching { manager.discoverServices(Net.NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure {
                discovery = null
                releaseLock()
            }
    }

    fun stopBrowsing() {
        if (browseRequests == 0) return
        browseRequests--
        if (browseRequests > 0) return
        val manager = nsd
        discovery?.let { listener -> runCatching { manager?.stopServiceDiscovery(listener) } }
        discovery = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            watchers.values.forEach { runCatching { stopWatching(it) } }
        }
        watchers.clear()
        resolveQueue.clear()
        found.clear()
        _nearby.value = emptyList()
        _browsing.value = false
        releaseLock()
    }

    private fun releaseLock() {
        runCatching { multicastLock?.takeIf { it.isHeld }?.release() }
        multicastLock = null
    }

    private fun forget(serviceName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            watchers.remove(serviceName)?.let { runCatching { stopWatching(it) } }
        }
        if (found.remove(serviceName) != null) publish()
    }

    private fun resolve(info: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            watch(info)
        } else {
            resolveQueue.addLast(info)
            resolveNext()
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun watch(info: NsdServiceInfo) {
        val manager = nsd ?: return
        val name = info.serviceName.orEmpty()
        if (watchers.containsKey(name)) return
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                if (watchers[name] === this) watchers.remove(name)
            }

            override fun onServiceUpdated(updated: NsdServiceInfo) {
                if (watchers[name] === this) accept(name, updated, updated.hostAddresses)
            }

            override fun onServiceLost() {
                if (watchers[name] === this && found.remove(name) != null) publish()
            }

            override fun onServiceInfoCallbackUnregistered() = Unit
        }
        watchers[name] = callback
        runCatching { manager.registerServiceInfoCallback(info, mainExecutor, callback) }
            .onFailure { watchers.remove(name) }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun stopWatching(callback: Any) {
        nsd?.unregisterServiceInfoCallback(callback as NsdManager.ServiceInfoCallback)
    }

    @Suppress("DEPRECATION") // resolveService and NsdServiceInfo.host are the only API before 34.
    private fun resolveNext() {
        val manager = nsd ?: return
        if (resolving) return
        val next = resolveQueue.removeFirstOrNull() ?: return
        val browse = discovery
        resolving = true
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = onMain {
                resolving = false
                resolveNext()
            }

            override fun onServiceResolved(info: NsdServiceInfo) = onMain {
                resolving = false
                if (discovery === browse && browse != null) {
                    accept(info.serviceName.orEmpty(), info, listOfNotNull(info.host))
                }
                resolveNext()
            }
        }
        runCatching { manager.resolveService(next, listener) }.onFailure {
            resolving = false
            resolveNext()
        }
    }

    private fun accept(serviceName: String, info: NsdServiceInfo, addresses: List<InetAddress>) {
        val game = toNearbyGame(serviceName, info.port, addresses, info.attributes.orEmpty())
        if (game == null) {
            if (found.remove(serviceName) != null) publish()
            return
        }
        found[serviceName] = game
        publish()
    }

    private fun publish() {
        _nearby.value = found.values.sortedBy { it.hostName.lowercase() }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    companion object {
        const val SERVICE_PREFIX = "TravelingTrivia-"
        const val ATTR_CODE = "code"
        const val ATTR_HOST = "host"
        const val ATTR_PLAYERS = "players"
        const val ATTR_THEMES = "themes"
        const val ATTR_STATE = "state"

        /** The host's IPv4 addresses, comma-separated, all on the advertised port. Absent from older hosts. */
        const val ATTR_ADDRESSES = "addrs"
        const val MAX_ADDRESSES = 4
        const val STATE_LOBBY = "lobby"
        const val STATE_PLAYING = "playing"

        /** Turns a resolved service into a list row; null when it lacks an address or a room code. */
        fun toNearbyGame(
            serviceName: String,
            port: Int,
            addresses: List<InetAddress>,
            attributes: Map<String, ByteArray?>,
        ): NearbyGame? {
            fun text(key: String) = attributes[key]?.toString(Charsets.UTF_8).orEmpty()
            val code = text(ATTR_CODE).ifEmpty { serviceName.removePrefix(SERVICE_PREFIX).take(4) }
            // IPv4 first: an IPv6 link-local address needs a scope id that does not survive being typed or shared.
            // One IPv6 address is enough: a phone often has several, and every dead one costs the player seconds.
            val resolved = (addresses.filter { it is Inet4Address }.take(MAX_ADDRESSES) + listOfNotNull(addresses.firstOrNull { it !is Inet4Address && !it.isLinkLocalAddress }))
                .ifEmpty { addresses.take(1) }
                .mapNotNull { it.hostAddress?.takeIf(String::isNotBlank) }
            if (resolved.isEmpty() || code.length != 4 || port <= 0) return null
            val all = (resolved + decodeAddresses(text(ATTR_ADDRESSES))).distinct().map { if (':' in it) "[$it]:$port" else "$it:$port" }
            return NearbyGame(
                serviceName = serviceName,
                hostName = text(ATTR_HOST).ifEmpty { "Someone" },
                roomCode = code.uppercase(),
                address = all.first(),
                otherAddresses = all.drop(1),
                players = text(ATTR_PLAYERS).toIntOrNull() ?: 1,
                themes = text(ATTR_THEMES),
                inGame = text(ATTR_STATE) == STATE_PLAYING,
            )
        }

        /** At most [MAX_ADDRESSES], which is far below the 255 bytes a TXT entry can hold. A Tailscale address always makes the cut. */
        fun encodeAddresses(addresses: List<LocalAddress>): String {
            val usable = addresses.filter { isUsableIpv4(it.address) }.distinctBy { it.address }
            val tailscale = usable.filter { it.kind == LocalAddress.Kind.TAILSCALE }.take(1)
            return ((usable - tailscale.toSet()).take(MAX_ADDRESSES - tailscale.size) + tailscale).joinToString(",") { it.address }
        }

        /** Never trusts what it reads: any device can advertise. */
        fun decodeAddresses(text: String): List<String> =
            text.split(',').map { it.trim() }.filter(::isUsableIpv4).distinct().take(MAX_ADDRESSES)

        private fun isUsableIpv4(text: String): Boolean {
            val parts = text.split('.')
            if (parts.size != 4 || parts.any { p -> p.length !in 1..3 || p.any { it !in '0'..'9' } || p != p.toInt().toString() || p.toInt() > 255 }) return false
            // Not "this network", loopback, multicast or broadcast.
            return parts[0].toInt().let { it != 0 && it != 127 && it < 224 }
        }

        /** Cuts a string so its UTF-8 form fits a DNS-SD TXT value without splitting a character. */
        fun String.truncateUtf8(maxBytes: Int): String {
            if (toByteArray(Charsets.UTF_8).size <= maxBytes) return this
            var end = length
            while (end > 0 && substring(0, end).toByteArray(Charsets.UTF_8).size > maxBytes - 3) end--
            if (end > 0 && Character.isHighSurrogate(this[end - 1])) end--
            return substring(0, end) + "…"
        }
    }
}
