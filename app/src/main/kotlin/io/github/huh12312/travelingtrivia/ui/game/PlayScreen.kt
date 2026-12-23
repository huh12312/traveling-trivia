package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.animation.AnimatedVisibility
import android.os.SystemClock
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.IconToggleButton
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import io.github.huh12312.travelingtrivia.data.Hint
import io.github.huh12312.travelingtrivia.game.ReviewEntry
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.VoiceOverOff
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundState
import io.github.huh12312.travelingtrivia.game.GameUi
import io.github.huh12312.travelingtrivia.ui.components.Avatar
import io.github.huh12312.travelingtrivia.ui.components.ThemeBadge
import io.github.huh12312.travelingtrivia.ui.components.TickBadge
import io.github.huh12312.travelingtrivia.ui.theme.AnswerTileStyle
import io.github.huh12312.travelingtrivia.ui.theme.LocalThemePalettes
import io.github.huh12312.travelingtrivia.ui.theme.TagShape
import io.github.huh12312.travelingtrivia.ui.theme.TileShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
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
    var animateReveal by remember(round.index) { mutableStateOf(false) }
    var hint by rememberSaveable(round.index) { mutableStateOf<Hint?>(null) }
    LaunchedEffect(round.index, reveal != null) {
        if (reveal != null && !revealShown) {
            if (!reduced) delay(400)
            hint = revealHint(result, hintsSeen)?.also(onHintSeen)
            animateReveal = true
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
    val clock by rememberRemainingMs(deadline, running = ticking)
    val remaining = if (reading) round.durationMs else clock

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

    val banner: @Composable (Modifier, Boolean) -> Unit = { modifier, capped ->
        if (shown != null && advance != null) {
            RevealBanner(
                round = round,
                reveal = shown,
                result = result,
                streak = room.you?.streak ?: 0,
                hint = hint,
                onDismissHint = { hint = null },
                flagged = flagged,
                onFlag = onFlag,
                advance = advance,
                onNext = {
                    feedback.tap()
                    onNext()
                },
                capped = capped,
                modifier = modifier,
            )
        }
    }
    val question: @Composable () -> Unit = { QuestionBlock(round, wide = layout.wide && !layout.short) }
    val answers: @Composable () -> Unit = {
        AnswersBlock(
            room = room,
            round = round,
            chosen = chosen,
            sending = sending,
            online = online,
            reading = reading,
            taking = taking,
            correctAnswer = shown?.correctAnswer,
            locked = reveal != null,
            animateReveal = animateReveal,
            // Beside the reveal on a phone held sideways the tiles share half the width: stack them so words stay whole.
            grid = layout.tileGrid && !(layout.short && shown != null),
            waitingForOthers = multiplayer && round.yourAnswer != null && reveal == null,
            onAnswer = answer,
        )
    }

    val stage = rememberScoreboardStage(round.index, start = shown != null && multiplayer)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val outcomes = if (room.solo) review.filter { it.index < round.index || shown != null }.associate { it.index to verdictOf(it.result) } else null
        val progress: @Composable (Modifier) -> Unit = { modifier -> QuestionProgressBar(round, room.game, outcomes, modifier) }
        // A phone held upright is too narrow for thirty segments beside the score, so they get their own row there.
        val inline = layout.wide || layout.short
        GameTopBar(room, scoreSettled = reveal == null || shown != null, soundOn, onToggleSound, readAloud, onToggleReadAloud, onClose, tv, progress = if (inline) progress else null)
        if (!inline) progress(Modifier.padding(horizontal = 20.dp))
        Box(Modifier.padding(horizontal = 20.dp).heightIn(min = 28.dp), contentAlignment = Alignment.Center) {
            if (timed && reveal == null) TimerBar(remaining, round.durationMs, urgent = undecided && remaining <= Urgency.SECONDS * 1000L)
        }
        if (round.tieBreak && reveal == null) TieBreakBanner(room, round, Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp))
        if (multiplayer && reveal == null) PresenceStrip(room, round, Modifier.padding(horizontal = 20.dp))

        when {
            // A phone on its side: question left, answers (then the reveal and scores) right.
            layout.short -> Row(Modifier.weight(1f).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                    question()
                    if (shown != null) {
                        Spacer(Modifier.height(12.dp))
                        answers()
                    }
                }
                if (shown == null) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.Center,
                    ) { answers() }
                } else {
                    LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
                        item(key = "banner") { banner(Modifier.padding(bottom = 12.dp), false) }
                        if (multiplayer) {
                            item(key = "header") { ScoreboardHeader(room, onRemovePlayer) }
                            scoreboardRows(room, stage, tall = false)
                            sharingNote(sharingNote)
                        }
                    }
                }
            }

            // Tablets show the answer and the scoreboard side by side.
            layout.expanded && multiplayer && shown != null -> Row(
                Modifier.weight(1f).padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    QuestionAndAnswers(pinned = false, question, answers, Modifier.weight(1f))
                    CappedBanner(banner, Modifier.padding(bottom = 16.dp))
                }
                Column(Modifier.widthIn(max = 560.dp).weight(0.8f).fillMaxHeight()) {
                    ScoreboardHeader(room, onRemovePlayer)
                    LazyColumn(Modifier.fillMaxSize()) {
                        scoreboardRows(room, stage, tall = true)
                        sharingNote(sharingNote)
                    }
                }
            }

            else -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                // Phones show the answer first, then move to the scores by themselves; the player can flip back.
                var tab by rememberSaveable(round.index) { mutableIntStateOf(0) }
                var settled by rememberSaveable(round.index) { mutableStateOf(false) }
                val waiting = multiplayer && shown != null && tab == 0 && !settled
                var touching by remember(round.index) { mutableStateOf(false) }
                val held by rememberUpdatedState(touching || paused)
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
                        settled = true
                        tab = 1
                    }
                }
                Column(
                    Modifier
                        .widthIn(max = 840.dp)
                        .fillMaxSize()
                        .padding(horizontal = 20.dp)
                        .then(
                            if (!waiting) {
                                Modifier
                            } else {
                                Modifier
                                    .watchTouches(round.index) { touching = it }
                                    // Taps on buttons and tabs are theirs; one anywhere else means "I have read it".
                                    .pointerInput(round.index) {
                                        detectTapGestures {
                                            settled = true
                                            tab = 1
                                        }
                                    }
                            },
                        ),
                ) {
                    if (multiplayer && shown != null) {
                        RevealTabs(tab) {
                            feedback.tap()
                            settled = true
                            tab = it
                        }
                    }
                    if (multiplayer && shown != null && tab == 1) {
                        ScoreboardHeader(room, onRemovePlayer, Modifier.padding(top = 8.dp))
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                            scoreboardRows(room, stage, tall = layout.wide)
                            sharingNote(sharingNote)
                        }
                    } else {
                        QuestionAndAnswers(pinned = round.kind == QuestionKind.FILL_IN && shown == null, question, answers, Modifier.weight(1f))
                    }
                    AnimatedVisibility(
                        visible = shown != null,
                        enter = if (reduced) fadeIn(tween(150)) else slideInVertically(tween(250)) { it } + fadeIn(tween(250)),
                    ) {
                        CappedBanner(banner, Modifier.padding(top = 8.dp, bottom = 12.dp))
                    }
                }
            }
        }
    }
}

