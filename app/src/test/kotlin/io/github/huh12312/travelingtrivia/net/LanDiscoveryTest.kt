package io.github.huh12312.travelingtrivia.net

import io.github.huh12312.travelingtrivia.net.LanDiscovery.Companion.truncateUtf8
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

    @Test
    fun `long theme lists are cut on a character boundary`() {
        val text = "Pokémon, ".repeat(40)
        val cut = text.truncateUtf8(120)
        assertTrue(cut.toByteArray(Charsets.UTF_8).size <= 120)
        assertTrue(cut.endsWith("…"))
        assertEquals("short", "short".truncateUtf8(120))
    }
}
