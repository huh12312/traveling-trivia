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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SentimentDissatisfied
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.data.ThemeCatalog
import io.github.huh12312.travelingtrivia.game.GameUi
import io.github.huh12312.travelingtrivia.game.PlayMode
import io.github.huh12312.travelingtrivia.game.ThemeExchange
import io.github.huh12312.travelingtrivia.game.availableQuestions
import io.github.huh12312.travelingtrivia.ui.components.LocalPlayerLooks
import io.github.huh12312.travelingtrivia.ui.components.PlayerLooks
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.SkeletonBlock
import io.github.huh12312.travelingtrivia.ui.components.MessageBox
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaDialog
import io.github.huh12312.travelingtrivia.ui.multiplayer.HostSharingCard
import io.github.huh12312.travelingtrivia.ui.multiplayer.HostVoiceCard
import io.github.huh12312.travelingtrivia.ui.multiplayer.LobbyScreen
import io.github.huh12312.travelingtrivia.ui.multiplayer.InviteCard
import io.github.huh12312.travelingtrivia.ui.multiplayer.InviteSheet
import io.github.huh12312.travelingtrivia.ui.multiplayer.ShowOnTvSheet
import io.github.huh12312.travelingtrivia.ui.multiplayer.ThemeOffersCard
import io.github.huh12312.travelingtrivia.ui.multiplayer.TvButton
import io.github.huh12312.travelingtrivia.ui.multiplayer.TvCard
import io.github.huh12312.travelingtrivia.ui.multiplayer.sharingNote
import io.github.huh12312.travelingtrivia.ui.theme.AnswerTileStyle
import io.github.huh12312.travelingtrivia.ui.theme.TagShape

/**
 * The whole game, from "connecting" to the podium, as one destination. What it draws is decided only by
 * the latest [GameUi]; solo and multiplayer share every screen.
 */
