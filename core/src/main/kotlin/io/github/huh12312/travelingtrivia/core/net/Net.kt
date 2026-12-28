package io.github.huh12312.travelingtrivia.core.net

import java.net.Inet4Address
import java.net.NetworkInterface

/** An address of this device that a friend could type to join a game hosted here. */
data class LocalAddress(
    /** Dotted IPv4, e.g. `192.168.1.20`. */
    val address: String,
    val kind: Kind,
    /** e.g. `wlan0`, `tun0`. */
    val interfaceName: String,
) {
    enum class Kind {
        /** Reachable by devices on the same Wi-Fi / local network. */
        LAN,

        /** A Tailscale address (100.64.0.0/10): reachable by devices on the same tailnet, from anywhere. */
        TAILSCALE,
    }
}

/** Where a room server lives, parsed from whatever the player typed. */
data class Endpoint(
    /** Complete WebSocket URL, e.g. `ws://192.168.1.20:47600/ws`. */
    val url: String,
    val host: String,
    val port: Int,
    /** True for `wss`. */
    val secure: Boolean,
) {
    /** True if this goes over the internet without encryption, so that others on the way can read along and interfere. */
    val isExposed: Boolean get() = !secure && Net.isPublic(host)
}

object Net {
    const val DEFAULT_PORT = 47600

    /** Service type the host advertises over mDNS / Android NSD for same-Wi-Fi discovery. */
    const val NSD_SERVICE_TYPE = "_travtrivia._tcp."

    /**
     * What games are advertised and looked for as over Bluetooth (Nearby Connections). It is the package name of the first
     * edition of the app, and part of the protocol: editions with another package name use it too, or they would not find
     * each other. Never derive it from the running app.
     */
    const val NEARBY_SERVICE_ID = "io.github.huh12312.travelingtrivia"

    /** Path of the WebSocket endpoint on a room server. */
    const val WS_PATH = "/ws"

    /** Path of the page that shows a game on a TV; it takes the room code as `?code=`. */
    const val TV_PATH = "/tv"

    /** Path of the WebSocket endpoint that page listens to, with the same `?code=`. */
    const val TV_WS_PATH = "/tv/ws"

    /** Path of the page on which people without the app play; it takes the room code as `?code=`. */
    const val PLAY_PATH = "/play"

    /** Path of the WebSocket endpoint that page plays over. It speaks [Protocol], for guests only. */
    const val PLAY_WS_PATH = "/play/ws"

    private const val SECURE_PORT = 443
    private val hostPattern = Regex("^[A-Za-z0-9]([A-Za-z0-9._-]*[A-Za-z0-9])?$")
    private val ipv6Pattern = Regex("^[0-9A-Fa-f:.]+(%[A-Za-z0-9._-]+)?$")

