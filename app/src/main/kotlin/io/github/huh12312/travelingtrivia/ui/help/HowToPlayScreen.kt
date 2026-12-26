package io.github.huh12312.travelingtrivia.ui.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.engine.Pacing
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.score.Scoring
import io.github.huh12312.travelingtrivia.ui.components.ReadingWidth
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold
import io.github.huh12312.travelingtrivia.ui.game.difficultyLabel
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType

/** The rules on one page. Every number comes from the engine's own constants, so this page cannot go stale. */
@Composable
fun HowToPlayScreen(onBack: () -> Unit) {
    TriviaScaffold(title = stringResource(R.string.how_title), onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = ReadingWidth).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Section(stringResource(R.string.how_basics_title)) {
                    Body(stringResource(R.string.how_basics_body))
                }
                Section(stringResource(R.string.how_points_title)) {
                    Body(stringResource(R.string.how_points_body))
                    Difficulty.entries.forEach { level ->
                        val points = Scoring.basePoints(level)
                        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }) {
                            Text(difficultyLabel(level), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(pluralStringResource(R.plurals.points, points, points), style = TriviaType.scoreRow)
                        }
                    }
                    Body(stringResource(R.string.how_speed_body, Scoring.MAX_SPEED_BONUS_PERCENT))
                    Body(
                        stringResource(
                            R.string.how_streak_body,
                            Scoring.STREAK_STEP_PERCENT,
                            Scoring.MAX_STREAK_BONUS_PERCENT,
                        ),
                    )
                }
                Section(stringResource(R.string.how_typed_title)) {
                    Body(stringResource(R.string.how_typed_body, Pacing.FILL_IN_TIME_PERCENT - 100))
                }
                Section(stringResource(R.string.how_friends_title)) {
                    Body(stringResource(R.string.how_friends_body, GameConfig.MAX_PLAYERS))
                    Body(stringResource(R.string.how_friends_browser))
                    Body(stringResource(R.string.how_friends_bluetooth))
                }
                Section(stringResource(R.string.how_tie_title)) {
                    Body(stringResource(R.string.how_tie_body, GameConfig.MAX_TIE_BREAKS))
                }
                Section(stringResource(R.string.how_flag_title)) {
                    Body(stringResource(R.string.how_flag_body))
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    TriviaCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge)
