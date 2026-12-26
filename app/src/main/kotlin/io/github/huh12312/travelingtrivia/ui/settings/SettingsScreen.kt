package io.github.huh12312.travelingtrivia.ui.settings

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.data.AppSettings
import io.github.huh12312.travelingtrivia.data.Appearance
import io.github.huh12312.travelingtrivia.data.NameGenerator
import io.github.huh12312.travelingtrivia.llm.LlmDefaults
import io.github.huh12312.travelingtrivia.llm.LlmProvider
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.ChipRow
import io.github.huh12312.travelingtrivia.ui.components.ChoiceChip
import io.github.huh12312.travelingtrivia.ui.components.FieldFrame
import io.github.huh12312.travelingtrivia.ui.components.LoadingBox
import io.github.huh12312.travelingtrivia.ui.components.SectionTitle
import io.github.huh12312.travelingtrivia.ui.components.SwitchRow
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaDialog
import io.github.huh12312.travelingtrivia.ui.components.TriviaField
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold
import io.github.huh12312.travelingtrivia.ui.components.fieldColors
import io.github.huh12312.travelingtrivia.ui.components.fieldEdge
import io.github.huh12312.travelingtrivia.ui.components.flushStart
import io.github.huh12312.travelingtrivia.ui.setup.timerLabel
import io.github.huh12312.travelingtrivia.ui.theme.TagShape
import io.github.huh12312.travelingtrivia.ui.theme.TileShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SettingsSection(val title: Int, val icon: ImageVector) {
    PLAYER(R.string.settings_player, Icons.Rounded.Person),
    APPEARANCE(R.string.settings_appearance, Icons.Rounded.Contrast),
    PLAY(R.string.settings_play, Icons.Rounded.SportsEsports),
    VOICE(R.string.settings_voice, Icons.Rounded.RecordVoiceOver),
    AI(R.string.settings_ai, Icons.Rounded.AutoAwesome),
    HELP(R.string.settings_help, Icons.AutoMirrored.Rounded.HelpOutline),
    UPDATES(R.string.settings_updates, Icons.Rounded.SystemUpdate),
    ABOUT(R.string.settings_about, Icons.Rounded.Info),
}

private val TimerChoices = listOf(0, 10, 15, 20, 30, 45, 60)

