package io.github.huh12312.travelingtrivia.ui.game

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.VoiceOverOff
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.session.RevealState
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundState
import io.github.huh12312.travelingtrivia.data.Hint
import io.github.huh12312.travelingtrivia.game.GameUi
import io.github.huh12312.travelingtrivia.game.ReviewEntry
import io.github.huh12312.travelingtrivia.ui.components.ThemeBadge
import io.github.huh12312.travelingtrivia.ui.components.skeletonPulse
import io.github.huh12312.travelingtrivia.ui.motion.Choreography
import io.github.huh12312.travelingtrivia.ui.motion.Handoff
import io.github.huh12312.travelingtrivia.ui.motion.Handover
import io.github.huh12312.travelingtrivia.ui.motion.Motion
import io.github.huh12312.travelingtrivia.ui.motion.popIn
import io.github.huh12312.travelingtrivia.ui.motion.rememberChoreography
import io.github.huh12312.travelingtrivia.ui.motion.rise
import io.github.huh12312.travelingtrivia.ui.motion.riseInTurn
import io.github.huh12312.travelingtrivia.ui.theme.AnswerTileStyle
import io.github.huh12312.travelingtrivia.ui.theme.LocalThemePalettes
import io.github.huh12312.travelingtrivia.ui.theme.TagShape
import io.github.huh12312.travelingtrivia.ui.theme.TileShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
fun difficultyLabel(difficulty: Difficulty): String = stringResource(
    when (difficulty) {
        Difficulty.EASY -> R.string.difficulty_easy
        Difficulty.MEDIUM -> R.string.difficulty_medium
        Difficulty.HARD -> R.string.difficulty_hard
        Difficulty.EXPERT -> R.string.difficulty_expert
    },
)

/**
 * The question and its reveal: one screen restyled, so the answer shows up exactly where the player was
 * looking. Everything here is drawn from the latest snapshot; the only local state is presentation
 * (the reveal hold, which reveal tab is showing, the text being typed).
 *
 * A timed question opens with a lead-in (`leadInMs > 0`): the prompt is there to be read, the answers are
 * placeholders and the timer stands full. Input opens on the snapshot that starts the clock, never on a local
 * countdown, because the engine ignores anything sent before it.
 */
