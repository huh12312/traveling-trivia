package io.github.huh12312.travelingtrivia.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.ui.theme.ButtonShape
import io.github.huh12312.travelingtrivia.ui.theme.LightLine
import io.github.huh12312.travelingtrivia.ui.theme.Oxanium
import io.github.huh12312.travelingtrivia.ui.theme.PaletteMath
import io.github.huh12312.travelingtrivia.ui.theme.TagShape
import io.github.huh12312.travelingtrivia.ui.theme.ThemePalette
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
import io.github.huh12312.travelingtrivia.ui.theme.neonGlow
import io.github.huh12312.travelingtrivia.ui.theme.neonHorizon
import io.github.huh12312.travelingtrivia.ui.theme.nightGround
import io.github.huh12312.travelingtrivia.ui.theme.tabular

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

/** The three ranks of button. A screen has at most one [FILLED]. */
enum class ButtonKind {
    /** The one thing to do here: solid and lit. */
    FILLED,

    /** Something else worth doing: a step up from its surroundings, with a label in the main colour. */
    TONAL,

    /** A way out or aside: a quiet outline. */
    OUTLINED,
}

/** The app's button: 56dp tall, cut corners, optional leading icon, press-scale. The filled one is lit. */
@Composable
fun TriviaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.FILLED,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    minHeight: Dp = 56.dp,
    textStyle: TextStyle = MaterialTheme.typography.titleMedium,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 1f else 0f, tween(80), label = "tone")
    val scheme = MaterialTheme.colorScheme
    val dark = Trivia.colors.isDark
    val content = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.45f)
        kind == ButtonKind.FILLED -> scheme.onPrimary
        kind == ButtonKind.TONAL -> scheme.primary
        else -> scheme.onSurface
    }
    val fill = when {
        !enabled -> scheme.onSurface.copy(alpha = if (kind == ButtonKind.OUTLINED) 0f else 0.08f)
        kind == ButtonKind.FILLED -> lerp(scheme.primary, if (dark) Color.White else Color.Black, 0.22f * press)
        kind == ButtonKind.TONAL -> lerp(controlColor(), scheme.primary, 0.14f * press)
        // Enough to dim a line of the ground behind it, not so much that it is a hole in a card.
        else -> lerp(scheme.background, scheme.primary, 0.14f * press).copy(alpha = 0.3f)
    }
    val edge = when {
        !enabled -> SolidColor(scheme.onSurface.copy(alpha = 0.12f))
        // The tube itself: brightest where the light comes from.
        kind == ButtonKind.FILLED -> if (dark) Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0.2f))) else SolidColor(Color.Transparent)
        kind == ButtonKind.TONAL -> quietEdge(raised = true).brush
        else -> SolidColor(scheme.outline.copy(alpha = if (Trivia.colors.glows || !dark) 0.55f else 1f))
    }
    Row(
        modifier
            .heightIn(min = minHeight)
            .pressScale(interaction)
            .then(if (kind == ButtonKind.FILLED && enabled) Modifier.neonGlow(ButtonShape, scheme.primary, far = scheme.tertiary) else Modifier)
            .clip(ButtonShape)
            .background(fill)
            .border(Dp.Hairline, edge, ButtonShape)
            .clickable(interaction, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(if (minHeight > 60.dp) 28.dp else 20.dp))
        Text(text, style = textStyle, color = content, textAlign = TextAlign.Center)
    }
}

/** Material's text button with the app's corners, for the least of a screen's actions. */
@Composable
fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.TextButton(onClick, modifier, enabled, shape = TagShape, content = content)

/** Lines the words of a [TextButton] up with the text above it: gives up the button's own room at the start. */
fun Modifier.flushStart(): Modifier = offset(x = (-12).dp)

/** What a card is made of: one step up from the ground. */
@Composable
fun cardColor(): Color = if (Trivia.colors.isDark) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface

/** What things to press, type in or choose are made of: a step up from the card they are on. */
@Composable
fun controlColor(): Color = if (Trivia.colors.isDark) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainer

/** What sheets are made of, so that cards on them still stand out. */
@Composable
fun sheetColor(): Color = if (Trivia.colors.isDark) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.background

