package io.github.huh12312.travelingtrivia.net.nearby

import io.github.huh12312.travelingtrivia.core.net.RemoteGameSession
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.SessionState
import io.github.huh12312.travelingtrivia.core.session.Sessions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class BluetoothPlayTest {
    private suspend fun GameSession.room(what: (RoomSnapshot) -> Boolean) =
        withTimeout(20_000) { state.first { it is SessionState.Active && what(it.room) } as SessionState.Active }.room

    /** The real game server and client, with only the radio made up. */
    @Test
    fun `a whole visit - join next to a Wi-Fi guest, drop, come back, hear the goodbye`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val air = FakeAir()
            val guestRadio = air.device("guest")
            val host = NearbyHost(air.device("host"), scope, maxGuests = 7)
            val guest = NearbyGuest(guestRadio, scope)

            val hosted = Sessions.host(scope, "Sam", "host-id", port = 48_731)
            host.open(HostRoom(NearbyAdvert(hosted.roomCode, "Sam"), hosted::attach))
            val wifi = Sessions.join(scope, "127.0.0.1:${hosted.port}", hosted.roomCode, "Wendy", "wifi-id")
            val joined = Sessions.join(
                scope,
                { guest.connect(hosted.roomCode) },
                hosted.roomCode,
                "Blue",
                "bt-id",
                RemoteGameSession.Timings(connectTimeoutMs = 10_000, reconnectWindowMs = 20_000),
            )
            assertEquals(setOf("Sam", "Wendy", "Blue"), joined.room { it.players.size == 3 }.players.map { it.name }.toSet())
            wifi.room { it.players.size == 3 }

            guestRadio.drop()
            joined.room { it.you?.connected == false }
            joined.room { it.you?.connected == true }
            hosted.session.room { r -> r.players.size == 3 && r.players.all { it.connected } }

            hosted.close()
            host.finish()
            val end = withTimeout(10_000) { joined.state.first { it is SessionState.Closed } as SessionState.Closed }
            assertEquals("The host ended the game", end.message)
            withTimeout(10_000) { host.awaitIdle() }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `lets guests in only while switched on and possible, and lingers when the room closes`() = runTest {
        val radio = ScriptedRadio()
        val readiness = MutableStateFlow(NearbyReadiness.READY)
        val switch = MutableStateFlow(false)
        val play = BluetoothPlay(radio, readiness, {}, switch, { switch.value = it }, backgroundScope)
        play.roomOpened(HostRoom(NearbyAdvert("BCDF", "Sam")) { })
        runCurrent()
        assertNull(radio.advertised)
        play.setEnabled(true)
        runCurrent()
        assertNotNull(radio.advertised)
        readiness.value = NearbyReadiness.BLUETOOTH_OFF
        runCurrent()
        assertNull(radio.advertised)
        readiness.value = NearbyReadiness.READY
        runCurrent()
        assertNotNull(radio.advertised)
        play.roomClosed()
        play.guest.startBrowsing()
        advanceTimeBy(5_000)
        assertNotNull(radio.advertised)
        assertNull(radio.discovery)
        advanceTimeBy(1_100)
        assertNull(radio.advertised)
        assertNotNull(radio.discovery)
    }
}
