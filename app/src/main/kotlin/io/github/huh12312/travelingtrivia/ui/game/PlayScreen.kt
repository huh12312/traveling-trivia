package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
 * Nothing on the question side animates in: the engine's clock is already running when the snapshot
 * arrives, so the question and the inputs are usable on the first frame.
 */
@Composable
fun PlayScreen(
    active: GameUi.Active,
    flagged: Boolean,
    onToggleFlag: () -> Unit,
    feedback: Feedback,
    onAnswer: (String) -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    val room = active.room
    val round = room.round ?: return
    val layout = Trivia.layout
    val reduced = Trivia.reducedMotion
    val multiplayer = !room.solo
    val reveal = round.reveal.takeIf { room.phase == RoomPhase.REVEAL }

    // 400 ms hold before the answer shows, once per question.
    var revealShown by rememberSaveable(round.index) { mutableStateOf(false) }
    var animateReveal by remember(round.index) { mutableStateOf(false) }
    LaunchedEffect(round.index, reveal != null) {
        if (reveal != null && !revealShown) {
            if (!reduced) delay(400)
            animateReveal = true
            revealShown = true
            val result = room.you?.lastRound
            if (result?.correct == true) feedback.correct() else feedback.wrong()
        }
    }
    val shown = reveal?.takeIf { revealShown }

    // Lock in on the tap itself rather than waiting for the server to echo it back.
    var pending by rememberSaveable(round.index) { mutableStateOf<String?>(null) }
    val chosen = round.yourAnswer ?: pending
    val answer: (String) -> Unit = { text ->
        if (chosen == null && reveal == null) {
            pending = text
            feedback.lockIn()
            onAnswer(text)
        }
    }

    val timed = round.durationMs > 0
    val remaining by rememberRemainingMs(active.receivedAt + round.remainingMs, running = timed && reveal == null)

    val advance: Advance? = shown?.let {
        val autoLeft by rememberRemainingMs(active.receivedAt + it.autoAdvanceMs, running = it.autoAdvanceMs > 0)
        val autoSeconds = if (it.autoAdvanceMs > 0) ((autoLeft + 999) / 1000).toInt() else null
        val last = round.index + 1 >= (room.game?.totalQuestions ?: Int.MAX_VALUE)
        if (room.isHost) {
            Advance.Button(last = last, autoSeconds = autoSeconds)
        } else {
            Advance.Waiting(room.players.firstOrNull { p -> p.id == room.hostId }?.name.orEmpty(), autoSeconds)
        }
    }

    val banner: @Composable (Modifier) -> Unit = { modifier ->
        if (shown != null && advance != null) {
            RevealBanner(
                roundIndex = round.index,
                kind = round.kind,
                result = room.you?.lastRound,
                correctAnswer = shown.correctAnswer,
                explanation = shown.explanation,
                flagged = flagged,
                onToggleFlag = onToggleFlag,
                advance = advance,
                onNext = onNext,
                modifier = modifier,
            )
        }
    }
    val question: @Composable () -> Unit = { QuestionBlock(round, wide = layout.wide && !layout.short) }
    val answers: @Composable () -> Unit = {
        AnswersBlock(
            round = round,
            chosen = chosen,
            correctAnswer = shown?.correctAnswer,
            locked = reveal != null,
            animateReveal = animateReveal,
            // Beside the reveal on a phone held sideways the tiles share half the width: stack them so words stay whole.
            grid = layout.tileGrid && !(layout.short && shown != null),
            waitingForOthers = multiplayer && chosen != null && reveal == null,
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
        GameTopBar(room, round, onClose)
        Box(Modifier.padding(horizontal = 20.dp).height(28.dp), contentAlignment = Alignment.Center) {
            if (timed && reveal == null) TimerBar(remaining, round.durationMs)
        }
        if (multiplayer && reveal == null) PresenceStrip(room, Modifier.padding(horizontal = 20.dp))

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
                        item(key = "banner") { banner(Modifier.padding(bottom = 12.dp)) }
                        if (multiplayer) {
                            item(key = "header") { ScoreboardHeader(room) }
                            scoreboardRows(room, stage, tall = false)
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
                    QuestionAndAnswers(round, question, answers, Modifier.weight(1f))
                    banner(Modifier.padding(bottom = 16.dp))
                }
                Column(Modifier.widthIn(max = 560.dp).weight(0.8f).fillMaxHeight()) {
                    ScoreboardHeader(room)
                    LazyColumn(Modifier.fillMaxSize()) { scoreboardRows(room, stage, tall = true) }
                }
            }

            else -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 840.dp).fillMaxSize().padding(horizontal = 20.dp)) {
                    // Phones show the answer first, then move to the scores by themselves; the player can flip back.
                    var tab by rememberSaveable(round.index) { mutableIntStateOf(0) }
                    var touched by rememberSaveable(round.index) { mutableStateOf(false) }
                    if (multiplayer && shown != null) {
                        LaunchedEffect(round.index) {
                            if (tab == 0 && !touched) {
                                delay(2_500)
                                if (!touched) tab = 1
                            }
                        }
                        RevealTabs(tab) {
                            touched = true
                            tab = it
                        }
                    }
                    if (multiplayer && shown != null && tab == 1) {
                        ScoreboardHeader(room, Modifier.padding(top = 8.dp))
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) { scoreboardRows(room, stage, tall = layout.wide) }
                    } else {
                        QuestionAndAnswers(round, question, answers, Modifier.weight(1f))
                    }
                    AnimatedVisibility(
                        visible = shown != null,
                        enter = if (reduced) fadeIn(tween(150)) else slideInVertically(tween(250)) { it } + fadeIn(tween(250)),
                    ) {
                        // At large font sizes the banner may be taller than the space left: it scrolls rather than clips.
                        BoxWithConstraints {
                            Box(Modifier.heightIn(max = maxHeight * 0.62f).verticalScroll(rememberScrollState())) {
                                banner(Modifier.padding(top = 8.dp, bottom = 12.dp))
                            }
                        }
                    }
                }
            }
        }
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
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(label, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/**
 * Question on top, answers at the bottom of whatever room there is. When the two do not fit (large
 * fonts, small screens) the whole column scrolls and nothing is truncated. A typed question instead pins
 * the field above the keyboard and lets only the question scroll.
 */
@Composable
private fun QuestionAndAnswers(
    round: RoundState,
    question: @Composable () -> Unit,
    answers: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (round.kind == QuestionKind.FILL_IN) {
        Column(modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) { question() }
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) { answers() }
        }
    } else {
        BoxWithConstraints(modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(bottom = 12.dp),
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

@Composable
private fun GameTopBar(room: RoomSnapshot, round: RoundState, onClose: () -> Unit) {
    val total = room.game?.totalQuestions ?: (round.index + 1)
    val you = room.you
    val score by animateIntAsState(you?.score ?: 0, tween(if (Trivia.reducedMotion) 0 else 600), label = "score")
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(if (room.solo) R.string.quit_game else R.string.leave_game))
        }
        Text(
            stringResource(R.string.question_progress, round.index + 1, total),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (you != null && you.streak >= 3) {
            val streakText = stringResource(R.string.streak_in_a_row, you.streak)
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp).clearAndSetSemantics { contentDescription = streakText },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(Icons.Rounded.Whatshot, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(you.streak.toString(), style = TriviaType.scoreNumber)
                }
            }
        }
        val scoreText = pluralStringResource(R.plurals.points_spoken, you?.score ?: 0, you?.score ?: 0)
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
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
private fun PresenceStrip(room: RoomSnapshot, modifier: Modifier = Modifier) {
    val answered = room.players.count { it.answered }
    val summary = stringResource(R.string.presence_answered, answered, room.players.size)
    Row(
        modifier.fillMaxWidth().padding(bottom = 8.dp).clearAndSetSemantics { contentDescription = summary },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            room.players.forEach { p ->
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
        Surface(shape = CircleShape, color = palette.primary, contentColor = androidx.compose.ui.graphics.Color.White) {
            Row(
                Modifier.padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemeBadge(palette.copy(primary = androidx.compose.ui.graphics.Color.Transparent), size = 28.dp)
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
    round: RoundState,
    chosen: String?,
    correctAnswer: String?,
    locked: Boolean,
    animateReveal: Boolean,
    grid: Boolean,
    waitingForOthers: Boolean,
    onAnswer: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (round.kind == QuestionKind.MULTIPLE_CHOICE) {
            val tile: @Composable (Int, Modifier) -> Unit = { index, modifier ->
                val option = round.options[index]
                val state = when {
                    correctAnswer != null -> when (option) {
                        correctAnswer -> TileState.CORRECT
                        chosen -> TileState.WRONG_PICK
                        else -> TileState.NEUTRAL
                    }
                    chosen != null -> if (option == chosen) TileState.CHOSEN else TileState.FADED
                    locked -> TileState.FADED
                    else -> TileState.OPEN
                }
                AnswerTile(
                    style = AnswerTileStyle.forIndex(index),
                    text = option,
                    state = state,
                    onClick = { onAnswer(option) },
                    modifier = modifier,
                    minHeight = if (grid) 88.dp else 64.dp,
                    animate = animateReveal,
                )
            }
            if (grid) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    round.options.indices.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { tile(it, Modifier.weight(1f).fillMaxHeight()) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    round.options.indices.forEach { tile(it, Modifier.fillMaxWidth()) }
                }
            }
        } else if (correctAnswer != null) {
            TypedReveal(chosen, correctAnswer)
        } else {
            TypedAnswer(round.index, chosen, locked, onAnswer)
        }
        if (waitingForOthers) {
            Text(
                stringResource(R.string.locked_in_waiting),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

/** One 56dp field, focused as soon as the question appears; the keyboard's action key submits. */
@Composable
private fun TypedAnswer(roundIndex: Int, chosen: String?, locked: Boolean, onAnswer: (String) -> Unit) {
    var text by rememberSaveable(roundIndex) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val done = chosen != null || locked
    LaunchedEffect(roundIndex, done) {
        if (done) keyboard?.hide() else runCatching { focus.requestFocus() }
    }
    val submit = {
        val answer = text.trim()
        if (answer.isNotEmpty() && !done) onAnswer(answer)
    }
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = chosen ?: text,
            onValueChange = { if (!done) text = it.take(80) },
            enabled = !done,
            singleLine = true,
            textStyle = TriviaType.answer,
            label = { Text(stringResource(if (chosen != null) R.string.typed_locked_label else R.string.typed_label)) },
            shape = TileShape,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                if (chosen != null) {
                    Icon(Icons.Rounded.Lock, contentDescription = null)
                } else {
                    FilledIconButton(onClick = submit, enabled = text.isNotBlank() && !done, modifier = Modifier.padding(end = 4.dp)) {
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