/**
 * The edge of something at rest: one pixel, catching a little light along the top. With more contrast it is a plain line that can
 * be seen all round.
 */
@Composable
fun quietEdge(raised: Boolean = false): BorderStroke {
    val scheme = MaterialTheme.colorScheme
    if (!Trivia.colors.glows) return BorderStroke(Dp.Hairline, scheme.outlineVariant)
    val top = if (raised) 0.26f else 0.17f
    return BorderStroke(Dp.Hairline, Brush.verticalGradient(listOf(scheme.onSurface.copy(alpha = top), scheme.onSurface.copy(alpha = top * 0.3f))))
}

/** A card: a filled step up from the ground with two cut corners, no shadow. [litEdge] marks the one that matters most on a screen. */
@Composable
fun TriviaCard(
    modifier: Modifier = Modifier,
    color: Color = cardColor(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    border: BorderStroke? = quietEdge(),
    padding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    // Not a Surface: that would cut off the glow of a button that stands near the card's edge.
    val shape = MaterialTheme.shapes.medium
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Column(modifier.background(color, shape).then(if (border == null) Modifier else Modifier.border(border, shape)).padding(padding), content = content)
    }
}

/** The label over a group of things: small tracked capitals. TalkBack reads it as it is written. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val locale = LocalLocale.current.platformLocale
    Text(
        text.uppercase(locale),
        style = TriviaType.sectionLabel,
        color = color,
        modifier = modifier.semantics {
            heading()
            contentDescription = text
        },
    )
}

/** The edge of a card that matters most on its screen. */
@Composable
fun litEdge(): BorderStroke = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)

/** The edge of a card with news on it: something is waiting for the player. */
@Composable
fun attentionEdge(): BorderStroke = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.secondary.copy(alpha = if (Trivia.colors.glows) 0.6f else 1f))

/** The edge of what floats over a screen: light along the top that is gone by the bottom. */
@Composable
private fun floatingEdge(): BorderStroke {
    val scheme = MaterialTheme.colorScheme
    if (!Trivia.colors.glows) return BorderStroke(1.dp, scheme.outlineVariant)
    return BorderStroke(Dp.Hairline, Brush.verticalGradient(0f to scheme.primary.copy(alpha = 0.75f), 0.5f to scheme.outline.copy(alpha = 0.35f), 1f to scheme.outline.copy(alpha = 0.2f)))
}

/** A bottom sheet's drag handle, with the lit edge along the sheet's top. It is part of the handle so that it moves with the sheet. */
@Composable
fun SheetHandle() {
    val top = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))
    val scheme = MaterialTheme.colorScheme
    val light = Brush.verticalGradient(listOf(scheme.primary.copy(alpha = if (Trivia.colors.isDark) 0.75f else 0.4f), scheme.primary.copy(alpha = 0f)))
    Box(Modifier.fillMaxWidth().height(32.dp).border(Dp.Hairline, light, top), contentAlignment = Alignment.Center) {
        Box(Modifier.size(36.dp, 4.dp).background(scheme.outline.copy(alpha = 0.6f), CutCornerShape(2.dp)))
    }
}

/**
 * Material's bottom sheet in the app's colours. It stops below the status bar: left to itself a tall one goes on behind it, with its real
 * corners up there and the handle's lit edge drawn across the middle of it. [halfway] lets a long one open to half the screen first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TriviaSheet(onDismiss: () -> Unit, halfway: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val stops = if (halfway) setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded) else setOf(SheetValue.Hidden, SheetValue.Expanded)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.statusBarsPadding(),
        sheetState = rememberBottomSheetState(SheetValue.Hidden, stops),
        containerColor = sheetColor(),
        dragHandle = { SheetHandle() },
        content = content,
    )
}

/** Material's dialog in the app's shape, with a lit edge that sets it off from the dark behind it. */
@Composable
fun TriviaDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
) {
    val shape = MaterialTheme.shapes.extraLarge
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = Modifier.border(floatingEdge(), shape),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = cardColor(),
        iconContentColor = MaterialTheme.colorScheme.primary,
    )
}

