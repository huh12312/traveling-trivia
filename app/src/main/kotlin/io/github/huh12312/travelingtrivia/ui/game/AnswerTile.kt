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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import io.github.huh12312.travelingtrivia.ui.components.pressScale
import io.github.huh12312.travelingtrivia.ui.theme.AnswerTileStyle
import io.github.huh12312.travelingtrivia.ui.theme.TileShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType

enum class TileState {
    /** Open for a tap. */
    OPEN,

    /** The player's locked-in pick, before the reveal. */
    CHOSEN,

    /** Not picked; fades to 40% once the player has locked in. */
    FADED,

    /** Reveal: the right answer. */
    CORRECT,

    /** Reveal: the player's pick, and it was wrong. */
    WRONG_PICK,

    /** Reveal: neither picked nor correct. */
    NEUTRAL,
}

/**
 * One multiple-choice answer. Colour is never the only cue: the tile always shows its letter in its own
 * badge shape, and the reveal adds a tick or a cross and a spoken state.
 *
 * @param animate play the reveal pop (correct) or shake (wrong pick) once when the state arrives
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
) {
    val colors = Trivia.colors
    val scheme = MaterialTheme.colorScheme
    val container: Color
    val content: Color
    val border: BorderStroke
    when (state) {
        TileState.OPEN, TileState.FADED -> {
            container = style.color
            content = style.onColor
            border = BorderStroke(2.dp, scheme.outline)
        }
        TileState.CHOSEN -> {
            container = style.color
            content = style.onColor
            border = BorderStroke(4.dp, scheme.onBackground)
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
        TileState.CHOSEN -> stringResource(R.string.tile_state_locked)
        TileState.FADED -> stringResource(R.string.tile_state_not_chosen)
        TileState.CORRECT -> stringResource(R.string.tile_state_correct)
        TileState.WRONG_PICK -> stringResource(R.string.tile_state_wrong)
        TileState.NEUTRAL -> null
    }
    val label = stringResource(R.string.tile_label, style.letter, text)
    val shakePx = with(LocalDensity.current) { 6.dp.toPx() }
    val interaction = remember { MutableInteractionSource() }

    Surface(
        onClick = onClick,
        enabled = state == TileState.OPEN,
        modifier = modifier
            .heightIn(min = minHeight)
            .graphicsLayer {
                alpha = if (state == TileState.FADED) 0.4f else 1f
                scaleX = scale.value
                scaleY = scale.value
                translationX = shake.value * shakePx
            }
            .pressScale(interaction)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
                if (stateText != null) stateDescription = stateText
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
            LetterBadge(style, onTile = content, tile = container, outlined = state == TileState.NEUTRAL || state == TileState.WRONG_PICK)
            Text(text, style = TriviaType.answer, modifier = Modifier.weight(1f))
            when (state) {
                TileState.CORRECT -> Icon(Icons.Rounded.CheckCircle, null, Modifier.size(28.dp))
                TileState.WRONG_PICK -> Icon(Icons.Rounded.Cancel, null, Modifier.size(28.dp), tint = scheme.error)
                TileState.CHOSEN -> Icon(Icons.Rounded.Lock, null, Modifier.size(22.dp))
                else -> Unit
            }
        }
    }
}

/** The tile's letter inside its shape: circle, hexagon, square or four-point star. */
@Composable
fun LetterBadge(style: AnswerTileStyle, onTile: Color, tile: Color, outlined: Boolean, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    Box(
        modifier
            .size(size)
            .then(
                if (outlined) Modifier.border(2.dp, onTile, style.badge) else Modifier.clip(style.badge).background(onTile),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(style.letter, style = TriviaType.badgeLetter, color = if (outlined) onTile else tile)
    }
}
