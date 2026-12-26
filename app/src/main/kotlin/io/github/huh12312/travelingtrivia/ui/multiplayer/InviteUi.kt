package io.github.huh12312.travelingtrivia.ui.multiplayer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.game.HostInfo
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.ChipRow
import io.github.huh12312.travelingtrivia.ui.components.ChoiceChip
import io.github.huh12312.travelingtrivia.ui.components.SheetHandle
import io.github.huh12312.travelingtrivia.ui.components.SwitchRow
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.sheetColor

/** The host's way in from the lobby, which also says whether browsers can join. */
@Composable
fun InviteCard(room: RoomSnapshot, onOpen: () -> Unit) {
    val on = room.webPlay == true
    TriviaCard(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onOpen),
        padding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.invite_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (on) R.string.invite_card_on else R.string.invite_card_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        }
    }
}

/** The QR code and the link for friends who play in a browser. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InviteSheet(
    room: RoomSnapshot,
    hostInfo: HostInfo?,
    /** Lets browsers in as soon as there is an address for them, which is what the host came here for. */
    openAtOnce: Boolean,
    onRefreshAddresses: () -> Unit,
    onWebPlay: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val on = room.webPlay
    val links = playLinks(hostInfo, room.roomCode)
    LaunchedEffect(Unit) { onRefreshAddresses() }
    val open = openAtOnce && on == false && links.isNotEmpty()
    LaunchedEffect(open) { if (open) onWebPlay(true) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)), containerColor = sheetColor(), dragHandle = { SheetHandle() }) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.invite_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.invite_what), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TriviaCard(Modifier.fillMaxWidth()) {
                if (on == null) {
                    Quiet(stringResource(R.string.invite_old_server))
                    return@TriviaCard
                }
                if (links.isNotEmpty() || on) SwitchRow(stringResource(R.string.invite_switch), stringResource(R.string.invite_switch_hint), on, onWebPlay)
                if (links.isEmpty()) Quiet(stringResource(R.string.invite_no_network)) else if (on) Invitation(links)
            }
        }
    }
}

/** One code at a time: with two next to each other a camera picks either. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Invitation(links: List<PlayLink>) {
    val context = LocalContext.current
    val title = stringResource(R.string.invite_title)
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val link = links.firstOrNull { it.url == chosen } ?: links.first()
    val lan = links.filter { it.reach == PlayLink.Reach.LAN }
    if (links.size > 1) {
        ChipRow(Modifier.padding(top = 4.dp)) {
            links.forEach { each ->
                val label = when {
                    each.reach == PlayLink.Reach.TAILSCALE -> stringResource(R.string.invite_tailscale)
                    each == lan.first() -> stringResource(R.string.invite_lan)
                    else -> stringResource(R.string.invite_lan_more, lan.indexOf(each) + 1)
                }
                ChoiceChip(label, selected = each == link) { chosen = each.url }
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        QrImage(link.url, Modifier.widthIn(max = 280.dp).fillMaxWidth())
        SelectionContainer { Text(link.url, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) }
        Text(
            stringResource(
                when (link.reach) {
                    PlayLink.Reach.SERVER -> R.string.invite_reach_server
                    PlayLink.Reach.TAILSCALE -> R.string.invite_reach_tailscale
                    PlayLink.Reach.LAN -> if (link == lan.first()) R.string.invite_reach_lan else R.string.invite_reach_lan_more
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        val message = stringResource(R.string.invite_text, link.url)
        TriviaButton(stringResource(R.string.tv_browser_share), { shareText(context, message) }, Modifier.padding(top = 8.dp).fillMaxWidth(), icon = Icons.Rounded.Share)
        TriviaButton(stringResource(R.string.tv_browser_copy), { copyLink(context, title, link.url) }, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINED, icon = Icons.Rounded.ContentCopy)
    }
}

/** Dark on white whatever the scheme: many cameras do not read it the other way round. */
@Composable
private fun QrImage(text: String, modifier: Modifier = Modifier) {
    val code = remember(text) { QrCode.of(text) }
    val spoken = stringResource(R.string.invite_qr)
    Canvas(modifier.aspectRatio(1f).clip(MaterialTheme.shapes.small).semantics { contentDescription = spoken }) {
        drawRect(Color.White)
        // Whole pixels, so that no hairlines show between the squares.
        val square = (size.minDimension / code.size).toInt().coerceAtLeast(1).toFloat()
        val start = ((size.minDimension - square * code.size) / 2).toInt().toFloat()
        for (y in 0 until code.size) for (x in 0 until code.size) {
            if (code.isDark(x, y)) drawRect(Color.Black, Offset(start + x * square, start + y * square), Size(square, square))
        }
    }
}
