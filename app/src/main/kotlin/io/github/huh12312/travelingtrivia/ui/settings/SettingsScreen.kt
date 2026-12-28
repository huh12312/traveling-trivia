package io.github.huh12312.travelingtrivia.ui.settings

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.Site
import io.github.huh12312.travelingtrivia.data.AppSettings
import io.github.huh12312.travelingtrivia.data.Appearance
import io.github.huh12312.travelingtrivia.data.NameGenerator
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.ChipRow
import io.github.huh12312.travelingtrivia.ui.components.ChoiceChip
import io.github.huh12312.travelingtrivia.ui.components.LoadingBox
import io.github.huh12312.travelingtrivia.ui.components.SectionTitle
import io.github.huh12312.travelingtrivia.ui.components.SwitchRow
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaDialog
import io.github.huh12312.travelingtrivia.ui.components.TriviaField
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold
import io.github.huh12312.travelingtrivia.ui.components.flushStart
import io.github.huh12312.travelingtrivia.ui.components.openOutside
import io.github.huh12312.travelingtrivia.ui.setup.timerLabel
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
    HELP(R.string.settings_help, Icons.AutoMirrored.Rounded.HelpOutline),
    ABOUT(R.string.settings_about, Icons.Rounded.Info),
}

/** One section on the screen: one that every edition has, or one of this edition's own. */
private class Part(val id: String, val title: Int, val icon: ImageVector, val content: @Composable () -> Unit)

private val TimerChoices = listOf(0, 10, 15, 20, 30, 45, 60)

/** A list on phones; list and detail side by side on expanded screens. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    /** The id of a section: the name of a [SettingsSection], or that of one of the edition's own. */
    initialSection: String?,
    onBack: () -> Unit,
    onHowToPlay: () -> Unit,
    onFlagged: () -> Unit,
) {
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val edition = container.edition
    val layout = Trivia.layout
    var selected by rememberSaveable { mutableStateOf(initialSection ?: SettingsSection.PLAYER.name) }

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
                SettingsSection.HELP -> HelpSection(progress.flagged.size, onHowToPlay, onFlagged)
                SettingsSection.ABOUT -> AboutSection()
            }
        }
        val parts = SettingsSection.entries.flatMap { s ->
            edition.extraSettings.filter { it.before == s }.map { Part(it.id, it.title, it.icon, it.content) } + Part(s.name, s.title, s.icon) { section(s) }
        }
        if (layout.expanded) {
            Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.widthIn(max = 320.dp).weight(0.35f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    edition.SettingsBanner(selected, Modifier.padding(bottom = 6.dp)) { selected = it }
                    parts.forEach { s ->
                        val on = s.id == selected
                        Surface(
                            shape = TileShape,
                            color = if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            contentColor = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(selected = on, role = Role.Tab) { selected = s.id },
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
                        val shown = parts.firstOrNull { it.id == selected } ?: parts.first()
                        SectionHeader(shown)
                        // Each keeps its own state, also where one takes the place of another.
                        key(shown.id) { shown.content() }
                    }
                }
            }
        } else {
            val anchors = remember { parts.associate { it.id to BringIntoViewRequester() } }
            val scope = rememberCoroutineScope()
            LaunchedEffect(initialSection) { anchors[initialSection]?.bringIntoView() }
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    edition.SettingsBanner(null, Modifier) { id -> scope.launch { anchors[id]?.bringIntoView() } }
                    parts.forEach { s ->
                        Column(anchors[s.id]?.let { Modifier.bringIntoViewRequester(it) } ?: Modifier) {
                            SectionHeader(s)
                            s.content()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(section: Part) {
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
            TextButton(
                onClick = { openOutside(context, Intent(Intent.ACTION_VIEW, Site.PRIVACY.toUri())) },
                modifier = Modifier.flushStart().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.about_privacy_policy)) }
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