/** A list on phones; list and detail side by side on expanded screens. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    initialSection: SettingsSection?,
    onBack: () -> Unit,
    onHowToPlay: () -> Unit,
    onFlagged: () -> Unit,
) {
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val update by container.updater.state.collectAsStateWithLifecycle()
    val ai: AiSettingsViewModel = viewModel()
    val layout = Trivia.layout
    var selected by rememberSaveable { mutableStateOf(initialSection ?: SettingsSection.PLAYER) }

    TriviaScaffold(title = stringResource(R.string.home_settings), onBack = onBack) { padding ->
        val current = settings
        if (current == null) {
            LoadingBox(Modifier.padding(padding))
            return@TriviaScaffold
        }
        val section: @Composable (SettingsSection) -> Unit = { which ->
            when (which) {
                SettingsSection.PLAYER -> PlayerSection(container, current)
                SettingsSection.APPEARANCE -> AppearanceSection(container, current)
                SettingsSection.PLAY -> PlaySection(container, current)
                SettingsSection.VOICE -> VoiceSection(container, current)
                SettingsSection.AI -> AiSection(ai, current)
                SettingsSection.HELP -> HelpSection(progress.flagged.size, onHowToPlay, onFlagged)
                SettingsSection.UPDATES -> UpdatesSection(container, current.automaticUpdateCheck)
                SettingsSection.ABOUT -> AboutSection()
            }
        }
        if (layout.expanded) {
            Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.widthIn(max = 320.dp).weight(0.35f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    update.release?.takeIf { selected != SettingsSection.UPDATES }?.let { release ->
                        UpdateBanner(release.version) { selected = SettingsSection.UPDATES }
                        Spacer(Modifier.height(6.dp))
                    }
                    SettingsSection.entries.forEach { s ->
                        val on = s == selected
                        Surface(
                            shape = TileShape,
                            color = if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            contentColor = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(selected = on, role = Role.Tab) { selected = s },
                        ) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Icon(s.icon, contentDescription = null)
                                Text(stringResource(s.title), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
                Column(Modifier.weight(0.65f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                    Column(Modifier.widthIn(max = 640.dp)) {
                        SectionHeader(selected)
                        section(selected)
                    }
                }
            }
        } else {
            val aiAnchor = remember { BringIntoViewRequester() }
            val updatesAnchor = remember { BringIntoViewRequester() }
            val scope = rememberCoroutineScope()
            LaunchedEffect(initialSection) {
                if (initialSection == SettingsSection.AI) aiAnchor.bringIntoView()
            }
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    update.release?.let { release ->
                        UpdateBanner(release.version) { scope.launch { updatesAnchor.bringIntoView() } }
                    }
                    SettingsSection.entries.forEach { s ->
                        val anchor = when (s) {
                            SettingsSection.AI -> Modifier.bringIntoViewRequester(aiAnchor)
                            SettingsSection.UPDATES -> Modifier.bringIntoViewRequester(updatesAnchor)
                            else -> Modifier
                        }
                        Column(anchor) {
                            SectionHeader(s)
                            section(s)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(section: SettingsSection) {
    Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(section.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        SectionTitle(stringResource(section.title))
    }
}

@Composable
private fun PlayerSection(container: AppContainer, settings: AppSettings) {
    var name by rememberSaveable(settings.playerName) { mutableStateOf(settings.playerName) }
    val clean = NameGenerator.clean(name)
    TriviaCard(Modifier.fillMaxWidth()) {
        TriviaField(
            value = name,
            onValueChange = { name = it.take(NameGenerator.MAX_LENGTH) },
            singleLine = true,
            label = stringResource(R.string.name_label),
            supporting = stringResource(R.string.name_hint),
            trailingIcon = {
                IconButton(onClick = { name = NameGenerator.random(Random.Default) }) {
                    Icon(Icons.Rounded.Casino, contentDescription = stringResource(R.string.name_random))
                }
            },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        if (clean.isNotEmpty() && clean != settings.playerName) {
            Spacer(Modifier.height(8.dp))
            TriviaButton(
                stringResource(R.string.settings_save_name),
                onClick = { container.scope.launch { container.settings.setPlayerName(clean) } },
                kind = ButtonKind.TONAL,
                minHeight = 48.dp,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceSection(container: AppContainer, settings: AppSettings) {
    TriviaCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.appearance_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        ChipRow(Modifier.selectableGroup()) {
            Appearance.entries.forEach { choice ->
                val label = when (choice) {
                    Appearance.NEON -> R.string.appearance_neon
                    Appearance.LIGHT -> R.string.appearance_light
                    Appearance.SYSTEM -> R.string.appearance_system
                }
                ChoiceChip(stringResource(label), settings.appearance == choice) {
                    container.scope.launch { container.settings.setAppearance(choice) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaySection(container: AppContainer, settings: AppSettings) {
    TriviaCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.settings_timer), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.settings_timer_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        ChipRow {
            TimerChoices.forEach { seconds ->
                val on = settings.lastSetup.secondsPerQuestion == seconds || (seconds == 0 && settings.lastSetup.secondsPerQuestion < 0)
                ChoiceChip(if (seconds == 0) timerLabel(0) else stringResource(R.string.timer_chip, seconds), on, spoken = timerLabel(seconds)) { container.scope.launch { container.settings.setSecondsPerQuestion(seconds) } }
            }
        }
        Spacer(Modifier.height(12.dp))
        SwitchRow(stringResource(R.string.settings_haptics), stringResource(R.string.settings_haptics_hint), settings.haptics) { on ->
            container.scope.launch { container.settings.setHaptics(on) }
        }
        SwitchRow(stringResource(R.string.settings_sound), stringResource(R.string.settings_sound_hint), settings.sound) { on ->
            container.scope.launch { container.settings.setSound(on) }
        }
    }
}

@Composable
private fun HelpSection(flaggedCount: Int, onHowToPlay: () -> Unit, onFlagged: () -> Unit) {
    TriviaCard(Modifier.fillMaxWidth(), padding = PaddingValues(vertical = 8.dp)) {
        LinkRow(stringResource(R.string.how_title), stringResource(R.string.settings_how_hint), onHowToPlay)
        LinkRow(
            stringResource(R.string.flagged_title),
            if (flaggedCount == 0) stringResource(R.string.flagged_none) else pluralStringResource(R.plurals.questions, flaggedCount, flaggedCount),
            onFlagged,
        )
    }
}

@Composable
private fun LinkRow(title: String, hint: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AiSection(vm: AiSettingsViewModel, settings: AppSettings) {
    val state by vm.state.collectAsStateWithLifecycle()
    val provider = settings.provider
    val masked = state.maskedKeys
    // Deliberately not saved across process death: a pasted key should not sit in saved instance state.
    val draftKey = remember(provider) { TextFieldState() }
    var showKey by rememberSaveable(provider) { mutableStateOf(false) }
    var replacing by rememberSaveable(provider) { mutableStateOf(false) }
    var confirmRemove by rememberSaveable(provider) { mutableStateOf(false) }
    var model by rememberSaveable(provider) { mutableStateOf(settings.modelFor(provider)) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.settings_ai_intro), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

        TriviaCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_ai_provider), style = MaterialTheme.typography.titleMedium)
            LlmProvider.entries.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected = p == provider, role = Role.RadioButton) { vm.setProvider(p) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RadioButton(selected = p == provider, onClick = null)
                    Column(Modifier.weight(1f)) {
                        Text(p.displayName, style = MaterialTheme.typography.bodyLarge)
                        if (masked?.containsKey(p) == true) {
                            Text(stringResource(R.string.settings_ai_key_saved), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        TriviaCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_ai_key, provider.displayName), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            val saved = masked?.get(provider)
            when {
                masked == null -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                saved != null && !replacing -> {
                    Text(saved, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
                    Text(stringResource(R.string.settings_ai_key_stored), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TriviaButton(stringResource(R.string.settings_ai_test), onClick = { vm.testKey(provider) }, kind = ButtonKind.TONAL, minHeight = 48.dp, enabled = state.test != KeyTest.Testing)
                        TextButton(onClick = { replacing = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.settings_ai_replace)) }
                        TextButton(onClick = { confirmRemove = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.remove)) }
                    }
                    KeyTestResult(state.test)
                }
                else -> {
                    // Before there is anything to see: "show key" can be on while the field is still empty.
                    if (showKey || draftKey.text.isNotEmpty()) KeepOffScreenshots()
                    val interaction = remember { MutableInteractionSource() }
                    FieldFrame(Modifier, stringResource(R.string.settings_ai_key_where, LlmDefaults.keyHint(provider)), isError = false) { SecureTextField(
                        state = draftKey,
                        label = { Text(stringResource(R.string.settings_ai_key_label)) },
                        interactionSource = interaction,
                        shape = TagShape,
                        colors = fieldColors(),
                        textObfuscationMode = if (showKey) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = stringResource(if (showKey) R.string.settings_ai_hide_key else R.string.settings_ai_show_key),
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth().fieldEdge(interaction),
                    ) }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TriviaButton(
                            stringResource(R.string.settings_ai_save_key),
                            onClick = {
                                vm.saveKey(provider, draftKey.text.toString().trim())
                                draftKey.clearText()
                                showKey = false
                                replacing = false
                            },
                            enabled = draftKey.text.isNotBlank(),
                            minHeight = 48.dp,
                        )
                        if (replacing) TextButton(onClick = { replacing = false; draftKey.clearText() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }
        }

        TriviaCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_ai_model), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            TriviaField(
                value = model,
                onValueChange = {
                    model = it.trim()
                    vm.setModel(provider, model)
                },
                singleLine = true,
                label = stringResource(R.string.settings_ai_model_label),
                placeholder = LlmDefaults.defaultModel(provider),
                supporting = stringResource(R.string.settings_ai_model_default, LlmDefaults.defaultModel(provider)),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            TriviaButton(
                stringResource(R.string.settings_ai_choose_model),
                onClick = { vm.loadModels(provider) },
                kind = ButtonKind.TONAL,
                minHeight = 48.dp,
                enabled = masked?.containsKey(provider) == true,
            )
        }
    }

    if (confirmRemove) {
        TriviaDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.settings_ai_remove_title, provider.displayName)) },
            text = { Text(stringResource(R.string.settings_ai_remove_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    vm.removeKey(provider)
                }) { Text(stringResource(R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (state.models != ModelList.Hidden) {
        ModelPickerDialog(
            state = state.models,
            current = model,
            onPick = {
                model = it
                vm.setModel(provider, it)
                vm.closeModels()
            },
            onDismiss = vm::closeModels,
        )
    }
}

/**
 * While this is on screen the app cannot be captured, and is blank in the list of recent apps. Only for as long as there is
 * a key to see, because on a phone all the settings are on one page.
 */
