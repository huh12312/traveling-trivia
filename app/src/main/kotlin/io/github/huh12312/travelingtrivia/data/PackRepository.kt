package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.PackCategory
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.pack.PackJson
import io.github.huh12312.travelingtrivia.core.pack.PackText
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.security.MessageDigest

enum class PackOrigin { BUNDLED, USER }

/**
 * What came from friends rather than from this device's own player. Kept apart from the themes, so a theme never says
 * so about itself.
 */
@Serializable
data class SharedOrigins(
    /** Who a whole theme came from, by theme id. */
    val themes: Map<String, String> = emptyMap(),
    /** Who questions added to a bundled theme came from: theme id, then question id. */
    val questions: Map<String, Map<String, String>> = emptyMap(),
)

/** A theme as the app plays it: bundled questions merged with anything added on this device. */
data class LoadedPack(
    val pack: Pack,
    val origin: PackOrigin,
    /** Ids of questions that were added on this device to a bundled theme. Empty for user themes. */
    val addedIds: Set<String> = emptySet(),
    /** The friend a whole user theme, or every one of [addedIds], came from. */
    val sharedFrom: String? = null,
    /** Those of [addedIds] that came from friends. */
    val sharedIds: Set<String> = emptySet(),
    /** The link a user theme was fetched from; null for one that was made here or came from a file or a friend. */
    val source: String? = null,
) {
    val id: String get() = pack.id
    val name: String get() = pack.name

    fun countFor(difficulties: Set<Difficulty>): Int = pack.questions.count { it.difficulty in difficulties }
}

/**
 * All playable themes: the read-only packs bundled in the APK plus the player's own.
 *
 * - User themes live in `userDir/<id>.json`.
 * - Questions the player adds to a bundled theme live in `additionsDir/<id>.json` and are merged at load,
 *   because the bundled files themselves can never be rewritten.
 * - Which of all that came from friends is noted in [sharedFile], and which link a theme came from in [sourcesFile].
 */
