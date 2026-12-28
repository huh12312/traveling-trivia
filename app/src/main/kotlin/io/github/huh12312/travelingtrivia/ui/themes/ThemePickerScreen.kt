package io.github.huh12312.travelingtrivia.ui.themes

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OutlinedFlag
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.appContainer
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.pack.PackLink
import io.github.huh12312.travelingtrivia.core.pack.PackLinks
import io.github.huh12312.travelingtrivia.core.pack.PackText
import io.github.huh12312.travelingtrivia.data.LoadedPack
import io.github.huh12312.travelingtrivia.data.PackOrigin
import io.github.huh12312.travelingtrivia.data.ThemeCatalog
import io.github.huh12312.travelingtrivia.data.ThemeFiles
import io.github.huh12312.travelingtrivia.data.ThemeGroup
import io.github.huh12312.travelingtrivia.data.ThemeSection
import io.github.huh12312.travelingtrivia.game.VersionCheck
import io.github.huh12312.travelingtrivia.ui.components.BottomActionBar
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.ChoiceChip
import io.github.huh12312.travelingtrivia.ui.components.MessageBox
import io.github.huh12312.travelingtrivia.ui.components.SectionTitle
import io.github.huh12312.travelingtrivia.ui.components.SkeletonBlock
import io.github.huh12312.travelingtrivia.ui.components.TextButton
import io.github.huh12312.travelingtrivia.ui.components.ThemeBadge
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaDialog
import io.github.huh12312.travelingtrivia.ui.components.TriviaField
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold
import io.github.huh12312.travelingtrivia.ui.components.TriviaSheet
import io.github.huh12312.travelingtrivia.ui.components.cardColor
import io.github.huh12312.travelingtrivia.ui.components.fadingEdges
import io.github.huh12312.travelingtrivia.ui.components.openOutside
import io.github.huh12312.travelingtrivia.ui.components.quietEdge
import io.github.huh12312.travelingtrivia.ui.game.difficultyLabel
import io.github.huh12312.travelingtrivia.ui.settings.Busy
import io.github.huh12312.travelingtrivia.ui.settings.Outcome
import io.github.huh12312.travelingtrivia.ui.theme.LocalThemePalettes
import io.github.huh12312.travelingtrivia.ui.theme.LocalWindowLayout
import io.github.huh12312.travelingtrivia.ui.theme.ThemePalette
import io.github.huh12312.travelingtrivia.ui.theme.TileShape
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
import io.github.huh12312.travelingtrivia.ui.theme.tabular
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val MAX_QUERY = 60

enum class PickerPurpose {
    /** Choosing themes for a solo game or for a game about to be hosted. */
    PLAY,

    /** The host changing themes from the lobby. */
    EDIT,

    /** Looking through themes from Home: tapping opens the theme's details. */
    BROWSE,
}

