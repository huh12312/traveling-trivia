package io.github.huh12312.travelingtrivia.ui.settings

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.flushStart
import io.github.huh12312.travelingtrivia.update.Release
import io.github.huh12312.travelingtrivia.update.UpdateProblem
import io.github.huh12312.travelingtrivia.update.UpdateState
import io.github.huh12312.travelingtrivia.voice.VoicePack

/** Getting the voice pack, and looking after it once it is there. Its voices are in the picker, with the others. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BetterVoiceCard(pack: VoicePack, inUse: Boolean, onUse: () -> Unit) {
    val updater = pack.updater
    val state by updater.state.collectAsStateWithLifecycle()
    val installed by pack.version.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    TriviaCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.better_voice_title), style = MaterialTheme.typography.titleMedium)
            val version = installed
            if (version == null) {
                Text(stringResource(R.string.better_voice_about), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.better_voice_app), style = MaterialTheme.typography.bodyMedium, color = muted)
            } else {
                Text(stringResource(R.string.better_voice_installed, version), style = MaterialTheme.typography.bodyLarge)
                if (!inUse) TriviaButton(stringResource(R.string.better_voice_use), onUse, kind = ButtonKind.TONAL, minHeight = 48.dp)
            }

            when (val s = state) {
                UpdateState.Idle -> Unit
                is UpdateState.Checking -> Busy(stringResource(R.string.better_voice_checking))
                UpdateState.UpToDate -> if (version != null) Outcome(stringResource(R.string.better_voice_up_to_date), good = true)
                is UpdateState.CheckFailed -> Outcome(stringResource(voiceProblemText(s.problem)), good = false)
                is UpdateState.Available -> {
                    Found(s.release, version != null)
                    s.problem?.let { Outcome(stringResource(voiceProblemText(it)), good = false) }
                    if (s.problem == null || canRetry(s.problem)) {
                        if (pack.onMeteredNetwork()) {
                            Text(stringResource(R.string.better_voice_metered, size(context, s.release.apkSize)), style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(stringResource(R.string.update_first_time), style = MaterialTheme.typography.bodySmall, color = muted)
                        TriviaButton(stringResource(R.string.update_download_install), updater::update, Modifier.fillMaxWidth(), kind = ButtonKind.TONAL)
                    }
                }
                is UpdateState.Downloading -> DownloadProgress(s, updater::cancel)
                is UpdateState.Preparing -> {
                    Busy(stringResource(R.string.update_preparing))
                    CancelButton(R.string.cancel, updater::cancel)
                }
                is UpdateState.Ready -> {
                    Found(s.release, version != null)
                    s.problem?.let { Outcome(stringResource(voiceProblemText(it)), good = false) }
                        ?: Outcome(stringResource(R.string.update_ready), good = true)
                    TriviaButton(stringResource(R.string.update_install), updater::update, Modifier.fillMaxWidth(), kind = ButtonKind.TONAL)
                }
                is UpdateState.Installing -> {
                    Busy(stringResource(R.string.update_installing))
                    CancelButton(R.string.update_stop_waiting, updater::cancel)
                }
            }

            val resting = when (state) {
                UpdateState.Idle, UpdateState.UpToDate, is UpdateState.CheckFailed -> true
                is UpdateState.Available, is UpdateState.Ready -> version != null
                else -> false
            }
            if (version == null) {
                if (resting) {
                    val again = state is UpdateState.CheckFailed
                    TriviaButton(stringResource(if (again) R.string.try_again else R.string.better_voice_get), updater::check, Modifier.fillMaxWidth(), kind = ButtonKind.TONAL)
                }
            } else if (resting) {
                FlowRow(Modifier.flushStart()) {
                    TextButton(onClick = updater::check, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.better_voice_check)) }
                    TextButton(onClick = { remove(context) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.better_voice_remove)) }
                }
            }
        }
    }
}

@Composable
private fun Found(release: Release, update: Boolean) {
    val context = LocalContext.current
    Text(
        stringResource(if (update) R.string.better_voice_update else R.string.better_voice_found, release.version, size(context, release.apkSize)),
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun CancelButton(@StringRes label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.flushStart().heightIn(min = 48.dp)) { Text(stringResource(label)) }
}

/** Android asks whether to uninstall it. What came of that is seen when this screen is back. */
private fun remove(context: Context) {
    runCatching { context.startActivity(Intent(Intent.ACTION_DELETE, "package:${VoicePack.PACKAGE}".toUri())) }
}

/** Where the words for the app's own update would be wrong. */
@StringRes
private fun voiceProblemText(problem: UpdateProblem): Int = when (problem) {
    UpdateProblem.NO_RELEASES, UpdateProblem.NO_APK -> R.string.better_voice_problem_none
    UpdateProblem.NOT_OUR_APP -> R.string.better_voice_problem_not_ours
    UpdateProblem.NOT_NEWER -> R.string.better_voice_problem_not_newer
    UpdateProblem.OTHER_SIGNER -> R.string.better_voice_problem_signer
    UpdateProblem.INSTALL_CANCELLED -> R.string.better_voice_problem_cancelled
    UpdateProblem.INSTALL_CONFLICT -> R.string.better_voice_problem_conflict
    UpdateProblem.INSTALL_INCOMPATIBLE -> R.string.better_voice_problem_incompatible
    else -> problemText(problem)
}
