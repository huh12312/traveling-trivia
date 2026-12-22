package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.game.Award
import io.github.huh12312.travelingtrivia.game.AwardKind
import io.github.huh12312.travelingtrivia.game.ReviewEntry
import io.github.huh12312.travelingtrivia.ui.components.Avatar
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType

/** One row per award: what it is for, who won it (shared when level) and the winning number. */
@Composable
fun AwardsList(awards: List<Award>, youId: String, modifier: Modifier = Modifier) {
    if (awards.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.awards_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        awards.forEach { award ->
            val (icon, title) = when (award.kind) {
                AwardKind.MOST_CORRECT -> Icons.Rounded.TaskAlt to stringResource(R.string.award_most_correct)
                AwardKind.FASTEST -> Icons.Rounded.Bolt to stringResource(R.string.award_fastest)
                AwardKind.LONGEST_STREAK -> Icons.Rounded.Whatshot to stringResource(R.string.award_streak)
            }
            val value = when (award.kind) {
                AwardKind.MOST_CORRECT -> stringResource(R.string.award_most_correct_value, award.value)
                AwardKind.FASTEST -> stringResource(R.string.award_fastest_value, award.value / 10f)
                AwardKind.LONGEST_STREAK -> stringResource(R.string.streak_in_a_row, award.value)
            }
            val names = playerNames(award.winners.map { if (it.id == youId) stringResource(R.string.player_you, it.name) else it.name })
            val spoken = stringResource(R.string.award_spoken, title, names, value)
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
            ) {
                Row(
                    Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text("$title · $value", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(names, style = TriviaType.scoreRow, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    award.winners.take(2).forEach { Avatar(it.name, it.id, size = 32.dp) }
                }
            }
        }
    }
}

/** Solo results: every question as a numbered chip with how it went; tapping one opens it in the review. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuestionStrip(log: List<ReviewEntry>, onOpen: (index: Int) -> Unit, modifier: Modifier = Modifier) {
    if (log.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.strip_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            log.forEach { entry ->
                val verdict = verdictOf(entry.result)
                val spoken = stringResource(R.string.strip_spoken, entry.index + 1, verdictWord(verdict))
                Surface(
                    onClick = { onOpen(entry.index) },
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.5.dp, verdictColor(verdict)),
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        contentDescription = spoken
                        role = Role.Button
                    },
                ) {
                    Column(
                        Modifier.widthIn(min = 48.dp).heightIn(min = 52.dp).padding(vertical = 4.dp, horizontal = 6.dp).clearAndSetSemantics { },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text((entry.index + 1).toString(), style = TriviaType.scoreNumber)
                        Icon(verdictIcon(verdict), contentDescription = null, tint = verdictColor(verdict), modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
