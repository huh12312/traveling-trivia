package io.github.huh12312.travelingtrivia.ui.themes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OutlinedFlag
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.huh12312.travelingtrivia.AppContainer
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.data.LoadedPack
import io.github.huh12312.travelingtrivia.data.PackOrigin
import io.github.huh12312.travelingtrivia.data.ThemeCatalog
import io.github.huh12312.travelingtrivia.data.ThemeGroup
import io.github.huh12312.travelingtrivia.data.ThemeSection
import io.github.huh12312.travelingtrivia.ui.components.BottomActionBar
import io.github.huh12312.travelingtrivia.ui.components.ButtonKind
import io.github.huh12312.travelingtrivia.ui.components.ChoiceChip
import io.github.huh12312.travelingtrivia.ui.components.MessageBox
import io.github.huh12312.travelingtrivia.ui.components.SectionTitle
import io.github.huh12312.travelingtrivia.ui.components.SkeletonBlock
import io.github.huh12312.travelingtrivia.ui.components.ThemeBadge
import io.github.huh12312.travelingtrivia.ui.components.ThemeGlyph
import io.github.huh12312.travelingtrivia.ui.components.TriviaButton
import io.github.huh12312.travelingtrivia.ui.components.TriviaScaffold
import io.github.huh12312.travelingtrivia.ui.game.difficultyLabel
import io.github.huh12312.travelingtrivia.ui.theme.LocalWindowLayout
import io.github.huh12312.travelingtrivia.ui.theme.LocalThemePalettes
import io.github.huh12312.travelingtrivia.ui.theme.ThemePalette
import io.github.huh12312.travelingtrivia.ui.theme.TriviaType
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
 * Theme cards in an adaptive 160dp grid (two columns on phones, four or five on tablets), under a search field and
 * category chips that stay put. All themes show under category headings; a chip or a search narrows that to one
 * alphabetical list. Multi-select with check badges, a sticky "3 themes · Next" bar, and "Create theme" as the last card.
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
) {
    val packs by container.packs.packs.collectAsStateWithLifecycle()
    val draft by container.setupDraft.collectAsStateWithLifecycle()
    val progress by container.progress.state.collectAsStateWithLifecycle()
    val palettes = LocalThemePalettes.current
    var manageId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var pickedGroup by rememberSaveable { mutableStateOf<ThemeGroup?>(null) }
    var pickedSelection by rememberSaveable { mutableStateOf(false) }

    val layout = LocalWindowLayout.current
    // 160dp gives two columns on phones and four on an upright tablet; a wide tablet would get seven, so its cells grow
    // to keep the four or five the design asks for. A 360dp phone just misses two, unless large text needs the width.
    val columns = GridCells.Adaptive(
        when {
            layout.expanded -> 220.dp
            layout.wide || LocalDensity.current.fontScale > 1.3f -> 160.dp
            else -> 150.dp
        },
    )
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
            IconButton(onClick = { onCreate(null) }) { Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.theme_create)) }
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
                            style = MaterialTheme.typography.bodyLarge,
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
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                userScrollEnabled = false,
            ) {
                items(6) { SkeletonBlock(Modifier.fillMaxWidth().height(176.dp)) }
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
            val card: @Composable (LoadedPack) -> Unit = { pack ->
                ThemeCard(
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
            LazyVerticalGrid(
                columns = columns,
                state = grid,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Theme ids hold no colons, so these keys never clash with a theme's.
                fun header(key: String, content: @Composable () -> Unit) =
                    item(key = "header:$key", span = { GridItemSpan(maxLineSpan) }) { content() }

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
                        items(found, key = { it.id }) { card(it) }
                    }
                } else {
                    val shown = sections.filter { group == null || it.group == group }
                    shown.forEach { section ->
                        header(section.group.name) { ThemesHeader(labels.getValue(section.group)) { selectAll(section) } }
                        items(section.packs, key = { it.id }) { card(it) }
                    }
                    if (group == null || group == ThemeGroup.MINE) item(key = "card:create") { CreateThemeCard { onCreate(null) } }
                }
            }
        }
    }

    val managed = installed?.firstOrNull { it.id == manageId }
    if (managed != null) {
        ModalBottomSheet(onDismissRequest = { manageId = null }, containerColor = MaterialTheme.colorScheme.surface) {
            ThemeDetails(
                pack = managed,
                palette = palettes[managed.id, managed.name],
                flaggedCount = progress.flagged.count { it.startsWith("${managed.id}/") },
                onAddQuestions = {
                    manageId = null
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
        AlertDialog(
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
private fun groupLabel(group: ThemeGroup): String = stringResource(
    when (group) {
        ThemeGroup.MINE -> R.string.theme_group_mine
        ThemeGroup.ANIMATION -> R.string.theme_group_animation
        ThemeGroup.MOVIES -> R.string.theme_group_movies
        ThemeGroup.TV -> R.string.theme_group_tv
        ThemeGroup.GAMES -> R.string.theme_group_games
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
    val field: @Composable (Modifier) -> Unit = { modifier ->
        OutlinedTextField(
            value = query,
            onValueChange = { onQuery(it.take(MAX_QUERY)) },
            singleLine = true,
            label = { Text(stringResource(R.string.themes_search)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) null else ({
                IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.themes_search_clear)) }
            }),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = modifier,
        )
    }
    val chips: @Composable (Modifier) -> Unit = { modifier ->
        Row(
            modifier.horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            @Composable
            fun chip(label: String, count: Int, on: Boolean, onClick: () -> Unit) = ChoiceChip(
                label, on,
                spoken = stringResource(R.string.theme_card_spoken, label, pluralStringResource(R.plurals.themes_selected, count, count)),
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
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            field(Modifier.width(280.dp))
            chips(Modifier.weight(1f))
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            field(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            chips(Modifier.fillMaxWidth())
        }
    }
}

/** A heading across the whole grid, with room for one action. [live]: TalkBack announces it when it changes. */
@Composable
private fun ThemesHeader(title: String, live: Boolean = false, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(title, Modifier.weight(1f).then(if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier))
        action()
    }
}

@Composable
private fun HeaderAction(text: String, spoken: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = spoken }) { Text(text) }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThemeCard(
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
    val sharedBy = pack.sharedFrom?.takeIf { pack.origin == PackOrigin.USER }
    val spoken = stringResource(R.string.theme_card_spoken, pack.name, countText) +
        sharedBy?.let { ". " + stringResource(R.string.theme_tag_shared, it) }.orEmpty()
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onManage,
                onLongClickLabel = manageLabel,
                role = if (selectable) Role.Checkbox else Role.Button,
            )
            .semantics {
                contentDescription = spoken
                if (selectable) this.selected = selected
            },
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(96.dp).background(palette.primary)) {
                ThemeGlyph(palette, 52.dp, Modifier.align(Alignment.Center).clearAndSetSemantics { })
                if (selected) {
                    Box(
                        Modifier.align(Alignment.TopStart).padding(10.dp).size(28.dp).clip(CircleShape).background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                    }
                }
                IconButton(onClick = onManage, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = manageLabel, tint = Color.White)
                }
            }
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp).clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(pack.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(countText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val friend = pack.sharedFrom
                val tag = when {
                    friend != null && pack.origin == PackOrigin.USER -> stringResource(R.string.theme_tag_shared, friend)
                    friend != null -> stringResource(R.string.theme_tag_added_shared, pack.addedIds.size, friend)
                    pack.sharedIds.isNotEmpty() -> stringResource(R.string.theme_tag_added_mixed, pack.addedIds.size)
                    pack.origin == PackOrigin.USER -> stringResource(R.string.theme_tag_yours)
                    pack.addedIds.isNotEmpty() -> stringResource(R.string.theme_tag_added, pack.addedIds.size)
                    else -> null
                }
                if (tag != null) Text(tag, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun CreateThemeCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().heightIn(min = 176.dp),
    ) {
        Column(
            Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(40.dp))
            Text(stringResource(R.string.theme_create), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(stringResource(R.string.theme_create_hint), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

/** The sheet behind a theme's overflow button or long-press: what is in it and what can be done to it. */
@Composable
private fun ThemeDetails(
    pack: LoadedPack,
    palette: ThemePalette,
    flaggedCount: Int,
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
                        else -> stringResource(R.string.theme_origin_user)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (pack.pack.description.isNotBlank()) Text(pack.pack.description, style = MaterialTheme.typography.bodyLarge)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Difficulty.entries.forEach { level ->
                val n = pack.pack.questions.count { it.difficulty == level }
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.weight(1f)) {
                    Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp).semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(n.toString(), style = TriviaType.scoreNumber.copy(fontSize = MaterialTheme.typography.titleLarge.fontSize))
                        Text(difficultyLabel(level), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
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
