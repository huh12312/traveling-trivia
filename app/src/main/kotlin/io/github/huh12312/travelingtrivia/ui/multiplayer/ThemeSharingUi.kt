package io.github.huh12312.travelingtrivia.ui.multiplayer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.share.SharedTheme
import io.github.huh12312.travelingtrivia.core.share.ThemeSharing
import io.github.huh12312.travelingtrivia.game.ThemeOffer
import io.github.huh12312.travelingtrivia.ui.components.SwitchRow
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.theme.ButtonShape

/** "20 questions", or "5 added questions" for what the host put into a theme that everyone has. */
@Composable
private fun countText(theme: SharedTheme): String =
    pluralStringResource(if (theme.added) R.plurals.added_questions else R.plurals.questions, theme.questionCount, theme.questionCount)

/**
 * The host's switch in the lobby, with what it shares underneath. Only shown when the game has something to share.
 *
 * @param shared what the room says it is passing on; null if the room server cannot
 * @param own how many of the chosen themes could be shared
 */
@Composable
fun HostSharingCard(enabled: Boolean, shared: List<SharedTheme>?, own: Int, onChange: (Boolean) -> Unit) {
    TriviaCard(Modifier.fillMaxWidth()) {
        SwitchRow(stringResource(R.string.share_themes_title), stringResource(R.string.share_themes_hint), enabled, onChange)
        if (!enabled) return@TriviaCard
        val (ready, tooLarge) = shared.orEmpty().partition { it.available }
        val sharing = ready.map { stringResource(R.string.theme_with_count, it.name, countText(it)) }
        val lines = listOfNotNull(
            if (shared == null) stringResource(R.string.share_themes_old_server) else null,
            if (sharing.isNotEmpty()) stringResource(R.string.share_themes_list, sharing.joinToString(", ")) else null,
            if (tooLarge.isNotEmpty()) stringResource(R.string.share_themes_too_large, tooLarge.joinToString(", ") { it.name }) else null,
            if (own > ThemeSharing.MAX_THEMES) stringResource(R.string.share_themes_too_many, ThemeSharing.MAX_THEMES) else null,
        )
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)) }
    }
}

/** For a guest, in the lobby and on the final results: the host's themes, each with a button to keep it. */
@Composable
fun ThemeOffersCard(hostName: String, offers: List<ThemeOffer>, onSave: (ids: List<String>) -> Unit) {
    TriviaCard(Modifier.fillMaxWidth()) {
        val savable = offers.filter { it.canSave }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.offer_title, hostName),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (savable.size > 1) {
                TextButton(onClick = { onSave(savable.map { it.theme.id }) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.offer_save_all))
                }
            }
        }
        if (savable.isNotEmpty()) {
            Text(stringResource(R.string.offer_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        offers.forEach { offer -> OfferRow(offer) { onSave(listOf(offer.theme.id)) } }
    }
}

@Composable
private fun OfferRow(offer: ThemeOffer, onSave: () -> Unit) {
    val name = offer.theme.name
    val status = offer.status
    val failed = status is ThemeOffer.Status.Failed
    val button: @Composable () -> Unit = {
        if (offer.canSave) {
            val spoken = stringResource(if (failed) R.string.offer_retry_named else R.string.offer_save_named, name)
            FilledTonalButton(onClick = onSave, shape = ButtonShape, border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary), modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = spoken }) {
                Text(stringResource(if (failed) R.string.offer_retry else R.string.offer_save))
            }
        }
    }
    val text: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (status == ThemeOffer.Status.Saved || status == ThemeOffer.Status.Have) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
                Text(
                    statusText(offer),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    // At very large font sizes the button would leave the name no room beside it.
    if (LocalDensity.current.fontScale > 1.5f) {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            text(Modifier.fillMaxWidth())
            button()
        }
    } else {
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            text(Modifier.weight(1f))
            button()
        }
    }
}

@Composable
private fun statusText(offer: ThemeOffer): String = when (val status = offer.status) {
    ThemeOffer.Status.New -> countText(offer.theme)
    is ThemeOffer.Status.More -> {
        val count = status.count
        if (count == null) stringResource(R.string.offer_more_unknown) else pluralStringResource(R.plurals.new_questions, count, count)
    }
    ThemeOffer.Status.Saving -> stringResource(R.string.offer_saving)
    ThemeOffer.Status.Saved -> stringResource(R.string.offer_saved)
    ThemeOffer.Status.Have -> stringResource(R.string.offer_have)
    ThemeOffer.Status.TooLarge -> stringResource(R.string.offer_too_large)
    is ThemeOffer.Status.Failed -> stringResource(
        when (status.problem) {
            ThemeOffer.Problem.NO_ANSWER -> R.string.offer_failed
            ThemeOffer.Problem.TOO_SOON -> R.string.offer_too_soon
            ThemeOffer.Problem.UNUSABLE -> R.string.offer_unusable
            ThemeOffer.Problem.STORAGE -> R.string.offer_storage
        },
    )
}

/** What to say during a game, when nothing can be saved yet. Null if there is nothing to look forward to. */
@Composable
fun sharingNote(hostName: String, offers: List<ThemeOffer>): String? {
    val later = offers.filter { it.canSave }
    return when (later.size) {
        0 -> null
        1 -> stringResource(R.string.offer_after_game, hostName, later.single().theme.name)
        else -> pluralStringResource(R.plurals.offer_after_game_several, later.size, later.size, hostName)
    }
}
