package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.OutlinedFlag
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.session.RevealState
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import io.github.huh12312.travelingtrivia.core.session.RoundState
import io.github.huh12312.travelingtrivia.data.Hint
import io.github.huh12312.travelingtrivia.ui.components.HintCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.motion.rememberCountUp
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType

@Composable
fun verdictWord(verdict: Verdict): String = stringResource(
    when (verdict) {
        Verdict.CORRECT -> R.string.verdict_correct
        Verdict.WRONG -> R.string.verdict_wrong
        Verdict.NO_ANSWER -> R.string.verdict_no_answer
        Verdict.WATCHED -> R.string.verdict_watched
    },
)

fun verdictIcon(verdict: Verdict): ImageVector = when (verdict) {
    Verdict.CORRECT -> Icons.Rounded.CheckCircle
    Verdict.WRONG -> Icons.Rounded.Cancel
    Verdict.NO_ANSWER -> Icons.Rounded.TimerOff
    Verdict.WATCHED -> Icons.Rounded.Visibility
}

@Composable
fun verdictColor(verdict: Verdict): Color = when (verdict) {
    Verdict.CORRECT -> Trivia.colors.success
    Verdict.WRONG -> MaterialTheme.colorScheme.error
    Verdict.NO_ANSWER, Verdict.WATCHED -> MaterialTheme.colorScheme.onSurfaceVariant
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
    /** Host or solo: a button. */
    data class Button(val upcoming: Upcoming, val autoSeconds: Int?) : Advance

    /** A joiner waiting on the host (or on the auto-advance countdown). */
    data class Waiting(val upcoming: Upcoming, val autoSeconds: Int?, val hostName: String) : Advance
}

/** The panel's shape: the logo's banner, like every card, one size up. */
private val PanelShape = CutCornerShape(topStart = 22.dp, topEnd = 6.dp, bottomEnd = 22.dp, bottomStart = 6.dp)
private val RAIL = 4.dp

/** From this width the button to flag a question keeps its words beside the button to move on. */
private const val FLAG_WORDS_DP = 392

/**
 * The reveal banner: a verdict phrase with its icon, points with the split, the canonical answer, the
 * explanation and "Flag question". Verdicts are always icon plus word, and are announced to TalkBack. The panel is the same quiet surface
 * whatever the verdict; only the rail down its side, the icon and the verdict itself take the colour.
 */
@Composable
fun RevealBanner(
    round: RoundState,
    reveal: RevealState,
    result: RoundResult?,
    /** This player's correct answers in a row, this one included. */
    streak: Int,
    hint: Hint?,
    onDismissHint: () -> Unit,
    flagged: Boolean,
    onFlag: () -> Unit,
    advance: Advance,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val verdict = verdictOf(result)
    val correctAnswer = reveal.correctAnswer
    val close = acceptedAsOther(round.kind, result, correctAnswer)
    val scheme = MaterialTheme.colorScheme
    val accent = verdictColor(verdict)
    val word = verdictPhrase(round.questionId.ifBlank { round.prompt }, Phrases.poolFor(verdict, streak, close))
    val points = result?.points ?: 0
    // Counts up once; a rotation mid-reveal shows the final number straight away.
    val shownPoints by rememberCountUp(round.index, points)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = PanelShape,
        color = raisedColor(),
        contentColor = scheme.onSurface,
        border = BorderStroke(Dp.Hairline, scheme.outlineVariant),
    ) {
        Column(
            Modifier.rail(accent).padding(start = 20.dp + RAIL, end = 16.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Where the height is limited the text scrolls, and the button to move on stays in view below it however large the font is.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val spokenVerdict = if (points > 0) stringResource(R.string.verdict_spoken_points, word, points) else word
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                        liveRegion = LiveRegionMode.Assertive
                        contentDescription = spokenVerdict
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(verdictIcon(verdict), contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
                    Text(word, style = MaterialTheme.typography.titleLarge, color = accent, modifier = Modifier.weight(1f))
                    if (points > 0) Text("+$shownPoints", style = TriviaType.pointsDelta, color = accent)
                }
                when {
                    close -> Text(stringResource(R.string.reveal_accepted_as, correctAnswer), style = MaterialTheme.typography.bodyLarge)
                    verdict != Verdict.CORRECT -> Text(stringResource(R.string.reveal_answer_is, correctAnswer), style = MaterialTheme.typography.labelLarge)
                }
                if (result != null && result.correct && result.points > 0) {
                    Text(pointsSplit(result), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = scheme.onSurfaceVariant)
                }
                if (reveal.explanation.isNotBlank()) Text(reveal.explanation, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                if (reveal.tieBreakNext) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Balance, contentDescription = null, tint = scheme.secondary, modifier = Modifier.size(20.dp))
                        Text(
                            stringResource(if (round.tieBreak) R.string.reveal_tie_break_again else R.string.reveal_tie_break_next),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                if (hint != null) HintCard(hintText(hint), onDismissHint)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val density = LocalDensity.current
                val roomy = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }.value / density.fontScale >= FLAG_WORDS_DP
                FlagButton(flagged, words = roomy, onFlag)
                when (advance) {
                    is Advance.Button -> Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        TriviaButton(
                            text = when {
                                advance.upcoming == Upcoming.RESULTS -> stringResource(R.string.see_results)
                                advance.upcoming == Upcoming.TIE_BREAK -> stringResource(R.string.next_tie_break)
                                advance.autoSeconds != null -> stringResource(R.string.next_in_seconds, advance.autoSeconds)
                                else -> stringResource(R.string.next_question)
                            },
                            onClick = onNext,
                            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                            minHeight = 52.dp,
                        )
                    }
                    is Advance.Waiting -> Text(
                        if (advance.autoSeconds != null) {
                            stringResource(
                                when (advance.upcoming) {
                                    Upcoming.QUESTION -> R.string.next_auto_in
                                    Upcoming.TIE_BREAK -> R.string.next_auto_in_tie_break
                                    Upcoming.RESULTS -> R.string.next_auto_in_results
                                },
                                advance.autoSeconds,
                            )
                        } else {
                            stringResource(R.string.waiting_for_host_next, advance.hostName)
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/** Quiet, because it is rarely wanted. Once flagged it says so in full, on as many lines as that takes. */
@Composable
private fun FlagButton(flagged: Boolean, words: Boolean, onFlag: () -> Unit) {
    val text = stringResource(if (flagged) R.string.flag_question_done else R.string.flag_question)
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    val icon: @Composable (String?) -> Unit = {
        Icon(if (flagged) Icons.Rounded.Flag else Icons.Rounded.OutlinedFlag, contentDescription = it, tint = tint, modifier = Modifier.size(20.dp))
    }
    if (words) {
        TextButton(onClick = onFlag, modifier = Modifier.heightIn(min = 48.dp).widthIn(max = 156.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
            icon(null)
            Text(text, color = tint, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
        }
    } else {
        IconButton(onClick = onFlag) { icon(text) }
    }
}

/** A line of [color] down the start side that follows the panel's cut corner. The panel's own shape trims it. */
private fun Modifier.rail(color: Color): Modifier = drawWithCache {
    val cut = 22.dp.toPx()
    val slight = 6.dp.toPx()
    val path = Path().apply {
        moveTo(slight, size.height)
        lineTo(0f, size.height - slight)
        lineTo(0f, cut)
        lineTo(cut, 0f)
    }
    val stroke = Stroke(RAIL.toPx() * 2)
    onDrawBehind {
        if (layoutDirection == LayoutDirection.Rtl) scale(-1f, 1f) { drawPath(path, color, style = stroke) } else drawPath(path, color, style = stroke)
    }
}
