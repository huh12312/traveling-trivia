package io.github.huh12312.travelingtrivia.core.share

import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.net.Protocol
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import kotlinx.serialization.Serializable
import java.security.MessageDigest

/** What everyone in a room is told about a theme the host lets friends keep. The questions come on request only. */
@Serializable
data class SharedTheme(
    val id: String,
    val name: String,
    val questionCount: Int,
    /** Size of the theme on the wire. 0 if it is not [available]. */
    val bytes: Int = 0,
    /** These are questions the host added to a theme that came with the app, not a theme of its own. */
    val added: Boolean = false,
    /** False for a theme that is too large to share: it can be listed, but not requested. */
    val available: Boolean = true,
    /** Changes whenever the content does. Empty if it is not [available]. */
    val fingerprint: String = "",
)

/** A theme on the host's device, measured and ready to be uploaded. Make it with [ThemeSharing.outgoing]. */
data class OutgoingTheme(
    val summary: SharedTheme,
    /** Null when it is too large to share. */
    val pack: Pack?,
)

/** Why a requested theme did not come. */
@Serializable
enum class ThemeRefusal {
    /** A game is on, and the theme may hold its answers. */
    IN_GAME,

    /** The host does not share this theme (any more), or it is too large. */
    NOT_SHARED,

    /** Too many requests in a short time. */
    TOO_SOON,

    /** No reply: the connection broke, or the server does not know about sharing. Never sent by a server. */
    NO_ANSWER,
}

sealed interface ThemeReply {
    data class Content(val pack: Pack) : ThemeReply
    data class Refused(val reason: ThemeRefusal) : ThemeReply
}

/** The rules for themes that travel between devices. Applied by the host, by the room, and again by whoever receives one. */
object ThemeSharing {
    /**
     * Largest theme that can be shared, some 500 questions. Half of what one message may hold, because everything else
     * a player is waiting for queues behind it, and a slow Bluetooth connection has to manage it in one go.
     */
    const val MAX_THEME_BYTES = 256 * 1024

    /** All of a room's shared themes together. They stay in the server's memory as long as the room does. */
    const val MAX_ROOM_BYTES = 1024 * 1024
    const val MAX_THEMES = 10
    const val MAX_QUESTIONS = 1_000

    /** The app lets people type 60. */
    const val MAX_NAME = 80

    /** Also a file name on the receiving device. */
    private const val MAX_ID = 64
    private const val MAX_DESCRIPTION = 500
    private const val MAX_LIST = 50
    private const val MAX_ENTRY = 200

    /** Characters that turn the direction of the text around them. */
    private val directional = ('\u202A'..'\u202E') + ('\u2066'..'\u2069')

    fun outgoing(pack: Pack, added: Boolean): OutgoingTheme {
        val bytes = encoded(pack)
        if (problem(pack, bytes.size) != null) {
            return OutgoingTheme(SharedTheme(pack.id, pack.name, pack.questions.size, added = added, available = false), null)
        }
        return OutgoingTheme(SharedTheme(pack.id, pack.name, pack.questions.size, bytes.size, added, fingerprint = fingerprint(bytes)), pack)
    }

    /** What is wrong with a theme from another device, or null if it is fit to keep. */
    fun problem(pack: Pack): String? = problem(pack, encoded(pack).size)

    private fun problem(pack: Pack, bytes: Int): String? = when {
        bytes > MAX_THEME_BYTES -> "too large"
        pack.questions.isEmpty() -> "no questions"
        pack.questions.size > MAX_QUESTIONS -> "too many questions"
        !isValidLabel(pack.id, pack.name) -> "bad id or name"
        pack.description.length > MAX_DESCRIPTION -> "description too long"
        pack.questions.any { q -> q.id.length > MAX_ID || !fits(q.aliases) || !fits(q.tags) } -> "oversized question"
        else -> PackValidator.validate(pack).firstOrNull()?.message
    }

    internal fun isValidLabel(id: String, name: String): Boolean =
        id.length <= MAX_ID && PackValidator.isValidPackId(id) &&
            name.isNotBlank() && name.length <= MAX_NAME && name.none { it.isISOControl() || it in directional }

    private fun fits(texts: List<String>) = texts.size <= MAX_LIST && texts.all { it.length <= MAX_ENTRY }

    private fun encoded(pack: Pack): ByteArray = Protocol.json.encodeToString(Pack.serializer(), pack).encodeToByteArray()

    private fun fingerprint(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).copyOf(8).joinToString("") { "%02x".format(it) }
}