/**
 * A standard screen on the night's ground: back arrow, title, optional pinned bottom bar; content gets the scaffold padding.
 * [horizon] adds the road ahead, for the few screens where people wait rather than read.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TriviaScaffold(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    horizon: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    Box(Modifier.fillMaxSize().then(if (horizon) Modifier.neonHorizon() else Modifier.nightGround()))
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = snackbarHost,
        topBar = {
            Column {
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
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                )
                LightLine()
            }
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

/**
 * A theme's badge: its icon (or initial letter for generated themes) in its own hue, at the brightness and strength all badges
 * share, on a breath of the same. [bare] leaves only the icon, in the theme's full colour, for a label that already has it.
 */
@Composable
fun ThemeBadge(palette: ThemePalette, modifier: Modifier = Modifier, size: Dp = 48.dp, bare: Boolean = false) {
    val dark = Trivia.colors.isDark
    val shape = CutCornerShape(topStart = size * 0.2f, topEnd = 0.dp, bottomEnd = size * 0.2f, bottomStart = 0.dp)
    val tint = if (!dark) palette.primary else if (bare) palette.neon else palette.calm
    val plate = if (bare) Modifier else {
        Modifier
            .background(lerp(cardColor(), tint, if (dark) 0.13f else 0.10f), shape)
            .border(Dp.Hairline, tint.copy(alpha = if (dark) 0.32f else 0.35f), shape)
    }
    Box(modifier.size(size).then(plate).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        ThemeGlyph(palette, if (bare && !dark) palette.highlight else tint, size * 0.58f)
    }
}

/** A theme's icon (with its small accent glyph, if it has one), or its initial letter for generated themes. */
@Composable
private fun ThemeGlyph(palette: ThemePalette, tint: Color, size: Dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (palette.icon != null) {
            Icon(palette.icon, contentDescription = null, tint = tint, modifier = Modifier.fillMaxSize())
            if (palette.accentIcon != null) {
                Icon(
                    palette.accentIcon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.align(Alignment.TopEnd).size(size * 0.38f),
                )
            }
        } else {
            Text(
                palette.initial,
                color = tint,
                fontFamily = Oxanium,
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
    val color = Color(0xFF000000 or look.rgb.toLong())
    Box(modifier.size(size).clearAndSetSemantics { }) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (dimmed) 0.45f else 1f }
                .clip(CircleShape)
                .background(color)
                .then(if (Trivia.colors.isDark) Modifier.border(1.dp, lerp(color, Color.White, 0.45f), CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                look.letters,
                color = Color.White,
                fontFamily = Oxanium,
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
fun BottomActionBar(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.background,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Not a Surface: that would cut off the button's glow at the bar's edge.
    Box(modifier.fillMaxWidth().background(color)) {
        LightLine()
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            Column(
                Modifier
                    .fillMaxWidth()
                    // The bar keeps taps on it from reaching what scrolls behind it.
                    .pointerInput(Unit) { }
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(horizontal = 20.dp)
                    .padding(top = 16.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content,
            )
        }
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
    Box(modifier.skeletonPulse().clip(shape).background(cardColor()).clearAndSetSemantics { })
}

/** A one-time tip. It never blocks anything; the cross puts it away early. */
@Composable
fun HintCard(text: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.3f).compositeOver(cardColor()),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = quietEdge(),
    ) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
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
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TriviaSwitch(checked)
    }
}

/** The switch of a row that is pressed as a whole. On is a lit knob in a dark slot, not a slab of colour. */
@Composable
fun TriviaSwitch(checked: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Switch(
        checked = checked,
        onCheckedChange = null,
        colors = SwitchDefaults.colors(
            checkedThumbColor = scheme.primary, checkedTrackColor = scheme.primaryContainer, checkedBorderColor = scheme.primary,
            uncheckedThumbColor = scheme.outline, uncheckedTrackColor = Color.Transparent, uncheckedBorderColor = scheme.outline,
        ),
    )
}

/**
 * A chip, 40dp to look at and 48dp to touch; the tick means "on" so selection never relies on colour. It is as wide on as off, so
 * choosing one never moves the others.
 */
@Composable
fun ChoiceChip(
    label: String,
    selected: Boolean,
    /** What TalkBack reads instead of [label], when there is more to say. */
    spoken: String? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val on by animateFloatAsState(if (selected) 1f else 0f, tween(150), label = "on")
    val quiet = quietEdge(raised = true)
    Surface(
        selected = selected,
        onClick = onClick,
        shape = TagShape,
        color = lerp(controlColor(), scheme.primaryContainer, on),
        contentColor = lerp(scheme.onSurface, scheme.onPrimaryContainer, on),
        border = if (selected) litEdge() else quiet,
        interactionSource = interaction,
        modifier = Modifier.pressScale(interaction).semantics {
            role = Role.Checkbox
            if (spoken != null) contentDescription = spoken
        },
    ) {
        Box(Modifier.heightIn(min = 40.dp).widthIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.padding(start = 8.dp).size(16.dp).graphicsLayer { alpha = on },
            )
            // Tick and gap take what the padding gives up: 8 + 16 + 4 before the label, 8 after it.
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.tabular(),
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp).graphicsLayer { translationX = 10.dp.toPx() * on },
            )
        }
    }
}

