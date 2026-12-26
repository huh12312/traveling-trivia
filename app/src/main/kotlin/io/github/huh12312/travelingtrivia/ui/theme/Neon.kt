package io.github.huh12312.travelingtrivia.ui.theme

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random

// The light in the design (docs/DESIGN.md section 3). Everything here is worked out once per size and then only composited,
// so it looks the same on Android 8 as on the newest, and costs next to nothing while things move.

/**
 * Light spilling over the edge of [shape], drawn underneath it: a tight halo that hugs the edge and a wide, faint one around
 * that. For the one thing on a screen that matters now: the main button, a locked-in answer. Nothing at all in the light scheme
 * and with more contrast ([TriviaColors.glows]).
 *
 * It reaches about three times [spread] beyond the shape, so whatever holds it must not clip.
 * [far] is the colour of the wide halo; light from a cyan tube turns blue as it falls off, as it does in the logo.
 */
@Composable
fun Modifier.neonGlow(shape: Shape, color: Color, spread: Dp = 9.dp, far: Color = color): Modifier {
    if (!Trivia.colors.glows) return this
    return drawWithCache {
        val tight = Halo.of(shape, size, layoutDirection, this, spread.toPx() * 0.8f, 2)
        val wide = Halo.of(shape, size, layoutDirection, this, spread.toPx() * 2.9f, 4)
        onDrawBehind {
            drawIntoCanvas {
                wide?.draw(it.nativeCanvas, far.copy(alpha = far.alpha * 0.42f))
                tight?.draw(it.nativeCanvas, color.copy(alpha = color.alpha * 0.62f))
            }
        }
    }
}

/**
 * A blurred silhouette, kept without its colour so that one picture serves every tint. Blurring is done in software because
 * the hardware canvas only learned it later than Android 8, and at a fraction of the size because nothing in a blur is sharp.
 */
private class Halo(private val mask: Bitmap, private val margin: Float, private val size: Size) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF(-margin, -margin, size.width + margin, size.height + margin)

    fun draw(canvas: android.graphics.Canvas, color: Color) {
        paint.color = color.toArgb()
        canvas.drawBitmap(mask, null, bounds, paint)
    }

    private data class Key(val shape: Shape, val size: Size, val direction: LayoutDirection, val density: Float, val radius: Float)

    companion object {
        /** Buttons and tiles come in a handful of sizes, and lists of them share one. */
        private val made = object : LruCache<Key, Halo>(2 * 1024 * 1024) {
            override fun sizeOf(key: Key, value: Halo) = value.mask.allocationByteCount
        }

        fun of(shape: Shape, size: Size, direction: LayoutDirection, density: Density, radius: Float, shrink: Int): Halo? {
            if (size.minDimension < 1f || radius <= 0f) return null
            val key = Key(shape, size, direction, density.density, radius)
            made.get(key)?.let { return it }
            // A whole number of shrunken pixels all round, or the halo would sit a fraction off its shape.
            val margin = ceil(radius * 1.15f / shrink) * shrink
            val width = ceil((size.width + 2 * margin) / shrink)
            val height = ceil((size.height + 2 * margin) / shrink)
            val mask = Bitmap.createBitmap(width.toInt(), height.toInt(), Bitmap.Config.ALPHA_8)
            val outline = Path().apply { addOutline(shape.createOutline(size, direction, density)) }.asAndroidPath()
            android.graphics.Canvas(mask).apply {
                scale(width / (size.width + 2 * margin), height / (size.height + 2 * margin))
                translate(margin, margin)
                drawPath(outline, Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL) })
            }
            return Halo(mask, margin, size).also { made.put(key, it) }
        }
    }
}

/** The same for a few large letters: the room code, the winner. Null where nothing glows. */
@Composable
fun neonShadow(color: Color): Shadow? = if (Trivia.colors.glows) Shadow(color.copy(alpha = 0.55f), blurRadius = 24f) else null

/** One pixel of the device, whatever its density. */
@Composable
fun hairline(): Dp = with(LocalDensity.current) { 1f.toDp() }

/** A hairline that fades out at both ends, in place of a divider. */
@Composable
fun LightLine(modifier: Modifier = Modifier) {
    val color = if (Trivia.colors.isDark) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant
    Box(modifier.fillMaxWidth().height(hairline()).background(Brush.horizontalGradient(0f to Color.Transparent, 0.12f to color.copy(alpha = 0.55f), 0.88f to color.copy(alpha = 0.55f), 1f to Color.Transparent)))
}

