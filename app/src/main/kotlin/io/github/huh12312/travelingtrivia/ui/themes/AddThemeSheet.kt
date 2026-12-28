package io.github.huh12312.travelingtrivia.ui.themes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.ui.components.TriviaSheet
import io.github.huh12312.travelingtrivia.ui.components.controlColor
import io.github.huh12312.travelingtrivia.ui.components.openOutside
import io.github.huh12312.travelingtrivia.ui.components.quietEdge

private const val GUIDE = "https://github.com/huh12312/traveling-trivia/blob/main/docs/MAKE_A_THEME.md"

internal fun openGuide(context: Context) = openOutside(context, Intent(Intent.ACTION_VIEW, GUIDE.toUri()))

/**
 * Puts the guide's instructions for an AI chat on the clipboard. ThemePromptTest keeps the copy in the app the same as the
 * guide's.
 */
private fun copyPrompt(context: Context) {
    val prompt = context.resources.openRawResource(R.raw.theme_prompt).use { it.readBytes().decodeToString() }
    context.getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.add_prompt_label), prompt))
}

/**
 * The sheet stays open after it: the reply goes in with "Paste text". The row itself says that it worked, because Android
 * draws its own clipboard notice over the place where a toast would be.
 */
@Composable
private fun PromptChoice() {
    val context = LocalContext.current
    var copied by rememberSaveable { mutableStateOf(false) }
    Choice(
        stringResource(R.string.add_prompt),
        stringResource(if (copied) R.string.add_prompt_copied else R.string.add_prompt_hint),
        if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        copyPrompt(context)
        copied = true
    }
}

/** Behind the "+": every way to get another theme. */
@Composable
internal fun AddThemeSheet(onDismiss: () -> Unit, onCreate: () -> Unit, onImport: (ImportFrom) -> Unit) {
    val context = LocalContext.current
    TriviaSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp).padding(bottom = 24.dp)) {
            Text(
                stringResource(R.string.theme_add),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).semantics { heading() },
            )
            Choice(stringResource(R.string.theme_create), stringResource(R.string.theme_create_hint), Icons.Rounded.AutoAwesome, onClick = onCreate)
            Choice(stringResource(R.string.add_link), stringResource(R.string.add_link_hint), Icons.Rounded.Link) { onImport(ImportFrom.LINK) }
            Choice(stringResource(R.string.add_file), stringResource(R.string.add_file_hint), Icons.Rounded.Description) { onImport(ImportFrom.FILE) }
            PromptChoice()
            Choice(stringResource(R.string.add_text), stringResource(R.string.add_text_hint), Icons.Rounded.ContentPaste) { onImport(ImportFrom.TEXT) }
            Choice(stringResource(R.string.add_guide), stringResource(R.string.add_guide_hint), Icons.AutoMirrored.Rounded.HelpOutline, outside = true) { openGuide(context) }
        }
    }
}

@Composable
private fun Choice(
    title: String,
    hint: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    /** It leaves the app. */
    outside: Boolean = false,
    onClick: () -> Unit,
) = ThemeRowLayout(
    title = title,
    detail = hint,
    spoken = stringResource(R.string.theme_spoken, title, hint),
    badge = { IconBadge(icon) },
    modifier = modifier.clickable(role = Role.Button, onClick = onClick),
) {
    if (outside) Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.padding(horizontal = 8.dp).size(20.dp))
}

/** What a row has in place of a theme's badge when it is not a theme. */
@Composable
internal fun IconBadge(icon: ImageVector) {
    Box(
        Modifier.size(40.dp).clip(MaterialTheme.shapes.small).background(controlColor()).border(quietEdge(raised = true), MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}
