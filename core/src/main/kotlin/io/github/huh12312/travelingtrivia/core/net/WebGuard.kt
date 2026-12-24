package io.github.huh12312.travelingtrivia.core.net

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingNode

/**
 * Keeps web pages from elsewhere out. A page that someone in the house happens to open can make their browser connect to
 * any address on the local network, and a WebSocket is not subject to the same-origin policy, so it is up to the server to check.
 *
 * - **The game** (`/ws`) is for apps. Browsers always send `Origin` with a WebSocket and apps never do, so anything with one is refused.
 * - **The web player** (`/play/ws`) is the way in for browsers. It takes a connection only from the page that this server
 *   serves at `/play`, by the rules below, and then only as a guest of a room whose host has opened it to browsers
 *   (`RoomEngine.setWebPlay`).
 * - **The pages** (`/tv`, `/play`) may only be used from the address they were loaded from, and only under a name that cannot
 *   belong to a stranger. Otherwise a page at `evil.example` could change what its name resolves to and be "same-origin"
 *   with a phone (DNS rebinding). An IP address has no DNS, `*.ts.net` belongs to Tailscale, and local names are not on the
 *   internet. A server with a public name of its own has to be told it: [publicHosts].
 *
 * None of this stops a program that lies about its headers. It protects against browsers, which do not.
 */
internal class WebGuard(private val publicHosts: Set<String>, private val behindProxy: Boolean, private val log: (String) -> Unit) {
    private val reported = LinkedHashSet<String>()

    fun Route.appsOnly() = check { if (request.headers.contains(HttpHeaders.Origin)) "Only the app can connect here" else null }

    /** For the pages and what belongs to them. */
    fun Route.samePageOnly() = check {
        val host = host()
        val origins = request.headers.getAll(HttpHeaders.Origin).orEmpty()
        strangeHost(host) ?: when {
            host == null || origins.any { !isSame(it, host) } -> FOREIGN
            // Links from elsewhere are fine. Taking pieces of the page is not.
            request.headers["Sec-Fetch-Site"] in setOf("cross-site", "same-site") && request.headers["Sec-Fetch-Mode"] != "navigate" -> FOREIGN
            else -> null
        }
    }

    /**
     * For the connection a page plays over. On top of [samePageOnly] it has to say where it is from, as every browser does, and
     * other ports of the same machine do not count as the same page: something else may be running there.
     */
    fun Route.ownPageOnly() = check {
        val host = host()
        val origin = request.headers.getAll(HttpHeaders.Origin)?.singleOrNull()
        strangeHost(host) ?: if (host == null || origin == null || !isExactly(origin, host)) FOREIGN else null
    }

    private fun ApplicationCall.host(): Pair<String, String>? {
        // Set by the proxy that is in front, if it does not pass on Host.
        val forwarded = if (behindProxy) request.headers["X-Forwarded-Host"]?.substringAfterLast(',')?.trim() else null
        return hostAndPort(forwarded ?: request.headers[HttpHeaders.Host].orEmpty())
    }

    /** Why nothing should be served under the name [host], or null if it is a good one. */
    private fun strangeHost(host: Pair<String, String>?): String? = when {
        host == null -> "Unknown address"
        isOurs(host.first) -> null
        else -> {
            report(host.first)
            "This server does not know the address ${host.first}. If it is yours, start the server with PUBLIC_HOST=${host.first}"
        }
    }

    /** On the route and not by path, as there is more than one way to write a path. */
    private fun Route.check(refusal: ApplicationCall.() -> String?) = (this as RoutingNode).intercept(ApplicationCallPipeline.Plugins) {
        val reason = context.refusal() ?: return@intercept
        context.response.header("X-Content-Type-Options", "nosniff")
        context.respondText(reason, status = HttpStatusCode.Forbidden)
        finish()
    }

    private fun isSame(origin: String, host: Pair<String, String>): Boolean {
        val from = hostAndPort(origin.substringAfter("://", "")) ?: return false
        // A proxy may have changed Host to something of its own.
        return from == host || from.first in publicHosts
    }

    private fun isExactly(origin: String, host: Pair<String, String>): Boolean {
        val scheme = origin.substringBefore("://", "")
        if (scheme != "http" && scheme != "https") return false
        val from = hostAndPort(origin.substringAfter("://")) ?: return false
        // The same exception for a proxy that puts in a Host of its own, but not for just any port.
        return from == host || host.first !in publicHosts && from.first in publicHosts && from.second.isEmpty()
    }

    private fun isOurs(host: String): Boolean = host in publicHosts || isUnclaimable(host)

    private fun report(host: String) {
        val isNew = synchronized(reported) { reported.size < MAX_REPORTED && reported.add(host) }
        if (isNew) log("Refused to show a page under the unknown name $host. If it is this server's, set PUBLIC_HOST=$host")
    }

    companion object {
        private const val FOREIGN = "This page belongs to another site"
        private const val MAX_REPORTED = 20

        /** Reserved for local use, or on every router. */
        private val localSuffixes = listOf(".ts.net", ".localhost", ".local", ".lan", ".home", ".internal", ".home.arpa", ".localdomain")

        /** What an operator may write for a public name, URL included, as [isOurs] compares it. Null if it is none. */
        fun publicHost(text: String): String? = hostAndPort(text.trim().substringAfter("://").substringBefore('/'))?.first

        /** True for a host that nobody on the internet can make their own DNS name for. */
        fun isUnclaimable(host: String): Boolean = Net.isIpAddress(host) || '.' !in host || localSuffixes.any(host::endsWith)

        /** Lower case, without the port if it is a usual one: whether TLS ended before us does not show. */
        fun hostAndPort(text: String): Pair<String, String>? {
            val value = text.trim().lowercase()
            val portAt = value.lastIndexOf(':').takeIf { it > value.lastIndexOf(']') } ?: value.length
            val host = value.substring(0, portAt).removeSurrounding("[", "]").removeSuffix(".")
            val port = value.substring(portAt).removePrefix(":")
            if (host.isEmpty() || host.length > 253 || host.any { it !in 'a'..'z' && it !in '0'..'9' && it !in ".-_:" }) return null
            if (port.any { it !in '0'..'9' }) return null
            return host to if (port == "80" || port == "443") "" else port
        }
    }
}