/**
 * The ground every screen stands on: the night a little lighter towards the top, one soft light off to a side, and grain. Quiet
 * enough for text anywhere on it. Drawn once into a picture of its own, so scrolling never redraws it.
 */
@Composable
fun Modifier.nightGround(): Modifier = ground { null }

/**
 * The same with the road ahead: a horizon at [horizon] of the height, light behind it and a floor of faint lines that comes out of
 * nothing there and goes back to nothing at the edges. For the few screens where people wait rather than read.
 *
 * [focus] puts the point where the light stands somewhere exact instead, in pixels; it is read while drawing.
 */
@Composable
fun Modifier.neonHorizon(horizon: Float = 0.7f, focus: (() -> Offset?)? = null): Modifier =
    ground { size -> focus?.invoke() ?: Offset(size.width * 0.5f, size.height * horizon) }

@Composable
private fun Modifier.ground(road: (Size) -> Offset?): Modifier {
    val scheme = MaterialTheme.colorScheme
    val colors = Trivia.colors
    // With more contrast the ground is one flat colour: nothing may eat into the text on it.
    if (colors.isDark && !colors.glows) return background(scheme.background)
    val look = if (colors.isDark) {
        GroundLook(
            high = scheme.surfaceContainerLow, base = scheme.background, light = scheme.tertiaryContainer, line = scheme.primary,
            lightAlpha = 0.55f, lineAlpha = 0.17f, vignette = 0.42f, grain = 1f,
        )
    } else {
        GroundLook(
            high = scheme.surfaceContainerLowest, base = scheme.background, light = scheme.primaryContainer, line = scheme.outline,
            lightAlpha = 0.5f, lineAlpha = 0.16f, vignette = 0f, grain = 0.5f,
        )
    }
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val at = road(size)
        if (at == null) plain(look) else road(look, at)
    }
}

private class GroundLook(
    val high: Color,
    val base: Color,
    val light: Color,
    val line: Color,
    val lightAlpha: Float,
    val lineAlpha: Float,
    val vignette: Float,
    val grain: Float,
)

/**
 * A light without a visible edge: a straight run from full to nothing shows a disc, this falls off like a real one. One small
 * picture without a colour, stretched to whatever size and shape the light has where it falls.
 */
private object SoftLight {
    private const val SIDE = 128

    private val mask: Bitmap by lazy {
        val middle = (SIDE - 1) / 2f
        val pixels = IntArray(SIDE * SIDE) { i ->
            val away = Offset((i % SIDE - middle) / middle, (i / SIDE - middle) / middle).getDistance()
            val left = (1f - away * away).coerceAtLeast(0f)
            Color.Black.copy(alpha = left * left * left).toArgb()
        }
        Bitmap.createBitmap(pixels, SIDE, SIDE, Bitmap.Config.ARGB_8888).extractAlpha()
    }

    /** Draws it with its middle at [center], [across] wide and [tall] high from there to its edges. */
    fun DrawScope.softLight(color: Color, center: Offset, across: Float, tall: Float) = drawIntoCanvas {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { this.color = color.toArgb() }
        it.nativeCanvas.drawBitmap(mask, null, RectF(center.x - across, center.y - tall, center.x + across, center.y + tall), paint)
    }
}

private fun CacheDrawScope.plain(look: GroundLook): DrawResult {
    val sky = Brush.verticalGradient(0f to look.high, 0.45f to look.base, 1f to look.base)
    val reach = maxOf(size.width, size.height * 0.5f)
    return onDrawBehind {
        drawRect(sky)
        with(SoftLight) { softLight(look.light.copy(alpha = look.lightAlpha * 0.62f), Offset(size.width * 0.86f, 0f), reach, reach) }
        drawRect(Grain.brush, alpha = look.grain)
    }
}

