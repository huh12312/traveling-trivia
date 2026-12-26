package io.github.huh12312.travelingtrivia.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.data.NameGenerator
import io.github.huh12312.travelingtrivia.game.GenerationUi
import io.github.huh12312.travelingtrivia.game.QuickPlay
import io.github.huh12312.travelingtrivia.net.NearbyGame
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaDialog
import io.github.huh12312.travelingtrivia.ui.components.TriviaField
import io.github.huh12312.travelingtrivia.ui.components.attentionEdge
import io.github.huh12312.travelingtrivia.ui.components.cardColor
import io.github.huh12312.travelingtrivia.ui.components.nameLines
import io.github.huh12312.travelingtrivia.ui.components.pressScale
import io.github.huh12312.travelingtrivia.ui.components.quietEdge
import io.github.huh12312.travelingtrivia.ui.multiplayer.NearbyGamesPanel
import io.github.huh12312.travelingtrivia.ui.setup.answerModeLabel
import io.github.huh12312.travelingtrivia.ui.setup.difficultiesLabel
import io.github.huh12312.travelingtrivia.ui.setup.timerLabel
import io.github.huh12312.travelingtrivia.ui.theme.TileShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.neonGlow
import io.github.huh12312.travelingtrivia.ui.theme.neonHorizon
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.launch

/** Whether Home has made its entrance: once per launch, not every time the player comes back to it. */
private var arrived = false

private const val ENTRANCE_MS = 760

