package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.SessionState
import kotlinx.coroutines.flow.first
import java.net.Inet4Address
import java.net.InetAddress
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class NetTest {
    @Test
    fun `addresses a player might type are understood`() {
        val cases = listOf(
            "192.168.1.20" to "ws://192.168.1.20:47600/ws",
            "  192.168.1.20  " to "ws://192.168.1.20:47600/ws",
            "192.168.1.20:47600" to "ws://192.168.1.20:47600/ws",
            "192.168.1.20:5000" to "ws://192.168.1.20:5000/ws",
            "100.101.102.103" to "ws://100.101.102.103:47600/ws",
            "phone.tailnet.ts.net" to "ws://phone.tailnet.ts.net:47600/ws",
            "Phone.Tailnet.TS.net" to "ws://phone.tailnet.ts.net:47600/ws",
            "my-pc" to "ws://my-pc:47600/ws",
            "my-pc:8080/" to "ws://my-pc:8080/ws",
            "ws://host:1234" to "ws://host:1234/ws",
            "ws://host" to "ws://host:47600/ws",
            "ws://host/" to "ws://host:47600/ws",
            "WS://host:1234/ws" to "ws://host:1234/ws",
            "wss://host/path" to "wss://host:443/path",
            "wss://host" to "wss://host:443/ws",
            "wss://host:8443/trivia/ws" to "wss://host:8443/trivia/ws",
            "http://host" to "ws://host:47600/ws",
            "http://host:8080" to "ws://host:8080/ws",
            "https://host" to "wss://host:443/ws",
            "https://phone.tailnet.ts.net/" to "wss://phone.tailnet.ts.net:443/ws",
            "https://host/game?x=1#frag" to "wss://host:443/game?x=1",
            "[fe80::1]:5000" to "ws://[fe80::1]:5000/ws",
            "fd7a:115c:a1e0::1" to "ws://[fd7a:115c:a1e0::1]:47600/ws",
            "ws://[::1]" to "ws://[::1]:47600/ws",
            "trivia.example.com" to "wss://trivia.example.com:443/ws",
            "Trivia.Example.com/" to "wss://trivia.example.com:443/ws",
            "trivia.example.com:8443" to "wss://trivia.example.com:8443/ws",
            "trivia.example.com:47600" to "wss://trivia.example.com:47600/ws",
            "ws://trivia.example.com" to "ws://trivia.example.com:47600/ws",
            "http://trivia.example.com:5000" to "ws://trivia.example.com:5000/ws",
            "203.0.113.7" to "ws://203.0.113.7:47600/ws",
            "203.0.113.7:5000" to "ws://203.0.113.7:5000/ws",
        )
        val wrong = cases.filter { (input, expected) -> Net.parseAddress(input)?.url != expected }
        if (wrong.isNotEmpty()) fail(wrong.joinToString("\n") { (i, e) -> "'$i' -> ${Net.parseAddress(i)?.url}, expected $e" })
    }

    @Test
    fun `an address on the internet without encryption is recognised as such`() {
        val exposed = listOf(
            "ws://trivia.example.com", "ws://trivia.example.com:5000", "http://trivia.example.com", "ws://trivia.example.com:443", "8.8.4.4", "172.32.0.1",
            "100.128.0.1", "192.169.1.1", "2001:db8::1", "::ffff:8.8.4.4", "ws://ts.net.example.com",
        )
        val fine = listOf(
            "trivia.example.com", "trivia.example.com:5000", "ts.net.example.com",
            "https://trivia.example.com", "wss://8.8.4.4", "192.168.1.20", "10.1.2.3", "172.16.0.9", "172.31.255.1", "127.0.0.1", "169.254.3.3", "100.64.0.1",
            "100.127.1.1", "phone.tailnet.ts.net", "my-pc", "my-pc.local", "localhost", "::1", "fe80::1", "fd7a:115c:a1e0::1", "::ffff:192.168.1.20",
        )
        assertEquals(exposed, (exposed + fine).filter { Net.parseAddress(it)!!.isExposed })
    }

    @Test
    fun `the usual port for encryption means encryption, but only on the internet and unless told otherwise`() {
        assertEquals("wss://trivia.example.com:443/ws", Net.parseAddress("trivia.example.com:443")?.url)
        assertEquals("ws://trivia.example.com:443/ws", Net.parseAddress("ws://trivia.example.com:443")?.url)
        assertEquals("ws://192.168.1.20:443/ws", Net.parseAddress("192.168.1.20:443")?.url)
        assertEquals("wss://8.8.4.4:443/ws", Net.parseAddress("8.8.4.4:443")?.url)
    }

    @Test
    fun `a name on the internet means encryption unless told otherwise, and an address for typing says which`() {
        assertEquals("wss://trivia.example.com:443/ws", Net.parseAddress("trivia.example.com")?.url)
        assertEquals("wss://trivia.example.com:5000/ws", Net.parseAddress("trivia.example.com:5000")?.url)
        // A forwarded port without TLS still works, for those who say so.
        assertEquals("ws://trivia.example.com:5000/ws", Net.parseAddress("ws://trivia.example.com:5000")?.url)
        // Local names, Tailscale and bare IP addresses are as before.
        for (plain in listOf("my-pc", "my-pc.local", "phone.tailnet.ts.net", "192.168.1.20", "8.8.4.4", "2001:db8::1")) {
            assertEquals(false, Net.parseAddress(plain)!!.secure, plain)
        }
        assertEquals(
            listOf("trivia.example.com", "trivia.example.com:5000", "8.8.4.4:443"),
            listOf("trivia.example.com", "trivia.example.com:5000", "8.8.4.4:443", "https://trivia.example.com", "ws://trivia.example.com", "8.8.4.4", "my-pc", "not an address")
                .filter(Net::isEncryptedByDefault),
        )
        val typed = listOf(
            "ws://trivia.example.com", "ws://trivia.example.com:5000", "https://trivia.example.com", "https://trivia.example.com:8443",
            "ws://8.8.4.4:443", "8.8.4.4", "8.8.4.4:5000", "my-pc", "phone.tailnet.ts.net", "192.168.1.20:5000",
        )
        for (address in typed) {
            val endpoint = Net.parseAddress(address)!!
            assertEquals(address, Net.typedAddress(endpoint), address)
            assertEquals(endpoint, Net.parseAddress(Net.typedAddress(endpoint)), address)
        }
    }

    @Test
    fun `nothing is ever sent unencrypted to an address that asks for encryption`() {
        java.net.ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { listener ->
            val firstBytes = java.util.concurrent.CopyOnWriteArrayList<Int>()
            kotlin.concurrent.thread(isDaemon = true) {
                try {
                    while (true) listener.accept().use { firstBytes += it.getInputStream().read() }
                } catch (_: java.io.IOException) {
                    // The listener is closed.
                }
            }
            val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
            val session = RemoteGameSession(scope, Net.parseAddress("https://127.0.0.1:${listener.localPort}"), "BCDF", "Ann", "ann")
            val end = kotlinx.coroutines.runBlocking { session.state.first { it is SessionState.Closed } as SessionState.Closed }
            assertTrue("Couldn't reach" in end.message.orEmpty())
            assertTrue(firstBytes.isNotEmpty() && firstBytes.all { it == 0x16 }, "expected only TLS handshakes, got $firstBytes")
        }
    }

    @Test
    fun `things that are not addresses are rejected`() {
        val bad = listOf(
            "", "   ", "not an address", "ftp://host", "host:", "host:0", "host:70000", "host:port", "host:123456",
            "://host", "ws://", "user@host", "ws://user:pw@host", "-host", "host..", "[fe80::1", "[fe80::1]x", "héllo", "a b:80",
        )
        val accepted = bad.filter { Net.parseAddress(it) != null }
        assertEquals(emptyList(), accepted)
    }

    @Test
    fun `endpoint reports host, port and security`() {
        assertEquals(Endpoint("wss://example.ts.net:443/ws", "example.ts.net", 443, secure = true), Net.parseAddress("https://Example.ts.net"))
        assertEquals(Endpoint("ws://10.0.0.5:47600/ws", "10.0.0.5", 47600, secure = false), Net.parseAddress("10.0.0.5"))
    }

    @Test
    fun `constants the app relies on`() {
        assertEquals(47600, Net.DEFAULT_PORT)
        assertEquals("_travtrivia._tcp.", Net.NSD_SERVICE_TYPE)
        // What every version so far has used: another one would split players into two groups that cannot see each other.
        assertEquals("io.github.huh12312.travelingtrivia", Net.NEARBY_SERVICE_ID)
    }

    @Test
    fun `local addresses are usable ipv4 addresses`() {
        val ipv4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
        for (local in Net.localAddresses()) {
            assertTrue(ipv4.matches(local.address), local.address)
            assertTrue(!local.address.startsWith("127."))
            val octets = local.address.split('.').map { it.toInt() }
            val inTailscaleRange = octets[0] == 100 && octets[1] in 64..127
            assertEquals(inTailscaleRange, local.kind == LocalAddress.Kind.TAILSCALE, local.toString())
        }
    }

    @Test
    fun `mobile data addresses are not offered to friends`() {
        fun ip(text: String) = InetAddress.getByName(text) as Inet4Address
        val found = listOf(
            "rmnet_data0" to ip("10.20.30.40"), "rmnet1" to ip("100.70.1.2"), "r_rmnet_data0" to ip("10.1.1.1"),
            "v4-rmnet_data2" to ip("192.0.0.4"), "ccmni0" to ip("10.2.2.2"), "cc3mni1" to ip("10.2.2.3"), "pdp_ip0" to ip("10.3.3.3"),
            "wwan0" to ip("10.4.4.4"), "radio0" to ip("10.0.2.15"), "clat4" to ip("192.0.0.1"),
            "tun0" to ip("100.101.102.103"), "eth1" to ip("8.8.4.4"), "wlan0" to ip("192.168.1.20"), "eth0" to ip("172.16.0.9"),
            "ap0" to ip("192.168.43.1"), "wlan0" to ip("169.254.3.3"), "lo" to ip("127.0.0.1"), "br0" to ip("192.168.1.20"),
        )
        val lan = LocalAddress.Kind.LAN
        assertEquals(
            listOf(
                LocalAddress("192.168.1.20", lan, "wlan0"), LocalAddress("172.16.0.9", lan, "eth0"), LocalAddress("192.168.43.1", lan, "ap0"),
                LocalAddress("8.8.4.4", lan, "eth1"), LocalAddress("100.101.102.103", LocalAddress.Kind.TAILSCALE, "tun0"),
            ),
            Net.shareable(found),
        )
    }

    @Test
    fun `room codes are four unambiguous capital letters`() {
        val random = Random(7)
        repeat(500) {
            val code = RoomServer.newRoomCode(random)
            assertEquals(4, code.length)
            assertTrue(code.all { it in RoomServer.ROOM_CODE_ALPHABET }, code)
        }
        assertTrue(RoomServer.ROOM_CODE_ALPHABET.none { it in "AEIOUL" || !it.isUpperCase() })
    }

    @Test
    fun `messages survive a round trip and name their type`() {
        val start = ClientMessage.StartGame(GameConfig(listOf("p")), listOf(multipleChoice(question("q1"))))
        val messages = listOf(
            ClientMessage.CreateRoom(Protocol.VERSION, "id", "Name"),
            ClientMessage.JoinRoom(Protocol.VERSION, "BCDF", "id", "Name"),
            ClientMessage.PlanGame(GameSummary(GameConfig(listOf("p")), listOf("P"), 10)),
            start,
            ClientMessage.SubmitAnswer("x", 3),
            ClientMessage.Next,
            ClientMessage.BackToLobby,
            ClientMessage.Leave,
        )
        for (message in messages) assertEquals(message, Protocol.decodeClient(Protocol.encode(message)))
        assertEquals("""{"type":"join","protocol":2,"roomCode":"BCDF","playerId":"id","name":"Name"}""", Protocol.encode(messages[1]))
        assertEquals("""{"type":"next"}""", Protocol.encode(ClientMessage.Next))
        assertEquals("""{"type":"closed","message":"bye","unknownRoom":false}""", Protocol.encode(ServerMessage.Closed("bye")))
        assertEquals(ServerMessage.Closed(null), Protocol.decodeServer("""{"type":"closed","extra":true}"""))
        assertNull(Protocol.decodeClient("not json"))
        assertNull(Protocol.decodeClient("""{"type":"from-the-future"}"""))
        assertNull(Protocol.decodeServer("""{"type":"snapshot"}"""))
    }
}
