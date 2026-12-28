package io.github.huh12312.travelingtrivia.ui.themes

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.pack.PackLink
import io.github.huh12312.travelingtrivia.core.pack.PackLinks
import io.github.huh12312.travelingtrivia.core.pack.PackText
import io.github.huh12312.travelingtrivia.core.pack.PackText.Problem.Kind
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import io.github.huh12312.travelingtrivia.data.ImportProblem
import io.github.huh12312.travelingtrivia.data.ImportedTheme
import io.github.huh12312.travelingtrivia.data.LoadedPack
import io.github.huh12312.travelingtrivia.data.PackMerge
import io.github.huh12312.travelingtrivia.data.PackOrigin
import io.github.huh12312.travelingtrivia.data.ThemeCatalog
import io.github.huh12312.travelingtrivia.data.ThemeChange
import io.github.huh12312.travelingtrivia.data.ThemeFiles
import io.github.huh12312.travelingtrivia.game.ImportOutcome
import io.github.huh12312.travelingtrivia.game.ImportUi
import io.github.huh12312.travelingtrivia.ui.components.BottomActionBar
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.LoadingBox
import io.github.huh12312.travelingtrivia.ui.components.MessageBox
import io.github.huh12312.travelingtrivia.ui.components.ReadingWidth
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaCard
import io.github.huh12312.travelingtrivia.ui.components.TriviaField
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold
import io.github.huh12312.travelingtrivia.ui.components.controlColor
import io.github.huh12312.travelingtrivia.ui.components.flushStart
import io.github.huh12312.travelingtrivia.ui.components.Outcome
import io.github.huh12312.travelingtrivia.ui.components.size
import io.github.huh12312.travelingtrivia.ui.theme.Trivia
import io.github.huh12312.travelingtrivia.ui.theme.tabular

enum class ImportFrom { LINK, FILE, TEXT }

/** More problems than this are folded away behind their number. */
private const val FEW_PROBLEMS = 3

/**
 * Adds a theme that somebody wrote: a form, then one theme to look at or a folder to choose from, then what became of it.
 * The steps are in [ImportUi], which outlives the screen; Back takes them one at a time.
 */
@Composable
fun ImportScreen(container: AppContainer, from: ImportFrom, onBack: () -> Unit) {
    val holder = container.imports
    val ui by holder.ui.collectAsStateWithLifecycle()
    val packs by container.packs.packs.collectAsStateWithLifecycle()
    val pasted by holder.text.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var link by rememberSaveable { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) holder.openFile { ThemeFiles.read(context.contentResolver, uri) }
    }
    // Every kind of file: many apps do not know what a .txt or .json is, and would show it greyed out.
    fun choose() = runCatching { picker.launch(arrayOf("*/*")) }.onFailure { Toast.makeText(context, R.string.flagged_no_app, Toast.LENGTH_LONG).show() }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (from == ImportFrom.FILE && !asked) {
            asked = true
            choose()
        }
    }

    fun stepBack() {
        if (!holder.back()) onBack()
    }
    BackHandler(enabled = ui !is ImportUi.Start && ui !is ImportUi.Finished, onBack = ::stepBack)

    TriviaScaffold(
        title = stringResource(
            when (from) {
                ImportFrom.LINK -> R.string.import_link_title
                ImportFrom.FILE -> R.string.import_file_title
                ImportFrom.TEXT -> R.string.import_text_title
            },
        ),
        onBack = ::stepBack,
        bottomBar = {
            when (val state = ui) {
                is ImportUi.Start -> MainButton(
                    stringResource(if (from == ImportFrom.FILE) R.string.import_file_choose else R.string.next),
                    enabled = when (from) {
                        ImportFrom.LINK -> link.isNotBlank()
                        ImportFrom.FILE -> true
                        ImportFrom.TEXT -> pasted.isNotBlank()
                    },
                ) {
                    focus.clearFocus()
                    when (from) {
                        ImportFrom.LINK -> holder.openLink(link)
                        ImportFrom.FILE -> choose()
                        ImportFrom.TEXT -> holder.openText()
                    }
                }
                is ImportUi.Preview -> if (state.draft.questions.isNotEmpty()) {
                    val target = targetOf(state, packs)
                    MainButton(
                        stringResource(
                            when {
                                state.saving -> R.string.offer_saving
                                target == null -> R.string.import_add
                                target.origin == PackOrigin.BUNDLED -> R.string.import_add_new
                                else -> R.string.import_replace
                            },
                        ),
                        enabled = state.name.isNotBlank() && !state.saving,
                        onClick = holder::addPreviewed,
                    )
                }
                is ImportUi.Choosing -> if (state.selected.isNotEmpty() || state.here.usable.isNotEmpty()) DownloadBar(state, holder::addSelected)
                is ImportUi.Finished -> MainButton(stringResource(R.string.done), enabled = true, onClick = onBack)
                is ImportUi.Looking, is ImportUi.Adding -> Unit
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            when (val state = ui) {
                is ImportUi.Start -> Column(
                    Modifier.widthIn(max = ReadingWidth).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (from) {
                        ImportFrom.LINK -> LinkForm(link, onLink = { link = it.take(2_000) }, onGo = { holder.openLink(link) })
                        ImportFrom.FILE -> About(stringResource(R.string.import_file_about, limit()))
                        ImportFrom.TEXT -> TextForm(pasted) { holder.text.value = it }
                    }
                    if (state.problem != null) ProblemCard(state.problem)
                    TextButton(onClick = { openGuide(context) }, modifier = Modifier.flushStart().heightIn(min = 48.dp)) { Text(stringResource(R.string.add_guide)) }
                }
                is ImportUi.Looking -> LoadingBox(
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    state.where?.let { stringResource(R.string.import_looking, it) } ?: stringResource(R.string.import_reading),
                )
                is ImportUi.Preview -> Preview(state, packs.orEmpty(), holder::rename)
                is ImportUi.Choosing -> FolderList(
                    state,
                    have = packs.orEmpty().mapNotNull { it.source }.toSet(),
                    onToggle = holder::toggle,
                    onSelect = holder::select,
                    onOpen = holder::into,
                )
                is ImportUi.Adding -> AddingView(state) { holder.back() }
                is ImportUi.Finished -> Outcomes(state.outcomes, holder::retry)
            }
        }
    }
}

