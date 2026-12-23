package io.github.huh12312.travelingtrivia.net.nearby

import io.github.huh12312.travelingtrivia.core.net.JoinRoute
import io.github.huh12312.travelingtrivia.net.NearbyGame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NearbyRulesTest {
    private fun roundTrip(name: String) = NearbyAdvert.decode(NearbyAdvert("BCDF", name).encode())!!.hostName

    @Test
    fun `names survive the trip`() {
        listOf("Sam", "Zoë", "太郎", "🦊 Foxy 🦊", "a|b;c=d", "O'Neil \"X\"").forEach { assertEquals(it, roundTrip(it)) }
        assertEquals("BCDF", NearbyAdvert.decode(NearbyAdvert("BCDF", "Sam").encode())!!.roomCode)
    }

    @Test
    fun `odd names are made presentable`() {
        assertEquals("Someone", roundTrip(""))
        assertEquals("Someone", roundTrip(" \n\t "))
        assertEquals("two lines", roundTrip("two\nlines"))
        assertEquals("abc", roundTrip("\u202Eabc"))
    }

    @Test
    fun `long names are cut between characters, within the limit`() {
        assertEquals("x".repeat(24), roundTrip("x".repeat(500)))
        val foxes = roundTrip("🦊".repeat(50))
        assertEquals("🦊".repeat(12), foxes)
        val wide = NearbyAdvert("BCDF", "太".repeat(50)).encode()
        assertTrue(wide.size <= 5 + NearbyAdvert.MAX_NAME_BYTES)
        assertEquals("太".repeat(21), NearbyAdvert.decode(wide)!!.hostName)
    }

    @Test
    fun `anything else advertised is ignored`() {
        assertNull(NearbyAdvert.decode(byteArrayOf()))
        assertNull(NearbyAdvert.decode(byteArrayOf(1, 65, 65)))
        assertNull(NearbyAdvert.decode(byteArrayOf(2) + "BCDFSam".encodeToByteArray()))
        assertNull(NearbyAdvert.decode(byteArrayOf(1) + "b/../Sam".encodeToByteArray()))
        assertNotNull(NearbyAdvert.decode(byteArrayOf(1) + "BCDF".encodeToByteArray() + ByteArray(5000) { -1 }))
    }

    @Test
    fun `a room found both ways is listed once, with both ways in`() {
        val wifi = NearbyGame("s", "Sam", "BCDF", "192.168.1.2:47600", 3, "Disney", false)
        val merged = mergeGames(listOf(wifi), listOf(NearbyAdvert("BCDF", "Sam"), NearbyAdvert("GHJK", "Alex"), NearbyAdvert("GHJK", "Alex")))
        assertEquals(listOf("Alex", "Sam"), merged.map { it.hostName })
        assertEquals(wifi.copy(bluetooth = true), merged[1])
        assertFalse(merged[1].bluetoothOnly)
        assertEquals(listOf("192.168.1.2:47600", "bluetooth"), merged[1].routeNames())
        assertTrue(merged[0].bluetoothOnly)
        assertEquals(listOf("bluetooth"), merged[0].routeNames())
        assertEquals(listOf(wifi), mergeGames(listOf(wifi), emptyList()))
        assertEquals("GHJK", merged[0].roomCode)
    }

    private fun NearbyGame.routeNames() = routes(25_000) { error("not opened") }.map { if (it is JoinRoute.Address) it.address else "bluetooth" }

    @Test
    fun `routes are tried in order and never twice, Bluetooth last`() {
        val game = NearbyGame("s", "Sam", "BCDF", "a:1", 3, "Disney", false, bluetooth = true, otherAddresses = listOf("b:1", "a:1", "c:1", "b:1"))
        assertEquals(listOf("a:1", "b:1", "c:1", "bluetooth"), game.routeNames())
        assertEquals(listOf("a:1", "b:1", "c:1"), game.copy(bluetooth = false).routeNames())
        assertEquals(25_000, (game.routes(25_000) { error("not opened") }.last() as JoinRoute.Link).timeoutMs)
    }

    @Test
    fun `permissions by Android version`() {
        fun names(sdk: Int) = NearbyPermissions.required(sdk).map { it.substringAfterLast('.') }.toSet()
        val bluetooth = setOf("BLUETOOTH_ADVERTISE", "BLUETOOTH_CONNECT", "BLUETOOTH_SCAN")
        val location = setOf("ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION")
        for (sdk in 26..28) assertEquals(setOf("ACCESS_COARSE_LOCATION"), names(sdk), "API $sdk")
        for (sdk in 29..30) assertEquals(location, names(sdk), "API $sdk")
        for (sdk in 31..32) assertEquals(location + bluetooth, names(sdk), "API $sdk")
        for (sdk in 33..36) assertEquals(bluetooth + "NEARBY_WIFI_DEVICES", names(sdk), "API $sdk")
        assertEquals((26..32).toList(), (26..36).filter(NearbyPermissions::asksForLocation))
    }

    @Test
    fun `the first thing in the way is reported`() {
        fun check(sdk: Int = 34, available: Boolean = true, granted: Boolean = true, bluetooth: Boolean = true, location: Boolean = true) =
            NearbyPermissions.readiness(sdk, available, granted, bluetooth, location)
        assertEquals(NearbyReadiness.READY, check())
        assertEquals(NearbyReadiness.UNAVAILABLE, check(available = false, granted = false))
        assertEquals(NearbyReadiness.NEEDS_PERMISSION, check(granted = false, bluetooth = false))
        assertEquals(NearbyReadiness.BLUETOOTH_OFF, check(bluetooth = false))
        assertEquals(NearbyReadiness.READY, check(sdk = 31, location = false))
        assertEquals(NearbyReadiness.LOCATION_OFF, check(sdk = 30, location = false))
    }
}
