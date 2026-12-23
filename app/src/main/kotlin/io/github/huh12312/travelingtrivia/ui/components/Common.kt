package io.github.huh12312.travelingtrivia.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.ui.theme.Fredoka
import io.github.huh12312.travelingtrivia.ui.theme.PaletteMath
import io.github.huh12312.travelingtrivia.ui.theme.ThemePalette
import io.github.huh12312.travelingtrivia.ui.theme.Trivia

/** Reading columns cap at 640dp (docs/DESIGN.md section 4). */
val ReadingWidth = 640.dp

/** Pressed controls shrink to 0.97 instead of casting a shadow. */
@Composable
fun Modifier.pressScale(interactionSource: InteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(90), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

enum class ButtonKind { FILLED, TONAL, OUTLINED }

/** The app's pill button: 56dp tall, optional leading icon, press-scale. */
@Composable
fun TriviaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.FILLED,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    minHeight: Dp = 56.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val sized = modifier.heightIn(min = minHeight).pressScale(interaction)
    val padding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
    val content: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
    when (kind) {
        ButtonKind.FILLED -> Button(onClick, sized, enabled, interactionSource = interaction, contentPadding = padding, content = content)
        ButtonKind.TONAL -> FilledTonalButton(
            onClick, sized, enabled, interactionSource = interaction, contentPadding = padding,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
            content = content,
        )
        ButtonKind.OUTLINED -> OutlinedButton(
            onClick, sized, enabled, interactionSource = interaction, contentPadding = padding,
            border = BorderStroke(1.5.dp, if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant),
            content = content,
        )
    }
}

/** A tonal card: 24dp corners, no shadow, a hairline edge so white cards hold on the paper background. */
@Composable
fun TriviaCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    border: BorderStroke? = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    padding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.medium, color = color, contentColor = contentColor, border = border) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.semantics { heading() },
    )
}

/** A standard screen: back arrow, title, optional pinned bottom bar; content gets the scaffold padding. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TriviaScaffold(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = snackbarHost,
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = bottomBar,
        content = content,
    )
}

/** Centres its content in a column no wider than [maxWidth]. */
@Composable
fun CenteredColumn(
    modifier: Modifier = Modifier,
    maxWidth: Dp = ReadingWidth,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = maxWidth).fillMaxWidth(), verticalArrangement = verticalArrangement, content = content)
    }
}

/** A theme's badge: its icon (or initial letter for generated themes) on its own colour. */
@Composable
fun ThemeBadge(palette: ThemePalette, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(palette.primary)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        ThemeGlyph(palette, size * 0.58f)
    }
}

/** A theme's icon (with its small accent glyph, if it has one), or its initial letter for generated themes. */
@Composable
private fun ThemeGlyph(palette: ThemePalette, size: Dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (palette.icon != null) {
            Icon(palette.icon, contentDescription = null, tint = palette.highlight, modifier = Modifier.fillMaxSize())
            if (palette.accentIcon != null) {
                Icon(
                    palette.accentIcon,
                    contentDescription = null,
                    tint = palette.highlight,
                    modifier = Modifier.align(Alignment.TopEnd).size(size * 0.38f),
                )
            }
        } else {
            Text(
                palette.initial,
                color = Color.White,
                fontFamily = Fredoka,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                // The badge is a fixed size, so the letter must not grow with the system font scale.
                fontSize = with(LocalDensity.current) { (size * 0.86f).toSp() },
                lineHeight = with(LocalDensity.current) { size.toSp() },
            )
        }
    }
}

/** A player's avatar: their initial on their own colour, the same on every device ([PlayerLooks] while in a room). */
@Composable
fun Avatar(
    name: String,
    seed: String,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    dimmed: Boolean = false,
    badge: (@Composable BoxScope.() -> Unit)? = null,
) {
    val room = LocalPlayerLooks.current[seed]
    val look = remember(seed, name, room) {
        room ?: PlayerLook(PaletteMath.paletteFor(PaletteMath.baseHue(seed)).primary, PlayerLooks.letters(name, 1))
    }
    Box(modifier.size(size).clearAndSetSemantics { }) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (dimmed) 0.45f else 1f }
                .clip(CircleShape)
                .background(Color(0xFF000000 or look.rgb.toLong())),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                look.letters,
                color = Color.White,
                fontFamily = Fredoka,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                // The circle is a fixed size, so the letter must not grow with the system font scale.
                fontSize = with(LocalDensity.current) { (size * if (look.letters.length > 1) 0.4f else 0.46f).toSp() },
                lineHeight = with(LocalDensity.current) { (size * 0.6f).toSp() },
                softWrap = false,
            )
        }
        badge?.invoke(this)
    }
}

/** The small green tick that marks a player as locked in. */
@Composable
fun BoxScope.TickBadge(size: Dp = 16.dp) {
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .size(size)
            .clip(CircleShape)
            .background(Trivia.colors.success)
            .border(1.5.dp, MaterialTheme.colorScheme.background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = Trivia.colors.onSuccess, modifier = Modifier.size(size * 0.7f))
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier, label: String? = null) {
    Column(
        modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        if (label != null) {
            Spacer(Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
    }
}

/** Icon, headline, explanation and optional actions for empty and error states. */
@Composable
fun MessageBox(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.CloudOff,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        actions()
    }
}

/** A pinned bar for a screen's main action, kept clear of the navigation bar and display cutouts. */
@Composable
fun BottomActionBar(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

/** A slow breathing fade for placeholders; still when the player has animations turned off. */
@Composable
fun Modifier.skeletonPulse(): Modifier {
    if (Trivia.reducedMotion) return this
    val alpha = rememberInfiniteTransition(label = "skeleton")
        .animateFloat(1f, 0.55f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha")
    return graphicsLayer { this.alpha = alpha.value }
}

/** A plain placeholder block standing in for content that is on its way. Give it a size. */
@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.medium) {
    Box(modifier.skeletonPulse().clip(shape).background(MaterialTheme.colorScheme.surfaceVariant).clearAndSetSemantics { })
}

/** A one-time tip. It never blocks anything; the cross puts it away early. */
@Composable
fun HintCard(text: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.hint_dismiss), modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Shows [text] once per install: the first time it is on screen counts, whether or not it is dismissed. */
@Composable
fun OneTimeHint(text: String, alreadySeen: Boolean, onSeen: () -> Unit, modifier: Modifier = Modifier) {
    var visible by rememberSaveable { mutableStateOf(!alreadySeen) }
    if (!visible) return
    LaunchedEffect(Unit) { onSeen() }
    HintCard(text, onDismiss = { visible = false }, modifier = modifier)
}

/** Lines to allow a name: two once the system font is large enough that one line would lose most of it. */
@Composable
fun nameLines(): Int = if (LocalDensity.current.fontScale > 1.3f) 2 else 1

/** A whole-row switch with a line saying what it does. */
@Composable
fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** A 48dp chip; the tick means "on" so selection never relies on colour. */
@Composable
fun ChoiceChip(
    label: String,
    selected: Boolean,
    /** What TalkBack reads instead of [label], when there is more to say. */
    spoken: String? = null,
    onClick: () -> Unit,
) {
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
        modifier = Modifier.heightIn(min = 48.dp).then(if (spoken == null) Modifier else Modifier.semantics { contentDescription = spoken }),
    )
}