@Composable
fun GameRoute(
    container: AppContainer,
    /** The game is over or was left: go back to where the player started. */
    onExit: () -> Unit,
    /** Opens the review, at a question or from the top. */
    onReview: (index: Int?) -> Unit,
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
    val offers by container.themeExchange.offers.collectAsStateWithLifecycle()
    val notice by holder.notice.collectAsStateWithLifecycle()
    // Silent until the stored choice is known, so a muted device never beeps at launch.
    val feedback = rememberFeedback(container.sounds, haptics = settings?.haptics ?: false, sound = settings?.sound ?: false)

    val readAloud = settings?.readAloud ?: false
    val setReadAloud: (Boolean) -> Unit = { on -> container.scope.launch { container.settings.setReadAloud(on) } }

    var confirmLeave by rememberSaveable { mutableStateOf(false) }

    /** Host: picking someone to remove, and then the id of the player to confirm. */
    var choosingRemoval by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }

    var choosingTv by rememberSaveable { mutableStateOf(false) }

    var inviting by rememberSaveable { mutableStateOf(false) }
    /** The room whose entrance for browsers this has opened by itself. After that the switch is the host's alone. */
    var openedRoom by rememberSaveable { mutableStateOf<String?>(null) }

    /** Index of the question being flagged, while the "why?" dialog is up. */
    var flagging by rememberSaveable { mutableStateOf<Int?>(null) }
    // Its game is over and another has begun: do not come back at that game's question of the same number.
    LaunchedEffect(review) { if (review.none { it.index == flagging }) flagging = null }

    when (val state = ui) {
        GameUi.Idle -> LaunchedEffect(Unit) { onExit() }

        is GameUi.Connecting -> {
            BackHandler { holder.leave() }
            ConnectingScreen(state.mode, onCancel = holder::leave, anotherRoute = state.anotherRoute)
        }

        is GameUi.Closed -> {
            BackHandler { holder.dismissClosed() }
            ClosedScreen(state, onDone = holder::dismissClosed)
        }

        is GameUi.Active -> {
            val room = state.room
            BackHandler { confirmLeave = true }
            val seats = room.players.map { it.id to it.name }
            val looks = remember(seats) { PlayerLooks.assign(seats) }
            val hostName = room.players.firstOrNull { it.id == room.hostId }?.name.orEmpty()
            val offersCard: @Composable () -> Unit = {
                if (offers.isNotEmpty()) ThemeOffersCard(hostName, offers, onSave = container.themeExchange::save)
            }
            val tvButton: @Composable () -> Unit = { if (room.isHost && !room.solo) TvButton(container.tv.radio, room) { choosingTv = true } }
            CompositionLocalProvider(LocalPlayerLooks provides looks) {
                when (room.phase) {
                    RoomPhase.LOBBY -> if (room.solo) {
                        ConnectingScreen(PlayMode.SOLO, onCancel = holder::leave)
                    } else {
                        val chosen = config?.packIds.orEmpty().mapNotNull { id -> packs?.firstOrNull { it.id == id } }
                        val available = config?.let { availableQuestions(chosen, it.difficulties, progress.flagged) }
                        JoinSound(room, feedback)
                        LobbyScreen(
                            room = room,
                            hostInfo = hostInfo,
                            config = config,
                            themeNames = chosen.sortedWith(ThemeCatalog.byName).map { it.name },
                            actualQuestions = available?.let { minOf(it, config?.questionCount ?: it) },
                            onStart = {
                                feedback.tap()
                                holder.startGame()
                            },
                            onEditSettings = onEditSettings,
                            onRefreshAddresses = holder::refreshAddresses,
                            onRemovePlayer = { removing = it },
                            onClose = { confirmLeave = true },
                            bluetooth = container.bluetooth,
                            voice = {
                                if (room.isHost) {
                                    val problem by container.voice.problem.collectAsStateWithLifecycle()
                                    HostVoiceCard(readAloud, problem, setReadAloud)
                                }
                            },
                            tv = { TvCard(container.tv.radio, room) { choosingTv = true } },
                            invite = { InviteCard(room) { inviting = true } },
                            sharing = {
                                val own = chosen.count(ThemeExchange::isShareable)
                                if (!room.isHost) {
                                    offersCard()
                                } else if (own > 0) {
                                    HostSharingCard(settings?.shareThemes ?: true, room.sharedThemes, own) { on ->
                                        container.scope.launch { container.settings.setShareThemes(on) }
                                    }
                                }
                            },
                        )
                    }

                    RoomPhase.QUESTION, RoomPhase.REVEAL -> {
                        val entry = review.firstOrNull { it.index == room.round?.index }
                        PlayScreen(
                            active = state,
                            review = review,
                            flagged = entry != null && holder.isFlagged(entry, progress.flagged),
                            onFlag = {
                                if (entry != null) {
                                    if (holder.isFlagged(entry, progress.flagged)) holder.unflag(entry) else flagging = entry.index
                                }
                            },
                            paused = flagging != null || confirmLeave || choosingRemoval || removing != null || choosingTv,
                            hintsSeen = settings?.hintsSeen.orEmpty(),
                            onHintSeen = { hint -> container.scope.launch { container.settings.markHintSeen(hint) } },
                            soundOn = settings?.sound ?: false,
                            onToggleSound = {
                                val on = !(settings?.sound ?: false)
                                container.scope.launch {
                                    container.settings.setSound(on)
                                    if (on) container.sounds.play(Sfx.TAP)
                                }
                            },
                            readAloud = readAloud.takeIf { room.isHost && !room.solo },
                            onToggleReadAloud = { setReadAloud(!readAloud) },
                            feedback = feedback,
                            onAnswer = holder::submitAnswer,
                            onNext = holder::next,
                            onRemovePlayer = { choosingRemoval = true },
                            onClose = { confirmLeave = true },
                            sharingNote = sharingNote(hostName, offers),
                            tv = tvButton,
                        )
                    }

                    RoomPhase.FINISHED -> ResultsScreen(
                        room = room,
                        log = review,
                        onFinale = feedback::gameOver,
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
                        onRemovePlayer = { choosingRemoval = true },
                        onLeave = { if (room.solo) holder.leave() else confirmLeave = true },
                        sharing = offersCard,
                        tv = tvButton,
                    )
                }

                // Held by id: if that player goes by themselves, or the host drops offline, there is nothing left to ask.
                val removable = removablePlayers(room)
                val target = removable.firstOrNull { it.id == removing }
                LaunchedEffect(target == null, removable.isEmpty()) {
                    if (target == null) removing = null
                    if (removable.isEmpty()) choosingRemoval = false
                }
                if (target != null) {
                    ConfirmRemovePlayerDialog(target, onDismiss = { removing = null }) {
                        removing = null
                        holder.removePlayer(target.id)
                    }
                } else if (choosingRemoval && removable.isNotEmpty()) {
                    ChoosePlayerToRemoveDialog(removable, onDismiss = { choosingRemoval = false }) {
                        choosingRemoval = false
                        removing = it.id
                    }
                }
            }

            if (choosingTv && room.isHost) {
                ShowOnTvSheet(container.tv.radio, room, hostInfo, holder::refreshAddresses, onTvView = holder::setTvView, onDismiss = { choosingTv = false })
            }

            if (inviting && room.isHost && room.phase == RoomPhase.LOBBY) {
                InviteSheet(
                    room = room,
                    hostInfo = hostInfo,
                    openAtOnce = openedRoom != room.roomCode,
                    onRefreshAddresses = holder::refreshAddresses,
                    onWebPlay = { on ->
                        openedRoom = room.roomCode
                        holder.setWebPlay(on)
                    },
                    onDismiss = { inviting = false },
                )
            }

            if (room.you?.connected == false) ReconnectingBanner()

            // Held by index, so the dialog stays about the question it was opened for even if the game moves on.
            review.firstOrNull { it.index == flagging }?.let { entry ->
                FlagDialog(entry, onDismiss = { flagging = null }) { reason ->
                    holder.flag(entry, reason)
                    flagging = null
                }
            }

            if (confirmLeave) {
                val (title, body, action) = when {
                    room.solo -> Triple(R.string.leave_solo_title, R.string.leave_solo_body, R.string.quit_game)
                    room.isHost -> Triple(R.string.leave_host_title, R.string.leave_host_body, R.string.end_game)
                    else -> Triple(R.string.leave_joiner_title, R.string.leave_joiner_body, R.string.leave_game)
                }
                TriviaDialog(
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
        TriviaDialog(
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
            shape = TagShape,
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

/** A chime when someone new walks into the lobby; nobody is announced on opening it. */
@Composable
private fun JoinSound(room: RoomSnapshot, feedback: Feedback) {
    val ids = room.players.map { it.id }.toSet()
    var known by remember { mutableStateOf(ids) }
    LaunchedEffect(ids) {
        if ((ids - known).isNotEmpty()) feedback.playerJoined()
        known = ids
    }
}

/** What is on its way, in outline: a question for solo games, a lobby for the rest. */
@Composable
private fun ConnectingScreen(mode: PlayMode, onCancel: () -> Unit, anotherRoute: Boolean = false) {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                Text(
                    stringResource(
                        when (mode) {
                            PlayMode.SOLO -> R.string.starting_game
                            PlayMode.HOST -> R.string.connecting_host
                            PlayMode.JOIN -> R.string.connecting_join
                        },
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (anotherRoute) {
                Text(
                    stringResource(R.string.connecting_join_another),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (mode == PlayMode.SOLO) {
                SkeletonBlock(Modifier.fillMaxWidth(0.55f).height(36.dp), TagShape)
                SkeletonBlock(Modifier.fillMaxWidth().height(24.dp), TagShape)
                SkeletonBlock(Modifier.fillMaxWidth(0.7f).height(24.dp), TagShape)
                AnswerTileStyle.entries.forEach { SkeletonTile(it, Modifier.fillMaxWidth()) }
            } else {
                SkeletonBlock(Modifier.fillMaxWidth().height(150.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) { SkeletonBlock(Modifier.weight(1f).height(48.dp), TagShape) }
                }
                SkeletonBlock(Modifier.fillMaxWidth().height(180.dp))
                if (mode == PlayMode.JOIN) {
                    Text(
                        stringResource(R.string.connecting_join_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TriviaButton(stringResource(R.string.cancel), onCancel, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINED)
            }
        }
    }
}

/** The session ended by itself. The engine's message is already written for players. */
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
            // The engine's messages already say what to check; only add advice when there is none.
            body = state.message ?: stringResource(
                if (state.mode == PlayMode.JOIN && !state.wasConnected) R.string.closed_join_hint else R.string.closed_default,
            ),
            icon = Icons.Rounded.SentimentDissatisfied,
            modifier = Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()),
        ) {
            TriviaButton(stringResource(R.string.ok), onDone, Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}
