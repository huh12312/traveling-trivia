package io.github.huh12312.travelingtrivia.core.tv

import io.github.huh12312.travelingtrivia.core.model.AnswerMode
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * What a TV is told: one JSON object per message, with a `type` field naming it. The same text goes to a browser over
 * a WebSocket and, through the host's app, to a Chromecast. It is separate from the players' protocol
 * (`ServerMessage`), so a player's app is never sent any of it.
 */
@Serializable
sealed interface TvMessage {
    /** The whole picture as of now; it replaces whatever was showing. */
    @Serializable
    @SerialName("frame")
    data class Frame(val frame: TvFrame) : TvMessage

    /** Always the last message. [message] is a sentence for the screen, or null where [reason] says it all. */
    @Serializable
    @SerialName("closed")
    data class Closed(val reason: TvClosed, val message: String? = null) : TvMessage

    /**
     * Piece [index] (from 0) of the [count] that make up a [TvClip]. They come in order; a first piece starts a new clip,
     * and a TV that misses one forgets the rest. A page from before clips ignores them.
     */
    @Serializable
    @SerialName("clip")
    data class Clip(
        val id: String,
        val mime: String,
        val index: Int,
        val count: Int,
        /** Base64. */
        val data: String,
        /** Play it only while the question with this [TvQuestion.number] is up; null = at once. */
        val question: Int? = null,
    ) : TvMessage

    /** Stop playing, and forget any clip that is not complete or still waiting for its question. */
    @Serializable
    @SerialName("stopClip")
    data object StopClip : TvMessage

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        /** The Cast custom-message channel takes 64 KB; frames stay far below that because their texts are cut to size. */
        const val MAX_BYTES = 64 * 1024

        internal val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            classDiscriminator = "type"
        }

        /** Null when the text is not a message this version understands. */
        fun parse(text: String): TvMessage? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()

        /**
         * The one thing a TV ever says that matters, `{"type":"sound","on":true}`: whether it can play a clip.
         * Null for everything else.
         */
        fun soundReport(text: String): Boolean? {
            if (text.length > MAX_REPORT) return null
            return runCatching {
                val report = json.parseToJsonElement(text).jsonObject
                if (report["type"]?.jsonPrimitive?.content == "sound") report["on"]?.jsonPrimitive?.booleanOrNull else null
            }.getOrNull()
        }

        private const val MAX_REPORT = 200
    }
}

@Serializable
enum class TvClosed {
    /** The room has closed for everyone. */
    ENDED,

    /** The host has not switched TV view on, or has just switched it off. */
    OFF,

    /** As many TVs are watching as may. */
    FULL,

    /** There is no room with this code. */
    UNKNOWN_ROOM,
}

/**
 * Everything a big screen shows at one moment, for the whole room to see. Complete in itself: a TV that has only just
 * connected draws the right thing from its first frame.
 *
 * **The rule:** until the reveal, a frame says nothing about the answer. [reveal] and every [TvPlayer.result] are null,
 * and there is no field for what anyone has picked, only [TvPlayer.answered].
 *
 * Durations count from the moment the frame arrives. Anchor them to a local monotonic clock; never compare clocks
 * across devices. Whoever holds on to a frame before passing it on should send [aged] instead.
 */
@Serializable
data class TvFrame(
    val phase: RoomPhase,
    val roomCode: String,
    /** Addresses to type in the app to join, best first. Empty when the sender knows none; a browser can then show its own. */
    val joinAddresses: List<String> = emptyList(),
    /** What is being played or, in the lobby, lined up. Null in a lobby where nothing has been chosen yet. */
    val game: TvGame? = null,
    /** In join order. */
    val players: List<TvPlayer> = emptyList(),
    /** During QUESTION and REVEAL. */
    val question: TvQuestion? = null,
    /** During REVEAL only. */
    val reveal: TvReveal? = null,
    /** During FINISHED only. The podium follows from [TvPlayer.rank]. */
    val results: TvResults? = null,
) {
    /** This frame as it should be sent [ms] milliseconds after it was made. */
    fun aged(ms: Long): TvFrame = if (ms <= 0) this else copy(
        question = question?.let { q ->
            q.copy(
                // 0 would mean that the clock runs, and then there would be options.
                leadInMs = if (q.leadInMs > 0) (q.leadInMs - ms).coerceAtLeast(1) else 0,
                remainingMs = (q.remainingMs - (ms - q.leadInMs).coerceAtLeast(0)).coerceAtLeast(0),
            )
        },
        reveal = reveal?.let { r ->
            r.copy(
                shownMs = r.shownMs + ms,
                // 0 would mean "waiting for the host".
                autoAdvanceMs = if (r.autoAdvanceMs > 0) (r.autoAdvanceMs - ms).coerceAtLeast(1) else 0,
            )
        },
        results = results?.let { it.copy(shownMs = it.shownMs + ms) },
    )
}

