package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.game.Awards
import io.github.huh12312.travelingtrivia.game.ReviewEntry
import io.github.huh12312.travelingtrivia.ui.components.Avatar
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.nameLines
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
import io.github.huh12312.travelingtrivia.ui.theme.neonGlow
import io.github.huh12312.travelingtrivia.ui.theme.neonHorizon
import io.github.huh12312.travelingtrivia.ui.theme.neonShadow
import kotlinx.coroutines.delay

/**
 * Final standings. Multiplayer: a podium for the top three (third, then second, then first), above the
 * full list of every player. Solo: the player's own summary. Side by side on tablets.
 */
@Composable
fun ResultsScreen(
    room: RoomSnapshot,
    /** This device's record of the game, for the awards and the question strip. */
    log: List<ReviewEntry>,
    /** The result is on screen: called once, with whether this player came out on top. */
    onFinale: (won: Boolean) -> Unit,
    onPlayAgain: () -> Unit,
    onNewGame: () -> Unit,
    onReview: (index: Int?) -> Unit,
    onRemovePlayer: () -> Unit,
    onLeave: () -> Unit,
    /** For guests: the host's themes they may keep. */
    sharing: @Composable () -> Unit = {},
    /** Host only: the button for showing the game on a TV. */
    tv: @Composable () -> Unit = {},
) {
    val layout = Trivia.layout
    val total = room.game?.totalQuestions ?: 0
    val ranked = Standings.ranked(room.players) { it.score }
    val sideBySide = layout.expanded || layout.short

    // Podium staging: 0 nothing, 1 third place, 2 second, 3 first and the headline. Saved so rotation does not replay it.
    val reduced = Trivia.reducedMotion
    var podiumStep by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (podiumStep >= 3) return@LaunchedEffect
        if (reduced || room.solo) {
            podiumStep = 3
        } else {
            podiumStep = 1
            delay(800)
            podiumStep = 2
            delay(800)
            podiumStep = 3
        }
        val you = room.you
        val won = if (room.solo) (you?.correctCount ?: 0) * 2 >= total else ranked.any { it.first.id == you?.id && it.second == 1 && it.first.score > 0 }
        onFinale(won)
    }

    val headline: @Composable () -> Unit = {
        if (room.solo) {
            SoloSummary(room.you, total)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                val winners = ranked.filter { it.second == 1 }.map { it.first }
                val title = when {
                    winners.size > 1 -> stringResource(R.string.results_tie)
                    winners.firstOrNull()?.id == room.youId -> stringResource(R.string.results_you_win)
                    else -> stringResource(R.string.results_winner, winners.firstOrNull()?.name.orEmpty())
                }
                Box(Modifier.height(if (layout.short) 60.dp else 112.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.animation.AnimatedVisibility(visible = podiumStep >= 3, enter = fadeIn(tween(300))) {
                        Text(
                            title,
                            style = (if (layout.short) MaterialTheme.typography.headlineMedium else TriviaType.winner)
                                .copy(shadow = neonShadow(MaterialTheme.colorScheme.secondary)),
                            // A long name at a large font size shrinks to fit rather than losing its end.
                            autoSize = TextAutoSize.StepBased(
                                minFontSize = 14.sp,
                                maxFontSize = if (layout.short) MaterialTheme.typography.headlineMedium.fontSize else TriviaType.winner.fontSize,
                                stepSize = 1.sp,
                            ),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                }
                Podium(ranked, podiumStep, compact = layout.short)
            }
        }
    }
    val extras: @Composable () -> Unit = {
        if (room.solo) {
            QuestionStrip(log, onOpen = { onReview(it) })
        } else {
            AwardsList(remember(room.players, log, total) { Awards.of(room.players, log, total) }, room.youId)
        }
    }
    val list: @Composable () -> Unit = {
        if (!room.solo) {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.results_final_scores), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                    tv()
                    RemovePlayerButton(room, onRemovePlayer)
                }
                Standings.rows(room).forEach { row ->
                    ScoreboardRow(row, stage = 2, tall = layout.wide && !layout.short, showDelta = false)
                }
            }
        }
    }
    val actions: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (room.isHost) {
                TriviaButton(stringResource(R.string.play_again), onPlayAgain, Modifier.fillMaxWidth(), icon = Icons.Rounded.Replay)
                TriviaButton(
                    stringResource(if (room.solo) R.string.new_game else R.string.back_to_lobby),
                    onNewGame, Modifier.fillMaxWidth(), kind = ButtonKind.TONAL, icon = Icons.Rounded.Tune,
                )
            } else {
                val host = room.players.firstOrNull { it.id == room.hostId }?.name.orEmpty()
                Text(
                    stringResource(R.string.results_waiting_host, host),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (log.isNotEmpty()) {
                TriviaButton(stringResource(R.string.review_answers), { onReview(null) }, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINED, icon = Icons.AutoMirrored.Rounded.ListAlt)
            }
            TriviaButton(
                stringResource(if (room.solo) R.string.done else if (room.isHost) R.string.end_game else R.string.leave_game),
                onLeave, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINED, icon = Icons.AutoMirrored.Rounded.Logout,
            )
        }
    }

    Box(
        Modifier.fillMaxSize().neonHorizon().windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (sideBySide) {
            Row(Modifier.widthIn(max = 1100.dp).fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    headline()
                    if (room.solo) actions() else extras()
                }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (room.solo) extras()
                    sharing()
                    list()
                    if (!room.solo) actions()
                }
            }
        } else {
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                headline()
                sharing()
                extras()
                list()
                actions()
            }
        }
    }
}

