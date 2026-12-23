package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.ui.components.Avatar
import io.github.huh12312.travelingtrivia.ui.components.nameLines
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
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
 * The staging of the between-question scoreboard: 0 = previous order and scores, 1 = points counting up
 * (600 ms), 2 = rows moved to their new places (500 ms). Saved per question so rotating mid-reveal does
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

/** "40 behind Sam", "In the lead by 120", or "Level with Sam". */
@Composable
fun standingLine(room: RoomSnapshot): String? {
    val you = room.you ?: return null
    if (room.players.size < 2) return null
    val sorted = room.players.sortedByDescending { it.score }
    val leader = sorted.first()
    return if (leader.id == you.id || leader.score == you.score) {
        val rival = sorted.first { it.id != you.id }
        val gap = you.score - rival.score
        if (gap == 0) stringResource(R.string.standing_level, rival.name) else stringResource(R.string.standing_lead, gap)
    } else {
        val ahead = sorted.last { it.score > you.score }
        stringResource(R.string.standing_behind, ahead.score - you.score, ahead.name)
    }
}

/** All players, never just a top few. [stage] comes from [rememberScoreboardStage]; pass 2 for a static board. */
fun LazyListScope.scoreboardRows(room: RoomSnapshot, stage: Int, tall: Boolean) {
    val rows = if (stage < 2) Standings.rowsInOldOrder(room) else Standings.rows(room)
    items(rows, key = { it.player.id }) { row ->
        ScoreboardRow(row, stage = stage, tall = tall, modifier = Modifier.animateItem(placementSpec = tween(500)))
    }
}

@Composable
fun ScoreboardRow(row: ScoreRow, stage: Int, tall: Boolean, modifier: Modifier = Modifier, showDelta: Boolean = true) {
    val p = row.player
    val target = if (stage == 0) Standings.before(p) else p.score
    val shown by animateIntAsState(target, tween(if (stage == 0) 0 else 600), label = "score")
    val tint = if (row.isYou) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    val onTint = if (row.isYou) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val name = if (row.isYou) stringResource(R.string.player_you, p.name) else p.name
    val spoken = pluralStringResource(R.plurals.score_row_spoken, p.score, row.rank, name, p.score) +
        if (showDelta && row.delta > 0) ", " + stringResource(R.string.score_row_spoken_delta, row.delta) else ""

    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .heightIn(min = if (tall) 64.dp else 52.dp)
            .background(tint, MaterialTheme.shapes.small)
            .border(1.dp, if (row.isYou) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            if (stage < 2 && showDelta) "" else row.rank.toString(),
            style = TriviaType.scoreNumber,
            color = onTint,
            modifier = Modifier.widthIn(min = 20.dp),
        )
        if (showDelta) RankArrow(if (stage < 2) 0 else row.rankChange)
        Avatar(p.name, p.id, size = if (tall) 40.dp else 34.dp, dimmed = !p.connected)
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
        if (showDelta && row.delta > 0 && stage >= 1) {
            Text("+${row.delta}", style = MaterialTheme.typography.labelLarge, color = if (row.isYou) onTint else Trivia.colors.success)
        }
        Text(shown.toString(), style = TriviaType.scoreNumber, color = onTint)
    }
}

@Composable
private fun RankArrow(change: Int) {
    Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
        when {
            change > 0 -> Icon(Icons.Rounded.ArrowDropUp, contentDescription = null, tint = Trivia.colors.success, modifier = Modifier.size(24.dp))
            change < 0 -> Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(24.dp))
            else -> Icon(Icons.Rounded.Remove, contentDescription = null, tint = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
fun ScoreboardHeader(room: RoomSnapshot, onRemovePlayer: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.scoreboard_title), style = MaterialTheme.typography.titleLarge)
            standingLine(room)?.let {
                Spacer(Modifier.size(2.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        RemovePlayerButton(room, onRemovePlayer)
    }
}