class PackRepository(
    private val bundledSource: () -> List<Pack>,
    private val userDir: File,
    private val additionsDir: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val sharedFile: File = File(additionsDir.parentFile, "shared-themes.json"),
    private val sourcesFile: File = File(additionsDir.parentFile, "imported-themes.json"),
) {
    private val mutex = Mutex()
    private val _packs = MutableStateFlow<List<LoadedPack>?>(null)

    /** Null until the first load finishes. */
    val packs: StateFlow<List<LoadedPack>?> = _packs.asStateFlow()

    /** Checked once: it is most of the work of loading, and they cannot change while the app runs. */
    private var bundledCache: List<Pack>? = null

    suspend fun reload(): List<LoadedPack> = mutex.withLock { reloadLocked() }

    private suspend fun reloadLocked(): List<LoadedPack> = withContext(io) {
        val bundled = bundledCache ?: PackMerge.playable(bundledSource()).also { bundledCache = it }
        rehomeClashingThemes(bundled.map { it.id }.toSet())
        val loaded = PackMerge.merge(
            bundled = bundled,
            additions = readDir(additionsDir),
            user = readDir(userDir),
            origins = readOrigins(),
            sources = readSources().themes.mapValues { it.value.link },
        )
        _packs.value = loaded
        loaded
    }

    fun find(id: String): LoadedPack? = _packs.value?.firstOrNull { it.id == id }

    /** Saves a brand-new theme and returns the id it was stored under (made unique if needed). */
    suspend fun saveNewTheme(name: String, description: String, questions: List<Question>): String = mutex.withLock {
        val current = _packs.value ?: reloadLocked()
        val id = PackMerge.uniquePackId(name, takenIds(current))
        val pack = PackValidator.sanitize(Pack(id = id, name = name.trim(), description = description.trim(), questions = questions)).first
        withContext(io) { write(File(userDir, "$id.json"), pack) }
        reloadLocked()
        id
    }

    /**
     * Keeps a theme somebody wrote as [name], which the caller has made sure is not blank. What it becomes is up to
     * [PackMerge.importTarget]: a theme of its own, a newer version of the one [link] gave before, or questions for a theme
     * that comes with the app.
     *
     * @param link the address the text was fetched from; null for a file or pasted text
     */
    suspend fun saveImported(draft: PackText.Draft, name: String = draft.name, link: String? = null): ImportedTheme = mutex.withLock {
        require(name.isNotBlank() && draft.questions.isNotEmpty())
        val current = _packs.value ?: reloadLocked()
        val target = PackMerge.importTarget(current, draft.id, name, link)
        if (target?.origin == PackOrigin.BUNDLED) return@withLock ImportedTheme.Joined(target.id, target.name, addLocked(target, draft.questions))
        val result = withContext(io) {
            val taken = takenIds(current)
            val id = target?.id ?: draft.id?.takeIf { it !in taken } ?: PackMerge.uniquePackId(name, taken)
            val theirs = PackValidator.sanitize(draft.toPack(id, name.trim()).copy(category = PackCategory.of(draft.category)?.key)).first
            if (target == null) {
                write(File(userDir, "$id.json"), theirs)
                changeSources { all -> all.copy(themes = if (link == null) all.themes - id else all.themes + (id to ThemeSource(link))) }
                return@withContext ImportedTheme.New(id, theirs.name, theirs.questions.size)
            }
            val added = readSources().themes[id]?.added.orEmpty()
            val mine = PackMerge.newQuestions(theirs, target.pack.copy(questions = target.pack.questions.filter { it.id in added }))
            val pack = theirs.copy(questions = theirs.questions + mine)
            val change = ThemeChange.between(target.pack, pack)
            if (change.any) {
                write(File(userDir, "$id.json"), pack)
                // One of the added questions may have had to take another id.
                changeSources { all -> all.copy(themes = all.themes + (id to ThemeSource(checkNotNull(link), mine.map { it.id }.toSet()))) }
            }
            ImportedTheme.Updated(id, pack.name, change)
        }
        if (result !is ImportedTheme.Updated || result.change.any) reloadLocked()
        result
    }

    /** Adds questions to an existing theme; returns how many were actually new. */
    suspend fun addQuestions(packId: String, questions: List<Question>): Int = mutex.withLock {
        val current = _packs.value ?: reloadLocked()
        val target = current.firstOrNull { it.id == packId } ?: return@withLock 0
        addLocked(target, questions)
    }

    private suspend fun addLocked(target: LoadedPack, questions: List<Question>): Int {
        val packId = target.id
        val (fresh, _) = PackValidator.sanitize(target.pack.copy(questions = questions), alreadyHave = target.pack)
        if (fresh.questions.isEmpty()) return 0
        withContext(io) {
            when (target.origin) {
                PackOrigin.USER -> {
                    write(File(userDir, "$packId.json"), target.pack.copy(questions = target.pack.questions + fresh.questions))
                    noteAdded(packId, fresh.questions)
                }
                PackOrigin.BUNDLED -> {
                    val file = File(additionsDir, "$packId.json")
                    val existing = (read(file) ?: setAside(file))?.questions.orEmpty()
                    write(
                        file,
                        Pack(
                            id = packId,
                            name = target.pack.name,
                            description = target.pack.description,
                            questions = existing + fresh.questions,
                        ),
                    )
                }
            }
        }
        reloadLocked()
        return fresh.questions.size
    }

    /**
     * Keeps a theme from a friend, which the caller has checked: as a theme of its own, or by adding what is new to the one
     * [PackMerge.sharedTarget] finds. Nothing that is already here changes. Returns how many questions were new.
     *
     * @param added these are questions for a theme that comes with the app
     * @param from the friend's name
     */
    suspend fun saveShared(shared: Pack, added: Boolean, from: String): Int = mutex.withLock {
        val current = _packs.value ?: reloadLocked()
        val target = PackMerge.sharedTarget(current, shared.id, shared.name, added)
        val fresh = PackMerge.newQuestions(target?.pack, shared)
        if (fresh.isEmpty()) return@withLock 0
        withContext(io) {
            when (target?.origin) {
                null -> {
                    val taken = takenIds(current)
                    val id = if (shared.id !in taken) shared.id else PackMerge.uniquePackId(shared.name, taken)
                    write(File(userDir, "$id.json"), shared.copy(id = id, category = null, questions = fresh))
                    changeOrigins { it.copy(themes = it.themes + (id to from)) }
                }
                PackOrigin.USER -> {
                    write(File(userDir, "${target.id}.json"), target.pack.copy(questions = target.pack.questions + fresh))
                    noteAdded(target.id, fresh)
                }
                PackOrigin.BUNDLED -> {
                    val file = File(additionsDir, "${target.id}.json")
                    val existing = (read(file) ?: setAside(file))?.questions.orEmpty()
                    write(file, target.pack.copy(questions = existing + fresh))
                    changeOrigins { it.copy(questions = it.questions + (target.id to it.questions[target.id].orEmpty() + fresh.associate { q -> q.id to from })) }
                }
            }
        }
        reloadLocked()
        fresh.size
    }

    /** Deletes a player-made theme entirely. Bundled themes are untouched. */
    suspend fun deleteUserPack(packId: String) = mutex.withLock {
        withContext(io) {
            File(userDir, "$packId.json").delete()
            changeOrigins { it.copy(themes = it.themes - packId) }
            changeSources { it.copy(themes = it.themes - packId) }
        }
        reloadLocked()
        Unit
    }

    /** Removes the questions added on this device to a bundled theme. */
    suspend fun deleteAdditions(packId: String) = mutex.withLock {
        withContext(io) {
            File(additionsDir, "$packId.json").delete()
            changeOrigins { it.copy(questions = it.questions - packId) }
        }
        reloadLocked()
        Unit
    }

    /**
     * A theme made on this device can have the id of a theme that a later version of the app comes with
     * (someone's own "Dinosaurs" before that was bundled). Move it to a free id so it stays playable.
     */
    private fun rehomeClashingThemes(bundledIds: Set<String>) {
        val files = userDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.sortedBy { it.name } ?: return
        val packs = files.mapNotNull { file -> read(file)?.let { file to it } }
        if (packs.none { it.second.id in bundledIds }) return
        val taken = (bundledIds + packs.map { it.second.id } + files.map { it.name.removeSuffix(".json") }).toMutableSet()
        for ((file, pack) in packs) {
            if (pack.id !in bundledIds) continue
            val id = PackMerge.uniquePackId(pack.id, taken)
            taken += id
            write(File(userDir, "$id.json"), pack.copy(id = id))
            file.delete()
            changeOrigins { all ->
                val from = all.themes[pack.id] ?: return@changeOrigins all
                all.copy(themes = all.themes - pack.id + (id to from))
            }
            changeSources { all ->
                val source = all.themes[pack.id] ?: return@changeSources all
                all.copy(themes = all.themes - pack.id + (id to source))
            }
        }
    }

    private fun readDir(dir: File): List<Pack> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedBy { it.name }
            ?.mapNotNull(::read)
            .orEmpty()

    /** A file that could not be read is still not ours to replace. */
    private fun takenIds(current: List<LoadedPack>): Set<String> =
        current.map { it.id }.toSet() + userDir.list().orEmpty().map { it.removeSuffix(".json") }

    /** Null for a file that is missing, damaged or far larger than any the app writes. It is left where it is. */
    private fun read(file: File): Pack? = decode(file, PackJson::decode)

    private fun readOrigins(): SharedOrigins =
        decode(sharedFile) { PackJson.json.decodeFromString(SharedOrigins.serializer(), it) } ?: SharedOrigins()

    private fun readSources(): ThemeSources =
        decode(sourcesFile) { PackJson.json.decodeFromString(ThemeSources.serializer(), it) } ?: ThemeSources()

    private fun <T> decode(file: File, transform: (String) -> T): T? =
        // The size first: a file is read into memory as a whole.
        if (!file.isFile || file.length() > PackValidator.MAX_PACK_BYTES) null else runCatching { transform(file.readText()) }.getOrNull()

    /** Makes way for a new [file] without losing one that could not be read. */
    private fun setAside(file: File): Pack? {
        if (file.isFile) file.renameTo(File(file.parentFile, "${file.name}.unreadable"))
        return null
    }

    private fun changeOrigins(transform: (SharedOrigins) -> SharedOrigins) {
        val before = readOrigins()
        val after = transform(before)
        if (after != before) write(sharedFile, PackJson.json.encodeToString(SharedOrigins.serializer(), after))
    }

    private fun changeSources(transform: (ThemeSources) -> ThemeSources) {
        val before = readSources()
        val after = transform(before)
        if (after != before) write(sourcesFile, PackJson.json.encodeToString(ThemeSources.serializer(), after))
    }

    /** Sets questions that joined a theme here apart from those its link gave. Nothing to note for a theme without a link. */
    private fun noteAdded(packId: String, questions: List<Question>) = changeSources { all ->
        val source = all.themes[packId] ?: return@changeSources all
        all.copy(themes = all.themes + (packId to source.copy(added = source.added + questions.map { it.id })))
    }

    private fun write(file: File, pack: Pack) = write(file, PackJson.encode(pack))

    private fun write(file: File, text: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.delete()
            check(tmp.renameTo(file)) { "Could not save ${file.name}" }
        }
    }
}