@Composable
private fun SoloSummary(you: PlayerState?, total: Int) {
    val score by animateIntAsState(you?.score ?: 0, tween(if (Trivia.reducedMotion) 0 else 600), label = "final")
    val correct = you?.correctCount ?: 0
    val title = when {
        total > 0 && correct == total -> stringResource(R.string.solo_result_perfect)
        total > 0 && correct * 2 >= total -> stringResource(R.string.solo_result_good)
        else -> stringResource(R.string.solo_result_ok)
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(72.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        TriviaCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat(stringResource(R.string.solo_stat_correct), stringResource(R.string.solo_stat_correct_value, correct, total))
                Stat(stringResource(R.string.solo_stat_points), score.toString())
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) { }) {
        Text(value, style = TriviaType.bigNumber, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Second on the left, first in the middle, third on the right; absent places take no room, so two players stay centred. */
@Composable
private fun Podium(ranked: List<Pair<PlayerState, Int>>, step: Int, compact: Boolean) {
    val (first, second, third) = List(3) { ranked.getOrNull(it) }
    val scale = if (compact) 0.6f else 1f
    Row(
        // The bars are fixed, the names and scores above them grow with the font.
        Modifier.fillMaxWidth().height((if (compact) 150 else 232).dp + 76.dp * (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Bottom,
    ) {
        if (second != null) PodiumStep(second, scale, visible = step >= 2, modifier = Modifier.weight(1f))
        PodiumStep(first, scale, visible = step >= 3, modifier = Modifier.weight(1f))
        if (third != null) PodiumStep(third, scale, visible = step >= 1, modifier = Modifier.weight(1f))
    }
}

/** Height, colour and number all follow the shared rank, so players level on points stand level here too. */
@Composable
private fun PodiumStep(entry: Pair<PlayerState, Int>?, scale: Float, visible: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.widthIn(max = 150.dp).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
        val (player, place) = entry ?: return@Box
        val height = when (place) { 1 -> 116.dp; 2 -> 84.dp; else -> 60.dp } * scale
        val light = when (place) { 1 -> scheme.secondary; 2 -> scheme.primary; else -> scheme.tertiary }
        val block = CutCornerShape(topStart = 14.dp, topEnd = 14.dp)
        val spoken = pluralStringResource(R.plurals.podium_spoken, player.score, place, player.name, player.score)
        AnimatedVisibility(
            visible = visible,
            enter = if (Trivia.reducedMotion) fadeIn(tween(150)) else fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 3 },
        ) {
            Column(
                Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Avatar(player.name, player.id, size = if (place == 1) 52.dp else 42.dp)
                Text(player.name, style = TriviaType.scoreRow, textAlign = TextAlign.Center, maxLines = nameLines(), overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Text(player.score.toString(), style = TriviaType.scoreNumber, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(height)
                        .then(if (place == 1) Modifier.neonGlow(block, light) else Modifier)
                        .background(scheme.surface, block)
                        // Lit from the top edge down.
                        .background(Brush.verticalGradient(listOf(light.copy(alpha = 0.42f), light.copy(alpha = 0.06f))), block)
                        .border(1.5.dp, light, block),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(place.toString(), style = MaterialTheme.typography.headlineLarge, color = scheme.onSurface)
                }
            }
        }
    }
}
