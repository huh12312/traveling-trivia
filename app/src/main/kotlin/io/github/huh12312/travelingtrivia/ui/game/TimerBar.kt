package io.github.huh12312.travelingtrivia.ui.game

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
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

/**
 * The question clock: a 6dp trail of light in primary that gets shorter. While [urgent] (the last five seconds, for a player who has
 * not answered) it turns amber with a numeral that swells a little on each second. No red and no flashing. In
 * multiplayer it doubles as the speed-bonus meter.
 */
@Composable
fun TimerBar(remainingMs: Long, durationMs: Long, urgent: Boolean, modifier: Modifier = Modifier) {
    val seconds = ((remainingMs + 999) / 1000).toInt()
    val pulse = if (urgent && !Trivia.reducedMotion) 0.2f * (remainingMs % 1000) / 1000f else 0f
    val fraction = if (durationMs > 0) (remainingMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val track = MaterialTheme.colorScheme.surfaceVariant
    val fill = if (urgent) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    val label = stringResource(R.string.timer_label)
    val left = pluralStringResource(R.plurals.timer_seconds_left, seconds, seconds)

    Row(
        modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = label
            stateDescription = left
            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val glows = Trivia.colors.glows
        val head = MaterialTheme.colorScheme.onBackground
        Canvas(Modifier.weight(1f).height(14.dp)) {
            // The clock runs down towards the start of the line, which is on the right in right-to-left languages.
            val bar = 6.dp.toPx()
            val y = size.height / 2
            fun x(share: Float) = if (layoutDirection == LayoutDirection.Rtl) size.width * (1 - share) else size.width * share
            fun line(color: Color, width: Float, to: Float) = drawLine(color, Offset(x(0f), y), Offset(x(to), y), width)
            line(track, bar, 1f)
            if (fraction > 0f) {
                if (glows) {
                    line(fill.copy(alpha = 0.10f), size.height, fraction)
                    line(fill.copy(alpha = 0.18f), size.height * 0.7f, fraction)
                }
                line(fill, bar, fraction)
                // Where the light is now.
                drawLine(head, Offset(x(fraction), y - size.height / 2), Offset(x(fraction), y + size.height / 2), 2.dp.toPx())
            }
        }
        // The numeral keeps its slot from the start so the bar does not jump when it appears.
        Text(
            if (urgent) seconds.toString() else "",
            style = TriviaType.timerNumeral,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 28.dp).graphicsLayer {
                scaleX = 1f + pulse
                scaleY = 1f + pulse
                transformOrigin = TransformOrigin(1f, 0.5f)
            },
        )
    }
}