/** The pure rules behind [PackRepository]; kept separate so they can be unit-tested without files. */
object PackMerge {
    /**
     * Bundled themes first (in the order given), each with its on-device additions merged in, then
     * user themes by name. Unplayable questions are dropped; a user file that reuses a bundled id is ignored
     * (the repository moves such a file to a free id before it gets here).
     */
    fun combine(
        bundled: List<Pack>,
        additions: List<Pack>,
        user: List<Pack>,
        origins: SharedOrigins = SharedOrigins(),
        /** Links that themes came from, by theme id. */
        sources: Map<String, String> = emptyMap(),
    ): List<LoadedPack> = merge(playable(bundled), additions, user, origins, sources)

    /** Bundled packs without anything in them that cannot be played. */
    fun playable(bundled: List<Pack>): List<Pack> = bundled.distinctBy { it.id }.map { PackValidator.sanitize(it).first }

    /** [combine] for packs that have been through [playable]. */
    fun merge(
        bundled: List<Pack>,
        additions: List<Pack>,
        user: List<Pack>,
        origins: SharedOrigins,
        sources: Map<String, String>,
    ): List<LoadedPack> {
        val additionsById = additions.associateBy { it.id }
        val bundledIds = bundled.map { it.id }.toSet()
        val merged = bundled.map { base ->
            mergeAdditions(base, additionsById[base.id], origins.questions[base.id].orEmpty())
        }
        val own = user
            .filter { it.id !in bundledIds && PackValidator.isValidPackId(it.id) }
            .distinctBy { it.id }
            .map { LoadedPack(PackValidator.sanitize(it).first, PackOrigin.USER, sharedFrom = origins.themes[it.id], source = sources[it.id]) }
            .filter { it.pack.questions.isNotEmpty() }
            .sortedBy { it.name.lowercase() }
        return merged + own
    }

