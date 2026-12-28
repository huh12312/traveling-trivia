package io.github.huh12312.travelingtrivia.game

import io.github.huh12312.travelingtrivia.core.pack.PackLink
import io.github.huh12312.travelingtrivia.core.pack.PackLinks
import io.github.huh12312.travelingtrivia.core.pack.PackText
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import io.github.huh12312.travelingtrivia.data.FoundTheme
import io.github.huh12312.travelingtrivia.data.ImportProblem
import io.github.huh12312.travelingtrivia.data.ImportedTheme
import io.github.huh12312.travelingtrivia.data.LoadedPack
import io.github.huh12312.travelingtrivia.data.PackRepository
import io.github.huh12312.travelingtrivia.data.ThemeChange
import io.github.huh12312.travelingtrivia.data.ThemeFetcher
import io.github.huh12312.travelingtrivia.data.ThemeText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URI

/** Where adding a theme that somebody wrote stands. */
sealed interface ImportUi {
    /** The form, with what was wrong with the last try. */
    data class Start(val problem: ImportProblem? = null) : ImportUi

    /** Fetching or reading. [behind] is what cancelling goes back to. */
    data class Looking(val where: String?, val behind: ImportUi) : ImportUi

    /** One theme, read and not yet kept. */
    data class Preview(
        val draft: PackText.Draft,
        val name: String,
        val link: String?,
        val saving: Boolean = false,
        val problem: ImportProblem? = null,
    ) : ImportUi

    /** A folder of themes, and the ones it was reached through. What is selected may be in any of them. */
    data class Choosing(
        val levels: List<Level>,
        val selected: Map<String, PackLinks.Entry> = emptyMap(),
        /** Why the last folder tapped did not open. */
        val problem: ImportProblem? = null,
    ) : ImportUi {
        val here: Level get() = levels.last()
        val size: DownloadSize get() = DownloadSize.of(selected.values)
    }

    data class Level(val folder: PackLink.Folder, val entries: List<PackLinks.Entry>) {
        val themes: List<PackLinks.Entry> get() = entries.filter { !it.folder }

        /** Those that are not known to be too large to read. */
        val usable: List<PackLinks.Entry> get() = themes.filter { (it.bytes ?: 0) <= PackValidator.MAX_PACK_BYTES }
    }

    data class Adding(val done: List<ImportOutcome>, val total: Int, val current: String) : ImportUi

    data class Finished(val outcomes: List<ImportOutcome>) : ImportUi
}

/** What downloading some files takes. GitLab does not say how large they are; then it is the most they can be. */
data class DownloadSize(val bytes: Long, val atMost: Boolean) {
    companion object {
        fun of(files: Collection<PackLinks.Entry>) =
            DownloadSize(files.sumOf { it.bytes ?: PackValidator.MAX_PACK_BYTES.toLong() }, atMost = files.any { it.bytes == null })
    }
}

/** One theme of those that were to be added: either [result] or [problem] is there. */
data class ImportOutcome(
    val name: String,
    val result: ImportedTheme? = null,
    /** Questions that could not be used. */
    val leftOut: Int = 0,
    val problem: ImportProblem? = null,
    /** To try again. */
    val entry: PackLinks.Entry? = null,
)

/** Looking for a newer version of a theme that came from a link. */
data class VersionCheck(val packId: String, val state: State = State.Checking) {
    sealed interface State {
        data object Checking : State
        data class Done(val change: ThemeChange) : State
        data class Failed(val problem: ImportProblem) : State
    }
}

/**
 * Adds themes from a link, a file or pasted text. Lives outside the screen so that turning the device does not start a
 * download again. Main-thread only.
 */