    /**
     * Understands everything a player might reasonably type or paste:
     *
     * | input                        | connects to                           |
     * |------------------------------|---------------------------------------|
     * | `192.168.1.20`               | `ws://192.168.1.20:47600/ws`          |
     * | `192.168.1.20:5000`          | `ws://192.168.1.20:5000/ws`           |
     * | `phone.tailnet.ts.net`       | `ws://phone.tailnet.ts.net:47600/ws`  |
     * | `ws://host:5000`             | `ws://host:5000/ws`                   |
     * | `http://host`                | `ws://host:47600/ws`                  |
     * | `wss://host/path`            | `wss://host:443/path`                 |
     * | `https://host`               | `wss://host:443/ws`                   |
     * | `trivia.example.com`         | `wss://trivia.example.com:443/ws`     |
     * | `trivia.example.com:8443`    | `wss://trivia.example.com:8443/ws`    |
     * | `ws://trivia.example.com`    | `ws://trivia.example.com:47600/ws`    |
     * | `203.0.113.7`                | `ws://203.0.113.7:47600/ws`           |
     *
     * An address given as `wss` or `https` is only ever connected to with TLS. One without a scheme means plain `ws` on the
     * local network, over Tailscale (which encrypts by itself) and for a bare IP address, which cannot have a certificate.
     * A name on the internet without a scheme means `wss`: nobody should have to know to ask for encryption. A server behind a
     * forwarded port, without TLS, has to be given as `ws://`, and is then pointed out as such (see [Endpoint.isExposed]).
     * Port 443 of a public address always means `wss` unless told otherwise: nothing there would understand plain `ws`.
     *
     * Returns null when the text cannot be an address.
     */
    fun parseAddress(input: String): Endpoint? {
        var rest = input.trim()
        if (rest.isEmpty() || rest.any { it.isWhitespace() }) return null

        var secure = false
        val schemeEnd = rest.indexOf("://")
        if (schemeEnd >= 0) {
            secure = when (rest.substring(0, schemeEnd).lowercase()) {
                "ws", "http" -> false
                "wss", "https" -> true
                else -> return null
            }
            rest = rest.substring(schemeEnd + 3)
        }

        val pathStart = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val authority = if (pathStart >= 0) rest.substring(0, pathStart) else rest
        var path = if (pathStart >= 0) rest.substring(pathStart).substringBefore('#') else ""
        if (path.isEmpty() || path == "/") path = WS_PATH
        if (path.startsWith("?")) path = WS_PATH + path
        if ('@' in authority) return null

        val host: String
        val portText: String?
        when {
            authority.startsWith("[") -> {
                val close = authority.indexOf(']')
                if (close < 0) return null
                host = authority.substring(1, close)
                val after = authority.substring(close + 1)
                portText = when {
                    after.isEmpty() -> null
                    after.startsWith(":") -> after.substring(1)
                    else -> return null
                }
                if (!ipv6Pattern.matches(host) || ':' !in host) return null
            }
            authority.count { it == ':' } > 1 -> {
                // A bare IPv6 address; a port can only be given with the [..]:port form.
                host = authority
                portText = null
                if (!ipv6Pattern.matches(host)) return null
            }
            else -> {
                host = authority.substringBefore(':')
                portText = if (':' in authority) authority.substringAfter(':') else null
                if (!hostPattern.matches(host)) return null
            }
        }

        if (schemeEnd < 0 && isPublic(host) && !isIpAddress(host)) secure = true
        val port = when (portText) {
            null -> if (secure) SECURE_PORT else DEFAULT_PORT
            else -> portText.toIntOrNull()?.takeIf { portText.length <= 5 && it in 1..65535 } ?: return null
        }
        if (schemeEnd < 0 && port == SECURE_PORT && isPublic(host)) secure = true
        val urlHost = if (':' in host) "[$host]" else host.lowercase()
        val scheme = if (secure) "wss" else "ws"
        return Endpoint(url = "$scheme://$urlHost:$port$path", host = host.lowercase(), port = port, secure = secure)
    }

    /** True if [input] names no scheme and is connected to with TLS all the same, which is worth telling whoever typed it. */
    fun isEncryptedByDefault(input: String): Boolean = "://" !in input && parseAddress(input)?.secure == true

