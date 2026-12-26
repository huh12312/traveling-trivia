package io.github.huh12312.travelingtrivia.ui.multiplayer

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.net.LocalAddress
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.game.HostInfo
import io.github.huh12312.travelingtrivia.tv.CastConnection
import io.github.huh12312.travelingtrivia.tv.CastRadio
import io.github.huh12312.travelingtrivia.tv.TvAddress
import io.github.huh12312.travelingtrivia.tv.tvAddresses
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.SheetHandle
import io.github.huh12312.travelingtrivia.ui.components.SwitchRow
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.flushStart
import io.github.huh12312.travelingtrivia.ui.components.sheetColor
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
import kotlinx.coroutines.delay

/** What the TVs are up to in one line, or null when there are none. */
@Composable
private fun tvStatus(connection: CastConnection, room: RoomSnapshot): String? {
    val browser = room.tvView == true
    return when (connection) {
        is CastConnection.Connected -> stringResource(if (browser) R.string.tv_status_both else R.string.tv_status_cast, connection.name)
        is CastConnection.Connecting -> stringResource(R.string.tv_status_connecting, connection.name)
        is CastConnection.Reconnecting -> stringResource(R.string.tv_status_reconnecting, connection.name)
        else -> if (browser) stringResource(R.string.tv_status_browser) else null
    }
}

/** The host's way in from the lobby, which also says what is on. */
@Composable
fun TvCard(radio: CastRadio, room: RoomSnapshot, onOpen: () -> Unit) {
    val connection by radio.connection.collectAsStateWithLifecycle()
    val status = tvStatus(connection, room)
    val active = status != null
    TriviaCard(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onOpen),
        padding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tv_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    status ?: stringResource(R.string.tv_card_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Icon(
                if (active) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/** The same during a game, as one button. It is filled in for as long as a TV is being fed. */
@Composable
fun TvButton(radio: CastRadio, room: RoomSnapshot, onOpen: () -> Unit) {
    val connection by radio.connection.collectAsStateWithLifecycle()
    val status = tvStatus(connection, room)
    val state = status ?: stringResource(R.string.tv_status_off)
    IconButton(
        onClick = onOpen,
        modifier = Modifier.semantics { stateDescription = state },
        colors = if (status == null) {
            IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
        },
    ) {
        Icon(if (status == null) Icons.Rounded.Cast else Icons.Rounded.CastConnected, contentDescription = stringResource(R.string.tv_title))
    }
}

/** Everything about TVs in one place: casting to one, and the page for any browser. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShowOnTvSheet(
    radio: CastRadio,
    room: RoomSnapshot,
    hostInfo: HostInfo?,
    onRefreshAddresses: () -> Unit,
    onTvView: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    LaunchedEffect(Unit) { onRefreshAddresses() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)), containerColor = sheetColor(), dragHandle = { SheetHandle() }) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.tv_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.tv_what), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CastSection(radio)
            BrowserSection(room, hostInfo, onTvView)
        }
    }
}

@Composable
private fun CastSection(radio: CastRadio) {
    val connection by radio.connection.collectAsStateWithLifecycle()
    val targets by radio.targets.collectAsStateWithLifecycle()
    // The search costs battery, so it lasts as long as somebody is looking at it.
    LifecycleResumeEffect(radio) {
        radio.search(true)
        onPauseOrDispose { radio.search(false) }
    }
    TriviaCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.tv_cast_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        when (val now = connection) {
            CastConnection.Unavailable -> Quiet(stringResource(R.string.tv_cast_unavailable))

            is CastConnection.Idle -> {
                if (now.failed) Quiet(stringResource(R.string.tv_cast_failed))
                targets.forEach { target ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(onClickLabel = stringResource(R.string.tv_cast_to, target.name), role = Role.Button) { radio.connect(target) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Rounded.Tv, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(target.name, style = TriviaType.answer, modifier = Modifier.weight(1f))
                    }
                }
                if (targets.isEmpty()) {
                    var patient by remember { mutableStateOf(true) }
                    LaunchedEffect(Unit) {
                        delay(SEARCH_MS)
                        patient = false
                    }
                    if (patient) Working(stringResource(R.string.tv_cast_searching)) else Quiet(stringResource(R.string.tv_cast_none))
                }
            }

            is CastConnection.Connecting -> {
                Working(stringResource(R.string.tv_status_connecting, now.name))
                TextButton(onClick = radio::disconnect, modifier = Modifier.flushStart().heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
            }

            is CastConnection.Connected -> {
                StatusLine(stringResource(R.string.tv_status_cast, now.name))
                StopCasting(radio)
            }

            is CastConnection.Reconnecting -> {
                Working(stringResource(R.string.tv_status_reconnecting, now.name))
                StopCasting(radio)
            }
        }
    }
}

@Composable
private fun StopCasting(radio: CastRadio) =
    TriviaButton(stringResource(R.string.tv_cast_stop), radio::disconnect, Modifier.fillMaxWidth().padding(top = 10.dp), kind = ButtonKind.OUTLINED, minHeight = 48.dp)

@Composable
private fun BrowserSection(room: RoomSnapshot, hostInfo: HostInfo?, onTvView: (Boolean) -> Unit) {
    val on = room.tvView
    TriviaCard(Modifier.fillMaxWidth()) {
        if (on == null) {
            Text(stringResource(R.string.tv_browser_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Quiet(stringResource(R.string.tv_browser_old_server))
            return@TriviaCard
        }
        val server = hostInfo?.serverAddress != null
        SwitchRow(stringResource(R.string.tv_browser_title), stringResource(if (server) R.string.tv_browser_hint_server else R.string.tv_browser_hint), on, onTvView)
        if (!on) return@TriviaCard
        val addresses = tvAddresses(hostInfo, room.roomCode)
        if (addresses.isEmpty()) Quiet(stringResource(R.string.tv_browser_no_network))
        addresses.forEachIndexed { i, address ->
            val tailscale = !server && hostInfo?.addresses?.getOrNull(i)?.kind == LocalAddress.Kind.TAILSCALE
            val label = if (tailscale) R.string.tv_browser_tailscale else if (i == 0) R.string.tv_browser_open else R.string.tv_browser_or
            Address(stringResource(label), address)
        }
        if (addresses.isNotEmpty()) {
            Text(stringResource(R.string.tv_browser_code, room.roomCode), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** Large, because somebody is about to copy it onto a TV with a remote. The link that is copied or shared has the code in it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Address(label: String, address: TvAddress) {
    val context = LocalContext.current
    val title = stringResource(R.string.tv_title)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(address.typed, style = MaterialTheme.typography.titleLarge)
        FlowRow(Modifier.flushStart()) {
            TextButton(
                onClick = { copyLink(context, title, address.link) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.tv_browser_copy), modifier = Modifier.padding(start = 6.dp))
            }
            TextButton(
                onClick = { shareText(context, address.link) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.tv_browser_share), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

internal fun copyLink(context: Context, label: String, link: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, link))
}

internal fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try { context.startActivity(Intent.createChooser(send, null)) } catch (_: ActivityNotFoundException) {}
}

@Composable
internal fun Quiet(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
)

@Composable
private fun StatusLine(text: String) = Line(text) {
    Icon(Icons.Rounded.CastConnected, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
}

@Composable
private fun Working(text: String) = Line(text) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }

@Composable
private fun Line(text: String, icon: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        icon()
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Most TVs answer within a second or two. The search goes on after this; only the wording changes. */
private const val SEARCH_MS = 8_000L
