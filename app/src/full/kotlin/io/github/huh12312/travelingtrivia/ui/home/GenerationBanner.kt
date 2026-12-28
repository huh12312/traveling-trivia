package io.github.huh12312.travelingtrivia.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.game.GenerationUi
import io.github.huh12312.travelingtrivia.ui.components.attentionEdge
import io.github.huh12312.travelingtrivia.ui.components.cardColor
import io.github.huh12312.travelingtrivia.ui.theme.TileShape

/** A running or finished AI request stays reachable from Home, since it carries on when its screen is left. */
@Composable
internal fun GenerationBanner(state: GenerationUi, onOpen: () -> Unit) {
    val text = when (state) {
        GenerationUi.Idle -> return
        is GenerationUi.Running -> stringResource(R.string.home_generation_running, state.request.themeName)
        is GenerationUi.Review -> pluralStringResource(R.plurals.home_generation_ready, state.questions.size, state.questions.size)
        is GenerationUi.Failed -> stringResource(R.string.home_generation_failed)
    }
    Surface(
        onClick = onOpen,
        shape = TileShape,
        color = cardColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = attentionEdge(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
        }
    }
}
