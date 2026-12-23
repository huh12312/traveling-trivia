package io.github.huh12312.travelingtrivia.voice

import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.ui.game.Standings

/** The few words the app adds to what it reads out. From strings.xml. */
class SpokenLines(
    /** "The answer is Hedwig." */
    val answer: (text: String) -> String,
    /** "Sam wins!" */
    val winner: (name: String) -> String,
    /** For a winner whose name is all emoji. */
    val namelessWinner: String,
    val tie: String,
)

/** What is said, word for word. An empty text means: say nothing. */
class Script(private val lines: SpokenLines) {
    fun prompt(prompt: String): String = SpeechText.sentence(prompt)

    fun answer(answer: String): String = SpeechText.phrase(answer).ifEmpty { return "" }.let { SpeechText.assembled(lines.answer(it)) }

    fun explanation(explanation: String): String = SpeechText.sentence(explanation)

    val tie: String get() = lines.tie

    fun result(players: List<PlayerState>): String {
        val winners = Standings.ranked(players) { it.score }.filter { it.second == 1 }.map { it.first }
        return when (winners.size) {
            0 -> ""
            1 -> SpeechText.name(winners.single().name).let { if (it.isEmpty()) lines.namelessWinner else lines.winner(it) }
            else -> lines.tie
        }
    }
}

/** How speech and the clock of a question fit together. All in milliseconds. */
object SpeechTiming {
    /** From the question appearing to the voice starting, so that the two do not fall on top of each other. */
    const val BEFORE_PROMPT = 250L

    /** From the last word of the question to the clock starting. */
    const val AFTER_PROMPT = 350L

    /** From the reveal to "The answer is": the screen holds the answer back for a moment, and then chimes. */
    const val BEFORE_ANSWER = 1_200L

    /** The podium takes this long to get to first place and its fanfare. */
    const val BEFORE_RESULT = 3_000L

    /** Differences too small to be worth moving the clock for. */
    const val SLACK = 200L

    /** How long a question waits for its clip before the game goes on without. */
    const val PATIENCE = 4_000L

    /** The time [text] will probably take, for when its clip is not there yet. Rather too long than too short. */
    fun estimate(text: String, speed: Float): Long =
        if (text.isEmpty()) 0 else ((ESTIMATE_BASE + text.length * ESTIMATE_PER_CHARACTER) / speed.coerceIn(0.25f, 4f)).toLong()

    /** The lead-in that lets a prompt of [spokenMs] be heard out. */
    fun leadIn(spokenMs: Long, startDelayMs: Long): Long = BEFORE_PROMPT + startDelayMs + spokenMs + AFTER_PROMPT

    private const val ESTIMATE_BASE = 600L
    private const val ESTIMATE_PER_CHARACTER = 70L
}