@Composable
fun PlayScreen(
    active: GameUi.Active,
    /** The first question takes over from [PlayLoading]: its tiles are on screen already and stay where they are. */
    resolving: Boolean,
    /** The game's finished questions, for the progress bar. */
    review: List<ReviewEntry>,
    flagged: Boolean,
    /** Opens the "why?" dialog, or takes the flag back. */
    onFlag: () -> Unit,
    /** Something is open on top of the reveal, so it should not turn to the scores underneath. */
    paused: Boolean,
    hintsSeen: Set<String>,
    onHintSeen: (Hint) -> Unit,
    soundOn: Boolean,
    onToggleSound: () -> Unit,
    /** Host: whether this device reads the questions aloud. Null for everyone else. */
    readAloud: Boolean?,
    onToggleReadAloud: () -> Unit,
    feedback: Feedback,
    onAnswer: (String) -> Unit,
    onNext: () -> Unit,
    /** Host: choose someone to remove. Offered with the scores only. */
    onRemovePlayer: () -> Unit,
    onClose: () -> Unit,
    /** For guests: a note below the scores about themes they may keep after the game. */
    sharingNote: String? = null,
    /** Host only: the button for showing the game on a TV. */
    tv: @Composable () -> Unit = {},
) {
    val room = active.room
    val round = room.round ?: return
    val layout = Trivia.layout
    val reduced = Trivia.reducedMotion
    val multiplayer = !room.solo
    val reveal = round.reveal.takeIf { room.phase == RoomPhase.REVEAL }
    val reading = reveal == null && round.leadInMs > 0
    val taking = round.canAnswer(room.youId)
    // While reconnecting, the last snapshot stays up but nothing can be sent.
    val online = room.you?.connected != false
    val result = room.you?.lastRound

    // The clock has started: say so once per question, not again after a rotation.
    var opened by rememberSaveable(round.index) { mutableStateOf(false) }
    LaunchedEffect(round.index, reading) {
        if (!reading && reveal == null && !opened) feedback.questionOpen()
        if (!reading) opened = true
    }

    // 400 ms hold before the answer shows, once per question.
    var revealShown by rememberSaveable(round.index) { mutableStateOf(false) }
    var hint by rememberSaveable(round.index) { mutableStateOf<Hint?>(null) }
    LaunchedEffect(round.index, reveal != null) {
        if (reveal != null && !revealShown) {
            if (!reduced) delay(400)
            hint = revealHint(result, hintsSeen)?.also(onHintSeen)
            revealShown = true
            feedback.reveal(revealCue(result, room.you?.streak ?: 0))
        }
    }
    val shown = reveal?.takeIf { revealShown }

    // One tap is all a player gets, so input closes on the tap itself; but only the game can say it is locked in.
    // The question id is there because the next game has a question with this number too.
    var pending by rememberSaveable(round.index, round.questionId) { mutableStateOf<String?>(null) }
    val sending = isSending(round, pending)
    val chosen = if (sending) pending else round.yourAnswer
    LaunchedEffect(round.index, round.questionId, online) {
        // Back again: the session resends the answer if it was lost. Should even that fail, let the player answer again.
        if (online && pending != null) {
            delay(RESEND_MS)
            pending = null
        }
    }
    val answer: (String) -> Unit = { text ->
        if (online && chosen == null && acceptsAnswer(round, room.youId)) {
            pending = text
            feedback.lockIn()
            onAnswer(text)
        }
    }

    val timed = round.durationMs > 0
    val deadline = active.receivedAt + round.remainingMs
    val ticking = timed && reveal == null && !reading
    // Read by the bar while it draws. Reading it here would recompose the whole screen on every frame.
    val clock = rememberRemainingMs(deadline, running = ticking)

    // The last seconds only press a player who still has an answer to give.
    val undecided = ticking && taking && online && chosen == null
    var lastTick by rememberSaveable(round.index) { mutableStateOf<Int?>(null) }
    LaunchedEffect(round.index, undecided, deadline) {
        while (undecided) {
            val (second, wait) = Urgency.nextTick(deadline - SystemClock.elapsedRealtime(), lastTick) ?: break
            delay(wait)
            lastTick = second
            feedback.tick()
        }
    }

    val advance: Advance? = shown?.let {
        val autoLeft by rememberRemainingMs(active.receivedAt + it.autoAdvanceMs, running = it.autoAdvanceMs > 0)
        val autoSeconds = if (it.autoAdvanceMs > 0) ((autoLeft + 999) / 1000).toInt() else null
        val upcoming = upcomingAfter(round, room.game)
        if (room.isHost) {
            Advance.Button(upcoming, autoSeconds)
        } else {
            Advance.Waiting(upcoming, autoSeconds, room.players.firstOrNull { p -> p.id == room.hostId }?.name.orEmpty())
        }
    }

    // Phones show the answer first, then move to the scores by themselves; the player can flip back. Tablets show both at once.
    val panes = layout.expanded && multiplayer
    val tabbed = multiplayer && !layout.short && !panes
    var tab by rememberSaveable(round.index) { mutableIntStateOf(0) }
    var settled by rememberSaveable(round.index) { mutableStateOf(false) }
    val waiting = tabbed && shown != null && tab == 0 && !settled
    var touching by remember(round.index) { mutableStateOf(false) }
    val held by rememberUpdatedState(touching || paused)
    val turnToScores = {
        settled = true
        tab = 1
    }
    if (waiting) {
        // Longer still for players whose accessibility settings ask for more time to read.
        val base = RevealPacing.holdMs(shown.explanation.length + if (hint != null) HINT_LENGTH else 0, shown.autoAdvanceMs)
        val holdMs = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(base, containsText = true) ?: base
        LaunchedEffect(round.index) {
            var left = holdMs
            while (left > 0) {
                delay(HOLD_STEP_MS)
                left = if (held) maxOf(left, RevealPacing.AFTER_TOUCH_MS) else left - HOLD_STEP_MS
            }
            turnToScores()
        }
    }
    val stage = rememberScoreboardStage(round.index, start = shown != null && multiplayer && (!tabbed || tab == 1))

    // Between the answer arriving and it being shown, a scoreboard already on screen must not give anything away.
    val board = remember(round.index) { arrayOf(room) }
    if (reveal == null || shown != null) board[0] = room

    val question = "${round.index}/${round.questionId}"
    val firstQuestion = remember { question }
    val scene = Scene(
        room = room, board = board[0], round = round, shown = shown, advance = advance, hint = hint, flagged = flagged,
        chosen = chosen, sending = sending, online = online, reading = reading, taking = taking, locked = reveal != null,
        tab = tab, stage = stage, sharingNote = sharingNote, tilesInPlace = resolving && question == firstQuestion,
    )
    val act = Actions(
        onAnswer = answer,
        onNext = {
            feedback.tap()
            onNext()
        },
        onFlag = onFlag,
        onDismissHint = { hint = null },
        onRemovePlayer = onRemovePlayer,
    )

    // What stands around the question arrives with the first one and then stays.
    val frame = rememberChoreography("frame", FRAME_MS)
    val drawIn = rememberChoreography(question, TIMER_DRAW_MS)

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val outcomes = if (room.solo) review.filter { it.index < round.index || shown != null }.associate { it.index to verdictOf(it.result) } else null
        val progress: @Composable (Modifier) -> Unit = { modifier -> QuestionProgressBar(round, room.game, outcomes, modifier.rise(frame, 0, from = 0.dp)) }
        // A phone held upright is too narrow for thirty segments beside the score, so they get their own row there.
        val inline = layout.wide || layout.short
        GameTopBar(
            room, scoreSettled = reveal == null || shown != null, soundOn, onToggleSound, readAloud, onToggleReadAloud, onClose, tv,
            progress = if (inline) progress else null, modifier = Modifier.rise(frame, 0, from = 0.dp),
        )
        if (!inline) progress(Modifier.padding(horizontal = 20.dp))

        // The clock belongs to the question and the tabs to the reveal, so one takes the other's place.
        AnimatedContent(
            targetState = tabbed && shown != null,
            transitionSpec = {
                (fadeIn(Motion.appear(Motion.SMALL, delay = Motion.LEAVE / 2)) togetherWith fadeOut(Motion.leave())) using SizeTransform(clip = false) { _, _ -> Motion.move() }
            },
            label = "above",
        ) { tabs ->
            if (tabs) {
                RevealTabs(tab, Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    feedback.tap()
                    settled = true
                    tab = it
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    // On a phone on its side the panel needs that room for the question.
                    val slot by animateDpAsState(if (!timed) 12.dp else if (layout.short && reveal != null) 4.dp else 28.dp, Motion.move(), label = "slot")
                    Box(Modifier.padding(horizontal = 20.dp).height(slot).wrapContentHeight(unbounded = true), contentAlignment = Alignment.Center) {
                        if (timed) {
                            // Kept where it stopped while it fades: by now the snapshot has a clock of its own to tell.
                            val stopped = remember(round.index) { longArrayOf(round.durationMs) }
                            val time = remember(round.index, reading, ticking, clock) { { if (reading) round.durationMs else if (ticking) clock.value.also { stopped[0] = it } else stopped[0] } }
                            val there by animateFloatAsState(if (reveal == null) 1f else 0f, Motion.move(Motion.SMALL), label = "clock")
                            TimerBar(
                                time, round.durationMs, pressing = undecided || reading && taking,
                                modifier = Modifier.graphicsLayer { alpha = there }.then(if (reveal != null) Modifier.clearAndSetSemantics { } else Modifier),
                                drawn = { drawIn.at(TIMER_DRAW_DELAY_MS, TIMER_DRAW_MS - TIMER_DRAW_DELAY_MS, Motion.Move) },
                            )
                        }
                    }
                    if (multiplayer && !panes) PresenceStrip(room, round, Modifier.padding(horizontal = 20.dp))
                }
            }
        }
        Handover(
            scene, question, Modifier.weight(1f).fillMaxWidth(),
            // The next question brings itself in, one part after another.
            handoff = { _, _ -> Handoff(leaveShift = 10.dp, enterMs = 0) },
        ) { it, leaving ->
            Column(Modifier.fillMaxSize()) {
                // Part of its question, so that it pushes nothing of the one before it.
                val arrival = rememberChoreography("tie-break", CHIP_AT + Motion.MEDIUM)
                AnimatedVisibility(
                    it.round.tieBreak && !it.locked,
                    enter = EnterTransition.None,
                    exit = fadeOut(Motion.leave()) + shrinkVertically(Motion.move(), shrinkTowards = Alignment.Top),
                ) { TieBreakBanner(it.room, it.round, Modifier.rise(arrival, CHIP_AT, from = 8.dp).padding(horizontal = 20.dp).padding(bottom = 8.dp)) }
                SceneBody(
                    it, if (leaving) Actions.None else act,
                    Modifier.weight(1f).then(
                        if (!waiting || leaving) {
                            Modifier
                        } else {
                            Modifier
                                .watchTouches(round.index) { touching = it }
                                // Taps on buttons and tabs are theirs; one anywhere else means "I have read it".
                                .pointerInput(round.index) { detectTapGestures { turnToScores() } }
                        },
                    ),
                )
            }
        }
    }
}