private fun LazyListScope.sharingNote(text: String?) {
    if (text == null) return
    item(key = "sharing") {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp),
        )
    }
}

private const val HOLD_STEP_MS = 100L

/** How long a resent answer gets to be confirmed after reconnecting. */
private const val RESEND_MS = 3_000L

/** On a normal connection an answer is confirmed well within this, and mentioning it would only flicker. */
private const val SENDING_NOTE_MS = 400L

/** The reveal banner slides in under the answers and takes some of their room; by now it has. */
private const val BANNER_SETTLED_MS = 300L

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

/** The reveal banner. At large font sizes its text may not fit the space left, and scrolls. */
@Composable
private fun CappedBanner(banner: @Composable (Modifier, Boolean) -> Unit, modifier: Modifier) {
    BoxWithConstraints {
        Box(Modifier.heightIn(max = maxHeight * 0.62f)) { banner(modifier, true) }
    }
}

@Composable
private fun RevealTabs(selected: Int, onSelect: (Int) -> Unit) {
    val labels = listOf(stringResource(R.string.tab_answer), stringResource(R.string.tab_scores))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = selected == index,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size, baseShape = TagShape),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(label, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/**
 * Question on top, answers at the bottom of whatever room there is. When the two do not fit (large
 * fonts, small screens) the whole column scrolls and nothing is truncated. While an answer is being typed the
 * field is instead [pinned] above the keyboard and only the question scrolls.
 */
@Composable
private fun QuestionAndAnswers(
    pinned: Boolean,
    question: @Composable () -> Unit,
    answers: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pinned) {
        Column(modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) { question() }
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) { answers() }
        }
    } else {
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val scroll = rememberScrollState()
            Column(
                Modifier.fillMaxWidth().fadeAtTop(scroll, MaterialTheme.colorScheme.background).verticalScroll(scroll).heightIn(min = maxHeight).padding(bottom = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                question()
                Column {
                    Spacer(Modifier.height(16.dp))
                    answers()
                }
            }
        }
    }
}

