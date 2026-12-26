package io.github.huh12312.travelingtrivia.ui.multiplayer

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.net.LanDiscovery
import io.github.huh12312.travelingtrivia.net.NearbyGame
import io.github.huh12312.travelingtrivia.net.nearby.BluetoothPlay
import io.github.huh12312.travelingtrivia.net.nearby.mergeGames
import io.github.huh12312.travelingtrivia.ui.components.Avatar
import io.github.huh12312.travelingtrivia.ui.components.SectionTitle
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.cardColor
import io.github.huh12312.travelingtrivia.ui.components.nameLines
import io.github.huh12312.travelingtrivia.ui.components.quietEdge
import io.github.huh12312.travelingtrivia.ui.theme.tabular

/**
 * Games being hosted on this Wi-Fi and, given [bluetooth], within Bluetooth range; one tap to join. Searching runs only while this is on screen and
 * the app is in the foreground.
 */
@Composable
fun NearbyGamesPanel(discovery: LanDiscovery, onJoin: (NearbyGame) -> Unit, modifier: Modifier = Modifier, bluetooth: BluetoothPlay? = null) {
    LifecycleResumeEffect(discovery) {
        discovery.startBrowsing()
        onPauseOrDispose { discovery.stopBrowsing() }
    }
    val wifiGames by discovery.nearby.collectAsStateWithLifecycle()
    val wifiBrowsing by discovery.browsing.collectAsStateWithLifecycle()
    val bluetoothGames = bluetooth?.guest?.games?.collectAsStateWithLifecycle()?.value.orEmpty()
    val bluetoothSearching = bluetooth?.guest?.searching?.collectAsStateWithLifecycle()?.value ?: false
    val games = mergeGames(wifiGames, bluetoothGames)
    val browsing = wifiBrowsing || bluetoothSearching

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(stringResource(if (bluetoothSearching) R.string.nearby_title_bluetooth else R.string.nearby_title), Modifier.weight(1f))
            if (browsing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        if (games.isEmpty()) {
            TriviaCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Rounded.WifiFind, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(28.dp))
                    Column {
                        Text(
                            stringResource(if (browsing) R.string.nearby_searching else R.string.nearby_unavailable),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            stringResource(if (bluetoothSearching) R.string.nearby_hint_bluetooth else R.string.nearby_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            games.forEach { game -> NearbyGameRow(game) { onJoin(game) } }
        }
        if (bluetooth != null) BluetoothSearch(bluetooth)
    }
}

@Composable
private fun NearbyGameRow(game: NearbyGame, onJoin: () -> Unit) {
    val full = game.players >= GameConfig.MAX_PLAYERS
    val status = when {
        game.bluetoothOnly -> stringResource(R.string.nearby_tap_to_join_bluetooth)
        full -> stringResource(R.string.nearby_full)
        game.inGame -> stringResource(R.string.nearby_in_game)
        else -> stringResource(R.string.nearby_tap_to_join)
    }
    val spoken = if (game.bluetoothOnly) stringResource(R.string.nearby_row_spoken_bluetooth, game.hostName, status) else stringResource(R.string.nearby_row_spoken, game.hostName, game.themes.ifBlank { "-" }, game.players, GameConfig.MAX_PLAYERS, status)
    Surface(
        onClick = onJoin,
        enabled = !full,
        shape = MaterialTheme.shapes.medium,
        color = cardColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = quietEdge(raised = true),
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).semantics(mergeDescendants = true) {
            contentDescription = spoken
            role = Role.Button
        },
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp).clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Avatar(game.hostName, game.hostName, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.nearby_host_game, game.hostName), style = MaterialTheme.typography.titleMedium, maxLines = nameLines(), overflow = TextOverflow.Ellipsis)
                if (game.themes.isNotBlank()) {
                    Text(game.themes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (game.bluetoothOnly) {
                Icon(Icons.Rounded.Bluetooth, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${game.players}/${GameConfig.MAX_PLAYERS}", style = MaterialTheme.typography.labelLarge.tabular())
            }
            if (!full) Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}
