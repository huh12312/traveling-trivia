package io.github.huh12312.travelingtrivia.ui.multiplayer

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.ui.components.SwitchRow
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.settings.VoiceProblemNote
import io.github.huh12312.travelingtrivia.voice.VoiceProblem

/** The host's switch in the lobby for reading the questions aloud, and what is in the way if it cannot be done. */
@Composable
fun HostVoiceCard(on: Boolean, problem: VoiceProblem?, onChange: (Boolean) -> Unit) {
    TriviaCard(Modifier.fillMaxWidth()) {
        SwitchRow(stringResource(R.string.read_aloud_title), stringResource(R.string.read_aloud_hint), on, onChange)
        if (on && problem != null) VoiceProblemNote(problem)
    }
}