@Composable
private fun KeepOffScreenshots() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

@Composable
private fun KeyTestResult(test: KeyTest) {
    Row(
        Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (test) {
            KeyTest.Idle -> Unit
            KeyTest.Testing -> {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.settings_ai_testing), style = MaterialTheme.typography.bodyMedium)
            }
            KeyTest.Ok -> {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Trivia.colors.success, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.settings_ai_test_ok), style = MaterialTheme.typography.bodyMedium)
            }
            is KeyTest.Failed -> {
                Icon(Icons.Rounded.Cancel, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                Text(test.message, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Models the key can use, with a filter box (OpenRouter lists several hundred). */
@Composable
private fun ModelPickerDialog(state: ModelList, current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf("") }
    TriviaDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_ai_choose_model)) },
        text = {
            when (state) {
                ModelList.Hidden -> Unit
                ModelList.Loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.settings_ai_models_loading))
                }
                is ModelList.Failed -> Text(state.message)
                is ModelList.Loaded -> Column {
                    TriviaField(
                        value = filter,
                        onValueChange = { filter = it },
                        singleLine = true,
                        label = stringResource(R.string.settings_ai_models_filter),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val shown = state.models.filter { filter.isBlank() || it.contains(filter.trim(), ignoreCase = true) }
                    if (shown.isEmpty()) {
                        Text(stringResource(R.string.settings_ai_models_none), modifier = Modifier.padding(top = 12.dp))
                    }
                    LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                        items(shown, key = { it }) { id ->
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = id == current, role = Role.RadioButton) { onPick(id) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                RadioButton(selected = id == current, onClick = null)
                                Text(id, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun AboutSection() {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    var licence by rememberSaveable { mutableStateOf<String?>(null) }
    TriviaCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(painterResource(R.drawable.logo), contentDescription = stringResource(R.string.app_name), modifier = Modifier.size(144.dp).align(Alignment.CenterHorizontally))
            Text(stringResource(R.string.about_version, version), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.about_disclaimer), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.about_privacy), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.about_fonts), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.flushStart()) {
                TextButton(onClick = { licence = "Oxanium-OFL.txt" }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.about_licence_oxanium)) }
                TextButton(onClick = { licence = "AtkinsonHyperlegibleNext-OFL.txt" }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.about_licence_atkinson)) }
            }
            Text(stringResource(R.string.about_libraries), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    licence?.let { file ->
        var text by remember(file) { mutableStateOf<String?>(null) }
        LaunchedEffect(file) {
            text = withContext(Dispatchers.IO) {
                runCatching { context.assets.open(file).bufferedReader().use { it.readText() } }.getOrDefault("")
            }
        }
        TriviaDialog(
            onDismissRequest = { licence = null },
            title = { Text(stringResource(R.string.about_licence_title)) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(text ?: stringResource(R.string.loading), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { licence = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}
