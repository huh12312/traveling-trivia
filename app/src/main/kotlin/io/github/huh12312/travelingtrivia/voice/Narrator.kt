package io.github.huh12312.travelingtrivia.voice

import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The host's choices, from Settings. */
data class NarratorOptions(
    val on: Boolean = false,
    val style: SpeakingStyle = SpeakingStyle(),
    /** At the reveal, say which answer was right. */
    val answers: Boolean = false,
    /** At the reveal, read why. */
    val explanations: Boolean = false,
)

/**
 * Reads a hosted game aloud, on the host's device only: each question as it appears and the winner at the end. The
 * options are never read. The answer and its explanation are read at the reveal only if the host asked for them.
 *
 * The clock of a question starts when its prompt has been read: nobody answers while the voice is still speaking. A
 * prompt is not started once its clock runs. Only a room server from before lead-ins could be asked for starts its clock
 * regardless, and there a prompt runs on into the answering time.
 *
 * It follows the room's snapshots like a screen does, and only ever speaks what they show, so it cannot give anything away.
 * What comes next is turned into clips beforehand, while the previous answer is up. The length of a prompt's clip decides
 * how long that question's clock waits ([GameSession.setLeadIn]); until it is known an estimate stands in, with the time a
 * late clip is given to turn up on top. If there is no clip the game carries on at its usual pace. Nothing here can hold
 * the game up: the room starts the clock by itself.
 *
 * Main-thread only. Knows nothing of Android, so that all of this can be tested.
 *
 * @param outputs where to speak, the preferred one first
 * @param clock monotonic milliseconds
 */