@Serializable
data class TvGame(
    /** Display names, at most [TvFrames.MAX_THEMES] of the [themeCount] there are. */
    val themes: List<String>,
    val themeCount: Int,
    /** Regular questions, without tie-breaks. */
    val questionCount: Int,
    val difficulties: List<Difficulty>,
    val answerMode: AnswerMode,
    val secondsPerQuestion: Int,
)

@Serializable
data class TvPlayer(
    /** The id every player's snapshot shows, to follow a player from one frame to the next. No key to their seat. */
    val id: String,
    val name: String,
    /** Avatar colour as `#RRGGBB` and its one or two letters, the same as on the phones. White text goes on it. */
    val color: String,
    val letters: String,
    val host: Boolean,
    val connected: Boolean,
    /** False for someone sitting out the tie-break on screen. */
    val playing: Boolean = true,
    /** Has locked in an answer to the current question. */
    val answered: Boolean = false,
    val score: Int = 0,
    /** 1 is best; players level on points share a rank. */
    val rank: Int = 1,
    /** [rank] before this round's points; the same as [rank] except during REVEAL. */
    val previousRank: Int = 1,
    /** Correct answers in a row, as of the last reveal. */
    val streak: Int = 0,
    val correctCount: Int = 0,
    /** During REVEAL only, for those who took part. */
    val result: TvResult? = null,
)

@Serializable
data class TvResult(
    val correct: Boolean,
    /** False: they ran out of time. */
    val answered: Boolean,
    val points: Int,
    val speedBonus: Int = 0,
    val streakBonus: Int = 0,
    /**
     * Multiple choice: the index in [TvQuestion.options] of what they picked, which every phone shows too. Null for typed
     * answers: the phones list those, but a TV leaves them out.
     */
    val option: Int? = null,
)

@Serializable
data class TvQuestion(
    /** From 1. Tie-breaks carry on counting, so this is different for every question of a game. */
    val number: Int,
    /** "Question [number] of [count]". Not meant for tie-breaks. */
    val count: Int,
    /** From 1 for a tie-break question; 0 for a regular one. */
    val tieBreak: Int = 0,
    val theme: String,
    val difficulty: Difficulty,
    val prompt: String,
    /** MULTIPLE_CHOICE has [options]; FILL_IN is typed on the phones and has none. */
    val kind: QuestionKind,
    /** In the order that every phone shows them, so they can be lettered A to D. Empty during the lead-in. */
    val options: List<String> = emptyList(),
    /** Above 0 while the question is only there to be read: ms until the clock starts. A new frame follows when it does. */
    val leadInMs: Long = 0,
    /** All of the time allowed, and what is left of it. */
    val durationMs: Long = 0,
    val remainingMs: Long = 0,
)

@Serializable
data class TvReveal(
    val answer: String,
    /** Its index in [TvQuestion.options]; null for a typed question. */
    val option: Int? = null,
    val explanation: String = "",
    /** How long the answer has been up, so that a TV which connects late joins in at the right point. */
    val shownMs: Long = 0,
    /** Ms until the game moves on by itself; 0 = when the host says so. */
    val autoAdvanceMs: Long = 0,
    /** First place is tied: a tie-break question is next. */
    val tieBreakNext: Boolean = false,
)

@Serializable
data class TvResults(
    val awards: List<TvAward> = emptyList(),
    /** How long the results have been up. */
    val shownMs: Long = 0,
)

@Serializable
data class TvAward(
    val kind: TvAwardKind,
    /** Ids of the players who share it. */
    val winners: List<String>,
    /** Answers, answers in a row or, for [TvAwardKind.FASTEST], tenths of a second. */
    val value: Int,
)

@Serializable
enum class TvAwardKind { MOST_CORRECT, FASTEST, LONGEST_STREAK }