/** What the theme will do to the ones already here. */
private fun targetOf(state: ImportUi.Preview, packs: List<LoadedPack>?): LoadedPack? =
    PackMerge.importTarget(packs.orEmpty(), state.draft.id, state.name, state.link)

/** "1.0 MB", the most a theme can be. Stays on one line. */
@Composable
private fun limit(): String = size(LocalContext.current, PackValidator.MAX_PACK_BYTES.toLong()).replace(' ', '\u00A0')

@Composable
private fun MainButton(text: String, enabled: Boolean, onClick: () -> Unit) = BottomActionBar {
    TriviaButton(text, onClick, Modifier.widthIn(max = 600.dp).fillMaxWidth(), enabled = enabled)
}

@Composable
private fun About(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun LinkForm(link: String, onLink: (String) -> Unit, onGo: () -> Unit) {
    val focus = LocalFocusManager.current
    val name = stringResource(R.string.import_link_label)
    About(stringResource(R.string.import_link_about, limit()))
    TriviaField(
        value = link,
        onValueChange = onLink,
        singleLine = true,
        // No label: it would hide what a link may look like until the field is tapped.
        placeholder = stringResource(R.string.import_link_placeholder),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = {
            focus.clearFocus()
            if (link.isNotBlank()) onGo()
        }),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = name },
    )
}

