package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColor
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.ui.components.Avatar
import io.github.huh12312.travelingtrivia.ui.components.pressScale
import io.github.huh12312.travelingtrivia.ui.motion.Motion
import io.github.huh12312.travelingtrivia.ui.motion.SHAKE_MS
import io.github.huh12312.travelingtrivia.ui.motion.popIn
import io.github.huh12312.travelingtrivia.ui.motion.shakeAt
import io.github.huh12312.travelingtrivia.ui.theme.AnswerTileStyle
import io.github.huh12312.travelingtrivia.ui.theme.TileColors
import io.github.huh12312.travelingtrivia.ui.theme.TileShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaColors
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
import io.github.huh12312.travelingtrivia.ui.theme.neonGlow

enum class TileState {
    /** The question is there to be read; what this tile will say is not known yet. */
    WAITING,

    /** Open for a tap. */
    OPEN,

    /** The player's pick, on its way: the game has not confirmed it yet. */
    SENDING,

    /** The player's locked-in pick, before the reveal. */
    CHOSEN,

    /** Not picked; fades once the player has locked in, but stays readable. */
    FADED,

    /** Reveal: the right answer. */
    CORRECT,

    /** Reveal: the player's pick, and it was wrong. */
    WRONG_PICK,

    /** Reveal: neither picked nor correct. */
    NEUTRAL,
}

/** A player who chose a tile, shown on it once the answer is out. */
data class TilePicker(val name: String, val id: String, val isYou: Boolean)

private const val MAX_PICKERS = 5
private const val MAX_BADGE_GROWTH = 1.5f
private const val FADED_ALPHA = 0.55f
private const val RECEDED_ALPHA = 0.7f

/** How strong an unpicked tile's edge is: a clear line, but not a light. The badge carries the full colour. */
private const val RESTING_EDGE = 0.6f

/** The right answer waits for the shake of a wrong one to begin, then fills from the start edge. */
private const val SWEEP_DELAY_MS = 90

/** Everything about a tile that a change of [TileState] fades from one to the other. */
private class TileFace(val container: Color, val content: Color, val edge: Color, val edgeWidth: Dp, val badge: Color, val letter: Color, val badgeFill: Float, val alpha: Float = 1f)

private fun faceOf(state: TileState, own: TileColors, colors: TriviaColors, scheme: ColorScheme): TileFace = when (state) {
    TileState.WAITING -> TileFace(colors.neutralTile, colors.onNeutralTile, scheme.outlineVariant, 1.dp, colors.onNeutralTile, colors.neutralTile, 0f)
    TileState.OPEN, TileState.FADED -> TileFace(
        own.fill, scheme.onSurface, if (colors.glows) lerp(own.fill, own.edge, RESTING_EDGE) else own.edge, 1.5.dp, own.edge, own.ink, 1f,
        if (state == TileState.FADED) FADED_ALPHA else 1f,
    )
    // Picked: the tile's own colour floods it, inside a line that is nearly white.
    TileState.SENDING, TileState.CHOSEN -> TileFace(own.edge, own.ink, scheme.onBackground, 2.dp, own.ink, own.edge, 1f)
    TileState.CORRECT -> TileFace(own.fill, scheme.onSurface, colors.success, 2.dp, colors.onSuccess, colors.success, 1f)
    TileState.WRONG_PICK -> TileFace(scheme.surfaceContainerHigh, scheme.onSurface, scheme.error, 2.dp, scheme.onSurface, scheme.surfaceContainerHigh, 0f)
    TileState.NEUTRAL -> TileFace(colors.neutralTile, colors.onNeutralTile, scheme.outlineVariant, 1.dp, colors.onNeutralTile, colors.neutralTile, 0f, RECEDED_ALPHA)
}

/**
 * One multiple-choice answer, from the empty tile of the lead-in to the reveal: it is the same tile throughout, so every step is a
 * change to something already on screen. Colour is never the only cue: the tile always shows its letter in its own
 * badge shape, and the reveal adds a tick or a cross and a spoken state.
 *
 * It takes a tap from the frame it is [TileState.OPEN], whatever is still fading in.
 *
 * @param order its place among the tiles, for lighting up one after another
 * @param startAs what it was before it was first drawn: [TileState.WAITING] lets it light up. Otherwise it is simply there
 * @param pickers who chose this answer; only ever pass it at the reveal
 */