class Narrator(
    scope: CoroutineScope,
    private val shelf: ClipShelf,
    private val script: Script,
    outputs: List<ClipOutput>,
    options: Flow<NarratorOptions>,
    private val clock: () -> Long,
    private val log: (String) -> Unit = {},
) {
    private class Scene(val session: GameSession, val room: RoomSnapshot, val arrivedAt: Long)

    /** What there is to talk about. While this stays the same, whatever else changes in the room, the voice goes on. */
    private data class Topic(val phase: RoomPhase, val index: Int, val questionId: String, val prompt: String)
    private data class Cue(val session: GameSession, val topic: Topic, val output: ClipOutput?, val options: NarratorOptions)

    private val scene = MutableStateFlow<Scene?>(null)
    private var questions: List<GameQuestion> = emptyList()

    /** The question, by number, that the room has been asked to wait for. */
    private var asked: Int? = null

    /** What has been said to the end, not to be repeated when the voice is interrupted and comes back. */
    private val said = mutableSetOf<Pair<Topic, Part>>()

    private enum class Part { PROMPT, ANSWER, EXPLANATION, RESULT }

    private val _speaking = MutableStateFlow(false)

    /** True while the voice is to be heard, so that the app's other sounds can keep out of its way. */
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private var latest = NarratorOptions()
    private val output: Flow<ClipOutput?> =
        combine(outputs.map { it.ready }) { ready -> outputs.getOrNull(ready.indexOfFirst { it }) }.distinctUntilChanged()
    private var current: ClipOutput? = null

    init {
        scope.launch {
            combine(scene, output, options) { s, out, opts ->
                latest = opts
                current = out
                s?.let { Cue(it.session, topic(it.room), out, opts) }
            }.distinctUntilChanged().collectLatest { if (it != null) perform(it) }
        }
    }

    /** The host is about to start a game with these [questions]: the first can already be asked to wait. */
    fun gameStarting(session: GameSession, questions: List<GameQuestion>) {
        this.questions = questions
        said.clear()
        asked = null
        if (!latest.on || current == null) return
        prepareQuestion(session, 0, latest)
    }

    /** A new snapshot of a game that this device takes part in. Only the host's device speaks. */
    fun onRoom(session: GameSession, room: RoomSnapshot) {
        scene.value = if (room.solo || !room.isHost) null else Scene(session, room, clock())
    }

    /** The game is over or was left. */
    fun closed() {
        scene.value = null
        questions = emptyList()
        said.clear()
        asked = null
        shelf.clear()
    }

    private fun topic(room: RoomSnapshot): Topic {
        val round = room.round.takeIf { room.phase == RoomPhase.QUESTION || room.phase == RoomPhase.REVEAL }
        return Topic(room.phase, round?.index ?: -1, round?.questionId.orEmpty(), round?.prompt.orEmpty())
    }

    private suspend fun perform(cue: Cue) {
        val output = cue.output
        if (!cue.options.on || output == null) {
            // Switched off, or out of earshot: nobody should wait for a voice that is not coming.
            asked?.let { cue.session.setLeadIn(it, 0) }
            asked = null
            return
        }
        when (cue.topic.phase) {
            // Says nothing, but an engine's first clip takes the longest, so have that over with.
            RoomPhase.LOBBY -> if (shelf.check(cue.options.style) == null) shelf.get(script.tie, cue.options.style)
            RoomPhase.QUESTION -> question(cue, output)
            RoomPhase.REVEAL -> coroutineScope {
                launch { prepareNext(cue, output) }
                answer(cue, output)
            }
            RoomPhase.FINISHED -> {
                val room = scene.value?.room ?: return
                val clip = shelf.get(script.result(room.players), cue.options.style)
                delay(SpeechTiming.BEFORE_RESULT)
                say(cue, output, Part.RESULT, clip.await())
            }
        }
    }

    // ---- a question ----

    private suspend fun question(cue: Cue, output: ClipOutput) {
        val round = scene.value?.room?.round ?: return
        val style = cue.options.style
        val appearedAt = clock()
        val prompt = script.prompt(round.prompt)
        val coming = shelf.get(prompt, style)
        // In the order they will be needed. What is about the answer stays in its file until the reveal.
        val known = known(round.index, round)
        if (known != null) prepareAnswers(known, cue.options)

        if (cue.topic to Part.PROMPT in said) return
        val estimate = SpeechTiming.leadIn(SpeechTiming.estimate(prompt, style.speed), output.startDelayMs)
        // A clip may be as late as PATIENCE and still be read: the clock must not have started by then.
        if (!coming.isCompleted && shelf.problem.value == null) hold(cue, SpeechTiming.PATIENCE + estimate, shorten = false)
        val clip = withTimeoutOrNull(SpeechTiming.PATIENCE) { coming.await() }
        if (clip == null) {
            log("question ${round.index + 1}: no voice")
            hold(cue, 0, shorten = true)
        } else if (clockRuns(cue)) {
            // Switched on, or back in earshot, in the middle of a question. Its time is for thinking, not for listening.
            log("question ${round.index + 1}: not read, its clock is running")
        } else {
            val pause = (SpeechTiming.BEFORE_PROMPT - (clock() - appearedAt)).coerceAtLeast(0)
            hold(cue, pause + output.startDelayMs + clip.durationMs + SpeechTiming.AFTER_PROMPT, shorten = true)
            delay(pause)
            say(cue, output, Part.PROMPT, clip)
            hold(cue, SpeechTiming.AFTER_PROMPT, shorten = true)
        }
    }

    /** Whether the question that [cue] is about can already be answered. Never so in a game without a clock. */
    private fun clockRuns(cue: Cue): Boolean {
        val round = scene.value?.room?.round ?: return false
        return round.index == cue.topic.index && round.durationMs > 0 && round.leadInMs <= 0
    }

    /**
     * Has the clock start [ms] from now, if it has not started yet and that makes a difference.
     * @param shorten whether it may also start sooner than it was going to
     */
    private fun hold(cue: Cue, ms: Long, shorten: Boolean) {
        val now = scene.value ?: return
        val round = now.room.round ?: return
        if (now.room.phase != RoomPhase.QUESTION || round.index != cue.topic.index || round.leadInMs <= 0) return
        val left = now.arrivedAt + round.leadInMs - clock()
        if (ms > left + SpeechTiming.SLACK || (shorten && ms < left - SpeechTiming.SLACK)) {
            log("question ${round.index + 1}: clock in $ms ms instead of $left")
            asked = round.index
            cue.session.setLeadIn(round.index, ms)
        }
    }

    // ---- the answer ----

    private suspend fun answer(cue: Cue, output: ClipOutput) {
        val reveal = scene.value?.room?.round?.reveal ?: return
        val answer = if (cue.options.answers) shelf.get(script.answer(reveal.correctAnswer), cue.options.style) else null
        val explanation = if (cue.options.explanations) shelf.get(script.explanation(reveal.explanation), cue.options.style) else null
        if (answer == null && explanation == null) return
        delay(SpeechTiming.BEFORE_ANSWER)
        if (answer != null) say(cue, output, Part.ANSWER, answer.await())
        if (explanation != null) say(cue, output, Part.EXPLANATION, explanation.await())
    }

    /** While an answer is up: the clips for the next question, and the lead-in to go with them. */
    private suspend fun prepareNext(cue: Cue, output: ClipOutput) {
        val room = scene.value?.room ?: return
        val round = room.round ?: return
        val more = if (round.tieBreak) false else round.index + 1 < (room.game?.totalQuestions ?: 0)
        if (!more && round.reveal?.tieBreakNext != true) return
        val index = round.index + 1
        val coming = prepareQuestion(cue.session, index, cue.options) ?: return
        val clip = coming.await()
        // The question may have come up meanwhile; then this is about that one, and sorted out there.
        askFor(cue.session, index, if (clip == null) 0 else SpeechTiming.leadIn(clip.durationMs, output.startDelayMs))
    }

    /** Starts on the clips for a question to come, and asks the room to wait for as long as they will probably take. */
    private fun prepareQuestion(session: GameSession, index: Int, options: NarratorOptions) = questions.getOrNull(index)?.let { next ->
        val prompt = script.prompt(next.question.prompt)
        val coming = shelf.get(prompt, options.style)
        // After a failure, wait for proof that it works again.
        if (prompt.isNotEmpty() && shelf.problem.value == null) {
            askFor(session, index, SpeechTiming.leadIn(SpeechTiming.estimate(prompt, options.style.speed), current?.startDelayMs ?: 0))
        }
        coming
    }

    private fun prepareAnswers(question: GameQuestion, options: NarratorOptions) {
        if (options.answers) shelf.get(script.answer(question.question.answer), options.style)
        if (options.explanations) shelf.get(script.explanation(question.question.explanation), options.style)
    }

    private fun askFor(session: GameSession, index: Int, ms: Long) {
        log("question ${index + 1}: clock to wait $ms ms")
        asked = index
        session.setLeadIn(index, ms)
    }

    /** What this device knows of the question on screen, having picked it. */
    private fun known(index: Int, round: RoundState): GameQuestion? =
        questions.getOrNull(index)?.takeIf { it.question.id == round.questionId && it.question.prompt == round.prompt }

    private suspend fun say(cue: Cue, output: ClipOutput, part: Part, clip: SpokenClip?) {
        val key = cue.topic to part
        if (clip == null || key in said) return
        log("${part.name.lowercase()} ${cue.topic.index + 1}: start, ${clip.durationMs} ms")
        _speaking.value = true
        try {
            if (output.play(clip)) said += key
        } finally {
            _speaking.value = false
            log("${part.name.lowercase()} ${cue.topic.index + 1}: ${if (key in said) "done" else "cut short"}")
        }
    }
}