    private val ipv4Pattern = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})""")

    private fun ipv4(host: String): List<Int>? =
        ipv4Pattern.matchEntire(host)?.groupValues?.drop(1)?.map { it.toInt() }?.takeIf { parts -> parts.all { it <= 255 } }

    internal fun isIpAddress(host: String): Boolean = ipv4(host) != null || ':' in host

    internal fun isLoopback(address: String): Boolean =
        ipv4(address.removePrefix("::ffff:"))?.first() == 127 || address.substringBefore('%') in setOf("::1", "0:0:0:0:0:0:0:1") || address == "localhost"

    /**
     * True for a host out on the internet: not a private, loopback, link-local or Tailscale address, nor a name that only means
     * something locally. A `*.ts.net` name counts as Tailscale, which encrypts by itself.
     */
    internal fun isPublic(host: String): Boolean {
        val name = host.lowercase().removeSuffix(".").removePrefix("::ffff:")
        ipv4(name)?.let { (a, b) ->
            return !(a == 0 || a == 10 || a == 127 || a == 192 && b == 168 || a == 172 && b in 16..31 || a == 169 && b == 254 || a == 100 && b in 64..127)
        }
        // fc00::/7 is private and fe80::/10 link-local.
        if (':' in name) return !isLoopback(name) && !Regex("^(f[cd][0-9a-f]{2}|fe[89ab][0-9a-f]):.*").matches(name)
        return !WebGuard.isUnclaimable(name)
    }

    /**
     * The page to open in a TV's browser for room [roomCode], e.g. `http://192.168.1.20:47600/tv?code=BCDF`.
     *
     * @param address where the room server is, as in [parseAddress]; null comes back if it is not an address
     */
    fun tvUrl(address: String, roomCode: String): String? = parseAddress(address)?.let { tvUrl(it, roomCode) }

    fun tvUrl(endpoint: Endpoint, roomCode: String): String = pageUrl(endpoint, TV_PATH, roomCode)

    /**
     * The page to play in a browser in room [roomCode], e.g. `http://192.168.1.20:47600/play?code=BCDF`.
     *
     * @param address where the room server is, as in [parseAddress]; null comes back if it is not an address
     */
    fun playUrl(address: String, roomCode: String): String? = parseAddress(address)?.let { pageUrl(it, PLAY_PATH, roomCode) }

    private fun pageUrl(endpoint: Endpoint, page: String, roomCode: String): String {
        val (scheme, usualPort) = if (endpoint.secure) "https" to SECURE_PORT else "http" to 80
        val host = if (':' in endpoint.host) "[${endpoint.host}]" else endpoint.host
        val port = if (endpoint.port == usualPort) "" else ":${endpoint.port}"
        // A proxy may serve the room server under a path of its own.
        val path = endpoint.url.substringAfter("://").substringAfter('/', "").substringBefore('?')
        val base = if ("/$path".endsWith(WS_PATH)) "/$path".removeSuffix(WS_PATH) else ""
        return "$scheme://$host$port$base$page?code=${roomCode.trim().uppercase()}"
    }

    /** The shortest text that [parseAddress] turns back into [endpoint], for people to type. */
    internal fun typedAddress(endpoint: Endpoint): String {
        val host = if (':' in endpoint.host) "[${endpoint.host}]" else endpoint.host
        if (endpoint.secure) return if (endpoint.port == SECURE_PORT) "https://$host" else "https://$host:${endpoint.port}"
        val plain = if (endpoint.port == DEFAULT_PORT) host else "$host:${endpoint.port}"
        // Without the scheme these would mean an encrypted connection.
        val needsScheme = isPublic(endpoint.host) && (!isIpAddress(endpoint.host) || endpoint.port == SECURE_PORT)
        return if (needsScheme) "ws://$plain" else plain
    }

    /**
     * This device's non-loopback IPv4 addresses, for a "share this address" line in the lobby.
     * LAN addresses come first (private ranges before anything else), then Tailscale. Mobile-data
     * addresses are left out: nobody else can connect to them.
     * Never throws; returns an empty list when the network cannot be inspected.
     */
    fun localAddresses(): List<LocalAddress> {
        val found = mutableListOf<Pair<String, Inet4Address>>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (nif in interfaces) {
                val usable = try {
                    nif.isUp && !nif.isLoopback
                } catch (_: Exception) {
                    false
                }
                if (!usable) continue
                for (address in nif.inetAddresses) if (address is Inet4Address) found += nif.name.orEmpty() to address
            }
        } catch (_: Exception) {
            // SocketException or a security restriction: report what was found so far.
        }
        return shareable(found)
    }

    /** Picks, labels and orders the addresses worth sharing from (interface name, address) pairs. */
    internal fun shareable(found: List<Pair<String, Inet4Address>>): List<LocalAddress> = found
        .filter { (name, ip) -> !ip.isLoopbackAddress && !ip.isLinkLocalAddress && !isMobileData(name) }
        .map { (name, ip) ->
            // 100.64.0.0/10 is Tailscale's range. Mobile carriers use it too, but those are gone by now.
            val bytes = ip.address
            val tailscale = (bytes[0].toInt() and 0xFF) == 100 && (bytes[1].toInt() and 0xC0) == 64
            val rank = if (tailscale) 2 else if (ip.isSiteLocalAddress) 0 else 1
            LocalAddress(ip.hostAddress.orEmpty(), if (tailscale) LocalAddress.Kind.TAILSCALE else LocalAddress.Kind.LAN, name) to rank
        }
        .sortedBy { it.second }.map { it.first }.distinctBy { it.address }

    /** Modem interfaces as the various chipset makers name them, including wrapped ones such as `v4-rmnet_data0`. */
    private fun isMobileData(interfaceName: String): Boolean = mobileData.containsMatchIn(interfaceName.lowercase())

    private val mobileData = Regex("rmnet|cc[a-z0-9]?mni|^(v4-)?(pdp|wwan|radio|seth_)|^clat")
}
