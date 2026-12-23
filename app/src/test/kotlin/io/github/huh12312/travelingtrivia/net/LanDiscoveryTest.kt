package io.github.huh12312.travelingtrivia.net

import io.github.huh12312.travelingtrivia.net.LanDiscovery.Companion.truncateUtf8
import io.github.huh12312.travelingtrivia.core.net.LocalAddress
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LanDiscoveryTest {
    private fun attrs(vararg pairs: Pair<String, String>): Map<String, ByteArray?> =
        pairs.associate { it.first to it.second.toByteArray(Charsets.UTF_8) }

    private val v4 = InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 20))
    private val v6LinkLocal = InetAddress.getByName("fe80::1")

    @Test
    fun `a resolved service becomes a joinable row`() {
        val game = LanDiscovery.toNearbyGame(
            "TravelingTrivia-BRKQ", 47600, listOf(v6LinkLocal, v4),
            attrs("code" to "brkq", "host" to "Sam", "players" to "3", "themes" to "Pokémon, Disney", "state" to "lobby"),
        )
        assertNotNull(game)
        assertEquals("192.168.1.20:47600", game.address)
        assertEquals("BRKQ", game.roomCode)
        assertEquals("Sam", game.hostName)
        assertEquals(3, game.players)
        assertEquals("Pokémon, Disney", game.themes)
        assertEquals(false, game.inGame)
    }

    @Test
    fun `missing attributes fall back to the service name`() {
        val game = LanDiscovery.toNearbyGame("TravelingTrivia-ABCD", 5000, listOf(v4), emptyMap())
        assertNotNull(game)
        assertEquals("ABCD", game.roomCode)
        assertEquals(1, game.players)
    }

    @Test
    fun `an ipv6-only host is bracketed`() {
        val game = LanDiscovery.toNearbyGame("TravelingTrivia-ABCD", 47600, listOf(InetAddress.getByName("2001:db8::5")), attrs("code" to "ABCD"))
        assertEquals("[2001:db8:0:0:0:0:0:5]:47600", game?.address)
    }

    @Test
    fun `services without an address, port or code are ignored`() {
        assertNull(LanDiscovery.toNearbyGame("TravelingTrivia-ABCD", 47600, emptyList(), attrs("code" to "ABCD")))
        assertNull(LanDiscovery.toNearbyGame("TravelingTrivia-ABCD", 0, listOf(v4), attrs("code" to "ABCD")))
        assertNull(LanDiscovery.toNearbyGame("SomethingElse", 47600, listOf(v4), attrs("code" to "TOOLONG")))
    }

    private fun lan(ip: String) = LocalAddress(ip, LocalAddress.Kind.LAN, "wlan0")
    private val tailscale = LocalAddress("100.65.48.1", LocalAddress.Kind.TAILSCALE, "tun0")

    @Test
    fun `the host's other addresses come after the one that was found`() {
        val sent = LanDiscovery.encodeAddresses(listOf(lan("192.168.1.20"), lan("10.0.0.7"), tailscale))
        assertEquals("192.168.1.20,10.0.0.7,100.65.48.1", sent)
        val v6 = InetAddress.getByName("2001:db8::5")
        val game = LanDiscovery.toNearbyGame("TravelingTrivia-ABCD", 47601, listOf(v6LinkLocal, v6, v4), attrs("addrs" to sent))
        assertEquals("192.168.1.20:47601", game?.address)
        assertEquals(listOf("[2001:db8:0:0:0:0:0:5]:47601", "10.0.0.7:47601", "100.65.48.1:47601"), game?.otherAddresses)
    }

    @Test
    fun `an absent or garbled address list does no harm`() {
        fun others(vararg extra: Pair<String, String>) = LanDiscovery.toNearbyGame("TravelingTrivia-ABCD", 47600, listOf(v4), attrs(*extra))!!.otherAddresses
        assertEquals(emptyList(), others())
        assertEquals(emptyList(), LanDiscovery.toNearbyGame("TravelingTrivia-ABCD", 47600, listOf(v4), mapOf("addrs" to null))!!.otherAddresses)
        for (junk in listOf("", ",,,", "evil.example", "1.2.3", "1.2.3.4.5", "1.2.3.256", "01.2.3.4", "1.2.3.4:80", "127.0.0.1", "0.0.0.0", "224.0.0.251", "١.2.3.4", "\u0000\uFFFD")) {
            assertEquals(emptyList(), others("addrs" to junk), junk)
        }
        assertEquals(listOf("10.0.0.7:47600"), others("addrs" to "x, 10.0.0.7 ,10.0.0.7,,192.168.1.20"))
        assertEquals(LanDiscovery.MAX_ADDRESSES, others("addrs" to (1..200).joinToString(",") { "10.0.0.$it" }).size)
    }

    @Test
    fun `the address list stays within a TXT entry and keeps Tailscale`() {
        val sent = LanDiscovery.encodeAddresses((100..120).map { lan("192.168.100.$it") } + tailscale)
        assertEquals("192.168.100.100,192.168.100.101,192.168.100.102,100.65.48.1", sent)
        val longest = LanDiscovery.encodeAddresses((100..120).map { lan("192.168.100.$it") })
        assertTrue("addrs=$longest".toByteArray().size <= 255)
        assertEquals("", LanDiscovery.encodeAddresses(listOf(lan(""), lan("x".repeat(300)))))
    }

    @Test
    fun `long theme lists are cut on a character boundary`() {
        val text = "Pokémon, ".repeat(40)
        val cut = text.truncateUtf8(120)
        assertTrue(cut.toByteArray(Charsets.UTF_8).size <= 120)
        assertTrue(cut.endsWith("…"))
        assertEquals("short", "short".truncateUtf8(120))
    }
}