/**
 * Phone: the logo standing on the horizon, one main button, hosting and joining as a pair, Themes and Settings as an aside.
 * Tablet: the same on the left and nearby games on the right, so joining a friend is one tap from launch.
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

    val entrance = remember { Animatable(if (arrived) 1f else 0f) }
    LaunchedEffect(Unit) {
        arrived = true
        // The first frames of a cold start are slow, and would swallow the beginning of it.
        if (entrance.value < 1f) repeat(3) { withFrameNanos { } }
        entrance.animateTo(1f, tween(ENTRANCE_MS, easing = LinearEasing))
    }
    // Reading the themes can take longer than the entrance. It then fades into the place kept for it.
    val quickShown = remember { Animatable(if (quick == null) 0f else 1f) }
    // Where the logo stands, for the horizon and its light. In the pixels of the whole screen.
    var ground by remember { mutableStateOf<Offset?>(null) }
    val bigText = LocalDensity.current.fontScale > 1.3f

    val actions: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TriviaButton(
                stringResource(R.string.home_play_solo), onSolo, Modifier.fillMaxWidth().arrive(entrance, 2),
                icon = Icons.Rounded.PlayArrow, minHeight = 68.dp, textStyle = MaterialTheme.typography.titleLarge,
            )
            when {
                quick != null -> {
                    LaunchedEffect(Unit) { quickShown.animateTo(1f, tween(200)) }
                    QuickPlayRow(quick, Modifier.arrive(entrance, 3).graphicsLayer { alpha = quickShown.value }) { onQuickPlay(quick.config) }
                }
                // Hold its place while the themes load, so the buttons below do not jump.
                packs == null && lastSetup?.packIds?.isNotEmpty() == true -> Spacer(Modifier.height(QuickPlayHeight))
            }
            // Side by side normally; at large font sizes half a row is too narrow for the words, so they stack.
            if (bigText) {
                HomeTile(stringResource(R.string.home_host), Icons.Rounded.Groups, onHost, Modifier.fillMaxWidth().arrive(entrance, 4))
                HomeTile(stringResource(R.string.home_join), Icons.Rounded.Wifi, onJoin, Modifier.fillMaxWidth().arrive(entrance, 4))
                AsideButton(stringResource(R.string.home_themes), Icons.Rounded.Category, onThemes, Modifier.fillMaxWidth().arrive(entrance, 5))
                AsideButton(stringResource(R.string.home_settings), Icons.Rounded.Settings, onSettings, Modifier.fillMaxWidth().arrive(entrance, 5), update = updateKnown)
            } else {
                Row(Modifier.fillMaxWidth().arrive(entrance, 4), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HomeTile(stringResource(R.string.home_host), Icons.Rounded.Groups, onHost, Modifier.weight(1f))
                    HomeTile(stringResource(R.string.home_join), Icons.Rounded.Wifi, onJoin, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp).arrive(entrance, 5), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AsideButton(stringResource(R.string.home_themes), Icons.Rounded.Category, onThemes, Modifier.weight(1f))
                    AsideButton(stringResource(R.string.home_settings), Icons.Rounded.Settings, onSettings, Modifier.weight(1f), update = updateKnown)
                }
            }
        }
    }
    val header: @Composable (Dp) -> Unit = { logo ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(logo, Modifier.onPlaced { ground = it.boundsInRoot().run { Offset(center.x, top + height * FrameBottom) } }.arrive(entrance, 0, rise = false))
            Spacer(Modifier.height(if (layout.short) 12.dp else 24.dp))
            Text(
                stringResource(R.string.home_tagline),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.arrive(entrance, 1),
            )
            PlayerChip(settings?.playerName.orEmpty(), Modifier.arrive(entrance, 1)) { editName = true }
        }
    }
    val generationBanner: @Composable () -> Unit = { GenerationBanner(generation, onOpenGeneration) }

    Box(Modifier.fillMaxSize()) {
        // The light comes up with the logo.
        Box(Modifier.fillMaxSize().neonHorizon(focus = { ground }))
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
            val height = maxHeight
            if (layout.expanded && !layout.short) {
                // The logo on the middle of the screen, and under it two columns that start on one line. A low window gets it all in without scrolling.
                val low = height < 720.dp
                Column(
                    Modifier.widthIn(max = 1100.dp).fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height).padding(horizontal = 32.dp, vertical = if (low) 12.dp else 24.dp),
                    verticalArrangement = Arrangement.spacedBy(if (low) 24.dp else 32.dp, Alignment.CenterVertically),
                ) {
                    header(if (low) 132.dp else 216.dp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
                        Box(Modifier.weight(1f)) { actions() }
                        Column(Modifier.weight(1f).arrive(entrance, 3), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                            generationBanner()
                            NearbyGamesPanel(container.discovery, onJoinNearby)
                        }
                    }
                }
            } else if (layout.short) {
                Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.Center) {
                        header(132.dp)
                        Spacer(Modifier.height(12.dp))
                        generationBanner()
                        if (layout.expanded) {
                            Spacer(Modifier.height(12.dp))
                            NearbyGamesPanel(container.discovery, onJoinNearby)
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.Center) {
                        actions()
                    }
                }
            } else {
                Column(
                    Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height).padding(horizontal = 24.dp).padding(top = 40.dp, bottom = 16.dp),
                    // On a phone the actions go to the bottom, by the thumb; on anything taller that would tear the two apart.
                    verticalArrangement = if (height < 1000.dp) TopAndBottom else Arrangement.spacedBy(40.dp, Alignment.CenterVertically),
                ) {
                    header(216.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        generationBanner()
                        actions()
                    }
                }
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

/** The last goes to the bottom; what is left over is split so that the first sits a little above the middle of its share. */
private val TopAndBottom = object : Arrangement.Vertical {
    override val spacing = 24.dp

    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val free = (totalSize - sizes.sum()).coerceAtLeast(0)
        val above = ((free - spacing.roundToPx()).coerceAtLeast(0) * 0.42f).roundToInt()
        var y = above
        sizes.forEachIndexed { i, size ->
            outPositions[i] = if (i == sizes.lastIndex) maxOf(y, totalSize - size) else y
            y += size + spacing.roundToPx()
        }
    }
}

