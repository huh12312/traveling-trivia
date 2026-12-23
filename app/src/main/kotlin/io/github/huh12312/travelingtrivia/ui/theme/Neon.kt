package io.github.huh12312.travelingtrivia.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// The light in the design (docs/DESIGN.md section 3). All of it is strokes and gradients that are worked out once per size,
// so it looks the same on Android 8 as on the newest, and costs next to nothing while things move. No blurs.

/** Strokes over one another that fall off like light: how wide each is as a share of the spread, and how strong. */
private val FALL_OFF = listOf(1f to 0.03f, 0.86f to 0.03f, 0.72f to 0.04f, 0.58f to 0.05f, 0.44f to 0.07f, 0.3f to 0.10f, 0.16f to 0.16f)

/**
 * Light spilling over the edge of [shape], drawn underneath it. For the one or two things on a screen that matter now: the
 * main button, a locked-in answer. Nothing at all in the light scheme and with more contrast ([TriviaColors.glows]).
 */
@Composable
fun Modifier.neonGlow(shape: Shape, color: Color, spread: Dp = 9.dp): Modifier {
    if (!Trivia.colors.glows) return this
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val strokes = FALL_OFF.map { (share, alpha) -> Stroke(spread.toPx() * 2 * share, join = StrokeJoin.Round) to color.copy(alpha = alpha) }
        onDrawBehind { strokes.forEach { (stroke, light) -> drawOutline(outline, light, style = stroke) } }
    }
}

/** The same for a few large letters: the room code, the winner. Null where nothing glows. */
@Composable
fun neonShadow(color: Color): Shadow? = if (Trivia.colors.glows) Shadow(color.copy(alpha = 0.55f), blurRadius = 24f) else null

/** A hairline of light that fades out at both ends, in place of a divider. */
@Composable
fun LightLine(modifier: Modifier = Modifier) {
    val color = if (Trivia.colors.isDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Box(modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, color.copy(alpha = 0.6f), Color.Transparent))))
}

/**
 * The night drive behind Home, the lobby and the results: a horizon with light behind it, a road grid running up to it and two
 * trails of light. Kept faint enough for text to sit on, and drawn once into a picture of its own, so scrolling never redraws it.
 */
@Composable
fun Modifier.neonHorizon(): Modifier {
    val scheme = MaterialTheme.colorScheme
    val colors = Trivia.colors
    val strength = if (!colors.isDark) 0.5f else if (colors.glows) 1f else 0.35f
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache { horizon(scheme.background, scheme.primary, if (colors.isDark) scheme.tertiaryContainer else scheme.primaryContainer, scheme.secondary, strength) }
}

private fun CacheDrawScope.horizon(ground: Color, line: Color, sky: Color, trail: Color, strength: Float): DrawResult {
    val w = size.width
    val h = size.height
    val y = h * 0.70f
    val vanish = Offset(w * 0.62f, y)
    val halo = Brush.radialGradient(
        listOf(sky.copy(alpha = 0.75f * strength), sky.copy(alpha = 0.28f * strength), Color.Transparent),
        center = vanish,
        radius = maxOf(w, h * 0.55f) * 0.75f,
    )
    val edge = Brush.horizontalGradient(
        listOf(Color.Transparent, line.copy(alpha = 0.45f * strength), Color.Transparent), startX = vanish.x - w * 0.75f, endX = vanish.x + w * 0.75f,
    )
    // Lines fade as they run away towards the horizon.
    val grid = Brush.verticalGradient(listOf(line.copy(alpha = 0.02f * strength), line.copy(alpha = 0.22f * strength)), startY = y, endY = h)
    val thin = 1.dp.toPx()
    val down = h - y
    val rows = listOf(0.05f, 0.13f, 0.25f, 0.43f, 0.69f)
    val road = Path().apply {
        for (i in -7..7) {
            moveTo(vanish.x + i * w * 0.03f, y)
            lineTo(vanish.x + i * w * 0.34f, h)
        }
    }
    fun curve(from: Float, to: Float) = Path().apply {
        moveTo(w * to, h)
        cubicTo(w * (to + 0.42f), h - down * 0.42f, vanish.x + w * 0.22f, h - down * 0.72f, w * from, y)
    }
    val cyanTrail = curve(0.50f, -0.12f)
    val amberTrail = curve(0.55f, 0.06f)
    fun fading(color: Color, alpha: Float) =
        Brush.verticalGradient(listOf(Color.Transparent, color.copy(alpha = alpha * strength)), startY = y, endY = h)
    val trails = listOf(cyanTrail to line, amberTrail to trail).flatMap { (path, color) ->
        listOf(
            Triple(path, fading(color, 0.10f), Stroke(12.dp.toPx())),
            Triple(path, fading(color, 0.16f), Stroke(5.dp.toPx())),
            Triple(path, fading(color, 0.50f), Stroke(1.5.dp.toPx())),
        )
    }
    val below = Size(w, down)
    val gridStroke = Stroke(thin)
    return onDrawBehind {
        drawRect(ground)
        drawRect(halo)
        // The road hides the lower half of the light.
        drawRect(ground.copy(alpha = 0.72f), topLeft = Offset(0f, y), size = below)
        drawPath(road, grid, style = gridStroke)
        rows.forEach { drawRect(grid, topLeft = Offset(0f, y + down * it), size = Size(w, thin)) }
        drawRect(edge, topLeft = Offset(0f, y), size = Size(w, thin))
        trails.forEach { (path, brush, stroke) -> drawPath(path, brush, style = stroke) }
    }
}
