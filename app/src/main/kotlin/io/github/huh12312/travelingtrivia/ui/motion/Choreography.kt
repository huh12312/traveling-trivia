package io.github.huh12312.travelingtrivia.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import kotlin.math.PI
import kotlin.math.sin

/**
 * One clock for everything that arrives together. Each part asks how far along it is, given when it starts and how long it takes,
 * so a dropped frame holds all of them up alike and they can never drift apart. Read it while drawing, not while composing.
 */
@Stable
class Choreography internal constructor(private val clock: Animatable<Float, AnimationVector1D>, val replayed: Boolean) {
    fun at(startMs: Int, durationMs: Int = Motion.MEDIUM, easing: Easing = Motion.Enter): Float =
        easing.transform(((clock.value - startMs) / durationMs).coerceIn(0f, 1f))
}

/**
 * Plays once per [key], from when [start] is true. Not again after a rotation, on coming back to the screen, or with
 * animations off: then everything is simply in place.
 */
@Composable
fun rememberChoreography(key: Any, totalMs: Int, start: Boolean = true): Choreography {
    val reduced = Trivia.reducedMotion
    var played by rememberSaveable(key) { mutableStateOf(false) }
    val choreography = remember(key) {
        val done = played || (reduced && start)
        val clock = Animatable(if (done) totalMs.toFloat() else 0f)
        clock to Choreography(clock, replayed = done)
    }
    LaunchedEffect(choreography, start) {
        if (!start) return@LaunchedEffect
        played = true
        val left = totalMs - choreography.first.value
        if (left > 0) choreography.first.animateTo(totalMs.toFloat(), tween(left.toInt(), easing = LinearEasing))
    }
    return choreography.second
}

/** Fades in while rising the last [from] to its place. */
fun Modifier.rise(choreography: Choreography, startMs: Int, durationMs: Int = Motion.MEDIUM, from: Dp = 16.dp): Modifier = graphicsLayer {
    // Stroke by stroke: faded as one picture, the light around a button would be cut off at this element's edge.
    compositingStrategy = CompositingStrategy.ModulateAlpha
    alpha = choreography.at(startMs, durationMs, Motion.Appear)
    translationY = (1f - choreography.at(startMs, durationMs)) * from.toPx()
}

/** The same for item [index] of a list whose first one starts at [startMs]. */
fun Modifier.riseInTurn(choreography: Choreography, index: Int, startMs: Int, from: Dp = 16.dp): Modifier =
    rise(choreography, startMs + index * Motion.STAGGER, from = from)

/** Pops in when it is first drawn. For small things that turn up by themselves. */
@Composable
fun Modifier.popIn(delayMs: Int = 0): Modifier {
    val reduced = Trivia.reducedMotion
    val shown = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (delayMs > 0 && shown.value < 1f) shown.animateTo(0f, tween(delayMs))
        shown.animateTo(1f, Motion.pop())
    }
    return graphicsLayer {
        alpha = (shown.value * 2f).coerceIn(0f, 1f)
        scaleX = 0.5f + shown.value * 0.5f
        scaleY = scaleX
    }
}

/** Counts from [from] to [target] once [start] is true; shows [target] straight away if it had already counted. */
@Composable
fun rememberCountUp(key: Any, target: Int, from: Int = 0, start: Boolean = true, ms: Int = Motion.COUNT): State<Int> {
    var counting by rememberSaveable(key) { mutableStateOf(false) }
    LaunchedEffect(key, start) { if (start) counting = true }
    return animateIntAsState(if (counting) target else from, tween(if (Trivia.reducedMotion) 0 else ms, easing = Motion.Enter), label = "count")
}

/**
 * Where a shaken head is at [progress] of its shake, from -1 to 1: once to each side, dying out. Over [SHAKE_MS] that is about
 * two swings a second, clear of anything that could be called flashing.
 */
fun shakeAt(progress: Float): Float = -sin(progress * 2 * PI).toFloat() * (1f - progress * 0.6f)

const val SHAKE_MS = 460
