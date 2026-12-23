package io.github.huh12312.travelingtrivia.core.net

import kotlinx.coroutines.CompletableDeferred

/** How a [RoomServer] tells its clients apart, for limits per client on top of the ones for everybody together. */
enum class ClientAddresses {
    /**
     * Not at all. Right for a server behind a tunnel or in a container, where everyone seems to come from the same
     * address and a limit per address would lock them all out together.
     */
    UNKNOWN,

    /** By the address of the connection. For a phone, which friends reach directly. */
    PEER,

    /** By the last entry of `X-Forwarded-For`, which is the one the proxy in front added. Only safe if there is no way around that proxy. */
    FORWARDED,
}

/** Room for [capacity] at once, and one more every [refillMs]. */
internal class TokenBucket(private val capacity: Double, private val refillMs: Double, private val clock: () -> Long) {
    private var tokens = capacity
    private var at = clock()

    private fun refill() {
        val now = clock()
        tokens = (tokens + (now - at) / refillMs).coerceAtMost(capacity)
        at = now
    }

    /** Takes a token, if need be one that is only due within [maxWaitMs]. Returns how long until it is there, or null if that is too long. */
    @Synchronized
    fun take(maxWaitMs: Long = 0): Long? {
        refill()
        val wait = if (tokens >= 1) 0L else Math.ceil((1 - tokens) * refillMs).toLong()
        if (wait > maxWaitMs) return null
        tokens -= 1
        return wait
    }

    @Synchronized
    fun giveBack() {
        refill()
        tokens = (tokens + 1).coerceAtMost(capacity)
    }

    @get:Synchronized
    val isFull: Boolean
        get() {
            refill()
            return tokens >= capacity
        }
}

/**
 * Who may open rooms, and how fast room codes may be tried.
 *
 * **Opening rooms** (shared servers only). A connection can open one room, with its first message. Everyone together can open
 * a burst of a tenth of [maxRooms], and then 6 per minute for every 100 rooms (but at least 5, and one per minute). Together
 * with the closing of rooms that nobody joins (`RoomServer.whyClose`) that keeps one client from filling a server of 20 rooms
 * or more just by asking. Closing a room does not give the turn back, or swapping old rooms for new ones would get round it.
 *
 * **Trying codes.** A wrong code ends the connection, so each costs one. Wrong codes are free for [FREE_MISSES], and after that
 * there is one turn every [MISS_REFILL_MS]: trying all 160,000 takes most of a day. From then on a right code has to wait its turn
 * as well, because an immediate answer would tell it apart from the wrong ones. Players who are coming back to their seat
 * never wait.
 *
 * Without [ClientAddresses] all this is for everybody together: someone who keeps at it can use up the turns, and
 * then newcomers are asked to try again later. Games that are on do not notice.
 */
internal class Admission(private val maxRooms: Int, private val clock: () -> Long) {
    private inner class Source {
        val rooms = TokenBucket(SOURCE_ROOMS.toDouble(), 60_000.0, clock)
        val misses = TokenBucket(SOURCE_MISSES.toDouble(), 5_000.0, clock)
        var open = 0
        val isIdle: Boolean get() = open == 0 && rooms.isFull && misses.isFull
    }

    /** By address. Guarded by itself. Least recently used first. */
    private val sources = LinkedHashMap<String, Source>(16, 0.75f, true)
    private val rooms = TokenBucket((maxRooms / 10).coerceIn(5, 50).toDouble(), 60_000.0 / (maxRooms * 0.06).coerceAtLeast(1.0), clock)
    private val misses = TokenBucket(FREE_MISSES.toDouble(), MISS_REFILL_MS.toDouble(), clock)

    private fun <T> withSource(address: String, block: (Source) -> T): T = synchronized(sources) {
        val source = sources.getOrPut(address) {
            if (sources.size >= MAX_SOURCES) sources.entries.firstOrNull { it.value.open == 0 }?.key?.let(sources::remove)
            Source()
        }
        block(source)
    }