/**
 * A solo game's questions are being picked: the play screen in outline, everything where it is going to be. The first question then
 * fills it in.
 */
@Composable
fun PlayLoading(onCancel: () -> Unit) {
    val layout = Trivia.layout
    val inline = layout.wide || layout.short
    val patience = rememberChoreography("loading", LOADING_NOTE_AT + Motion.MEDIUM)
    val soft = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, TagShape)
    val question: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(
                // Most games are ready before anyone could read this.
                Modifier.height(36.dp).rise(patience, LOADING_NOTE_AT, from = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(
                    stringResource(R.string.starting_game),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Box(Modifier.fillMaxWidth(0.92f).height(22.dp).skeletonPulse().then(soft))
            Box(Modifier.fillMaxWidth(0.55f).height(22.dp).skeletonPulse().then(soft))
        }
    }
    val answers: @Composable () -> Unit = {
        val tile: @Composable (AnswerTileStyle, Modifier) -> Unit = { style, modifier ->
            AnswerTile(style, "", TileState.WAITING, {}, modifier, minHeight = if (layout.tileGrid) 88.dp else 64.dp)
        }
        Column(Modifier.fillMaxWidth().clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (layout.tileGrid) {
                AnswerTileStyle.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { pair.forEach { tile(it, Modifier.weight(1f)) } }
                }
            } else {
                AnswerTileStyle.entries.forEach { tile(it, Modifier.fillMaxWidth()) }
            }
        }
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.quit_game)) }
        }
        // As tall as the progress bar, whose text sets its height.
        if (!inline) Text("", style = TriviaType.scoreNumber)
        Spacer(Modifier.height(28.dp))
        if (layout.short) {
            Row(Modifier.weight(1f).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Box(Modifier.weight(1f)) { question() }
                Column(Modifier.weight(1f).fillMaxHeight().padding(bottom = 12.dp), verticalArrangement = Arrangement.Center) { answers() }
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 840.dp).fillMaxSize().padding(horizontal = 20.dp).padding(bottom = 12.dp), verticalArrangement = QuestionAboveAnswers) {
                    question()
                    answers()
                }
            }
        }
    }
}

private const val LOADING_NOTE_AT = 500

