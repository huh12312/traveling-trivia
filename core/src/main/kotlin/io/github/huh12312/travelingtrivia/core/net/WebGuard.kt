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
 * - **The TV page** may only be used from the address it was loaded from, and only under a name that cannot belong to a
 *   stranger. Otherwise a page at `evil.example` could change what its name resolves to and be "same-origin" with a phone
 *   (DNS rebinding). An IP address has no DNS, `*.ts.net` belongs to Tailscale, and local names are not on the internet.
 *   A server with a public name of its own has to be told it: [publicHosts].
 *
 * None of this stops a program that lies about its headers. It protects against browsers, which do not.
 */
internal class WebGuard(private val publicHosts: Set<String>, private val behindProxy: Boolean, private val log: (String) -> Unit) {
    private val reported = LinkedHashSet<String>()

    fun Route.appsOnly() = check { if (request.headers.contains(HttpHeaders.Origin)) "Only the app can connect here" else null }

    fun Route.samePageOnly() = check {
        // Set by the proxy that is in front, if it does not pass on Host.
        val forwarded = if (behindProxy) request.headers["X-Forwarded-Host"]?.substringAfterLast(',')?.trim() else null
        val host = hostAndPort(forwarded ?: request.headers[HttpHeaders.Host].orEmpty())
        val origins = request.headers.getAll(HttpHeaders.Origin).orEmpty()
        when {
            host == null -> "Unknown address"
            !isOurs(host.first) -> {
                report(host.first)
                "This server does not know the address ${host.first}. If it is yours, start the server with PUBLIC_HOST=${host.first}"
            }
            origins.any { !isSame(it, host) } -> "This page belongs to another site"
            // Links from elsewhere are fine. Taking pieces of the page is not.
            request.headers["Sec-Fetch-Site"] in setOf("cross-site", "same-site") && request.headers["Sec-Fetch-Mode"] != "navigate" ->
                "This page belongs to another site"
            else -> null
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

    private fun isOurs(host: String): Boolean = host in publicHosts || isUnclaimable(host)

    private fun report(host: String) {
        val isNew = synchronized(reported) { reported.size < MAX_REPORTED && reported.add(host) }
        if (isNew) log("Refused to show the TV page under the unknown name $host. If it is this server's, set PUBLIC_HOST=$host")
    }

    companion object {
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
