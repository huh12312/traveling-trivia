package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.ui.components.Avatar
import io.github.huh12312.travelingtrivia.ui.components.TickBadge
import io.github.huh12312.travelingtrivia.ui.components.nameLines
import io.github.huh12312.travelingtrivia.ui.motion.Motion
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** One scoreboard line with everything worked out. */
@Immutable
data class ScoreRow(
    val player: PlayerState,
    val rank: Int,
    /** Places gained since the previous question (negative = dropped). */
    val rankChange: Int,
    val delta: Int,
    val isYou: Boolean,
    val isHost: Boolean,
)

object Standings {
    /** Highest score first; ties keep join order. Players level on points share a rank. */
    fun ranked(players: List<PlayerState>, scoreOf: (PlayerState) -> Int): List<Pair<PlayerState, Int>> {
        val sorted = players.sortedByDescending(scoreOf)
        var rank = 0
        var previous: Int? = null
        return sorted.mapIndexed { index, p ->
            val score = scoreOf(p)
            if (score != previous) rank = index + 1
            previous = score
            p to rank
        }
    }

    /** The place each player held before this round's points; null for everyone while nobody has scored. */
    fun ranksBefore(players: List<PlayerState>): Map<String, Int>? =
        if (players.all { before(it) == 0 }) null else ranked(players, ::before).associate { it.first.id to it.second }

    fun before(p: PlayerState): Int = p.score - (p.lastRound?.points ?: 0)

    /** Rows in the new order, with each player's movement since before this round. */
    fun rows(room: RoomSnapshot): List<ScoreRow> {
        // Before anyone has scored there are no places to lose, so nobody starts the game with a red arrow.
        val fresh = room.players.all { before(it) == 0 }
        val oldRanks = ranked(room.players, ::before).associate { it.first.id to it.second }
        return ranked(room.players) { it.score }.map { (p, rank) ->
            ScoreRow(
                player = p,
                rank = rank,
                rankChange = if (fresh) 0 else (oldRanks[p.id] ?: rank) - rank,
                delta = p.lastRound?.points ?: 0,
                isYou = p.id == room.youId,
                isHost = p.id == room.hostId,
            )
        }
    }

    /** Rows in the order they stood before this round's points, each still carrying its new-rank info. */
    fun rowsInOldOrder(room: RoomSnapshot): List<ScoreRow> {
        val byId = rows(room).associateBy { it.player.id }
        return ranked(room.players, ::before).mapNotNull { byId[it.first.id] }
    }
}

/**
 * The staging of the between-question scoreboard: 0 = previous order and scores, 1 = points counting up,
 * 2 = rows moving to their new places. Starts when the board can be seen ([start]). Saved per question so rotating mid-reveal does
 * not replay it.
 */
@Composable
fun rememberScoreboardStage(roundIndex: Int, start: Boolean): Int {
    val reduced = Trivia.reducedMotion
    var stage by rememberSaveable(roundIndex) { mutableIntStateOf(0) }
    LaunchedEffect(roundIndex, start) {
        if (!start || stage == 2) return@LaunchedEffect
        if (reduced) {
            stage = 2
            return@LaunchedEffect
        }
        delay(250)
        stage = 1
        delay(750)
        stage = 2
    }
    return stage
}

/** "40 behind Sam", "In the lead by 120", or "Level with Sam". [scoreOf] is what the board is showing at the time. */
@Composable
fun standingLine(room: RoomSnapshot, scoreOf: (PlayerState) -> Int = { it.score }): String? {
    val you = room.you ?: return null
    if (room.players.size < 2) return null
    val sorted = room.players.sortedByDescending(scoreOf)
    val leader = sorted.first()
    return if (leader.id == you.id || scoreOf(leader) == scoreOf(you)) {
        val rival = sorted.first { it.id != you.id }
        val gap = scoreOf(you) - scoreOf(rival)
        if (gap == 0) stringResource(R.string.standing_level, rival.name) else stringResource(R.string.standing_lead, gap)
    } else {
        val ahead = sorted.last { scoreOf(it) > scoreOf(you) }
        stringResource(R.string.standing_behind, scoreOf(ahead) - scoreOf(you), ahead.name)
    }
}

/**
 * All players, never just a top few: eight at most, so they are all there at once and each row can slide from its old place to its new one,
 * those who gain a place passing in front. [stage] comes from [rememberScoreboardStage]; pass 2 for a static board.
 *
 * @param answering show who has answered the question that is open, next to the standing it is played for
 */