/** Chips that wrap onto as many lines as they need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // The chips bring 4dp of touch area above and below, which is the space between the lines until large text fills it.
    val grown = with(LocalDensity.current) { MaterialTheme.typography.labelLarge.lineHeight.toDp() } + 16.dp - 40.dp
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(grown.coerceIn(0.dp, 8.dp)),
    ) { content() }
}

/** Fades what scrolls sideways out where it is cut off, on whichever side there is more. */
fun Modifier.fadingEdges(state: ScrollState, width: Dp = 32.dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val edge = width.toPx()
        val before = (state.value / edge).coerceIn(0f, 1f)
        val after = ((state.maxValue - state.value) / edge).coerceIn(0f, 1f)
        if (before > 0f) drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - before), Color.Black), endX = edge), size = Size(edge, size.height), blendMode = BlendMode.DstIn)
        if (after > 0f) {
            drawRect(
                Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - after)), startX = size.width - edge, endX = size.width),
                topLeft = Offset(size.width - edge, 0f), size = Size(edge, size.height), blendMode = BlendMode.DstIn,
            )
        }
    }

/**
 * The app's text field: a filled step like every other control, with a quiet edge that lights up while it has the keyboard.
 * [supporting] goes under it and turns red with [isError].
 */
@Composable
fun TriviaField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    supporting: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val interaction = remember { MutableInteractionSource() }
    FieldFrame(modifier, supporting, isError) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().fieldEdge(interaction, isError),
            label = label?.let { { Text(it) } },
            placeholder = placeholder?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            isError = isError,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = interaction,
            shape = TagShape,
            colors = fieldColors(),
        )
    }
}

/** What goes under a field, and the field itself. */
@Composable
fun FieldFrame(modifier: Modifier, supporting: String?, isError: Boolean, field: @Composable () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        field()
        if (supporting != null) {
            Text(
                supporting,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A field's edge: quiet at rest, the main colour while typing, red when what was typed will not do. */
@Composable
fun Modifier.fieldEdge(interactionSource: InteractionSource, isError: Boolean = false): Modifier {
    val focused by interactionSource.collectIsFocusedAsState()
    val scheme = MaterialTheme.colorScheme
    val lit by animateFloatAsState(if (focused || isError) 1f else 0f, tween(150), label = "edge")
    val color = if (isError) scheme.error else scheme.primary
    return border(quietEdge(raised = true), TagShape).border(1.5.dp, color.copy(alpha = lit), TagShape)
}

@Composable
fun fieldColors(): TextFieldColors {
    val scheme = MaterialTheme.colorScheme
    val fill = controlColor()
    return TextFieldDefaults.colors(
        focusedContainerColor = fill, unfocusedContainerColor = fill, disabledContainerColor = fill, errorContainerColor = fill,
        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent, errorIndicatorColor = Color.Transparent,
        unfocusedLabelColor = scheme.onSurfaceVariant, focusedLabelColor = scheme.primary,
        unfocusedPlaceholderColor = scheme.onSurfaceVariant, focusedPlaceholderColor = scheme.onSurfaceVariant,
        unfocusedLeadingIconColor = scheme.onSurfaceVariant, focusedLeadingIconColor = scheme.onSurfaceVariant,
        unfocusedTrailingIconColor = scheme.onSurfaceVariant, focusedTrailingIconColor = scheme.onSurfaceVariant,
    )
}