    /**
     * Appends [extra]'s questions to [base], skipping any that repeat an id or a prompt already there.
     * @param friends who questions came from, by id, for those that came from a friend
     */
    fun mergeAdditions(base: Pack, extra: Pack?, friends: Map<String, String> = emptyMap()): LoadedPack {
        if (extra == null) return LoadedPack(base, PackOrigin.BUNDLED)
        val (fresh, _) = PackValidator.sanitize(extra, alreadyHave = base)
        val addedIds = fresh.questions.map { it.id }.toSet()
        return LoadedPack(
            pack = base.copy(questions = base.questions + fresh.questions),
            origin = PackOrigin.BUNDLED,
            addedIds = addedIds,
            sharedFrom = addedIds.map { friends[it] }.distinct().singleOrNull(),
            sharedIds = addedIds.filter { it in friends }.toSet(),
        )
    }

    /** What the host may pass on of a theme: all of its own, or its additions to a bundled one. Null if that is nothing. */
    fun shareable(pack: LoadedPack): Pack? = when (pack.origin) {
        PackOrigin.USER -> pack.pack
        PackOrigin.BUNDLED -> pack.pack.copy(category = null, questions = pack.pack.questions.filter { it.id in pack.addedIds })
    }.takeIf { it.questions.isNotEmpty() }