/** Once scrolled, what slides away at the top fades into [ground], so a cut line reads as more to see and not as an overlap. */
private fun Modifier.fadeAtTop(scroll: ScrollState, ground: Color): Modifier = drawWithContent {
    drawContent()
    val height = minOf(scroll.value.toFloat(), 28.dp.toPx())
    if (height > 0f) drawRect(Brush.verticalGradient(listOf(ground, ground.copy(alpha = 0f)), endY = height), size = Size(size.width, height))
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
) {
    val you = room.you
    val total = you?.let { if (scoreSettled) it.score else Standings.before(it) } ?: 0
    val streak = you?.let { if (scoreSettled || it.lastRound?.correct != true) it.streak else it.streak - 1 } ?: 0
    val score by animateIntAsState(total, tween(if (Trivia.reducedMotion) 0 else 600), label = "score")
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(if (room.solo) R.string.quit_game else R.string.leave_game))
        }
        if (progress != null) progress(Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
        if (streak >= STREAK_FROM) {
            val streakText = stringResource(R.string.streak_in_a_row, streak)
            Surface(shape = TagShape, color = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary) {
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
            shape = TagShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        ) {
            Text(
                score.toString(),
                style = TriviaType.scoreNumber,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).clearAndSetSemantics { contentDescription = scoreText },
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
                Avatar(p.name, p.id, size = 30.dp, dimmed = !p.connected || !p.answered, badge = if (p.answered) ({ TickBadge(14.dp) }) else null)
            }
        }
        Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** The theme "ticket" (badge, theme name, difficulty) and the question itself. */
@Composable
private fun QuestionBlock(round: RoundState, wide: Boolean) {
    val palette = LocalThemePalettes.current[round.packId, round.packName]
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val dark = Trivia.colors.isDark
        Surface(
            shape = TagShape,
            color = if (dark) palette.unlit else palette.primary,
            contentColor = if (dark) MaterialTheme.colorScheme.onSurface else Color.White,
            border = if (dark) BorderStroke(1.dp, palette.neon) else null,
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
            style = TriviaType.question(wide, round.prompt.length),
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun AnswersBlock(
    room: RoomSnapshot,
    round: RoundState,
    chosen: String?,
    /** [chosen] is on its way; the game has not confirmed it. */
    sending: Boolean,
    online: Boolean,
    /** The lead-in: the question is there to be read and answers are not open yet. */
    reading: Boolean,
    /** False for players watching a tie-break. */
    taking: Boolean,
    correctAnswer: String?,
    locked: Boolean,
    animateReveal: Boolean,
    grid: Boolean,
    waitingForOthers: Boolean,
    onAnswer: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (round.kind == QuestionKind.MULTIPLE_CHOICE) {
            val pickers = if (correctAnswer != null && !room.solo) room.players.groupBy { it.lastRound?.answer } else emptyMap()
            val options = if (reading) AnswerTileStyle.entries.map { "" } else round.options
            val correctInView = remember { BringIntoViewRequester() }
            val pickInView = remember { BringIntoViewRequester() }
            LaunchedEffect(correctAnswer) {
                if (correctAnswer == null) return@LaunchedEffect
                // The player's own pick first and the right answer last, so that one wins when they do not both fit.
                // Follows the system's animation setting: with animations off it jumps.
                suspend fun show() {
                    pickInView.bringIntoView()
                    correctInView.bringIntoView()
                }
                withFrameNanos { }
                withFrameNanos { }
                show()
                delay(BANNER_SETTLED_MS)
                show()
            }
            val tile: @Composable (Int, Modifier) -> Unit = { index, modifier ->
                val option = options[index]
                val state = when {
                    correctAnswer != null -> when (option) {
                        correctAnswer -> TileState.CORRECT
                        chosen -> TileState.WRONG_PICK
                        else -> TileState.NEUTRAL
                    }
                    chosen != null -> if (option != chosen) TileState.FADED else if (sending) TileState.SENDING else TileState.CHOSEN
                    !taking -> TileState.NEUTRAL
                    locked -> TileState.FADED
                    !online -> TileState.NEUTRAL
                    else -> TileState.OPEN
                }
                if (reading) {
                    SkeletonTile(AnswerTileStyle.forIndex(index), modifier, minHeight = if (grid) 88.dp else 64.dp)
                } else AnswerTile(
                    style = AnswerTileStyle.forIndex(index),
                    text = option,
                    state = state,
                    onClick = { onAnswer(option) },
                    modifier = when (state) {
                        TileState.CORRECT -> modifier.bringIntoViewRequester(correctInView)
                        TileState.WRONG_PICK -> modifier.bringIntoViewRequester(pickInView)
                        else -> modifier
                    },
                    minHeight = if (grid) 88.dp else 64.dp,
                    animate = animateReveal,
                    pickers = pickers[option].orEmpty().map { TilePicker(it.name, it.id, isYou = it.id == room.youId) },
                )
            }
            val soon = stringResource(R.string.answers_soon)
            val group = if (reading) Modifier.clearAndSetSemantics { contentDescription = soon } else Modifier
            if (grid) {
                Column(group, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    options.indices.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { tile(it, Modifier.weight(1f).fillMaxHeight()) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Column(group, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    options.indices.forEach { tile(it, Modifier.fillMaxWidth()) }
                }
            }
        } else if (correctAnswer != null) {
            TypedReveal(if (room.solo) chosen else null, correctAnswer)
            if (!room.solo) WhoTyped(room, Modifier.padding(top = 12.dp))
        } else if (!taking) {
            Text(
                stringResource(R.string.tie_break_typing, playerNames(room.players.filter { round.canAnswer(it.id) }.map { it.name })),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        } else {
            TypedAnswer(round.index, chosen, sending, online, reading, locked, onAnswer)
        }
        val note = when {
            locked || !taking -> null
            sending -> {
                var slow by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    delay(SENDING_NOTE_MS)
                    slow = true
                }
                if (!online) R.string.answer_offline_sending else if (slow) R.string.answer_sending else null
            }
            !online && chosen == null -> R.string.answer_offline
            waitingForOthers -> R.string.locked_in_waiting
            else -> null
        }
        if (note != null) {
            Text(
                stringResource(note),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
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
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
