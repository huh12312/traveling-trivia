package io.github.huh12312.travelingtrivia.net.nearby

import io.github.huh12312.travelingtrivia.net.NearbyGame

/**
 * What a host tells devices around it: the same name and room code as on Wi-Fi, so a tap is enough to join.
 * The player count and themes are left out because Nearby cannot change an advertisement while guests are connected.
 */
data class NearbyAdvert(val roomCode: String, val hostName: String) {

    /** A version byte, the room code's four letters, then the name in UTF-8. */
    fun encode(): ByteArray =
        byteArrayOf(VERSION) + roomCode.encodeToByteArray() + fit(hostName).encodeToByteArray()

    companion object {
        const val VERSION: Byte = 1
        const val MAX_NAME_BYTES = 64
        private const val MAX_NAME_CHARS = 24
        private const val CODE_LENGTH = 4

        /** Null for anything this version did not write. Never trusts what it reads: any device can advertise. */
        fun decode(info: ByteArray): NearbyAdvert? {
            if (info.size < 1 + CODE_LENGTH || info[0] != VERSION) return null
            val code = info.decodeToString(1, 1 + CODE_LENGTH)
            if (code.length != CODE_LENGTH || code.any { it !in 'A'..'Z' }) return null
            return NearbyAdvert(code, fit(info.decodeToString(1 + CODE_LENGTH)).ifEmpty { "Someone" })
        }

        /** One clean line within the limits, never cutting a character in two. */
        private fun fit(name: String): String {
            val clean = name.replace(Regex("[\\p{Cntrl}\\s\\u2028\\u2029\\u202A-\\u202E\\u2066-\\u2069]+"), " ").trim()
            val out = StringBuilder()
            var bytes = 0
            var at = 0
            while (at < clean.length) {
                val point = clean.codePointAt(at)
                val char = String(Character.toChars(point))
                bytes += char.encodeToByteArray().size
                if (bytes > MAX_NAME_BYTES || out.length + char.length > MAX_NAME_CHARS) break
                out.append(char)
                at += char.length
            }
            return out.toString().trim()
        }
    }
}

/** One list from both searches. A room found both ways is shown once, as on Wi-Fi, which is faster and says more, with Bluetooth to fall back on. */
fun mergeGames(wifi: List<NearbyGame>, bluetooth: List<NearbyAdvert>): List<NearbyGame> {
    val known = wifi.mapTo(HashSet()) { it.roomCode }
    val inRange = bluetooth.mapTo(HashSet()) { it.roomCode }
    val extra = bluetooth.filter { known.add(it.roomCode) }.map {
        NearbyGame(
            serviceName = "bluetooth-${it.roomCode}",
            hostName = it.hostName,
            roomCode = it.roomCode,
            address = "",
            players = 0,
            themes = "",
            inGame = false,
            bluetooth = true,
        )
    }
    return (wifi.map { if (it.roomCode in inRange) it.copy(bluetooth = true) else it } + extra).sortedBy { it.hostName.lowercase() }
}
