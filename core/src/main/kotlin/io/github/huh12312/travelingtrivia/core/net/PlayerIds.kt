package io.github.huh12312.travelingtrivia.core.net

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Makes the `playerId` a device presents to a room. That id is all it takes to get back into a seat, the host's
 * included, and whoever runs the room server gets to see it, so each one is good for a single room:
 *
 * - **Joining:** a keyed hash of the room code. The same device always presents the same id to the same room, also after
 *   a restart of the app or over another route, without having to store anything. The key is a secret that this
 *   install made up for itself and never sends to anyone.
 * - **Creating:** a random id, since there is no code yet. The session keeps it for coming back. It is not the hash of the
 *   code even afterwards, so a host's id cannot be obtained by luring that person into another room with the same code.
 *
 * What someone who has seen an id can still do with it:
 * - **The operator of a room server, or the phone that hosts:** act as that player in that one room, which they
 *   control anyway. Elsewhere the id is worthless, except in another room that happens to have the same code (1 in
 *   160,000) and that the victim *joined*. A server cannot pick the code: [RemoteGameSession] derives the id from what the
 *   player asked for, never from what the server says. Someone who gets the victim to join a room of their own making
 *   with a chosen code does learn the id for that code.
 * - **Anyone who can read a plain `ws://` connection** (the same Wi-Fi, or the way to a public server without TLS): take that
 *   player's seat in that one room, for as long as it is open. If it is the host's, that means control of the game. Only an
 *   encrypted connection prevents this.
 * - **The other players:** nothing. They only see a hash of the id; see `RoomServer.publicId`.
 *
 * Versions up to 0.8.0 presented one id, the same for every room. Servers cannot tell the difference and need not.
 */
object PlayerIds {
    private const val ALGORITHM = "HmacSHA256"

    /** 128 bits; servers accept ids of up to 64 characters. */
    private const val BYTES = 16

    /** @param installSecret not blank */
    fun forRoom(installSecret: String, roomCode: String): String {
        val mac = Mac.getInstance(ALGORITHM)
        mac.init(SecretKeySpec(installSecret.toByteArray(), ALGORITHM))
        return mac.doFinal("room:${roomCode.trim().uppercase()}".toByteArray()).copyOf(BYTES).toHexString()
    }

    fun forNewRoom(): String = ByteArray(BYTES).also(SecureRandom()::nextBytes).toHexString()

    /** For an install to make its secret with, once. */
    fun newInstallSecret(): String = ByteArray(32).also(SecureRandom()::nextBytes).toHexString()
}