class ImportHolder(
    private val scope: CoroutineScope,
    private val packs: PackRepository,
    private val fetcher: ThemeFetcher,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private val _ui = MutableStateFlow<ImportUi>(ImportUi.Start())
    val ui: StateFlow<ImportUi> = _ui.asStateFlow()

    /** What has been pasted. Not in the screen's saved state, which has no room for a long theme. */
    val text = MutableStateFlow("")

    private val _check = MutableStateFlow<VersionCheck?>(null)
    val check: StateFlow<VersionCheck?> = _check.asStateFlow()

    private var job: Job? = null
    private var checking: Job? = null

    /** Before the screen opens: nothing of an earlier visit shows. */
    fun reset() {
        job?.cancel()
        text.value = ""
        _ui.value = ImportUi.Start()
    }

    fun openLink(input: String) {
        val link = PackLinks.parse(input)
        if (link == null) {
            val plain = input.trim().startsWith("http://", ignoreCase = true)
            _ui.value = ImportUi.Start(if (plain) ImportProblem.NOT_SECURE else ImportProblem.NOT_A_LINK)
            return
        }
        look(PackLinks.label(link)) {
            when (link) {
                is PackLink.File -> show(fetcher.theme(link.url), link.url, fileName(link.url))
                is PackLink.Folder -> show(fetcher.folder(link))
            }
        }
    }

    fun openText() = look(null) { show(withContext(worker) { read(text.value) }) }

    /** [read] gives the file's name and what is in it, which may turn out to be nothing usable. */
    fun openFile(read: suspend () -> Pair<String, FoundTheme>) = look(null) {
        val (file, found) = read()
        show(found, file = file)
    }

    private fun read(text: String): FoundTheme =
        if (text.toByteArray().size > PackValidator.MAX_PACK_BYTES) FoundTheme.Nothing(ImportProblem.TOO_LARGE) else ThemeText.read(text)

    /** Runs [find] behind a "looking" state that is given up for whatever it returns. */
    private fun look(where: String?, find: suspend () -> ImportUi) {
        val behind = _ui.value.let { if (it is ImportUi.Choosing) it.copy(problem = null) else ImportUi.Start() }
        job?.cancel()
        _ui.value = ImportUi.Looking(where, behind)
        job = scope.launch { _ui.value = find() }
    }

    private fun show(found: FoundTheme, link: String? = null, file: String = ""): ImportUi = when (found) {
        is FoundTheme.Theme -> ImportUi.Preview(found.draft, found.draft.name.ifBlank { nameFrom(file) }, link)
        is FoundTheme.Folder -> ImportUi.Choosing(listOf(ImportUi.Level(found.folder, found.entries)))
        is FoundTheme.Nothing -> ImportUi.Start(found.problem)
    }

    fun rename(name: String) = _ui.update { if (it is ImportUi.Preview && !it.saving) it.copy(name = name.take(MAX_NAME)) else it }

    /** Into a sub-folder. */
    fun into(name: String) {
        val from = _ui.value as? ImportUi.Choosing ?: return
        val folder = from.here.folder.into(name)
        look(PackLinks.label(folder)) {
            when (val found = fetcher.folder(folder)) {
                is FoundTheme.Folder -> from.copy(levels = from.levels + ImportUi.Level(folder, found.entries), problem = null)
                is FoundTheme.Nothing -> from.copy(problem = found.problem)
                is FoundTheme.Theme -> from
            }
        }
    }

    fun toggle(entry: PackLinks.Entry) = select(listOf(entry), on = (_ui.value as? ImportUi.Choosing)?.selected?.containsKey(entry.url) != true)

    fun select(entries: List<PackLinks.Entry>, on: Boolean) = _ui.update { now ->
        if (now !is ImportUi.Choosing) return@update now
        now.copy(selected = if (on) now.selected + entries.associateBy { it.url } else now.selected - entries.map { it.url }.toSet())
    }

    /** One step back. False when there is nothing to go back to here, and the screen should close. */
    fun back(): Boolean {
        val now = _ui.value
        // What is being written to storage is written to the end.
        if (now is ImportUi.Preview && now.saving) return true
        job?.cancel()
        _ui.value = when (now) {
            is ImportUi.Start, is ImportUi.Finished -> return false
            is ImportUi.Looking -> now.behind
            is ImportUi.Preview -> ImportUi.Start()
            is ImportUi.Choosing -> if (now.levels.size > 1) now.copy(levels = now.levels.dropLast(1), problem = null) else ImportUi.Start()
            is ImportUi.Adding -> if (now.done.isEmpty()) ImportUi.Start() else ImportUi.Finished(now.done)
        }
        return true
    }

    fun addPreviewed() {
        val now = _ui.value as? ImportUi.Preview ?: return
        if (now.saving || now.name.isBlank() || now.draft.questions.isEmpty()) return
        _ui.value = now.copy(saving = true, problem = null)
        job = scope.launch {
            val outcome = keep(now.draft, now.name, now.link)
            ensureActive()
            _ui.value = if (outcome.problem == null) ImportUi.Finished(listOf(outcome)) else now.copy(problem = outcome.problem)
        }
    }

    fun addSelected() {
        val now = _ui.value as? ImportUi.Choosing ?: return
        if (now.selected.isNotEmpty()) add(now.selected.values.toList())
    }

    /** Those that failed, once more. */
    fun retry() {
        val now = _ui.value as? ImportUi.Finished ?: return
        val (failed, done) = now.outcomes.partition { it.problem != null }
        add(failed.mapNotNull { it.entry }, done)
    }

    private fun add(entries: List<PackLinks.Entry>, before: List<ImportOutcome> = emptyList()) {
        job?.cancel()
        job = scope.launch {
            val done = before.toMutableList()
            for (entry in entries) {
                _ui.value = ImportUi.Adding(done.toList(), before.size + entries.size, PackLinks.nameFrom(entry.name))
                // Without a connection the rest would each take their time to fail.
                done += if (done.lastOrNull()?.problem == ImportProblem.OFFLINE) failed(entry, ImportProblem.OFFLINE) else fetchAndKeep(entry)
                // Saving does not notice that it has been cancelled.
                ensureActive()
            }
            _ui.value = ImportUi.Finished(done)
        }
    }

    private suspend fun fetchAndKeep(entry: PackLinks.Entry): ImportOutcome = when (val found = fetcher.theme(entry.url)) {
        is FoundTheme.Theme -> if (found.draft.questions.isEmpty()) {
            failed(entry, ImportProblem.NOT_A_THEME)
        } else {
            keep(found.draft, found.draft.name.ifBlank { PackLinks.nameFrom(entry.name) }, entry.url).copy(entry = entry)
        }
        is FoundTheme.Nothing -> failed(entry, found.problem)
        is FoundTheme.Folder -> failed(entry, ImportProblem.NOT_A_THEME)
    }

    private fun failed(entry: PackLinks.Entry, problem: ImportProblem) = ImportOutcome(PackLinks.nameFrom(entry.name), problem = problem, entry = entry)

    private suspend fun keep(draft: PackText.Draft, name: String, link: String?): ImportOutcome = try {
        // Once begun, the file, the note of its link and the list of themes are all brought up to date.
        val result = withContext(NonCancellable) { packs.saveImported(draft, name, link) }
        ImportOutcome(result.name, result, leftOut = draft.problems.size)
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        ImportOutcome(name, problem = ImportProblem.STORAGE)
    } catch (_: IllegalStateException) {
        ImportOutcome(name, problem = ImportProblem.STORAGE)
    }

    /** Fetches [pack] from its link again and, if it has changed, puts the new version in its place. The player's name for it stays. */
    fun checkForNewVersion(pack: LoadedPack) {
        val link = pack.source ?: return
        checking?.cancel()
        _check.value = VersionCheck(pack.id)
        checking = scope.launch {
            val found = fetcher.theme(link)
            // Deleted while the answer was on its way.
            if (packs.find(pack.id)?.source != link) return@launch
            val state = when (found) {
                is FoundTheme.Theme -> if (found.draft.questions.isEmpty()) {
                    VersionCheck.State.Failed(ImportProblem.NOT_A_THEME)
                } else {
                    val outcome = keep(found.draft, pack.name, link)
                    (outcome.result as? ImportedTheme.Updated)?.let { VersionCheck.State.Done(it.change) }
                        ?: VersionCheck.State.Failed(outcome.problem ?: ImportProblem.STORAGE)
                }
                is FoundTheme.Nothing -> VersionCheck.State.Failed(found.problem)
                is FoundTheme.Folder -> VersionCheck.State.Failed(ImportProblem.NOT_A_THEME)
            }
            _check.value = VersionCheck(pack.id, state)
        }
    }

    fun forgetCheck() {
        checking?.cancel()
        _check.value = null
    }

    companion object {
        const val MAX_NAME = 60
        private val named = Regex("\\.(txt|trivia|json|md)$", RegexOption.IGNORE_CASE)

        /** A name to suggest when the text has none; blank when the file's says nothing either ("raw", "uc"). */
        private fun nameFrom(file: String): String = if (named.containsMatchIn(file)) PackLinks.nameFrom(file) else ""

        /** The last part of an address, decoded. */
        private fun fileName(url: String): String = runCatching { URI(url).path }.getOrNull().orEmpty().substringAfterLast('/')
    }
}
