package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.share.ThemeRefusal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The wire format between a player's device and a room server: one JSON object per message of a
 * [MessageLink] (on a WebSocket, one text frame), with a `type` field naming the message.
 *
 * A connection opens with exactly one [ClientMessage.CreateRoom] or [ClientMessage.JoinRoom], both of
 * which carry the protocol version. The server answers with a stream of [ServerMessage.Snapshot]s, or
 * a single [ServerMessage.Closed] explaining why not. `Closed` is always the last message on a connection.
 *
 * The `playerId` a device sends is its private key to its seat. Snapshots identify players by a different,
 * per-room id derived from it, so nobody can take over a seat with what they see on their own screen. Since version 0.9
 * of the app a device sends a different one to every room; [PlayerIds] says why, and what someone who
 * reads along on an unencrypted connection can still do. To a server it is just some text of up to 64 characters.
 *
 * TVs are not players and speak something else, on their own endpoint: see `TvMessage` and [Net.TV_WS_PATH].
 * The web player (docs/WEB.md) does speak this, but on [Net.PLAY_WS_PATH] and only as a guest: of the messages below it can send
 * [ClientMessage.JoinRoom], [ClientMessage.SubmitAnswer] and [ClientMessage.Leave].
 */
object Protocol {
    /** Bump on any change an older app could not understand. */
    const val VERSION = 2

    const val UPDATE_APP = "Update the app to join this game"
    const val RELOAD_PAGE = "This page is out of date. Reload it to join."
    const val UPDATE_HOST = "The host needs to update the app before you can join"

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun encode(message: ClientMessage): String = json.encodeToString(ClientMessage.serializer(), message)
    fun encode(message: ServerMessage): String = json.encodeToString(ServerMessage.serializer(), message)

    /** Null when the text is not a message this version understands. */
    fun decodeClient(text: String): ClientMessage? =
        runCatching { json.decodeFromString(ClientMessage.serializer(), text) }.getOrNull()

    fun decodeServer(text: String): ServerMessage? =
        runCatching { json.decodeFromString(ServerMessage.serializer(), text) }.getOrNull()
}

@Serializable
sealed interface ClientMessage {
    /** First message: open a new room. The sender becomes its host. */
    @Serializable
    @SerialName("create")
    data class CreateRoom(val protocol: Int, val playerId: String, val name: String) : ClientMessage

    /** First message: enter an existing room, or return to it after a dropped connection (same [playerId]). */
    @Serializable
    @SerialName("join")
    data class JoinRoom(val protocol: Int, val roomCode: String, val playerId: String, val name: String) : ClientMessage

    /** Host only, in the lobby: the settings to show everyone while they wait. */
    @Serializable
    @SerialName("plan")
    data class PlanGame(val planned: GameSummary) : ClientMessage

    /** Host only. The questions carry their answers; they stay on the server until each reveal. */
    @Serializable
    @SerialName("start")
    data class StartGame(val config: GameConfig, val questions: List<GameQuestion>) : ClientMessage

    /** [questionIndex] is the question the player was looking at; an answer that arrives too late is dropped. */
    @Serializable
    @SerialName("answer")
    data class SubmitAnswer(val answer: String, val questionIndex: Int? = null) : ClientMessage

    @Serializable
    @SerialName("next")
    data object Next : ClientMessage

    @Serializable
    @SerialName("lobby")
    data object BackToLobby : ClientMessage

    /** Host only. [playerId] is the id snapshots show. Servers from before this message existed ignore it. */
    @Serializable
    @SerialName("remove")
    data class RemovePlayer(val playerId: String) : ClientMessage

    /**
     * Host only: friends may keep this theme. Replaces an earlier one with the same id. [pack] is null for a theme
     * that is too large to share. Like the two messages below, older servers ignore it.
     */
    @Serializable
    @SerialName("share")
    data class ShareTheme(val id: String, val name: String, val questionCount: Int, val added: Boolean = false, val pack: Pack? = null) : ClientMessage

    /** Host only: stop sharing every theme but these. */
    @Serializable
    @SerialName("keepShared")
    data class KeepShared(val ids: List<String>) : ClientMessage

    /** Anyone in the room. Answered with [ServerMessage.Theme]. */
    @Serializable
    @SerialName("getTheme")
    data class RequestTheme(val id: String) : ClientMessage

    /** Host only, in any phase: whether TVs may watch. Older servers ignore it. */
    @Serializable
    @SerialName("tvView")
    data class SetTvView(val on: Boolean) : ClientMessage

    /** Host only, in any phase: whether people may join from a web browser. Older servers ignore it. */
    @Serializable
    @SerialName("webPlay")
    data class SetWebPlay(val on: Boolean) : ClientMessage

    /** Host only: how long a question's clock should wait. See `GameSession.setLeadIn`. Older servers ignore it. */
    @Serializable
    @SerialName("leadIn")
    data class SetLeadIn(val questionIndex: Int, val ms: Long) : ClientMessage

    @Serializable
    @SerialName("leave")
    data object Leave : ClientMessage
}

@Serializable
sealed interface ServerMessage {
    @Serializable
    @SerialName("snapshot")
    data class Snapshot(val room: RoomSnapshot) : ServerMessage

    /** The answer to [ClientMessage.RequestTheme], for the player who asked: either [pack] or a [refusal]. */
    @Serializable
    @SerialName("theme")
    data class Theme(val id: String, val pack: Pack? = null, val refusal: ThemeRefusal? = null) : ServerMessage

    /**
     * Only to browsers, every few seconds: a page cannot see the pings of a WebSocket, so this is how it knows that the
     * connection is alive.
     */
    @Serializable
    @SerialName("beat")
    data object Beat : ServerMessage

    /**
     * Terminal. [message] is shown to the player; null means an ordinary goodbye. [unknownRoom] says there is
     * no trace of the room asked for, which means something else to a player who was in it a moment ago.
     */
    @Serializable
    @SerialName("closed")
    data class Closed(val message: String? = null, val unknownRoom: Boolean = false) : ServerMessage
}
