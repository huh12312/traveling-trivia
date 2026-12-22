package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.score.Scoring
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import io.github.huh12312.travelingtrivia.core.session.RoundState
import io.github.huh12312.travelingtrivia.data.Hint
import io.github.huh12312.travelingtrivia.ui.components.Avatar
import io.github.huh12312.travelingtrivia.ui.components.skeletonPulse
import io.github.huh12312.travelingtrivia.ui.theme.AnswerTileStyle
import io.github.huh12312.travelingtrivia.ui.theme.TileShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType

/** "Sam", "Sam and Alex", "Sam, Alex and Kim". */
@Composable
fun playerNames(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> names[0]
    else -> stringResource(R.string.names_and, names.dropLast(1).joinToString(", "), names.last())
}

@Composable
fun counterLabel(counter: RoundCounter): String = when (counter) {
    is RoundCounter.Question -> stringResource(R.string.question_progress, counter.number, counter.total)
    is RoundCounter.TieBreak -> stringResource(R.string.tie_break_number, counter.number)
}

/**
 * One segment per question. Finished questions are filled; in solo games ([outcomes] set) they also show how they
 * went by height as well as colour: right is full height, wrong is half, out of time is a thin line.
 */
@Composable
fun QuestionProgressBar(round: RoundState, game: GameSummary?, outcomes: Map<Int, Verdict>?, modifier: Modifier = Modifier) {
    val counter = RoundCounter.of(round, game)
    val segments = progressSegments(RoundCounter.regularTotal(round, game), round.index, outcomes)
    val label = counterLabel(counter)
    val right = segments.count { it == ProgressSegment.RIGHT }
    val spoken = if (outcomes.isNullOrEmpty()) label else pluralStringResource(R.plurals.progress_right_so_far, right, label, right)
    val scheme = MaterialTheme.colorScheme
    val success = Trivia.colors.success
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = spoken
            heading()
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Canvas(Modifier.weight(1f).height(12.dp)) {
            val slot = size.width / segments.size
            // Thirty segments on a narrow phone still need a visible gap, but never one wider than they are.
            val gap = minOf(4.dp.toPx(), slot * 0.28f)
            segments.forEachIndexed { i, segment ->
                val (color, share) = when (segment) {
                    ProgressSegment.RIGHT -> success to 1f
                    ProgressSegment.WRONG -> scheme.error to 0.5f
                    ProgressSegment.MISSED -> scheme.outline to 0.2f
                    ProgressSegment.DONE -> scheme.primary to 0.6f
                    ProgressSegment.CURRENT -> scheme.secondary to 1f
                    ProgressSegment.UPCOMING -> scheme.outlineVariant to 0.6f
                }
                val height = size.height * share
                val radius = minOf(height, slot - gap) / 2
                drawRoundRect(
                    color,
                    topLeft = Offset(i * slot + gap / 2, (size.height - height) / 2),
                    size = Size(slot - gap, height),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
        }
        Text(
            when (counter) {
                is RoundCounter.Question -> stringResource(R.string.question_progress_short, counter.number, counter.total)
                is RoundCounter.TieBreak -> label
            },
            style = TriviaType.scoreNumber,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** Who is playing off, on every screen: the players in it are told the stakes, the rest that they are watching. */
@Composable
fun TieBreakBanner(room: RoomSnapshot, round: RoundState, modifier: Modifier = Modifier) {
    val playing = room.players.filter { round.canAnswer(it.id) }
    val inIt = round.canAnswer(room.youId)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Rounded.Balance, contentDescription = null, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tie_break_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (inIt) {
                        stringResource(R.string.tie_break_you, playerNames(playing.filter { it.id != room.youId }.map { it.name }))
                    } else {
                        stringResource(R.string.tie_break_watch, playerNames(playing.map { it.name }))
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** Where an answer tile will be. Shows its letter so the layout reads as four answers, but nothing to tap. */
@Composable
fun SkeletonTile(style: AnswerTileStyle, modifier: Modifier = Modifier, minHeight: Dp = 64.dp) {
    Row(
        modifier
            .heightIn(min = minHeight)
            .skeletonPulse()
            .clip(TileShape)
            .background(Trivia.colors.neutralTile)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LetterBadge(style, onTile = Trivia.colors.onNeutralTile, tile = Trivia.colors.neutralTile, outlined = true)
        Box(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth(if (style.ordinal % 2 == 0) 0.6f else 0.45f).height(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
        }
    }
}

/** A typed round's reveal: what each player wrote, with a tick or a cross. */
@Composable
fun WhoTyped(room: RoomSnapshot, modifier: Modifier = Modifier) {
    Column(modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(R.string.who_typed_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        room.players.forEach { p ->
            val result = p.lastRound ?: return@forEach
            val verdict = verdictOf(result)
            val name = if (p.id == room.youId) stringResource(R.string.player_you, p.name) else p.name
            val typed = result.answer ?: stringResource(R.string.who_typed_nothing)
            val spoken = stringResource(R.string.who_typed_spoken, name, typed, verdictWord(verdict))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 36.dp).clearAndSetSemantics { contentDescription = spoken },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Avatar(p.name, p.id, size = 28.dp)
                Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.8f))
                Text(
                    typed,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (result.answer == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    when (verdict) {
                        Verdict.CORRECT -> Icons.Rounded.CheckCircle
                        Verdict.WRONG -> Icons.Rounded.Cancel
                        else -> Icons.Rounded.TimerOff
                    },
                    contentDescription = null,
                    tint = verdictColor(verdict),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** The one-time hint a reveal should carry, if any: only when this round's points show what it is about. */
fun revealHint(result: RoundResult?, seen: Set<String>): Hint? = when {
    result == null -> null
    result.speedBonus > 0 && Hint.SPEED_BONUS.name !in seen -> Hint.SPEED_BONUS
    result.streakBonus > 0 && Hint.STREAK_BONUS.name !in seen -> Hint.STREAK_BONUS
    else -> null
}

@Composable
fun hintText(hint: Hint): String = when (hint) {
    Hint.SPEED_BONUS -> stringResource(R.string.hint_speed, Scoring.MAX_SPEED_BONUS_PERCENT)
    Hint.STREAK_BONUS -> stringResource(R.string.hint_streak, Scoring.STREAK_STEP_PERCENT, Scoring.MAX_STREAK_BONUS_PERCENT)
    Hint.TYPED_ANSWERS -> stringResource(R.string.hint_typed)
    Hint.JOINING -> stringResource(R.string.hint_joining)
}
