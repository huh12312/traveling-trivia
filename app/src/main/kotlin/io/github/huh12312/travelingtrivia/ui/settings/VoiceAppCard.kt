package io.github.huh12312.travelingtrivia.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard

/** What the better voice is, or that it is here. [actions]: the way to get it or look after it, which depends on the edition. */
@Composable
internal fun VoiceAppCard(version: String?, inUse: Boolean, onUse: () -> Unit, actions: @Composable ColumnScope.() -> Unit) {
    TriviaCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.better_voice_title), style = MaterialTheme.typography.titleMedium)
            if (version == null) {
                Text(stringResource(R.string.better_voice_about), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.better_voice_app), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(stringResource(R.string.better_voice_installed, version), style = MaterialTheme.typography.bodyLarge)
                if (!inUse) TriviaButton(stringResource(R.string.better_voice_use), onUse, kind = ButtonKind.TONAL, minHeight = 48.dp)
            }
            actions()
        }
    }
}
