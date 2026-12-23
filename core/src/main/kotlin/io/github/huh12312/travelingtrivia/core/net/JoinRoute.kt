package io.github.huh12312.travelingtrivia.core.net

/** One way to reach a room. A game may be reachable in several; see `Sessions.join`. */
sealed interface JoinRoute {
    /** Over the network, to anything [Net.parseAddress] accepts. */
    data class Address(val address: String) : JoinRoute

    /**
     * Over links from [connect], such as Bluetooth. See the matching [RemoteGameSession] constructor for its duties.
     *
     * @param timeoutMs longest wait for a link to open, and then for the server's first reply
     */
    class Link(val timeoutMs: Long, val connect: suspend () -> MessageLink) : JoinRoute

    companion object {
        /** For an address when there is something else to try after it. */
        const val ADDRESS_TIMEOUT_MS = 4_000L

        /** Short waits per address if there are several routes, and time to go through all of them again after a drop. */
        fun timings(routes: List<JoinRoute>): RemoteGameSession.Timings {
            val usual = RemoteGameSession.Timings()
            if (routes.size == 1 && routes[0] is Address) return usual
            val once = routes.sumOf { if (it is Link) it.timeoutMs else ADDRESS_TIMEOUT_MS }
            return usual.copy(connectTimeoutMs = ADDRESS_TIMEOUT_MS, reconnectWindowMs = maxOf(usual.reconnectWindowMs, 2 * once + 10_000))
        }
    }
}