    /** Something to take back once: a room that closed, or a code that was right after all. */
    class Turn(val waitMs: Long, private val undo: () -> Unit) {
        private var done = false

        @Synchronized
        fun giveBack() {
            if (!done) undo()
            done = true
        }
    }

    /** Null when no room may be opened right now. A phone's one room is always all right. */
    fun openRoom(address: String?): Turn? {
        if (maxRooms == 1) return Turn(0) {}
        if (address == null) {
            rooms.take() ?: return null
            return Turn(0) {}
        }
        return withSource(address) { source ->
            if (source.open >= SOURCE_ROOMS || source.rooms.take() == null) return@withSource null
            if (rooms.take() == null) {
                source.rooms.giveBack()
                return@withSource null
            }
            source.open++
            Turn(0) { synchronized(sources) { source.open-- } }
        }
    }

    /** Before looking up a code: wait for [Turn.waitMs] first, and give it back if there is such a room. Null means not now. */
    fun tryCode(address: String?): Turn? {
        val own = address?.let { withSource(it) { source -> source.misses.takeIf { m -> m.take() != null } } ?: return null }
        val wait = misses.take(MAX_WAIT_MS)
        if (wait == null) {
            own?.giveBack()
            return null
        }
        return Turn(wait) {
            own?.giveBack()
            misses.giveBack()
        }
    }

    fun forgetIdleSources() = synchronized(sources) { sources.values.removeAll { it.isIdle } }

    companion object {
        const val SOURCE_ROOMS = 5
        const val SOURCE_MISSES = 10
        const val FREE_MISSES = 30
        const val MISS_REFILL_MS = 500L

        /** Less than an app waits for its first answer, which is 4 seconds at the least. */
        const val MAX_WAIT_MS = 2_500L
        const val MAX_SOURCES = 10_000

        private val ipv4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

        /** [text] as one client's name for the limits, or null if it is not an address. One IPv6 customer has at least a /64. */
        fun clientName(text: String): String? {
            var address = text.trim().removePrefix("[").substringBefore(']').substringBefore('%')
            if (address.count { it == ':' } == 1) address = address.substringBefore(':')
            address = address.lowercase()
            address.removePrefix("::ffff:").let { if (ipv4.matches(it)) return it }
            if (':' !in address || address.any { it !in "0123456789abcdef:" }) return null
            val head = address.substringBefore("::").split(':').filter { it.isNotEmpty() }
            val tail = if ("::" in address) address.substringAfter("::").split(':').filter { it.isNotEmpty() } else emptyList()
            if (head.size + tail.size > 8) return null
            val groups = head + List(8 - head.size - tail.size) { "0" } + tail
            return groups.take(4).joinToString(":", postfix = "::/64") { it.trimStart('0').ifEmpty { "0" } }
        }
    }
}

/**
 * Connections that have not said yet what they want. An app does so at once, so when there are too many the one that has been
 * silent for longest has to go, rather than the newcomer: filling this up keeps nobody out.
 */
internal class WaitingRoom(private val capacity: Int, private val perAddress: Int) {
    class Visitor(val address: String?) {
        /** Completed when this one has to go. */
        val evicted = CompletableDeferred<Unit>()
    }

    private val visitors = LinkedHashSet<Visitor>()

    fun enter(address: String?): Visitor = synchronized(visitors) {
        val visitor = Visitor(address)
        visitors += visitor
        if (address != null) visitors.filter { it.address == address }.let { if (it.size > perAddress) evict(it.first()) }
        if (visitors.size > capacity) evict(visitors.first())
        visitor
    }

    private fun evict(visitor: Visitor) {
        visitors -= visitor
        visitor.evicted.complete(Unit)
    }

    fun leave(visitor: Visitor): Unit = synchronized(visitors) { visitors -= visitor }
}
