package io.github.huh12312.travelingtrivia.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** An item of a list that may be on its way in or out. Give it to [comeAndGo]. */
class Lingering<T>(val id: Any, value: T, visible: Boolean) {
    var value: T = value
        internal set
    val visible = MutableTransitionState(visible)
}

/** [items], plus those that have just been taken out of it until they are gone from view. Those there at the start do not animate. */
@Composable
fun <T> rememberLingering(items: List<T>, id: (T) -> Any): List<Lingering<T>> {
    val shown = remember { mutableListOf<Lingering<T>>() }
    val first = remember { booleanArrayOf(true) }
    val present = items.associateBy(id)
    items.forEach { item ->
        val known = shown.firstOrNull { it.id == id(item) }
        if (known == null) shown += Lingering(id(item), item, visible = first[0]) else known.value = item
    }
    first[0] = false
    shown.forEach { it.visible.targetState = it.id in present }
    // Reading these makes this run again when one has finished leaving.
    val reduced = Trivia.reducedMotion
    shown.removeAll { !it.visible.targetState && (reduced || (it.visible.isIdle && !it.visible.currentState)) }
    return shown.toList()
}

/**
 * Grows into place as [item] joins and shrinks away as it leaves. Its place in the layout stays its own until it is gone, so nothing slides
 * underneath it on the way out.
 */
@Composable
fun Modifier.comeAndGo(item: Lingering<*>): Modifier {
    if (Trivia.reducedMotion) return this
    val transition = rememberTransition(item.visible, label = "guest")
    val fade = transition.animateFloat({ if (targetState) Motion.appear(Motion.SMALL, delay = Motion.PRESS) else Motion.leave() }, label = "fade") { if (it) 1f else 0f }
    val size = transition.animateFloat({ if (targetState) Motion.move(Motion.MEDIUM, delay = Motion.PRESS) else Motion.leave() }, label = "size") { if (it) 1f else 0.8f }
    return graphicsLayer {
        alpha = fade.value
        scaleX = size.value
        scaleY = size.value
    }
}

/** Takes up a changed height gradually, so what is below moves rather than jumps. Clips nothing. */
@Composable
fun Modifier.easedHeight(): Modifier {
    if (Trivia.reducedMotion) return this
    val scope = rememberCoroutineScope()
    val height = remember { Animatable(-1f) }
    val goal = remember { intArrayOf(-1) }
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        if (goal[0] != placeable.height) {
            val first = goal[0] < 0
            goal[0] = placeable.height
            scope.launch { if (first) height.snapTo(goal[0].toFloat()) else height.animateTo(goal[0].toFloat(), Motion.move()) }
        }
        layout(placeable.width, if (height.value < 0f) placeable.height else height.value.roundToInt()) { placeable.place(0, 0) }
    }
}
