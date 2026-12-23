package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.ui.components.Avatar
import io.github.huh12312.travelingtrivia.ui.components.TriviaDialog

/**
 * Who this player may remove: for the host everyone else, including those who lost their connection; for others nobody.
 * Also nobody while the host is offline, when the request could not be sent.
 */
fun removablePlayers(room: RoomSnapshot): List<PlayerState> =
    if (room.solo || !room.isHost || room.you?.connected != true) emptyList() else room.players.filter { it.id != room.hostId }

/** Opens [ChoosePlayerToRemoveDialog] from a heading. Draws nothing when there is nobody to remove. */
@Composable
fun RemovePlayerButton(room: RoomSnapshot, onClick: () -> Unit) {
    if (removablePlayers(room).isEmpty()) return
    IconButton(onClick = onClick) {
        Icon(
            Icons.Rounded.PersonRemove,
            contentDescription = stringResource(R.string.remove_player),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ChoosePlayerToRemoveDialog(players: List<PlayerState>, onDismiss: () -> Unit, onChoose: (PlayerState) -> Unit) {
    TriviaDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remove_player)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                players.forEach { p ->
                    val label = stringResource(R.string.remove_player_named, p.name)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable { onChoose(p) }
                            .clearAndSetSemantics {
                                contentDescription = label
                                role = Role.Button
                                onClick { onChoose(p); true }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Avatar(p.name, p.id, size = 36.dp, dimmed = !p.connected)
                        Text(p.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ConfirmRemovePlayerDialog(player: PlayerState, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    TriviaDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remove_player_title, player.name)) },
        text = { Text(stringResource(R.string.remove_player_body)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.remove)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
