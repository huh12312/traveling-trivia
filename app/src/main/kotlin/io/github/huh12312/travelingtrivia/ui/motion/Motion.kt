package io.github.huh12312.travelingtrivia.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * How long things take and how they speed up and slow down (docs/DESIGN.md section 5). Screens use these names and never a number
 * of their own, so the whole app moves alike. With the system's animations off every one of them takes no time at all: Compose
 * scales them, and nothing in the game waits for them.
 */
object Motion {
    /** A control answering a finger. */
    const val PRESS = 90

    /** Something going away. Always quicker than what replaces it. */
    const val LEAVE = 120

    /** A change of colour or a small icon. */
    const val SMALL = 180

    /** Something arriving, or a panel. */
    const val MEDIUM = 280

    /** Something moving across the screen, or a whole screen. */
    const val LARGE = 360

    /** Between one item of a list arriving and the next. */
    const val STAGGER = 50

    /** Points counting up. */
    const val COUNT = 600

    /** Arriving: fast at first, then a long settling. */
    val Enter: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Leaving: speeds up until it is gone. */
    val Leave: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** On screen before and after. */
    val Move: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Becoming visible. [Enter] is all but done after a fifth of its time, which for a fade is as good as a cut. */
    val Appear: Easing = CubicBezierEasing(0.3f, 0.1f, 0.5f, 1f)

    fun <T> enter(ms: Int = MEDIUM, delay: Int = 0): TweenSpec<T> = tween(ms, delay, Enter)
    fun <T> appear(ms: Int = MEDIUM, delay: Int = 0): TweenSpec<T> = tween(ms, delay, Appear)
    fun <T> leave(ms: Int = LEAVE, delay: Int = 0): TweenSpec<T> = tween(ms, delay, Leave)
    fun <T> move(ms: Int = LARGE, delay: Int = 0): TweenSpec<T> = tween(ms, delay, Move)

    /** A tick, a badge or an avatar popping in. Lands without a wobble. */
    fun <T> pop(): SpringSpec<T> = spring(dampingRatio = 0.75f, stiffness = 700f)

    /** A row sliding to a new place. */
    fun <T> rank(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.86f, stiffness = 170f)

    /** The one thing that may go past its mark, once: the winner's place on the podium. */
    fun <T> triumph(): SpringSpec<T> = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow * 0.55f)
}
