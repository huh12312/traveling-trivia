package io.github.huh12312.travelingtrivia.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.data.NameGenerator
import io.github.huh12312.travelingtrivia.game.GenerationUi
import io.github.huh12312.travelingtrivia.game.QuickPlay
import io.github.huh12312.travelingtrivia.net.NearbyGame
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.SkeletonBlock
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.nameLines
import io.github.huh12312.travelingtrivia.ui.multiplayer.NearbyGamesPanel
import io.github.huh12312.travelingtrivia.ui.setup.answerModeLabel
import io.github.huh12312.travelingtrivia.ui.setup.difficultiesLabel
import io.github.huh12312.travelingtrivia.ui.setup.timerLabel
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Phone: three stacked actions with Themes and Settings beneath. Tablet: the actions on the left and
 * nearby games on the right, so joining a friend is one tap from launch.
 */
@Composable
fun HomeScreen(
    container: AppContainer,
    onQuickPlay: (GameConfig) -> Unit,
    onSolo: () -> Unit,
    onHost: () -> Unit,
    onJoin: () -> Unit,
    onJoinNearby: (NearbyGame) -> Unit,
    onThemes: () -> Unit,
    onSettings: () -> Unit,
    onOpenGeneration: () -> Unit,
) {
    val layout = Trivia.layout
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val generation by container.generation.ui.collectAsStateWithLifecycle()
    val packs by container.packs.packs.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val update by container.updater.state.collectAsStateWithLifecycle()
    val updateKnown = update.release != null
    val lastSetup = settings?.lastSetup
    val quick = remember(lastSetup, packs, progress.flagged) { QuickPlay.from(lastSetup, packs, progress.flagged) }
    var editName by rememberSaveable { mutableStateOf(false) }

    val actions: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                quick != null -> QuickPlayButton(quick) { onQuickPlay(quick.config) }
                // Hold its place while the themes load, so the buttons below do not jump.
                packs == null && lastSetup?.packIds?.isNotEmpty() == true -> SkeletonBlock(Modifier.fillMaxWidth().height(76.dp))
            }
            TriviaButton(stringResource(R.string.home_play_solo), onSolo, Modifier.fillMaxWidth(), icon = Icons.Rounded.Person, minHeight = 64.dp)
            TriviaButton(stringResource(R.string.home_host), onHost, Modifier.fillMaxWidth(), kind = ButtonKind.TONAL, icon = Icons.Rounded.Groups, minHeight = 64.dp)
            TriviaButton(stringResource(R.string.home_join), onJoin, Modifier.fillMaxWidth(), kind = ButtonKind.TONAL, icon = Icons.Rounded.Wifi, minHeight = 64.dp)
            // Side by side normally; at large font sizes half a row is too narrow for one word, so they stack.
            if (LocalDensity.current.fontScale > 1.3f) {
                TriviaButton(stringResource(R.string.home_themes), onThemes, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINED, icon = Icons.Rounded.Category)
                SettingsButton(updateKnown, onSettings, Modifier.fillMaxWidth())
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TriviaButton(stringResource(R.string.home_themes), onThemes, Modifier.weight(1f), kind = ButtonKind.OUTLINED, icon = Icons.Rounded.Category)
                    SettingsButton(updateKnown, onSettings, Modifier.weight(1f))
                }
            }
        }
    }
    val header: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val markSize = if (layout.short) 64.dp else 104.dp
            Box(
                Modifier.size(markSize).clip(RoundedCornerShape(28)).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                // The launcher foreground keeps its art in the middle two thirds, so draw it oversized.
                Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.requiredSize(markSize * 1.5f))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.app_name),
                style = if (layout.short) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displaySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.home_tagline),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            PlayerChip(settings?.playerName.orEmpty()) { editName = true }
        }
    }
    val generationBanner: @Composable () -> Unit = { GenerationBanner(generation, onOpenGeneration) }

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (layout.expanded) {
            Row(Modifier.widthIn(max = 1100.dp).fillMaxSize().padding(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                ) {
                    header()
                    actions()
                }
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                ) {
                    generationBanner()
                    NearbyGamesPanel(container.discovery, onJoinNearby)
                }
            }
        } else if (layout.short) {
            Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.Center) {
                    header()
                    Spacer(Modifier.height(12.dp))
                    generationBanner()
                }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.Center) {
                    actions()
                }
            }
        } else {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            ) {
                header()
                generationBanner()
                actions()
            }
        }
    }

    if (editName) {
        NameDialog(
            current = settings?.playerName.orEmpty(),
            onDismiss = { editName = false },
            onSave = { name ->
                editName = false
                container.scope.launch { container.settings.setPlayerName(name) }
            },
        )
    }
}

/** One tap into a solo game with the settings used last time, and a line saying what those are. */
@Composable
private fun QuickPlayButton(quick: QuickPlay, onClick: () -> Unit) {
    val themes = if (quick.themeNames.size <= 2) {
        quick.themeNames.joinToString(", ")
    } else {
        stringResource(R.string.quick_play_themes, quick.themeNames.first(), quick.themeNames.size - 1)
    }
    val summary = listOf(
        themes,
        pluralStringResource(R.plurals.questions, quick.questions, quick.questions),
        difficultiesLabel(quick.config.difficulties),
        answerModeLabel(quick.config.answerMode),
        timerLabel(quick.config.secondsPerQuestion),
    ).joinToString(" · ")
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondary,
        contentColor = MaterialTheme.colorScheme.onSecondary,
        modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).semantics(mergeDescendants = true) { role = Role.Button },
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(28.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_quick_play), style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Carries a small download mark while a newer version of the app is waiting. */
@Composable
private fun SettingsButton(updateKnown: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val note = stringResource(R.string.update_badge)
    Box(modifier) {
        TriviaButton(
            stringResource(R.string.home_settings),
            onClick,
            Modifier.fillMaxWidth().then(if (updateKnown) Modifier.semantics { stateDescription = note } else Modifier),
            kind = ButtonKind.OUTLINED,
            icon = Icons.Rounded.Settings,
        )
        if (updateKnown) {
            Box(
                Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun PlayerChip(name: String, onEdit: () -> Unit) {
    val label = stringResource(R.string.home_playing_as_edit, name)
    Surface(
        onClick = onEdit,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.heightIn(min = 48.dp).semantics(mergeDescendants = true) {
            contentDescription = label
            role = Role.Button
        },
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.home_playing_as, name), style = MaterialTheme.typography.labelLarge, maxLines = nameLines(), overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}

/** A running or finished AI request stays reachable from Home, since it carries on when its screen is left. */
@Composable
private fun GenerationBanner(state: GenerationUi, onOpen: () -> Unit) {
    val text = when (state) {
        GenerationUi.Idle -> return
        is GenerationUi.Running -> stringResource(R.string.home_generation_running, state.request.themeName)
        is GenerationUi.Review -> pluralStringResource(R.plurals.home_generation_ready, state.questions.size, state.questions.size)
        is GenerationUi.Failed -> stringResource(R.string.home_generation_failed)
    }
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
            Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
        }
    }
}

/** Edit the nickname other players see. The dice button suggests a fresh adjective + animal. */
@Composable
fun NameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    val clean = NameGenerator.clean(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.name_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(NameGenerator.MAX_LENGTH) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.name_label)) },
                    trailingIcon = {
                        IconButton(onClick = { name = NameGenerator.random(Random.Default) }) {
                            Icon(Icons.Rounded.Casino, contentDescription = stringResource(R.string.name_random))
                        }
                    },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (clean.isNotEmpty()) onSave(clean) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.name_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(clean) }, enabled = clean.isNotEmpty()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
