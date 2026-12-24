package io.github.huh12312.travelingtrivia.ui.multiplayer

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.net.LocalAddress
import io.github.huh12312.travelingtrivia.game.HostInfo
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InviteTest {
    private val lan = LocalAddress("192.168.1.20", LocalAddress.Kind.LAN, "wlan0")

    @Test
    fun `links that friends can open`() {
        val own = playLinks(HostInfo(47601, "BCDF", listOf(lan, LocalAddress("100.100.1.2", LocalAddress.Kind.TAILSCALE, "tun0"))), "BCDF")
        assertEquals(
            listOf(PlayLink("http://192.168.1.20:47601/play?code=BCDF", PlayLink.Reach.LAN), PlayLink("http://100.100.1.2:47601/play?code=BCDF", PlayLink.Reach.TAILSCALE)),
            own,
        )
        // This device's own addresses are of no use when the game runs elsewhere.
        assertEquals(
            listOf(PlayLink("https://pc.example.net/play?code=BCDF", PlayLink.Reach.SERVER)),
            playLinks(HostInfo(443, "", listOf(lan), "https://pc.example.net"), "BCDF"),
        )
    }

    @Test
    fun `no link at all without a network, Bluetooth or not`() {
        assertEquals(emptyList(), playLinks(HostInfo(47600, "BCDF", emptyList()), "BCDF"))
        assertEquals(emptyList(), playLinks(null, "BCDF"))
    }

    @Test
    fun `a camera reads the link from the code`() {
        for (link in listOf("http://192.168.1.20:47600/play?code=BCDF", "https://a-rather-long-name.of-some-tailnet.ts.net/trivia/play?code=ZXWV")) {
            val code = QrCode.of(link)
            val scale = 5
            val side = code.size * scale
            val pixels = IntArray(side * side) { if (code.isDark(it % side / scale, it / side / scale)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
            assertEquals(link, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))).text)
        }
    }

    @Test
    fun `there is an empty border around the code`() {
        val code = QrCode.of("http://192.168.1.20:47600/play?code=BCDF")
        val inside = QrCode.BORDER until code.size - QrCode.BORDER
        for (y in 0 until code.size) for (x in 0 until code.size) if (x !in inside || y !in inside) assertFalse(code.isDark(x, y))
        assertTrue(code.isDark(QrCode.BORDER, QrCode.BORDER), "the corner of the first finder pattern")
        assertEquals(1, (code.size - 2 * QrCode.BORDER) % 4, "17 + 4 for every version")
    }

    @Test
    fun `whoever is turned away reads the name of the switch as the host sees it`() {
        val name = Regex("""<string name="invite_switch">(.*?)</string>""").find(File("src/main/res/values/strings.xml").readText())!!.groupValues[1]
        assertTrue("“$name”" in RoomEngine.WEB_CLOSED)
    }
}
