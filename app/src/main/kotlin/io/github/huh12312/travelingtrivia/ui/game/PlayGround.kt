package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import io.github.huh12312.travelingtrivia.ui.motion.Motion
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import kotlin.random.Random

private const val GRAIN_SIZE = 128

/** Fine static noise, light and dark in equal parts, so the slow gradients under it do not show steps. */
private val grain: ImageBitmap by lazy {
    val random = Random(41)
    val pixels = IntArray(GRAIN_SIZE * GRAIN_SIZE) {
        val strength = random.nextInt(0, 8)
        (strength shl 24) or if (random.nextBoolean()) 0xFFFFFF else 0
    }
    android.graphics.Bitmap.createBitmap(pixels, GRAIN_SIZE, GRAIN_SIZE, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * The ground of the whole game: night, a little lighter overhead, with one soft light off to the side behind the question in the colour of its
 * theme ([light]). It stays put while questions come and go over it; only the colour of the light drifts from one to the next.
 */
@Composable
fun Modifier.playGround(light: Color): Modifier {
    val scheme = MaterialTheme.colorScheme
    val colors = Trivia.colors
    val glow by animateColorAsState(light, Motion.move(Motion.COUNT), label = "light")
    val sky = if (colors.glows) lerp(scheme.background, scheme.surfaceContainer, 0.75f) else scheme.background
    val ground = scheme.background
    val strength = when {
        colors.glows -> 0.13f
        colors.isDark -> 0f
        else -> 0.07f
    }
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val fall = Brush.verticalGradient(0f to sky, 0.55f to ground, 1f to ground)
        val centre = Offset(size.width * 0.82f, size.height * 0.26f)
        val radius = maxOf(size.width, size.height * 0.5f) * 0.95f
        // Several stops, so that it falls off like light and has no edge.
        val halo = Brush.radialGradient(
            0f to glow.copy(alpha = strength),
            0.25f to glow.copy(alpha = strength * 0.68f),
            0.5f to glow.copy(alpha = strength * 0.32f),
            0.75f to glow.copy(alpha = strength * 0.09f),
            1f to glow.copy(alpha = 0f),
            center = centre, radius = radius,
        )
        val noise = ShaderBrush(ImageShader(grain, TileMode.Repeated, TileMode.Repeated))
        onDrawBehind {
            drawRect(fall)
            if (strength > 0f) drawRect(halo)
            if (colors.glows) drawRect(noise)
        }
    }
}

/** What the panel of a reveal and the cards of a lobby are made of: a clear step up from the ground. White where the ground is light. */
@Composable
fun raisedColor(): Color = if (Trivia.colors.isDark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface

/** The same for the rows of a list, which need less of a step. */
@Composable
fun rowColor(): Color = if (Trivia.colors.isDark) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface
