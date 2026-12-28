package io.github.huh12312.travelingtrivia.ui.multiplayer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.net.LocalAddress
import io.github.huh12312.travelingtrivia.core.net.Net
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.game.HostInfo
import io.github.huh12312.travelingtrivia.net.nearby.BluetoothPlay
import io.github.huh12312.travelingtrivia.ui.components.Avatar
import io.github.huh12312.travelingtrivia.ui.components.BottomActionBar
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold
import io.github.huh12312.travelingtrivia.ui.components.nameLines
import io.github.huh12312.travelingtrivia.ui.game.raisedColor
import io.github.huh12312.travelingtrivia.ui.game.removablePlayers
import io.github.huh12312.travelingtrivia.ui.motion.Motion
import io.github.huh12312.travelingtrivia.ui.motion.comeAndGo
import io.github.huh12312.travelingtrivia.ui.motion.easedHeight
import io.github.huh12312.travelingtrivia.ui.motion.rememberLingering
import io.github.huh12312.travelingtrivia.ui.setup.ConfigSummary
import io.github.huh12312.travelingtrivia.ui.theme.TagShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
import io.github.huh12312.travelingtrivia.ui.theme.neonShadow
import kotlinx.coroutines.delay

/**
 * The room before a game starts. The host sees the room code large with the addresses friends can use,
 * everyone sees who is in, and the game settings stay on screen rather than hiding behind a menu.
 */
@Composable
fun LobbyScreen(
    room: RoomSnapshot,
    hostInfo: HostInfo?,
    config: GameConfig?,
    themeNames: List<String>,
    actualQuestions: Int?,
    onStart: () -> Unit,
    onEditSettings: () -> Unit,
    onRefreshAddresses: () -> Unit,
    /** Host: asks to remove the player with this id. */
    onRemovePlayer: (String) -> Unit,
    onClose: () -> Unit,
    /** Host only, and only when the game runs on this device. */
    bluetooth: BluetoothPlay? = null,
    /** Host only: the way to show the game on a TV. */
    tv: @Composable () -> Unit = {},
    /** Host only: the way in for friends without the app. */
    invite: @Composable () -> Unit = {},
    /** The host's switch for sharing themes, or a guest's chance to keep them. */
    sharing: @Composable () -> Unit = {},
    /** The host's switch for reading the questions aloud. */
    voice: @Composable () -> Unit = {},
) {
    val layout = Trivia.layout
    val hostName = room.players.firstOrNull { it.id == room.hostId }?.name.orEmpty()

    // Wi-Fi can come and go while the lobby is open; keep the shown addresses honest.
    if (room.isHost) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(4_000)
                onRefreshAddresses()
            }
        }
    }

    TriviaScaffold(
        title = stringResource(if (room.isHost) R.string.lobby_title_host else R.string.lobby_title_joiner),
        onBack = onClose,
        horizon = true,
        bottomBar = {
            BottomActionBar(color = MaterialTheme.colorScheme.background.copy(alpha = 0.8f)) {
                    if (room.isHost) {
                        TriviaButton(
                            stringResource(R.string.lobby_start),
                            onStart,
                            Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                            icon = Icons.Rounded.PlayArrow,
                            enabled = room.players.isNotEmpty() && config != null && config.packIds.isNotEmpty(),
                        )
                        // Keeps its line once someone is here, so the button does not move just as it is about to be pressed.
                        val alone = room.players.size == 1
                        val shown by animateFloatAsState(if (alone) 1f else 0f, Motion.leave(Motion.SMALL), label = "alone")
                        Text(
                            stringResource(R.string.lobby_start_alone),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp).graphicsLayer { alpha = shown }.then(if (alone) Modifier else Modifier.clearAndSetSemantics { }),
                        )
                    } else {
                        Text(
                            stringResource(R.string.lobby_waiting_for_host, hostName),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
            }
        },
    ) { padding ->
        val codeCard: @Composable () -> Unit = {
            if (room.isHost) {
                val canUseBluetooth = bluetooth != null && hostInfo != null && hostInfo.serverAddress == null
                HostCodeCard(room.roomCode, hostInfo, if (canUseBluetooth) bluetoothHint(bluetooth) else null)
            } else {
                JoinerCodeCard(room.roomCode, hostName)
            }
        }
        val waysIn: @Composable () -> Unit = {
            if (room.isHost) {
                if (bluetooth != null && hostInfo != null && hostInfo.serverAddress == null) BluetoothHostCard(bluetooth)
                invite()
                tv()
            }
        }
        val players: @Composable (Boolean) -> Unit = { grid -> PlayersSection(room, grid, onRemovePlayer) }
        val settings: @Composable () -> Unit = {
            when {
                room.isHost && config != null -> TriviaCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.lobby_settings), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
                        TextButton(onClick = onEditSettings, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.change), modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ConfigSummary(config, themeNames, multiplayer = true, actualQuestions = actualQuestions)
                }
                !room.isHost -> TriviaCard(Modifier.fillMaxWidth()) {
                    val planned = room.planned
                    Text(
                        stringResource(if (planned != null) R.string.lobby_planned else R.string.lobby_settings),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(Modifier.height(10.dp))
                    if (planned != null) {
                        ConfigSummary(planned.config, planned.packNames, multiplayer = false, actualQuestions = planned.totalQuestions)
                    } else {
                        Text(
                            stringResource(R.string.lobby_host_chooses, hostName),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (layout.expanded) {
            Row(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    codeCard()
                    waysIn()
                    voice()
                    sharing()
                    settings()
                }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                    players(true)
                }
            }
        } else {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    codeCard()
                    // Next to the code, so that whoever comes in is seen to come in.
                    players(false)
                    waysIn()
                    voice()
                    sharing()
                    settings()
                }
            }
        }
    }
}

@Composable
private fun RoomCode(code: String, modifier: Modifier = Modifier) {
    val spoken = stringResource(R.string.room_code_spoken, code.toList().joinToString(", "))
    Text(
        code,
        style = TriviaType.roomCode.copy(shadow = neonShadow(MaterialTheme.colorScheme.primary)),
        color = MaterialTheme.colorScheme.primary,
        // Shrinks to fit at very large font sizes rather than clipping a letter.
        autoSize = TextAutoSize.StepBased(minFontSize = 28.sp, maxFontSize = TriviaType.roomCode.fontSize, stepSize = 1.sp),
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
    )
}

@Composable
private fun HostCodeCard(code: String, info: HostInfo?, bluetooth: BluetoothHint?) {
    val context = LocalContext.current
    val addresses = info?.addresses.orEmpty()
    val server = info?.serverAddress
    val port = info?.port ?: Net.DEFAULT_PORT
    fun display(a: LocalAddress) = if (port == Net.DEFAULT_PORT) a.address else "${a.address}:$port"
    val shareText = if (bluetooth == BluetoothHint.ON && server == null && addresses.isEmpty()) stringResource(R.string.lobby_share_text_bluetooth, code) else stringResource(
        R.string.lobby_share_text,
        code,
        server ?: addresses.joinToString(" / ") { display(it) }.ifEmpty { "-" },
    )
    val copied = stringResource(R.string.lobby_address_label)

    TriviaCard(
        Modifier.fillMaxWidth(),
        color = raisedColor(),
        // A step up from the ground: the light is the code's own.
        border = null,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.room_code), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText)
                runCatching { context.startActivity(Intent.createChooser(send, null)) }
            }) {
                Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.lobby_share))
            }
        }
        RoomCode(code, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        if (server != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.lobby_server_hint), style = MaterialTheme.typography.bodyLarge)
            }
            AddressRow(stringResource(R.string.lobby_address_server), server, copied)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(if (addresses.isEmpty()) (if (bluetooth == BluetoothHint.ON) Icons.Rounded.Bluetooth else Icons.Rounded.WifiOff) else Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(
                        when {
                            addresses.isNotEmpty() -> R.string.lobby_same_wifi
                            bluetooth == BluetoothHint.ON -> R.string.lobby_no_network_bluetooth
                            bluetooth == BluetoothHint.OFFER -> R.string.lobby_no_network_offer
                            else -> R.string.lobby_no_network
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        val firstLan = addresses.firstOrNull { it.kind != LocalAddress.Kind.TAILSCALE }
        addresses.forEach { address ->
            AddressRow(
                stringResource(
                    when {
                        address.kind == LocalAddress.Kind.TAILSCALE -> R.string.lobby_address_tailscale
                        address === firstLan -> R.string.lobby_address_lan
                        else -> R.string.lobby_address_lan_more
                    },
                ),
                display(address),
                copied,
            )
        }
    }
}

/** An address friends can type, with tap-to-copy. */
@Composable
private fun AddressRow(label: String, text: String, clipLabel: String) {
    val context = LocalContext.current
    val copyAction = stringResource(R.string.lobby_copy_address, text)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = copyAction) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText(clipLabel, text))
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(text, style = TriviaType.answer)
        }
        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun JoinerCodeCard(code: String, hostName: String) {
    TriviaCard(
        Modifier.fillMaxWidth(),
        color = raisedColor(),
        // A step up from the ground: the light is the code's own.
        border = null,
    ) {
        Text(stringResource(R.string.lobby_joined, hostName), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.room_code), style = MaterialTheme.typography.bodyMedium)
        RoomCode(code)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class)
