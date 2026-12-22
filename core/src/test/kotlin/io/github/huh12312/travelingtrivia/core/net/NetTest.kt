package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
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
        )
        val wrong = cases.filter { (input, expected) -> Net.parseAddress(input)?.url != expected }
        if (wrong.isNotEmpty()) fail(wrong.joinToString("\n") { (i, e) -> "'$i' -> ${Net.parseAddress(i)?.url}, expected $e" })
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
            start,
            ClientMessage.SubmitAnswer("x", 3),
            ClientMessage.Next,
            ClientMessage.BackToLobby,
            ClientMessage.Leave,
        )
        for (message in messages) assertEquals(message, Protocol.decodeClient(Protocol.encode(message)))
        assertEquals("""{"type":"join","protocol":1,"roomCode":"BCDF","playerId":"id","name":"Name"}""", Protocol.encode(messages[1]))
        assertEquals("""{"type":"next"}""", Protocol.encode(ClientMessage.Next))
        assertEquals("""{"type":"closed","message":"bye"}""", Protocol.encode(ServerMessage.Closed("bye")))
        assertEquals(ServerMessage.Closed(null), Protocol.decodeServer("""{"type":"closed","extra":true}"""))
        assertNull(Protocol.decodeClient("not json"))
        assertNull(Protocol.decodeClient("""{"type":"from-the-future"}"""))
        assertNull(Protocol.decodeServer("""{"type":"snapshot"}"""))
    }
}