/**
 * Themes as compact rows (one column on phones, two or three on tablets), under a search field and category chips that
 * stay put. All themes show under category headings that stick while their themes scroll and fold away when tapped; a
 * chip or a search narrows that to one alphabetical list. Multi-select with checkboxes, a sticky "3 themes · Next"
 * bar, and "Add a theme" as the last row.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ThemePickerScreen(
    container: AppContainer,
    purpose: PickerPurpose,
    onBack: () -> Unit,
    onNext: () -> Unit,
    /** Null = a brand-new theme; otherwise add questions to that pack. */
    onCreate: (packId: String?) -> Unit,
    onImport: (ImportFrom) -> Unit,
) {
    val packs by container.packs.packs.collectAsStateWithLifecycle()
    val draft by container.setupDraft.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val check by container.imports.check.collectAsStateWithLifecycle()
    val palettes = LocalThemePalettes.current
    var manageId by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var pickedGroup by rememberSaveable { mutableStateOf<ThemeGroup?>(null) }
    var pickedSelection by rememberSaveable { mutableStateOf(false) }
    var collapsed by rememberSaveable { mutableStateOf(emptySet<ThemeGroup>()) }

    val layout = LocalWindowLayout.current
    // One column on phones, two on their side or on an upright tablet, three on a wide one; large text needs wider rows.
    val columns = GridCells.Adaptive(if (LocalDensity.current.fontScale > 1.3f) 440.dp else 320.dp)
    val focus = LocalFocusManager.current
    val grid = rememberLazyGridState()
    val installed = packs
    val selectedIds = draft.packIds.filter { id -> installed?.any { it.id == id } ?: true }
    val selecting = purpose != PickerPurpose.BROWSE

    val labels = ThemeGroup.entries.associateWith { groupLabel(it) }
    val sections = remember(installed) { ThemeCatalog.sections(installed.orEmpty()) }
    // A chip can go away while it is on: the last own theme deleted, the last selected theme tapped off.
    val group = pickedGroup?.takeIf { g -> sections.any { it.group == g } }
    val selectionOnly = pickedSelection && selecting && selectedIds.isNotEmpty()
    val searching = ThemeCatalog.isSearch(query)
    val dragging by grid.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging) { if (dragging) focus.clearFocus() }

    fun show(group: ThemeGroup?, selection: Boolean = false) {
        pickedGroup = group
        pickedSelection = selection
        grid.requestScrollToItem(0)
    }
    fun search(text: String) {
        query = text
        grid.requestScrollToItem(0)
    }
    fun fold(group: ThemeGroup) {
        // Folding a section from its stuck header would otherwise leave the list somewhere below it.
        val header = ThemeCatalog.headerIndex(sections, collapsed, group)
        if (group !in collapsed && grid.firstVisibleItemIndex > header) grid.requestScrollToItem(header)
        collapsed = if (group in collapsed) collapsed - group else collapsed + group
    }
    fun setSelected(ids: List<String>, on: Boolean) = container.setupDraft.update { c ->
        c.copy(packIds = if (on) (c.packIds + ids).distinct() else c.packIds - ids.toSet())
    }

    fun toggle(id: String) = container.setupDraft.update { c ->
        c.copy(packIds = if (id in c.packIds) c.packIds - id else c.packIds + id)
    }

    TriviaScaffold(
        title = stringResource(if (selecting) R.string.themes_pick_title else R.string.themes_title),
        onBack = onBack,
        actions = {
            IconButton(onClick = { adding = true }) { Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.theme_add)) }
        },
        bottomBar = {
            // A phone has room for the keyboard and a row of results, or for this bar.
            val crowded = WindowInsets.isImeVisible && (!layout.wide || layout.short)
            if (selecting && !crowded) {
                BottomActionBar {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val questions = installed.orEmpty().filter { it.id in selectedIds }.sumOf { it.pack.questions.size }
                        Text(
                            if (selectedIds.isEmpty()) {
                                stringResource(R.string.themes_pick_one)
                            } else {
                                pluralStringResource(R.plurals.themes_selected, selectedIds.size, selectedIds.size) + " · " +
                                    pluralStringResource(R.plurals.questions, questions, questions)
                            },
                            style = MaterialTheme.typography.bodyLarge.tabular(),
                            modifier = Modifier.weight(1f),
                        )
                        TriviaButton(
                            stringResource(if (purpose == PickerPurpose.EDIT) R.string.done else R.string.next),
                            onClick = {
                                container.setupDraft.update { it.copy(packIds = selectedIds) }
                                onNext()
                            },
                            enabled = selectedIds.isNotEmpty(),
                            minHeight = 52.dp,
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (installed == null) {
            val loading = stringResource(R.string.themes_loading)
            LazyVerticalGrid(
                columns = columns,
                modifier = Modifier.fillMaxSize().padding(padding).clearAndSetSemantics { contentDescription = loading },
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                userScrollEnabled = false,
            ) {
                items(24) { SkeletonBlock(Modifier.fillMaxWidth().height(56.dp), MaterialTheme.shapes.small) }
            }
            return@TriviaScaffold
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            ThemeFilters(
                query = query,
                onQuery = ::search,
                sections = sections,
                labels = labels,
                total = installed.size,
                group = group,
                selected = if (selecting) selectedIds.size else 0,
                selectionOnly = selectionOnly,
                onShow = ::show,
            )
            val row: @Composable (LoadedPack) -> Unit = { pack ->
                ThemeRow(
                    pack = pack,
                    palette = palettes[pack.id, pack.name],
                    selected = selecting && pack.id in selectedIds,
                    selectable = selecting,
                    onClick = {
                        focus.clearFocus()
                        if (selecting) toggle(pack.id) else manageId = pack.id
                    },
                    onManage = { manageId = pack.id },
                )
            }
            val selectAll: @Composable (ThemeSection) -> Unit = { section ->
                if (selecting) {
                    val ids = section.packs.map { it.id }
                    val all = selectedIds.containsAll(ids)
                    HeaderAction(
                        stringResource(if (all) R.string.themes_select_none else R.string.themes_select_all),
                        stringResource(if (all) R.string.themes_select_none_spoken else R.string.themes_select_all_spoken, labels.getValue(section.group)),
                    ) { setSelected(ids, !all) }
                }
            }
            // Headings run from edge to edge, so nothing shows beside one that is stuck; rows bring their own 16dp.
            LazyVerticalGrid(
                columns = columns,
                state = grid,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                // Theme ids hold no colons, so these keys never clash with a theme's.
                fun header(key: String, content: @Composable () -> Unit) =
                    stickyHeader(key = "header:$key", contentType = "header") { content() }

                if (searching || selectionOnly) {
                    val within = installed.filter { (group == null || ThemeCatalog.groupOf(it) == group) && (!selectionOnly || it.id in selectedIds) }
                    val found = ThemeCatalog.search(within, query, labels::getValue)
                    if (found.isEmpty()) {
                        item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                            val elsewhere = (group != null || selectionOnly) && ThemeCatalog.search(installed, query, labels::getValue).isNotEmpty()
                            NoMatches(query.trim(), onClear = { search("") }, onSearchAll = if (elsewhere) ({ show(null) }) else null)
                        }
                    } else {
                        if (searching) {
                            header("found") { ThemesHeader(pluralStringResource(R.plurals.themes_found, found.size, found.size), live = true) }
                        } else {
                            header("selected") {
                                ThemesHeader(stringResource(R.string.themes_your_selection)) {
                                    HeaderAction(stringResource(R.string.themes_select_none), stringResource(R.string.themes_clear_selection)) {
                                        setSelected(selectedIds, false)
                                    }
                                }
                            }
                        }
                        items(found, key = { it.id }, contentType = { "theme" }) { row(it) }
                    }
                } else {
                    val shown = sections.filter { group == null || it.group == group }
                    shown.forEach { section ->
                        // A chip asks for its themes, so they show even when their section is folded away.
                        val folded = group == null && section.group in collapsed
                        header(section.group.name) {
                            ThemesHeader(
                                title = labels.getValue(section.group),
                                count = section.packs.size,
                                selected = if (selecting) section.packs.count { it.id in selectedIds } else 0,
                                expanded = if (group == null) !folded else null,
                                onFold = { fold(section.group) },
                            ) { selectAll(section) }
                        }
                        if (!folded) items(section.packs, key = { it.id }, contentType = { "theme" }) { row(it) }
                    }
                    if (group == null || group == ThemeGroup.MINE) {
                        item(key = "row:add", span = { GridItemSpan(maxLineSpan) }) { AddThemeRow { adding = true } }
                    }
                }
            }
        }
    }

    if (adding) {
        AddThemeSheet(
            onDismiss = { adding = false },
            onCreate = {
                adding = false
                onCreate(null)
            },
            onImport = { from ->
                adding = false
                onImport(from)
            },
        )
    }

    val managed = installed?.firstOrNull { it.id == manageId }
    if (managed != null) {
        fun close() {
            manageId = null
            container.imports.forgetCheck()
        }
        TriviaSheet(::close, halfway = true) {
            ThemeDetails(
                pack = managed,
                palette = palettes[managed.id, managed.name],
                flaggedCount = progress.flagged.count { it.startsWith("${managed.id}/") },
                checkedVersion = check?.takeIf { it.packId == managed.id }?.state,
                onCheckVersion = { container.imports.checkForNewVersion(managed) },
                onAddQuestions = {
                    close()
                    onCreate(managed.id)
                },
                onDelete = { confirmDelete = managed.id },
                onRestoreFlagged = { container.progress.clearFlags(managed.id) },
            )
        }
    }

    val deleting = installed?.firstOrNull { it.id == confirmDelete }
    if (deleting != null) {
        val user = deleting.origin == PackOrigin.USER
        TriviaDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(if (user) R.string.theme_delete_title else R.string.theme_remove_added_title, deleting.name)) },
            text = {
                Text(
                    if (user) {
                        pluralStringResource(R.plurals.theme_delete_body, deleting.pack.questions.size, deleting.pack.questions.size)
                    } else {
                        pluralStringResource(R.plurals.theme_remove_added_body, deleting.addedIds.size, deleting.addedIds.size)
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    manageId = null
                    container.imports.forgetCheck()
                    container.scope.launch {
                        if (user) {
                            container.packs.deleteUserPack(deleting.id)
                            container.progress.forgetPack(deleting.id)
                            container.setupDraft.update { it.copy(packIds = it.packIds - deleting.id) }
                        } else {
                            container.packs.deleteAdditions(deleting.id)
                        }
                    }
                }) { Text(stringResource(if (user) R.string.delete else R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
internal fun groupLabel(group: ThemeGroup): String = stringResource(
    when (group) {
        ThemeGroup.MINE -> R.string.theme_group_mine
        ThemeGroup.ANIMATION -> R.string.theme_group_animation
        ThemeGroup.MOVIES -> R.string.theme_group_movies
        ThemeGroup.TV -> R.string.theme_group_tv
        ThemeGroup.GAMES -> R.string.theme_group_games
        ThemeGroup.MUSIC -> R.string.theme_group_music
        ThemeGroup.SPORTS -> R.string.theme_group_sports
        ThemeGroup.KNOWLEDGE -> R.string.theme_group_knowledge
        ThemeGroup.BUSINESS -> R.string.theme_group_business
        ThemeGroup.OTHER -> R.string.theme_group_other
    },
)

/** The search field and the chips; side by side where there is width for it or no height to spare. */
@Composable
private fun ThemeFilters(
    query: String,
    onQuery: (String) -> Unit,
    sections: List<ThemeSection>,
    labels: Map<ThemeGroup, String>,
    total: Int,
    group: ThemeGroup?,
    /** How many themes are selected; the "Selected" chip only shows when there are any. */
    selected: Int,
    selectionOnly: Boolean,
    onShow: (group: ThemeGroup?, selection: Boolean) -> Unit,
) {
    val focus = LocalFocusManager.current
    val searchLabel = stringResource(R.string.themes_search)
    val field: @Composable (Modifier) -> Unit = { modifier ->
        TriviaField(
            value = query,
            onValueChange = { onQuery(it.take(MAX_QUERY)) },
            singleLine = true,
            placeholder = stringResource(R.string.themes_search),
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) null else ({
                IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.themes_search_clear)) }
            }),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            // Said by name even once the words in it have gone.
            modifier = modifier.semantics { contentDescription = searchLabel },
        )
    }
    val chips: @Composable (Modifier) -> Unit = { modifier ->
        val scroll = rememberScrollState()
        Row(
            modifier.fadingEdges(scroll).horizontalScroll(scroll).selectableGroup().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            @Composable
            fun chip(label: String, count: Int, on: Boolean, onClick: () -> Unit) = ChoiceChip(
                label, on,
                spoken = stringResource(R.string.theme_spoken, label, pluralStringResource(R.plurals.themes_selected, count, count)),
                onClick = onClick,
            )
            chip(stringResource(R.string.theme_group_all), total, group == null && !selectionOnly) { onShow(null, false) }
            if (selected > 0) ChoiceChip(stringResource(R.string.themes_selected_chip, selected), selectionOnly) { onShow(null, !selectionOnly) }
            sections.forEach { s ->
                val on = group == s.group && !selectionOnly
                chip(labels.getValue(s.group), s.packs.size, on) { onShow(s.group.takeIf { !on }, false) }
            }
        }
    }
    if (LocalWindowLayout.current.tileGrid) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            field(Modifier.width(280.dp))
            chips(Modifier.weight(1f))
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            field(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            chips(Modifier.fillMaxWidth())
        }
    }
}

