package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.OutlinedFlag
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.game.ReviewEntry
import io.github.huh12312.travelingtrivia.ui.components.MessageBox
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold

/** Every question of the game just played: what was asked, what the player said, and the right answer. */
@Composable
fun ReviewScreen(container: AppContainer, startAt: Int?, onBack: () -> Unit) {
    val review by container.game.review.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    var flagging by rememberSaveable { mutableStateOf<Int?>(null) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = review.indexOfFirst { it.index == startAt }.coerceAtLeast(0))

    TriviaScaffold(title = stringResource(R.string.review_answers), onBack = onBack) { padding ->
        if (review.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                MessageBox(
                    title = stringResource(R.string.review_empty_title),
                    body = stringResource(R.string.review_empty_body),
                    icon = Icons.Rounded.Quiz,
                )
            }
            return@TriviaScaffold
        }
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 640.dp).fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(review, key = { it.index }) { entry ->
                    val flagged = container.game.isFlagged(entry, progress.flagged)
                    ReviewCard(entry, flagged) { if (flagged) container.game.unflag(entry) else flagging = entry.index }
                }
            }
        }
    }

    review.firstOrNull { it.index == flagging }?.let { entry ->
        FlagDialog(entry, onDismiss = { flagging = null }) { reason ->
            container.game.flag(entry, reason)
            flagging = null
        }
    }
}

@Composable
private fun ReviewCard(entry: ReviewEntry, flagged: Boolean, onToggleFlag: () -> Unit) {
    val verdict = verdictOf(entry.result)
    val word = verdictWord(verdict)
    val verdictColor = verdictColor(verdict)
    TriviaCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(verdictIcon(verdict), contentDescription = null, tint = verdictColor, modifier = Modifier.size(24.dp))
                Text(word, style = MaterialTheme.typography.titleMedium, color = verdictColor, modifier = Modifier.weight(1f))
                val points = entry.result?.points ?: 0
                if (points > 0) Text("+$points", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                stringResource(
                    R.string.review_meta,
                    if (entry.tieBreakNumber > 0) stringResource(R.string.tie_break_number, entry.tieBreakNumber) else stringResource(R.string.question_number, entry.index + 1),
                    entry.packName,
                    difficultyLabel(entry.difficulty),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(entry.prompt, style = MaterialTheme.typography.bodyLarge)
            if (verdict != Verdict.CORRECT && entry.yourAnswer != null) {
                Text(stringResource(R.string.review_you_said, entry.yourAnswer), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(stringResource(R.string.reveal_answer_is, entry.correctAnswer), style = MaterialTheme.typography.titleMedium)
            if (entry.explanation.isNotBlank()) {
                Text(entry.explanation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onToggleFlag, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(if (flagged) Icons.Rounded.Flag else Icons.Rounded.OutlinedFlag, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(if (flagged) R.string.flag_question_done else R.string.flag_question),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}