/** Everything one question's part of the screen is drawn from. A question on its way out keeps the last one it had. */
@Immutable
private class Scene(
    val room: RoomSnapshot,
    /** The room as the scoreboard may show it: see [PlayScreen]. */
    val board: RoomSnapshot,
    val round: RoundState,
    val shown: RevealState?,
    val advance: Advance?,
    val hint: Hint?,
    val flagged: Boolean,
    val chosen: String?,
    /** [chosen] is on its way; the game has not confirmed it. */
    val sending: Boolean,
    val online: Boolean,
    /** The lead-in: the question is there to be read and answers are not open yet. */
    val reading: Boolean,
    /** False for players watching a tie-break. */
    val taking: Boolean,
    /** No more answers: the reveal is here, or about to be. */
    val locked: Boolean,
    val tab: Int,
    val stage: Int,
    val sharingNote: String?,
    val tilesInPlace: Boolean,
)

private class Actions(
    val onAnswer: (String) -> Unit,
    val onNext: () -> Unit,
    val onFlag: () -> Unit,
    val onDismissHint: () -> Unit,
    val onRemovePlayer: () -> Unit,
) {
    companion object {
        val None = Actions({}, {}, {}, {}, {})
    }
}

// When the parts of a question arrive, in ms from when it does.
private const val FRAME_MS = 240
private const val TIMER_DRAW_DELAY_MS = 120
private const val TIMER_DRAW_MS = 640
private const val CHIP_AT = 110
private const val PROMPT_AT = 150
private const val ANSWERS_AT = 230
private const val ENTRANCE_MS = ANSWERS_AT + 4 * Motion.STAGGER + Motion.MEDIUM

/** The verdict is first marked on the answers, and then explained. */
private const val PANEL_DELAY_MS = 200

/** One question, from the first word of it to its reveal, in whichever arrangement the window has room for. */
@Composable
private fun SceneBody(scene: Scene, act: Actions, modifier: Modifier) {
    val layout = Trivia.layout
    val room = scene.room
    val multiplayer = !room.solo
    val shown = scene.shown
    val entrance = rememberChoreography("entrance", ENTRANCE_MS)
    val spots = remember { Spots() }
    val scroll = rememberScrollState()
    // How much of its height the panel has taken so far. The answers above it move exactly as it does.
    val risen = animateFloatAsState(if (shown != null) 1f else 0f, Motion.move(Motion.LARGE, delay = PANEL_DELAY_MS), label = "panel")

    val question: @Composable () -> Unit = { QuestionBlock(scene.round, wide = layout.wide && !layout.short, entrance) }
    val answers: @Composable () -> Unit = { AnswersBlock(scene, entrance, spots, risen, grid = layout.tileGrid, onAnswer = act.onAnswer) }
    val panel: @Composable (Modifier, Float) -> Unit = { padding, share ->
        // Kept once it has been filled in, so that it can still be drawn while it leaves with its question.
        if (shown != null && scene.advance != null) {
            RevealBanner(
                round = scene.round,
                reveal = shown,
                result = room.you?.lastRound,
                streak = room.you?.streak ?: 0,
                hint = scene.hint,
                onDismissHint = act.onDismissHint,
                flagged = scene.flagged,
                onFlag = act.onFlag,
                advance = scene.advance,
                onNext = act.onNext,
                modifier = Modifier.upFromBelow(risen, spots).atMost(share).then(padding),
            )
        }
    }
    val scores: @Composable (Boolean) -> Unit = { tall ->
        ScoreboardRows(scene.board, scene.stage, tall, answering = !scene.locked)
        if (scene.sharingNote != null && shown != null) {
            Text(
                scene.sharingNote,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
    }

    KeepAnswersInView(shown?.correctAnswer, spots, scroll)

    when {
        // A phone on its side: the question left with its explanation under it, the answers right with the scores under them.
        layout.short -> Row(modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val reading = rememberScrollState()
                Box(Modifier.weight(1f).fillMaxWidth().fadeBelow(reading).verticalScroll(reading).padding(bottom = 8.dp)) { question() }
                panel(Modifier.padding(bottom = 12.dp), 0.78f)
            }
            Column(
                Modifier.weight(1f).fillMaxSize().onSizeChanged { spots.room = it.height }.verticalScroll(scroll).padding(top = 8.dp, bottom = 12.dp).onPlaced { spots.content = it },
                verticalArrangement = Arrangement.Center,
            ) {
                answers()
                AnimatedVisibility(multiplayer && shown != null, enter = fadeIn(Motion.appear(delay = PANEL_DELAY_MS)) + expandVertically(Motion.move(delay = PANEL_DELAY_MS))) {
                    Column(Modifier.padding(top = 16.dp)) {
                        ScoreboardHeader(scene.board, act.onRemovePlayer, settled = scene.stage > 0)
                        scores(false)
                    }
                }
            }
        }

        // Tablets have the standings beside the question all along, so nothing has to move aside for them at the reveal.
        layout.expanded && multiplayer -> Row(modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                QuestionAndAnswers(scene.typing, scroll, spots, question, answers, Modifier.weight(1f))
                panel(Modifier.padding(top = 8.dp, bottom = 16.dp), 0.62f)
            }
            Column(Modifier.widthIn(max = 560.dp).weight(0.7f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 16.dp)) {
                ScoreboardHeader(scene.board, act.onRemovePlayer, settled = scene.stage > 0, removal = shown != null)
                scores(true)
            }
        }

        else -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 840.dp).fillMaxSize().onSizeChanged { spots.room = it.height }.padding(horizontal = 20.dp)) {
                AnimatedContent(
                    targetState = if (multiplayer && shown != null) scene.tab else 0,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = {
                        val side = if (targetState > initialState) 1 else -1
                        val arrive = fadeIn(Motion.appear(delay = Motion.LEAVE / 2)) + slideInHorizontally(Motion.enter(Motion.LARGE, delay = Motion.LEAVE / 2)) { side * it / 8 }
                        val depart = fadeOut(Motion.leave()) + slideOutHorizontally(Motion.leave(Motion.SMALL)) { -side * it / 12 }
                        arrive togetherWith depart using null
                    },
                    label = "tab",
                ) { tab ->
                    if (tab == 1) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            ScoreboardHeader(scene.board, act.onRemovePlayer, Modifier.padding(top = 4.dp), settled = scene.stage > 0)
                            scores(layout.wide)
                        }
                    } else {
                        QuestionAndAnswers(scene.typing, scroll, spots, question, answers, Modifier.fillMaxSize())
                    }
                }
                panel(Modifier.padding(top = 8.dp, bottom = 12.dp), 0.62f)
            }
        }
    }
}

