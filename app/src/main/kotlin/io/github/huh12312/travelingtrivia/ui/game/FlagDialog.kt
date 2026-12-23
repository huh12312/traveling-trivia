package io.github.huh12312.travelingtrivia.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.data.FlagReason
import io.github.huh12312.travelingtrivia.game.ReviewEntry
import io.github.huh12312.travelingtrivia.ui.components.TriviaDialog

fun flagReasonLabel(reason: FlagReason): Int = when (reason) {
    FlagReason.WRONG_ANSWER -> R.string.flag_reason_wrong
    FlagReason.SEVERAL_RIGHT -> R.string.flag_reason_several
    FlagReason.UNCLEAR -> R.string.flag_reason_unclear
    FlagReason.OUT_OF_DATE -> R.string.flag_reason_outdated
    FlagReason.MINE_COUNTS -> R.string.flag_reason_mine
}

/** "My answer should have counted" only makes sense for something typed and turned down. */
fun flagReasonsFor(entry: ReviewEntry): List<FlagReason> = FlagReason.entries.filter {
    it != FlagReason.MINE_COUNTS || (entry.kind == QuestionKind.FILL_IN && entry.yourAnswer != null && entry.result?.correct == false)
}

/** Asks what is wrong with a question before flagging it. */
@Composable
fun FlagDialog(entry: ReviewEntry, onDismiss: () -> Unit, onFlag: (FlagReason) -> Unit) {
    var picked by rememberSaveable(entry.index) { mutableStateOf<FlagReason?>(null) }
    TriviaDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.flag_dialog_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                flagReasonsFor(entry).forEach { reason ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = reason == picked, role = Role.RadioButton) { picked = reason },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = reason == picked, onClick = null)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(flagReasonLabel(reason)), style = MaterialTheme.typography.bodyLarge)
                            if (reason == FlagReason.MINE_COUNTS) {
                                Text(stringResource(R.string.typed_reveal_yours, entry.yourAnswer.orEmpty()), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Text(
                    stringResource(R.string.flag_dialog_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { picked?.let(onFlag) }, enabled = picked != null) { Text(stringResource(R.string.flag_question)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
