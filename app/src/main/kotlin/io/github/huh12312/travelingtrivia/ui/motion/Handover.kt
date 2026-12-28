package io.github.huh12312.travelingtrivia.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.ui.theme.Trivia

/** How one thing makes way for the next. */
data class Handoff(
    val leaveMs: Int = Motion.LEAVE,
    /** How far the old one moves up as it goes. */
    val leaveShift: Dp = 0.dp,
    val leaveScale: Float = 1f,
    /** 0 when what arrives brings itself in. */
    val enterMs: Int = Motion.MEDIUM,
    val enterDelayMs: Int = Motion.LEAVE / 2,
    val enterShift: Dp = 0.dp,
    val enterScale: Float = 1f,
)

private class Turn<T>(val key: String, var value: T, val handoff: Handoff, first: Boolean) {
    val entered = Animatable(if (first || handoff.enterMs == 0) 1f else 0f)
    var after: Handoff? = null
}

private class Turns<T> {
    val list = mutableListOf<Turn<T>>()

    fun show(key: String, value: T, handoff: (from: String, to: String) -> Handoff, animate: Boolean) {
        val current = list.lastOrNull()
        if (current?.key == key) {
            current.value = value
            return
        }
        list.removeAll { it.key == key }
        val how = if (current == null) Handoff() else handoff(current.key, key)
        if (animate) current?.after = how else list.clear()
        list += Turn(key, value, how, first = current == null || !animate)
    }
}

/**
 * Shows [content] for [target] and, when [key] changes, lets the old content leave with the last value it had while the new one
 * arrives. The new one is there, and can be used, from the first frame: this only ever changes how things look. What is leaving takes no
 * touches and is not read out. Changing [target] alone just redraws, whatever is moving at the time.
 */
@Composable
fun <T> Handover(
    target: T,
    key: String,
    modifier: Modifier = Modifier,
    handoff: (from: String, to: String) -> Handoff = { _, _ -> Handoff() },
    content: @Composable (value: T, leaving: Boolean) -> Unit,
) {
    val turns = remember { Turns<T>() }
    var gone by remember { mutableIntStateOf(0) }
    turns.show(key, target, handoff, animate = !Trivia.reducedMotion)
    Box(modifier) {
        gone
        turns.list.toList().forEach { turn ->
            key(turn.key) {
                val after = turn.after
                val left = remember { Animatable(0f) }
                LaunchedEffect(after != null) {
                    if (after == null) {
                        turn.entered.animateTo(1f, tween(turn.handoff.enterMs, turn.handoff.enterDelayMs, LinearEasing))
                    } else {
                        left.animateTo(1f, Motion.leave(after.leaveMs))
                        turns.list.remove(turn)
                        gone++
                    }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val enter = Motion.Enter.transform(turn.entered.value)
                            val leave = left.value
                            alpha = Motion.Appear.transform(turn.entered.value) * (1f - leave)
                            val how = turn.handoff
                            translationY = (1f - enter) * how.enterShift.toPx() - leave * (after?.leaveShift?.toPx() ?: 0f)
                            val scale = (how.enterScale + (1f - how.enterScale) * enter) * (1f + ((after?.leaveScale ?: 1f) - 1f) * leave)
                            scaleX = scale
                            scaleY = scale
                        }
                        .then(if (after != null) Modifier.untouchable().clearAndSetSemantics { } else Modifier),
                ) { content(turn.value, after != null) }
            }
        }
    }
}

/** Swallows every touch before anything inside sees it. */
fun Modifier.untouchable(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}
