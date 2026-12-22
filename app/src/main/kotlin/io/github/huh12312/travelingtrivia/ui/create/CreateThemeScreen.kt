package io.github.huh12312.travelingtrivia.ui.create

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.game.GenerationUi
import io.github.huh12312.travelingtrivia.llm.GenerationProgress
import io.github.huh12312.travelingtrivia.llm.GenerationRequest
import io.github.huh12312.travelingtrivia.llm.LlmDefaults
import io.github.huh12312.travelingtrivia.ui.components.BottomActionBar
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.LoadingBox
import io.github.huh12312.travelingtrivia.ui.components.MessageBox
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold
import io.github.huh12312.travelingtrivia.ui.game.difficultyLabel

private val PerDifficultyChoices = listOf(5, 10, 15, 25)

/**
 * Create a theme, or add questions to one, with the player's own AI key. The request runs in the
 * application scope, so this screen only reflects [GenerationUi]: leaving and coming back picks up
 * wherever it is (form, progress, review or error).
 *
 * @param packId an existing theme to extend, or null for a new one
 */
@Composable
fun CreateThemeScreen(
    container: AppContainer,
    packId: String?,
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit,
) {
    val ui by container.generation.ui.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val packs by container.packs.packs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val existing = packId?.let { id -> packs?.firstOrNull { it.id == id } }

    // The form lives above the state switch so it survives a failed or cancelled attempt.
    var name by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var perDifficulty by rememberSaveable { mutableIntStateOf(10) }
    var webResearch by rememberSaveable { mutableStateOf(true) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var needKey by rememberSaveable { mutableStateOf(false) }
    var confirmCancel by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }

    val title = when (val state = ui) {
        is GenerationUi.Review -> stringResource(R.string.create_review_title)
        is GenerationUi.Running -> state.request.existing?.let { stringResource(R.string.create_title_add, it.name) } ?: stringResource(R.string.create_title)
        else -> existing?.let { stringResource(R.string.create_title_add, it.name) } ?: stringResource(R.string.create_title)
    }

    fun request() = GenerationRequest(
        themeName = existing?.name ?: name.trim(),
        notes = notes.trim(),
        perDifficulty = perDifficulty,
        existing = existing?.pack,
        webResearch = webResearch,
    )

    TriviaScaffold(
        title = title,
        onBack = onBack,
        bottomBar = {
            when (val state = ui) {
                GenerationUi.Idle -> BottomActionBar {
                    TriviaButton(
                        stringResource(R.string.create_button),
                        onClick = { confirm = true },
                        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                        enabled = (existing != null || name.trim().length >= 2) && (packId == null || existing != null),
                        icon = Icons.Rounded.AutoAwesome,
                    )
                }
                is GenerationUi.Review -> BottomActionBar {
                    Row(Modifier.widthIn(max = 640.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TriviaButton(stringResource(R.string.discard), onClick = { confirmDiscard = true }, kind = ButtonKind.OUTLINED, enabled = !state.saving)
                        TriviaButton(
                            pluralStringResource(R.plurals.create_save, state.questions.size, state.questions.size),
                            onClick = {
                                container.generation.save { _, count ->
                                    Toast.makeText(context, resources.getQuantityString(R.plurals.create_saved, count, count), Toast.LENGTH_SHORT).show()
                                    onBack()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = state.questions.isNotEmpty() && !state.saving,
                            icon = Icons.Rounded.Check,
                        )
                    }
                }
                else -> Unit
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            when (val state = ui) {
                GenerationUi.Idle -> when {
                    settings == null || packs == null -> LoadingBox()
                    packId != null && existing == null -> MessageBox(
                        title = stringResource(R.string.create_missing_title),
                        body = stringResource(R.string.create_missing_body),
                        icon = Icons.Rounded.ErrorOutline,
                    )
                    else -> RequestForm(
                        existingName = existing?.name,
                        existingCount = existing?.pack?.questions?.size ?: 0,
                        name = name,
                        onName = { name = it.take(60) },
                        notes = notes,
                        onNotes = { notes = it.take(300) },
                        perDifficulty = perDifficulty,
                        onPerDifficulty = { perDifficulty = it },
                        webResearch = webResearch,
                        onWebResearch = { webResearch = it },
                        providerLine = settings?.let { s ->
                            stringResource(R.string.create_provider_line, s.provider.displayName, s.modelFor(s.provider).ifBlank { LlmDefaults.defaultModel(s.provider) })
                        }.orEmpty(),
                        onOpenAiSettings = onOpenAiSettings,
                    )
                }
                is GenerationUi.Running -> RunningView(state) { confirmCancel = true }
                is GenerationUi.Review -> ReviewList(state, onRemove = container.generation::removeQuestion)
                is GenerationUi.Failed -> MessageBox(
                    title = stringResource(R.string.create_failed_title),
                    body = state.message,
                    icon = Icons.Rounded.ErrorOutline,
                    modifier = Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState()),
                ) {
                    TriviaButton(
                        stringResource(R.string.try_again),
                        onClick = { if (!container.generation.start(state.request)) needKey = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TriviaButton(stringResource(R.string.create_change_request), onClick = {
                        // Put the failed request back in the form.
                        if (state.request.existing == null) name = state.request.themeName
                        notes = state.request.notes
                        perDifficulty = state.request.perDifficulty
                        webResearch = state.request.webResearch
                        container.generation.discard()
                    }, modifier = Modifier.fillMaxWidth(), kind = ButtonKind.TONAL)
                    TriviaButton(stringResource(R.string.create_open_ai_settings), onClick = onOpenAiSettings, modifier = Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINED)
                }
            }
        }
    }

    if (confirm) {
        val s = settings
        AlertDialog(
            onDismissRequest = { confirm = false },
            icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
            title = { Text(stringResource(R.string.create_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.create_confirm_body,
                        s?.provider?.displayName.orEmpty(),
                        perDifficulty * Difficulty.entries.size,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    if (!container.generation.start(request())) needKey = true
                }) { Text(stringResource(R.string.create_confirm_go)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (needKey) {
        AlertDialog(
            onDismissRequest = { needKey = false },
            title = { Text(stringResource(R.string.create_need_key_title)) },
            text = { Text(stringResource(R.string.create_need_key_body, settings?.provider?.displayName.orEmpty())) },
            confirmButton = {
                TextButton(onClick = {
                    needKey = false
                    onOpenAiSettings()
                }) { Text(stringResource(R.string.create_open_ai_settings)) }
            },
            dismissButton = { TextButton(onClick = { needKey = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text(stringResource(R.string.create_cancel_title)) },
            text = { Text(stringResource(R.string.create_cancel_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmCancel = false
                    container.generation.cancel()
                }) { Text(stringResource(R.string.create_cancel_go)) }
            },
            dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text(stringResource(R.string.create_keep_going)) } },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.create_discard_title)) },
            text = { Text(stringResource(R.string.create_discard_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    container.generation.discard()
                }) { Text(stringResource(R.string.discard)) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RequestForm(
    existingName: String?,
    existingCount: Int,
    name: String,
    onName: (String) -> Unit,
    notes: String,
    onNotes: (String) -> Unit,
    perDifficulty: Int,
    onPerDifficulty: (Int) -> Unit,
    webResearch: Boolean,
    onWebResearch: (Boolean) -> Unit,
    providerLine: String,
    onOpenAiSettings: () -> Unit,
) {
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            if (existingName != null) {
                pluralStringResource(R.plurals.create_intro_add, existingCount, existingName, existingCount)
            } else {
                stringResource(R.string.create_intro)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TriviaCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (existingName == null) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = onName,
                        singleLine = true,
                        label = { Text(stringResource(R.string.create_name_label)) },
                        placeholder = { Text(stringResource(R.string.create_name_placeholder)) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = onNotes,
                    label = { Text(stringResource(R.string.create_notes_label)) },
                    placeholder = { Text(stringResource(R.string.create_notes_placeholder)) },
                    minLines = 2,
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        TriviaCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.create_per_difficulty), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(
                stringResource(R.string.create_per_difficulty_hint, perDifficulty * Difficulty.entries.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PerDifficultyChoices.forEach { n ->
                    FilterChip(
                        selected = perDifficulty == n,
                        onClick = { onPerDifficulty(n) },
                        label = { Text(n.toString(), style = MaterialTheme.typography.labelLarge) },
                        leadingIcon = if (perDifficulty == n) ({ Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }) else null,
                        modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 64.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = webResearch, role = Role.Switch, onValueChange = onWebResearch),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.create_web_research), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.create_web_research_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = webResearch, onCheckedChange = null)
            }
        }
        TriviaCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.create_provider), style = MaterialTheme.typography.titleMedium)
                    Text(providerLine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onOpenAiSettings, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.change)) }
            }
        }
    }
}

/** The named stages (Researching, Writing, Checking) as a checklist with the generator's live status line. */
@Composable
private fun RunningView(state: GenerationUi.Running, onCancel: () -> Unit) {
    Column(
        Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.create_running_title, state.request.themeName),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        TriviaCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                GenerationProgress.Stage.entries.forEach { stage ->
                    val active = state.stage == stage
                    val done = stage in state.done || (state.stage != null && stage.ordinal < state.stage.ordinal)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                            when {
                                active -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                                done -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                else -> Icon(Icons.Rounded.RadioButtonUnchecked, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(
                                    when (stage) {
                                        GenerationProgress.Stage.RESEARCHING -> R.string.create_stage_research
                                        GenerationProgress.Stage.WRITING -> R.string.create_stage_write
                                        GenerationProgress.Stage.CHECKING -> R.string.create_stage_check
                                    },
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (active || done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (active && state.message.isNotBlank()) {
                                Text(
                                    state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                )
                            }
                        }
                    }
                }
                if (state.stage == null) {
                    Text(stringResource(R.string.create_starting), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text(stringResource(R.string.create_running_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TriviaButton(stringResource(R.string.cancel), onCancel, kind = ButtonKind.OUTLINED)
    }
}

/** Everything that was written, grouped by difficulty. Each question opens to show its details and can be deleted. */
@Composable
private fun ReviewList(state: GenerationUi.Review, onRemove: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        Modifier.widthIn(max = 640.dp).fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "summary") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(state.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                Text(
                    pluralStringResource(R.plurals.create_review_summary, state.questions.size, state.questions.size) +
                        if (state.dropped > 0) " " + pluralStringResource(R.plurals.create_review_dropped, state.dropped, state.dropped) else "",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(R.string.create_review_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Difficulty.entries.forEach { level ->
            val group = state.questions.filter { it.difficulty == level }
            if (group.isNotEmpty()) {
                item(key = "h-${level.name}") {
                    Text(
                        stringResource(R.string.create_review_group, difficultyLabel(level), group.size),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp).semantics { heading() },
                    )
                }
                items(group, key = { it.id }) { q ->
                    QuestionCard(
                        q = q,
                        expanded = expanded == q.id,
                        onToggle = { expanded = if (expanded == q.id) null else q.id },
                        onRemove = { onRemove(q.id) },
                        enabled = !state.saving,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuestionCard(q: Question, expanded: Boolean, onToggle: () -> Unit, onRemove: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    val toggleLabel = stringResource(if (expanded) R.string.create_review_collapse else R.string.create_review_expand)
    TriviaCard(modifier.fillMaxWidth(), padding = PaddingValues(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = toggleLabel, onClick = onToggle),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(q.prompt, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onRemove, enabled = enabled) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.create_review_delete))
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column(Modifier.padding(end = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.reveal_answer_is, q.answer), style = MaterialTheme.typography.titleMedium)
                if (q.aliases.isNotEmpty()) {
                    Text(stringResource(R.string.create_review_aliases, q.aliases.joinToString(", ")), style = MaterialTheme.typography.bodyMedium)
                }
                Text(stringResource(R.string.create_review_wrong, q.distractors.joinToString(", ")), style = MaterialTheme.typography.bodyMedium)
                if (q.explanation.isNotBlank()) {
                    Text(q.explanation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    stringResource(if (q.fillIn) R.string.create_review_typable else R.string.create_review_mc_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
