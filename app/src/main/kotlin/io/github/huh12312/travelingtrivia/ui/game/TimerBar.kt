package io.github.huh12312.travelingtrivia.ui.game

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.ui.motion.Motion
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType

/**
 * Milliseconds left until [deadline] (a `SystemClock.elapsedRealtime` reading), refreshed every frame.
 * The deadline comes from when the snapshot arrived plus its `remainingMs`, so no two devices' wall clocks
 * are ever compared.
 */
@Composable
fun rememberRemainingMs(deadline: Long, running: Boolean): State<Long> =
    produceState(initialValue = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0), deadline, running) {
        value = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        while (running && value > 0) {
            withFrameMillis { }
            value = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        }
    }

/** The question clock's colour with [left] ms to go in the last five seconds: from the calm one, through amber, to red at the end. */
internal fun urgencyColor(left: Long, calm: Color, amber: Color, red: Color): Color {
    val total = Urgency.SECONDS * 1000f
    val gone = 1f - (left / total).coerceIn(0f, 1f)
    return if (gone < 0.3f) lerp(calm, amber, gone / 0.3f) else lerp(amber, red, ((gone - 0.3f) / 0.6f).coerceIn(0f, 1f))
}

/** One soft swell a second: up in a tenth of it, then slowly down again. */
private fun swell(left: Long): Float {
    val into = 1f - (left % 1000) / 1000f
    return if (into < 0.12f) into / 0.12f else (1f - (into - 0.12f) / 0.88f).let { it * it }
}

/**
 * The question clock: a trail of light with a bright tip that gets shorter. For a player who still has to answer ([pressing]) the
 * last five seconds turn it amber and then red, with a numeral, and it swells softly once a second. In multiplayer it doubles as the speed-bonus meter.
 *
 * The time is read while drawing, so a running clock redraws this bar and nothing else.
 *
 * @param drawn how much of the line has been drawn at the start of a question, 0 to 1. Only the drawing: the clock is not touched.
 */
@Composable
fun TimerBar(remainingMs: () -> Long, durationMs: Long, pressing: Boolean, modifier: Modifier = Modifier, drawn: () -> Float = { 1f }) {
    val seconds by remember(remainingMs) { derivedStateOf { ((remainingMs() + 999) / 1000).toInt() } }
    val urgent = pressing && seconds <= Urgency.SECONDS && seconds > 0
    val still = Trivia.reducedMotion
    val scheme = MaterialTheme.colorScheme
    val track = scheme.surfaceContainerHighest
    val label = stringResource(R.string.timer_label)
    val left = pluralStringResource(R.plurals.timer_seconds_left, seconds, seconds)
    // Once answered the clock is somebody else's business: the bar steps back.
    val attention by animateFloatAsState(if (pressing) 1f else 0f, Motion.move(Motion.MEDIUM), label = "attention")
    fun share() = if (durationMs > 0) (remainingMs().toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    fun color(): Color {
        val now = if (urgent) urgencyColor(remainingMs(), scheme.primary, scheme.secondary, scheme.error) else scheme.primary
        return lerp(lerp(track, scheme.primary, 0.55f), now, attention)
    }

    Row(
        modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = label
            stateDescription = left
            progressBarRangeInfo = ProgressBarRangeInfo(if (durationMs > 0) (seconds * 1000f / durationMs).coerceIn(0f, 1f) else 0f, 0f..1f)
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val glows = Trivia.colors.glows
        val head = scheme.onBackground
        Canvas(Modifier.weight(1f).height(16.dp)) {
            // The clock runs down towards the start of the line, which is on the right in right-to-left languages.
            val bar = 4.dp.toPx()
            val y = size.height / 2
            val fill = color()
            val shown = share() * drawn()
            val beat = if (urgent && !still) swell(remainingMs()) else 0f
            fun x(share: Float) = if (layoutDirection == LayoutDirection.Rtl) size.width * (1 - share) else size.width * share
            fun line(color: Color, width: Float, to: Float) = drawLine(color, Offset(x(0f), y), Offset(x(to), y), width)
            line(track, bar, drawn())
            if (shown > 0f) {
                if (glows) {
                    val light = attention * (0.8f + beat)
                    line(fill.copy(alpha = 0.07f * light), size.height, shown)
                    line(fill.copy(alpha = 0.13f * light), size.height * 0.62f, shown)
                }
                line(fill, bar * (1f + beat * 0.5f), shown)
                // Where the light is now.
                drawLine(head.copy(alpha = 0.4f + 0.6f * attention), Offset(x(shown), y - 6.dp.toPx()), Offset(x(shown), y + 6.dp.toPx()), 2.dp.toPx())
            }
        }
        // The numeral keeps its slot from the start so the bar does not jump when it appears.
        Box(Modifier.widthIn(min = 28.dp), contentAlignment = Alignment.CenterEnd) {
            val there by animateFloatAsState(if (urgent) 1f else 0f, Motion.enter(Motion.SMALL), label = "numeral")
            Text(
                if (there > 0f) seconds.coerceIn(0, Urgency.SECONDS).toString() else "",
                style = TriviaType.timerNumeral,
                color = scheme.onBackground,
                textAlign = TextAlign.End,
                modifier = Modifier.graphicsLayer {
                    val scale = 1f + if (urgent && !still) 0.16f * swell(remainingMs()) else 0f
                    alpha = there
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(1f, 0.5f)
                },
            )
        }
    }
}
