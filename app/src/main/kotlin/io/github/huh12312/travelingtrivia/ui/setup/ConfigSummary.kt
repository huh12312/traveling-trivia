package io.github.huh12312.travelingtrivia.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.AnswerMode
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.ui.game.difficultyLabel

@Composable
fun answerModeLabel(mode: AnswerMode): String = stringResource(
    when (mode) {
        AnswerMode.MULTIPLE_CHOICE -> R.string.mode_multiple_choice
        AnswerMode.FILL_IN -> R.string.mode_fill_in
        AnswerMode.MIXED -> R.string.mode_mixed
    },
)

@Composable
fun timerLabel(seconds: Int): String =
    if (seconds <= 0) stringResource(R.string.timer_none) else pluralStringResource(R.plurals.seconds, seconds, seconds)

@Composable
fun difficultiesLabel(difficulties: Set<Difficulty>): String =
    if (difficulties.size == Difficulty.entries.size) {
        stringResource(R.string.difficulty_all)
    } else {
        difficulties.sortedBy { it.ordinal }.map { difficultyLabel(it) }.joinToString(", ")
    }

/** The game's settings as a short list. Shown on the setup screen and kept visible in the lobby. */
@Composable
fun ConfigSummary(
    config: GameConfig,
    themeNames: List<String>,
    multiplayer: Boolean,
    modifier: Modifier = Modifier,
    /** When the selection holds fewer questions than asked for, the number the game will really have. */
    actualQuestions: Int? = null,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (themeNames.isNotEmpty()) SummaryRow(Icons.Rounded.Category, stringResource(R.string.summary_themes), themeNames.joinToString(", "))
        val count = actualQuestions ?: config.questionCount
        SummaryRow(Icons.Rounded.Numbers, stringResource(R.string.summary_questions), pluralStringResource(R.plurals.questions, count, count))
        SummaryRow(Icons.Rounded.SignalCellularAlt, stringResource(R.string.summary_difficulty), difficultiesLabel(config.difficulties))
        SummaryRow(Icons.Rounded.QuestionAnswer, stringResource(R.string.summary_answers), answerModeLabel(config.answerMode))
        SummaryRow(Icons.Rounded.Timer, stringResource(R.string.summary_timer), timerLabel(config.secondsPerQuestion))
        if (multiplayer) {
            SummaryRow(
                Icons.Rounded.FastForward,
                stringResource(R.string.summary_advance),
                if (config.autoAdvanceSeconds <= 0) {
                    stringResource(R.string.advance_host)
                } else {
                    pluralStringResource(R.plurals.advance_auto, config.autoAdvanceSeconds, config.autoAdvanceSeconds)
                },
            )
            SummaryRow(Icons.Rounded.Balance, stringResource(R.string.summary_tie_break), stringResource(if (config.tieBreak) R.string.setting_on else R.string.setting_off))
        }
    }
}

@Composable
private fun SummaryRow(icon: ImageVector, label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
