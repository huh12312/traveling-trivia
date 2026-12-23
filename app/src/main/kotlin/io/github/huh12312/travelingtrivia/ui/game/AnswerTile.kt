package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.ui.components.Avatar
import io.github.huh12312.travelingtrivia.ui.components.pressScale
import io.github.huh12312.travelingtrivia.ui.theme.AnswerTileStyle
import io.github.huh12312.travelingtrivia.ui.theme.TileShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
import io.github.huh12312.travelingtrivia.ui.theme.neonGlow

enum class TileState {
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

/**
 * One multiple-choice answer. Colour is never the only cue: the tile always shows its letter in its own
 * badge shape, and the reveal adds a tick or a cross and a spoken state.
 *
 * @param animate play the reveal pop (correct) or shake (wrong pick) once when the state arrives
 * @param pickers who chose this answer; only ever pass it at the reveal
 */
@Composable
fun AnswerTile(
    style: AnswerTileStyle,
    text: String,
    state: TileState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = 64.dp,
    animate: Boolean = false,
    pickers: List<TilePicker> = emptyList(),
) {
    val colors = Trivia.colors
    val scheme = MaterialTheme.colorScheme
    val container: Color
    val content: Color
    val border: BorderStroke
    val own = if (colors.isDark) style.dark else style.light
    when (state) {
        TileState.OPEN, TileState.FADED -> {
            container = own.fill
            content = scheme.onSurface
            border = BorderStroke(2.dp, own.edge)
        }
        // Picked: the outline's colour floods the tile.
        TileState.SENDING, TileState.CHOSEN -> {
            container = own.edge
            content = own.ink
            border = BorderStroke(3.dp, scheme.onBackground)
        }
        TileState.CORRECT -> {
            container = colors.success
            content = colors.onSuccess
            border = BorderStroke(2.dp, colors.success)
        }
        TileState.WRONG_PICK -> {
            container = scheme.surface
            content = scheme.onSurface
            border = BorderStroke(3.dp, scheme.error)
        }
        TileState.NEUTRAL -> {
            container = colors.neutralTile
            content = colors.onNeutralTile
            border = BorderStroke(1.dp, scheme.outlineVariant)
        }
    }

    val scale = remember { Animatable(1f) }
    val shake = remember { Animatable(0f) }
    val reduced = Trivia.reducedMotion
    LaunchedEffect(state, animate) {
        if (!animate || reduced) return@LaunchedEffect
        when (state) {
            // Pop to 1.05 and back over 300 ms.
            TileState.CORRECT -> {
                scale.animateTo(1.05f, tween(150))
                scale.animateTo(1f, tween(150))
            }
            // Shake 6dp either side for 240 ms.
            TileState.WRONG_PICK -> shake.animateTo(
                0f,
                keyframes {
                    durationMillis = 240
                    0f at 0
                    -1f at 40
                    1f at 100
                    -1f at 160
                    1f at 210
                    0f at 240
                },
            )
            else -> Unit
        }
    }

    val stateText = when (state) {
        TileState.OPEN -> null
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
    val shakePx = with(LocalDensity.current) { 6.dp.toPx() }
    val interaction = remember { MutableInteractionSource() }

    Surface(
        onClick = onClick,
        enabled = state == TileState.OPEN,
        modifier = modifier
            .heightIn(min = minHeight)
            .graphicsLayer {
                alpha = if (state == TileState.FADED) FADED_ALPHA else 1f
                scaleX = scale.value
                scaleY = scale.value
                translationX = shake.value * shakePx
                // Kept as a picture while the clock runs next to it: cut corners cost more to draw than round ones.
                if (state == TileState.OPEN) compositingStrategy = CompositingStrategy.Offscreen
            }
            .pressScale(interaction)
            .then(
                when (state) {
                    TileState.CHOSEN -> Modifier.neonGlow(TileShape, own.edge)
                    TileState.CORRECT -> Modifier.neonGlow(TileShape, colors.success)
                    else -> Modifier
                },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
                if (spokenState.isNotEmpty()) stateDescription = spokenState
            },
        shape = TileShape,
        color = container,
        contentColor = content,
        border = border,
        interactionSource = interaction,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp).clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val lit = state == TileState.OPEN || state == TileState.FADED
            LetterBadge(
                style,
                onTile = if (lit) own.edge else content,
                tile = if (lit) own.ink else container,
                outlined = state == TileState.NEUTRAL || state == TileState.WRONG_PICK,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text, style = TriviaType.answer)
                if (pickers.isNotEmpty()) Pickers(pickers, ring = content)
            }
            when (state) {
                TileState.CORRECT -> Icon(Icons.Rounded.CheckCircle, null, Modifier.size(28.dp))
                TileState.WRONG_PICK -> Icon(Icons.Rounded.Cancel, null, Modifier.size(28.dp), tint = scheme.error)
                TileState.CHOSEN -> Icon(Icons.Rounded.Lock, null, Modifier.size(22.dp))
                else -> Unit
            }
        }
    }
}

/** The avatars of everyone who chose a tile, your own ringed; more than five end in "+3". */
@Composable
private fun Pickers(pickers: List<TilePicker>, ring: Color) {
    // Your own comes first, so it is never one of those folded away.
    val overflow = Overflow.of(pickers.sortedByDescending { it.isYou }, MAX_PICKERS)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        overflow.shown.forEach { p ->
            Avatar(p.name, p.id, size = 26.dp, modifier = if (p.isYou) Modifier.border(2.dp, ring, CircleShape).padding(3.dp) else Modifier.border(1.dp, ring, CircleShape).padding(1.dp))
        }
        if (overflow.more > 0) Text(stringResource(R.string.pickers_more, overflow.more), style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * The tile's letter inside its shape: circle, hexagon, square or four-point star. The badge grows with the font
 * size, up to a point, and the letter keeps its proportion to the badge so it always fits.
 */
@Composable
fun LetterBadge(style: AnswerTileStyle, onTile: Color, tile: Color, outlined: Boolean, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val density = LocalDensity.current
    val grown = size * density.fontScale.coerceIn(1f, MAX_BADGE_GROWTH)
    val letter = with(density) { (grown / 2).toSp() }
    Box(
        modifier
            .size(grown)
            .then(
                if (outlined) Modifier.border(2.dp, onTile, style.badge) else Modifier.clip(style.badge).background(onTile),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(style.letter, style = TriviaType.badgeLetter.copy(fontSize = letter, lineHeight = letter), color = if (outlined) onTile else tile)
    }
}