/** The keyboard is wanted, and the field has to stay above it. */
private val Scene.typing: Boolean get() = round.kind == QuestionKind.FILL_IN && shown == null

/** Where things are, for scrolling to the right answer while the reveal panel is still on its way up. */
private class Spots {
    /** The height shared by the answers and the panel. */
    var room = 0
    var panel = 0
    var content: LayoutCoordinates? = null
    var correct: LayoutCoordinates? = null
    var pick: LayoutCoordinates? = null

    /** Top and bottom of [tile] within what scrolls, with some air. */
    fun span(tile: LayoutCoordinates?, air: Int): IntRange? {
        val whole = content?.takeIf { it.isAttached } ?: return null
        if (tile == null || !tile.isAttached) return null
        val box = whole.localBoundingBoxOf(tile, clipBounds = false)
        return (box.top.toInt() - air)..(box.bottom.toInt() + air)
    }
}

/** Where the tiles do not all fit above the panel, scrolls in the same movement that raises it. */
@Composable
private fun KeepAnswersInView(correctAnswer: String?, spots: Spots, scroll: ScrollState) {
    val air = with(LocalDensity.current) { 12.dp.roundToPx() }
    LaunchedEffect(correctAnswer) {
        if (correctAnswer == null) return@LaunchedEffect
        // One frame for the panel to have been measured.
        withFrameNanos { }
        withFrameNanos { }
        suspend fun show(spec: TweenSpec<Float>) {
            val viewport = spots.room - spots.panel
            val correct = spots.span(spots.correct, air) ?: return
            val target = RevealScroll.target(scroll.value, viewport, correct, spots.span(spots.pick, air))
            if (target != scroll.value) scroll.animateScrollTo(target, spec)
        }
        show(Motion.move(Motion.LARGE, delay = PANEL_DELAY_MS))
        // Once more when all is still, in case a tile grew meanwhile.
        show(Motion.move(Motion.MEDIUM))
    }
}

/** Comes up from under the bottom edge, taking its room from what is above it as it does: the two move as one. */
private fun Modifier.upFromBelow(risen: State<Float>, spots: Spots): Modifier = layout { measurable, constraints ->
    val panel = measurable.measure(constraints)
    spots.panel = panel.height
    layout(panel.width, (panel.height * risen.value).roundToInt()) {
        // Out of sight until it moves: the edge of it would show behind the system's navigation bar.
        panel.placeWithLayer(0, 0) { alpha = (risen.value * 6f).coerceAtMost(1f) }
    }
}

/** Lets text fade out at the bottom while there is more of it to scroll to, instead of cutting through a line. */
private fun Modifier.fadeBelow(scroll: ScrollState): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val edge = 28.dp.toPx()
    val more = ((scroll.maxValue - scroll.value) / edge).coerceIn(0f, 1f)
    if (more > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - more)), size.height - edge, size.height), blendMode = BlendMode.DstIn)
}

/** At large font sizes the panel's text may not fit the space there is, and scrolls. */
private fun Modifier.atMost(share: Float): Modifier = layout { measurable, constraints ->
    val limit = if (constraints.hasBoundedHeight) (constraints.maxHeight * share).toInt() else constraints.maxHeight
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = limit))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

private const val HOLD_STEP_MS = 100L

/** How long a resent answer gets to be confirmed after reconnecting. */
private const val RESEND_MS = 3_000L

/** On a normal connection an answer is confirmed well within this, and mentioning it would only flicker. */
private const val SENDING_NOTE_MS = 400L

/** Roughly what a one-time hint adds to the reading. */
private const val HINT_LENGTH = 70

/** Reports whether a finger is down anywhere in this element, without taking the touch from what is under it. */
private fun Modifier.watchTouches(key: Any, onChange: (Boolean) -> Unit): Modifier = pointerInput(key) {
    try {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                onChange(event.changes.any { it.pressed })
            }
        }
    } finally {
        onChange(false)
    }
}

