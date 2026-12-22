package io.github.huh12312.travelingtrivia.ui.setup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.HostServerDraft
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.AnswerMode
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.net.Net
import io.github.huh12312.travelingtrivia.data.Hint
import io.github.huh12312.travelingtrivia.data.QuestionProgress
import io.github.huh12312.travelingtrivia.ui.components.BottomActionBar
import io.github.huh12312.travelingtrivia.ui.components.OneTimeHint
import io.github.huh12312.travelingtrivia.ui.components.SwitchRow
import io.github.huh12312.travelingtrivia.ui.components.ThemeBadge
import io.github.huh12312.travelingtrivia.ui.components.nameLines
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold
import io.github.huh12312.travelingtrivia.ui.game.difficultyLabel
import io.github.huh12312.travelingtrivia.ui.game.hintText
import io.github.huh12312.travelingtrivia.ui.theme.LocalThemePalettes
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class SetupPurpose { SOLO, HOST, EDIT }

private val TimerChoices = listOf(10, 15, 20, 30, 45, 60)
private val AdvanceChoices = listOf(0, 5, 8, 12)

/** How many questions the current choices can actually supply, and how many of those can be typed. */
data class Availability(val matching: Int, val typable: Int)

/**
 * Phone: one scroll with the question-count slider, difficulty chips, answer mode and timer.
 * Expanded: controls on the left (70%), a live summary and the Start button on the right (30%).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameSetupScreen(
    container: AppContainer,
    purpose: SetupPurpose,
    onBack: () -> Unit,
    onChangeThemes: () -> Unit,
    onConfirm: (GameConfig) -> Unit,
) {
    val draft by container.setupDraft.collectAsStateWithLifecycle()
    val packs by container.packs.packs.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val layout = Trivia.layout
    val multiplayer = purpose != SetupPurpose.SOLO
    val palettes = LocalThemePalettes.current

    val server by container.hostServerDraft.collectAsStateWithLifecycle()
    val serverValid = !server.enabled || Net.parseAddress(server.address) != null

    val chosen = draft.packIds.mapNotNull { id -> packs?.firstOrNull { it.id == id } }
    val levels = draft.difficulties.ifEmpty { Difficulty.entries.toSet() }
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val pool = chosen.flatMap { p -> QuestionProgress.withoutFlagged(p.pack, progress.flagged).questions.filter { it.difficulty in levels } }
    val availability = Availability(pool.size, pool.count { it.fillIn })
    val actual = minOf(draft.questionCount, availability.matching)
    val canStart = chosen.isNotEmpty() && availability.matching > 0 && (purpose != SetupPurpose.HOST || serverValid)

    fun change(transform: (GameConfig) -> GameConfig) = container.setupDraft.update(transform)

    val controls: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TriviaCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.summary_themes), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
                    TextButton(onClick = onChangeThemes, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.change)) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    chosen.forEach { pack ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeBadge(palettes[pack.id, pack.name], size = 32.dp)
                            Text(pack.name, style = MaterialTheme.typography.bodyLarge, maxLines = nameLines(), overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (chosen.isEmpty()) Text(stringResource(R.string.setup_no_themes), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                }
            }

            TriviaCard(Modifier.fillMaxWidth()) {
                val countLabel = stringResource(R.string.setup_questions)
                val countState = pluralStringResource(R.plurals.questions, draft.questionCount, draft.questionCount)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(countLabel, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
                    Text(draft.questionCount.toString(), style = TriviaType.bigNumber, color = MaterialTheme.colorScheme.primary)
                }
                val slider = remember {
                    SliderState(
                        value = draft.questionCount.toFloat(),
                        steps = GameConfig.MAX_QUESTIONS - GameConfig.MIN_QUESTIONS - 1,
                        trackRange = GameConfig.MIN_QUESTIONS.toFloat()..GameConfig.MAX_QUESTIONS.toFloat(),
                    )
                }
                Slider(
                    state = slider,
                    onValueChange = { v ->
                        slider.value = v
                        change { it.copy(questionCount = v.roundToInt().coerceIn(GameConfig.MIN_QUESTIONS, GameConfig.MAX_QUESTIONS)) }
                    },
                    colors = SliderDefaults.colors(
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        inactiveTickColor = MaterialTheme.colorScheme.outline,
                    ),
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = countLabel
                        stateDescription = countState
                    },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(GameConfig.MIN_QUESTIONS.toString(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(GameConfig.MAX_QUESTIONS.toString(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            OptionCard(stringResource(R.string.summary_difficulty), stringResource(R.string.setup_difficulty_hint)) {
                Difficulty.entries.forEach { level ->
                    val on = level in draft.difficulties
                    Choice(difficultyLabel(level), on) {
                        // At least one level always stays selected.
                        change { c ->
                            val next = if (on) c.difficulties - level else c.difficulties + level
                            if (next.isEmpty()) c else c.copy(difficulties = next)
                        }
                    }
                }
            }

            OptionCard(stringResource(R.string.summary_answers), stringResource(R.string.setup_answers_hint)) {
                AnswerMode.entries.forEach { mode ->
                    Choice(answerModeLabel(mode), draft.answerMode == mode) { change { it.copy(answerMode = mode) } }
                }
            }
            val seenHints = settings?.hintsSeen
            if (seenHints != null && draft.answerMode != AnswerMode.MULTIPLE_CHOICE) {
                OneTimeHint(
                    hintText(Hint.TYPED_ANSWERS),
                    alreadySeen = Hint.TYPED_ANSWERS.name in seenHints,
                    onSeen = { container.scope.launch { container.settings.markHintSeen(Hint.TYPED_ANSWERS) } },
                )
            }

            OptionCard(
                stringResource(R.string.summary_timer),
                stringResource(if (multiplayer) R.string.setup_timer_hint_multi else R.string.setup_timer_hint_solo),
            ) {
                if (!multiplayer) Choice(stringResource(R.string.timer_none), draft.secondsPerQuestion <= 0) { change { it.copy(secondsPerQuestion = 0) } }
                TimerChoices.forEach { seconds ->
                    Choice(timerLabel(seconds), draft.secondsPerQuestion == seconds) { change { it.copy(secondsPerQuestion = seconds) } }
                }
            }

            if (multiplayer) {
                OptionCard(stringResource(R.string.summary_advance), stringResource(R.string.setup_advance_hint)) {
                    AdvanceChoices.forEach { seconds ->
                        Choice(
                            if (seconds == 0) stringResource(R.string.advance_host) else pluralStringResource(R.plurals.advance_auto, seconds, seconds),
                            draft.autoAdvanceSeconds == seconds,
                        ) { change { it.copy(autoAdvanceSeconds = seconds) } }
                    }
                }
            }

            if (multiplayer) {
                TriviaCard(Modifier.fillMaxWidth()) {
                    SwitchRow(stringResource(R.string.setup_tie_break), stringResource(R.string.setup_tie_break_hint, GameConfig.MAX_TIE_BREAKS), draft.tieBreak) { on ->
                        change { it.copy(tieBreak = on) }
                    }
                }
            }

            if (purpose == SetupPurpose.HOST) {
                RoomServerCard(
                    draft = server,
                    valid = serverValid,
                    onChange = { container.hostServerDraft.value = it },
                )
            }
        }
    }

    val note: @Composable () -> Unit = {
        val text = when {
            chosen.isEmpty() -> null
            availability.matching == 0 -> stringResource(R.string.setup_note_none)
            availability.matching < draft.questionCount ->
                pluralStringResource(R.plurals.setup_note_short, availability.matching, availability.matching)
            draft.answerMode == AnswerMode.FILL_IN && availability.typable < draft.questionCount ->
                stringResource(R.string.setup_note_typable)
            else -> null
        }
        if (text != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val confirm: @Composable (Modifier) -> Unit = { modifier ->
        TriviaButton(
            text = stringResource(
                when (purpose) {
                    SetupPurpose.SOLO -> R.string.setup_start
                    SetupPurpose.HOST -> R.string.setup_open_lobby
                    SetupPurpose.EDIT -> R.string.save
                },
            ),
            onClick = { onConfirm(draft.copy(packIds = chosen.map { it.id })) },
            modifier = modifier,
            enabled = canStart,
            icon = if (purpose == SetupPurpose.EDIT) Icons.Rounded.Check else Icons.Rounded.PlayArrow,
        )
    }

    TriviaScaffold(
        title = stringResource(if (purpose == SetupPurpose.EDIT) R.string.setup_title_edit else R.string.setup_title),
        onBack = onBack,
        bottomBar = {
            if (!layout.expanded) {
                BottomActionBar {
                    Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        note()
                        confirm(Modifier.fillMaxWidth())
                    }
                }
            }
        },
    ) { padding ->
        if (layout.expanded) {
            Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(0.7f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) { controls() }
                Column(Modifier.weight(0.3f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TriviaCard(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, border = null) {
                        Text(stringResource(R.string.setup_summary), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                        Spacer(Modifier.height(12.dp))
                        ConfigSummary(draft, chosen.map { it.name }, multiplayer, actualQuestions = actual.takeIf { canStart })
                    }
                    note()
                    confirm(Modifier.fillMaxWidth())
                }
            }
        } else {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
                    controls()
                }
            }
        }
    }
}

/**
 * Collapsed by default: hosting on this device is the normal way to play. Opened, it lets the host create
 * the room on a separately run room server so friends on other networks can reach it.
 */