@Composable
private fun TextForm(text: String, onText: (String) -> Unit) {
    val context = LocalContext.current
    About(stringResource(R.string.import_text_about))
    TriviaButton(
        stringResource(R.string.import_text_paste),
        onClick = {
            val copied = clipboard(context)
            if (copied.isNullOrBlank()) Toast.makeText(context, R.string.import_text_nothing, Toast.LENGTH_LONG).show() else onText(copied)
        },
        kind = ButtonKind.TONAL,
        icon = Icons.Rounded.ContentPaste,
        minHeight = 48.dp,
    )
    TriviaField(
        value = text,
        onValueChange = onText,
        label = stringResource(R.string.import_text_label),
        minLines = 6,
        maxLines = 12,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun clipboard(context: Context): String? =
    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()

@Composable
private fun ProblemCard(problem: ImportProblem) = TriviaCard(Modifier.fillMaxWidth()) { Outcome(importProblemText(problem), good = false) }

@Composable
private fun Preview(state: ImportUi.Preview, packs: List<LoadedPack>, onName: (String) -> Unit) {
    val context = LocalContext.current
    val draft = state.draft
    var unfolded by rememberSaveable { mutableStateOf(draft.problems.size <= FEW_PROBLEMS) }
    LazyColumn(
        Modifier.widthIn(max = ReadingWidth).fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (draft.questions.isEmpty()) {
            item(key = "unusable") {
                MessageBox(stringResource(R.string.import_unusable_title), stringResource(R.string.import_unusable_body), icon = Icons.Rounded.ErrorOutline) {
                    TriviaButton(stringResource(R.string.add_guide), { openGuide(context) }, icon = Icons.AutoMirrored.Rounded.HelpOutline)
                }
            }
        } else {
            item(key = "theme") { Summary(state, packs, onName) }
        }
        if (draft.problems.isNotEmpty()) {
            item(key = "problems") {
                ProblemsHeader(draft.problems.size, someFine = draft.questions.isNotEmpty(), unfolded) { unfolded = !unfolded }
            }
            if (unfolded) items(draft.problems) { ProblemRow(it, draft.json) }
        }
    }
}

@Composable
private fun Summary(state: ImportUi.Preview, packs: List<LoadedPack>, onName: (String) -> Unit) {
    val draft = state.draft
    val target = targetOf(state, packs)
    val here = when {
        target?.origin == PackOrigin.BUNDLED -> stringResource(R.string.import_note_bundled, target.name)
        target != null -> stringResource(R.string.import_note_again)
        packs.any { it.name.trim().equals(state.name.trim(), ignoreCase = true) } -> stringResource(R.string.import_note_same_name, state.name.trim())
        else -> null
    }
    val heading = ThemeCatalog.groupOf(draft.category)?.takeIf { target?.origin != PackOrigin.BUNDLED }?.let { stringResource(R.string.import_listed_under, groupLabel(it)) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (state.problem != null) ProblemCard(state.problem)
        TriviaField(
            value = state.name,
            onValueChange = onName,
            singleLine = true,
            label = stringResource(R.string.import_name_label),
            supporting = if (state.name.isBlank()) stringResource(R.string.import_name_missing) else null,
            isError = state.name.isBlank(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        if (draft.description.isNotBlank()) Text(draft.description, style = MaterialTheme.typography.bodyLarge)
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                pluralStringResource(R.plurals.questions, draft.questions.size, draft.questions.size),
                style = MaterialTheme.typography.titleMedium.tabular(),
                modifier = Modifier.semantics { heading() },
            )
            LevelCounts(draft.questions)
        }
        listOfNotNull(here, heading).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (state.link != null) {
            Text(stringResource(R.string.import_from, PackLinks.label(PackLink.File(state.link))), style = MaterialTheme.typography.bodySmall, color = quiet)
        }
    }
}

@Composable
private fun ProblemsHeader(count: Int, someFine: Boolean, unfolded: Boolean, onFold: () -> Unit) {
    val state = stringResource(if (unfolded) R.string.themes_expanded else R.string.themes_collapsed)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(if (unfolded) R.string.themes_collapse else R.string.themes_expand), role = Role.Button, onClick = onFold)
            .semantics(mergeDescendants = true) {
                heading()
                stateDescription = state
            }
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Column(Modifier.weight(1f)) {
            Text(pluralStringResource(R.plurals.import_problems, count, count), style = MaterialTheme.typography.titleMedium)
            if (someFine) {
                Text(stringResource(R.string.import_problems_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(if (unfolded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ProblemRow(problem: PackText.Problem, json: Boolean) {
    val what = problemText(problem.kind)
    Column(Modifier.fillMaxWidth().padding(start = 36.dp).semantics(mergeDescendants = true) { }) {
        Text(stringResource(if (json) R.string.import_nth else R.string.import_line, problem.line, what), style = MaterialTheme.typography.bodyLarge)
        if (problem.prompt.isNotEmpty()) {
            Text(problem.prompt, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun problemText(kind: Kind): String = when (kind) {
    Kind.NO_QUESTION -> stringResource(R.string.import_bad_no_question)
    Kind.NO_ANSWER -> stringResource(R.string.import_bad_no_answer)
    Kind.WRONG_ANSWERS -> stringResource(R.string.import_bad_wrong_answers)
    Kind.PROMPT_LENGTH -> stringResource(R.string.import_bad_prompt, PackValidator.MIN_PROMPT, PackValidator.MAX_PROMPT)
    Kind.ANSWER_LENGTH -> stringResource(R.string.import_bad_answer, PackValidator.MAX_ANSWER)
    Kind.WRONG_ANSWER_LENGTH -> stringResource(R.string.import_bad_wrong_answer, PackValidator.MAX_ANSWER)
    Kind.WRONG_EQUALS_RIGHT -> stringResource(R.string.import_bad_same)
    Kind.REPEATED -> stringResource(R.string.import_bad_repeated)
    Kind.TOO_MANY -> stringResource(R.string.import_bad_too_many, PackValidator.MAX_QUESTIONS)
    Kind.NOT_A_THEME -> stringResource(R.string.import_bad_nothing)
}

/** Theme files with checkboxes, then the folders inside this one. */
@Composable
private fun FolderList(
    state: ImportUi.Choosing,
    /** Links that themes here came from. */
    have: Set<String>,
    onToggle: (PackLinks.Entry) -> Unit,
    onSelect: (List<PackLinks.Entry>, Boolean) -> Unit,
    onOpen: (String) -> Unit,
) {
    val here = state.here
    LazyColumn(Modifier.widthIn(max = ReadingWidth).fillMaxSize(), contentPadding = PaddingValues(vertical = 16.dp)) {
        item(key = "head") {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(PackLinks.label(here.folder), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                if (state.problem != null) ProblemCard(state.problem)
                if (here.themes.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            pluralStringResource(R.plurals.themes_selected, here.themes.size, here.themes.size),
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (here.usable.isNotEmpty()) {
                            val all = here.usable.all { it.url in state.selected }
                            TextButton(onClick = { onSelect(here.usable, !all) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(if (all) R.string.themes_select_none else R.string.themes_select_all))
                            }
                        }
                    }
                } else if (here.entries.isNotEmpty()) {
                    About(stringResource(R.string.import_folder_only_folders))
                }
            }
        }
        if (here.entries.isEmpty()) {
            item(key = "empty") {
                MessageBox(stringResource(R.string.import_folder_empty_title), stringResource(R.string.import_folder_empty_body), icon = Icons.Rounded.FolderOff)
            }
        }
        items(here.entries, key = { (if (it.folder) "folder:" else "file:") + it.name }) { entry ->
            if (entry.folder) FolderRow(entry.name) { onOpen(entry.name) } else FileRow(entry, entry.url in state.selected, usable = entry in here.usable, entry.url in have) { onToggle(entry) }
        }
    }
}

@Composable
private fun FolderRow(name: String, onOpen: () -> Unit) {
    val detail = stringResource(R.string.import_folder_open)
    ThemeRowLayout(
        title = name,
        detail = detail,
        spoken = stringResource(R.string.theme_spoken, name, detail),
        badge = { IconBadge(Icons.Rounded.Folder) },
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpen),
    ) {
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.padding(horizontal = 8.dp))
    }
}

@Composable
private fun FileRow(entry: PackLinks.Entry, selected: Boolean, usable: Boolean, have: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    val title = PackLinks.nameFrom(entry.name)
    val file = entry.bytes?.let { stringResource(R.string.import_file_detail, entry.name, size(context, it)) } ?: entry.name
    val detail = when {
        !usable -> stringResource(R.string.import_too_large, limit())
        have -> stringResource(R.string.import_file_detail, file, stringResource(R.string.import_have))
        else -> file
    }
    ThemeRowLayout(
        title = title,
        detail = detail,
        spoken = stringResource(R.string.theme_spoken, title, detail),
        badge = { IconBadge(Icons.Rounded.Description) },
        highlighted = selected,
        modifier = if (usable) {
            Modifier.clickable(role = Role.Checkbox, onClick = onToggle).semantics { toggleableState = ToggleableState(selected) }
        } else {
            Modifier.semantics { disabled() }
        },
    ) {
        Checkbox(checked = selected, onCheckedChange = null, enabled = usable, modifier = Modifier.padding(horizontal = 8.dp))
    }
}

/** What is selected, in this folder and others, and what it takes to download it. */
@Composable
private fun DownloadBar(state: ImportUi.Choosing, onAdd: () -> Unit) = BottomActionBar {
    val context = LocalContext.current
    val count = state.selected.size
    Row(
        Modifier.widthIn(max = 600.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            if (count == 0) {
                stringResource(R.string.import_pick)
            } else {
                stringResource(
                    if (state.size.atMost) R.string.import_size_at_most else R.string.import_size,
                    pluralStringResource(R.plurals.themes_selected, count, count),
                    size(context, state.size.bytes),
                )
            },
            style = MaterialTheme.typography.bodyLarge.tabular(),
            modifier = Modifier.weight(1f),
        )
        TriviaButton(stringResource(R.string.import_add_short), onAdd, icon = Icons.Rounded.Add, enabled = count > 0, minHeight = 52.dp)
    }
}

@Composable
private fun AddingView(state: ImportUi.Adding, onStop: () -> Unit) = Column(
    Modifier.widthIn(max = ReadingWidth).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    // Not a live region: TalkBack would read every step. The outcome is announced.
    Text(
        stringResource(R.string.import_adding, state.done.size + 1, state.total),
        style = MaterialTheme.typography.headlineSmall.tabular(),
        modifier = Modifier.semantics { heading() },
    )
    LinearProgressIndicator(progress = { state.done.size.toFloat() / state.total }, modifier = Modifier.fillMaxWidth(), trackColor = controlColor())
    About(state.current)
    TriviaButton(stringResource(R.string.import_stop), onStop, kind = ButtonKind.OUTLINED)
}

@Composable
private fun Outcomes(outcomes: List<ImportOutcome>, onRetry: () -> Unit) {
    val failed = outcomes.count { it.problem != null }
    LazyColumn(
        Modifier.widthIn(max = ReadingWidth).fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (failed > 0) {
            item(key = "failed") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        pluralStringResource(R.plurals.import_done_failed, failed, failed),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics {
                            heading()
                            liveRegion = LiveRegionMode.Polite
                        },
                    )
                    TriviaButton(stringResource(R.string.try_again), onRetry, kind = ButtonKind.TONAL, minHeight = 48.dp)
                }
            }
        }
        items(outcomes) { outcome ->
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { if (outcomes.size == 1) liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val good = outcome.problem == null
                Icon(
                    if (good) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = if (good) Trivia.colors.success else MaterialTheme.colorScheme.error,
                )
                Column(Modifier.weight(1f)) {
                    Text(outcome.name, style = MaterialTheme.typography.titleMedium)
                    Text(outcomeText(outcome), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun outcomeText(outcome: ImportOutcome): String {
    val text = when (val result = outcome.result) {
        null -> return outcome.problem?.let { importProblemText(it) }.orEmpty()
        is ImportedTheme.New -> pluralStringResource(R.plurals.questions, result.questions, result.questions)
        is ImportedTheme.Updated -> return changeText(result.change)
        is ImportedTheme.Joined -> return if (result.questions == 0) {
            stringResource(R.string.import_joined_nothing)
        } else {
            pluralStringResource(R.plurals.import_joined, result.questions, result.questions)
        }
    }
    return if (outcome.leftOut == 0) text else pluralStringResource(R.plurals.import_left_out, outcome.leftOut, text, outcome.leftOut)
}

/** What a new version of a theme brought, in a sentence. */
@Composable
internal fun changeText(change: ThemeChange): String {
    val parts = listOfNotNull(
        change.added.takeIf { it > 0 }?.let { stringResource(R.string.import_change_added, it) },
        change.removed.takeIf { it > 0 }?.let { stringResource(R.string.import_change_removed, it) },
        change.changed.takeIf { it > 0 }?.let { stringResource(R.string.import_change_changed, it) },
    )
    return when {
        !change.any -> stringResource(R.string.import_change_none)
        parts.isEmpty() -> stringResource(R.string.import_change_heading)
        else -> stringResource(R.string.import_change_questions, parts.joinToString(", "))
    }
}

@Composable
internal fun importProblemText(problem: ImportProblem): String = when (problem) {
    ImportProblem.NOT_A_LINK -> stringResource(R.string.import_problem_not_a_link)
    ImportProblem.NOT_SECURE -> stringResource(R.string.import_problem_not_secure)
    ImportProblem.OFFLINE -> stringResource(R.string.import_problem_offline)
    ImportProblem.NOT_FOUND -> stringResource(R.string.import_problem_not_found)
    ImportProblem.TOO_LARGE -> stringResource(R.string.import_problem_too_large, limit())
    ImportProblem.RATE_LIMITED -> stringResource(R.string.import_problem_rate_limited)
    ImportProblem.REFUSED -> stringResource(R.string.import_problem_refused)
    ImportProblem.WEB_PAGE -> stringResource(R.string.import_problem_web_page)
    ImportProblem.NOT_TEXT -> stringResource(R.string.import_problem_not_text)
    ImportProblem.NOT_A_THEME -> stringResource(R.string.import_problem_not_a_theme)
    ImportProblem.UNREADABLE -> stringResource(R.string.import_problem_unreadable)
    ImportProblem.STORAGE -> stringResource(R.string.offer_storage)
}
