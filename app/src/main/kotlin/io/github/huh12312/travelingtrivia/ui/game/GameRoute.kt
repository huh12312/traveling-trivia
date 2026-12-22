package io.github.huh12312.travelingtrivia.ui.game

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SentimentDissatisfied
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.data.QuestionProgress
import io.github.huh12312.travelingtrivia.game.GameUi
import io.github.huh12312.travelingtrivia.game.PlayMode
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.LoadingBox
import io.github.huh12312.travelingtrivia.ui.components.MessageBox
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.multiplayer.LobbyScreen

/**
 * The whole game, from "connecting" to the podium, as one destination. What it draws is decided only by
 * the latest [GameUi]; solo and multiplayer share every screen.
 */
@Composable
fun GameRoute(
    container: AppContainer,
    /** The game is over or was left: go back to where the player started. */
    onExit: () -> Unit,
    onReview: () -> Unit,
    onEditSettings: () -> Unit,
    /** Solo "New game": straight back to choosing themes. */
    onNewSoloGame: () -> Unit,
) {
    val holder = container.game
    val ui by holder.ui.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val review by holder.review.collectAsStateWithLifecycle()
    val config by holder.config.collectAsStateWithLifecycle()
    val hostInfo by holder.hostInfo.collectAsStateWithLifecycle()
    val packs by container.packs.packs.collectAsStateWithLifecycle()
    val notice by holder.notice.collectAsStateWithLifecycle()
    val feedback = rememberFeedback(haptics = settings?.haptics ?: true, sound = settings?.sound ?: false)

    var confirmLeave by rememberSaveable { mutableStateOf(false) }

    when (val state = ui) {
        GameUi.Idle -> LaunchedEffect(Unit) { onExit() }

        is GameUi.Connecting -> {
            BackHandler { holder.leave() }
            ConnectingScreen(state.mode, onCancel = holder::leave)
        }

        is GameUi.Closed -> {
            BackHandler { holder.dismissClosed() }
            ClosedScreen(state, onDone = holder::dismissClosed)
        }

        is GameUi.Active -> {
            val room = state.room
            BackHandler { confirmLeave = true }
            when (room.phase) {
                RoomPhase.LOBBY -> if (room.solo) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        LoadingBox(label = stringResource(R.string.starting_game))
                    }
                } else {
                    val chosen = config?.packIds.orEmpty().mapNotNull { id -> packs?.firstOrNull { it.id == id } }
                    val available = config?.let { c ->
                        val levels = c.difficulties.ifEmpty { Difficulty.entries.toSet() }
                        chosen.sumOf { QuestionProgress.withoutFlagged(it.pack, progress.flagged).questions.count { q -> q.difficulty in levels } }
                    }
                    LobbyScreen(
                        room = room,
                        hostInfo = hostInfo,
                        config = config,
                        themeNames = chosen.map { it.name },
                        actualQuestions = available?.let { minOf(it, config?.questionCount ?: it) },
                        onStart = holder::startGame,
                        onEditSettings = onEditSettings,
                        onRefreshAddresses = holder::refreshAddresses,
                        onClose = { confirmLeave = true },
                    )
                }

                RoomPhase.QUESTION, RoomPhase.REVEAL -> {
                    val entry = review.firstOrNull { it.index == room.round?.index }
                    PlayScreen(
                        active = state,
                        flagged = entry != null && holder.isFlagged(entry, progress.flagged),
                        onToggleFlag = { if (entry != null) holder.setFlagged(entry, !holder.isFlagged(entry, progress.flagged)) },
                        feedback = feedback,
                        onAnswer = holder::submitAnswer,
                        onNext = holder::next,
                        onClose = { confirmLeave = true },
                    )
                }

                RoomPhase.FINISHED -> ResultsScreen(
                    room = room,
                    hasReview = review.isNotEmpty(),
                    onPlayAgain = holder::playAgain,
                    onNewGame = {
                        if (room.solo) {
                            holder.leave()
                            onNewSoloGame()
                        } else {
                            holder.backToLobby()
                        }
                    },
                    onReview = onReview,
                    onLeave = { if (room.solo) holder.leave() else confirmLeave = true },
                )
            }

            if (room.you?.connected == false) ReconnectingBanner()

            if (confirmLeave) {
                val (title, body, action) = when {
                    room.solo -> Triple(R.string.leave_solo_title, R.string.leave_solo_body, R.string.quit_game)
                    room.isHost -> Triple(R.string.leave_host_title, R.string.leave_host_body, R.string.end_game)
                    else -> Triple(R.string.leave_joiner_title, R.string.leave_joiner_body, R.string.leave_game)
                }
                AlertDialog(
                    onDismissRequest = { confirmLeave = false },
                    title = { Text(stringResource(title)) },
                    text = { Text(stringResource(body)) },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmLeave = false
                            holder.leave()
                        }) { Text(stringResource(action)) }
                    },
                    dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.keep_playing)) } },
                )
            }
        }
    }

    notice?.let { message ->
        AlertDialog(
            onDismissRequest = holder::clearNotice,
            title = { Text(stringResource(R.string.notice_title)) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = holder::clearNotice) { Text(stringResource(R.string.ok)) } },
        )
    }
}

/**
 * The connection dropped and the session is retrying by itself (for up to about 20 seconds). The last
 * snapshot stays on screen underneath, so the player keeps their place.
 */
@Composable
private fun ReconnectingBanner() {
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 4.dp), contentAlignment = Alignment.TopCenter) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.inverseOnSurface)
                Text(stringResource(R.string.reconnecting), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ConnectingScreen(mode: PlayMode, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        CircularProgressIndicator(Modifier.size(48.dp))
        Text(
            stringResource(
                when (mode) {
                    PlayMode.SOLO -> R.string.starting_game
                    PlayMode.HOST -> R.string.connecting_host
                    PlayMode.JOIN -> R.string.connecting_join
                },
            ),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        if (mode == PlayMode.JOIN) {
            Text(
                stringResource(R.string.connecting_join_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            )
        }
        if (mode != PlayMode.SOLO) TriviaButton(stringResource(R.string.cancel), onCancel, kind = ButtonKind.OUTLINED)
    }
}

/** The session ended by itself. The engine's message is already written for players; we add what to try next. */
@Composable
private fun ClosedScreen(state: GameUi.Closed, onDone: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) {
        MessageBox(
            title = stringResource(
                when (state.mode) {
                    PlayMode.JOIN -> if (state.wasConnected) R.string.closed_title_join else R.string.closed_title_join_failed
                    PlayMode.HOST -> if (state.wasConnected) R.string.closed_title_host else R.string.closed_title_host_failed
                    PlayMode.SOLO -> R.string.closed_title_solo
                },
            ),
            body = state.message ?: stringResource(R.string.closed_default),
            icon = Icons.Rounded.SentimentDissatisfied,
            modifier = Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()),
        ) {
            if (state.mode == PlayMode.JOIN && !state.wasConnected) {
                Text(
                    stringResource(R.string.closed_join_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            TriviaButton(stringResource(R.string.ok), onDone, Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}