@Composable
fun AnswerTile(
    style: AnswerTileStyle,
    text: String,
    state: TileState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    order: Int = 0,
    startAs: TileState = state,
    minHeight: Dp = 64.dp,
    pickers: List<TilePicker> = emptyList(),
) {
    val colors = Trivia.colors
    val scheme = MaterialTheme.colorScheme
    val own = if (colors.isDark) style.dark else style.light

    val change = remember { MutableTransitionState(startAs) }
    change.targetState = state
    val transition = rememberTransition(change, label = "tile")
    fun <T> Transition.Segment<TileState>.fade(): FiniteAnimationSpec<T> = when {
        initialState == TileState.WAITING -> Motion.appear(Motion.MEDIUM, delay = order * Motion.STAGGER)
        targetState == TileState.SENDING || targetState == TileState.CHOSEN -> Motion.enter(Motion.PRESS)
        targetState == TileState.CORRECT -> Motion.move(Motion.LEAVE, delay = SWEEP_DELAY_MS)
        else -> Motion.move(Motion.SMALL)
    }
    val container by transition.animateColor({ fade() }, label = "container") { faceOf(it, own, colors, scheme).container }
    val content by transition.animateColor({ fade() }, label = "content") { faceOf(it, own, colors, scheme).content }
    val edge by transition.animateColor({ fade() }, label = "edge") { faceOf(it, own, colors, scheme).edge }
    val edgeWidth by transition.animateDp({ fade() }, label = "edgeWidth") { faceOf(it, own, colors, scheme).edgeWidth }
    val badge by transition.animateColor({ fade() }, label = "badge") { faceOf(it, own, colors, scheme).badge }
    val letter by transition.animateColor({ fade() }, label = "letter") { faceOf(it, own, colors, scheme).letter }
    val badgeFill by transition.animateFloat({ fade() }, label = "badgeFill") { faceOf(it, own, colors, scheme).badgeFill }
    val strength = transition.animateFloat({ fade() }, label = "strength") { faceOf(it, own, colors, scheme).alpha }
    val words = transition.animateFloat({ fade() }, label = "words") { if (it == TileState.WAITING) 0f else 1f }
    val sweep = transition.animateFloat(
        { if (targetState == TileState.CORRECT) Motion.move(Motion.LARGE, delay = SWEEP_DELAY_MS) else snap() }, label = "sweep",
    ) { if (it == TileState.CORRECT) 1f else 0f }
    val glow = transition.animateFloat(
        { if (targetState == TileState.CORRECT) Motion.move(Motion.MEDIUM, delay = SWEEP_DELAY_MS + Motion.SMALL) else Motion.move(Motion.SMALL) }, label = "glow",
    ) { if (it == TileState.CHOSEN || it == TileState.CORRECT) 1f else 0f }
    val shake = transition.animateFloat({ if (targetState == TileState.WRONG_PICK) tween(SHAKE_MS, easing = LinearEasing) else snap() }, label = "shake") {
        if (it == TileState.WRONG_PICK) 1f else 0f
    }

    val stateText = when (state) {
        TileState.OPEN, TileState.WAITING -> null
        TileState.SENDING -> stringResource(R.string.answer_sending)
        TileState.CHOSEN -> stringResource(R.string.tile_state_locked)
        TileState.FADED -> stringResource(R.string.tile_state_not_chosen)
        TileState.CORRECT -> stringResource(R.string.tile_state_correct)
        TileState.WRONG_PICK -> stringResource(R.string.tile_state_wrong)
        TileState.NEUTRAL -> null
    }
    val pickedBy = if (pickers.isEmpty()) null else stringResource(R.string.tile_picked_by, playerNames(pickers.map { it.name }))
    val spokenState = listOfNotNull(stateText, pickedBy).joinToString(". ")
    val label = stringResource(R.string.tile_label, style.letter, text)
    val interaction = remember { MutableInteractionSource() }
    // Where the words are on the tile, for the green to change their colour exactly where it passes.
    val tile = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // Two by two in half the width of a phone on its side: long words need every bit of it.
    val narrow = Trivia.layout.short
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val light = if (state == TileState.CORRECT) colors.success else own.edge

    Box(modifier.graphicsLayer { translationX = shakeAt(shake.value) * 6.dp.toPx() }.pressScale(interaction), propagateMinConstraints = true) {
        // Its own layer, faded stroke by stroke: a layer faded as a whole would cut the light off at the tile's edge.
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    alpha = glow.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .neonGlow(TileShape, light),
        )
        Surface(
            onClick = onClick,
            enabled = state == TileState.OPEN,
            modifier = Modifier
                .heightIn(min = minHeight)
                .graphicsLayer { alpha = strength.value }
                .semantics(mergeDescendants = true) {
                    contentDescription = label
                    role = Role.Button
                    if (spokenState.isNotEmpty()) stateDescription = spokenState
                },
            shape = TileShape,
            color = container,
            contentColor = content,
            border = BorderStroke(edgeWidth, edge),
            interactionSource = interaction,
        ) {
            Box(Modifier.onPlaced { tile[0] = it }, contentAlignment = Alignment.CenterStart) {
                Box(Modifier.matchParentSize().drawBehind { fillFromStart(sweep.value, colors.success) })
                Row(
                    Modifier.padding(horizontal = if (narrow) 10.dp else 14.dp, vertical = 12.dp).clearAndSetSemantics { },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (narrow) 9.dp else 14.dp),
                ) {
                    LetterBadge(style, badge, letter, badgeFill)
                    // Grows to a second line, and to make room for who picked it, from the middle: the letter stays centred all along.
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.animateContentSize(Motion.move(Motion.MEDIUM)), contentAlignment = Alignment.CenterStart) {
                            if (words.value < 1f) TextToCome(style, Modifier.graphicsLayer { alpha = 1f - words.value })
                            Text(
                                text,
                                style = if (narrow) TriviaType.answer.copy(fontSize = 16.sp, lineHeight = 21.sp) else TriviaType.answer,
                                modifier = Modifier
                                    .graphicsLayer {
                                        alpha = words.value
                                        translationX = (1f - words.value) * 8.dp.toPx() * if (rtl) -1 else 1
                                    }
                                    .inkedBy(sweep, tile, colors.onSuccess),
                            )
                        }
                        AnimatedVisibility(
                            pickers.isNotEmpty(),
                            enter = expandVertically(Motion.move(Motion.MEDIUM), clip = false) + fadeIn(Motion.appear(Motion.SMALL, delay = Motion.PRESS)),
                            exit = fadeOut(Motion.leave()),
                        ) {
                            Pickers(pickers, ring = if (state == TileState.CORRECT) colors.onSuccess else content, Modifier.padding(top = 6.dp))
                        }
                    }
                    // The slot is there from the start, so an answer never wraps differently once it is marked.
                    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                        when (state) {
                            TileState.CORRECT -> Mark(transition, SWEEP_DELAY_MS + Motion.SMALL) { Icon(Icons.Rounded.CheckCircle, null, Modifier.size(28.dp), tint = colors.onSuccess) }
                            TileState.WRONG_PICK -> Mark(transition, 0) { Icon(Icons.Rounded.Cancel, null, Modifier.size(28.dp), tint = scheme.error) }
                            TileState.CHOSEN -> Mark(transition, 0) { Icon(Icons.Rounded.Lock, null, Modifier.size(22.dp)) }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}

/** A tick, cross or lock that pops in, unless the tile was first drawn with it. */
@Composable
private fun Mark(transition: Transition<TileState>, delayMs: Int, icon: @Composable () -> Unit) {
    val settled = remember { !transition.isRunning && transition.currentState == transition.targetState }
    Box(if (settled) Modifier else Modifier.popIn(delayMs)) { icon() }
}

/** How far a front that leans like the corners are cut has come across a tile of [size]. */
private fun DrawScope.swept(share: Float, tile: Size): Path {
    val front = (tile.width + tile.height) * share
    return Path().apply {
        moveTo(0f, 0f)
        lineTo(front, 0f)
        lineTo(front - tile.height, tile.height)
        lineTo(0f, tile.height)
        close()
        if (layoutDirection == LayoutDirection.Rtl) transform(Matrix().apply { translate(tile.width); scale(-1f) })
    }
}

private fun DrawScope.fillFromStart(share: Float, color: Color) {
    if (share >= 1f) drawRect(color) else if (share > 0f) drawPath(swept(share, size), color)
}

/** Turns the words to [ink] as far as the same front has come. */
private fun Modifier.inkedBy(sweep: State<Float>, tile: Array<LayoutCoordinates?>, ink: Color): Modifier {
    var own: LayoutCoordinates? = null
    return onPlaced { own = it }
        .graphicsLayer { compositingStrategy = if (sweep.value > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
        .drawWithContent {
            drawContent()
            val share = sweep.value
            if (share <= 0f) return@drawWithContent
            val whole = tile[0]?.takeIf { it.isAttached }
            val here = own?.takeIf { it.isAttached }
            if (share >= 1f || whole == null || here == null) {
                drawRect(ink, blendMode = BlendMode.SrcAtop)
            } else {
                val at = whole.localPositionOf(here, Offset.Zero)
                translate(-at.x, -at.y) { drawPath(swept(share, whole.size.toSize()), ink, blendMode = BlendMode.SrcAtop) }
            }
        }
}

/** Stands in for an answer that is not there yet. */
@Composable
private fun TextToCome(style: AnswerTileStyle, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(if (style.ordinal % 2 == 0) 0.6f else 0.45f).height(12.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), CutCornerShape(3.dp)))
}

/** The avatars of everyone who chose a tile, your own ringed; more than five end in "+3". */
@Composable
private fun Pickers(pickers: List<TilePicker>, ring: Color, modifier: Modifier = Modifier) {
    // Your own comes first, so it is never one of those folded away.
    val overflow = Overflow.of(pickers.sortedByDescending { it.isYou }, MAX_PICKERS)
    // Side by side where there is room for that, overlapping on a narrow tile.
    Layout(modifier = modifier, content = {
        overflow.shown.forEach { p ->
            Avatar(p.name, p.id, size = 26.dp, modifier = if (p.isYou) Modifier.border(2.dp, ring, CircleShape).padding(3.dp) else Modifier.border(1.dp, ring, CircleShape).padding(1.dp))
        }
        if (overflow.more > 0) Text(stringResource(R.string.pickers_more, overflow.more), style = MaterialTheme.typography.labelLarge)
    }) { measurables, constraints ->
        val parts = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val gap = 4.dp.roundToPx()
        val natural = parts.sumOf { it.width } + gap * (parts.size - 1)
        val over = if (parts.size > 1 && natural > constraints.maxWidth) (natural - constraints.maxWidth + parts.size - 2) / (parts.size - 1) else 0
        val height = parts.maxOf { it.height }
        layout(natural - over * (parts.size - 1), height) {
            var x = 0
            parts.forEachIndexed { i, part ->
                part.placeRelative(x, (height - part.height) / 2, zIndex = -i.toFloat())
                x += part.width + gap - over
            }
        }
    }
}

/**
 * The tile's letter inside its shape: circle, hexagon, square or four-point star. The badge grows with the font
 * size, up to a point, and the letter keeps its proportion to the badge so it always fits. [fill] goes from an outline (0) to solid (1).
 */
@Composable
fun LetterBadge(style: AnswerTileStyle, color: Color, letter: Color, fill: Float, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val density = LocalDensity.current
    val grown = size * density.fontScale.coerceIn(1f, MAX_BADGE_GROWTH)
    val height = with(density) { (grown / 2).toSp() }
    Box(
        modifier.size(grown).background(color.copy(alpha = fill), style.badge).then(if (fill < 1f) Modifier.border(1.5.dp, color, style.badge) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(style.letter, style = TriviaType.badgeLetter.copy(fontSize = height, lineHeight = height), color = lerp(color, letter, fill))
    }
}
