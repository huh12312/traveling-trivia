package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.OutlinedFlag
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType

enum class Verdict { CORRECT, WRONG, NO_ANSWER }

fun verdictOf(result: RoundResult?): Verdict = when {
    result == null || result.answer == null -> Verdict.NO_ANSWER
    result.correct -> Verdict.CORRECT
    else -> Verdict.WRONG
}

@Composable
fun verdictWord(verdict: Verdict): String = stringResource(
    when (verdict) {
        Verdict.CORRECT -> R.string.verdict_correct
        Verdict.WRONG -> R.string.verdict_wrong
        Verdict.NO_ANSWER -> R.string.verdict_no_answer
    },
)

fun verdictIcon(verdict: Verdict): ImageVector = when (verdict) {
    Verdict.CORRECT -> Icons.Rounded.CheckCircle
    Verdict.WRONG -> Icons.Rounded.Cancel
    Verdict.NO_ANSWER -> Icons.Rounded.TimerOff
}

/** "Correct 200 + Speed 64 + Streak 20": the speed bonus is always spelt out, never folded into one number. */
@Composable
fun pointsSplit(result: RoundResult): String {
    val base = result.points - result.speedBonus - result.streakBonus
    val parts = buildList {
        add(stringResource(R.string.split_correct, base))
        if (result.speedBonus > 0) add(stringResource(R.string.split_speed, result.speedBonus))
        if (result.streakBonus > 0) add(stringResource(R.string.split_streak, result.streakBonus))
    }
    return parts.joinToString(" + ")
}

/** What the "move on" corner of the banner should offer this player. */
sealed interface Advance {
    /** Host or solo: a button. [last] = this was the final question. */
    data class Button(val last: Boolean, val autoSeconds: Int?) : Advance

    /** A joiner waiting on the host (or on the auto-advance countdown). */
    data class Waiting(val hostName: String, val autoSeconds: Int?) : Advance
}

/**
 * The reveal banner: verdict word with its icon, points with the split, the canonical answer, the
 * explanation and "Flag question". Verdicts are always icon plus word, and are announced to TalkBack.
 */
@Composable
fun RevealBanner(
    roundIndex: Int,
    kind: QuestionKind,
    result: RoundResult?,
    correctAnswer: String,
    explanation: String,
    flagged: Boolean,
    onToggleFlag: () -> Unit,
    advance: Advance,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val verdict = verdictOf(result)
    val colors = Trivia.colors
    val scheme = MaterialTheme.colorScheme
    val container: Color
    val content: Color
    when (verdict) {
        Verdict.CORRECT -> {
            container = colors.successContainer
            content = colors.onSuccessContainer
        }
        Verdict.WRONG -> {
            container = scheme.errorContainer
            content = scheme.onErrorContainer
        }
        Verdict.NO_ANSWER -> {
            container = scheme.surfaceVariant
            content = scheme.onSurface
        }
    }
    val word = verdictWord(verdict)
    val points = result?.points ?: 0

    // Count the points up once; a rotation mid-reveal shows the final number straight away.
    var counted by rememberSaveable(roundIndex) { mutableStateOf(false) }
    LaunchedEffect(roundIndex) { counted = true }
    val shownPoints by animateIntAsState(if (counted) points else 0, tween(if (Trivia.reducedMotion) 0 else 600), label = "points")

    Surface(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = container, contentColor = content) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val spokenVerdict = if (points > 0) stringResource(R.string.verdict_spoken_points, word, points) else word
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Assertive
                    contentDescription = spokenVerdict
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(verdictIcon(verdict), contentDescription = null, modifier = Modifier.size(32.dp))
                Text(word, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                if (verdict == Verdict.CORRECT) Text("+$shownPoints", style = TriviaType.pointsDelta)
            }
            if (result != null && result.correct && result.points > 0) {
                Text(pointsSplit(result), style = MaterialTheme.typography.labelLarge)
            }
            val typed = result?.answer
            when {
                verdict == Verdict.CORRECT && kind == QuestionKind.FILL_IN && typed != null &&
                    !typed.trim().equals(correctAnswer.trim(), ignoreCase = true) ->
                    Text(stringResource(R.string.reveal_accepted_as, correctAnswer), style = MaterialTheme.typography.bodyLarge)
                verdict != Verdict.CORRECT ->
                    Text(stringResource(R.string.reveal_answer_is, correctAnswer), style = TriviaType.answer)
            }
            if (explanation.isNotBlank()) Text(explanation, style = MaterialTheme.typography.bodyLarge)

            TextButton(onClick = onToggleFlag, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(if (flagged) Icons.Rounded.Flag else Icons.Rounded.OutlinedFlag, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(if (flagged) R.string.flag_question_done else R.string.flag_question),
                    color = content,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            when (advance) {
                is Advance.Button -> TriviaButton(
                    text = when {
                        advance.last -> stringResource(R.string.see_results)
                        advance.autoSeconds != null -> stringResource(R.string.next_in_seconds, advance.autoSeconds)
                        else -> stringResource(R.string.next_question)
                    },
                    onClick = onNext,
                    modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
                    minHeight = 52.dp,
                )
                is Advance.Waiting -> Text(
                    if (advance.autoSeconds != null) {
                        stringResource(R.string.next_auto_in, advance.autoSeconds)
                    } else {
                        stringResource(R.string.waiting_for_host_next, advance.hostName)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }
}