@Composable
fun ScoreboardRows(room: RoomSnapshot, stage: Int, tall: Boolean, modifier: Modifier = Modifier, answering: Boolean = false) {
    val rows = if (stage < 2) Standings.rowsInOldOrder(room) else Standings.rows(room)
    val before = Standings.ranksBefore(room.players)
    val places = rows.withIndex().associate { (place, row) -> row.player.id to place }
    // Composed in an order that never changes. Only the places move.
    val fixed = rows.sortedBy { it.player.id }
    val slots = fixed.map { row -> key(row.player.id) { animateFloatAsState(places.getValue(row.player.id).toFloat(), Motion.rank(), label = "place") } }
    Layout(
        modifier = modifier.fillMaxWidth().semantics { isTraversalGroup = true },
        content = {
            fixed.forEach { row ->
                key(row.player.id) {
                    ScoreboardRow(
                        row, stage, tall,
                        shownRank = if (stage < 2) before?.get(row.player.id) else row.rank,
                        answered = if (answering) row.player.answered else null,
                        // Read out from the top, whatever order they are composed in.
                        modifier = Modifier.semantics { traversalIndex = places.getValue(row.player.id).toFloat() },
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        // Rows can differ in height (a streak, a long name), so a place starts where the rows above it end.
        val tops = IntArray(fixed.size + 1)
        placeables.indices.sortedBy { places.getValue(fixed[it].player.id) }.forEachIndexed { place, i -> tops[place + 1] = tops[place] + placeables[i].height }
        layout(constraints.maxWidth, tops.last()) {
            placeables.forEachIndexed { i, placeable ->
                val slot = slots[i].value.coerceIn(0f, fixed.size.toFloat())
                val above = slot.toInt().coerceAtMost(fixed.size - 1)
                val y = lerp(tops[above].toFloat(), tops[above + 1].toFloat(), slot - above)
                placeable.placeRelative(0, y.roundToInt(), zIndex = fixed[i].rankChange.toFloat())
            }
        }
    }
}

@Composable
fun ScoreboardRow(
    row: ScoreRow,
    stage: Int,
    tall: Boolean,
    modifier: Modifier = Modifier,
    showDelta: Boolean = true,
    shownRank: Int? = row.rank,
    answered: Boolean? = null,
) {
    val p = row.player
    val scheme = MaterialTheme.colorScheme
    val target = if (stage == 0) Standings.before(p) else p.score
    val shown by animateIntAsState(target, tween(if (stage == 0) 0 else Motion.COUNT, easing = Motion.Enter), label = "score")
    val tint = if (row.isYou) scheme.primaryContainer else rowColor()
    val onTint = if (row.isYou) scheme.onPrimaryContainer else scheme.onSurface
    val name = if (row.isYou) stringResource(R.string.player_you, p.name) else p.name
    val spoken = pluralStringResource(R.plurals.score_row_spoken, p.score, row.rank, name, p.score) +
        if (showDelta && row.delta > 0) ", " + stringResource(R.string.score_row_spoken_delta, row.delta) else ""

    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .heightIn(min = if (tall) 64.dp else 52.dp)
            // Rows pass over one another, so they are never see-through.
            .background(tint, MaterialTheme.shapes.small)
            .then(if (Trivia.colors.glows) Modifier else Modifier.border(1.dp, if (row.isYou) scheme.primary else scheme.outlineVariant, MaterialTheme.shapes.small))
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimatedContent(shownRank, transitionSpec = { fadeIn(Motion.appear(Motion.SMALL)) togetherWith fadeOut(Motion.leave()) using null }, label = "rank") {
            Text(
                it?.toString().orEmpty(),
                style = TriviaType.scoreNumber,
                color = if (row.isYou) onTint else scheme.onSurfaceVariant,
                modifier = Modifier.widthIn(min = 20.dp),
            )
        }
        if (showDelta) RankArrow(if (stage < 2) 0 else row.rankChange)
        PresentAvatar(p, size = if (tall) 40.dp else 34.dp, dimmed = !p.connected, answered = answered == true)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(name, style = TriviaType.scoreRow, color = onTint, maxLines = nameLines(), overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (!p.connected) {
                    Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = onTint, modifier = Modifier.size(16.dp))
                }
            }
            if (p.streak >= STREAK_FROM) {
                Text(stringResource(R.string.streak_in_a_row, p.streak), style = MaterialTheme.typography.bodySmall, color = onTint)
            }
        }
        if (showDelta) {
            AnimatedVisibility(
                visible = row.delta > 0 && stage >= 1,
                enter = fadeIn(Motion.appear()) + slideInVertically(Motion.enter()) { it / 2 },
                exit = fadeOut(Motion.leave()),
            ) {
                Text("+${row.delta}", style = TriviaType.scoreNumber, color = if (row.isYou) onTint else Trivia.colors.success)
            }
        }
        Text(shown.toString(), style = TriviaType.scoreNumber, color = onTint)
    }
}

/** An avatar that brightens, and gets its tick, when that player has answered. */
@Composable
fun PresentAvatar(player: PlayerState, size: Dp, dimmed: Boolean, answered: Boolean, modifier: Modifier = Modifier) {
    val strength by animateFloatAsState(if (dimmed) 0.45f else 1f, Motion.move(Motion.SMALL), label = "presence")
    Box(modifier) {
        Avatar(player.name, player.id, size = size, modifier = Modifier.graphicsLayer { alpha = strength })
        // A box of its own: the tick is placed at a corner of whatever box it is in.
        AnimatedVisibility(answered, Modifier.matchParentSize(), enter = fadeIn(Motion.appear(Motion.PRESS)) + scaleIn(Motion.pop(), 0.3f, TransformOrigin(1f, 1f)), exit = fadeOut(Motion.leave())) {
            Box { TickBadge(14.dp) }
        }
    }
}

@Composable
private fun RankArrow(change: Int) {
    Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
        AnimatedContent(change, transitionSpec = { fadeIn(Motion.appear(Motion.SMALL)) togetherWith fadeOut(Motion.leave()) using null }, label = "arrow") {
            Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
                when {
                    it > 0 -> Icon(Icons.Rounded.ArrowDropUp, contentDescription = null, tint = Trivia.colors.success, modifier = Modifier.size(24.dp))
                    it < 0 -> Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(24.dp))
                    else -> Icon(Icons.Rounded.Remove, contentDescription = null, tint = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/** @param settled the board shows this round's points; before that nothing here may give them away */
@Composable
fun ScoreboardHeader(room: RoomSnapshot, onRemovePlayer: () -> Unit, modifier: Modifier = Modifier, settled: Boolean = true, removal: Boolean = true) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.scoreboard_title), style = MaterialTheme.typography.titleLarge)
            standingLine(room) { if (settled) it.score else Standings.before(it) }?.let {
                Spacer(Modifier.size(2.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (removal) RemovePlayerButton(room, onRemovePlayer)
    }
}
