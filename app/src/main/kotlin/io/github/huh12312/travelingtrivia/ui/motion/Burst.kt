package io.github.huh12312.travelingtrivia.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

private const val BURST_MS = 1_500
private const val SPARKS = 44

private class Spark(random: Random, index: Int) {
    // Upwards and outwards, never straight down into the podium.
    private val angle = -PI / 2 + (random.nextDouble() - 0.5) * PI * 1.25
    private val reach = 60f + random.nextFloat() * 120f
    val dx = (cos(angle) * reach).toFloat()
    val dy = (sin(angle) * reach).toFloat()
    val length = 4f + random.nextFloat() * 7f
    val width = 1.2f + random.nextFloat() * 1.3f
    val life = 0.55f + random.nextFloat() * 0.45f
    val colour = index
}

/**
 * Sparks of light thrown once from [origin] over this element's content: about [BURST_MS] long and then nothing is left of it.
 * Each is a short streak along its own path that slows down, falls a little and goes out. Not drawn at all with animations off.
 */
@Composable
fun Modifier.burst(run: Boolean, colors: List<Color>, origin: () -> Offset?): Modifier {
    if (Trivia.reducedMotion) return this
    val sparks = remember { Random(7).let { random -> List(SPARKS) { Spark(random, it) } } }
    val time = remember { Animatable(0f) }
    LaunchedEffect(run) { if (run && time.value == 0f) time.animateTo(1f, tween(BURST_MS, easing = LinearEasing)) }
    return drawWithContent {
        drawContent()
        val t = time.value
        val from = origin()
        if (t <= 0f || t >= 1f || from == null) return@drawWithContent
        sparks.forEach { spark ->
            val age = t / spark.life
            if (age >= 1f) return@forEach
            fun where(at: Float): Offset {
                val flown = 1f - exp(-4.2f * at)
                return Offset(from.x + spark.dx.dp.toPx() * flown, from.y + spark.dy.dp.toPx() * flown + 46.dp.toPx() * at * at)
            }
            val head = where(age)
            val before = where((age - 0.05f).coerceAtLeast(0f))
            val way = head - before
            val far = way.getDistance()
            if (far < 0.01f) return@forEach
            val fade = (1f - age) * (1f - age * 0.4f)
            val tail = head - way * ((spark.length.dp.toPx() * (1f - age * 0.5f)).coerceAtMost(far * 6f) / far)
            drawLine(colors[spark.colour % colors.size].copy(alpha = fade), tail, head, spark.width.dp.toPx(), StrokeCap.Round)
        }
    }
}