@Composable
private fun PlayersSection(room: RoomSnapshot, grid: Boolean, onRemovePlayer: (String) -> Unit) {
    val removable = removablePlayers(room).map { it.id }
    fun removal(p: PlayerState?): (() -> Unit)? = p?.id?.takeIf { it in removable }?.let { id -> { onRemovePlayer(id) } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.lobby_players, room.players.size, GameConfig.MAX_PLAYERS),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (grid) {
            // Tablets: a 4x2 grid of seats, empty ones included, so the room's size is obvious.
            val seats: List<PlayerState?> = room.players + List((GameConfig.MAX_PLAYERS - room.players.size).coerceAtLeast(0)) { null }
            seats.chunked(4).forEach { rowSeats ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowSeats.forEach { p ->
                        AnimatedContent(
                            p,
                            Modifier.weight(1f),
                            contentKey = { it?.id },
                            transitionSpec = {
                                (fadeIn(Motion.appear(Motion.SMALL)) + scaleIn(Motion.pop(), initialScale = if (targetState == null) 1f else 0.8f)) togetherWith fadeOut(Motion.leave()) using null
                            },
                            label = "seat",
                        ) { Seat(it, room, removal(it), Modifier.fillMaxWidth()) }
                    }
                    repeat(4 - rowSeats.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        } else {
            // Those who leave fade where they are, and then the others close up.
            val present = rememberLingering(room.players) { it.id }
            Box(Modifier.fillMaxWidth().easedHeight()) {
                LookaheadScope {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        present.forEach { guest ->
                            key(guest.id) {
                                Box(Modifier.animateBounds(this@LookaheadScope, boundsTransform = { _, _ -> Motion.move() }).comeAndGo(guest)) {
                                    PlayerChip(guest.value, room, removal(guest.value).takeIf { guest.visible.targetState }, leaving = room.isHost && !guest.visible.targetState)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun playerLabel(p: PlayerState, room: RoomSnapshot): String = when {
    p.web && p.id != room.youId -> stringResource(R.string.player_in_browser, p.name)
    p.id == room.youId && p.id == room.hostId -> stringResource(R.string.player_you_host, p.name)
    p.id == room.youId -> stringResource(R.string.player_you, p.name)
    p.id == room.hostId -> stringResource(R.string.player_host, p.name)
    else -> p.name
}

@Composable
private fun RemoveButton(p: PlayerState, onRemove: () -> Unit) {
    IconButton(onClick = onRemove) {
        Icon(
            Icons.Rounded.Close,
            contentDescription = stringResource(R.string.remove_player_named, p.name),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun PlayerChip(p: PlayerState, room: RoomSnapshot, onRemove: (() -> Unit)?, /** Keeps the room its button had. */ leaving: Boolean = false) {
    val label = playerLabel(p, room)
    Surface(
        shape = TagShape,
        color = if (p.id == room.youId) MaterialTheme.colorScheme.primaryContainer else raisedColor(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f, fill = false)
                    .padding(start = 6.dp, end = if (onRemove == null && !leaving) 14.dp else 0.dp, top = 6.dp, bottom = 6.dp)
                    .heightIn(min = 36.dp)
                    .clearAndSetSemantics { contentDescription = label },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Avatar(p.name, p.id, size = 32.dp, dimmed = !p.connected)
                Text(p.name, style = TriviaType.scoreRow, maxLines = nameLines(), overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
                if (p.id == room.hostId) Icon(Icons.Rounded.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                if (p.web) Icon(Icons.Rounded.Language, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            if (onRemove != null) RemoveButton(p, onRemove) else if (leaving) Spacer(Modifier.size(48.dp))
        }
    }
}

@Composable
private fun Seat(p: PlayerState?, room: RoomSnapshot, onRemove: (() -> Unit)?, modifier: Modifier = Modifier) {
    val shape = MaterialTheme.shapes.medium
    // The host's seats are all tall enough for a remove button, so a row stays level.
    val minHeight = if (room.isHost) 164.dp else 120.dp
    if (p == null) {
        val open = stringResource(R.string.lobby_open_seat)
        Surface(
            modifier = modifier.heightIn(min = minHeight).clearAndSetSemantics { contentDescription = open },
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(open, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
            }
        }
    } else {
        val label = playerLabel(p, room)
        Surface(
            modifier = modifier.heightIn(min = minHeight),
            shape = shape,
            color = if (p.id == room.youId) MaterialTheme.colorScheme.primaryContainer else raisedColor(),
        ) {
            Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Column(Modifier.clearAndSetSemantics { contentDescription = label }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(p.name, p.id, size = 48.dp, dimmed = !p.connected)
                    Spacer(Modifier.height(8.dp))
                    Text(p.name, style = TriviaType.scoreRow, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    if (p.id == room.hostId || p.web) {
                        Text(stringResource(if (p.web) R.string.lobby_browser_tag else R.string.lobby_host_tag), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (onRemove != null) RemoveButton(p, onRemove)
            }
        }
    }
}