private fun CacheDrawScope.road(look: GroundLook, at: Offset): DrawResult {
    val w = size.width
    val h = size.height
    // On a whole pixel, or the horizon is a grey smear instead of a line.
    val y = at.y.roundToInt().toFloat().coerceIn(1f, h - 1f)
    val x = at.x
    val down = h - y
    val dark = look.vignette > 0f
    val sky = Brush.verticalGradient(0f to look.base, 1f to lerp(look.base, look.high, 0.75f), startY = 0f, endY = y)
    val floor = Brush.verticalGradient(0f to lerp(look.base, look.high, 0.75f), 0.55f to look.base, 1f to look.base, startY = y, endY = h)
    val reach = minOf(w, h * 0.62f)
    // Right across, however wide: brightest under the light and gone at the edges of the screen, or beyond them on a phone.
    val left = minOf(0f, x - reach * 0.75f)
    val right = maxOf(w, x + reach * 0.75f)
    val rim = Brush.horizontalGradient(
        0f to look.line.copy(alpha = 0f), (x - left) / (right - left) to look.line.copy(alpha = look.lineAlpha * 2.4f), 1f to look.line.copy(alpha = 0f), startX = left, endX = right,
    )

    // A floor of squares in one-point perspective: lines that meet at the vanishing point, and rows at 1/distance.
    val spacing = reach * 0.30f
    val fan = Path().apply {
        // Half a square to the side: a line straight down the middle looks like a divider.
        for (i in -14..13) {
            moveTo(x, y)
            lineTo(x + (i + 0.5f) * spacing, h)
        }
    }
    val rows = generateSequence(1f) { it + 0.30f }.map { (y + down / it).roundToInt().toFloat() }.takeWhile { it - y > down * 0.09f }.toList()
    // Nothing at the horizon, where the lines would crowd into a haze, most in the middle distance, nothing at the bottom edge.
    val depth = Brush.verticalGradient(
        0f to look.line.copy(alpha = 0f), 0.10f to look.line.copy(alpha = look.lineAlpha * 0.15f), 0.45f to look.line.copy(alpha = look.lineAlpha),
        0.75f to look.line.copy(alpha = look.lineAlpha * 0.7f), 1f to look.line.copy(alpha = 0f), startY = y, endY = h,
    )
    val sides = Brush.horizontalGradient(0f to Color.Transparent, 0.32f to Color.Black, 0.68f to Color.Black, 1f to Color.Transparent, startX = x - w * 0.62f, endX = x + w * 0.62f)
    val vignette = Brush.radialGradient(
        0f to Color.Transparent, 0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = look.vignette), center = Offset(w / 2, h * 0.45f), radius = Offset(w / 2, h * 0.55f).getDistance(),
    )
    val below = Size(w, down)
    val thin = Stroke(1f)
    return onDrawBehind {
        drawRect(sky, size = Size(w, y))
        clipRect(bottom = y) { with(SoftLight) { softLight(look.light.copy(alpha = look.lightAlpha * 1.15f), Offset(x, y - reach * 0.18f), reach * 0.95f, reach * 0.95f) } }
        drawRect(floor, topLeft = Offset(0f, y), size = below)
        // What the light leaves on the road: the same light, lying down.
        clipRect(top = y) { with(SoftLight) { softLight(look.light.copy(alpha = look.lightAlpha * 0.8f), Offset(x, y), reach * 0.62f, reach * 0.21f) } }
        drawIntoCanvas { canvas ->
            canvas.saveLayer(Rect(0f, y, w, h), androidx.compose.ui.graphics.Paint())
        }
        drawPath(fan, depth, style = thin)
        rows.forEach { drawRect(depth, topLeft = Offset(0f, it), size = Size(w, 1f)) }
        drawRect(sides, topLeft = Offset(0f, y), size = below, blendMode = BlendMode.DstIn)
        drawIntoCanvas { it.restore() }
        drawRect(rim, topLeft = Offset(0f, y), size = Size(w, 1f))
        if (dark) drawRect(vignette)
        drawRect(Grain.brush, alpha = look.grain)
    }
}

/**
 * Still noise, a couple of steps of brightness either way. Eight bits hold about twenty shades between the darkest and lightest
 * parts of the ground, each a band as tall as a thumb; grain breaks up their edges.
 */
private object Grain {
    private const val SIDE = 256

    val brush: ShaderBrush by lazy {
        val random = Random(7)
        val pixels = IntArray(SIDE * SIDE) {
            // The sum of two dice: mostly faint, now and then stronger.
            val value = random.nextInt(-3, 4) + random.nextInt(-3, 4)
            if (value >= 0) Color.White.copy(alpha = value / 255f).toArgb() else Color.Black.copy(alpha = -value * 3f / 255f).toArgb()
        }
        val picture = Bitmap.createBitmap(pixels, SIDE, SIDE, Bitmap.Config.ARGB_8888)
        ShaderBrush(ImageShader(picture.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
}
