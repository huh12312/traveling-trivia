package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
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
import io.github.huh12312.travelingtrivia.ui.components.nameLines
import io.github.huh12312.travelingtrivia.ui.motion.Choreography
import io.github.huh12312.travelingtrivia.ui.motion.Motion
import io.github.huh12312.travelingtrivia.ui.motion.burst
import io.github.huh12312.travelingtrivia.ui.motion.popIn
import io.github.huh12312.travelingtrivia.ui.motion.rememberChoreography
import io.github.huh12312.travelingtrivia.ui.motion.rememberCountUp
import io.github.huh12312.travelingtrivia.ui.motion.rise
import io.github.huh12312.travelingtrivia.ui.motion.riseInTurn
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
    sharing: (@Composable () -> Unit)? = null,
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
        if (reduced) {
            podiumStep = 3
        } else if (room.solo) {
            // Until the last question has made way, or half of what happens here would be over before it is seen.
            delay(PODIUM_LEAD_MS)
            podiumStep = 3
        } else {
            delay(PODIUM_LEAD_MS)
            podiumStep = 1
            delay(PODIUM_STEP_MS)
            podiumStep = 2
            // A breath longer before the one that counts.
            delay(PODIUM_STEP_MS + PODIUM_PAUSE_MS)
            podiumStep = 3
        }
        val you = room.you
        val won = if (room.solo) (you?.correctCount ?: 0) * 2 >= total else ranked.any { it.first.id == you?.id && it.second == 1 && it.first.score > 0 }
        onFinale(won)
    }
    // Everything under the podium waits for it to be decided, then comes in from the top down.
    val rest = rememberChoreography("rest", REST_MS, start = podiumStep >= 3)
    fun part(index: Int): Modifier = Modifier.riseInTurn(rest, index.coerceAtMost(REST_PARTS), if (room.solo) SOLO_REST_AT else REST_AT)

    val headline: @Composable () -> Unit = {
        if (room.solo) {
            SoloSummary(room.you, total, rest, started = podiumStep >= 3)
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                val winners = ranked.filter { it.second == 1 }.map { it.first }
                val title = when {
                    winners.size > 1 -> stringResource(R.string.results_tie)
                    winners.firstOrNull()?.id == room.youId -> stringResource(R.string.results_you_win)
                    else -> stringResource(R.string.results_winner, winners.firstOrNull()?.name.orEmpty())
                }
                Box(Modifier.height(if (layout.short) 60.dp else 112.dp), contentAlignment = Alignment.Center) {
                    val arrival = rememberChoreography("winner", Motion.LARGE + Motion.SMALL, start = podiumStep >= 3)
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
                        modifier = Modifier
                            .graphicsLayer {
                                // Not on a layer of its own, whose edges would cut the light off around the letters.
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                                alpha = arrival.at(Motion.SMALL, Motion.MEDIUM, Motion.Appear)
                                // Moved, not scaled: letters with light around them would be drawn anew at every size.
                                translationY = (1f - arrival.at(Motion.SMALL, Motion.LARGE)) * 18.dp.toPx()
                            }
                            // Not announced before it can be seen.
                            .then(if (podiumStep >= 3) Modifier.semantics { heading() } else Modifier.clearAndSetSemantics { }),
                    )
                }
                Podium(ranked, podiumStep, compact = layout.short)
            }
        }
    }
    val extras: @Composable () -> Unit = {
        if (room.solo) {
            QuestionStrip(log, onOpen = { onReview(it) }, modifier = part(0))
        } else {
            AwardsList(remember(room.players, log, total) { Awards.of(room.players, log, total) }, room.youId) { part(it) }
        }
    }
    val list: @Composable () -> Unit = {
        if (!room.solo) {
            Column(part(if (sideBySide) 1 else 4).fillMaxWidth()) {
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
        Column(part(if (room.solo) 2 else if (sideBySide) 3 else 5).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

    // Beside what moves on it and not around it: it is a picture of its own, and is not drawn again for every step of the podium.
    Box(Modifier.fillMaxSize().neonHorizon())
    Box(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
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
                    sharing?.let { Box(part(0)) { it() } }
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
                sharing?.let { Box(part(0)) { it() } }
                extras()
                list()
                actions()
            }
        }
    }
}

// When the podium's places rise. All three have landed about a second and a half after the screen is up.
private const val PODIUM_LEAD_MS = 200L
private const val PODIUM_STEP_MS = 320L
private const val PODIUM_PAUSE_MS = 120L

private const val REST_AT = 160
private const val SOLO_REST_AT = 260
private const val REST_PARTS = 10
private const val REST_MS = SOLO_REST_AT + REST_PARTS * Motion.STAGGER + Motion.MEDIUM

@Composable
private fun SoloSummary(you: PlayerState?, total: Int, arrival: Choreography, started: Boolean) {
    val finalScore = you?.score ?: 0
    val score by rememberCountUp("final", finalScore, start = started, ms = Motion.COUNT + Motion.MEDIUM)
    val correct = you?.correctCount ?: 0
    val good = total > 0 && correct * 2 >= total
    val title = when {
        total > 0 && correct == total -> stringResource(R.string.solo_result_perfect)
        good -> stringResource(R.string.solo_result_good)
        else -> stringResource(R.string.solo_result_ok)
    }
    val scheme = MaterialTheme.colorScheme
    var trophy by remember { mutableStateOf<Offset?>(null) }
    Column(
        Modifier.fillMaxWidth().burst(run = good && started && !arrival.replayed, colors = listOf(scheme.secondary, scheme.primary, scheme.tertiary, scheme.onBackground)) { trophy },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            Icons.Rounded.EmojiEvents, contentDescription = null, tint = scheme.secondary,
            modifier = Modifier.onPlaced { trophy = it.boundsInParent().center }.then(if (arrival.replayed) Modifier else Modifier.popIn(PODIUM_LEAD_MS.toInt())).size(72.dp),
        )
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.rise(arrival, 80).semantics { heading() })
        Surface(Modifier.rise(arrival, 160).fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = rowColor()) {
            Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat(stringResource(R.string.solo_stat_correct), stringResource(R.string.solo_stat_correct_value, correct, total))
                Stat(stringResource(R.string.solo_stat_points), score.toString(), room = finalScore.toString())
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, /** The widest it will get, so that counting moves nothing. */ room: String = value) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) { }) {
        Box(contentAlignment = Alignment.Center) {
            if (room != value) Text(room, style = TriviaType.bigNumber, color = Color.Transparent, modifier = Modifier.clearAndSetSemantics { })
            Text(value, style = TriviaType.bigNumber, color = MaterialTheme.colorScheme.primary)
        }
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Second on the left, first in the middle, third on the right; absent places take no room, so two players stay centred. */
@Composable
private fun Podium(ranked: List<Pair<PlayerState, Int>>, step: Int, compact: Boolean) {
    val (first, second, third) = List(3) { ranked.getOrNull(it) }
    val scale = if (compact) 0.6f else 1f
    val scheme = MaterialTheme.colorScheme
    var row by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var winner by remember { mutableStateOf<Offset?>(null) }
    // Only for a finish that was watched, not for coming back to it.
    val live = remember { step < 3 }
    Row(
        // The bars are fixed, the names and scores above them grow with the font.
        Modifier
            .fillMaxWidth()
            .onPlaced { row = it }
            .burst(run = live && step >= 3, colors = listOf(scheme.secondary, scheme.primary, scheme.tertiary, scheme.onBackground)) { winner }
            .height((if (compact) 150 else 232).dp + 76.dp * (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Bottom,
    ) {
        if (second != null) PodiumStep(second, scale, visible = step >= 2, modifier = Modifier.weight(1f))
        PodiumStep(
            first, scale, visible = step >= 3,
            modifier = Modifier.weight(1f).onPlaced { place ->
                row?.takeIf { it.isAttached }?.let { winner = it.localPositionOf(place, Offset(place.size.width / 2f, place.size.height * 0.2f)) }
            },
        )
        if (third != null) PodiumStep(third, scale, visible = step >= 1, modifier = Modifier.weight(1f))
    }
}

/** How much of a block is hidden under the floor, for one that shoots past its height to have something to show there. */
private val SUNK = 28.dp

/**
 * Height, colour and number all follow the shared rank, so players level on points stand level here too. The block comes up out of the floor
 * with its player on top; first place goes a little past its height, once, and settles.
 */
@Composable
private fun PodiumStep(entry: Pair<PlayerState, Int>?, scale: Float, visible: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.widthIn(max = 150.dp).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
        val (player, place) = entry ?: return@Box
        val height = when (place) { 1 -> 116.dp; 2 -> 84.dp; else -> 60.dp } * scale
        val light = when (place) { 1 -> scheme.secondary; 2 -> scheme.primary; else -> scheme.tertiary }
        val block = CutCornerShape(topStart = 14.dp, topEnd = 14.dp)
        val spoken = pluralStringResource(R.plurals.podium_spoken, player.score, place, player.name, player.score)
        val up = animateFloatAsState(if (visible) 1f else 0f, if (place == 1) Motion.triumph() else Motion.enter(Motion.LARGE + Motion.LEAVE), label = "podium")
        val lit = animateFloatAsState(if (visible) 1f else 0f, Motion.move(Motion.COUNT, delay = Motion.SMALL), label = "light")
        Column(
            Modifier
                .fillMaxWidth()
                .aboveFloor()
                .graphicsLayer {
                    translationY = (1f - up.value) * height.toPx()
                    alpha = (up.value * 2.5f).coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .clearAndSetSemantics { if (visible) contentDescription = spoken },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Avatar(player.name, player.id, size = if (place == 1) 52.dp else 42.dp)
            Text(player.name, style = TriviaType.scoreRow, textAlign = TextAlign.Center, maxLines = nameLines(), overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Text(player.score.toString(), style = TriviaType.scoreNumber, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
                Box(Modifier.matchParentSize().sunk()) {
                    if (place == 1) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    alpha = lit.value
                                    compositingStrategy = CompositingStrategy.ModulateAlpha
                                }
                                .neonGlow(block, light),
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(rowColor(), block)
                            // Lit from the top edge down.
                            .background(Brush.verticalGradient(listOf(light.copy(alpha = if (place == 1) 0.42f else 0.26f), light.copy(alpha = 0.04f))), block)
                            .topEdge(light),
                    )
                }
                Text(place.toString(), style = MaterialTheme.typography.headlineLarge, color = scheme.onSurface)
            }
        }
    }
}

/** Hides what is below this element's bottom edge, and nothing else: light may still spill over the other three. */
private fun Modifier.aboveFloor(): Modifier = drawWithContent {
    val far = 200.dp.toPx()
    clipRect(-far, -far, size.width + far, size.height) { this@drawWithContent.drawContent() }
}

/** Reaches [SUNK] further down than its place. */
private fun Modifier.sunk(): Modifier = layout { measurable, constraints ->
    val deeper = measurable.measure(constraints.copy(minHeight = constraints.maxHeight + SUNK.roundToPx(), maxHeight = constraints.maxHeight + SUNK.roundToPx()))
    layout(constraints.maxWidth, constraints.maxHeight) { deeper.place(0, 0) }
}

/** A line of light along the top of a block and its two cut corners, dying away down the sides. */
private fun Modifier.topEdge(color: Color): Modifier = drawWithCache {
    val width = 1.5.dp.toPx()
    val half = width / 2
    val cut = 14.dp.toPx()
    val path = Path().apply {
        moveTo(half, size.height)
        lineTo(half, cut)
        lineTo(cut, half)
        lineTo(size.width - cut, half)
        lineTo(size.width - half, cut)
        lineTo(size.width - half, size.height)
    }
    val fade = Brush.verticalGradient(0f to color, 0.35f to color.copy(alpha = 0.45f), 1f to color.copy(alpha = 0.08f))
    onDrawBehind { drawPath(path, fade, style = Stroke(width)) }
}