@Composable
private fun RoomServerCard(draft: HostServerDraft, valid: Boolean, onChange: (HostServerDraft) -> Unit) {
    var open by rememberSaveable { mutableStateOf(draft.enabled) }
    val toggleLabel = stringResource(if (open) R.string.setup_server_collapse else R.string.setup_server_expand)
    TriviaCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = toggleLabel) { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.setup_server_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(visible = open) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.setup_server_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = draft.enabled, role = Role.Switch) { onChange(draft.copy(enabled = it)) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.setup_server_switch), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Switch(checked = draft.enabled, onCheckedChange = null)
                }
                if (draft.enabled) {
                    val showError = !valid && draft.address.isNotBlank()
                    OutlinedTextField(
                        value = draft.address,
                        onValueChange = { onChange(draft.copy(address = it.trim().take(200))) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.setup_server_address)) },
                        placeholder = { Text(stringResource(R.string.setup_server_placeholder)) },
                        isError = showError,
                        supportingText = {
                            Text(stringResource(if (showError) R.string.setup_server_error else R.string.setup_server_support))
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionCard(title: String, hint: String, choices: @Composable () -> Unit) {
    TriviaCard(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { choices() }
    }
}

/** A 48dp chip; the tick means "on" so selection never relies on colour. */
@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }) else null,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = Modifier.heightIn(min = 48.dp),
    )
}