/**
 * A heading across the whole grid that stays at the top while its themes scroll, with room for one action.
 * [live]: TalkBack announces it when it changes.
 */
@Composable
private fun ThemesHeader(
    title: String,
    live: Boolean = false,
    /** How many themes are under it; null when the title already says. */
    count: Int? = null,
    /** How many of those are selected, so a folded section still shows that something in it is. */
    selected: Int = 0,
    /** Null for a heading that does not fold. */
    expanded: Boolean? = null,
    onFold: () -> Unit = {},
    action: @Composable () -> Unit = {},
) {
    val spoken = when {
        count == null -> title
        selected > 0 -> stringResource(R.string.themes_header_spoken, title, selected, pluralStringResource(R.plurals.themes_selected, count, count))
        else -> stringResource(R.string.theme_spoken, title, pluralStringResource(R.plurals.themes_selected, count, count))
    }
    val foldable = if (expanded == null) {
        Modifier
    } else {
        val state = stringResource(if (expanded) R.string.themes_expanded else R.string.themes_collapsed)
        Modifier
            .clickable(
                onClickLabel = stringResource(if (expanded) R.string.themes_collapse else R.string.themes_expand),
                role = Role.Button,
                onClick = onFold,
            )
            .semantics { stateDescription = state }
    }
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    // Opaque, for the rows that pass underneath: the same step in both schemes, which is a card only in the dark.
    val bar = MaterialTheme.colorScheme.surfaceContainer
    Row(
        Modifier.fillMaxWidth().background(bar).drawWithContent {
            drawContent()
            drawRect(line, size = Size(size.width, 1f))
        }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .then(foldable)
                .heightIn(min = 48.dp)
                .clearAndSetSemantics {
                    heading()
                    contentDescription = spoken
                    if (live) liveRegion = LiveRegionMode.Polite
                }
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (expanded != null) {
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // With large text the count goes below the title instead of squeezing it.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                SectionTitle(title)
                if (count != null) {
                    Text(
                        if (selected > 0) stringResource(R.string.themes_header_selected, selected, count) else count.toString(),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        action()
    }
}

@Composable
private fun HeaderAction(text: String, spoken: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.padding(end = 4.dp).heightIn(min = 48.dp).semantics { contentDescription = spoken }) { Text(text) }
}

@Composable
private fun NoMatches(query: String, onClear: () -> Unit, /** Null when no other theme matches either. */ onSearchAll: (() -> Unit)?) {
    MessageBox(
        title = stringResource(R.string.themes_none_title),
        body = stringResource(R.string.themes_none_body, query),
        icon = Icons.Rounded.SearchOff,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        if (onSearchAll != null) TriviaButton(stringResource(R.string.themes_search_all), onSearchAll)
        TriviaButton(stringResource(R.string.themes_search_clear), onClear, kind = ButtonKind.TONAL)
    }
}

/** One theme. When choosing, the row is a checkbox with a button for the details; otherwise the row opens them. */
@Composable
private fun ThemeRow(
    pack: LoadedPack,
    palette: ThemePalette,
    selected: Boolean,
    selectable: Boolean,
    onClick: () -> Unit,
    onManage: () -> Unit,
) {
    val count = pack.pack.questions.size
    val countText = pluralStringResource(R.plurals.questions, count, count)
    val manageLabel = stringResource(R.string.theme_manage, pack.name)
    val friend = pack.sharedFrom
    val tag = when {
        friend != null && pack.origin == PackOrigin.USER -> stringResource(R.string.theme_tag_shared, friend)
        friend != null -> stringResource(R.string.theme_tag_added_shared, pack.addedIds.size, friend)
        pack.sharedIds.isNotEmpty() -> stringResource(R.string.theme_tag_added_mixed, pack.addedIds.size)
        pack.source != null -> stringResource(R.string.theme_tag_link)
        pack.origin == PackOrigin.USER -> stringResource(R.string.theme_tag_yours)
        pack.addedIds.isNotEmpty() -> stringResource(R.string.theme_tag_added, pack.addedIds.size)
        else -> null
    }
    ThemeRowLayout(
        title = pack.name,
        detail = listOfNotNull(countText, tag).joinToString(" · "),
        spoken = stringResource(R.string.theme_spoken, pack.name, listOfNotNull(countText, tag).joinToString(", ")),
        badge = { ThemeBadge(palette, size = 40.dp) },
        highlighted = selected,
        modifier = Modifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = onManage,
                onLongClickLabel = manageLabel,
                role = if (selectable) Role.Checkbox else Role.Button,
            )
            // The layout hides the details button from TalkBack; it is an action of the row instead of a stop of its own.
            .semantics {
                if (selectable) {
                    toggleableState = ToggleableState(selected)
                    customActions = listOf(CustomAccessibilityAction(manageLabel) { onManage(); true })
                }
            },
    ) {
        if (selectable) {
            IconButton(onClick = onManage) {
                Icon(Icons.Rounded.MoreVert, contentDescription = null)
            }
            Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.padding(horizontal = 8.dp))
        } else {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.padding(horizontal = 8.dp))
        }
    }
}

