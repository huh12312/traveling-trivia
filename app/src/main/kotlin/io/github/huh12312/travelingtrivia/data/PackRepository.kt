package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.Pack
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.pack.PackJson
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

enum class PackOrigin { BUNDLED, USER }

/** A theme as the app plays it: bundled questions merged with anything added on this device. */
data class LoadedPack(
    val pack: Pack,
    val origin: PackOrigin,
    /** Ids of questions that were added on this device to a bundled theme. Empty for user themes. */
    val addedIds: Set<String> = emptySet(),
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
 */
class PackRepository(
    private val bundledSource: () -> List<Pack>,
    private val userDir: File,
    private val additionsDir: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()
    private val _packs = MutableStateFlow<List<LoadedPack>?>(null)

    /** Null until the first load finishes. */
    val packs: StateFlow<List<LoadedPack>?> = _packs.asStateFlow()

    private var bundledCache: List<Pack>? = null

    suspend fun reload(): List<LoadedPack> = mutex.withLock { reloadLocked() }

    private suspend fun reloadLocked(): List<LoadedPack> = withContext(io) {
        val bundled = bundledCache ?: bundledSource().also { bundledCache = it }
        val loaded = PackMerge.combine(
            bundled = bundled,
            additions = readDir(additionsDir),
            user = readDir(userDir),
        )
        _packs.value = loaded
        loaded
    }

    fun find(id: String): LoadedPack? = _packs.value?.firstOrNull { it.id == id }

    /** Saves a brand-new theme and returns the id it was stored under (made unique if needed). */
    suspend fun saveNewTheme(name: String, description: String, questions: List<Question>): String = mutex.withLock {
        val current = _packs.value ?: reloadLocked()
        val id = PackMerge.uniquePackId(name, current.map { it.id }.toSet())
        val pack = Pack(id = id, name = name.trim(), description = description.trim(), questions = questions)
        withContext(io) { write(File(userDir, "$id.json"), pack) }
        reloadLocked()
        id
    }

    /** Adds questions to an existing theme; returns how many were actually new. */
    suspend fun addQuestions(packId: String, questions: List<Question>): Int = mutex.withLock {
        val current = _packs.value ?: reloadLocked()
        val target = current.firstOrNull { it.id == packId } ?: return@withLock 0
        val (fresh, _) = PackValidator.sanitize(target.pack.copy(questions = questions), alreadyHave = target.pack)
        if (fresh.questions.isEmpty()) return@withLock 0
        withContext(io) {
            when (target.origin) {
                PackOrigin.USER -> write(
                    File(userDir, "$packId.json"),
                    target.pack.copy(questions = target.pack.questions + fresh.questions),
                )
                PackOrigin.BUNDLED -> {
                    val file = File(additionsDir, "$packId.json")
                    val existing = read(file)?.questions.orEmpty()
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
        fresh.questions.size
    }

    /** Deletes a player-made theme entirely. Bundled themes are untouched. */
    suspend fun deleteUserPack(packId: String) = mutex.withLock {
        withContext(io) { File(userDir, "$packId.json").delete() }
        reloadLocked()
        Unit
    }

    /** Removes the questions added on this device to a bundled theme. */
    suspend fun deleteAdditions(packId: String) = mutex.withLock {
        withContext(io) { File(additionsDir, "$packId.json").delete() }
        reloadLocked()
        Unit
    }

    private fun readDir(dir: File): List<Pack> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedBy { it.name }
            ?.mapNotNull(::read)
            .orEmpty()

    private fun read(file: File): Pack? =
        if (!file.isFile) null else runCatching { PackJson.decode(file.readText()) }.getOrNull()

    private fun write(file: File, pack: Pack) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(PackJson.encode(pack))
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
     * user themes by name. Unplayable questions are dropped; a user file that reuses a bundled id is ignored.
     */
    fun combine(bundled: List<Pack>, additions: List<Pack>, user: List<Pack>): List<LoadedPack> {
        val additionsById = additions.associateBy { it.id }
        val bundledIds = bundled.map { it.id }.toSet()
        val merged = bundled.distinctBy { it.id }.map { base ->
            val clean = PackValidator.sanitize(base).first
            mergeAdditions(clean, additionsById[base.id])
        }
        val own = user
            .filter { it.id !in bundledIds && PackValidator.isValidPackId(it.id) }
            .distinctBy { it.id }
            .map { LoadedPack(PackValidator.sanitize(it).first, PackOrigin.USER) }
            .filter { it.pack.questions.isNotEmpty() }
            .sortedBy { it.name.lowercase() }
        return merged + own
    }

    /** Appends [extra]'s questions to [base], skipping any that repeat an id or a prompt already there. */
    fun mergeAdditions(base: Pack, extra: Pack?): LoadedPack {
        if (extra == null) return LoadedPack(base, PackOrigin.BUNDLED)
        val (fresh, _) = PackValidator.sanitize(extra, alreadyHave = base)
        return LoadedPack(
            pack = base.copy(questions = base.questions + fresh.questions),
            origin = PackOrigin.BUNDLED,
            addedIds = fresh.questions.map { it.id }.toSet(),
        )
    }

    /** "Studio Ghibli films!" -> "studio-ghibli-films"; never empty. */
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