/** Answer or scores: two words with a lit bar that slides under the one that is showing. */
@Composable
private fun RevealTabs(selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val labels = listOf(stringResource(R.string.tab_answer), stringResource(R.string.tab_scores))
    val scheme = MaterialTheme.colorScheme
    val at = animateFloatAsState(selected.toFloat(), Motion.move(), label = "tab")
    val glows = Trivia.colors.glows
    Row(
        modifier
            .fillMaxWidth()
            .background(scheme.surfaceContainer, TagShape)
            .drawBehind {
                val half = size.width / labels.size
                val slot = if (layoutDirection == LayoutDirection.Rtl) labels.size - 1 - at.value else at.value
                val inset = 14.dp.toPx()
                val y = size.height - 1.5.dp.toPx()
                fun bar(width: Dp, alpha: Float) = drawLine(scheme.primary.copy(alpha = alpha), Offset(slot * half + inset, y), Offset((slot + 1) * half - inset, y), width.toPx())
                if (glows) bar(9.dp, 0.10f)
                bar(3.dp, 1f)
            }
            .selectableGroup(),
    ) {
        labels.forEachIndexed { index, label ->
            val on = selected == index
            val color by animateColorAsState(if (on) scheme.onSurface else scheme.onSurfaceVariant, Motion.move(Motion.SMALL), label = "tab")
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(TagShape).selectable(on, role = Role.Tab) { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) { Text(label, style = MaterialTheme.typography.titleSmall, color = color) }
        }
    }
}

/** The answers at the bottom and the question in the space above them, nearer its top: the eye goes from one to the other. */
private object QuestionAboveAnswers : Arrangement.Vertical {
    private const val BIAS = 0.36f
    override val spacing = 16.dp
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val free = (totalSize - sizes.sum()).coerceAtLeast(0)
        if (sizes.size < 2) return
        outPositions[0] = (free * BIAS).roundToInt().coerceAtMost((free - spacing.roundToPx()).coerceAtLeast(0))
        outPositions[1] = totalSize - sizes[1]
    }
}

/**
 * The question with the answers under it in whatever room there is. When the two do not fit (large
 * fonts, small screens) the whole column scrolls and nothing is truncated. While an answer is being typed the
 * field is instead [pinned] above the keyboard and only the question scrolls. If they fit, both come to the same.
 */
@Composable
private fun QuestionAndAnswers(
    pinned: Boolean,
    scroll: ScrollState,
    spots: Spots,
    question: @Composable () -> Unit,
    answers: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pinned) {
        Column(modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = BiasAligned) { question() }
            Box(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp), contentAlignment = Alignment.Center) { answers() }
        }
    } else {
        // The scrolling column is at least as tall as the window onto it, which is what puts the answers at the bottom.
        Column(
            modifier.fillMaxWidth().fadeAtTop(scroll).verticalScroll(scroll).padding(bottom = 12.dp).onPlaced { spots.content = it },
            verticalArrangement = QuestionAboveAnswers,
        ) {
            Box(Modifier.fillMaxWidth()) { question() }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { answers() }
        }
    }
}

/** The same place for the question as [QuestionAboveAnswers] gives it. */
private object BiasAligned : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        if (sizes.isNotEmpty()) outPositions[0] = ((totalSize - sizes[0]).coerceAtLeast(0) * 0.36f).roundToInt()
    }
}

