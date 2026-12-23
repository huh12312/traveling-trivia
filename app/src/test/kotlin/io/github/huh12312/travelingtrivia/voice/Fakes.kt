package io.github.huh12312.travelingtrivia.voice

import io.github.huh12312.travelingtrivia.core.engine.RoomEngine
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.SessionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

val fakeFormat = ClipFormat("audio/wav", 24_000, 1, 16)

val testLines = SpokenLines(
    option = { letter, text -> "$letter: $text." },
    answer = { "The answer is $it." },
    winner = { "$it wins!" },
    namelessWinner = "We have a winner!",
    tie = "It's a tie!",
)

/** Takes [workMs] per clip; a clip lasts [msPerCharacter] per character. */
class FakeEngine(override val id: String = "fake", override val clipTimeoutMs: Long = VoiceEngine.CLIP_TIMEOUT_MS) : VoiceEngine {
    var workMs = 100L
    var msPerCharacter = 50L
    var broken: VoiceProblem? = null
    var stuck = false
    var installed = listOf(VoiceInfo("one", "en-US"))
    val made = mutableListOf<String>()
    val voicesUsed = mutableListOf<String?>()
    val texts = HashMap<File, String>()
    var busy = 0

    override suspend fun voices(): List<VoiceInfo> = broken?.takeIf { it != VoiceProblem.FAILED }?.let { throw VoiceException(it, "broken") } ?: installed

    override suspend fun synthesize(text: String, voice: VoiceInfo?, speed: Float, into: File): SpokenClip {
        check(++busy == 1) { "two clips at once" }
        try {
            delay(if (stuck) Long.MAX_VALUE else workMs)
            broken?.let { throw VoiceException(it, "broken") }
            made += text
            voicesUsed += voice?.id
            texts[into] = text
            return SpokenClip(into, (text.length * msPerCharacter / speed).toLong(), fakeFormat)
        } finally {
            busy--
        }
    }
}

/** Notes when everything it is given starts and ends. */
class FakeOutput(private val engine: FakeEngine, private val now: () -> Long, isReady: Boolean = true) : ClipOutput {
    data class Heard(val text: String, val from: Long, val to: Long, val whole: Boolean)

    override val ready = MutableStateFlow(isReady)
    override var startDelayMs = 0L
    var refuses = false
    val heard = mutableListOf<Heard>()
    var playing: String? = null
    val texts get() = heard.map { it.text }

    override suspend fun play(clip: SpokenClip): Boolean {
        if (refuses) return false
        val from = now()
        val text = engine.texts.getValue(clip.file)
        check(playing == null) { "<$text> over <$playing>" }
        playing = text
        var whole = false
        try {
            delay(startDelayMs + clip.durationMs)
            whole = true
        } finally {
            playing = null
            heard += Heard(text, from, now(), whole)
        }
        return true
    }

    override fun stop() = Unit
}

/** The host's seat at a [RoomEngine], or with [old] at one from before lead-ins could be asked for. */
class HostSeat(private val room: RoomEngine, private val old: Boolean, private val onRoom: (GameSession, RoomSnapshot) -> Unit) : GameSession {
    override val state = MutableStateFlow<SessionState>(SessionState.Connecting)
    val asked = mutableListOf<Pair<Int, Long>>()

    init {
        room.join("host", "Sam", object : RoomEngine.Sink {
            override fun snapshot(room: RoomSnapshot) {
                state.value = SessionState.Active(room)
                onRoom(this@HostSeat, room)
            }

            override fun closed(message: String?) = Unit
        })
    }

    override fun startGame(config: GameConfig, questions: List<GameQuestion>) = room.startGame("host", config, questions)
    override fun submitAnswer(answer: String) = room.submitAnswer("host", answer)
    override fun next() = room.next("host")
    override fun backToLobby() = room.backToLobby("host")
    override fun leave() = room.leave("host")
    override fun setLeadIn(questionIndex: Int, ms: Long) {
        asked += questionIndex to ms
        if (!old) room.setLeadIn("host", questionIndex, ms)
    }
}
