package io.github.huh12312.travelingtrivia.ui.help

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.OutlinedFlag
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.data.FlagReport
import io.github.huh12312.travelingtrivia.data.FlaggedQuestion
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.MessageBox
import io.github.huh12312.travelingtrivia.ui.components.ReadingWidth
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold
import io.github.huh12312.travelingtrivia.ui.components.flushStart
import io.github.huh12312.travelingtrivia.ui.game.flagReasonLabel

private fun labels(res: Resources) = FlagReport.Labels(
    title = res.getString(R.string.report_title),
    questionId = res.getString(R.string.report_id),
    reason = res.getString(R.string.report_reason),
    typed = res.getString(R.string.report_typed),
    unknownReason = res.getString(R.string.flag_reason_unknown),
    stats = { seen, correct -> res.getString(R.string.flagged_stats, seen, correct) },
    allStats = res.getString(R.string.report_all_stats),
    more = { count -> res.getQuantityString(R.plurals.report_more, count, count) },
    reasonName = { res.getString(flagReasonLabel(it)) },
)

/** Every question flagged on this device, with two ways to pass them on. Both only open something for the player to send. */
@Composable
fun FlaggedScreen(container: AppContainer, onBack: () -> Unit) {
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val packs by container.packs.packs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val flagged = remember(progress, packs) { FlagReport.collect(progress, packs.orEmpty().map { it.pack }) }
    val report = remember(resources) { FlagReport(labels(resources)) }

    TriviaScaffold(title = stringResource(R.string.flagged_title), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            if (flagged.isEmpty()) {
                MessageBox(
                    title = stringResource(R.string.flagged_empty_title),
                    body = stringResource(R.string.flagged_empty_body),
                    icon = Icons.Rounded.OutlinedFlag,
                    modifier = Modifier.widthIn(max = 480.dp).align(Alignment.Center).verticalScroll(rememberScrollState()),
                )
                return@Box
            }
            LazyColumn(
                Modifier.widthIn(max = ReadingWidth).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "actions") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            pluralStringResource(R.plurals.flagged_intro, flagged.size, flagged.size),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TriviaButton(
                            stringResource(R.string.flagged_share),
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_SUBJECT, resources.getString(R.string.report_title))
                                    .putExtra(Intent.EXTRA_TEXT, report.text(flagged, progress.stats))
                                open(context, Intent.createChooser(send, null))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.Share,
                        )
                        TriviaButton(
                            stringResource(R.string.flagged_issue),
                            onClick = { open(context, Intent(Intent.ACTION_VIEW, report.issueUrl(flagged).toUri())) },
                            modifier = Modifier.fillMaxWidth(),
                            kind = ButtonKind.OUTLINED,
                            icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        )
                        Text(
                            stringResource(R.string.flagged_privacy),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(flagged, key = { it.key }) { q ->
                    FlaggedCard(q, Modifier.animateItem()) { container.progress.unflag(setOf(q.key)) }
                }
            }
        }
    }
}

private fun open(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, R.string.flagged_no_app, Toast.LENGTH_LONG).show() }
}

@Composable
private fun FlaggedCard(q: FlaggedQuestion, modifier: Modifier = Modifier, onUnflag: () -> Unit) {
    TriviaCard(modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(q.packName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(q.prompt, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(q.reason?.let(::flagReasonLabel) ?: R.string.flag_reason_unknown),
                style = MaterialTheme.typography.titleMedium,
            )
            if (!q.typed.isNullOrBlank()) Text(stringResource(R.string.typed_reveal_yours, q.typed), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.flagged_stats, q.stats.seen, q.stats.correct),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onUnflag, modifier = Modifier.flushStart().heightIn(min = 48.dp)) { Text(stringResource(R.string.flagged_remove)) }
        }
    }
}
