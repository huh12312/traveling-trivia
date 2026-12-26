package io.github.huh12312.travelingtrivia.ui.settings

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import android.widget.Toast
import androidx.annotation.StringRes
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.SwitchRow
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.attentionEdge
import io.github.huh12312.travelingtrivia.ui.components.cardColor
import io.github.huh12312.travelingtrivia.ui.components.flushStart
import io.github.huh12312.travelingtrivia.ui.theme.TileShape
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.update.Release
import io.github.huh12312.travelingtrivia.update.UpdateProblem
import io.github.huh12312.travelingtrivia.update.UpdateSource
import io.github.huh12312.travelingtrivia.update.UpdateState
import kotlinx.coroutines.launch

/** The installed version, the check, and whatever came of it. The work itself lives in the app-wide updater. */
@Composable
internal fun UpdatesSection(container: AppContainer, automatic: Boolean) {
    val updater = container.updater
    val state by updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    TriviaCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.update_installed, container.installedVersion), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (val s = state) {
                UpdateState.Idle -> CheckButton(updater::check)
                is UpdateState.Checking -> Busy(stringResource(R.string.update_checking))
                UpdateState.UpToDate -> {
                    Outcome(stringResource(R.string.update_up_to_date), good = true)
                    CheckButton(updater::check)
                }
                is UpdateState.CheckFailed -> {
                    Outcome(stringResource(problemText(s.problem)), good = false)
                    CheckButton(updater::check, R.string.try_again)
                }
                is UpdateState.Available -> {
                    ReleaseSummary(s.release)
                    s.problem?.let { Outcome(stringResource(problemText(it)), good = false) }
                    if (s.problem == null || canRetry(s.problem)) {
                        BeforeInstalling()
                        TriviaButton(stringResource(R.string.update_download_install), updater::update, Modifier.fillMaxWidth())
                    }
                    CheckAgain(updater::check)
                }
                is UpdateState.Downloading -> {
                    ReleaseSummary(s.release)
                    DownloadProgress(s, updater::cancel)
                }
                is UpdateState.Preparing -> {
                    ReleaseSummary(s.release)
                    Busy(stringResource(R.string.update_preparing))
                    TextButton(onClick = updater::cancel, modifier = Modifier.flushStart().heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
                }
                is UpdateState.Ready -> {
                    ReleaseSummary(s.release)
                    s.problem?.let { Outcome(stringResource(problemText(it)), good = false) }
                        ?: Outcome(stringResource(R.string.update_ready), good = true)
                    BeforeInstalling()
                    TriviaButton(stringResource(R.string.update_install), updater::update, Modifier.fillMaxWidth())
                    CheckAgain(updater::check)
                }
                is UpdateState.Installing -> {
                    ReleaseSummary(s.release)
                    Busy(stringResource(R.string.update_installing))
                    TextButton(onClick = updater::cancel, modifier = Modifier.flushStart().heightIn(min = 48.dp)) { Text(stringResource(R.string.update_stop_waiting)) }
                }
            }
            TriviaButton(
                stringResource(R.string.update_release_page),
                onClick = { openPage(context, state.release?.pageUrl ?: UpdateSource.RELEASE_PAGE) },
                modifier = Modifier.fillMaxWidth(),
                kind = ButtonKind.OUTLINED,
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                minHeight = 48.dp,
            )
            SwitchRow(stringResource(R.string.update_auto), stringResource(R.string.update_auto_hint), automatic) { on ->
                container.scope.launch { container.settings.setAutomaticUpdateCheck(on) }
            }
        }
    }
}

/** At the top of Settings while a newer version is known. */
@Composable
internal fun UpdateBanner(version: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = TileShape,
        color = cardColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = attentionEdge(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Text(stringResource(R.string.update_banner, version), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CheckButton(onClick: () -> Unit, @StringRes label: Int = R.string.update_check) {
    TriviaButton(stringResource(label), onClick, kind = ButtonKind.TONAL, minHeight = 48.dp)
}

@Composable
internal fun DownloadProgress(state: UpdateState.Downloading, onCancel: () -> Unit) {
    val context = LocalContext.current
    // Not a live region: TalkBack would read every step.
    Text(
        stringResource(R.string.update_downloading, size(context, state.received), size(context, state.release.apkSize)),
        style = MaterialTheme.typography.bodyMedium,
    )
    LinearProgressIndicator(progress = { (state.received.toFloat() / state.release.apkSize).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    TextButton(onClick = onCancel, modifier = Modifier.flushStart().heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
}

@Composable
private fun CheckAgain(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.flushStart().heightIn(min = 48.dp)) { Text(stringResource(R.string.update_check)) }
}

@Composable
private fun ReleaseSummary(release: Release) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.update_available, release.version), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.update_size, size(context, release.apkSize)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (release.notes.isNotEmpty()) {
            Text(stringResource(R.string.update_notes), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
            Text(release.notes, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun BeforeInstalling() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.update_closes), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.update_first_time), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Busy(text: String) {
    Row(
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun Outcome(text: String, good: Boolean) {
    Row(
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            if (good) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
            contentDescription = null,
            tint = if (good) Trivia.colors.success else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Trying again cannot change who signed the installed app, or which release is the newest. */
internal fun canRetry(problem: UpdateProblem) = problem != UpdateProblem.OTHER_SIGNER && problem != UpdateProblem.NOT_NEWER

internal fun size(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

private fun openPage(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
        .onFailure { Toast.makeText(context, R.string.update_no_browser, Toast.LENGTH_LONG).show() }
}

@StringRes
internal fun problemText(problem: UpdateProblem): Int = when (problem) {
    UpdateProblem.OFFLINE -> R.string.update_problem_offline
    UpdateProblem.TIMEOUT -> R.string.update_problem_timeout
    UpdateProblem.CONNECTION_LOST -> R.string.update_problem_connection
    UpdateProblem.RATE_LIMITED -> R.string.update_problem_rate_limited
    UpdateProblem.SERVER -> R.string.update_problem_server
    UpdateProblem.NO_RELEASES -> R.string.update_problem_no_releases
    UpdateProblem.BAD_ANSWER -> R.string.update_problem_bad_answer
    UpdateProblem.NO_APK -> R.string.update_problem_no_apk
    UpdateProblem.UNTRUSTED_ADDRESS -> R.string.update_problem_untrusted
    UpdateProblem.DAMAGED -> R.string.update_problem_damaged
    UpdateProblem.STORAGE -> R.string.update_problem_storage
    UpdateProblem.NOT_OUR_APP -> R.string.update_problem_not_ours
    UpdateProblem.NOT_NEWER -> R.string.update_problem_not_newer
    UpdateProblem.OTHER_SIGNER -> R.string.update_problem_other_signer
    UpdateProblem.INSTALL_CANCELLED -> R.string.update_problem_cancelled
    UpdateProblem.INSTALL_BLOCKED -> R.string.update_problem_blocked
    UpdateProblem.INSTALL_CONFLICT -> R.string.update_problem_conflict
    UpdateProblem.INSTALL_INCOMPATIBLE -> R.string.update_problem_incompatible
    UpdateProblem.INSTALL_INVALID -> R.string.update_problem_invalid
    UpdateProblem.INSTALL_UNVERIFIED -> R.string.update_problem_unverified
    UpdateProblem.INSTALL_FAILED -> R.string.update_problem_install_failed
}