    /**
     * The theme here that a friend's theme belongs to, or null if it is new. Ids are made from names, so two different
     * themes can share an id: a user theme has to have the same name as well.
     */
    fun sharedTarget(installed: List<LoadedPack>, id: String, name: String, added: Boolean): LoadedPack? {
        if (added) installed.firstOrNull { it.origin == PackOrigin.BUNDLED && it.id == id }?.let { return it }
        val named = installed.filter { it.origin == PackOrigin.USER && it.name.trim().equals(name.trim(), ignoreCase = true) }
        return named.firstOrNull { it.id == id } ?: named.firstOrNull()
    }

    /**
     * The theme here that one read from text belongs to, or null if it will be a theme of its own: the one the same [link]
     * gave before, or else one that comes with the app and has the same id or name.
     */
    fun importTarget(installed: List<LoadedPack>, id: String?, name: String, link: String?): LoadedPack? =
        installed.firstOrNull { link != null && it.source == link }
            ?: installed.firstOrNull { it.origin == PackOrigin.BUNDLED && (it.id == id || it.name.trim().equals(name.trim(), ignoreCase = true)) }

    /**
     * The questions of [incoming] that [local] does not have. The app numbers questions, so two people who each add some
     * to the same theme end up with the same ids for different questions; the one already here keeps its id and the
     * newcomer gets another.
     */
    fun newQuestions(local: Pack?, incoming: Pack): List<Question> {
        val ids = local?.questions.orEmpty().map { it.id }.toMutableSet()
        val prompts = local?.questions.orEmpty().map { PackValidator.normalize(it.prompt) }.toMutableSet()
        val room = PackValidator.Room(local ?: incoming.copy(questions = emptyList()))
        return incoming.questions.mapNotNull { q ->
            if (PackValidator.check(q).isNotEmpty()) return@mapNotNull null
            val prompt = PackValidator.normalize(q.prompt)
            if (!prompts.add(prompt) || !room.take(q)) return@mapNotNull null
            if (ids.add(q.id)) return@mapNotNull q
            val hash = MessageDigest.getInstance("SHA-256").digest(prompt.toByteArray()).copyOf(4).joinToString("") { "%02x".format(it) }
            q.copy(id = "${q.id.take(50)}-$hash").takeIf { ids.add(it.id) }
        }
    }

    /** "Rivers of the world!" -> "rivers-of-the-world"; never empty. */
    fun slug(name: String): String {
        val base = PackValidator.normalize(name).replace(' ', '-').trim('-').take(40).trim('-')
        return base.ifEmpty { "theme" }
    }

    fun uniquePackId(name: String, taken: Set<String>): String {
        val base = slug(name)
        if (base !in taken) return base
        var n = 2
        while ("$base-$n" in taken) n++
        return "$base-$n"
    }
}