/** One step of the entrance: fades in and settles 14dp upwards, [step] by step down the screen. */
private fun Modifier.arrive(entrance: Animatable<Float, *>, step: Int, rise: Boolean = true): Modifier = graphicsLayer {
    if (entrance.value >= 1f) return@graphicsLayer
    val start = step * 0.1f
    val t = Entering.transform(((entrance.value - start) / 0.5f).coerceIn(0f, 1f))
    alpha = t
    // Not as a layer of its own, which would cut the glows off at its edges until it has arrived.
    compositingStrategy = CompositingStrategy.ModulateAlpha
    if (rise) translationY = (1f - t) * 14.dp.toPx() else { scaleX = 0.94f + 0.06f * t; scaleY = scaleX }
}

private val Entering = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/**
 * The owner's artwork as it is, standing on the horizon. The picture carries only the start of its frame's glow; the rest of the
 * light is drawn here, so that it falls off into the screen instead of ending with the picture.
 */
@Composable
private fun Logo(size: Dp, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        // The frame is 1216 by 1197 of the picture's 1254 pixels, a little above the middle, with corners of 212.
        val px = size / 1254f
        Box(Modifier.size(px * 1216f, px * 1197f).offset(y = px * -8f).neonGlow(RoundedCornerShape(px * 212f), scheme.primary.copy(alpha = 0.55f), spread = size * 0.06f, far = scheme.tertiary.copy(alpha = 0.8f)))
        // The logo is the app's name as well, so it is the heading.
        Image(painterResource(R.drawable.logo), contentDescription = stringResource(R.string.app_name), modifier = Modifier.fillMaxSize().semantics { heading() })
    }
}

/** Where the logo's frame ends in the picture, which is what stands on the horizon. */
private const val FrameBottom = 1218f / 1254f

private val QuickPlayHeight = 64.dp

/** One tap into a solo game with the settings used last time, and a line saying what those are. */
@Composable
private fun QuickPlayRow(quick: QuickPlay, modifier: Modifier = Modifier, onClick: () -> Unit) {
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
    PressTile(onClick, modifier.fillMaxWidth().heightIn(min = QuickPlayHeight)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.home_quick_play), style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (LocalDensity.current.fontScale > 1.3f) 5 else 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Hosting and joining: icon over words, cut like the banner, so that the pair reads as two of a kind. */
@Composable
private fun HomeTile(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    PressTile(onClick, modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun PressTile(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = TileShape,
        color = if (Trivia.colors.isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = quietEdge(raised = true),
        interactionSource = interaction,
        modifier = modifier.pressScale(interaction).semantics(mergeDescendants = true) { role = Role.Button },
        content = content,
    )
}

/** Themes and Settings: words and an icon, nothing round them. [update] adds a mark while a newer version of the app is waiting. */
@Composable
private fun AsideButton(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, update: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val note = stringResource(R.string.update_badge)
    TextButton(onClick, modifier.heightIn(min = 48.dp).then(if (update) Modifier.semantics { stateDescription = note } else Modifier)) {
        Icon(icon, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
        if (update) {
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(20.dp).background(scheme.secondary, CutCornerShape(5.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = scheme.onSecondary, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun PlayerChip(name: String, modifier: Modifier = Modifier, onEdit: () -> Unit) {
    val label = stringResource(R.string.home_playing_as_edit, name)
    TextButton(
        onClick = onEdit,
        modifier = modifier.heightIn(min = 48.dp).semantics(mergeDescendants = true) {
            contentDescription = label
            role = Role.Button
        },
    ) {
        Text(stringResource(R.string.home_playing_as, name), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = nameLines(), overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Rounded.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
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
        shape = TileShape,
        color = cardColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = attentionEdge(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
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
    TriviaDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.name_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    keyboardActions = KeyboardActions(onDone = { if (clean.isNotEmpty()) onSave(clean) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(clean) }, enabled = clean.isNotEmpty()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
