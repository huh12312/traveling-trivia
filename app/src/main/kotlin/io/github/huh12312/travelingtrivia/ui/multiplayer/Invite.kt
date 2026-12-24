package io.github.huh12312.travelingtrivia.ui.multiplayer

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import io.github.huh12312.travelingtrivia.core.net.LocalAddress
import io.github.huh12312.travelingtrivia.core.net.Net
import io.github.huh12312.travelingtrivia.game.HostInfo

/** A link that opens the game in a friend's browser, and what they need for it to work. */
data class PlayLink(val url: String, val reach: Reach) {
    enum class Reach { LAN, TAILSCALE, SERVER }
}

/** Where friends without the app can play, the likeliest first. Empty without a network: a browser has no use for Bluetooth. */
fun playLinks(info: HostInfo?, roomCode: String): List<PlayLink> {
    if (info == null) return emptyList()
    info.serverAddress?.let { server -> return listOfNotNull(Net.playUrl(server, roomCode)?.let { PlayLink(it, PlayLink.Reach.SERVER) }) }
    return info.addresses.mapNotNull { own ->
        val reach = if (own.kind == LocalAddress.Kind.TAILSCALE) PlayLink.Reach.TAILSCALE else PlayLink.Reach.LAN
        Net.playUrl("${own.address}:${info.port}", roomCode)?.let { PlayLink(it, reach) }
    }
}

/** The squares of a QR code, with the empty border around them that a camera needs to find it. */
class QrCode private constructor(val size: Int, private val dark: BooleanArray) {
    fun isDark(x: Int, y: Int): Boolean = dark[y * size + x]

    companion object {
        /** In squares, as the standard asks for. */
        const val BORDER = 4

        fun of(text: String): QrCode {
            val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to BORDER)
            // Asked for no size at all, it uses one pixel for every square.
            val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
            return QrCode(bits.width, BooleanArray(bits.width * bits.height) { bits.get(it % bits.width, it / bits.width) })
        }
    }
}