@Composable
private fun AddThemeRow(onClick: () -> Unit) {
    val title = stringResource(R.string.theme_add)
    val hint = stringResource(R.string.theme_add_hint)
    ThemeRowLayout(
        title = title,
        detail = hint,
        spoken = stringResource(R.string.theme_spoken, title, hint),
        badge = { IconBadge(Icons.Rounded.Add) },
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

/** Badge, name and a quiet line below it. 60dp tall, more when the text needs it. TalkBack reads it all as [spoken]. */
@Composable
internal fun ThemeRowLayout(
    title: String,
    detail: String,
    spoken: String,
    badge: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val quiet = if (highlighted) colors.onPrimaryContainer else colors.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(TileShape)
            .background(if (highlighted) colors.primaryContainer.copy(alpha = 0.75f) else Color.Transparent)
            .then(modifier)
            .clearAndSetSemantics { contentDescription = spoken }
            .heightIn(min = 60.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        badge()
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = if (highlighted) colors.onPrimaryContainer else colors.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = quiet)
        }
        CompositionLocalProvider(LocalContentColor provides quiet) { trailing() }
    }
}

/** The sheet behind a theme's row, its overflow button or a long-press: what is in it and what can be done to it. */
@Composable
private fun ThemeDetails(
    pack: LoadedPack,
    palette: ThemePalette,
    flaggedCount: Int,
    /** How looking for a new version went, once it has been asked for. */
    checkedVersion: VersionCheck.State?,
    onCheckVersion: () -> Unit,
    onAddQuestions: () -> Unit,
    onDelete: () -> Unit,
    onRestoreFlagged: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ThemeBadge(palette, size = 56.dp)
            Column(Modifier.weight(1f)) {
                Text(pack.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                Text(
                    when {
                        pack.origin == PackOrigin.BUNDLED -> stringResource(R.string.theme_origin_bundled)
                        pack.sharedFrom != null -> stringResource(R.string.theme_origin_shared, pack.sharedFrom)
                        pack.source != null -> stringResource(R.string.import_from, PackLinks.label(PackLink.File(pack.source)))
                        else -> stringResource(R.string.theme_origin_user)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (pack.pack.description.isNotBlank()) Text(pack.pack.description, style = MaterialTheme.typography.bodyLarge)

        LevelCounts(pack.pack.questions)
        if (pack.origin == PackOrigin.BUNDLED && pack.addedIds.isNotEmpty()) {
            Text(
                when {
                    pack.sharedIds.isEmpty() -> pluralStringResource(R.plurals.theme_added_here, pack.addedIds.size, pack.addedIds.size)
                    pack.sharedFrom != null -> pluralStringResource(R.plurals.theme_added_shared, pack.addedIds.size, pack.addedIds.size, pack.sharedFrom)
                    else -> pluralStringResource(R.plurals.theme_added_mixed, pack.addedIds.size, pack.addedIds.size, pack.sharedIds.size)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        TriviaButton(stringResource(R.string.theme_add_questions), onAddQuestions, Modifier.fillMaxWidth(), kind = ButtonKind.TONAL, icon = Icons.Rounded.AutoAwesome)
        if (pack.source != null) NewVersion(checkedVersion, onCheckVersion)
        if (pack.origin == PackOrigin.USER) PassOn(pack.pack)
        if (flaggedCount > 0) {
            TriviaButton(
                pluralStringResource(R.plurals.theme_restore_flagged, flaggedCount, flaggedCount),
                onRestoreFlagged, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINED, icon = Icons.Rounded.OutlinedFlag,
            )
        }
        when {
            pack.origin == PackOrigin.USER ->
                TriviaButton(stringResource(R.string.theme_delete), onDelete, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINED, icon = Icons.Rounded.DeleteOutline)
            pack.addedIds.isNotEmpty() ->
                TriviaButton(stringResource(R.string.theme_remove_added), onDelete, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINED, icon = Icons.Rounded.DeleteOutline)
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** For a theme from a link: whether its author has changed it since, and if so what. */
@Composable
private fun NewVersion(state: VersionCheck.State?, onCheck: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TriviaButton(
            stringResource(R.string.theme_check), onCheck, Modifier.fillMaxWidth(),
            kind = ButtonKind.OUTLINED, icon = Icons.Rounded.Refresh, enabled = state != VersionCheck.State.Checking,
        )
        when (state) {
            null -> Unit
            VersionCheck.State.Checking -> Busy(stringResource(R.string.theme_checking))
            is VersionCheck.State.Done -> Outcome(changeText(state.change), good = true)
            is VersionCheck.State.Failed -> Outcome(importProblemText(state.problem), good = false)
        }
    }
}

/** An Android intent has room for about this much text; a theme of 200 questions is a fifth of it. */
private const val MAX_SHARED_TEXT = 200_000

/** Two ways to give a theme to somebody: the same text that can be added again. */
@Composable
private fun PassOn(pack: Pack) {
    val context = LocalContext.current
    val scope = context.appContainer.scope
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = ThemeFiles.write(context.contentResolver, uri, PackText.write(pack))
                Toast.makeText(context, if (saved) R.string.theme_file_saved else R.string.theme_file_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val share = {
        val text = PackText.write(pack)
        if (text.length > MAX_SHARED_TEXT) {
            Toast.makeText(context, R.string.theme_share_too_long, Toast.LENGTH_LONG).show()
        } else {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, pack.name).putExtra(Intent.EXTRA_TEXT, text)
            openOutside(context, Intent.createChooser(send, null))
        }
    }
    val saveAs = {
        runCatching { save.launch("${pack.id}.txt") }.onFailure { Toast.makeText(context, R.string.flagged_no_app, Toast.LENGTH_LONG).show() }
        Unit
    }
    TriviaButton(stringResource(R.string.theme_share_text), share, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINED, icon = Icons.Rounded.Share)
    TriviaButton(stringResource(R.string.theme_save_file), saveAs, Modifier.fillMaxWidth(), kind = ButtonKind.OUTLINED, icon = Icons.Rounded.SaveAlt)
}

/** How many questions there are at each level. */
@Composable
internal fun LevelCounts(questions: List<Question>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Difficulty.entries.forEach { level ->
            val n = questions.count { it.difficulty == level }
            Surface(shape = MaterialTheme.shapes.small, color = cardColor(), border = quietEdge(), modifier = Modifier.weight(1f)) {
                Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp).semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(n.toString(), style = TriviaType.scoreNumber.copy(fontSize = MaterialTheme.typography.titleLarge.fontSize))
                    Text(difficultyLabel(level), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