/** Once scrolled, what slides away at the top fades out, so a cut line reads as more to see and not as an overlap. */
private fun Modifier.fadeAtTop(scroll: ScrollState): Modifier = graphicsLayer {
    compositingStrategy = if (scroll.value > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}.drawWithContent {
    drawContent()
    val height = minOf(scroll.value.toFloat(), 28.dp.toPx())
    if (height > 0f) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), endY = height), size = Size(size.width, height), blendMode = BlendMode.DstIn)
}
@Composable
private fun GameTopBar(
    room: RoomSnapshot,
    /** False in the beat before the answer shows, when the new score would give the result away. */
    scoreSettled: Boolean,
    soundOn: Boolean,
    onToggleSound: () -> Unit,
    readAloud: Boolean?,
    onToggleReadAloud: () -> Unit,
    onClose: () -> Unit,
    tv: @Composable () -> Unit,
    /** The progress bar, when it fits between the buttons. */
    progress: (@Composable (Modifier) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val you = room.you
    val total = you?.let { if (scoreSettled) it.score else Standings.before(it) } ?: 0
    val streak = you?.let { if (scoreSettled || it.lastRound?.correct != true) it.streak else it.streak - 1 } ?: 0
    val score by animateIntAsState(total, tween(if (Trivia.reducedMotion) 0 else Motion.COUNT, easing = Motion.Enter), label = "score")
    val pulse = remember { Animatable(0f) }
    var last by rememberSaveable { mutableIntStateOf(total) }
    LaunchedEffect(total) {
        val gained = total > last
        last = total
        if (!gained) return@LaunchedEffect
        pulse.animateTo(1f, Motion.enter(Motion.SMALL))
        pulse.animateTo(0f, Motion.move(Motion.LARGE))
    }
    Row(
        modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(if (room.solo) R.string.quit_game else R.string.leave_game))
        }
        if (progress != null) progress(Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
        if (streak >= STREAK_FROM) {
            val streakText = stringResource(R.string.streak_in_a_row, streak)
            Surface(Modifier.popIn(), shape = TagShape, color = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp).clearAndSetSemantics { contentDescription = streakText },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(Icons.Rounded.Whatshot, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(streak.toString(), style = TriviaType.scoreNumber)
                }
            }
        }
        if (readAloud != null) {
            val state = stringResource(if (readAloud) R.string.setting_on else R.string.setting_off)
            IconToggleButton(checked = readAloud, onCheckedChange = { onToggleReadAloud() }, modifier = Modifier.semantics { stateDescription = state }) {
                Icon(
                    if (readAloud) Icons.Rounded.RecordVoiceOver else Icons.Rounded.VoiceOverOff,
                    contentDescription = stringResource(R.string.read_aloud_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        tv()
        val soundLabel = stringResource(R.string.sound_toggle)
        val soundState = stringResource(if (soundOn) R.string.setting_on else R.string.setting_off)
        IconToggleButton(
            checked = soundOn,
            onCheckedChange = { onToggleSound() },
            modifier = Modifier.semantics { stateDescription = soundState },
        ) {
            Icon(
                if (soundOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                contentDescription = soundLabel,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val scoreText = pluralStringResource(R.plurals.points_spoken, total, total)
        Surface(
            modifier = Modifier.graphicsLayer {
                scaleX = 1f + 0.1f * pulse.value
                scaleY = scaleX
            },
            shape = TagShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            Text(
                score.toString(),
                style = TriviaType.scoreNumber,
                textAlign = TextAlign.Center,
                // Room for four figures from the start, so nothing beside it moves as the score grows.
                modifier = Modifier.widthIn(min = 72.dp).padding(horizontal = 12.dp, vertical = 8.dp).clearAndSetSemantics { contentDescription = scoreText },
            )
        }
    }
}

/** Who has locked in, never what they picked. */
@Composable
private fun PresenceStrip(room: RoomSnapshot, round: RoundState, modifier: Modifier = Modifier) {
    val playing = room.players.filter { round.canAnswer(it.id) }
    val summary = stringResource(R.string.presence_answered, playing.count { it.answered }, playing.size)
    Row(
        modifier.fillMaxWidth().padding(bottom = 8.dp).clearAndSetSemantics { contentDescription = summary },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            playing.forEach { p ->
                PresentAvatar(p, size = 30.dp, dimmed = !p.connected || !p.answered, answered = p.answered)
            }
        }
        Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** A short question can afford to be large: it is the only thing to read. */
private fun questionStyle(wide: Boolean, length: Int): TextStyle {
    val base = TriviaType.question(wide, length)
    return when {
        length > 140 -> base
        wide -> if (length <= 80) base.copy(fontSize = 32.sp, lineHeight = 41.sp) else base
        length <= 60 -> base.copy(fontSize = 28.sp, lineHeight = 36.sp)
        length <= 100 -> base.copy(fontSize = 25.sp, lineHeight = 32.sp)
        else -> base
    }
}

/** The theme "ticket" (badge, theme name, difficulty) and the question itself. */
@Composable
private fun QuestionBlock(round: RoundState, wide: Boolean, entrance: Choreography) {
    val palette = LocalThemePalettes.current[round.packId, round.packName]
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val dark = Trivia.colors.isDark
        Surface(
            modifier = Modifier.rise(entrance, CHIP_AT),
            shape = TagShape,
            color = if (dark) palette.unlit else palette.primary,
            contentColor = if (dark) MaterialTheme.colorScheme.onSurface else Color.White,
        ) {
            Row(
                Modifier.padding(start = 10.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemeBadge(palette, size = 28.dp, bare = true)
                Text(
                    stringResource(R.string.ticket_label, round.packName, difficultyLabel(round.difficulty)),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Text(
            round.prompt,
            style = questionStyle(wide, round.prompt.length),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.rise(entrance, PROMPT_AT),
        )
    }
}

@Composable
private fun AnswersBlock(scene: Scene, entrance: Choreography, spots: Spots, risen: State<Float>, grid: Boolean, onAnswer: (String) -> Unit) {
    val room = scene.room
    val round = scene.round
    val chosen = scene.chosen
    val correctAnswer = scene.shown?.correctAnswer
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (round.kind == QuestionKind.MULTIPLE_CHOICE) {
            val pickers = if (correctAnswer != null && !room.solo) room.players.groupBy { it.lastRound?.answer } else emptyMap()
            val options = if (scene.reading) AnswerTileStyle.entries.map { "" } else round.options
            // Dark until the question has come in, even where there is no reading time and the answers come along with it.
            val startAs = remember { if (entrance.replayed) null else TileState.WAITING }
            val tile: @Composable (Int, Modifier) -> Unit = { index, modifier ->
                val option = options[index]
                val state = when {
                    correctAnswer != null -> when (option) {
                        correctAnswer -> TileState.CORRECT
                        chosen -> TileState.WRONG_PICK
                        else -> TileState.NEUTRAL
                    }
                    scene.reading -> TileState.WAITING
                    chosen != null -> if (option != chosen) TileState.FADED else if (scene.sending) TileState.SENDING else TileState.CHOSEN
                    !scene.taking -> TileState.NEUTRAL
                    scene.locked -> TileState.FADED
                    !scene.online -> TileState.NEUTRAL
                    else -> TileState.OPEN
                }
                AnswerTile(
                    style = AnswerTileStyle.forIndex(index),
                    text = option,
                    state = state,
                    onClick = { onAnswer(option) },
                    modifier = modifier.then(if (scene.tilesInPlace) Modifier else Modifier.riseInTurn(entrance, index, ANSWERS_AT)).onPlaced {
                        if (state == TileState.CORRECT) spots.correct = it
                        if (state == TileState.WRONG_PICK) spots.pick = it
                    },
                    order = index,
                    startAs = startAs ?: state,
                    minHeight = if (grid) 88.dp else 64.dp,
                    pickers = pickers[option].orEmpty().map { TilePicker(it.name, it.id, isYou = it.id == room.youId) },
                )
            }
            val soon = stringResource(R.string.answers_soon)
            val group = if (scene.reading) Modifier.clearAndSetSemantics { contentDescription = soon } else Modifier
            Column(group, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (grid) {
                    options.indices.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { tile(it, Modifier.weight(1f).fillMaxHeight()) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else {
                    options.indices.forEach { tile(it, Modifier.fillMaxWidth()) }
                }
            }
        } else {
            AnimatedContent(
                targetState = correctAnswer != null,
                modifier = Modifier.rise(entrance, ANSWERS_AT),
                contentAlignment = Alignment.BottomCenter,
                transitionSpec = {
                    (fadeIn(Motion.appear(delay = Motion.LEAVE / 2)) togetherWith fadeOut(Motion.leave())) using SizeTransform(clip = false) { _, _ -> Motion.move() }
                },
                label = "typed",
            ) { revealed ->
                if (revealed && correctAnswer != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TypedReveal(if (room.solo) chosen else null, correctAnswer)
                        if (!room.solo) WhoTyped(room, Modifier.padding(top = 12.dp))
                    }
                } else if (!scene.taking) {
                    Text(
                        stringResource(R.string.tie_break_typing, playerNames(room.players.filter { round.canAnswer(it.id) }.map { it.name })),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    TypedAnswer(round.index, chosen, scene.sending, scene.online, scene.reading, scene.locked, onAnswer)
                }
            }
        }
        val note = when {
            scene.locked || !scene.taking -> null
            scene.sending -> {
                var slow by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    delay(SENDING_NOTE_MS)
                    slow = true
                }
                if (!scene.online) R.string.answer_offline_sending else if (slow) R.string.answer_sending else null
            }
            !scene.online && chosen == null -> R.string.answer_offline
            !room.solo && round.yourAnswer != null -> R.string.locked_in_waiting
            else -> null
        }
        if (!room.solo) {
            // Remembers its last words, so that it can go without going blank first.
            val words = remember { intArrayOf(R.string.locked_in_waiting) }
            if (note != null) words[0] = note
            val told = animateFloatAsState(if (note != null) 1f else 0f, if (note != null) Motion.appear() else Motion.leave(), label = "note")
            // Its line is there from the start, so that locking in moves nothing. The panel takes it over as it comes up.
            Text(
                stringResource(words[0]),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val line = measurable.measure(constraints)
                        layout(line.width, (line.height * (1f - risen.value)).roundToInt()) { line.place(0, 0) }
                    }
                    .graphicsLayer { alpha = told.value }
                    .then(if (note == null) Modifier.clearAndSetSemantics { } else Modifier)
                    .padding(top = 10.dp),
            )
        }
    }
}

/** One 56dp field, focused as soon as answers open; the keyboard's action key submits. Disabled while [reading] or not [online]. */
@Composable
private fun TypedAnswer(roundIndex: Int, chosen: String?, sending: Boolean, online: Boolean, reading: Boolean, locked: Boolean, onAnswer: (String) -> Unit) {
    var text by rememberSaveable(roundIndex) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val done = chosen != null || locked
    val open = !done && !reading && online
    LaunchedEffect(roundIndex, open, done) {
        if (done) {
            keyboard?.hide()
        } else if (open) {
            runCatching { focus.requestFocus() }
            // Already focused when only the connection was away.
            keyboard?.show()
        }
    }
    val submit = {
        val answer = text.trim()
        if (answer.isNotEmpty() && open) onAnswer(answer)
    }
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = chosen ?: text,
            onValueChange = { if (open) text = it.take(80) },
            enabled = !done && !reading,
            // Not disabled: losing the focus would send the next key press somewhere else.
            readOnly = !online,
            singleLine = true,
            textStyle = TriviaType.answer,
            label = { Text(stringResource(
                            when {
                                sending -> R.string.typed_label
                                chosen != null -> R.string.typed_locked_label
                                !online -> R.string.typed_offline_label
                                reading -> R.string.typed_soon_label
                                else -> R.string.typed_label
                            },
                        )) },
            shape = TileShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f),
                disabledTextColor = MaterialTheme.colorScheme.onSurface,
                disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                if (chosen != null && !sending) {
                    Icon(Icons.Rounded.Lock, contentDescription = null)
                } else {
                    FilledIconButton(onClick = submit, enabled = text.isNotBlank() && open, modifier = Modifier.padding(end = 4.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.typed_submit))
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).focusRequester(focus),
        )
        if (!done) {
            Text(
                stringResource(R.string.typed_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

/** The typed question's reveal: the right answer with a tick and, if it differs, what the player typed. */
@Composable
private fun TypedReveal(chosen: String?, correctAnswer: String) {
    val colors = Trivia.colors
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val rightText = stringResource(R.string.typed_reveal_correct, correctAnswer)
        Surface(shape = TileShape, color = colors.success, contentColor = colors.onSuccess, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp).clearAndSetSemantics { contentDescription = rightText },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(28.dp))
                Text(correctAnswer, style = TriviaType.answer, modifier = Modifier.weight(1f))
            }
        }
        if (chosen != null && !chosen.trim().equals(correctAnswer.trim(), ignoreCase = true)) {
            val typedText = stringResource(R.string.typed_reveal_yours, chosen)
            Surface(
                shape = TileShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).clearAndSetSemantics { contentDescription = typedText }) {
                    Text(stringResource(R.string.typed_reveal_yours_label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(chosen, style = TriviaType.answer)
                }
            }
        }
    }
}
